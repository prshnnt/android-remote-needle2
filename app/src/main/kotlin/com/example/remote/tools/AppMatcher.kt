package com.example.remote.tools

import com.example.remote.matching.Text

/** Picks the installed app whose label best matches a spoken name. Case and spacing do not matter. */
object AppMatcher {

    private val LEADING = setOf("the", "my", "open", "launch")
    private val TRAILING = setOf("app", "apps", "application")

    /** "the Gallery app" becomes "gallery". */
    fun clean(query: String): String {
        val words = Text.words(query).toMutableList()
        while (words.size > 1 && words.first() in LEADING) words.removeAt(0)
        while (words.size > 1 && words.last() in TRAILING) words.removeAt(words.size - 1)
        return if (words.isEmpty()) query.trim() else words.joinToString(" ")
    }

    fun exactIndex(query: String, labels: List<String>): Int {
        val wanted = Text.key(query)
        if (wanted.isEmpty()) return -1
        return labels.indexOfFirst { Text.key(it) == wanted }
    }

    fun bestMatch(query: String, labels: List<String>): Int {
        val wanted = Text.key(query)
        if (wanted.isEmpty()) return -1
        val names = labels.map { Text.key(it) }

        var index = names.indexOfFirst { it == wanted }
        if (index < 0 && wanted.length >= 2) index = names.indexOfFirst { it.startsWith(wanted) }
        if (index < 0 && wanted.length >= 3) index = names.indexOfFirst { it.contains(wanted) }
        // "google chrome" should still find "Chrome".
        if (index < 0) index = names.indexOfFirst { it.length >= 3 && wanted.endsWith(it) }
        if (index < 0) index = closest(wanted, names)
        return index
    }

    /** The label a typo or two away, for example a recogniser writing "snapchatt". */
    private fun closest(wanted: String, names: List<String>): Int {
        val tolerance = Text.tolerance(wanted.length)
        if (tolerance == 0) return -1
        var best = -1
        var bestDistance = tolerance + 1
        names.forEachIndexed { i, name ->
            if (name.length >= 4) {
                val d = Text.distance(wanted, name)
                if (d < bestDistance) {
                    best = i
                    bestDistance = d
                }
            }
        }
        return best
    }
}
