package com.example.remote.mcp

import org.json.JSONArray
import org.json.JSONObject

/** The JSON-RPC side of the built-in MCP server, kept free of sockets so it can be tested. */
class McpProtocol(
    private val tools: () -> JSONArray,
    private val execute: (String, JSONObject) -> String
) {

    /** Returns the response body, or null for a notification. */
    fun handle(body: String): String? {
        val request = try {
            JSONObject(body)
        } catch (e: Exception) {
            return error(JSONObject.NULL, -32700, "Parse error")
        }
        if (!request.has("id")) return null
        val id = request.get("id")
        val params = request.optJSONObject("params") ?: JSONObject()

        return when (request.optString("method")) {
            "initialize" -> success(
                id,
                JSONObject()
                    .put("protocolVersion", params.optString("protocolVersion", "2024-11-05"))
                    .put("capabilities", JSONObject().put("tools", JSONObject()))
                    .put("serverInfo", JSONObject().put("name", "remote-phone").put("version", "1.0"))
            )
            "ping" -> success(id, JSONObject())
            "tools/list" -> success(id, JSONObject().put("tools", listTools()))
            "tools/call" -> call(id, params)
            else -> error(id, -32601, "Method not found")
        }
    }

    private fun listTools(): JSONArray {
        val source = tools()
        val result = JSONArray()
        for (i in 0 until source.length()) {
            val tool = source.getJSONObject(i)
            result.put(
                JSONObject()
                    .put("name", tool.getString("name"))
                    .put("description", tool.getString("description"))
                    .put("inputSchema", tool.getJSONObject("parameters"))
            )
        }
        return result
    }

    private fun call(id: Any, params: JSONObject): String {
        val name = params.optString("name")
        val source = tools()
        val known = (0 until source.length()).any { source.getJSONObject(it).getString("name") == name }
        if (!known) return error(id, -32602, "Unknown tool: $name")
        val text = execute(name, params.optJSONObject("arguments") ?: JSONObject())
        return success(
            id,
            JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
        )
    }

    private fun success(id: Any, result: JSONObject): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString()

    private fun error(id: Any, code: Int, message: String): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id)
            .put("error", JSONObject().put("code", code).put("message", message))
            .toString()
}
