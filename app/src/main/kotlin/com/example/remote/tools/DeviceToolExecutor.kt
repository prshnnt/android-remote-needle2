package com.example.remote.tools

import android.content.Context
import com.example.remote.matching.AliasStore
import com.example.remote.media.MediaLog
import org.json.JSONObject

/** Routes a tool call to the matching action group. [execute] must run off the main thread. */
class DeviceToolExecutor(context: Context, aliases: AliasStore, mediaLog: MediaLog) {

    private val system = SystemActions(context)
    private val contacts = ContactActions(context, aliases)
    private val launcher = LaunchActions(context, aliases)
    val capture = CaptureActions(context, mediaLog)

    /** The question to ask before running this tool, or null when none is needed. Off the main thread. */
    fun confirmation(toolName: String, args: JSONObject): String? = when (toolName) {
        "call_contact", "send_sms" -> contacts.confirmation(toolName, args)
        else -> null
    }

    fun execute(toolName: String, args: JSONObject): String {
        return try {
            when (toolName) {
                "set_volume" -> system.volume(args)
                "set_brightness" -> system.brightness(args)
                "toggle_flashlight" -> system.flashlight(args)
                "open_settings" -> system.openSettings(args)
                "take_screenshot" -> capture.screenshot()
                "take_photo" -> capture.photo(args)
                "record_audio" -> capture.recording(args)
                "call_contact" -> contacts.call(args)
                "send_sms" -> contacts.sms(args)
                "set_alarm" -> launcher.alarm(args)
                "set_timer" -> launcher.timer(args)
                "open_gemini" -> launcher.gemini()
                "open_app" -> launcher.app(args)
                "web_search" -> launcher.webSearch(args)
                else -> "Unknown device tool: $toolName"
            }
        } catch (e: Exception) {
            "$toolName failed: ${e.message}"
        }
    }
}
