package com.example.remote.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.example.remote.ui.AssistActivity

/**
 * Triggered by the assistant gesture (long-press Home or Power, corner swipe).
 * Opens the assistant pop-up.
 */
class RemoteVoiceSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return RemoteVoiceSession(this)
    }
}

class RemoteVoiceSession(context: Context) : VoiceInteractionSession(context) {
    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        // The pop-up activity is the UI; the session needs no window of its own.
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, AssistActivity::class.java).apply {
            action = AssistActivity.ACTION_ASSISTANT_WAKE
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        try {
            startAssistantActivity(intent)
        } catch (_: Exception) {
            context.startActivity(intent)
        }
        hide()
    }
}
