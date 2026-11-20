package com.nikodindon.memopousse.knowledge

import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.proposals.*
import com.nikodindon.memopousse.sync.*
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject

// The provider URL is display-only. Android contacts only its configured personal backend.
data class AiConfiguration(
    val available: Boolean, val enabled: Boolean, val kind: String, val providerUrl: String,
    val model: String, val fingerprint: String, val remoteConsent: Boolean, val automaticNew: Boolean,
    val maxOutputTokens: Int, val dailyAttempts: Int, val privateGateway: Boolean = false,
)
data class KnowledgeResult(
    val id: String, val kind: String, val content: String, val theme: String, val context: String,
    val evidence: String, val sourceStart: Int, val sourceEnd: Int, val confidence: Double,
    val status: String, val verification: String, val revision: Long, val model: String,
    val promptVersion: String, val schemaVersion: Int, val adapter: String,
)
data class CaptureAnalysis(
    val state: String, val processingState: String, val sourceChanged: Boolean,
    val errorCode: String, val attempts: Int, val results: List<KnowledgeResult>,
)
enum class AiFailure { AUTH, TLS, UNREACHABLE, CONFLICT, LIMITED, UNAVAILABLE, INCOMPATIBLE, NOT_FOUND, CONFIGURATION, SOURCE_CHANGED, KEY }
class AiProblem(val reason: AiFailure) : Exception(reason.name)

class HttpKnowledgeApi(debug: Boolean, timeoutMs: Int = 10_000) {
    private val transport = HttpServerTransport(debug, timeoutMs, 2_097_152)
    private val states = setOf("UNANALYSED", "DISABLED", "QUEUED", "RUNNING", "RETRY_WAIT", "SUCCEEDED", "ACTION_REQUIRED", "STALE")
    private fun invalid(): Nothing = throw AiProblem(AiFailure.INCOMPATIBLE)
    private fun id(value: String): String {
        try { if (UUID.fromString(value).toString() != value) invalid() }
        catch (_: IllegalArgumentException) { invalid() }
        return value
    }
    private fun integer(json: JSONObject, key: String, min: Long = 0, max: Long = Long.MAX_VALUE): Long {
        val value = when (val item = json.opt(key)) { is Int -> item.toLong(); is Long -> item; else -> invalid() }
        if (value !in min..max) invalid()
        return value
    }
    private fun text(json: JSONObject, key: String, max: Int, blank: Boolean = false): String {
        val value = json.opt(key) as? String ?: invalid()
        if (value.codePointCount(0, value.length) > max || (!blank && value.isBlank())) invalid()
        return value
    }
    private fun bool(json: JSONObject, key: String): Boolean = json.opt(key) as? Boolean ?: invalid()
    private fun fingerprint(json: JSONObject, key: String): String = text(json, key, 64).also {
        if (!it.matches(Regex("[a-f0-9]{64}"))) invalid()
    }
    private fun call(auth: Credentials, path: String, method: String = "GET", body: JSONObject? = null, expected: Int = 200): JSONObject {
        try {
            val reply = transport.exchange(auth, path, method, body?.toString())
            when (reply.code) {
                401, 403 -> throw AiProblem(AiFailure.AUTH)
                404, 410 -> throw AiProblem(AiFailure.NOT_FOUND)
                409 -> throw AiProblem(AiFailure.CONFLICT)
                422 -> throw AiProblem(AiFailure.CONFIGURATION)
                429 -> throw AiProblem(AiFailure.LIMITED)
                503 -> throw AiProblem(AiFailure.UNAVAILABLE)
                in 500..599, 408, 425 -> throw AiProblem(AiFailure.UNREACHABLE)
            }
            if (reply.code != expected) invalid() // Includes all redirections.
            return if (expected == 204) JSONObject() else reply.json ?: invalid()
        } catch (failure: ServerRequestFailure) {
            throw AiProblem(when (failure.failure) {
                SyncFailure.AUTH -> AiFailure.AUTH
                SyncFailure.TLS -> AiFailure.TLS
                SyncFailure.RETRY -> AiFailure.UNREACHABLE
                SyncFailure.URL -> AiFailure.CONFIGURATION
                else -> AiFailure.INCOMPATIBLE
            })
        }
    }
    private inline fun <T> validate(block: () -> T): T = try { block() }
        catch (failure: AiProblem) { throw failure }
        catch (_: Exception) { invalid() }

