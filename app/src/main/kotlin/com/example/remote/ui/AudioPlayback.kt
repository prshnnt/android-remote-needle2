package com.example.remote.ui

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri

/** Plays one recording at a time from the chat. Use on the main thread. */
object AudioPlayback {

    private var player: MediaPlayer? = null
    private var playingUri: String? = null
    private var onEnded: (() -> Unit)? = null

    fun isPlaying(uri: String): Boolean = playingUri == uri

    /** Starts [uri], or stops it if it is already playing. Returns true when playback started. */
    fun toggle(context: Context, uri: String, onEnded: () -> Unit): Boolean {
        if (playingUri == uri) {
            stop()
            return false
        }
        stop()
        return try {
            val created = MediaPlayer()
            created.setDataSource(context, Uri.parse(uri))
            created.setOnCompletionListener { stop() }
            created.prepare()
            created.start()
            player = created
            playingUri = uri
            this.onEnded = onEnded
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        val current = player
        val callback = onEnded
        player = null
        playingUri = null
        onEnded = null
        try {
            current?.stop()
        } catch (_: Exception) {
        }
        current?.release()
        callback?.invoke()
    }
}
