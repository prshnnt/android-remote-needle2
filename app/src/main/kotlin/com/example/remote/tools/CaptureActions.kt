package com.example.remote.tools

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import com.example.remote.media.MediaItem
import com.example.remote.media.MediaLog
import com.example.remote.media.formatDuration
import com.example.remote.service.DeviceControlAccessibilityService
import com.example.remote.service.RecordingService
import com.example.remote.speech.SilentCueController
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Screenshot, photo and audio recording. */
class CaptureActions(private val context: Context, private val mediaLog: MediaLog) {

    val recorder = AudioRecorderManager(context)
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
            PhotoCapture.capture(context, args.optBoolean("front_camera", false), mediaLog)
        }
    }

    fun recording(args: JSONObject): String = when (args.optString("action", "start").lowercase()) {
        "stop" -> stopRecording()
        "pause" -> pauseRecording()
        "resume", "continue" -> resumeRecording()
        else -> startRecording()
    }

    private fun startRecording(): String {
        if (recorder.state != AudioRecorderManager.State.IDLE) {
            return "Already recording (${formatDuration(recorder.elapsedMs())}). Use the controls in the chat."
        }
        if (!context.hasPermission(Manifest.permission.RECORD_AUDIO)) return "Microphone permission is required."

        // Start the service only once recording works: a foreground service that is
        // stopped before it calls startForeground crashes the app.
        return recorder.start().fold(
            onSuccess = {
                context.startForegroundService(Intent(context, RecordingService::class.java))
                "Recording started. Pause or stop it from the card in the chat, or say stop recording."
            },
            onFailure = { "Failed to start recording: ${it.message}" }
        )
    }

    fun pauseRecording(): String = when {
        recorder.state == AudioRecorderManager.State.IDLE -> "No recording is running."
        recorder.pause() -> "Recording paused at ${formatDuration(recorder.elapsedMs())}."
        else -> "Could not pause the recording."
    }

    fun resumeRecording(): String = when {
        recorder.state == AudioRecorderManager.State.IDLE -> "No recording is running."
        recorder.resume() -> "Recording resumed."
        else -> "Could not resume the recording."
    }

    fun stopRecording(): String {
        val result = recorder.stop()
        context.stopService(Intent(context, RecordingService::class.java))
        return result.fold(
            onSuccess = { done ->
                if (done == null) "No active recording to stop." else "Recording saved: ${saveRecording(done)}"
            },
            onFailure = { "Error stopping recording: ${it.message}" }
        )
    }

    /** Pauses a running recording so the speech recogniser can use the microphone. */
    fun pauseForVoice(): Boolean =
        recorder.state == AudioRecorderManager.State.RECORDING && recorder.pause(auto = true)

    fun resumeAfterVoice() {
        recorder.resumeIfAutoPaused()
    }

    private fun saveRecording(done: AudioRecorderManager.Finished): String {
        val file = done.file
        val uri = publish(file)
        mediaLog.add(
            MediaItem(
                id = UUID.randomUUID().toString(),
                kind = MediaItem.Kind.AUDIO,
                name = file.name,
                uri = uri?.toString() ?: "",
                createdAt = System.currentTimeMillis(),
                durationMs = done.durationMs,
                path = if (uri == null) file.absolutePath else ""
            )
        )
        // The shared copy is the one to keep; do not leave a second one behind.
        if (uri != null) file.delete()
        val where = if (uri != null) "Music/Remote/${file.name}" else file.absolutePath
        return "$where (${formatDuration(done.durationMs)})"
    }

    /** Copies a recording into the shared Music folder so other apps can see it. */
    private fun publish(file: File): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Remote")
            }
            uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val stream = resolver.openOutputStream(uri) ?: throw IllegalStateException("No output stream")
            stream.use { out -> file.inputStream().use { it.copyTo(out) } }
            uri
        } catch (_: Exception) {
            uri?.let {
                try {
                    resolver.delete(it, null, null)
                } catch (_: Exception) {
                }
            }
            null
        }
    }
}
