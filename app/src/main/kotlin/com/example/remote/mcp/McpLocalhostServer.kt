package com.example.remote.mcp

import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Minimal streamable-HTTP MCP server bound to 127.0.0.1 only. Every request needs
 * the bearer token, and requests carrying a browser Origin header are refused.
 */
class McpLocalhostServer(
    private val protocol: McpProtocol,
    private val token: String,
    val port: Int = 8765
) {
    @Volatile
    private var socket: ServerSocket? = null

    val isRunning: Boolean
        get() = socket != null

    val url: String
        get() = "http://127.0.0.1:$port/mcp"

    fun start(): Result<Unit> {
        if (socket != null) return Result.success(Unit)
        return try {
            val server = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
            socket = server
            Thread {
                while (!server.isClosed) {
                    try {
                        val client = server.accept()
                        Thread { serve(client) }.start()
                    } catch (_: Exception) {
                    }
                }
            }.start()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun stop() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    private fun serve(client: Socket) {
        try {
            client.use {
                it.soTimeout = 10_000
                val input = BufferedInputStream(it.getInputStream())
                val requestLine = readLine(input) ?: return
                val headers = HashMap<String, String>()
                while (headers.size < 64) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) headers[line.substring(0, colon).lowercase()] = line.substring(colon + 1).trim()
                }

                var status = "200 OK"
                var body = ""
                val length = headers["content-length"]?.toIntOrNull() ?: 0
                if (headers.containsKey("origin")) {
                    status = "403 Forbidden"
                } else if (headers["authorization"] != "Bearer $token") {
                    status = "401 Unauthorized"
                } else if (!requestLine.startsWith("POST ")) {
                    status = "405 Method Not Allowed"
                } else if (length !in 1..65536) {
                    status = "400 Bad Request"
                } else {
                    val bytes = ByteArray(length)
                    var read = 0
                    while (read < length) {
                        val n = input.read(bytes, read, length - read)
                        if (n < 0) break
                        read += n
                    }
                    val response = protocol.handle(String(bytes, 0, read, Charsets.UTF_8))
                    if (response == null) status = "202 Accepted" else body = response
                }

                val payload = body.toByteArray(Charsets.UTF_8)
                val head = "HTTP/1.1 $status\r\nContent-Type: application/json\r\n" +
                    "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                val output = it.getOutputStream()
                output.write(head.toByteArray(Charsets.US_ASCII))
                output.write(payload)
                output.flush()
            }
        } catch (_: Exception) {
        }
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (line.length < 8192) {
            val c = input.read()
            if (c < 0) return if (line.length == 0) null else line.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) line.append(c.toChar())
        }
        return line.toString()
    }
}
