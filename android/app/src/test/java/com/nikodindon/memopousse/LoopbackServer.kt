package com.nikodindon.memopousse

import java.net.ServerSocket
import java.net.InetAddress
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Executors


internal data class Request(val headers: Map<String, String>, val body: String)
internal data class Reply(val code: Int, val body: String, val headers: Map<String, String> = emptyMap(), val delay: Long = 0)

internal class LoopbackServer(private val socket: ServerSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) : AutoCloseable {
    val port: Int get() = socket.localPort
    @Volatile var handler: (Request) -> Reply = { Reply(204, "") }
    private val executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    init {
        executor.execute {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: IOException) { break }
                executor.execute {
                    client.use {
                        try {
                            it.soTimeout = 5000
                            val input = it.getInputStream().buffered()
                            line(input) // request line
                            val headers = mutableMapOf<String, String>()
                            while (true) {
                                val header = line(input)
                                if (header.isEmpty()) break
                                val separator = header.indexOf(':')
                                headers[header.substring(0, separator).lowercase()] = header.substring(separator + 1).trim()
                            }
                            val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
                            var read = 0
                            while (read < body.size) {
                                val n = input.read(body, read, body.size - read)
                                if (n < 0) throw IOException("Incomplete test request")
                                read += n
                            }
                            val reply = handler(Request(headers, body.toString(Charsets.UTF_8)))
                            if (reply.delay > 0) Thread.sleep(reply.delay)
                            val bytes = reply.body.toByteArray(Charsets.UTF_8)
                            val start = "HTTP/1.1 ${reply.code} Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n" +
                                reply.headers.entries.joinToString("") { e -> "${e.key}: ${e.value}\r\n" } + "\r\n"
                            it.getOutputStream().write(start.toByteArray(Charsets.UTF_8) + bytes)
                        } catch (_: IOException) { /* Expected for timeouts and rejected TLS. */ }
                        catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                    }
                }
            }
        }
    }
    private fun line(input: InputStream): String {
        val result = StringBuilder()
        while (result.length < 16_384) {
            val next = input.read()
            if (next < 0) throw IOException("EOF")
            if (next == 10) return result.toString().trimEnd('\r')
            result.append(next.toChar())
        }
        throw IOException("Test header too long")
    }
    override fun close() { socket.close(); executor.shutdownNow() }
}
