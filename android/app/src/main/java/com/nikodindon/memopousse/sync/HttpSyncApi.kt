package com.nikodindon.memopousse.sync

import com.nikodindon.memopousse.data.RawCapture
import org.json.JSONObject

interface SyncApi {
    fun ready(credentials: Credentials): SyncFailure?
    fun send(credentials: Credentials, capture: RawCapture, kind: String): SyncFailure?
}

class HttpSyncApi(private val debug: Boolean, private val timeoutMs: Int = 10_000) : SyncApi {
    private val transport = HttpServerTransport(debug, timeoutMs)
    @Volatile private var captureTimeSupported = false
    override fun ready(credentials: Credentials): SyncFailure? {
        captureTimeSupported = false
        return request(credentials, "/ready", null) { json ->
            val compatible = json.opt("status") == "ready" && json.opt("sync_protocol") == 1
            captureTimeSupported = compatible && json.opt("ai_protocol") == 1
            compatible
        }
    }

    override fun send(credentials: Credentials, capture: RawCapture, kind: String): SyncFailure? {
        val body = JSONObject().put("id", capture.id)
        val path = if (kind == "DELETE") {
            body.put("revision", capture.remoteRevision).put("protocol_version", 1)
            "/api/v1/sync/tombstones"
        } else {
            body.put("original_text", capture.originalText).put("language", capture.language)
            // Additive capability: old sync-protocol-1 servers reject unknown fields.
            if (captureTimeSupported) body.put("captured_at", java.time.Instant.ofEpochMilli(capture.createdAt).toString())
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
        return try {
            val reply = transport.exchange(credentials, path, if (body == null) "GET" else "POST", body)
            when (reply.code) {
                401, 403 -> SyncFailure.AUTH
                409, 410 -> SyncFailure.CONFLICT
                408, 425, 429 -> SyncFailure.RETRY
                in 500..599 -> SyncFailure.RETRY
                200, 201 -> {
                    if (body == null && reply.code != 200) SyncFailure.INCOMPATIBLE
                    else if (reply.json != null && validate(reply.json)) null else SyncFailure.INCOMPATIBLE
                }
                else -> SyncFailure.INCOMPATIBLE
            }
        } catch (_: RemoteConflict) { SyncFailure.CONFLICT }
        catch (failure: ServerRequestFailure) { failure.failure }
        catch (_: Exception) { SyncFailure.INCOMPATIBLE }
    }
}
