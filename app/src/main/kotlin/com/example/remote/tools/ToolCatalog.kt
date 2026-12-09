package com.example.remote.tools

import com.example.remote.mcp.McpToolInfo
import org.json.JSONArray
import org.json.JSONObject

/** JSON schemas of the built-in device tools, as Needle 2 and MCP clients see them. */
object ToolCatalog {

    val names: Set<String> by lazy {
        val tools = builtIn()
        (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }.toSet()
    }

    fun builtIn(): JSONArray = JSONArray()
        .put(
            tool(
                "set_volume", "Set device volume percentage (0 to 100), mute, or adjust volume up/down",
                mapOf(
                    "level" to integer("Target volume percentage from 0 to 100"),
                    "action" to choice("Relative action if no percentage is given", "set", "up", "down", "mute", "max"),
                    "stream" to choice("Audio stream to adjust", "media", "ring", "alarm")
                )
            )
        )
        .put(
            tool(
                "set_brightness", "Set screen brightness level from 0 to 100 percent",
                mapOf("level" to integer("Screen brightness percentage from 0 to 100")), "level"
            )
        )
        .put(tool("take_screenshot", "Capture a screenshot of the current phone screen"))
        .put(
            tool(
                "take_photo", "Take a photo or selfie with the camera",
                mapOf("front_camera" to bool("True to use the front selfie camera"))
            )
        )
        .put(
            tool(
                "record_audio", "Start, pause, resume or stop recording audio with the microphone",
                mapOf(
                    "action" to choice("What to do with the recording", "start", "pause", "resume", "stop")
                ),
                "action"
            )
        )
        .put(
            tool(
                "set_alarm", "Set an alarm clock for a specific hour and minute",
                mapOf(
                    "hour" to integer("Hour in 24-hour format (0 to 23)"),
                    "minute" to integer("Minute (0 to 59)"),
                    "label" to string("Optional alarm label")
                ),
                "hour"
            )
        )
        .put(
            tool(
                "set_timer", "Set a countdown timer",
                mapOf("seconds" to integer("Total duration in seconds"), "label" to string("Optional timer label")),
                "seconds"
            )
        )
        .put(
            tool(
                "call_contact", "Call a person by contact name or phone number",
                mapOf("target" to string("Contact name or phone number")), "target"
            )
        )
        .put(
            tool(
                "send_sms", "Send an SMS text message to a contact name or phone number",
                mapOf("recipient" to string("Contact name or phone number"), "message" to string("Message text")),
                "recipient", "message"
            )
        )
        .put(tool("open_gemini", "Open the Google Gemini app"))
        .put(
            tool(
                "open_app", "Open any installed Android application by its name",
                mapOf("app_name" to string("Name of the app, e.g. YouTube, WhatsApp, Chrome")), "app_name"
            )
        )
        .put(
            tool(
                "web_search", "Search the internet for information and read the answer aloud",
                mapOf(
                    "query" to string("Search query or question"),
                    "open_browser" to bool("True to also open results in the browser")
                ),
                "query"
            )
        )
        .put(
            tool(
                "toggle_flashlight", "Turn the flashlight torch on or off",
                mapOf("enabled" to bool("True for on, false for off")), "enabled"
            )
        )
        .put(
            tool(
                "open_settings", "Open an Android settings screen",
                mapOf(
                    "section" to choice(
                        "Settings section",
                        "wifi", "bluetooth", "display", "sound", "battery", "assistant", "accessibility", "main"
                    )
                ),
                "section"
            )
        )

    /** Built-ins followed by MCP tools. A server cannot replace a built-in tool. */
    fun withMcp(mcpTools: List<McpToolInfo>): JSONArray {
        val merged = builtIn()
        for (mcp in mcpTools) {
            if (mcp.name in names) continue
            val schema = JSONObject(mcp.inputSchema.toString())
            if (!schema.has("type")) schema.put("type", "object")
            if (!schema.has("properties")) schema.put("properties", JSONObject())
            merged.put(
                JSONObject()
                    .put("name", mcp.name)
                    .put("description", mcp.description.ifBlank { "MCP tool ${mcp.name}" })
                    .put("parameters", schema)
            )
        }
        return merged
    }

    private fun tool(
        name: String,
        description: String,
        properties: Map<String, JSONObject> = emptyMap(),
        vararg required: String
    ): JSONObject {
        val props = JSONObject()
        for ((key, value) in properties) props.put(key, value)
        val parameters = JSONObject().put("type", "object").put("properties", props)
        if (required.isNotEmpty()) {
            val list = JSONArray()
            required.forEach { list.put(it) }
            parameters.put("required", list)
        }
        return JSONObject().put("name", name).put("description", description).put("parameters", parameters)
    }

    private fun property(type: String, description: String): JSONObject =
        JSONObject().put("type", type).put("description", description)

    private fun string(description: String) = property("string", description)

    private fun integer(description: String) = property("integer", description)

    private fun bool(description: String) = property("boolean", description)

    private fun choice(description: String, vararg values: String): JSONObject {
        val list = JSONArray()
        values.forEach { list.put(it) }
        return string(description).put("enum", list)
    }
}
