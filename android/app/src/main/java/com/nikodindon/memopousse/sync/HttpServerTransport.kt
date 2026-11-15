package com.nikodindon.memopousse.sync

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.SSLException
import org.json.JSONObject

class ServerRequestFailure(val failure: SyncFailure) : Exception(failure.name)
data class ServerReply(val code: Int, val json: JSONObject?)

/** Shared authenticated transport: one configured origin, system TLS, no redirects or payload logs. */
class HttpServerTransport(
    private val debug: Boolean,
    private val timeoutMs: Int = 10_000,
    private val maxResponseBytes: Int = 262_144,
) {
    fun exchange(credentials: Credentials, path: String, method: String = "GET", body: String? = null): ServerReply {
        val origin = try { SyncPolicy.normalizeUrl(credentials.url, debug) }
            catch (_: Exception) { throw ServerRequestFailure(SyncFailure.URL) }
        if (origin != credentials.url || !SyncPolicy.validToken(credentials.token)) throw ServerRequestFailure(SyncFailure.AUTH)
        if (!path.startsWith("/") || path.startsWith("//") || '\r' in path || '\n' in path ||
            method !in listOf("GET", "POST", "PUT", "PATCH", "DELETE")) throw ServerRequestFailure(SyncFailure.URL)
        var connection: HttpURLConnection? = null
        try {
            connection = URL(origin + path).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer ${credentials.token}")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code !in listOf(200, 201, 202)) return ServerReply(code, null)
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (output.size() <= maxResponseBytes) {
                    val count = input.read(buffer, 0, minOf(buffer.size, maxResponseBytes + 1 - output.size()))
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (bytes.size > maxResponseBytes) throw ServerRequestFailure(SyncFailure.INCOMPATIBLE)
            return ServerReply(code, JSONObject(bytes.toString(Charsets.UTF_8)))
        } catch (failure: ServerRequestFailure) { throw failure }
        catch (_: SSLException) { throw ServerRequestFailure(SyncFailure.TLS) }
        catch (_: IOException) { throw ServerRequestFailure(SyncFailure.RETRY) }
        catch (_: Exception) { throw ServerRequestFailure(SyncFailure.INCOMPATIBLE) }
        finally { connection?.disconnect() }
    }
}
