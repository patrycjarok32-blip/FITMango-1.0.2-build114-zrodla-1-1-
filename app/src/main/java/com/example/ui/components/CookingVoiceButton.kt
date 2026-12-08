package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.text.Normalizer
import java.util.Locale

internal enum class CookingVoiceCommand { NEXT, REPEAT, INGREDIENTS }

internal fun cookingVoiceCommand(text: String): CookingVoiceCommand? {
    val normalized = Normalizer.normalize(text.lowercase(Locale.forLanguageTag("pl-PL")), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l')
        .trim().trimEnd('.', '?', '!', ',').trim().replace(Regex("\\s+"), " ")
    return when (normalized) {
        "nastepny krok" -> CookingVoiceCommand.NEXT
        "powtorz", "powtorz krok" -> CookingVoiceCommand.REPEAT
        "pokaz skladniki" -> CookingVoiceCommand.INGREDIENTS
        else -> null
    }
}

internal fun cookingVoiceNextIndex(step: Int, count: Int): Int? =
    (step + 1).takeIf { step >= 0 && it in 1 until count }

private val cookingPolish = Locale.forLanguageTag("pl-PL")

/** One opt-in, bounded foreground session using Android's on-device recognizer only. */
@Composable
internal fun CookingVoiceButton(
    onCommand: (CookingVoiceCommand) -> String?,
    onStatus: (String?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val command by rememberUpdatedState(onCommand)
    val status by rememberUpdatedState(onStatus)
    var session by remember { mutableStateOf<CookingVoiceSession?>(null) }
    var permissionGrantedPending by remember { mutableStateOf(false) }

    fun stop(message: String? = null) {
        session?.close()
        session = null
        status(message)
    }

    fun start() {
        if (session != null || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        ) {
            status("Ten telefon nie udostępnia rozpoznawania mowy na urządzeniu.")
            return
        }
        try {
            val instance = CookingVoiceSession(context.applicationContext, { command(it) }, { status(it) }, { stop(it) })
            session = instance
            instance.start()
        } catch (_: RuntimeException) {
            stop("Nie można uruchomić mikrofonu. Nadal możesz używać przycisków.")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) {
            permissionGrantedPending = true
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                permissionGrantedPending = false
                start()
            }
        } else status("Brak dostępu do mikrofonu. Nadal możesz używać przycisków.")
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (permissionGrantedPending) {
                    permissionGrantedPending = false
                    start()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }

    TextButton(
        modifier = Modifier.testTag("cooking_voice_toggle"),
        onClick = {
            if (session != null) stop()
            else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                !runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
            ) {
                status("Ten telefon nie udostępnia rozpoznawania mowy na urządzeniu.")
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) start()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        },
    ) { Text(if (session == null) "Włącz głos" else "Wyłącz głos") }
}

@RequiresApi(Build.VERSION_CODES.S)
private class CookingVoiceSession(
    context: Context,
    private val command: (CookingVoiceCommand) -> String?,
    private val status: (String) -> Unit,
    private val finish: (String) -> Unit,
) : RecognitionListener {
    private val handler = Handler(Looper.getMainLooper())
    private val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    private val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
    private val appContext = context
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializing = false
    private var pendingSpeech: String? = null
    private var speechId = 0
    private var closed = false
    private val listen = Runnable {
        if (!closed) {
            try {
                recognizer.startListening(intent)
            } catch (_: RuntimeException) {
                finish("Nie udało się uruchomić mikrofonu. Sterowanie wyłączone.")
            }
        }
    }

    fun start() {
        recognizer.setRecognitionListener(this)
        status("Słucham: „następny krok”, „powtórz”, „pokaż składniki”. Tylko na urządzeniu.")
        handler.post(listen)
        handler.postDelayed({
            if (!closed) finish("Sterowanie głosowe wyłączone po 5 minutach.")
        }, 300_000L)
    }

    fun close() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        pendingSpeech = null
        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun resumeListening() {
        if (closed) return
        handler.removeCallbacks(listen)
        handler.postDelayed(listen, 400)
    }

    override fun onResults(results: Bundle?) {
        if (closed) return
        val recognized = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            ?.let(::cookingVoiceCommand)
        if (recognized == null) {
            status("Nie rozpoznałam polecenia. Powiedz: „następny krok”, „powtórz” lub „pokaż składniki”.")
            resumeListening()
        } else {
            val speech = command(recognized)
            if (closed) return
            if (speech.isNullOrBlank()) {
                status("Sterowanie głosowe aktywne.")
                resumeListening()
            } else speak(speech)
        }
    }

    private fun speak(text: String) {
        pendingSpeech = text
        status("Odczytuję bieżący krok. Mikrofon wstrzymany.")
        if (ttsReady) {
            speakPending()
        } else if (!ttsInitializing) {
            ttsInitializing = true
            try {
                tts = TextToSpeech(appContext) { result ->
                    handler.post {
                        if (!closed) {
                            ttsInitializing = false
                            // Select a Polish voice explicitly marked as offline; never fall back to network synthesis.
                            val engine = tts
                            val voice = runCatching {
                                engine?.voices?.firstOrNull { it.locale.language == cookingPolish.language &&
                                    !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
                            }.getOrNull()
                            ttsReady = result == TextToSpeech.SUCCESS && voice != null &&
                                runCatching { engine?.setVoice(voice) == TextToSpeech.SUCCESS }.getOrDefault(false)
                            if (ttsReady) speakPending() else unavailableSpeech()
                        }
                    }
                }
            } catch (_: RuntimeException) {
                ttsInitializing = false
                unavailableSpeech()
            }
        }
    }

    private fun speakPending() {
        val text = pendingSpeech ?: return
        pendingSpeech = null
        val engine = tts ?: return unavailableSpeech()
        val token = (++speechId).toString()
        var finished = false
        fun completed(id: String?, failed: Boolean) {
            handler.post {
                if (!closed && !finished && id == token && speechId.toString() == token) {
                    finished = true
                    if (failed) unavailableSpeech()
                    else {
                        status("Sterowanie głosowe aktywne.")
                        resumeListening()
                    }
                }
            }
        }
        try {
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = completed(utteranceId, false)
                override fun onError(utteranceId: String?) = completed(utteranceId, true)
            })
            val limit = TextToSpeech.getMaxSpeechInputLength()
            if (engine.speak(text.take(limit), TextToSpeech.QUEUE_FLUSH, null, token) == TextToSpeech.ERROR) completed(token, true)
        } catch (_: RuntimeException) {
            completed(token, true)
        }
    }

    private fun unavailableSpeech() {
        pendingSpeech = null
        if (!ttsReady) {
            runCatching { tts?.shutdown() }
            tts = null
        }
        status("Brak dostępnego polskiego głosu offline. Bieżący krok jest na ekranie.")
        resumeListening()
    }

    override fun onError(error: Int) {
        if (closed) return
        when (error) {
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> {
                status("Sterowanie głosowe aktywne. Czekam na polecenie.")
                resumeListening()
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> finish("Brak dostępu do mikrofonu. Sterowanie wyłączone.")
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                finish("Brak polskiego rozpoznawania mowy offline na tym telefonie. Sterowanie wyłączone.")
            else -> finish("Rozpoznawanie mowy niedostępne. Spróbuj ponownie lub użyj przycisków.")
        }
    }
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
