package com.example.remote.agent

/**
 * Tidies a prompt before Needle 2 sees it. The small model is thrown by lower-case names
 * ("open snapchat" fails where "Open Snapchat" works), so names are given capital letters.
 */
object PromptCleaner {

    private val spaces = Regex("\\s+")
    private val wake = Regex("^(?:hey|ok|okay)\\s+(?:remote|assistant)\\b[,\\s]*", RegexOption.IGNORE_CASE)
    private val polite = Regex(
        "^(?:please|kindly|can you|could you|would you|will you)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val targeted = Regex("^(open|launch|start|call|dial|phone|ring)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val compound = Regex("\\s(?:and|then|also)\\s|,", RegexOption.IGNORE_CASE)

    /** "text ravi saying hi": the verb, the name, then the separator and message. */
    val messaging = Regex(
        "^(send\\s+(?:an?\\s+)?(?:sms|text|message)\\s+to|text|message|sms)\\s+(.+?)" +
            "((?:\\s+(?:saying|that says|that)\\s+|\\s*:\\s*).+)$",
        RegexOption.IGNORE_CASE
    )

    fun clean(raw: String): String {
        var text = raw.trim().replace(spaces, " ").trimEnd('.', '!', '?', ',', ';').trim()
        text = wake.replace(text, "")
        while (true) {
            val next = polite.replace(text, "")
            if (next == text) break
            text = next
        }
        if (text.isEmpty()) return text

        val sms = messaging.find(text)
        val target = targeted.find(text)
        text = when {
            sms != null -> "${sms.groupValues[1]} ${titleCase(sms.groupValues[2])}${sms.groupValues[3]}"
            // "call mom and open YouTube" is two requests: leave it for Needle as it was said.
            target != null && !compound.containsMatchIn(text) ->
                "${target.groupValues[1]} ${titleCase(target.groupValues[2])}"
            else -> text
        }
        return text.replaceFirstChar { it.uppercase() }
    }

    private fun titleCase(value: String): String =
        value.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
}
