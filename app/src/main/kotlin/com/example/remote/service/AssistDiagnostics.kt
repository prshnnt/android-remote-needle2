package com.example.remote.service

import android.content.Context
import android.text.format.DateUtils

/**
 * Remembers what happened the last time Android used Remote as the assistant, so Settings can show
 * whether the problem is selection, the gesture itself, or opening the pop-up.
 */
object AssistDiagnostics {

    private const val PREFS = "remote"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Android connected to the assistant service, which only happens once Remote is selected. */
    fun recordReady(context: Context) {
        prefs(context).edit().putLong("assist_ready_at", System.currentTimeMillis()).apply()
    }

    /** The gesture reached Remote; [result] says whether the pop-up could be opened. */
    fun recordShow(context: Context, result: String) {
        prefs(context).edit()
            .putLong("assist_shown_at", System.currentTimeMillis())
            .putString("assist_result", result)
            .apply()
    }

    fun summary(context: Context): String {
        val p = prefs(context)
        val ready = p.getLong("assist_ready_at", 0L)
        val shown = p.getLong("assist_shown_at", 0L)
        val first = if (ready == 0L) {
            "Android has not connected to Remote yet."
        } else {
            "Android connected at ${time(context, ready)}."
        }
        val second = if (shown == 0L) {
            "No gesture received yet."
        } else {
            "Gesture at ${time(context, shown)}: ${p.getString("assist_result", "")}."
        }
        return "$first $second"
    }

    private fun time(context: Context, millis: Long): String =
        DateUtils.formatDateTime(
            context, millis, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
        )
}
