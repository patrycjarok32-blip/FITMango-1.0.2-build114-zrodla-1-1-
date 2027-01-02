package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.viewmodel.PostStrengthTreadmill

/** One explicitly started timer shared by the workout screen and its status notification. */
internal object TreadmillTimer {
    data class Session(
        val workoutId: String,
        val plan: PostStrengthTreadmill.Plan,
        val accumulated: Long,
        val startedAt: Long
    ) {
        val running get() = startedAt >= 0L
        fun elapsed(now: Long) = PostStrengthTreadmill.elapsed(accumulated, startedAt, now, plan.durationMillis)
        fun toggle(now: Long): Session =
            if (running) copy(accumulated = elapsed(now), startedAt = -1L)
            else if (accumulated < plan.durationMillis) copy(startedAt = now)
            else this
    }

    var session by mutableStateOf<Session?>(null)
        private set

    fun toggle(workoutId: String, plan: PostStrengthTreadmill.Plan, now: Long) {
        val previous = session
        if (previous != null && previous.workoutId != workoutId &&
            previous.elapsed(now) < previous.plan.durationMillis) return
        session = if (previous?.workoutId == workoutId) previous.toggle(now)
            else Session(workoutId, plan, 0, now)
    }

    fun finishIfElapsed(now: Long) {
        val current = session ?: return
        if (current.running && current.elapsed(now) >= current.plan.durationMillis) {
            session = current.copy(accumulated = current.plan.durationMillis, startedAt = -1L)
        }
    }

    fun end(workoutId: String) {
        if (session?.workoutId == workoutId) session = null
    }
}

class TreadmillTimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private var lastKey: Triple<String, String, Long>? = null
    private var pausedSince: Long? = null
    private var warnedBoundary: Pair<String, Long>? = null
    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            TreadmillTimer.finishIfElapsed(now)
            val session = TreadmillTimer.session
            val step = session?.let { it.plan.stepAt(it.elapsed(now)) }
            val stage = step?.stage
            if (session == null || step == null || stage == null) {
                close()
                return
            }
            if (session.running) pausedSince = null
            else if (pausedSince == null) pausedSince = now
            if (pausedSince?.let { now - it >= PostStrengthTreadmill.totalMillis } == true) {
                close()
                return
            }
            val key = Triple(session.workoutId, stage.name, session.startedAt)
            if (lastKey != key) {
                val previous = lastKey
                val changedStage = previous != null && previous.first == session.workoutId &&
                    previous.second != stage.name && session.plan.recentChange(session.elapsed(now)) != null
                try {
                    startForeground(NOTIFICATION_ID, notification(session, stage, now))
                } catch (_: SecurityException) {
                    close()
                    return
                }
                lastKey = key
                if (!session.running || previous?.first != session.workoutId) {
                    notifications.cancel(STAGE_CHANGE_ID)
                    notifications.cancel(STAGE_ADVANCE_ID)
                }
                if (session.running && changedStage) {
                    notifications.cancel(STAGE_ADVANCE_ID)
                    val boundary = step.endsAt - stage.minutes * 60_000L
                    showStageChange(stage, silent = warnedBoundary == (session.workoutId to boundary))
                }
            }
            val next = step.next
            val remaining = step.endsAt - session.elapsed(now)
            val warningKey = session.workoutId to step.endsAt
            if (session.running && next != null && next.settings != stage.settings &&
                remaining in 1L..5_000L && warnedBoundary != warningKey) {
                if (showAdvanceWarning(next, remaining)) warnedBoundary = warningKey
            }
            handler.postDelayed(this, 500L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Licznik marszu na bieżni", NotificationManager.IMPORTANCE_LOW)
        )
        notifications.createNotificationChannel(
            NotificationChannel(STAGE_CHANGE_CHANNEL_ID, "Zmiany tempa i nachylenia", NotificationManager.IMPORTANCE_HIGH)
        )
        handler.removeCallbacks(tick)
        tick.run()
        return START_NOT_STICKY
    }

    private fun close() {
        notifications.cancel(STAGE_CHANGE_ID)
        notifications.cancel(STAGE_ADVANCE_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        notifications.cancel(STAGE_CHANGE_ID)
        notifications.cancel(STAGE_ADVANCE_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(session: TreadmillTimer.Session, stage: PostStrengthTreadmill.Stage, now: Long): Notification {
        val remaining = session.plan.durationMillis - session.elapsed(now)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (session.running) "Bieżnia • ${stage.name}" else "Bieżnia • pauza")
            .setContentText(if (session.running) stage.settings
                else "Pozostało ${PostStrengthTreadmill.formatTime(remaining, roundUp = true, duration = session.plan.durationMillis)} • Dotknij, aby wrócić")
            .setContentIntent(openTimer())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply {
                if (session.running) {
                    setWhen(System.currentTimeMillis() + remaining)
                    setShowWhen(true)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                } else setShowWhen(false)
            }
            .build()
    }

    private fun openTimer(): PendingIntent {
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_TIMER, true)
        return PendingIntent.getActivity(this, NOTIFICATION_ID, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun showStageChange(stage: PostStrengthTreadmill.Stage, silent: Boolean = false) {
        val alert = NotificationCompat.Builder(this, STAGE_CHANGE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Bieżnia: zmiana ustawień • ${stage.name}")
            .setContentText(stage.settings)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${stage.settings}\n${stage.cue}"))
            .setContentIntent(openTimer())
            .setAutoCancel(true)
            .setTimeoutAfter(PostStrengthTreadmill.changeNoticeMillis)
            .apply { if (silent) setSilent(true) }
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        // Notification permission or the channel may be changed while the timer runs.
        runCatching { notifications.notify(STAGE_CHANGE_ID, alert) }
    }

    private fun showAdvanceWarning(next: PostStrengthTreadmill.Stage, remaining: Long): Boolean {
        if (notifications.getNotificationChannel(STAGE_CHANGE_CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val seconds = (remaining + 999L) / 1000L
        val alert = NotificationCompat.Builder(this, STAGE_CHANGE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Za ${seconds} s · następny etap bieżni")
            .setContentText(next.settings)
            .setContentIntent(openTimer())
            .setTimeoutAfter(remaining)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return runCatching { notifications.notify(STAGE_ADVANCE_ID, alert) }.isSuccess
    }

    internal companion object {
        const val EXTRA_OPEN_TIMER = "com.example.extra.OPEN_TREADMILL_TIMER"
        private const val CHANNEL_ID = "post_strength_treadmill"
        private const val NOTIFICATION_ID = 20470
        private const val STAGE_CHANGE_CHANNEL_ID = "treadmill_stage_changes"
        internal const val STAGE_CHANGE_ID = 20471
        internal const val STAGE_ADVANCE_ID = 20472

        fun showIfAllowed(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
            if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false
            return runCatching {
                ContextCompat.startForegroundService(context, Intent(context, TreadmillTimerService::class.java))
            }.isSuccess
        }
    }
}
