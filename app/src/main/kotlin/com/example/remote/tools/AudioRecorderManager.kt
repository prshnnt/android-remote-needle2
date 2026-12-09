package com.example.remote.tools

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-app microphone recorder so "record audio" / "stop recording" works reliably
 * without depending on OEM voice recorder apps. Can be paused and resumed.
 */
class AudioRecorderManager(private val context: Context) {

    enum class State { IDLE, RECORDING, PAUSED }

    class Finished(val file: File, val durationMs: Long)

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var segmentStart = 0L
    private var accumulated = 0L

    /** True when the recording was paused by the app so the microphone could be used for a command. */
    private var autoPaused = false
    private val listeners = CopyOnWriteArrayList<(State) -> Unit>()

    @Volatile
    var state: State = State.IDLE
        private set

    fun addListener(listener: (State) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (State) -> Unit) {
        listeners.remove(listener)
    }

    private fun setState(newState: State) {
        state = newState
        for (listener in listeners) listener(newState)
    }

    /** Time recorded so far, not counting pauses. */
    @Synchronized
    fun elapsedMs(): Long = when (state) {
        State.IDLE -> 0L
        State.PAUSED -> accumulated
        State.RECORDING -> accumulated + (SystemClock.elapsedRealtime() - segmentStart)
    }

    @Synchronized
    fun start(): Result<File> {
        val existing = currentFile
        if (state != State.IDLE && existing != null) return Result.success(existing)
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
            accumulated = 0L
            segmentStart = SystemClock.elapsedRealtime()
            autoPaused = false
            setState(State.RECORDING)
            Result.success(outFile)
        } catch (e: Exception) {
            releaseRecorder()
            Result.failure(e)
        }
    }

    /** [auto] marks a pause made only to free the microphone; see [resumeIfAutoPaused]. */
    @Synchronized
    fun pause(auto: Boolean = false): Boolean {
        val rec = recorder ?: return false
        if (state == State.PAUSED) {
            // The user asked for a pause that the app had already made: keep it.
            if (!auto) autoPaused = false
            return true
        }
        if (state != State.RECORDING) return false
        return try {
            rec.pause()
            accumulated += SystemClock.elapsedRealtime() - segmentStart
            autoPaused = auto
            setState(State.PAUSED)
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun resume(): Boolean = resumeInternal()

    /** Resumes only a pause the app made itself, never one the user chose. */
    @Synchronized
    fun resumeIfAutoPaused(): Boolean = state == State.PAUSED && autoPaused && resumeInternal()

    private fun resumeInternal(): Boolean {
        val rec = recorder ?: return false
        if (state == State.RECORDING) return true
        if (state != State.PAUSED) return false
        return try {
            rec.resume()
            segmentStart = SystemClock.elapsedRealtime()
            autoPaused = false
            setState(State.RECORDING)
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun stop(): Result<Finished?> {
        val rec = recorder ?: return Result.success(null)
        val file = currentFile
        val duration = elapsedMs()
        var failure: Exception? = null
        try {
            rec.stop()
        } catch (e: Exception) {
            failure = e
        }
        releaseRecorder()
        currentFile = null
        accumulated = 0L
        autoPaused = false
        setState(State.IDLE)
        if (failure != null) {
            file?.delete()
            return Result.failure(failure)
        }
        return Result.success(file?.let { Finished(it, duration) })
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
