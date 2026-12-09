package com.example.remote.service

import android.service.voice.VoiceInteractionService

/**
 * Makes Remote selectable under Settings > Default apps > Digital assistant app.
 * The session itself is created by [RemoteVoiceSessionService].
 */
class RemoteVoiceInteractionService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        // Only happens once the user has picked Remote as the assistant.
        AssistDiagnostics.recordReady(this)
    }
}
