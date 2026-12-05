package com.example.remote.mcp

import org.json.JSONObject

/** A tool advertised by an external MCP server. */
data class McpToolInfo(
    val name: String,
    val description: String,
    val inputSchema: JSONObject
)
