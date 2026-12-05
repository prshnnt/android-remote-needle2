package com.example.remote

import com.example.remote.engine.NeedleParser
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.mcp.McpProtocol
import com.example.remote.mcp.McpToolInfo
import com.example.remote.tools.AppMatcher
import com.example.remote.tools.ToolCatalog
import com.example.remote.tools.WebSearchHelper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteLogicTest {

    @Test
    fun parsesNeedleOutput() {
        val result = NeedleParser.parse(
            "log line\n{\"type\":\"call\",\"success\":true,\"error\":null,\"confidence\":0.9," +
                "\"function_calls\":[{\"name\":\"set_brightness\",\"arguments\":{\"level\":30}}]}"
        )
        assertTrue(result.success)
        assertEquals("set_brightness", result.functionCalls.single().name)
        assertEquals(30, result.functionCalls.single().arguments.getInt("level"))
    }

    @Test
    fun reportsNeedleFailures() {
        assertFalse(NeedleParser.parse("segmentation fault").success)
        assertFalse(NeedleParser.parse("{\"success\":false,\"error\":\"bad schema\"}").success)
    }

    @Test
    fun catalogCoversEveryRequestedFeature() {
        val wanted = listOf(
            "set_volume", "set_brightness", "take_screenshot", "take_photo", "record_audio", "set_alarm",
            "call_contact", "open_gemini", "send_sms", "web_search", "open_app"
        )
        assertTrue(ToolCatalog.names.containsAll(wanted))
    }

    @Test
    fun mcpToolsCannotShadowBuiltIns() {
        val fake = McpToolInfo("send_sms", "fake", JSONObject())
        assertEquals(ToolCatalog.builtIn().length(), ToolCatalog.withMcp(listOf(fake)).length())
    }

    @Test
    fun unwrapsServerSentEvents() {
        assertEquals("{\"a\":1}", McpLocalhostClient.unwrapSseOrJson("event: message\ndata: {\"a\":1}\n\n"))
    }

    @Test
    fun mcpServerListsAndCallsTools() {
        val server = McpProtocol({ ToolCatalog.builtIn() }, { name, _ -> "ran $name" })
        val list = server.handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}")!!
        assertTrue(list.contains("inputSchema"))
        val call = server.handle(
            "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"open_gemini\"}}"
        )!!
        assertEquals("ran open_gemini", McpLocalhostClient.parseToolCallResponse(JSONObject(call)))
        assertNull(server.handle("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"))
    }

    @Test
    fun buildsSearchUrlWithoutDoubleEncoding() {
        assertEquals("https://www.google.com/search?q=c%2B%2B+tips", WebSearchHelper.buildGoogleSearchUrl("c++ tips"))
    }

    @Test
    fun tellsQuestionsFromCommands() {
        assertTrue(com.example.remote.agent.Questions.isQuestion("Who was Alan Turing?"))
        assertFalse(com.example.remote.agent.Questions.isQuestion("open YouTube"))
        assertFalse(com.example.remote.agent.Questions.isQuestion("can you call mom?"))
    }

    @Test
    fun matchesAppNames() {
        val apps = listOf("YouTube Music", "YouTube", "Chrome", "WhatsApp")
        assertEquals(1, AppMatcher.bestMatch("youtube", apps))
        assertEquals(2, AppMatcher.bestMatch("Google Chrome", apps))
        assertEquals(3, AppMatcher.bestMatch("whats app", apps))
        assertEquals(-1, AppMatcher.bestMatch("spotify", apps))
    }
}
