package com.example.sleep

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

internal data class MangoSleepSession(val id: String, val preset: MangoSleepPreset, val totalMillis: Long,
    val remainingAtStart: Long, val startedAt: Long?) {
    val running get() = startedAt != null
    fun remaining(now: Long): Long = if (startedAt == null) remainingAtStart
        else (remainingAtStart - (now - startedAt).coerceAtLeast(0L)).coerceAtLeast(0)
    fun pause(now: Long) = copy(remainingAtStart = remaining(now), startedAt = null)
    fun resume(now: Long) = copy(startedAt = now)
    fun elapsed(now: Long) = totalMillis - remaining(now)
    fun fade(now: Long) = MangoSleepSupport.fadeGain(remaining(now), preset.fadeMinutes * 60_000L)
}

/** Process-local only: a restart, reminder, or opening a screen never starts playback. */
internal object MangoSleepPlayback {
    private val _session = MutableStateFlow<MangoSleepSession?>(null)
    val session = _session.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun play(context: Context, preset: MangoSleepPreset, guideOnly: Boolean = false) {
        if (_session.value?.running == true) return
        if (MangoNarrationPlayback.session.value != null) {
            _message.value = "Zakończ narrację przed rozpoczęciem dźwięków."
            return
        }
        val old = _session.value
        val selected = if (guideOnly) MangoSleepPreset(MangoSoundMix(0f, 0f, 0f, 0f, 0f), 5, 1, true)
            else old?.preset ?: preset
        if (!selected.mix.hasSound() && !selected.breathing) {
            _message.value = "Wybierz co najmniej jeden dźwięk lub prowadzenie oddechu."
            return
        }
        val now = SystemClock.elapsedRealtime()
        val duration = selected.timerMinutes * 60_000L
        val next = if (!guideOnly && old != null && old.remainingAtStart > 0L) old.resume(now).copy(id = java.util.UUID.randomUUID().toString())
            else MangoSleepSession(java.util.UUID.randomUUID().toString(), selected, duration, duration, now)
        _message.value = null
        _session.value = next
        try {
            ContextCompat.startForegroundService(context, Intent(context, MangoSleepAudioService::class.java)
                .setAction(MangoSleepAudioService.PLAY).putExtra("sessionId", next.id))
        } catch (_: Exception) {
            _session.value = null
            _message.value = "Nie można uruchomić dźwięku w tle. Spróbuj ponownie."
        }
    }

    // A pause retains only the remaining time in memory, never triggers automatic resume.
    fun pause(context: Context) {
        _session.value = _session.value?.pause(SystemClock.elapsedRealtime())
        context.stopService(Intent(context, MangoSleepAudioService::class.java))
    }
    fun stop(context: Context) {
        _session.value = null
        _message.value = null
        context.stopService(Intent(context, MangoSleepAudioService::class.java))
    }
    fun pauseFromService(id: String) {
        val s = _session.value ?: return
        if (s.id == id) _session.value = s.pause(SystemClock.elapsedRealtime())
    }
    fun finish(id: String, message: String? = null) {
        if (_session.value?.id != id) return
        _session.value = null
        _message.value = message
    }
    fun changeMix(mix: MangoSoundMix) {
        val s = _session.value ?: return
        _session.value = s.copy(preset = s.preset.copy(mix = mix))
    }
}

/** Starts only from an explicit play tap. Audio is generated a short buffer at a time,
 * and is stopped on audio-focus loss, headset disconnection, timeout or service teardown. */
