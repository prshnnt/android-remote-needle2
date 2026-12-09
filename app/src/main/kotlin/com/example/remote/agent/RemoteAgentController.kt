package com.example.remote.agent

import com.example.remote.engine.NeedleEngine
import com.example.remote.engine.ToolCall
import com.example.remote.mcp.McpLocalhostClient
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
    private val mediaLog: MediaLog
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
        if (question != null && !confirm(question)) return "Cancelled ${call.name}."

        if (!isMcp) return deviceExecutor.execute(call.name, call.arguments)
        return mcpClient.callTool(call.name, call.arguments).fold(
            onSuccess = { it },
            onFailure = { "MCP ${call.name} failed: ${it.message}" }
        )
    }

    private companion object {
        const val LIST_LIMIT = 20
    }
}
