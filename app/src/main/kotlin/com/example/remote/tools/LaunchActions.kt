package com.example.remote.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import com.example.remote.matching.AliasStore
import com.example.remote.matching.AppAlias
import com.example.remote.matching.BuiltInAliases
import org.json.JSONObject
import java.util.Locale

/** Things handed to another app: alarms, timers, app launches and web search. */
class LaunchActions(private val context: Context, private val aliases: AliasStore) {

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

    /**
     * Order: the user's own shortcut, an app with exactly that name, the phone's default app for
     * everyday names like "gallery", then the closest label.
     */
    fun app(args: JSONObject): String {
        val spoken = args.optString("app_name").trim()
        if (spoken.isBlank()) return "Which app should I open?"

        val query = AppMatcher.clean(aliases.book().userTarget(spoken) ?: spoken)
        val apps = InstalledApps.launchable(context)
        val labels = apps.map { it.first }

        fun openAt(index: Int): String? {
            val intent = context.packageManager.getLaunchIntentForPackage(apps[index].second) ?: return null
            context.launchExternal(intent)
            return "Opening ${apps[index].first}."
        }

        val exact = AppMatcher.exactIndex(query, labels)
        if (exact >= 0) openAt(exact)?.let { return it }

        BuiltInAliases.appFor(query)?.let { alias ->
            defaultApp(alias)?.let { return it }
            for (label in alias.labels) {
                val index = AppMatcher.exactIndex(label, labels)
                if (index >= 0) openAt(index)?.let { return it }
            }
        }

        val best = AppMatcher.bestMatch(query, labels)
        if (best >= 0) openAt(best)?.let { return it }
        return "Could not find an app called $spoken."
    }

    /** Opens the phone's default app of this kind, unless several apps compete for it. */
    private fun defaultApp(alias: AppAlias): String? {
        val packages = context.packageManager
        val intent = when {
            alias.category != null -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, alias.category)
            alias.action != null -> Intent(alias.action)
            else -> return null
        }
        val info = packages.resolveActivity(intent.selector ?: intent, 0)?.activityInfo ?: return null
        // "android" is the chooser: no default has been picked, so fall back to names.
        if (info.packageName == "android") return null
        context.launchExternal(intent)
        return "Opening ${info.loadLabel(packages)}."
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
