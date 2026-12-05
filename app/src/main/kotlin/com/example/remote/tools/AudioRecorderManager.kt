package com.example.remote.tools

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app microphone recorder so "record audio" / "stop recording" works reliably
 * without depending on OEM voice recorder apps.
 */
class AudioRecorderManager(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    val isRecording: Boolean
        get() = recorder != null

    fun startRecording(): Result<File> {
        if (recorder != null) {
            return Result.success(currentFile ?: File(context.filesDir, "recording.m4a"))
        }
        return try {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply {
                mkdirs()
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(dir, "rec_$stamp.m4a")

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }

            recorder = rec
            currentFile = outFile
            Result.success(outFile)
        } catch (e: Exception) {
            releaseRecorder()
            Result.failure(e)
        }
    }

    fun stopRecording(): Result<File?> {
        val rec = recorder ?: return Result.success(null)
        val saved = currentFile
        return try {
            rec.stop()
            releaseRecorder()
            Result.success(saved)
        } catch (e: Exception) {
            releaseRecorder()
            Result.failure(e)
        }
    }

    fun releaseRecorder() {
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
    }
}
