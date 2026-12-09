package com.example.remote.agent

import android.content.Context
import com.example.remote.engine.NeedleEngine
import com.example.remote.engine.NeedleInstaller
import com.example.remote.matching.AliasStore
import com.example.remote.media.ActivityLog
import com.example.remote.media.MediaLog
import com.example.remote.speech.SpeechVocabulary
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.mcp.McpLocalhostServer
import com.example.remote.mcp.McpProtocol
import com.example.remote.speech.Speaker
import com.example.remote.speech.VoiceSettings
import com.example.remote.tools.DeviceToolExecutor
import com.example.remote.tools.ToolCatalog
import org.json.JSONArray
import java.util.UUID

/** Process-wide objects, so recording and the MCP server survive the screen closing. */
class RemoteRuntime private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

    val installer = NeedleInstaller(context)
    val aliases = AliasStore(prefs)
    val mediaLog = MediaLog(context)
    val activityLog = ActivityLog(context)
    val executor = DeviceToolExecutor(context, aliases, mediaLog)
    val vocabulary = SpeechVocabulary(context, aliases)
    val speaker = Speaker(context)
    val voice = VoiceSettings(prefs)
    val mcpClient = McpLocalhostClient(
        prefs.getString("mcp_url", null) ?: McpLocalhostClient.DEFAULT_ENDPOINT
    )
    val controller = RemoteAgentController(NeedleEngine(installer), mcpClient, executor, mediaLog, activityLog)

    val serverToken: String = prefs.getString("server_token", null)
        ?: UUID.randomUUID().toString().replace("-", "").also {
            prefs.edit().putString("server_token", it).apply()
        }

    val server = McpLocalhostServer(
        McpProtocol(tools = ::toolsForMcpClients, execute = executor::execute),
        serverToken
    )

    fun saveMcpUrl(url: String) {
        mcpClient.endpointUrl = url
        prefs.edit().putString("mcp_url", url).apply()
    }

    /** SMS and calls are not offered to MCP clients: nobody is there to confirm them. */
    private fun toolsForMcpClients(): JSONArray {
        val all = ToolCatalog.builtIn()
        val safe = JSONArray()
        for (i in 0 until all.length()) {
            val tool = all.getJSONObject(i)
            if (tool.getString("name") !in BLOCKED_FOR_MCP) safe.put(tool)
        }
        return safe
    }

    companion object {
        private val BLOCKED_FOR_MCP = setOf("send_sms", "call_contact")

        @Volatile
        private var instance: RemoteRuntime? = null

        fun get(context: Context): RemoteRuntime = instance ?: synchronized(this) {
            instance ?: RemoteRuntime(context.applicationContext).also { instance = it }
        }
    }
}
