package com.example.remote.engine

import org.json.JSONObject

data class ToolCall(
    val name: String,
    val arguments: JSONObject
)

/** What Needle 2 decided for one prompt. [error] is set when it could not decide at all. */
data class NeedleResult(
    val functionCalls: List<ToolCall> = emptyList(),
    val reasoning: String = "",
    val confidence: Double = 0.0,
    val error: String? = null
) {
    val success: Boolean
        get() = error == null
}