    fun configuration(auth: Credentials): AiConfiguration = try { parseConfiguration(call(auth, "/api/v1/ai/config")) }
        catch (problem: AiProblem) { if (problem.reason == AiFailure.NOT_FOUND) invalid() else throw problem }
    fun authorize(auth: Credentials, fingerprint: String, enabled: Boolean, remoteConsent: Boolean, automaticNew: Boolean): AiConfiguration =
        parseConfiguration(call(auth, "/api/v1/ai/consent", "PUT", JSONObject()
            .put("provider_fingerprint", fingerprint).put("enabled", enabled)
            .put("remote_consent", remoteConsent).put("automatic_new", automaticNew)))

    private fun parseConfiguration(json: JSONObject): AiConfiguration = validate {
        if (integer(json, "protocol_version", 1, 1) != 1L) invalid()
        val kind = text(json, "kind", 20)
        if (kind !in setOf("disabled", "self_hosted", "cloud")) invalid()
        val available = bool(json, "available")
        val enabled = bool(json, "enabled")
        val remote = bool(json, "remote_consent")
        val privateGateway = if (json.has("private_gateway")) bool(json, "private_gateway") else false
        val url = text(json, "provider_url", 2048, blank = !available)
        if (available) {
            val uri = URI(url)
            if (uri.scheme !in setOf("http", "https") || uri.host == null || uri.rawUserInfo != null ||
                uri.rawQuery != null || uri.rawFragment != null || (kind == "cloud" && uri.scheme != "https" && !privateGateway)) invalid()
        }
        if (enabled && (!available || kind == "disabled" || (kind == "cloud" && !remote))) invalid()
        AiConfiguration(available, enabled, kind, url, text(json, "model", 200, blank = !available),
            fingerprint(json, "provider_fingerprint"), remote, bool(json, "automatic_new"),
            integer(json, "max_output_tokens", 128, 8192).toInt(), integer(json, "daily_attempt_limit", 1, 1000).toInt(), privateGateway)
    }

    fun analysis(auth: Credentials, source: RawCapture): CaptureAnalysis =
        parseAnalysis(call(auth, "/api/v1/ingestions/${id(source.id)}/analysis"), source)
    fun request(auth: Credentials, source: RawCapture, fingerprint: String, retry: Boolean, confirmProviderChange: Boolean = false): CaptureAnalysis {
        val path = "/api/v1/ingestions/${id(source.id)}/analysis" + if (retry) "/retry" else ""
        return parseAnalysis(call(auth, path, "POST", JSONObject()
            .put("source_revision", source.remoteRevision).put("provider_fingerprint", fingerprint)
            .put("consent", true).put("confirm_provider_change", confirmProviderChange), 202), source)
    }
    fun review(auth: Credentials, item: KnowledgeResult, action: String, content: String? = null) {
        val body = JSONObject().put("revision", item.revision).put("action", action)
        if (content != null) body.put("content", content)
        val json = call(auth, "/api/v1/ai/results/${id(item.id)}/review", "POST", body)
        validate {
            if (text(json, "id", 36) != item.id || integer(json, "revision", 1) != item.revision + 1 ||
                text(json, "status", 20) !in setOf("extracted", "corrected", "rejected") ||
                text(json, "verification", 20) !in setOf("unverified", "user_verified")) invalid()
        }
    }
    fun delete(auth: Credentials, item: KnowledgeResult) {
        call(auth, "/api/v1/ai/results/${id(item.id)}?revision=${item.revision}", "DELETE", expected = 204)
    }

