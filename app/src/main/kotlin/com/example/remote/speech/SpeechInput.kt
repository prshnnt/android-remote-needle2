package com.example.remote.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** One-shot speech to text using the phone's recogniser. Use on the main thread. */
class SpeechInput(private val context: Context, private val listener: Listener) {

    interface Listener {
        /** [status] is null once listening has finished. */
        fun onSpeechStatus(status: String?)
        fun onSpeechText(text: String)
        fun onSpeechError(message: String)
    }

    private var recognizer: SpeechRecognizer? = null

    val isListening: Boolean
        get() = recognizer != null

    /** Returns false when no recogniser service is installed. */
    fun start(hints: List<String> = emptyList()): Boolean {
        stop()
        // Never use our own stub, which becomes the default once Remote is the assistant.
        val services = context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo }
            .filter { it.packageName != context.packageName }
        val chosen = services.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }
            ?: services.firstOrNull { it.packageName.startsWith("com.google.") }
            ?: services.firstOrNull()
            ?: return false

        val created = SpeechRecognizer.createSpeechRecognizer(
            context, ComponentName(chosen.packageName, chosen.name)
        )
        recognizer = created
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onSpeechStatus("Listening…")
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = listener.onSpeechStatus("Processing…")
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) listener.onSpeechStatus("Listening: $partial")
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                stop()
                listener.onSpeechError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech needs a network connection."
                        else -> "Speech error $error."
                    }
                )
            }

            override fun onResults(results: Bundle?) {
                stop()
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) listener.onSpeechError("Didn't catch that.") else listener.onSpeechText(text)
            }
        })
        listener.onSpeechStatus("Starting microphone…")
        val silent = SilentCueController(context)
        silent.runSilently(muteMedia = false) {
            created.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    // Android 13+ lets the recogniser favour these names; older versions ignore it.
                    .apply {
                        if (hints.isNotEmpty()) {
                            putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", ArrayList(hints))
                        }
                    }
            )
        }
        return true
    }

    fun stop() {
        val current = recognizer ?: return
        recognizer = null
        current.destroy()
        listener.onSpeechStatus(null)
    }
}
