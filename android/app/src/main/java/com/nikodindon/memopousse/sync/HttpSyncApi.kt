package com.nikodindon.memopousse.sync

import com.nikodindon.memopousse.data.RawCapture
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.SSLException
import org.json.JSONObject

interface SyncApi {
    fun ready(credentials: Credentials): SyncFailure?
    fun send(credentials: Credentials, capture: RawCapture, kind: String): SyncFailure?
}

class HttpSyncApi(private val debug: Boolean, private val timeoutMs: Int = 10_000) : SyncApi {
    private val maxResponseBytes = 262_144 // Two JSON-escaped 20k-character text fields plus metadata.
    override fun ready(credentials: Credentials): SyncFailure? = request(credentials, "/ready", null) { json ->
        json.opt("status") == "ready" && json.opt("sync_protocol") == 1
    }

    override fun send(credentials: Credentials, capture: RawCapture, kind: String): SyncFailure? {
        val body = JSONObject().put("id", capture.id)
        val path = if (kind == "DELETE") {
            body.put("revision", capture.remoteRevision).put("protocol_version", 1)
            "/api/v1/sync/tombstones"
        } else {
            body.put("original_text", capture.originalText).put("language", capture.language)
            "/api/v1/ingestions"
        }
        return request(credentials, path, body.toString()) { json ->
            val remoteRevision = revision(json.opt("revision"))
            if (kind == "DELETE") {
                json.opt("id") == capture.id && json.opt("deleted") == true && json.opt("protocol_version") == 1 &&
                    (remoteRevision ?: 0L) >= 1L
            } else {
                if (json.opt("id") == capture.id && json.opt("original_text") == capture.originalText &&
                    json.opt("language") == capture.language && (remoteRevision ?: 0L) >= 1L &&
                    json.opt("text") is String && (remoteRevision != 1L || json.opt("text") != capture.originalText)) {
                    throw RemoteConflict()
                }
                json.opt("id") == capture.id && json.opt("original_text") == capture.originalText &&
                    json.opt("text") == capture.originalText && json.opt("language") == capture.language && remoteRevision == 1L &&
                    validDate(json.opt("created_at")) && validDate(json.opt("updated_at"))
            }
        }
    }

    private fun revision(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> null // No floating point, string or integer overflow coercion.
    }

    private fun validDate(value: Any?): Boolean = value is String && try {
        java.time.OffsetDateTime.parse(value); true
    } catch (_: Exception) { false }

    private class RemoteConflict : Exception()

    private fun request(credentials: Credentials, path: String, body: String?, validate: (JSONObject) -> Boolean): SyncFailure? {
        val origin = try { SyncPolicy.normalizeUrl(credentials.url, debug) } catch (_: Exception) { return SyncFailure.URL }
        if (origin != credentials.url || !SyncPolicy.validToken(credentials.token)) return SyncFailure.AUTH
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(origin + path).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("Authorization", "Bearer ${credentials.token}")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(bytes) }
            }
            when (val code = connection.responseCode) {
                401, 403 -> SyncFailure.AUTH
                409, 410 -> SyncFailure.CONFLICT
                408, 425, 429 -> SyncFailure.RETRY
                in 500..599 -> SyncFailure.RETRY
                200, 201 -> {
                    if (body == null && code != 200) return SyncFailure.INCOMPATIBLE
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
                    if (bytes.size > maxResponseBytes) return SyncFailure.INCOMPATIBLE
                    if (validate(JSONObject(bytes.toString(Charsets.UTF_8)))) null else SyncFailure.INCOMPATIBLE
                }
                else -> SyncFailure.INCOMPATIBLE // Includes all redirects; never forward Bearer.
            }
        } catch (_: RemoteConflict) { SyncFailure.CONFLICT }
        catch (_: SSLException) { SyncFailure.TLS }
        catch (_: IOException) { SyncFailure.RETRY }
        catch (_: Exception) { SyncFailure.INCOMPATIBLE }
        finally { connection?.disconnect() }
    }
}
