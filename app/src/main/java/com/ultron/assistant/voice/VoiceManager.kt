package com.ultron.assistant.voice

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
import java.util.Locale
import java.util.UUID

class VoiceManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onSpeechCompleted: (isGreeting: Boolean) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onPartialSpeech: (String) -> Unit,
    private val onFinalSpeech: (String) -> Unit,
    private val onVoiceError: (message: String, shouldPauseAutoVoice: Boolean) -> Unit,
    onRmsChanged: (Float) -> Unit
) {

    private val notifyRmsChanged: (Float) -> Unit = onRmsChanged

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isMuted = false
    private var hasSpokenGreeting = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var wasManuallyStopped = false
    private var hasDeliveredSessionOutcome = false

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                configureTtsListener()
                if (!isMuted && !hasSpokenGreeting) {
                    hasSpokenGreeting = true
                    speak(GREETING_LINE, isGreeting = true)
                }
            } else {
                isTtsReady = false
            }
        }
    }

    private fun configureTtsListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post { onSpeakingChanged(true) }
            }

            override fun onDone(utteranceId: String?) {
                val isGreeting = utteranceId?.startsWith(PREFIX_GREETING) == true
                mainHandler.post {
                    onSpeakingChanged(false)
                    onSpeechCompleted(isGreeting)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { onSpeakingChanged(false) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post { onSpeakingChanged(false) }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                mainHandler.post { onSpeakingChanged(false) }
            }
        })
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) {
            stopSpeaking()
        }
    }

    fun speak(text: String, isGreeting: Boolean = false) {
        if (isMuted || !isTtsReady || text.isBlank()) return
        val engine = tts ?: return

        val preferredLocale = if (containsDevanagari(text)) {
            Locale.forLanguageTag("hi-IN")
        } else {
            Locale.US
        }

        val availability = engine.setLanguage(preferredLocale)
        if (availability == TextToSpeech.LANG_MISSING_DATA ||
            availability == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            val fallbackAvailability = engine.setLanguage(Locale.US)
            if (fallbackAvailability == TextToSpeech.LANG_MISSING_DATA ||
                fallbackAvailability == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                engine.setLanguage(Locale.getDefault())
            }
        }

        val prefix = if (isGreeting) PREFIX_GREETING else PREFIX_REPLY
        val utteranceId = "$prefix${UUID.randomUUID()}"
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        tts?.stop()
        mainHandler.post { onSpeakingChanged(false) }
    }

    fun isRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    fun startListening() {
        runOnMainThread {
            if (!isRecognitionAvailable()) {
                onVoiceError(
                    "Speech recognition unavailable on this device. Use text input below, Boss.",
                    true
                )
                return@runOnMainThread
            }

            stopSpeaking()
            destroyRecognizer()

            try {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer.setRecognitionListener(createRecognitionListener())
                speechRecognizer = recognizer

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                wasManuallyStopped = false
                hasDeliveredSessionOutcome = false
                isListening = true
                onListeningChanged(true)
                onPartialSpeech("")
                recognizer.startListening(intent)
            } catch (e: Exception) {
                isListening = false
                onListeningChanged(false)
                notifyRmsChanged(0f)
                onVoiceError(
                    "Could not start voice recognition: ${e.message ?: "error"}",
                    true
                )
            }
        }
    }

    fun stopListening() {
        runOnMainThread {
            if (isListening) {
                wasManuallyStopped = true
                isListening = false
                try {
                    speechRecognizer?.stopListening()
                } catch (_: Exception) {
                }
                onListeningChanged(false)
                notifyRmsChanged(0f)
            }
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!isListening) return
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                notifyRmsChanged(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                notifyRmsChanged(0f)
            }

            override fun onError(error: Int) {
                isListening = false
                onListeningChanged(false)
                notifyRmsChanged(0f)
                onPartialSpeech("")

                if (hasDeliveredSessionOutcome) return
                hasDeliveredSessionOutcome = true

                if (wasManuallyStopped && (
                        error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        )
                ) {
                    return
                }

                val (message, shouldPauseAutoVoice) = classifyRecognitionError(error)
                onVoiceError(message, shouldPauseAutoVoice)
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                onListeningChanged(false)
                notifyRmsChanged(0f)
                onPartialSpeech("")

                if (hasDeliveredSessionOutcome) return
                hasDeliveredSessionOutcome = true

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spokenText = matches?.firstOrNull()?.trim().orEmpty()
                if (spokenText.isNotEmpty()) {
                    onFinalSpeech(spokenText)
                } else if (!wasManuallyStopped) {
                    onVoiceError("No speech recognized, Boss. Tap globe to talk.", false)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isListening) return
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull()?.trim().orEmpty()
                if (partial.isNotEmpty()) {
                    onPartialSpeech(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun release() {
        runOnMainThread {
            isListening = false
            destroyRecognizer()
            tts?.stop()
            tts?.shutdown()
            tts = null
            isTtsReady = false
        }
    }

    companion object {
        const val GREETING_LINE = "Ultron online. Bolo Boss."
        private const val PREFIX_GREETING = "greeting:"
        private const val PREFIX_REPLY = "reply:"

        internal fun containsDevanagari(text: String): Boolean {
            return text.any { it in '\u0900'..'\u097F' }
        }

        internal fun classifyRecognitionError(error: Int): Pair<String, Boolean> {
            return when (error) {
                SpeechRecognizer.ERROR_AUDIO ->
                    "Audio recording error. Auto-voice paused; check mic or type below." to true
                SpeechRecognizer.ERROR_CLIENT ->
                    "Voice client reset. Tap globe to try again or type below." to false
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "Microphone permission denied. Auto-voice paused; enable mic or type below." to true
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Speech network error. Auto-voice paused; text input is ready." to true
                SpeechRecognizer.ERROR_NO_MATCH ->
                    "Didn't catch that, Boss. Tap globe to talk or type below." to false
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    "Recognizer busy. Tap globe again in a moment." to false
                SpeechRecognizer.ERROR_SERVER ->
                    "Speech server unavailable. Auto-voice paused; use text input below." to true
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "No speech detected, Boss. Tap globe to talk." to false
                else ->
                    "Voice input error ($error). Use text input below." to true
            }
        }
    }
}
