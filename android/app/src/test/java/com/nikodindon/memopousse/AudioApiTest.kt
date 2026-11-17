package com.nikodindon.memopousse

import com.nikodindon.memopousse.audio.*
import com.nikodindon.memopousse.sync.Credentials
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*

class AudioApiTest {
    private val server = LoopbackServer()
    private val auth = Credentials("http://127.0.0.1:${server.port}", "synthetic-" + "x".repeat(32))
    private val api = AudioApi(true)
    private val id = UUID.randomUUID().toString()
    private val fp = "a".repeat(64)
    private val sha = "b".repeat(64)
    private fun reply() = JSONObject().put("id", id).put("sha256", sha).put("provider_fingerprint", fp)
        .put("state", "READY").put("text", "  Synthétique 日本 🌱\n").put("error_code", "")
        .put("model", "exact-stt-model").put("provider_kind", "self_hosted")
        .put("provider_url", "http://127.0.0.1:9000/v1").put("attempts", 1)
    @After fun close() { server.close() }
    @Test fun preservesUnicodeAndExactProvenance() {
        server.handler = { Reply(200, reply().toString()) }
        val value = api.status(auth, id)
        assertEquals("  Synthétique 日本 🌱\n", value.text)
        assertEquals("exact-stt-model", value.model)
        assertEquals(fp, value.fingerprint)
    }
    @Test fun uploadTransmitsOnlyBackendCredentialsAndExplicitConsent() {
        val file = File.createTempFile("synthetic", ".wav")
        try {
            file.writeText("synthetic audio bytes")
            server.handler = {
                assertEquals("Bearer ${auth.token}", it.headers["authorization"])
                assertEquals("true", it.headers["x-stt-consent"])
                assertEquals("false", it.headers["x-stt-cloud-consent"])
                assertNull("UI locale must never force French transcription", it.headers["x-audio-language"])
                assertEquals(sha, it.headers["x-audio-sha256"])
                assertEquals("synthetic audio bytes", it.body)
                Reply(201, reply().toString())
            }
            val d = AudioDraft(id, "$id.wav", 1, "fr", UUID.randomUUID().toString(), sha256 = sha, providerFingerprint = fp, mime = "audio/wav")
            assertEquals(id, api.upload(auth, d, file).id)
        } finally { file.delete() }
    }
    @Test fun recognizesDetectedJapaneseWithoutTranslating() {
        server.handler = { Reply(200, reply().put("text", "今日は新しいことを学びました。")
            .put("detected_language", "ja").toString()) }
        val result = api.status(auth, id)
        assertEquals("ja", result.detectedLanguage)
        assertEquals("今日は新しいことを学びました。", result.text)
    }
    @Test fun rejectsMalformedStateHashAndEmptySuccess() {
        for (j in listOf(reply().put("state", "FAKE_SUCCESS"), reply().put("sha256", "bad"),
            reply().put("text", ""), reply().put("text", "\u0000"), reply().put("attempts", 5))) {
            server.handler = { Reply(200, j.toString()) }
            assertThrows(Exception::class.java) { api.status(auth, id) }
        }
    }
    @Test fun httpErrorsRemainSanitizedAndAreNeverRetried() {
        for (code in listOf(401,403,404,409,413,429,500)) {
            var calls = 0
            server.handler = { calls++; Reply(code, "private upstream details") }
            val failure = assertThrows(AudioHttpFailure::class.java) { api.status(auth, id) }
            assertEquals(code, failure.code); assertEquals(1, calls)
            assertFalse(failure.message!!.contains("private"))
        }
    }
    @Test fun redirectsCannotForwardBearerToAnotherOrigin() {
        var calls = 0
        server.handler = { calls++; Reply(307, "", mapOf("Location" to "http://example.net/forbidden")) }
        assertThrows(Exception::class.java) { api.status(auth, id) }
        assertEquals(1, calls)
    }
    @Test fun releaseRejectsLoopbackHttp() {
        var calls = 0
        server.handler = { calls++; Reply(200, reply().toString()) }
        assertThrows(Exception::class.java) { AudioApi(false).status(auth, id) }
        assertEquals(0, calls)
    }
    @Test fun uploadUsesOnlyExplicitLanguageChoice() {
        val file = File.createTempFile("synthetic", ".wav")
        try {
            file.writeText("synthetic audio fixture")
            for (code in listOf("fr", "ja")) {
                server.handler = {
                    assertEquals(code, it.headers["x-audio-language"])
                    Reply(201, reply().toString())
                }
                api.upload(auth, AudioDraft(id, "$id.wav", 1, "fr", UUID.randomUUID().toString(),
                    requestedLanguage = code, sha256 = sha, providerFingerprint = fp), file)
            }
        } finally { file.delete() }
    }
}
