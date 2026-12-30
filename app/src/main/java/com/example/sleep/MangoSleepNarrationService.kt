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
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal data class MangoNarrationSession(val id: String, val narration: MangoNarration,
    val segment: Int = 0, val loading: Boolean = true)

/** Explicit process-local playback; never restored on app/service restart. */
internal object MangoNarrationPlayback {
    private val _session = MutableStateFlow<MangoNarrationSession?>(null)
    val session = _session.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    const val offlineUnavailable = "Brak gotowego polskiego głosu offline. Otwórz tekst lub pobierz polski głos w ustawieniach syntezy mowy Androida."

    fun play(context: Context, narration: MangoNarration) {
        if (_session.value != null) return
        if (MangoSleepPlayback.session.value != null) {
            _message.value = "Zakończ odtwarzanie dźwięków przed rozpoczęciem narracji."
            return
        }
        val next = MangoNarrationSession(UUID.randomUUID().toString(), narration)
        _message.value = null
        _session.value = next
        try {
            ContextCompat.startForegroundService(context, Intent(context, MangoSleepNarrationService::class.java)
                .setAction(MangoSleepNarrationService.PLAY).putExtra("sessionId", next.id))
        } catch (_: Exception) { finish(next.id, "Nie można uruchomić narracji. Możesz przeczytać tekst.") }
    }

    fun update(id: String, segment: Int) {
        val current = _session.value ?: return
        if (current.id == id) _session.value = current.copy(segment = segment, loading = false)
    }

    fun finish(id: String, message: String? = null) {
        if (_session.value?.id != id) return
        _session.value = null
        _message.value = message
    }

    fun stop(context: Context) {
        _session.value = null
        _message.value = null
        context.stopService(Intent(context, MangoSleepNarrationService::class.java))
    }
}

/** User-started local TTS narration. Foreground notification and partial wake lock permit
 * screen-off playback when the phone's installed offline Polish voice supports it. */
