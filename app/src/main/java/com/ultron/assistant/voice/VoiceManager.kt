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
    private val onListeningChanged: (Boolean) -> Unit,
    private val onPartialSpeech: (String) -> Unit,
    private val onFinalSpeech: (String) -> Unit,
    private val onVoiceError: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit
) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isMuted = false
    private var hasSpokenGreeting = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                configureTtsListener()
                if (!isMuted && !hasSpokenGreeting) {
                    hasSpokenGreeting = true
                    speak(GREETING_LINE)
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
                mainHandler.post { onSpeakingChanged(false) }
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

    fun speak(text: String) {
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

        val utteranceId = UUID.randomUUID().toString()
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
                onVoiceError("Speech recognition unavailable on this device. Use text input below, Boss.")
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

                isListening = true
                onListeningChanged(true)
                onPartialSpeech("")
                recognizer.startListening(intent)
            } catch (e: Exception) {
                isListening = false
                onListeningChanged(false)
                onRmsChanged(0f)
                onVoiceError("Could not start voice recognition: ${e.message ?: "error"}")
            }
        }
    }

    fun stopListening() {
        runOnMainThread {
            if (isListening) {
                isListening = false
                speechRecognizer?.stopListening()
                onListeningChanged(false)
                onRmsChanged(0f)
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
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsChanged(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                onRmsChanged(0f)
            }

            override fun onError(error: Int) {
                isListening = false
                onListeningChanged(false)
                onRmsChanged(0f)
                onPartialSpeech("")

                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone."
                    SpeechRecognizer.ERROR_CLIENT -> "Voice client reset. Try again or type below."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission denied. Enable it or type below."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Speech recognition network error. Text input is ready."
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that, Boss. Try again."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy. Try again in a moment."
                    SpeechRecognizer.ERROR_SERVER -> "Speech server unavailable. Use text input."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected, Boss."
                    else -> "Voice input error ($error). Use text input below."
                }
                onVoiceError(message)
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                onListeningChanged(false)
                onRmsChanged(0f)

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spokenText = matches?.firstOrNull()?.trim().orEmpty()
                onPartialSpeech("")
                if (spokenText.isNotEmpty()) {
                    onFinalSpeech(spokenText)
                } else {
                    onVoiceError("No speech recognized, Boss.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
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

        internal fun containsDevanagari(text: String): Boolean {
            return text.any { it in '\u0900'..'\u097F' }
        }
    }
}
