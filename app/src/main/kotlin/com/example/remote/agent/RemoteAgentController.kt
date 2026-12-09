package com.example.remote.agent

import com.example.remote.engine.NeedleEngine
import com.example.remote.engine.ToolCall
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.media.ActivityLog
import com.example.remote.media.MediaItem
import com.example.remote.media.MediaLog
import com.example.remote.tools.DeviceToolExecutor
import com.example.remote.tools.ScreenLaunches
import com.example.remote.tools.ToolCatalog
import org.json.JSONObject

data class ExecutionReport(
    val message: String,
    val isError: Boolean = false,
    /** True when a tool brought another screen up. */
    val openedScreen: Boolean = false,
    /** Saved photos or recordings to show as cards under the reply. */
    val media: List<MediaItem> = emptyList()
)

/** Turns a prompt into tool calls and runs them on the device or MCP server. */
class RemoteAgentController(
    private val engine: NeedleEngine,
    private val mcpClient: McpLocalhostClient,
    private val deviceExecutor: DeviceToolExecutor,
    private val mediaLog: MediaLog,
    private val activityLog: ActivityLog? = null
) {

    /**
     * Runs on a background thread. [confirm] is asked before anything that contacts
     * someone or reaches an external tool; returning false skips that call.
     */
    fun handlePrompt(prompt: String, confirm: (String) -> Boolean): ExecutionReport {
        val cleaned = PromptCleaner.clean(prompt)
        val calls = QuickCommands.parse(cleaned)?.let { listOf(it) } ?: run {
            val result = engine.infer(cleaned, ToolCatalog.withMcp(mcpClient.getCachedTools()))
            result.error?.let { return ExecutionReport(it, isError = true) }
            result.functionCalls.ifEmpty {
                if (!Questions.isQuestion(cleaned)) {
                    return ExecutionReport(result.reasoning.ifBlank { "I can't do that yet." })
                }
                listOf(ToolCall("web_search", JSONObject().put("query", cleaned)))
            }
        }

        val launchesBefore = ScreenLaunches.count
        val media = mutableListOf<MediaItem>()
        val message = calls.joinToString("\n") { call ->
            if (call.name == QuickCommands.LIST_CAPTURES) listCaptures(call, media) else run(call, confirm)
        }
        return ExecutionReport(
            message,
            openedScreen = ScreenLaunches.count != launchesBefore,
            media = media
        )
    }

    private fun listCaptures(call: ToolCall, into: MutableList<MediaItem>): String {
        val (kind, noun) = when (call.arguments.optString("kind")) {
            "audio" -> MediaItem.Kind.AUDIO to "recordings"
            "photo" -> MediaItem.Kind.PHOTO to "photos"
            else -> null to "recordings and photos"
        }
        val items = mediaLog.recent(kind, LIST_LIMIT)
        if (items.isEmpty()) return "No $noun made with Remote yet."
        into.addAll(items)
        return "Your latest $noun made with Remote, newest last:"
    }

    private fun run(call: ToolCall, confirm: (String) -> Boolean): String {
        val isMcp = call.name !in ToolCatalog.names && mcpClient.hasTool(call.name)
        val question = if (isMcp) {
            "Run MCP tool ${call.name} with ${call.arguments}?"
        } else {
            deviceExecutor.confirmation(call.name, call.arguments)
        }
        if (question != null && !confirm(question)) {
            val msg = "Cancelled ${call.name}."
            activityLog?.record(call.name, formatTitle(call), msg, status = "Cancelled", isSuccess = false)
            return msg
        }

        if (!isMcp) {
            val output = deviceExecutor.execute(call.name, call.arguments)
            val ok = !output.startsWith("Could not") && !output.startsWith("Failed") && !output.startsWith("Error")
            activityLog?.record(call.name, formatTitle(call), output, status = if (ok) "Done" else "Failed", isSuccess = ok)
            return output
        }
        return mcpClient.callTool(call.name, call.arguments).fold(
            onSuccess = {
                activityLog?.record(call.name, formatTitle(call), it, status = "Done", isSuccess = true)
                it
            },
            onFailure = {
                val msg = "MCP ${call.name} failed: ${it.message}"
                activityLog?.record(call.name, formatTitle(call), msg, status = "Failed", isSuccess = false)
                msg
            }
        )
    }

    private fun formatTitle(call: ToolCall): String {
        val label = call.name.split('_').joinToString(" ") { part ->
            part.replaceFirstChar { it.uppercaseChar() }
        }
        val argHint = call.arguments.optString("target")
            .ifBlank { call.arguments.optString("recipient") }
            .ifBlank { call.arguments.optString("app_name") }
            .ifBlank { call.arguments.optString("query") }
            .ifBlank { call.arguments.optString("section") }
            .ifBlank { if (call.arguments.has("level")) "${call.arguments.optInt("level")}%" else "" }
        return if (argHint.isNotBlank()) "$label · $argHint" else label
    }

    private companion object {
        const val LIST_LIMIT = 20
    }
}
