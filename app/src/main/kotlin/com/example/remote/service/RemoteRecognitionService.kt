package com.example.remote.service

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Android only accepts a digital assistant that declares a recognition service.
 * Remote does not recognise speech itself: MainActivity calls the phone's own
 * recogniser by component name, so this stub just reports an error.
 */
class RemoteRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        try {
            listener?.error(SpeechRecognizer.ERROR_CLIENT)
        } catch (_: Exception) {
        }
    }

    override fun onCancel(listener: Callback?) {}

    override fun onStopListening(listener: Callback?) {}
}
