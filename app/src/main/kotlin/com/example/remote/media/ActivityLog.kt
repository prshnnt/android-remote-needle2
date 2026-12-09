package com.example.remote.media

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

data class ActivityEntry(
    val id: String,
    val toolName: String,
    val title: String,
    val detail: String,
    val status: String,
    val isSuccess: Boolean,
    val createdAt: Long
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("toolName", toolName)
        .put("title", title)
        .put("detail", detail)
        .put("status", status)
        .put("isSuccess", isSuccess)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(json: JSONObject): ActivityEntry? = try {
            ActivityEntry(
                id = json.getString("id"),
                toolName = json.optString("toolName", "tool"),
                title = json.getString("title"),
                detail = json.optString("detail"),
                status = json.optString("status", "Done"),
                isSuccess = json.optBoolean("isSuccess", true),
                createdAt = json.getLong("createdAt")
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** Persistent log of assistant tool executions shown in Settings -> Activity History. */
class ActivityLog(context: Context) {

    private val file = File(context.filesDir, "activity_log.json")
    private val entries = mutableListOf<ActivityEntry>()
    private val listeners = CopyOnWriteArrayList<(ActivityEntry) -> Unit>()

    init {
        load()
    }

    fun addListener(listener: (ActivityEntry) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (ActivityEntry) -> Unit) {
        listeners.remove(listener)
    }

    fun record(
        toolName: String,
        title: String,
        detail: String,
        status: String = "Done",
        isSuccess: Boolean = true
    ) {
        val entry = ActivityEntry(
            id = "${System.currentTimeMillis()}_${entries.size}",
            toolName = toolName,
            title = title,
            detail = detail,
            status = status,
            isSuccess = isSuccess,
            createdAt = System.currentTimeMillis()
        )
        synchronized(this) {
            entries.add(entry)
            while (entries.size > MAX_ENTRIES) entries.removeAt(0)
            save()
        }
        for (listener in listeners) listener(entry)
    }

    /** Newest first. */
    @Synchronized
    fun recent(limit: Int = 20): List<ActivityEntry> = entries.takeLast(limit).asReversed()

    @Synchronized
    fun count(): Int = entries.size

    private fun load() {
        try {
            if (!file.exists()) return
            val array = JSONArray(file.readText())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { ActivityEntry.fromJson(it) }?.let { entries.add(it) }
            }
        } catch (_: Exception) {
            // Start fresh if log is unreadable.
        }
    }

    private fun save() {
        try {
            val array = JSONArray()
            entries.forEach { array.put(it.toJson()) }
            file.writeText(array.toString())
        } catch (_: Exception) {
            // Keep in-memory log if storage write fails.
        }
    }

    private companion object {
        const val MAX_ENTRIES = 100
    }
}
