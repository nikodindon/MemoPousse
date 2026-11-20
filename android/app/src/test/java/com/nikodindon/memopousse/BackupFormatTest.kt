package com.nikodindon.memopousse

import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.review.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.util.UUID

class BackupFormatTest {
    private fun id(n: Int) = UUID(0, n.toLong()).toString()
    private fun fixture(): BackupPayload {
        val capture = BackupCapture(id(1), "  Découverte 日本 🌱\nTrois cœurs.", 1000, "fr")
        val card = ReviewCard(id(2), capture.id, "Question actuelle ?", "Trois 日本", 1000, 2000, 2)
        val other = ReviewCard(id(3), capture.id, "Jamais révisée ?", "Oui", 1000, 1000)
        val session = ReviewSession(id(4), 1000, "COMPLETE", 2000)
        val active = ReviewSession(id(5), 2000)
        val step = ReviewStep(id(6), session.id, card.id, 0, 1, true, "GRADED")
        val pending = ReviewStep(id(7), active.id, card.id, 0, 2, true)
        val event = ReviewEvent(step.id, card.id, session.id, 1, 1000, 9, 2, "Ancienne question ?", "Ancienne réponse 🌱")
        return BackupPayload(listOf(capture), listOf(card, other), listOf(session, active), listOf(step, pending), listOf(event))
    }
    private fun read(bytes: ByteArray) = BackupFormat.read(bytes.inputStream())
    private fun rejected(code: String? = null, action: () -> Unit) {
        try { action(); fail("Expected invalid archive") }
        catch (e: BackupFailure) { if (code != null) assertEquals(code, e.code) }
    }
    private fun mutate(block: (JSONObject) -> Unit): ByteArray {
        val value = JSONObject(String(BackupFormat.bytes(fixture()), Charsets.UTF_8)); block(value)
        return value.toString().toByteArray(Charsets.UTF_8)
    }
    @Test fun roundTripPreservesUnicodeSpacingVersionsAndHistoricalContent() {
        val p = fixture(); val archive = read(BackupFormat.bytes(p, 1234567))
        assertEquals(1234567L, archive.createdAt)
        assertEquals(p.captures, archive.payload.captures)
        assertEquals(p.cards, archive.payload.cards)
        assertEquals(p.sessions, archive.payload.sessions)
        assertEquals(p.steps, archive.payload.steps)
        assertEquals(p.events, archive.payload.events)
        assertEquals(1, archive.payload.counts.historicalRevisions)
    }
    @Test fun canonicalPayloadIgnoresInputArrayAndObjectOrder() {
        val p = fixture()
        val a = BackupFormat.bytes(p, 0)
        val b = BackupFormat.bytes(p.copy(cards = p.cards.reversed(), sessions = p.sessions.reversed(), steps = p.steps.reversed()), 0)
        assertArrayEquals(a, b)
        assertEquals(BackupFormat.payloadHash(p), read(a).payloadHash)
        assertEquals(read(a).payloadHash, read(JSONObject(String(a)).toString(2).toByteArray()).payloadHash)
    }
    @Test fun excludesEveryNonPortableFieldByExactWhitelists() {
        val root = JSONObject(String(BackupFormat.bytes(fixture())))
        val payload = root.getJSONObject("payload")
        assertEquals(setOf("captures", "review_cards", "review_sessions", "review_steps", "review_events", "review_card_provenance"), payload.keys().asSequence().toSet())
        assertEquals(setOf("id", "original_text", "created_at", "language"), payload.getJSONArray("captures").getJSONObject(0).keys().asSequence().toSet())
        for (field in listOf("encryptedToken", "serverUrl", "syncState", "sync_outbox", "tombstones", "audio_drafts", "receivedText", "credentials", "providerUrl", "budgets")) {
            assertFalse(String(BackupFormat.bytes(fixture())).contains(field))
        }
    }
    @Test fun rejectsVersionAndMissingOrUnknownFields() {
        rejected("UNSUPPORTED") { read(mutate { it.put("schema_version", 3) }) }
        rejected("UNSUPPORTED") { read(mutate { it.put("application_schema_version", 7) }) }
        rejected("INVALID") { read(mutate { it.remove("created_at") }) }
        rejected("INVALID") { read(mutate { it.put("secret", "not allowed") }) }
        rejected("INVALID") { read(mutate { it.getJSONObject("payload").getJSONArray("captures").getJSONObject(0).put("server_url", "https://private.invalid") }) }
    }
    @Test fun rejectsCorruptionAndUnsupportedIntegrityAlgorithms() {
        rejected("INTEGRITY") { read(mutate { it.getJSONObject("integrity").put("payload_sha256", "0".repeat(64)) }) }
        rejected("INTEGRITY") { read(mutate { it.getJSONObject("payload").getJSONArray("captures").getJSONObject(0).put("original_text", "Changed") }) }
        rejected("INVALID") { read(mutate { it.getJSONObject("integrity").put("algorithm", "MD5") }) }
    }
    @Test fun strictSyntaxDuplicateKeysFloatsAndTruncationAreRejected() {
        for (text in listOf("", "{}", "[]", "{\"format\":\"a\",\"format\":\"b\"}", "{\"a\":01}", "{\"a\":1.0}", "{\"a\":NaN}", "{\"a\":1e3}", "{\"a\":1,}", "{\"a\":\"\\uD800\"}", "{\"a\":9223372036854775808}", "{\"a\":true} garbage")) {
            rejected { read(text.toByteArray()) }
        }
        val bytes = BackupFormat.bytes(fixture())
        rejected { read(bytes.copyOf(bytes.size - 1)) }
        rejected { read(byteArrayOf(0xc3.toByte(), 0x28)) }
        rejected { read(mutate { it.put("schema_version", "1") }) }
    }
    @Test fun sizeAndStringLimitsAreEnforced() {
        val giant = object : InputStream() { var remaining = BackupLimits.BYTES + 1; override fun read(): Int = if (remaining-- > 0) ' '.code else -1 }
        rejected("LIMIT") { BackupFormat.read(giant) }
        rejected { BackupValidator.validate(fixture().copy(captures = listOf(fixture().captures[0].copy(originalText = "x".repeat(20001))))) }
        rejected { BackupValidator.validate(fixture().copy(cards = listOf(fixture().cards[0].copy(question = " ")))) }
    }
    @Test fun rejectsInvalidUuidsDatesRevisionsAndRatings() {
        val p = fixture()
        rejected { BackupValidator.validate(p.copy(captures = listOf(p.captures[0].copy(id = "bad")))) }
        rejected { BackupValidator.validate(p.copy(captures = listOf(p.captures[0].copy(createdAt = -1)))) }
        rejected { BackupValidator.validate(p.copy(cards = listOf(p.cards[0].copy(revision = 0)))) }
        rejected { BackupValidator.validate(p.copy(events = listOf(p.events[0].copy(rating = 5)))) }
        rejected { read(mutate { it.put("created_at", "2026-02-30T12:00:00Z") }) }
        rejected { read(mutate { it.put("created_at", "2026-01-01T00:00:00.000000001Z") }) }
    }
    @Test fun rejectsDuplicateIdsSequencesOrphanedRelationshipsAndInvalidStates() {
        val p = fixture()
        rejected { BackupValidator.validate(p.copy(events = p.events + p.events)) }
        rejected { BackupValidator.validate(p.copy(captures = p.captures + p.captures)) }
        rejected { BackupValidator.validate(p.copy(cards = p.cards.map { it.copy(captureId = id(99)) })) }
        rejected { BackupValidator.validate(p.copy(steps = p.steps.map { it.copy(sessionId = id(99)) })) }
        rejected { BackupValidator.validate(p.copy(events = p.events.map { it.copy(sequence = 0) })) }
        rejected { BackupValidator.validate(p.copy(steps = p.steps.map { it.copy(state = "UNKNOWN") })) }
        rejected { BackupValidator.validate(p.copy(events = p.events.map { it.copy(cardRevision = 2) })) }
        rejected { BackupValidator.validate(p.copy(steps = p.steps.map { it.copy(position = -1) })) }
    }
    @Test fun allowsEmptyArchiveAndMultipleCardsWithoutInventingEvents() {
        val empty = BackupPayload(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, read(BackupFormat.bytes(empty)).payload)
        assertEquals(2, read(BackupFormat.bytes(fixture())).payload.cards.size)
    }
    @Test fun historicalRevisionCannotHaveTwoDifferentContentsOrDuplicateSequences() {
        val p = fixture()
        val session = ReviewSession(id(20), 1000, "COMPLETE", 2000)
        val step = p.steps[0].copy(id = id(21), sessionId = session.id)
        val event = p.events[0].copy(id = step.id, sessionId = session.id, sequence = 10)
        val both = p.copy(sessions = p.sessions + session, steps = p.steps + step, events = p.events + event)
        BackupValidator.validate(both)
        rejected { BackupValidator.validate(both.copy(events = p.events + event.copy(answer = "Different historical answer"))) }
        rejected { BackupValidator.validate(both.copy(events = p.events + event.copy(sequence = 9))) }
    }
    @Test fun closeAndWriteFailuresMustPropagateRatherThanReportSuccess() {
        var closed = false
        val stream = object : ByteArrayInputStream("synthetic".toByteArray()) { override fun close() { closed = true; super.close() } }
        try {
            BackupStreams.write(stream) { object : ByteArrayOutputStream() { override fun close() { throw IOException("synthetic close failure") } } }
            fail("Close failure must propagate")
        } catch (_: IOException) { }
        assertTrue(closed)
        try {
            BackupStreams.write(ByteArrayInputStream(byteArrayOf(1))) { object : OutputStream() { override fun write(b: Int) { throw IOException("synthetic write failure") } } }
            fail("Write failure must propagate")
        } catch (_: IOException) { }
    }
    @Test fun oversizedExportAndObjectCountsAreRefusedWithoutPartialSuccess() {
        val capture = fixture().captures[0]
        val tooMany = fixture().copy(captures = List(BackupLimits.CAPTURES + 1) { capture })
        rejected("LIMIT") { BackupValidator.validate(tooMany) }
        val large = BackupPayload(List(900) { capture.copy(id = id(100 + it), originalText = "x".repeat(20000)) },
            emptyList(), emptyList(), emptyList(), emptyList())
        rejected("LIMIT") { BackupFormat.write(large, 1000, object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray, off: Int, len: Int) {}
        }) }
    }
}
