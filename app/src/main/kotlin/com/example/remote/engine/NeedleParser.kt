package com.example.remote.engine

import org.json.JSONObject

/** Reads the JSON that the Needle 2 command line prints, ignoring any log lines around it. */
object NeedleParser {

    fun parse(raw: String): NeedleResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return NeedleResult(error = "Needle 2 gave no readable answer: ${raw.trim().take(200)}")
        }

        return try {
            val json = JSONObject(raw.substring(start, end + 1))
            val reportedError = if (json.isNull("error")) "" else json.optString("error")
            if (!json.optBoolean("success", true) || reportedError.isNotBlank()) {
                return NeedleResult(error = "Needle 2 error: ${reportedError.ifBlank { "unknown" }}")
            }
            val calls = mutableListOf<ToolCall>()
            val array = json.optJSONArray("function_calls")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val name = item.optString("name")
                    if (name.isNotBlank()) {
                        calls.add(ToolCall(name, item.optJSONObject("arguments") ?: JSONObject()))
                    }
                }
            }
            NeedleResult(
                functionCalls = calls,
                reasoning = json.optString("reasoning"),
                confidence = json.optDouble("confidence", 0.0)
            )
        } catch (e: Exception) {
            NeedleResult(error = "Could not read Needle 2 output: ${e.message}")
        }
    }
}
