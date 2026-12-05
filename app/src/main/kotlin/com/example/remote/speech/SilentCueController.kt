package com.example.remote.speech

import android.content.Context
import android.media.AudioManager

/**
 * Temporarily mutes notification/system/ring/alarm tones during screenshot capture,
 * photo capture, and speech-to-text microphone start so chime/shutter sounds do not play.
 *
 * Note: Many Android OEM builds (especially in India/Japan/Korea) enforce camera shutter
 * audio at the native camera HAL/MediaActionSound level regardless of stream volume.
 */
class SilentCueController(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private data class SavedStream(
        val streamType: Int,
        val volume: Int,
        val wasMuted: Boolean
    )

    fun <T> runSilently(
        muteMedia: Boolean = false,
        block: () -> T
    ): T {
        val am = audioManager ?: return block()
        val streams = buildList {
            add(AudioManager.STREAM_SYSTEM)
            add(AudioManager.STREAM_NOTIFICATION)
            add(AudioManager.STREAM_RING)
            add(AudioManager.STREAM_ALARM)
            if (muteMedia) add(AudioManager.STREAM_MUSIC)
        }.distinct()

        val saved = streams.map { stream ->
            val vol = try {
                am.getStreamVolume(stream)
            } catch (_: Exception) {
                0
            }
            val muted = try {
                am.isStreamMute(stream)
            } catch (_: Exception) {
                false
            }
            SavedStream(stream, vol, muted)
        }

        try {
            for (s in saved) {
                try {
                    am.adjustStreamVolume(s.streamType, AudioManager.ADJUST_MUTE, 0)
                } catch (_: Exception) {
                }
                try {
                    am.setStreamVolume(s.streamType, 0, 0)
                } catch (_: Exception) {
                }
            }
            return block()
        } finally {
            for (s in saved) {
                try {
                    if (s.volume > 0) {
                        am.setStreamVolume(s.streamType, s.volume, 0)
                    }
                    if (!s.wasMuted) {
                        am.adjustStreamVolume(s.streamType, AudioManager.ADJUST_UNMUTE, 0)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }
}
