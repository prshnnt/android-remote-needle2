package com.example.remote.service

import android.service.voice.VoiceInteractionService

/**
 * Makes Remote selectable under Settings > Default apps > Digital assistant app.
 * The session itself is created by [RemoteVoiceSessionService].
 */
class RemoteVoiceInteractionService : VoiceInteractionService()
