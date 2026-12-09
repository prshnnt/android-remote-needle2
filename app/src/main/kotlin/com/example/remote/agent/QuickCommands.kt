package com.example.remote.agent

import com.example.remote.engine.ToolCall
import com.example.remote.matching.Text
import org.json.JSONObject

/**
 * Plain "open X", "call X", "text X saying Y", recording controls and "show my recordings" need no AI:
 * matching the words directly is faster and never mishears a name. Anything more complicated still
 * goes to Needle 2.
 */
object QuickCommands {

    /** Handled by the app itself rather than a device tool. */
    const val LIST_CAPTURES = "list_captures"

    private val separator = "(?:\\s+(?:saying|that says|that)\\s+|\\s*:\\s*)"
    private val messaging = Regex(
        "^(?:send\\s+(?:an?\\s+)?(?:sms|text|message)\\s+to|text|message|sms)\\s+(.+?)$separator(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val recordingControl = Regex(
        "^(?:(start|begin|stop|end|finish|save|pause|resume|continue)\\s+(?:the\\s+|my\\s+|this\\s+)?" +
            "(?:audio\\s+|voice\\s+|sound\\s+)?recording" +
            "|record(?:\\s+(?:some\\s+|an?\\s+)?(?:audio|voice|sound)(?:\\s+(?:note|memo))?)?)$",
        RegexOption.IGNORE_CASE
    )
    private val listCaptures = Regex(
        "^(?:show|list|see|view|display)\\s+(?:me\\s+)?(?:all\\s+)?(?:of\\s+)?(?:my\\s+|the\\s+)?" +
            "(?:recent\\s+|recorded\\s+|saved\\s+|last\\s+)?(recordings?|audio|photos?|pictures?|selfies|captures?|files)$",
        RegexOption.IGNORE_CASE
    )
    private val open = Regex("^(?:open|launch)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val call = Regex("^(?:call|dial|phone|ring)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val compound = Regex("\\s(?:and|then|also)\\s|,", RegexOption.IGNORE_CASE)

    fun parse(prompt: String): ToolCall? {
        val text = PromptCleaner.clean(prompt)

        messaging.find(text)?.let {
            return ToolCall(
                "send_sms",
                JSONObject().put("recipient", it.groupValues[1].trim()).put("message", it.groupValues[2].trim())
            )
        }

        recordingControl.find(text)?.let {
            val action = when (it.groupValues[1].lowercase()) {
                "stop", "end", "finish", "save" -> "stop"
                "pause" -> "pause"
                "resume", "continue" -> "resume"
                else -> "start"
            }
            return ToolCall("record_audio", JSONObject().put("action", action))
        }

        listCaptures.find(text)?.let {
            val what = it.groupValues[1].lowercase()
            val kind = when {
                what.startsWith("record") || what == "audio" -> "audio"
                what.startsWith("photo") || what.startsWith("picture") || what.startsWith("selfie") -> "photo"
                else -> "all"
            }
            return ToolCall(LIST_CAPTURES, JSONObject().put("kind", kind))
        }

        if (compound.containsMatchIn(text)) return null

        open.find(text)?.let {
            val target = it.groupValues[1].trim()
            val words = Text.words(target)
            // "open wifi settings" is a settings request, which Needle handles better.
            if (words.size > 1 && words.any { w -> w.startsWith("setting") }) return null
            if (Text.key(target) in setOf("gemini", "googlegemini")) return ToolCall("open_gemini", JSONObject())
            return ToolCall("open_app", JSONObject().put("app_name", target))
        }
        call.find(text)?.let {
            return ToolCall("call_contact", JSONObject().put("target", it.groupValues[1].trim()))
        }
        return null
    }
}
