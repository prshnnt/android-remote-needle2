package com.example.remote.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import org.json.JSONObject
import java.util.Locale

/** Things handed to another app: alarms, timers, app launches and web search. */
class LaunchActions(private val context: Context) {

    fun alarm(args: JSONObject): String {
        val hour = args.optInt("hour", -1)
        val minute = args.optInt("minute", 0)
        if (hour !in 0..23 || minute !in 0..59) return "What time should the alarm be?"
        val label = args.optString("label", "Remote Alarm")
        context.launchSilently(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        )
        return String.format(Locale.US, "Alarm requested for %02d:%02d.", hour, minute)
    }

    fun timer(args: JSONObject): String {
        val seconds = args.optInt("seconds", 0)
        if (seconds !in 1..86400) return "How long should the timer be?"
        context.launchSilently(
            Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Remote Timer"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        )
        return "Timer requested for $seconds seconds."
    }

    fun gemini(): String {
        val packages = context.packageManager
        val gemini = packages.getLaunchIntentForPackage("com.google.android.apps.bard")
        if (gemini != null) {
            context.launchExternal(gemini)
            return "Opening Gemini."
        }
        val google = packages.getLaunchIntentForPackage("com.google.android.googlequicksearchbox")
            ?: return "Gemini is not installed."
        context.launchExternal(google)
        return "Gemini app not found, opening the Google app."
    }

    fun app(args: JSONObject): String {
        val query = args.optString("app_name").trim()
        if (query.isBlank()) return "Which app should I open?"

        val packages = context.packageManager
        val apps = packages.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.loadLabel(packages).toString() to it.activityInfo.packageName }

        val index = AppMatcher.bestMatch(query, apps.map { it.first })
        if (index >= 0) {
            val intent = packages.getLaunchIntentForPackage(apps[index].second)
            if (intent != null) {
                context.launchExternal(intent)
                return "Opening ${apps[index].first}."
            }
        }
        return "Could not find an app called $query."
    }

    fun webSearch(args: JSONObject): String {
        val query = args.optString("query").trim()
        if (query.isBlank()) return "What would you like me to search for?"
        val answer = WebSearchHelper.fetchSpokenAnswer(query)
        if (args.optBoolean("open_browser", false) || answer.startsWith(WebSearchHelper.NOT_FOUND_PREFIX)) {
            try {
                context.launchExternal(
                    Intent(Intent.ACTION_VIEW, Uri.parse(WebSearchHelper.buildGoogleSearchUrl(query)))
                )
            } catch (_: Exception) {
                // No browser installed; the text answer is still returned.
            }
        }
        return answer
    }
}
