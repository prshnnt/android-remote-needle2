package com.example.remote.matching

/** Small helpers for comparing spoken or typed names. */
object Text {

    /** Lower case with only letters and digits, so "Whats App" and "whatsapp" compare equal. */
    fun key(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

    fun words(value: String): List<String> =
        value.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Number of single-letter edits between two strings. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /** How many typos are forgiven for a name of this length. Short names must match exactly. */
    fun tolerance(length: Int): Int = when {
        length <= 4 -> 0
        length <= 8 -> 1
        else -> 2
    }

    /** Rough sound of a name, so "Raahul" and "Rahul" or "Ameet" and "Amit" compare equal. */
    fun phonetic(word: String): String {
        val mapped = word.lowercase().filter { it.isLetter() }
            .replace("ph", "f").replace("ck", "k")
            .replace('q', 'k').replace('c', 'k').replace('w', 'v')
        val out = StringBuilder()
        for ((i, ch) in mapped.withIndex()) {
            if (i > 0 && ch in "aeiouyh") continue
            if (out.isNotEmpty() && out.last() == ch) continue
            out.append(ch)
        }
        return out.toString()
    }
}
