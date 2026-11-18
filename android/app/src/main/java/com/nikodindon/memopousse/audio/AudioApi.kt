package com.nikodindon.memopousse.audio

import com.nikodindon.memopousse.sync.*
import java.io.File
import java.util.UUID
import org.json.JSONObject

data class SttConfiguration(val available: Boolean, val kind: String, val model: String,
    val providerUrl: String, val fingerprint: String, val serverUrl: String = "", val serverEpoch: String = "")
data class SttReply(val id: String, val sha256: String, val fingerprint: String,
    val state: String, val text: String, val error: String, val model: String = "",
    val kind: String = "self_hosted", val providerUrl: String = "", val attempts: Int = 0, val detectedLanguage: String = "")

class AudioApi(debug: Boolean) {
    private val transport = HttpServerTransport(debug, timeoutMs = 20_000)
    private fun json(reply: ServerReply): JSONObject {
        if (reply.code !in listOf(200, 201, 202)) throw AudioHttpFailure(reply.code)
        return reply.json ?: throw AudioHttpFailure(502)
    }
    fun configuration(credentials: Credentials): SttConfiguration {
        val j = json(transport.exchange(credentials, "/api/v1/stt/config"))
        require(j.getInt("protocol_version") == 1)
        val kind = j.getString("kind"); require(kind in listOf("self_hosted", "cloud"))
        val fp = j.getString("provider_fingerprint"); require(fp.matches(Regex("[a-f0-9]{64}")))
        return SttConfiguration(j.getBoolean("available"), kind, j.getString("model"), j.getString("provider_url"), fp)
    }
    private fun parse(j: JSONObject): SttReply {
        val id = j.getString("id"); UUID.fromString(id)
        val sha = j.getString("sha256"); val fp = j.getString("provider_fingerprint")
        require(sha.matches(Regex("[a-f0-9]{64}")) && fp.matches(Regex("[a-f0-9]{64}")))
        val state = j.getString("state")
        require(state in listOf("QUEUED", "RUNNING", "RETRY_WAIT", "READY", "NO_SPEECH", "ACTION_REQUIRED"))
        val text = j.getString("text"); require(text.length <= 20_000 && '\u0000' !in text)
        require(state != "READY" || text.isNotBlank())
        val attempts = j.getInt("attempts"); require(attempts in 0..4)
        val model = j.getString("model"); require(model.length <= 200)
        val kind = j.getString("provider_kind"); require(kind in listOf("self_hosted", "cloud"))
        val detected = j.optString("detected_language", "")
        require(detected.isEmpty() || detected.matches(Regex("[a-z]{2,3}")))
        return SttReply(id, sha, fp, state, text, j.getString("error_code").take(80),
            model, kind, j.getString("provider_url"), attempts, detected)
    }
    fun status(c: Credentials, id: String): SttReply {
        UUID.fromString(id)
        return parse(json(transport.exchange(c, "/api/v1/audio/$id")))
    }
    fun upload(c: Credentials, draft: AudioDraft, file: File): SttReply {
        UUID.fromString(draft.id)
        return parse(json(transport.upload(c, "/api/v1/audio/${draft.id}", file, draft.mime, mutableMapOf(
            "X-Audio-SHA256" to draft.sha256, "X-STT-Provider" to draft.providerFingerprint,
            "X-STT-Consent" to "true", "X-STT-Cloud-Consent" to draft.cloudConsent.toString()).apply {
                require(draft.requestedLanguage in listOf("", "fr", "ja"))
                if (draft.requestedLanguage.isNotEmpty()) put("X-Audio-Language", draft.requestedLanguage)
            })))
    }
    fun retry(c: Credentials, d: AudioDraft): SttReply = parse(json(transport.exchange(c,
        "/api/v1/audio/${d.id}/retry", "POST", "{}", mapOf("X-STT-Provider" to d.providerFingerprint,
            "X-STT-Consent" to "true", "X-STT-Cloud-Consent" to d.cloudConsent.toString()))))
    fun delete(c: Credentials, id: String) {
        UUID.fromString(id)
        val code = transport.exchange(c, "/api/v1/audio/$id", "DELETE").code
        if (code !in listOf(204, 404, 410)) throw AudioHttpFailure(code)
    }
}
class AudioHttpFailure(val code: Int) : Exception("AUDIO_HTTP_$code")
