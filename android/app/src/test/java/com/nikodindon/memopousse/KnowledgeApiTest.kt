package com.nikodindon.memopousse

import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.knowledge.*
import com.nikodindon.memopousse.sync.Credentials
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class KnowledgeApiTest {
    private lateinit var server: LoopbackServer
    private lateinit var auth: Credentials
    private val api = HttpKnowledgeApi(true, 1000)
    private var response = ""
    private var code = 200
    private var requestBody = ""
    private var requestCount = 0
    private val source = RawCapture(UUID.randomUUID().toString(), "  🌱 日本 Le Japon compte 47 préfectures.\n", 100)
    private val itemId = UUID.randomUUID().toString()
    private val fingerprint = "a".repeat(64)
    @Before fun start() {
        server = LoopbackServer()
        server.handler = { request -> requestCount++; requestBody = request.body; Reply(code, response) }
        auth = Credentials("http://127.0.0.1:${server.port}", "synthetic-" + "x".repeat(32))
    }
    @After fun stop() { server.close() }
    private fun config() = JSONObject().put("protocol_version", 1).put("available", true).put("enabled", true)
        .put("kind", "self_hosted").put("provider_url", "http://127.0.0.1:8099/v1").put("model", "synthetic")
        .put("provider_fingerprint", fingerprint).put("remote_consent", false).put("automatic_new", false)
        .put("max_output_tokens", 2048).put("daily_attempt_limit", 100)
    private fun item() = JSONObject().put("id", itemId).put("capture_id", source.id).put("source_revision", 1)
        .put("kind", "knowledge").put("content", "Le Japon compte 47 préfectures.").put("theme", "Japon").put("context", "")
        .put("evidence", "Le Japon compte 47 préfectures.").put("source_start", source.originalText.codePointCount(0, source.originalText.indexOf("Le Japon")))
        .put("source_end", source.originalText.codePointCount(0, source.originalText.indexOf(".\n")+1))
        .put("confidence", 0.8).put("status", "extracted").put("verification", "unverified").put("revision", 1)
        .put("language", "fr").put("model", "synthetic").put("prompt_version", "memopousse-extract-1")
        .put("schema_version", 1).put("adapter", "openai-chat-1").put("provider_fingerprint", fingerprint).put("processed_at", 1800000000.0)
    private fun analysis() = JSONObject().put("capture_id", source.id).put("source_revision", 1)
        .put("source_hash", MessageDigest.getInstance("SHA-256").digest(source.originalText.toByteArray()).joinToString("") { "%02x".format(it) })
        .put("state", "SUCCEEDED").put("processing_state", "SUCCEEDED").put("source_changed", false)
        .put("error_code", "").put("attempts", 1).put("results", JSONArray().put(item()))
    private fun expect(reason: AiFailure, block: () -> Unit) {
        try { block(); fail("Expected ${reason.name}") } catch (problem: AiProblem) { assertEquals(reason, problem.reason) }
    }
    @Test fun providerConfigurationAndConsentHaveNoProviderCredentials() {
        response = config().toString()
        val value = api.configuration(auth)
        assertEquals("self_hosted", value.kind)
        assertFalse(value.remoteConsent)
        api.authorize(auth, value.fingerprint, true, false, false)
        val body = JSONObject(requestBody)
        assertEquals(false, body.getBoolean("automatic_new"))
        assertEquals(fingerprint, body.getString("provider_fingerprint"))
        assertFalse(body.has("provider_url")); assertFalse(body.has("api_key")); assertFalse(body.has("token"))
    }
    @Test fun cloudCannotBeEnabledWithoutAnExplicitRemoteConsent() {
        response = config().put("kind", "cloud").put("provider_url", "https://provider.example/v1").toString()
        expect(AiFailure.INCOMPATIBLE) { api.configuration(auth) }
        response = config().put("kind", "cloud").put("provider_url", "https://provider.example/v1").put("remote_consent", true).toString()
        assertEquals("cloud", api.configuration(auth).kind)
    }
    @Test fun localCloudProxyRemainsCloudAndNeedsExplicitGatewayPermission() {
        response = config().put("kind", "cloud").put("remote_consent", true).toString()
        expect(AiFailure.INCOMPATIBLE) { api.configuration(auth) }
        response = config().put("kind", "cloud").put("remote_consent", true).put("private_gateway", true).toString()
        val result = api.configuration(auth)
        assertTrue(result.privateGateway)
        assertEquals("cloud", result.kind)
        assertTrue(result.remoteConsent)
    }
    @Test fun validatesSourceRevisionHashQuoteAndUnicodeOffsets() {
        val expected = "Le Japon compte 47 préfectures."
        val start = source.originalText.indexOf(expected)
        val end = start + expected.length
        val entry = item().put("source_start", source.originalText.codePointCount(0, start))
            .put("source_end", source.originalText.codePointCount(0, end))
        response = analysis().put("results", JSONArray().put(entry)).toString()
        val value = api.analysis(auth, source)
        assertEquals(expected, value.results.single().evidence)
        assertEquals("unverified", value.results.single().verification)
        assertEquals("SUCCEEDED", value.state)
    }
    @Test fun refusesForeignSourceAndRemoteEditsWithoutImportingText() {
        for (json in listOf(analysis().put("source_revision", 2), analysis().put("source_hash", "b".repeat(64)))) {
            response = json.toString(); expect(AiFailure.SOURCE_CHANGED) { api.analysis(auth, source) }
        }
        response = analysis().put("capture_id", UUID.randomUUID().toString()).toString()
        expect(AiFailure.INCOMPATIBLE) { api.analysis(auth, source) }
        assertTrue(source.originalText.startsWith("  🌱"))
    }
    @Test fun refusesUnjustifiedClaimsMalformedMetadataAndDuplicates() {
        for (entry in listOf(item().put("evidence", "invented"), item().put("source_start", -1),
            item().put("confidence", 2), item().put("verification", "verified_by_model"),
            item().put("kind", "tool"), item().put("schema_version", 2), item().put("revision", "1"),
            item().put("capture_id", UUID.randomUUID().toString()))) {
            response = analysis().put("results", JSONArray().put(entry)).toString()
            expect(AiFailure.INCOMPATIBLE) { api.analysis(auth, source) }
        }
        response = analysis().put("results", JSONArray().put(item()).put(item())).toString()
        expect(AiFailure.INCOMPATIBLE) { api.analysis(auth, source) }
    }
    @Test fun serverStateDoesNotImplySuccessWithoutAValidResponse() {
        for (state in listOf("UNANALYSED", "DISABLED", "QUEUED", "RUNNING", "RETRY_WAIT", "ACTION_REQUIRED", "STALE")) {
            response = analysis().put("state", state).put("processing_state", if (state == "DISABLED") "QUEUED" else state)
                .put("results", JSONArray()).toString()
            assertEquals(state, api.analysis(auth, source).state)
        }
        response = analysis().put("processing_state", "RUNNING").toString()
        expect(AiFailure.INCOMPATIBLE) { api.analysis(auth, source) }
    }
    @Test fun manualRequestIsExplicitAndDoesNotSendTheSourceAgain() {
        code = 202
        response = analysis().put("state", "QUEUED").put("processing_state", "QUEUED").put("results", JSONArray()).toString()
        api.request(auth, source, fingerprint, false)
        val body = JSONObject(requestBody)
        assertTrue(body.getBoolean("consent")); assertEquals(1, body.getInt("source_revision"))
        assertFalse(body.getBoolean("confirm_provider_change"))
        assertFalse(body.has("original_text")); assertFalse(body.has("token"))
        api.request(auth, source, fingerprint, true, true)
        assertTrue(JSONObject(requestBody).getBoolean("confirm_provider_change"))
    }
    @Test fun httpErrorsHaveSafeActionableTypes() {
        for ((status, failure) in listOf(401 to AiFailure.AUTH, 409 to AiFailure.CONFLICT,
            422 to AiFailure.CONFIGURATION, 429 to AiFailure.LIMITED, 500 to AiFailure.UNREACHABLE,
            503 to AiFailure.UNAVAILABLE, 302 to AiFailure.INCOMPATIBLE)) {
            code = status; response = "private-server-error"
            expect(failure) { api.analysis(auth, source) }
        }
        code = 404
        expect(AiFailure.INCOMPATIBLE) { api.configuration(auth) }
        expect(AiFailure.NOT_FOUND) { api.analysis(auth, source) }
    }
    @Test fun malformedAndOversizedServerRepliesAreNeverRendered() {
        for (body in listOf("bad json", "[]", "{}", " ".repeat(2097153))) {
            response = body; expect(AiFailure.INCOMPATIBLE) { api.analysis(auth, source) }
        }
    }
    @Test fun invalidBackendConfigurationNeverSendsRequests() {
        expect(AiFailure.CONFIGURATION) { api.configuration(Credentials("http://example.invalid", auth.token)) }
        expect(AiFailure.AUTH) { api.configuration(Credentials(auth.url, "")) }
        assertEquals(0, requestCount)
    }
    @Test fun resultCorrectionAndDeletionUseExpectedRevisions() {
        val expected = "Le Japon compte 47 préfectures."
        val offset = source.originalText.indexOf(expected)
        val entry = item().put("source_start", source.originalText.codePointCount(0, offset))
            .put("source_end", source.originalText.codePointCount(0, offset + expected.length))
        response = analysis().put("results", JSONArray().put(entry)).toString()
        val result = api.analysis(auth, source).results.single()
        response = JSONObject().put("id", result.id).put("revision", 2).put("status", "corrected")
            .put("verification", "unverified").toString()
        api.review(auth, result, "correct", "Correction humaine 🌱")
        assertEquals("Correction humaine 🌱", JSONObject(requestBody).getString("content"))
        assertEquals(1, JSONObject(requestBody).getInt("revision"))
        code = 204; response = ""
        api.delete(auth, result)
    }
}
