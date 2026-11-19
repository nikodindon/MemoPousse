package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.audio.AudioDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val names = mutableListOf<String>()
    private val databases = mutableListOf<CaptureDatabase>()
    private fun uuid() = UUID.randomUUID().toString()
    private fun database(): CaptureDatabase {
        val name = "backup-test-${uuid()}.db"; names += name
        return Room.databaseBuilder(context, CaptureDatabase::class.java, name).build().also { databases += it }
    }
    @After fun cleanup() { databases.forEach { it.close() }; names.forEach { context.deleteDatabase(it) } }
    private suspend fun fixture(db: CaptureDatabase): BackupPayload {
        val captures = CaptureRepository(db)
        val reviews = ReviewRepository(db) { 3000L }
        val c = (1..3).map { captures.saveWithId(uuid(), "  Source $it 日本 🌱\n", "fr") }
        val first = reviews.create(uuid(), c[0], "Avant ?", "Avant 🌱")
        reviews.create(uuid(), c[0], "Jamais ?", "Jamais")
        reviews.create(uuid(), c[1], "Autre ?", "Deux")
        // Include several cards in a session; grade the first card on revision 1.
        var session = reviews.start(false)
        while (db.reviews().next(session) != null) { val step = db.reviews().next(session)!!; reviews.reveal(step.id); reviews.grade(step.id, 2) }
        reviews.edit(first, 1, "Après ?", "Après 日本")
        session = reviews.start(false)
        while (db.reviews().next(session)?.cardId != first) { val s = db.reviews().next(session)!!; reviews.reveal(s.id); reviews.grade(s.id, 3) }
        val step = db.reviews().next(session)!!; reviews.reveal(step.id); reviews.grade(step.id, 4)
        reviews.finish(session)
        val interrupted = reviews.start(false)
        reviews.reveal(db.reviews().next(interrupted)!!.id); reviews.finish(interrupted)
        // A genuinely never-reviewed card, plus a revealed pending step in an active session.
        reviews.create(uuid(), c[2], "Neuve ?", "Neuve")
        session = reviews.start(false); reviews.reveal(db.reviews().next(session)!!.id)
        return BackupRepository(db).snapshot()
    }
    private suspend fun rejected(code: String, action: suspend () -> Unit) {
        try { action(); fail("Expected refusal") } catch (e: BackupFailure) { assertEquals(code, e.code) }
    }
    @Test fun archiveRestoresEveryBusinessFieldAndReimportIsIdempotent() = runBlocking {
        val source = database(); val original = fixture(source)
        val archive = BackupFormat.read(BackupFormat.bytes(original).inputStream())
        val target = database(); val repo = BackupRepository(target)
        assertEquals(original.counts.total, repo.preview(archive.payload).newObjects)
        assertEquals(0, repo.preview(archive.payload).conflicts)
        repo.restore(archive.payload)
        val restored = repo.snapshot()
        assertEquals(original.captures.toSet(), restored.captures.toSet())
        assertEquals(original.cards.toSet(), restored.cards.toSet())
        assertEquals(original.sessions.map { if (it.state == "ACTIVE") it.copy(state = "STOPPED") else it }.toSet(), restored.sessions.toSet())
        assertEquals(original.steps.toSet(), restored.steps.toSet())
        assertEquals(original.events.sortedBy { it.sequence }.map { it.copy(sequence = 0) }, restored.events.sortedBy { it.sequence }.map { it.copy(sequence = 0) })
        val before = BackupFormat.payloadHash(restored)
        val result = repo.restore(archive.payload)
        assertEquals(0, result.newObjects); assertEquals(original.counts.total, result.existingObjects)
        assertEquals(before, BackupFormat.payloadHash(repo.snapshot()))
        assertNull(target.reviews().active())
        assertTrue(target.captures().operations().isEmpty())
        assertEquals(source.reviews().statistics(0, Long.MAX_VALUE).first(), target.reviews().statistics(0, Long.MAX_VALUE).first())
        val session = ReviewRepository(target).start(false)
        val step = target.reviews().next(session)!!; assertFalse(step.revealed)
        ReviewRepository(target).reveal(step.id); ReviewRepository(target).grade(step.id, 3)
        assertEquals(original.events.size + 1, repo.snapshot().events.size)
    }
    @Test fun divergentCardAbortsAllAndPreviewNeverWrites() = runBlocking {
        val p = fixture(database()); val target = database(); val repo = BackupRepository(target)
        val card = p.cards[0]
        val source = p.captures.single { it.id == card.captureId }
        target.captures().insert(RawCapture(source.id, source.originalText, source.createdAt, source.language))
        target.reviews().insertCard(card.copy(question = "Local correction"))
        val hash = BackupFormat.payloadHash(repo.snapshot())
        assertTrue(repo.preview(p).conflicts > 0)
        assertEquals(hash, BackupFormat.payloadHash(repo.snapshot()))
        rejected("CONFLICT") { repo.restore(p) }
        assertEquals(hash, BackupFormat.payloadHash(repo.snapshot()))
    }
    @Test fun sqlFailureMidImportRollsBackEveryTable() = runBlocking {
        val p = fixture(database()); val target = database(); val repo = BackupRepository(target)
        target.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_restore BEFORE INSERT ON review_events BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { repo.restore(p); fail("Expected rollback") } catch (_: android.database.sqlite.SQLiteException) { }
        assertEquals(0, repo.snapshot().counts.total)
        assertTrue(target.captures().operations().isEmpty())
    }
    @Test fun repeatedImportKeepsExistingActiveSessionAndRefusesOlderHistoryBackfill() = runBlocking {
        val db = database(); val p = fixture(db)
        val repo = BackupRepository(db)
        val before = BackupFormat.payloadHash(repo.snapshot())
        assertEquals(0, repo.restore(p).newObjects)
        assertEquals(before, BackupFormat.payloadHash(repo.snapshot()))
        assertNotNull(db.reviews().active())
        // Restoring older events after a later event must not silently change the order.
        val target = database()
        val cardId = p.events.groupBy { it.cardId }.entries.first { it.value.size > 1 }.key
        val ordered = p.events.filter { it.cardId == cardId }.sortedBy { it.sequence }
        val latest = ordered.last()
        val subset = p.copy(events = listOf(latest), steps = p.steps.filter { it.id == latest.id },
            sessions = p.sessions.filter { it.id == latest.sessionId })
        BackupRepository(target).restore(subset)
        val targetBefore = BackupFormat.payloadHash(BackupRepository(target).snapshot())
        rejected("CONFLICT") { BackupRepository(target).restore(p) }
        assertEquals(targetBefore, BackupFormat.payloadHash(BackupRepository(target).snapshot()))
    }
    @Test fun oversizedTextIsRefusedBeforeRoomMaterializesTheSnapshot() = runBlocking {
        val db = database()
        val text = "x".repeat(20000)
        val ids = List(900) { uuid() }
        db.withTransaction {
            ids.forEach { db.captures().insert(RawCapture(it, text, 1000)) }
        }
        assertEquals(18000000L, db.backups().captureTextBytes(BackupLimits.CAPTURES + 1))
        rejected("LIMIT") { BackupRepository(db).snapshot() }
        val tiny = BackupPayload(ids.map { BackupCapture(it, "short", 1000, "fr") }, emptyList(), emptyList(), emptyList(), emptyList())
        rejected("LIMIT") { BackupRepository(db).preview(tiny) }
        assertEquals(900L, db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM captures").use { it.moveToFirst(); it.getLong(0) })
    }
    @Test fun synchronizedExistingRowsConfigOutboxAudioRemainUntouchedAndNewCapturesStayLocal() = runBlocking {
        val p = fixture(database()); val target = database(); val repo = BackupRepository(target)
        val cfg = SyncConfig(url = "https://personal.invalid", encryptedToken = "synthetic-cipher", enabled = true, epoch = uuid())
        target.captures().configure(cfg)
        val c = p.captures[0]
        val existing = RawCapture(c.id, c.originalText, c.createdAt, c.language, syncState = "SYNCED", serverUrl = cfg.url, remoteRevision = 7)
        target.captures().insert(existing)
        val pending = RawCapture(uuid(), "Pending untouched", 1000, "fr", syncState = "PENDING", serverUrl = cfg.url)
        target.captures().insert(pending)
        val operation = OutboxOperation(pending.id, uuid(), "CREATE", cfg.url, 1000)
        target.captures().enqueue(operation)
        val audio = AudioDraft(uuid(), "private-audio-file.m4a", 1000, "fr", c.id, state = "APPROVED", receivedText = "PRIVATE_RAW_STT_SENTINEL", editedText = c.originalText, providerUrl = "https://private-provider.invalid")
        target.audios().insert(audio)
        repo.restore(p)
        assertEquals(existing, target.captures().find(c.id))
        assertEquals(cfg, target.captures().config())
        assertEquals(audio, target.audios().find(audio.id))
        val exported = String(BackupFormat.bytes(repo.snapshot()), Charsets.UTF_8)
        for (excluded in listOf(cfg.url, cfg.encryptedToken, audio.fileName, audio.receivedText, audio.providerUrl)) assertFalse(exported.contains(excluded))
        assertEquals(listOf(operation), target.captures().operations())
        for (row in p.captures.drop(1)) assertEquals("LOCAL_ONLY", target.captures().find(row.id)!!.syncState)
    }
    @Test fun knownDeletedSourceCannotBeResurrected() = runBlocking {
        val p = fixture(database()); val target = database(); val c = p.captures[0]
        target.captures().insert(RawCapture(c.id, c.originalText, c.createdAt, c.language, deleted = true, serverUrl = "https://test.invalid"))
        rejected("CONFLICT") { BackupRepository(target).restore(p) }
        assertTrue(target.captures().find(c.id)!!.deleted)
        assertTrue(target.reviews().candidates(false).isEmpty())
    }
    @Test fun collisionsAreRecheckedAfterPreview() = runBlocking {
        val p = fixture(database()); val target = database(); val repo = BackupRepository(target)
        assertEquals(0, repo.preview(p).conflicts)
        val c = p.captures[0]
        target.captures().insert(RawCapture(c.id, "Changed after preview", c.createdAt, c.language))
        rejected("CONFLICT") { repo.restore(p) }
        assertEquals("Changed after preview", target.captures().find(c.id)!!.originalText)
        assertTrue(target.reviews().candidates(false).isEmpty())
    }
    @Test fun globalSequenceRebasePreservesExistingEventsAndDoesNotBreakRepeatImport() = runBlocking {
        val p = fixture(database()); val target = database(); val existing = fixture(target)
        val oldEvents = existing.events.toSet()
        val repo = BackupRepository(target); repo.restore(p)
        assertTrue(repo.snapshot().events.containsAll(oldEvents))
        val imported = repo.snapshot().events.filter { it.id in p.events.map { e -> e.id } }
        assertTrue(imported.all { it.sequence > oldEvents.maxOf { e -> e.sequence } })
        val hash = BackupFormat.payloadHash(repo.snapshot())
        assertEquals(0, repo.restore(p).newObjects)
        assertEquals(hash, BackupFormat.payloadHash(repo.snapshot()))
    }
}
