package com.example.remote.tools

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import com.example.remote.service.DeviceControlAccessibilityService
import com.example.remote.service.RecordingService
import com.example.remote.speech.SilentCueController
import org.json.JSONObject
import java.io.File

/** Screenshot, photo and audio recording. */
class CaptureActions(private val context: Context) {

    private val recorder = AudioRecorderManager(context)
    private val silentCue = SilentCueController(context)

    /** Lets the UI get itself off screen before a screenshot is taken. */
    @Volatile
    var beforeScreenshot: (() -> Unit)? = null

    fun screenshot(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "Screenshots need Android 9 or newer."
        val service = DeviceControlAccessibilityService.instance
        if (service == null) {
            context.launchExternal(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return "Turn on Remote Device Control in Accessibility settings, then try again."
        }
        beforeScreenshot?.invoke()
        Thread.sleep(900)
        val ok = silentCue.runSilently(muteMedia = false) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        }
        return if (ok) "Screenshot captured." else "Screenshot failed."
    }

    fun photo(args: JSONObject): String {
        if (!context.hasPermission(Manifest.permission.CAMERA)) return "Camera permission is required."
        return silentCue.runSilently(muteMedia = false) {
            PhotoCapture.capture(context, args.optBoolean("front_camera", false))
        }
    }

    fun recording(args: JSONObject): String {
        if (args.optString("action", "start").lowercase() == "stop") return stopRecording()
        if (!context.hasPermission(Manifest.permission.RECORD_AUDIO)) return "Microphone permission is required."

        // Start the service only once recording works: a foreground service that is
        // stopped before it calls startForeground crashes the app.
        return recorder.startRecording().fold(
            onSuccess = {
                context.startForegroundService(Intent(context, RecordingService::class.java))
                "Recording audio. Say stop recording, or tap Stop in the notification."
            },
            onFailure = { "Failed to start recording: ${it.message}" }
        )
    }

    fun stopRecording(): String {
        val result = recorder.stopRecording()
        context.stopService(Intent(context, RecordingService::class.java))
        return result.fold(
            onSuccess = { file ->
                if (file == null) "No active recording to stop." else "Recording saved to ${publish(file)}."
            },
            onFailure = { "Error stopping recording: ${it.message}" }
        )
    }

    /** Copies a recording into the shared Music folder so other apps can see it. */
    private fun publish(file: File): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return file.absolutePath
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Remote")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return file.absolutePath
            val stream = resolver.openOutputStream(uri) ?: return file.absolutePath
            stream.use { out -> file.inputStream().use { it.copyTo(out) } }
            "Music/Remote/${file.name}"
        } catch (_: Exception) {
            file.absolutePath
        }
    }
}
