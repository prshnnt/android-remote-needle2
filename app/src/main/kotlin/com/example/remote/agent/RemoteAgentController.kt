package com.example.remote.agent

import com.example.remote.engine.NeedleEngine
import com.example.remote.engine.ToolCall
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.tools.DeviceToolExecutor
import com.example.remote.tools.ScreenLaunches
import com.example.remote.tools.ToolCatalog
import org.json.JSONObject

data class ExecutionReport(
    val message: String,
    val isError: Boolean = false,
    /** True when a tool brought another screen up. */
    val openedScreen: Boolean = false
)

/** Turns a prompt into tool calls via Needle 2 and runs them on the device or MCP server. */
class RemoteAgentController(
    private val engine: NeedleEngine,
    private val mcpClient: McpLocalhostClient,
    private val deviceExecutor: DeviceToolExecutor
) {

    /**
     * Runs on a background thread. [confirm] is asked before anything that contacts
     * someone or reaches an external tool; returning false skips that call.
     */
    fun handlePrompt(prompt: String, confirm: (String) -> Boolean): ExecutionReport {
        val result = engine.infer(prompt, ToolCatalog.withMcp(mcpClient.getCachedTools()))
        result.error?.let { return ExecutionReport(it, isError = true) }
        val calls = result.functionCalls.ifEmpty {
            if (!Questions.isQuestion(prompt)) {
                return ExecutionReport(result.reasoning.ifBlank { "I can't do that yet." })
            }
            listOf(ToolCall("web_search", JSONObject().put("query", prompt)))
        }
        val launchesBefore = ScreenLaunches.count
        val message = calls.joinToString("\n") { run(it, confirm) }
        return ExecutionReport(message, openedScreen = ScreenLaunches.count != launchesBefore)
    }

    private fun run(call: ToolCall, confirm: (String) -> Boolean): String {
        val isMcp = call.name !in ToolCatalog.names && mcpClient.hasTool(call.name)
        val question = confirmationFor(call, isMcp)
        if (question != null && !confirm(question)) return "Cancelled ${call.name}."

        if (!isMcp) return deviceExecutor.execute(call.name, call.arguments)
        return mcpClient.callTool(call.name, call.arguments).fold(
            onSuccess = { it },
            onFailure = { "MCP ${call.name} failed: ${it.message}" }
        )
    }

    private fun confirmationFor(call: ToolCall, isMcp: Boolean): String? = when {
        isMcp -> "Run MCP tool ${call.name} with ${call.arguments}?"
        call.name == "send_sms" ->
            "Send SMS to ${call.arguments.optString("recipient")}:\n\n${call.arguments.optString("message")}"
        call.name == "call_contact" -> "Call ${call.arguments.optString("target")}?"
        else -> null
    }
}
