package com.example.remote.tools

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Gets a short plain-text answer from DuckDuckGo's instant answers or Wikipedia,
 * so the assistant can read it aloud.
 */
object WebSearchHelper {

    const val NOT_FOUND_PREFIX = "I couldn't find"

    fun fetchSpokenAnswer(query: String): String {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return "No search query provided."
        return fetchDuckDuckGo(cleaned)
            ?: fetchWikipedia(cleaned)
            ?: "$NOT_FOUND_PREFIX a short answer for $cleaned. Opening web search results."
    }

    fun buildGoogleSearchUrl(query: String): String =
        "https://www.google.com/search?q=" + encode(query)

    fun buildDuckDuckGoUrl(query: String): String =
        "https://api.duckduckgo.com/?q=" + encode(query) + "&format=json&no_html=1&skip_disambig=1"

    fun buildWikipediaUrl(query: String): String =
        "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1" +
            "&prop=extracts&exintro=1&explaintext=1&exsentences=3&gsrsearch=" + encode(query)

    private fun encode(value: String): String = URLEncoder.encode(value.trim(), "UTF-8")

    private fun fetchDuckDuckGo(query: String): String? {
        return try {
            val obj = JSONObject(httpGet(buildDuckDuckGoUrl(query)) ?: return null)
            listOf("Answer", "AbstractText", "Definition")
                .map { obj.optString(it, "").trim() }
                .firstOrNull { it.isNotBlank() && !it.startsWith("{") }
                ?.let { trimForSpeech(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchWikipedia(query: String): String? {
        return try {
            parseWikipedia(httpGet(buildWikipediaUrl(query)) ?: return null)
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseWikipedia(raw: String): String? {
        val pages = JSONObject(raw).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val keys = pages.keys()
        if (!keys.hasNext()) return null
        val extract = pages.optJSONObject(keys.next())?.optString("extract", "")?.trim() ?: ""
        return if (extract.isBlank()) null else trimForSpeech(extract)
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            setRequestProperty("User-Agent", "RemoteNeedleAssistant/1.0")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun trimForSpeech(text: String, maxChars: Int = 340): String {
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        if (singleLine.length <= maxChars) return singleLine
        val cut = singleLine.substring(0, maxChars)
        val lastPeriod = cut.lastIndexOf('.')
        return if (lastPeriod > maxChars / 2) cut.substring(0, lastPeriod + 1) else "$cut..."
    }
}
