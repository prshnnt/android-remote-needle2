package com.example.remote

import com.example.remote.agent.QuickCommands
import com.example.remote.media.MediaItem
import com.example.remote.media.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureTest {

    private fun recordAction(prompt: String): String? =
        QuickCommands.parse(prompt)?.takeIf { it.name == "record_audio" }?.arguments?.getString("action")

    @Test
    fun recordingControlsAreUnderstood() {
        assertEquals("start", recordAction("start recording"))
        assertEquals("start", recordAction("record audio"))
        assertEquals("start", recordAction("record"))
        assertEquals("pause", recordAction("pause recording"))
        assertEquals("resume", recordAction("resume the recording"))
        assertEquals("stop", recordAction("stop recording"))
        assertEquals("stop", recordAction("Stop my voice recording."))
    }

    @Test
    fun recordingCombinedWithOtherThingsGoesToNeedle() {
        assertNull(QuickCommands.parse("start recording and take a photo"))
    }

    @Test
    fun listsCapturesByKind() {
        fun kind(prompt: String) = QuickCommands.parse(prompt)!!.let {
            assertEquals(QuickCommands.LIST_CAPTURES, it.name)
            it.arguments.getString("kind")
        }
        assertEquals("audio", kind("show my recordings"))
        assertEquals("photo", kind("show me my photos"))
        assertEquals("all", kind("show my captures"))
        assertEquals("all", kind("list files"))
    }

    @Test
    fun openingTheGalleryStillOpensTheApp() {
        assertEquals("open_app", QuickCommands.parse("open photos")!!.name)
    }

    @Test
    fun formatsDurations() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("01:05", formatDuration(65_000))
        assertEquals("1:02:05", formatDuration(3_725_000))
        assertEquals("00:00", formatDuration(-5))
    }

    @Test
    fun mediaItemsSurviveTheLogFile() {
        val item = MediaItem("id1", MediaItem.Kind.AUDIO, "rec.m4a", "content://media/1", 5L, 1200L, "")
        assertEquals(item, MediaItem.fromJson(item.toJson()))
        val photo = MediaItem("id2", MediaItem.Kind.PHOTO, "p.jpg", "", 6L, 0L, "/data/p.jpg")
        assertEquals(photo, MediaItem.fromJson(photo.toJson()))
        assertNotNull(MediaItem.fromJson(item.toJson()))
    }
}
