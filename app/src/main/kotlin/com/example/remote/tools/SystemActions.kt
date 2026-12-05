package com.example.remote.tools

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject

/** Volume, brightness, flashlight and settings screens. */
class SystemActions(private val context: Context) {

    fun volume(args: JSONObject): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val name = args.optString("stream", "media").lowercase()
        val stream = when (name) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val max = audio.getStreamMaxVolume(stream)
        val flags = AudioManager.FLAG_SHOW_UI

        return when (args.optString("action").lowercase()) {
            "mute" -> {
                audio.setStreamVolume(stream, 0, flags)
                "Muted $name volume."
            }
            "max" -> {
                audio.setStreamVolume(stream, max, flags)
                "Set $name volume to 100%."
            }
            "up" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, flags)
                "Turned $name volume up."
            }
            "down" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, flags)
                "Turned $name volume down."
            }
            else -> if (args.has("level")) {
                val percent = args.optInt("level", 50).coerceIn(0, 100)
                audio.setStreamVolume(stream, Math.round(percent * max / 100f), flags)
                "Set $name volume to $percent%."
            } else {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_SAME, flags)
                "Opened the volume panel."
            }
        }
    }

    fun brightness(args: JSONObject): String {
        val percent = args.optInt("level", 50).coerceIn(0, 100)
        if (!Settings.System.canWrite(context)) {
            context.launchExternal(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
            return "Allow Modify system settings for Remote, then try again."
        }
        val resolver = context.contentResolver
        Settings.System.putInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS, Math.round(percent * 255 / 100f).coerceIn(1, 255)
        )
        return "Screen brightness set to $percent%."
    }

    fun flashlight(args: JSONObject): String {
        val enabled = args.optBoolean("enabled", true)
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "No flashlight found."
        manager.setTorchMode(id, enabled)
        return if (enabled) "Flashlight on." else "Flashlight off."
    }

    fun openSettings(args: JSONObject): String {
        val section = args.optString("section", "main").lowercase()
        val action = when (section) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "assistant" -> Settings.ACTION_VOICE_INPUT_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        context.launchExternal(Intent(action))
        return "Opened $section settings."
    }
}