    fun cardProvider(auth: Credentials): CardProvider = validate {
        val value = call(auth, "/api/v1/ai/cards/config")
        integer(value, "protocol_version", 1, 1)
        val kind = text(value, "kind", 20)
        if (kind !in setOf("disabled", "self_hosted", "cloud")) invalid()
        CardProvider(bool(value, "available"), kind, text(value, "provider_url", 2048, true), text(value, "model", 200, true),
            fingerprint(value, "provider_fingerprint"), text(value, "prompt_version", 100), bool(value, "private_gateway"))
    }
    fun cardRequests(auth: Credentials, source: RawCapture, resultId: String): List<ProposalBatch> = validate {
        val values = call(auth, "/api/v1/knowledge/${id(resultId)}/card-proposals").getJSONArray("requests")
        if (values.length() > 10) invalid()
        (0 until values.length()).map { parseCardBatch(values.getJSONObject(it), source).also { batch -> if (batch.resultId != resultId) invalid() } }
    }
    fun requestCards(auth: Credentials, source: RawCapture, request: LocalCardRequest): ProposalBatch = parseCardBatch(
        call(auth, "/api/v1/knowledge/${id(request.resultId)}/card-proposals", "POST", JSONObject()
            .put("request_id", id(request.id)).put("result_revision", request.resultRevision).put("source_revision", request.sourceRevision)
            .put("provider_fingerprint", request.providerFingerprint).put("consent", true).put("remote_consent", request.remoteConsent).put("new_generation", request.newGeneration), 202), source).also { if (it.id != request.id || it.resultId != request.resultId || it.resultRevision != request.resultRevision || it.providerFingerprint != request.providerFingerprint) invalid() }
    fun cardRequest(auth: Credentials, source: RawCapture, requestId: String): ProposalBatch =
        parseCardBatch(call(auth, "/api/v1/ai/card-requests/${id(requestId)}"), source).also { if (it.id != requestId) invalid() }
    private fun parseCardBatch(value: JSONObject, source: RawCapture): ProposalBatch = validate {
        val requestId = id(text(value, "id", 36))
        val resultId = id(text(value, "result_id", 36))
        val resultRevision = integer(value, "result_revision", 1)
        val sourceRevision = integer(value, "source_revision", 1, Int.MAX_VALUE.toLong()).toInt()
        val sourceHash = fingerprint(value, "source_hash")
        if (text(value, "capture_id", 36) != source.id || sourceRevision != source.remoteRevision || sourceHash != ProposalRules.hash(source.originalText)) throw AiProblem(AiFailure.SOURCE_CHANGED)
        val provider = fingerprint(value, "provider_fingerprint")
        val providerKind = text(value, "provider_kind", 20)
        if (providerKind !in setOf("self_hosted", "cloud")) invalid()
        val knowledge = fingerprint(value, "knowledge_hash")
        val job = id(text(value, "extraction_job_id", 36)); val run = id(text(value, "extraction_run_id", 36))
        val extractionProvider = fingerprint(value, "extraction_fingerprint")
        val model = text(value, "model", 200); val prompt = text(value, "prompt_version", 100)
        val schema = integer(value, "schema_version", 1, 1).toInt()
        val state = text(value, "state", 30)
        if (state !in setOf("QUEUED", "RUNNING", "RETRY_WAIT", "SUCCEEDED", "STALE", "ACTION_REQUIRED")) invalid()
        val error = text(value, "error_code", 64, true)
        if (!error.matches(Regex("[A-Z_]*"))) invalid()
        val rows = value.getJSONArray("proposals")
        if (rows.length() > 5 || (rows.length() > 0 && state != "SUCCEEDED")) invalid()
        val proposals = (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            val proposalId = id(text(row, "id", 36))
            if (text(row, "request_id", 36) != requestId) invalid()
            val evidence = text(row, "evidence", 2000)
            val start = integer(row, "source_start", 0, 20000).toInt(); val end = integer(row, "source_end", 1, 20000).toInt()
            val length = source.originalText.codePointCount(0, source.originalText.length)
            if (end <= start || end > length || source.originalText.substring(source.originalText.offsetByCodePoints(0, start), source.originalText.offsetByCodePoints(0, end)) != evidence) invalid()
            val question = text(row, "question", 2000); val answer = text(row, "answer", 2000)
            if (!com.nikodindon.memopousse.review.ReviewRules.valid(question, answer)) invalid()
            RemoteProposal(proposalId, question, answer, CardProvenance(ProposalRules.cardId(proposalId), proposalId, requestId, resultId,
                resultRevision, sourceRevision, sourceHash, knowledge, job, run, extractionProvider, provider, model, prompt, schema, evidence, start, end, providerKind = providerKind))
        }
        if (proposals.map { it.id }.toSet().size != proposals.size) invalid()
        ProposalBatch(requestId, resultId, resultRevision, source.id, state, error, provider, proposals)
    }

