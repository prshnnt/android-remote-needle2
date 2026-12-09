package com.example.remote.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.example.remote.R
import com.example.remote.media.MediaItem
import com.example.remote.media.formatDuration
import com.example.remote.tools.AudioRecorderManager
import com.example.remote.tools.CaptureActions

/** Builds the cards shown in the chat for a running recording and for saved photos and recordings. */
class MediaCards(private val activity: Activity, private val capture: CaptureActions) {

    /** [onStop] runs when the user taps Stop; the caller saves the recording off the main thread. */
    fun recording(onStop: () -> Unit): RecordingCard {
        val view = LayoutInflater.from(activity).inflate(R.layout.card_recording, null)
        return RecordingCard(view, capture.recorder, onStop)
    }

    fun file(item: MediaItem): View {
        val view = LayoutInflater.from(activity).inflate(R.layout.card_file, null)
        val thumb = view.findViewById<ImageView>(R.id.fileThumb)
        val action = view.findViewById<TextView>(R.id.fileAction)
        val whenText = DateUtils.formatDateTime(
            activity, item.createdAt,
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
        )
        view.findViewById<TextView>(R.id.fileName).text = item.name

        val meta = when (item.kind) {
            MediaItem.Kind.PHOTO -> "Photo · $whenText"
            MediaItem.Kind.AUDIO -> "Recording · ${formatDuration(item.durationMs)} · $whenText"
        }
        view.findViewById<TextView>(R.id.fileMeta).text =
            if (item.uri.isEmpty()) "$meta\n${item.path}" else meta

        if (item.kind == MediaItem.Kind.AUDIO) {
            thumb.setImageResource(R.drawable.ic_mic)
            thumb.setColorFilter(activity.getColor(R.color.accent))
        } else if (item.uri.isNotEmpty()) {
            loadThumbnail(thumb, item.uri)
        }

        if (item.uri.isEmpty()) {
            // Saved privately only, so no other app can be handed the file.
            action.visibility = View.GONE
        } else if (item.kind == MediaItem.Kind.AUDIO) {
            action.setText(R.string.play)
            action.setOnClickListener { togglePlayback(item, action) }
        } else {
            action.setText(R.string.open)
            action.setOnClickListener { openFile(item) }
        }
        return view
    }

    private fun togglePlayback(item: MediaItem, action: TextView) {
        val wasPlaying = AudioPlayback.isPlaying(item.uri)
        val started = AudioPlayback.toggle(activity, item.uri) { action.setText(R.string.play) }
        action.setText(if (started) R.string.stop else R.string.play)
        if (!wasPlaying && !started) {
            Toast.makeText(activity, "Could not play this recording. It may have been deleted.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openFile(item: MediaItem) {
        val mime = if (item.kind == MediaItem.Kind.PHOTO) "image/jpeg" else "audio/mp4"
        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(item.uri), mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) {
            Toast.makeText(activity, "No app could open this file. It may have been deleted.", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadThumbnail(target: ImageView, uri: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        target.scaleType = ImageView.ScaleType.CENTER_CROP
        Thread {
            val bitmap = try {
                activity.contentResolver.loadThumbnail(Uri.parse(uri), Size(200, 200), null)
            } catch (_: Exception) {
                null
            }
            if (bitmap != null) target.post { target.setImageBitmap(bitmap) }
        }.start()
    }
}

/** The live card for a recording: shows the time and has Pause/Resume and Stop. */
class RecordingCard(
    val view: View,
    private val recorder: AudioRecorderManager,
    private val onStop: () -> Unit
) {
    private val dot = view.findViewById<TextView>(R.id.recDot)
    private val title = view.findViewById<TextView>(R.id.recTitle)
    private val time = view.findViewById<TextView>(R.id.recTime)
    private val hint = view.findViewById<View>(R.id.recHint)
    private val buttons = view.findViewById<View>(R.id.recButtons)
    private val pause = view.findViewById<TextView>(R.id.recPause)
    private val stop = view.findViewById<TextView>(R.id.recStop)

    private val tick = object : Runnable {
        override fun run() {
            time.text = formatDuration(recorder.elapsedMs())
            if (recorder.state == AudioRecorderManager.State.RECORDING) view.postDelayed(this, 500)
        }
    }

    init {
        pause.setOnClickListener {
            if (recorder.state == AudioRecorderManager.State.RECORDING) recorder.pause() else recorder.resume()
        }
        stop.setOnClickListener {
            stop.isEnabled = false
            pause.isEnabled = false
            onStop()
        }
        render(recorder.state)
    }

    fun render(state: AudioRecorderManager.State) {
        view.removeCallbacks(tick)
        val context = view.context
        when (state) {
            AudioRecorderManager.State.RECORDING -> {
                dot.setTextColor(context.getColor(R.color.error_text))
                title.setText(R.string.recording_active)
                pause.setText(R.string.pause)
                buttons.visibility = View.VISIBLE
                hint.visibility = View.VISIBLE
                view.post(tick)
            }
            AudioRecorderManager.State.PAUSED -> {
                dot.setTextColor(context.getColor(R.color.text_secondary))
                title.setText(R.string.recording_paused)
                pause.setText(R.string.resume)
                buttons.visibility = View.VISIBLE
                hint.visibility = View.VISIBLE
                time.text = formatDuration(recorder.elapsedMs())
            }
            AudioRecorderManager.State.IDLE -> {
                // The last time shown stays as the length of the finished recording.
                dot.setTextColor(context.getColor(R.color.text_secondary))
                title.setText(R.string.recording_finished)
                buttons.visibility = View.GONE
                hint.visibility = View.GONE
            }
        }
    }
}
