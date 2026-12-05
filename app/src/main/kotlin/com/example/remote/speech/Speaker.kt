package com.example.remote.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Reads replies aloud. Text sent before the engine is ready is spoken once it is. */
class Speaker(context: Context) {

    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    init {
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.getDefault()
                ready = true
                pending?.let { speak(it) }
                pending = null
            }
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (ready) {
            engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "remote_tts")
        } else {
            pending = text
        }
    }

    fun stop() {
        pending = null
        engine?.stop()
    }
}
