package com.example.remote.speech

import android.content.SharedPreferences

/** The user's voice choices, both on by default. */
class VoiceSettings(private val prefs: SharedPreferences) {

    /** Speech to text: the microphone button and listening when the pop-up opens. */
    var inputEnabled: Boolean
        get() = prefs.getBoolean("voice_input", true)
        set(value) = prefs.edit().putBoolean("voice_input", value).apply()

    /** Text to speech: reading replies aloud. */
    var repliesEnabled: Boolean
        get() = prefs.getBoolean("spoken_replies", true)
        set(value) = prefs.edit().putBoolean("spoken_replies", value).apply()
}
