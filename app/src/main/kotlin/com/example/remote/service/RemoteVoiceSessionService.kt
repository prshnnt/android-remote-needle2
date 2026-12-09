package com.example.remote.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.widget.Toast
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

/** The pop-up closes the session itself, so Android does not take the pop-up away early. */
object AssistSessionHolder {
    @Volatile
    private var current: VoiceInteractionSession? = null

    fun set(session: VoiceInteractionSession) {
        current = session
    }

    fun clear(session: VoiceInteractionSession) {
        if (current === session) current = null
    }

    fun hide() {
        val session = current ?: return
        current = null
        try {
            session.hide()
        } catch (_: Exception) {
            // Already gone.
        }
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
        AssistSessionHolder.set(this)
        val intent = Intent(context, AssistActivity::class.java).apply {
            action = AssistActivity.ACTION_ASSISTANT_WAKE
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        val result = try {
            startAssistantActivity(intent)
            "pop-up opened"
        } catch (first: Exception) {
            try {
                context.startActivity(intent)
                "pop-up opened the fallback way after ${first.javaClass.simpleName}"
            } catch (second: Exception) {
                "pop-up could not open: ${second.javaClass.simpleName} ${second.message}"
            }
        }
        AssistDiagnostics.recordShow(context, result)
        if (!result.startsWith("pop-up opened")) {
            Toast.makeText(context, result, Toast.LENGTH_LONG).show()
        }
    }

    override fun onHide() {
        super.onHide()
        AssistSessionHolder.clear(this)
    }
}