class MangoSleepAudioService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var current: RenderRun? = null
    private var focus: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var registered = false
    private data class RenderRun(val id: String, val cancelled: AtomicBoolean = AtomicBoolean(false))

    private val unplug = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) finish("Wstrzymano dźwięk po odłączeniu słuchawek.")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val active = MangoSleepPlayback.session.value
        when (intent?.action) {
            PAUSE -> {
                if (active?.id == current?.id && active != null) MangoSleepPlayback.pauseFromService(active.id)
                close()
            }
            STOP -> finish()
            PLAY -> {
                if (active == null || !active.running || intent?.getStringExtra("sessionId") != active.id) {
                    close()
                    return START_NOT_STICKY
                }
                if (current?.id == active.id) return START_NOT_STICKY
                releaseRun()
                notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Mango Sen • dźwięki", NotificationManager.IMPORTANCE_LOW))
                val run = RenderRun(active.id)
                current = run
                try {
                    if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification(active), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    else startForeground(NOTIFICATION, notification(active))
                    // API 35+ requires a foreground service before asking for audio focus.
                    val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                    val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(true)
                        .setOnAudioFocusChangeListener({ change ->
                            if (change < 0 && current === run) finish("Dźwięk zatrzymany: inne odtwarzanie lub połączenie.")
                        }, main).build()
                    focus = request
                    if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        finish("Nie można uzyskać dostępu do dźwięku. Spróbuj ponownie.")
                        return START_NOT_STICKY
                    }
                    wakeLock = getSystemService(PowerManager::class.java)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FITMango:MangoSleep").also {
                            it.setReferenceCounted(false)
                            it.acquire(active.remaining(SystemClock.elapsedRealtime()).coerceAtLeast(1L) + 20_000L)
                        }
                    ContextCompat.registerReceiver(this, unplug, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
                    registered = true
                    Thread({ render(run, attributes) }, "MangoSleepAudio").start()
                } catch (_: Exception) {
                    finish("Nie udało się uruchomić dźwięku. Spróbuj ponownie.")
                }
            }
            else -> close()
        }
        return START_NOT_STICKY
    }

    private fun render(run: RenderRun, attributes: AudioAttributes) {
        var track: AudioTrack? = null
        var failure: String? = null
        try {
            val channels = AudioFormat.CHANNEL_OUT_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minimum = AudioTrack.getMinBufferSize(24_000, channels, encoding)
            require(minimum > 0)
            val output = AudioTrack.Builder().setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(24_000).setEncoding(encoding)
                    .setChannelMask(channels).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(minimum, 3840)).build()
            track = output
            check(output.state == AudioTrack.STATE_INITIALIZED)
            if (run.cancelled.get()) return
            val generator = MangoNoiseMixer()
            val buffer = ShortArray(960)
            output.play()
            while (!run.cancelled.get()) {
                val session = MangoSleepPlayback.session.value
                val now = SystemClock.elapsedRealtime()
                if (session == null || session.id != run.id || !session.running || session.remaining(now) <= 0L) break
                generator.fill(buffer, session.preset.mix, session.fade(now), session.preset.breathing, session.elapsed(now))
                var offset = 0
                while (offset < buffer.size && !run.cancelled.get()) {
                    val written = output.write(buffer, offset, buffer.size - offset, AudioTrack.WRITE_BLOCKING)
                    check(written > 0)
                    offset += written
                }
            }
        } catch (_: Exception) {
            if (!run.cancelled.get()) failure = "Nie udało się odtworzyć dźwięku."
        } finally {
            track?.let { output ->
                runCatching { output.pause() }
                runCatching { output.flush() }
                runCatching { output.release() }
            }
            if (!run.cancelled.get()) main.post {
                if (current === run) finish(failure)
            }
        }
    }

    private fun notification(session: MangoSleepSession): Notification {
        fun action(action: String, number: Int): PendingIntent = PendingIntent.getService(this, number,
            Intent(this, MangoSleepAudioService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, NOTIFICATION,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_habit_notification)
            .setContentTitle("Mango Sen • wyciszenie")
            .setContentText("Dźwięki offline • timer wyłączy odtwarzanie")
            .setContentIntent(open).setOnlyAlertOnce(true).setSilent(true).setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setWhen(System.currentTimeMillis() + session.remaining(SystemClock.elapsedRealtime()))
            .setUsesChronometer(true).setChronometerCountDown(true)
            .addAction(android.R.drawable.ic_media_pause, "Pauza", action(PAUSE, 1))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Zakończ", action(STOP, 2))
            .build()
    }

    private fun finish(message: String? = null) {
        current?.let { MangoSleepPlayback.finish(it.id, message) }
        close()
    }
    private fun close() {
        releaseRun()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    private fun releaseRun() {
        current?.cancelled?.set(true)
        current = null
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (registered) runCatching { unregisterReceiver(unplug) }
        registered = false
    }
    override fun onDestroy() {
        val id = current?.id
        releaseRun()
        if (id != null && MangoSleepPlayback.session.value?.running == true) MangoSleepPlayback.finish(id)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    internal companion object {
        const val PLAY = "com.example.sleep.PLAY"
        const val PAUSE = "com.example.sleep.PAUSE"
        const val STOP = "com.example.sleep.STOP"
        private const val CHANNEL = "mango_sleep_audio"
        private const val NOTIFICATION = 20510
    }
}
