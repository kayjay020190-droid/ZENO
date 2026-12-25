package com.example.device

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.VoiceOption
import com.example.data.VoiceSettings
import java.util.Locale
import java.util.UUID

private const val TAG = "NoraVoiceEngine"

interface NoraVoiceCallbacks {
    fun onListeningStarted()
    fun onPartialTranscript(text: String)
    fun onFinalTranscript(text: String)
    fun onAudioLevelChanged(normalizedLevel: Float)
    fun onSpeechError(message: String, recoverable: Boolean)
    fun onSpeakingStarted()
    fun onSpeakingFinished()
    fun onVoicesLoaded(voices: List<VoiceOption>)
}

/**
 * Manages real Android SpeechRecognizer input (with live RMS levels and
 * barge-in interruption) and TextToSpeech voice output with selectable voices.
 */
class NoraVoiceEngine(
    private val context: Context,
    private val callbacks: NoraVoiceCallbacks
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isListening = false
    private var isSpeaking = false
    private var currentSettings = VoiceSettings()
    private val availableVoicesMap = LinkedHashMap<String, android.speech.tts.Voice>()

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.language = Locale.US
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            isSpeaking = true
                            mainHandler.post { callbacks.onSpeakingStarted() }
                        }

                        override fun onDone(utteranceId: String?) {
                            isSpeaking = false
                            mainHandler.post { callbacks.onSpeakingFinished() }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            isSpeaking = false
                            mainHandler.post { callbacks.onSpeakingFinished() }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            isSpeaking = false
                            mainHandler.post { callbacks.onSpeakingFinished() }
                        }
                    })
                    loadVoices()
                    applySettings(currentSettings)
                } else {
                    Log.w(TAG, "TextToSpeech init failed with status $status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialize TTS", e)
        }
    }

    private fun loadVoices() {
        val engine = tts ?: return
        runCatching {
            val englishVoices = engine.voices
                .orEmpty()
                .filter { it.locale.language.equals("en", ignoreCase = true) }
                .sortedWith(
                    compareBy<android.speech.tts.Voice> { !it.locale.country.equals("US", true) }
                        .thenByDescending { it.quality }
                        .thenBy { it.name }
                )
                .take(12)

            availableVoicesMap.clear()
            val options = englishVoices.mapIndexed { idx, voice ->
                availableVoicesMap[voice.name] = voice
                val friendlyRegion = voice.locale.displayCountry.ifBlank { voice.locale.language.uppercase(Locale.US) }
                val modeTag = if (voice.isNetworkConnectionRequired) "HD" else "On-device"
                VoiceOption(
                    id = voice.name,
                    displayName = "Zeno Voice ${idx + 1}",
                    localeLabel = "$friendlyRegion • $modeTag",
                    isNetwork = voice.isNetworkConnectionRequired
                )
            }
            mainHandler.post { callbacks.onVoicesLoaded(options) }
        }.onFailure {
            Log.w(TAG, "Failed to inspect TTS voices", it)
        }
    }

    fun applySettings(settings: VoiceSettings) {
        currentSettings = settings
        if (!ttsReady) return
        tts?.setSpeechRate(settings.speechRate.coerceIn(0.6f, 1.8f))
        tts?.setPitch(settings.speechPitch.coerceIn(0.6f, 1.5f))
        if (settings.selectedVoiceId.isNotBlank()) {
            availableVoicesMap[settings.selectedVoiceId]?.let { voice ->
                runCatching { tts?.voice = voice }
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        mainHandler.post {
            // Barge-in: immediately interrupt ongoing speech when user wants to talk
            if (isSpeaking) {
                stopSpeakingInternal()
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                callbacks.onSpeechError("Speech recognition service unavailable on this device.", false)
                return@post
            }
            if (isListening) return@post

            runCatching {
                ensureRecognizer()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                }
                isListening = true
                speechRecognizer?.startListening(intent)
                callbacks.onListeningStarted()
            }.onFailure { e ->
                isListening = false
                Log.e(TAG, "startListening failed", e)
                callbacks.onSpeechError(e.localizedMessage ?: "Unable to start microphone.", false)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            isListening = false
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
            callbacks.onAudioLevelChanged(0f)
        }
    }

    fun speak(text: String) {
        if (!currentSettings.voiceOutputEnabled || text.isBlank()) {
            mainHandler.post { callbacks.onSpeakingFinished() }
            return
        }
        mainHandler.post {
            if (!ttsReady) {
                callbacks.onSpeakingFinished()
                return@post
            }
            val utteranceId = UUID.randomUUID().toString()
            applySettings(currentSettings)
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                isSpeaking = false
                callbacks.onSpeakingFinished()
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post { stopSpeakingInternal() }
    }

    private fun stopSpeakingInternal() {
        isSpeaking = false
        runCatching { tts?.stop() }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    callbacks.onListeningStarted()
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    callbacks.onAudioLevelChanged(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    callbacks.onAudioLevelChanged(0f)
                }

                override fun onError(error: Int) {
                    isListening = false
                    callbacks.onAudioLevelChanged(0f)
                    val (message, recoverable) = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that." to true
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard." to true
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone busy." to true
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording issue." to false
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required." to false
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice capture." to false
                        else -> "Voice recognition stopped." to false
                    }
                    if (error != SpeechRecognizer.ERROR_CLIENT) {
                        callbacks.onSpeechError(message, recoverable)
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    callbacks.onAudioLevelChanged(0f)
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (text.isNotEmpty()) {
                        callbacks.onFinalTranscript(text)
                    } else {
                        callbacks.onSpeechError("Didn't catch that.", true)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (text.isNotEmpty()) {
                        callbacks.onPartialTranscript(text)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    fun release() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ttsReady = false
    }
}
