package com.example.remote.agent

/** Spots informational questions, which are answered from the web when Needle picks no tool. */
object Questions {

    private val opening = Regex(
        "^(who|what|what's|whats|when|where|why|how|which|is|are|was|were|does|did|define|tell me about)\\b",
        RegexOption.IGNORE_CASE
    )

    fun isQuestion(prompt: String): Boolean = opening.containsMatchIn(prompt.trim())
}