    private fun parseAnalysis(json: JSONObject, source: RawCapture): CaptureAnalysis = validate {
        if (text(json, "capture_id", 36) != source.id) invalid()
        val hash = MessageDigest.getInstance("SHA-256").digest(source.originalText.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        if (integer(json, "source_revision", 1) != source.remoteRevision.toLong() ||
            fingerprint(json, "source_hash") != hash) throw AiProblem(AiFailure.SOURCE_CHANGED)
        val state = text(json, "state", 30)
        val processing = text(json, "processing_state", 30)
        if (state !in states || processing !in states - "DISABLED") invalid()
        val error = text(json, "error_code", 64, blank = true)
        if (!error.matches(Regex("[A-Z_]*"))) invalid()
        val items = json.getJSONArray("results")
        if (items.length() > 30 || (items.length() > 0 && processing != "SUCCEEDED")) invalid()
        val results = (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            if (text(item, "capture_id", 36) != source.id || integer(item, "source_revision", 1) != source.remoteRevision.toLong()) invalid()
            val evidence = text(item, "evidence", 2000)
            val start = integer(item, "source_start", 0, 20000).toInt()
            val end = integer(item, "source_end", 1, 20000).toInt()
            val length = source.originalText.codePointCount(0, source.originalText.length)
            if (end <= start || end > length || source.originalText.substring(
                source.originalText.offsetByCodePoints(0, start), source.originalText.offsetByCodePoints(0, end)) != evidence) invalid()
            val confidence = item.opt("confidence") as? Number ?: invalid()
            if (!confidence.toDouble().isFinite() || confidence.toDouble() !in 0.0..1.0) invalid()
            val kind = text(item, "kind", 30)
            val status = text(item, "status", 20)
            val verification = text(item, "verification", 20)
            if (kind !in setOf("knowledge", "explore_topic", "personal_reflection") ||
                status !in setOf("extracted", "corrected") || verification !in setOf("unverified", "user_verified")) invalid()
            fingerprint(item, "provider_fingerprint")
            text(item, "language", 6)
            val processed = item.opt("processed_at") as? Number ?: invalid()
            if (!processed.toDouble().isFinite() || processed.toDouble() < 0) invalid()
            KnowledgeResult(id(text(item, "id", 36)), kind, text(item, "content", 3000),
                text(item, "theme", 100, true), text(item, "context", 1000, true), evidence, start, end,
                confidence.toDouble(), status, verification, integer(item, "revision", 1), text(item, "model", 200),
                text(item, "prompt_version", 100), integer(item, "schema_version", 1, 1).toInt(), text(item, "adapter", 100))
        }
        if (results.map { it.id }.toSet().size != results.size) invalid()
        CaptureAnalysis(state, processing, bool(json, "source_changed"), error,
            integer(json, "attempts", 0, 4).toInt(), results)
    }
}
