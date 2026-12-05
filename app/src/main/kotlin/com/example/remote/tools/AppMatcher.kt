package com.example.remote.tools

/** Picks the installed app whose label best matches a spoken name. */
object AppMatcher {

    fun bestMatch(query: String, labels: List<String>): Int {
        val wanted = normalize(query)
        if (wanted.isEmpty()) return -1
        val names = labels.map { normalize(it) }

        var index = names.indexOfFirst { it == wanted }
        if (index < 0) index = names.indexOfFirst { it.startsWith(wanted) }
        if (index < 0) index = names.indexOfFirst { it.contains(wanted) }
        // "google chrome" should still find "Chrome".
        if (index < 0) index = names.indexOfFirst { it.length >= 3 && wanted.endsWith(it) }
        return index
    }

    private fun normalize(value: String): String =
        value.lowercase().filter { it.isLetterOrDigit() }
}