class MangoSleepNarrationService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var current: String? = null
    private var tts: TextToSpeech? = null
    private var focus: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var registered = false
    private var currentUtterance: String? = null
    private var watchdog: Runnable? = null

    private val unplug = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                finish("Narracja zatrzymana po odłączeniu słuchawek.")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requested = intent?.getStringExtra("sessionId")
        if (intent?.action == STOP) {
            if (current != null && requested == current) finish()
            return START_NOT_STICKY
        }
        val active = MangoNarrationPlayback.session.value
        if (intent?.action != PLAY || active == null || requested != active.id) {
            if (current == null) stopSelf()
            return START_NOT_STICKY
        }
        if (current == active.id) return START_NOT_STICKY
        releaseRun()
        val id = active.id
        current = id
        try {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Mango Sen • narracje", NotificationManager.IMPORTANCE_LOW))
            val initialNotification = notification(active)
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(NOTIFICATION, initialNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(NOTIFICATION, initialNotification)
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FITMango:MangoSleepNarration").also {
                    it.setReferenceCounted(false)
                    it.acquire(MAX_PLAYBACK + 20_000L)
                }
            ContextCompat.registerReceiver(this, unplug, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
            main.postDelayed({ if (current == id) finish("Narracja zakończona po limicie czasu.") }, MAX_PLAYBACK)
            tts = TextToSpeech(applicationContext) { status ->
                main.post { if (stillActive(id)) initializeVoice(id, status, attributes) }
            }
            main.postDelayed({
                if (stillActive(id) && MangoNarrationPlayback.session.value?.loading == true)
                    finish(MangoNarrationPlayback.offlineUnavailable)
            }, 12_000L)
        } catch (_: Exception) { finish(MangoNarrationPlayback.offlineUnavailable) }
        return START_NOT_STICKY
    }

    private fun stillActive(id: String): Boolean =
        current == id && MangoNarrationPlayback.session.value?.id == id

    private fun initializeVoice(id: String, status: Int, attributes: AudioAttributes) {
        val engine = tts ?: return
        try {
            val voice = if (status == TextToSpeech.SUCCESS)
                MangoNarrationSupport.offlinePolishVoice(engine.voices.orEmpty()) else null
            if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS ||
                engine.voice?.let { it.name == voice.name && !it.isNetworkConnectionRequired &&
                    it.locale.language.equals("pl", true) } != true) {
                finish(MangoNarrationPlayback.offlineUnavailable)
                return
            }
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(false).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({ change ->
                    if (change < 0 && current == id) finish("Narracja zatrzymana: inne odtwarzanie lub połączenie.")
                }, main).build()
            focus = request
            if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                finish("Nie można uzyskać dostępu do dźwięku. Możesz przeczytać tekst.")
                return
            }
            if (engine.setAudioAttributes(attributes) != TextToSpeech.SUCCESS ||
                engine.setSpeechRate(.83f) != TextToSpeech.SUCCESS) {
                finish("Nie można przygotować lokalnego głosu. Możesz przeczytać tekst.")
                return
            }
            engine.setPitch(1f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onDone(utteranceId: String) {
                    main.post {
                        if (!stillActive(id) || currentUtterance != utteranceId) return@post
                        clearWatchdog()
                        currentUtterance = null
                        val session = MangoNarrationPlayback.session.value ?: return@post
                        val segment = session.narration.segments[session.segment]
                        main.postDelayed({
                            if (stillActive(id)) speak(id, session.segment + 1)
                        }, segment.pauseAfterMillis)
                    }
                }
                @Deprecated("Android legacy TTS callback")
                override fun onError(utteranceId: String) {
                    main.post {
                        if (stillActive(id) && currentUtterance == utteranceId)
                            finish("Nie udało się odtworzyć lokalnego głosu. Możesz przeczytać tekst.")
                    }
                }
            })
            speak(id, 0)
        } catch (_: Exception) { finish(MangoNarrationPlayback.offlineUnavailable) }
    }

    private fun speak(id: String, index: Int) {
        if (!stillActive(id)) return
        val active = MangoNarrationPlayback.session.value ?: return
        val segment = active.narration.segments.getOrNull(index)
        if (segment == null) { finish(); return }
        val engine = tts ?: return
        val voice = engine.voice
        if (voice == null || voice.isNetworkConnectionRequired || !voice.locale.language.equals("pl", true) ||
            "notInstalled" in voice.features.orEmpty()) {
            finish(MangoNarrationPlayback.offlineUnavailable)
            return
        }
        MangoNarrationPlayback.update(id, index)
        val utterance = "$id:$index"
        currentUtterance = utterance
        clearWatchdog()
        watchdog = Runnable {
            if (stillActive(id) && currentUtterance == utterance)
                finish("Lokalny głos nie odpowiada. Możesz przeczytać tekst.")
        }.also { main.postDelayed(it, 90_000L) }
        try {
            if (engine.speak(segment.text, TextToSpeech.QUEUE_FLUSH, null, utterance) != TextToSpeech.SUCCESS)
                finish("Nie udało się odtworzyć lokalnego głosu. Możesz przeczytać tekst.")
        } catch (_: Exception) { finish("Nie udało się odtworzyć lokalnego głosu. Możesz przeczytać tekst.") }
    }

    private fun clearWatchdog() {
        watchdog?.let { main.removeCallbacks(it) }
        watchdog = null
    }

    private fun notification(session: MangoNarrationSession): Notification {
        val stop = PendingIntent.getService(this, NOTIFICATION,
            Intent(this, MangoSleepNarrationService::class.java).setAction(STOP).putExtra("sessionId", session.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, NOTIFICATION,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_habit_notification)
            .setContentTitle("Mango Sen • narracja").setContentText(session.narration.title)
            .setContentIntent(open).setSilent(true).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Zakończ", stop).build()
    }

    private fun finish(message: String? = null) {
        current?.let { MangoNarrationPlayback.finish(it, message) }
        releaseRun()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseRun() {
        current = null
        currentUtterance = null
        clearWatchdog()
        main.removeCallbacksAndMessages(null)
        tts?.let { engine ->
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
        tts = null
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (registered) runCatching { unregisterReceiver(unplug) }
        registered = false
    }

    override fun onDestroy() {
        current?.let { MangoNarrationPlayback.finish(it) }
        releaseRun()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    internal companion object {
        const val PLAY = "com.example.sleep.NARRATION_PLAY"
        const val STOP = "com.example.sleep.NARRATION_STOP"
        private const val CHANNEL = "mango_sleep_narration"
        private const val NOTIFICATION = 20511
        private const val MAX_PLAYBACK = 15 * 60_000L
    }
}
