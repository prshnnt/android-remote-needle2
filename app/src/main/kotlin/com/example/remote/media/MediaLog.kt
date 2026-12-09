package com.example.remote.media

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** A photo or recording made by Remote. [uri] is empty when the file could only be kept privately at [path]. */
data class MediaItem(
    val id: String,
    val kind: Kind,
    val name: String,
    val uri: String,
    val createdAt: Long,
    val durationMs: Long = 0L,
    val path: String = ""
) {
    enum class Kind { PHOTO, AUDIO }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind.name)
        .put("name", name)
        .put("uri", uri)
        .put("createdAt", createdAt)
        .put("durationMs", durationMs)
        .put("path", path)

    companion object {
        fun fromJson(json: JSONObject): MediaItem? = try {
            MediaItem(
                id = json.getString("id"),
                kind = Kind.valueOf(json.getString("kind")),
                name = json.getString("name"),
                uri = json.optString("uri"),
                createdAt = json.getLong("createdAt"),
                durationMs = json.optLong("durationMs"),
                path = json.optString("path")
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** 65 seconds becomes "01:05"; an hour or more shows as "1:02:05". */
fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/** Everything Remote has recorded or photographed, kept across restarts. */
class MediaLog(context: Context) {

    private val file = File(context.filesDir, "media_log.json")
    private val items = mutableListOf<MediaItem>()
    private val listeners = CopyOnWriteArrayList<(MediaItem) -> Unit>()

    init {
        load()
    }

    fun addListener(listener: (MediaItem) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (MediaItem) -> Unit) {
        listeners.remove(listener)
    }

    fun add(item: MediaItem) {
        synchronized(this) {
            items.add(item)
            while (items.size > MAX_ITEMS) items.removeAt(0)
            save()
        }
        for (listener in listeners) listener(item)
    }

    /** Oldest first. */
    @Synchronized
    fun all(): List<MediaItem> = items.toList()

    /** The newest [limit] items of one kind (or every kind when [kind] is null), oldest first. */
    @Synchronized
    fun recent(kind: MediaItem.Kind?, limit: Int): List<MediaItem> =
        items.filter { kind == null || it.kind == kind }.takeLast(limit)

    private fun load() {
        try {
            if (!file.exists()) return
            val array = JSONArray(file.readText())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { MediaItem.fromJson(it) }?.let { items.add(it) }
            }
        } catch (_: Exception) {
            // A damaged log starts empty rather than blocking the app.
        }
    }

    private fun save() {
        try {
            val array = JSONArray()
            items.forEach { array.put(it.toJson()) }
            file.writeText(array.toString())
        } catch (_: Exception) {
            // The in-memory list still works for this session.
        }
    }

    private companion object {
        const val MAX_ITEMS = 200
    }
}
