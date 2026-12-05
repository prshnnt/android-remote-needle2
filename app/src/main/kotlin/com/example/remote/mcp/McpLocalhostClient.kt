package com.example.remote.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Streamable HTTP JSON-RPC 2.0 client for connecting to localhost MCP servers.
 * Handles both standard JSON responses and Server-Sent Events (text/event-stream)
 * framing used by Python FastMCP and TypeScript MCP SDK servers.
 */
class McpLocalhostClient(
    var endpointUrl: String = DEFAULT_ENDPOINT
) {
    private val idCounter = AtomicInteger(1)
    private var sessionId: String? = null
    // Replaced as a whole, so other threads never see a half-filled list.
    @Volatile
    private var cachedTools: List<McpToolInfo> = emptyList()

    fun getCachedTools(): List<McpToolInfo> = cachedTools

    fun hasTool(name: String): Boolean = cachedTools.any { it.name == name }

    /**
     * Performs MCP initialize handshake + notifications/initialized + tools/list.
     */
    fun connectAndListTools(): Result<List<McpToolInfo>> {
        return try {
            sessionId = null
            // 1. Initialize
            val initReq = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", idCounter.getAndIncrement())
                .put("method", "initialize")
                .put(
                    "params",
                    JSONObject()
                        .put("protocolVersion", "2024-11-05")
                        .put("capabilities", JSONObject())
                        .put(
                            "clientInfo",
                            JSONObject()
                                .put("name", "RemoteNeedleAssistant")
                                .put("version", "1.0.0")
                        )
                )
            postJsonRpc(initReq)

            // 2. Notify initialized (best-effort; some simple servers ignore notifications)
            try {
                val notif = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("method", "notifications/initialized")
                postJsonRpc(notif, expectBody = false)
            } catch (_: Exception) {
            }

            // 3. List tools
            val listReq = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", idCounter.getAndIncrement())
                .put("method", "tools/list")
                .put("params", JSONObject())

            val response = postJsonRpc(listReq)
            val tools = parseToolsListResponse(response)
            cachedTools = tools
            Result.success(tools)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun callTool(name: String, arguments: JSONObject): Result<String> {
        return try {
            val req = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", idCounter.getAndIncrement())
                .put("method", "tools/call")
                .put(
                    "params",
                    JSONObject()
                        .put("name", name)
                        .put("arguments", arguments)
                )

            val response = postJsonRpc(req)
            val text = parseToolCallResponse(response)
            Result.success(text)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun postJsonRpc(payload: JSONObject, expectBody: Boolean = true): JSONObject {
        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json, text/event-stream")
            sessionId?.let { setRequestProperty("Mcp-Session-Id", it) }
            connectTimeout = 4000
            readTimeout = 10_000
            doOutput = true
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val returnedSession = conn.getHeaderField("Mcp-Session-Id")
        if (!returnedSession.isNullOrBlank()) {
            sessionId = returnedSession
        }

        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val rawBody = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()

        if (code !in 200..299) {
            throw IllegalStateException("MCP HTTP $code: ${rawBody.take(180)}")
        }
        if (!expectBody || rawBody.isBlank()) {
            return JSONObject()
        }

        val jsonText = unwrapSseOrJson(rawBody)
        val obj = JSONObject(jsonText)
        if (obj.has("error") && !obj.isNull("error")) {
            val errObj = obj.optJSONObject("error")
            val msg = errObj?.optString("message") ?: obj.optString("error")
            throw IllegalStateException("MCP JSON-RPC error: $msg")
        }
        return obj
    }

    companion object {
        val DEFAULT_ENDPOINT: String = "http://" + "127.0.0.1" + ":8080/mcp"

        /**
         * Unwraps Server-Sent Events (`data: {...}`) or returns raw JSON directly.
         */
        fun unwrapSseOrJson(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) return trimmed
            val dataLines = trimmed.lines()
                .map { it.trim() }
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .filter { it.startsWith("{") }
            return dataLines.lastOrNull() ?: trimmed
        }

        fun parseToolsListResponse(response: JSONObject): List<McpToolInfo> {
            val result = response.optJSONObject("result") ?: return emptyList()
            val arr = result.optJSONArray("tools") ?: JSONArray()
            val list = mutableListOf<McpToolInfo>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("name", "")
                if (name.isBlank()) continue
                val desc = item.optString("description", "")
                val schema = item.optJSONObject("inputSchema")
                    ?: item.optJSONObject("parameters")
                    ?: JSONObject().put("type", "object").put("properties", JSONObject())
                list.add(McpToolInfo(name, desc, schema))
            }
            return list
        }

        fun parseToolCallResponse(response: JSONObject): String {
            val result = response.optJSONObject("result") ?: return response.toString()
            val content = result.optJSONArray("content")
            if (content != null && content.length() > 0) {
                val parts = mutableListOf<String>()
                for (i in 0 until content.length()) {
                    val c = content.optJSONObject(i) ?: continue
                    val text = c.optString("text", "")
                    if (text.isNotBlank()) parts.add(text)
                }
                if (parts.isNotEmpty()) return parts.joinToString("\n")
            }
            return result.toString()
        }
    }
}
