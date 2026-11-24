package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.audio.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReviewPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "review-test-${UUID.randomUUID()}.db"
    private lateinit var db: CaptureDatabase
    private lateinit var captures: CaptureRepository
    private lateinit var repo: ReviewRepository
    private fun uuid() = UUID.randomUUID().toString()
    private fun open() {
        db = Room.databaseBuilder(context, CaptureDatabase::class.java, name).addMigrations(
            CaptureDatabase.MIGRATION_1_2, CaptureDatabase.MIGRATION_2_3,
            CaptureDatabase.MIGRATION_3_4, CaptureDatabase.MIGRATION_4_5, CaptureDatabase.MIGRATION_5_6, CaptureDatabase.MIGRATION_6_7, CaptureDatabase.MIGRATION_7_8).build()
        captures = CaptureRepository(db)
        repo = ReviewRepository(db) { 1000L }
    }
    @Before fun setup() { open() }
    @After fun cleanup() { db.close(); context.deleteDatabase(name) }
    private suspend fun source() = captures.save("  Source 🌱 日本\n", "fr")
    private suspend fun card(source: String? = null, q: String = "Question ?") = repo.create(uuid(), source ?: source(), q, "  Trois 🌱 日本\n")
    private suspend fun grade(session: String, rating: Int) {
        val step = db.reviews().next(session)!!
        repo.reveal(step.id); repo.grade(step.id, rating)
    }
    private suspend fun rejected(block: suspend () -> Unit) {
        try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { } catch (_: IllegalStateException) { }
    }
    @Test fun multipleManualCardsDoNotMutateSourceOrOutbox() = runBlocking {
        val source = source()
        val a = card(source); val b = card(source, "Autre ?")
        assertNotEquals(a, b); assertNotEquals(source, a)
        assertEquals(2, db.reviews().count("").first())
        assertEquals("  Source 🌱 日本\n", captures.dao.find(source)!!.originalText)
        assertTrue(captures.dao.operations().isEmpty())
    }
    @Test fun identifiedCreationIsIdempotentAndRejectsCollision() = runBlocking {
        val source = source(); val id = uuid()
        coroutineScope { listOf(async { repo.create(id, source, "q", "a") }, async { repo.create(id, source, "q", "a") }).forEach { it.await() } }
        assertEquals(1, db.reviews().count("").first())
        rejected { repo.create(id, source, "changed", "a") }
    }
    @Test fun invalidInputMissingAndDeletedSourcesRejected() = runBlocking {
        val source = source()
        rejected { repo.create(uuid(), source, " ", "a") }
        rejected { repo.create(uuid(), source, "q", "a".repeat(10001)) }
        rejected { card(uuid()) }
        captures.configure(SyncConfig(url = "https://example.test", encryptedToken = "synthetic", enabled = true), true)
        captures.delete(source)
        rejected { card(source) }
        assertEquals(0, db.reviews().count("").first())
    }
    @Test fun gradesRequireExplicitRevealAndValidRating() = runBlocking {
        card(); val session = repo.start(false); val step = db.reviews().next(session)!!
        rejected { repo.grade(step.id, 3) }
        repo.reveal(step.id)
        rejected { repo.grade(step.id, 5) }
        assertNull(db.reviews().event(step.id))
    }
    @Test fun doubleTapIsExactlyOneEventAndNextAnswerIsHidden() = runBlocking {
        val source = source(); card(source); card(source, "Autre ?")
        val session = repo.start(false); val step = db.reviews().next(session)!!
        repo.reveal(step.id)
        coroutineScope { listOf(async { repo.grade(step.id, 1) }, async { repo.grade(step.id, 4) }).forEach { it.await() } }
        assertEquals(1, db.reviews().statistics(0, 2000).first().events)
        val next = db.reviews().next(session)!!
        assertNotEquals(step.id, next.id); assertFalse(next.revealed)
        assertEquals(1, db.reviews().progress(session).first().reviewed)
    }
    @Test fun editKeepsHistoricalSnapshotAndRejectsStaleWriter() = runBlocking {
        val id = card(); val session = repo.start(false); grade(session, 1)
        repo.edit(id, 1, "Nouveau ?", "Nouvelle réponse")
        rejected { repo.edit(id, 1, "Lost update", "a") }
        val event = db.reviews().history(id, 50).first().single()
        assertEquals(1L, event.cardRevision)
        assertEquals("Question ?", event.question)
        assertEquals("  Trois 🌱 日本\n", event.answer)
        assertEquals(2L, db.reviews().card(id)!!.revision)
        assertEquals(0, db.reviews().statistics(0, 2000).first().difficult)
        assertEquals(1, db.reviews().statistics(0, 2000).first().events)
    }
    @Test fun editingPendingStepSkipsRatherThanGradesNewContent() = runBlocking {
        val id = card(); val session = repo.start(false); val step = db.reviews().next(session)!!
        repo.reveal(step.id); repo.edit(id, 1, "new?", "new")
        rejected { repo.grade(step.id, 4) }
        assertNull(db.reviews().next(session))
        assertEquals("SKIPPED", db.reviews().step(step.id)!!.state)
    }
    @Test fun deletionCascadesEventsButPreservesSource() = runBlocking {
        val source = source(); val id = card(source); val session = repo.start(false); grade(session, 2)
        repo.delete(id); repo.delete(id)
        assertTrue(db.reviews().history(id, 50).first().isEmpty())
        assertEquals(0, db.reviews().progress(session).first().reviewed)
        assertNotNull(captures.dao.find(source))
    }
    @Test fun physicalSourceDeletionCascades() = runBlocking {
        val source = source(); val id = card(source); val session = repo.start(false); grade(session, 2)
        captures.delete(source)
        assertNull(db.reviews().card(id))
        assertEquals(0, db.reviews().statistics(0, 2000).first().events)
    }
    @Test fun tombstoneAndStaleSyncConfirmationNeverRestoreCards() = runBlocking {
        captures.configure(SyncConfig(url = "https://example.test", encryptedToken = "synthetic", enabled = true), false)
        val source = source(); val id = card(source)
        val session = repo.start(false); val step = db.reviews().next(session)!!; repo.reveal(step.id)
        captures.delete(source)
        val tombstone = captures.dao.operation(source)!!
        assertEquals("DELETE", tombstone.kind)
        assertTrue(captures.dao.find(source)!!.deleted)
        assertNull(db.reviews().card(id))
        rejected { repo.grade(step.id, 3) }
        // Even an update of a masked row (e.g. a late failure) cannot recreate dependent data.
        captures.dao.update(captures.dao.find(source)!!.copy(syncState = "RETRY_WAIT"))
        assertEquals(0, db.reviews().count("").first())
        assertEquals(tombstone.operationId, captures.dao.operation(source)!!.operationId)
        captures.delete(source)
        assertEquals(0, db.reviews().statistics(0, 2000).first().events)
    }
    @Test fun logicalDeletionRollsBackWithDependentData() = runBlocking {
        captures.configure(SyncConfig(url = "https://example.test", encryptedToken = "synthetic", enabled = true), false)
        val source = source(); val id = card(source)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_delete BEFORE UPDATE ON captures WHEN NEW.deleted=1 BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { captures.delete(source); fail("Expected rollback") } catch (_: android.database.sqlite.SQLiteException) { }
        assertNotNull(db.reviews().card(id)); assertFalse(captures.dao.find(source)!!.deleted)
        assertEquals("CREATE", captures.dao.operation(source)!!.kind)
    }
    @Test fun eventAndStepRollBackTogether() = runBlocking {
        card(); val session = repo.start(false); val step = db.reviews().next(session)!!; repo.reveal(step.id)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_step BEFORE UPDATE ON review_steps BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        try { repo.grade(step.id, 3); fail("Expected rollback") } catch (_: android.database.sqlite.SQLiteException) { }
        assertNull(db.reviews().event(step.id)); assertEquals("PENDING", db.reviews().step(step.id)!!.state)
    }
    @Test fun sessionAndRevealSurviveRealDatabaseReopen() = runBlocking {
        val source = source(); card(source); card(source, "Deux ?")
        val session = repo.start(false); grade(session, 3)
        val step = db.reviews().next(session)!!; repo.reveal(step.id)
        db.close(); open()
        assertEquals(session, db.reviews().active()!!.id)
        assertTrue(db.reviews().next(session)!!.revealed)
        assertEquals(1, db.reviews().progress(session).first().reviewed)
        repo.grade(step.id, 4); repo.grade(step.id, 4)
        assertEquals("COMPLETE", db.reviews().session(session)!!.state)
        assertEquals(2, db.reviews().statistics(0, 2000).first().events)
    }
    @Test fun emptyOneCardAndInterruptedSessions() = runBlocking {
        val empty = repo.start(false)
        assertEquals("COMPLETE", db.reviews().session(empty)!!.state)
        card(); val session = repo.start(false)
        assertEquals(session, repo.start(false))
        repo.finish(session)
        assertEquals("STOPPED", db.reviews().session(session)!!.state)
        assertEquals(0, db.reviews().statistics(0, 2000).first().events)
        val another = repo.start(false); grade(another, 4)
        assertEquals("COMPLETE", db.reviews().session(another)!!.state)
    }
    @Test fun statisticsDifficultyAndOrderingAreDerivedFromEvents() = runBlocking {
        val id = card(); val never = card(q = "Autre ?")
        var session = repo.start(false); val difficultId = db.reviews().next(session)!!.cardId; grade(session, 1); grade(session, 4)
        val stats = db.reviews().statistics(0, 2000).first()
        assertEquals(2, stats.total); assertEquals(2, stats.events); assertEquals(2, stats.today)
        assertEquals(0, stats.neverReviewed); assertEquals(1, stats.difficult); assertEquals(1, stats.positive)
        session = repo.start(true); assertEquals(difficultId, db.reviews().next(session)!!.cardId)
        grade(session, 3) // Same clock timestamp: sequence must determine the latest review.
        assertEquals(0, db.reviews().statistics(0, 2000).first().difficult)
        assertEquals(3, db.reviews().history(difficultId, 50).first().first().rating)
        assertEquals(1, db.reviews().history(if (difficultId == id) never else id, 50).first().size)
        assertEquals(0, db.reviews().statistics(2000, 3000).first().today)
    }
    @Test fun searchAndBoundedListKeepUnicode() = runBlocking {
        card(q = "日本 🌱"); card(q = "Docker Linux")
        assertEquals(2, db.reviews().cards("日本", 50).first().size) // Both answers also contain Japanese.
        assertEquals(1, db.reviews().cards("日本 🌱", 50).first().size)
        assertEquals(1, db.reviews().cards("docker", 50).first().size)
        assertEquals(1, db.reviews().cards("", 1).first().size)
        assertEquals(0, db.reviews().count("absent").first())
    }

    @Test fun thousandCardsUseBoundedReadsAndUniqueSessionSteps() = runBlocking {
        val source = source()
        db.withTransaction {
            repeat(1000) { index ->
                db.reviews().insertCard(ReviewCard(uuid(), source, "Question $index", "Answer $index", index.toLong(), index.toLong()))
            }
        }
        assertEquals(1000, db.reviews().count("").first())
        assertEquals(50, db.reviews().cards("", 50).first().size)
        assertEquals(111, db.reviews().count("Question 9").first())
        val session = repo.start(false)
        assertEquals(1000, db.reviews().progress(session).first().pending)
        db.openHelper.readableDatabase.query("SELECT COUNT(DISTINCT cardId) FROM review_steps WHERE sessionId=?", arrayOf(session)).use { c ->
            c.moveToFirst(); assertEquals(1000, c.getInt(0))
        }
    }

    @Test fun editorForDeletedSourceClearsSavedExcerpt() = runBlocking {
        val source = source()
        lateinit var model: ReviewViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            model = ReviewViewModel(repo, SavedStateHandle())
            model.beginEditor(source); model.question("Source excerpt"); model.answer("Unsaved answer")
        }
        try {
            captures.delete(source)
            withTimeout(5000) { while (!model.error.value) delay(20) }
            assertEquals("", model.answer.value)
            assertEquals("list", model.route.value)
            assertTrue(model.error.value)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { model.viewModelScope.cancel() }
        }
    }
    @Test fun viewModelKeepsDraftAfterWriteFailureAndDoubleRetryCreatesOnce() = runBlocking {
        val source = source()
        lateinit var model: ReviewViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            model = ReviewViewModel(repo, SavedStateHandle())
            model.beginEditor(source); model.question("Question 🌱"); model.answer("Answer 日本")
        }
        try {
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_review_card BEFORE INSERT ON review_cards BEGIN SELECT RAISE(ABORT,'synthetic'); END")
            InstrumentationRegistry.getInstrumentation().runOnMainSync { model.save() }
            withTimeout(5000) { while (model.busy.value) delay(20) }
            assertTrue(model.error.value)
            assertEquals("Question 🌱", model.question.value)
            assertEquals("Answer 日本", model.answer.value)
            assertEquals(0, db.reviews().count("").first())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_review_card")
            InstrumentationRegistry.getInstrumentation().runOnMainSync { model.save(); model.save() }
            withTimeout(5000) { while (model.busy.value) delay(20) }
            assertEquals(1, db.reviews().count("").first())
            assertEquals("detail", model.route.value)
            assertEquals("", model.question.value)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { model.viewModelScope.cancel() }
        }
    }

    @Test fun historyLookaheadDetectsOnlyRealAdditionalEvents() = runBlocking {
        val id = card()
        repeat(101) { grade(repo.start(false), 3) }
        for ((limit, size, more) in listOf(Triple(50, 50, true), Triple(100, 100, true), Triple(101, 101, false), Triple(150, 101, false))) {
            val page = ReviewHistoryPage.from(db.reviews().history(id, limit + 1).first(), limit)
            assertEquals(size, page.events.size)
            assertEquals(more, page.hasMore)
            assertEquals(101L, page.events.first().sequence)
        }
    }

    private fun oldDatabase(version: Int): List<Map<String, String?>> {
        db.close(); context.deleteDatabase(name)
        val schema = org.json.JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open(
            "com.nikodindon.memopousse.data.CaptureDatabase/$version.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val snapshots = mutableListOf<Map<String, String?>>()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = schema.getJSONArray("entities")
            val captureId = uuid(); val cardId = uuid(); val sessionId = uuid(); val stepId = uuid()
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i); val table = e.getString("tableName")
                old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                e.optJSONArray("indices")?.let { indices -> for (j in 0 until indices.length()) old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table)) }
                // Populate every historical column, including nonempty config/audio metadata.
                val values = android.content.ContentValues(); val fields = e.getJSONArray("fields")
                for (j in 0 until fields.length()) {
                    val f = fields.getJSONObject(j); val column = f.getString("columnName")
                    if (f.getString("affinity") == "TEXT") values.put(column, "synthetic-$column-日本🌱") else values.put(column, 0)
                }
                if (table == "sync_config") values.put("id", 1) else if ((0 until fields.length()).any { fields.getJSONObject(it).getString("columnName") == "id" }) values.put("id", captureId)
                when (table) {
                    "captures" -> { values.put("originalText", "  Ancienne source 🌱\n"); values.put("language", "fr"); if (version >= 2) { values.put("syncState", "PENDING"); values.put("remoteRevision", 2) } }
                    "sync_outbox" -> { values.remove("id"); values.put("captureId", captureId); values.put("kind", "CREATE") }
                    "review_cards" -> { values.put("id", cardId); values.put("captureId", captureId); values.put("question", "Ancienne question"); values.put("answer", "Ancienne réponse"); values.put("revision", 1); values.put("origin", "MANUAL") }
                    "review_sessions" -> { values.put("id", sessionId); values.put("state", "COMPLETE") }
                    "review_steps" -> { values.put("id", stepId); values.put("sessionId", sessionId); values.put("cardId", cardId); values.put("cardRevision", 1); values.put("revealed", 1); values.put("state", "GRADED") }
                    "review_events" -> { values.put("id", stepId); values.put("sessionId", sessionId); values.put("cardId", cardId); values.put("cardRevision", 1); values.put("sequence", 1); values.put("rating", 3); values.put("question", "Ancienne question"); values.put("answer", "Ancienne réponse") }
                    "review_card_provenance", "review_schedules" -> { values.put("cardId", cardId) }
                    "card_proposal_drafts", "card_generation_requests" -> { values.put("captureId", captureId) }
                    "audio_drafts" -> { values.put("captureId", captureId); values.put("state", "APPROVED"); values.put("receivedText", "Brut"); values.put("editedText", "Correction 日本") }
                }
                old.insertOrThrow(table, null, values)
                old.rawQuery("SELECT * FROM $table", null).use { c ->
                    while (c.moveToNext()) snapshots += c.columnNames.associateWith { c.getString(c.getColumnIndexOrThrow(it)) } + ("__table" to table)
                }
                if (table == "captures" && version >= 4) {
                    values.put("id", uuid()); values.put("syncState", "LOCAL_ONLY"); values.put("serverUrl", "")
                    old.insertOrThrow(table, null, values)
                    old.rawQuery("SELECT * FROM captures WHERE id=?", arrayOf(values.getAsString("id"))).use { c ->
                        c.moveToFirst(); snapshots += c.columnNames.associateWith { c.getString(c.getColumnIndexOrThrow(it)) } + ("__table" to table)
                    }
                    values.put("id", uuid()); values.put("syncState", "SYNCED")
                    values.put("serverUrl", "https://example.test"); values.put("remoteRevision", 7)
                    old.insertOrThrow(table, null, values)
                    old.rawQuery("SELECT * FROM captures WHERE id=?", arrayOf(values.getAsString("id"))).use { c ->
                        c.moveToFirst(); snapshots += c.columnNames.associateWith { c.getString(c.getColumnIndexOrThrow(it)) } + ("__table" to table)
                    }
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.version = version
        }
        return snapshots
    }
    private fun assertMigration(version: Int) {
        val expected = oldDatabase(version)
        open()
        val migrated = db.openHelper.writableDatabase
        assertEquals(8, migrated.version)
        for (row in expected) {
            val table = row.getValue("__table")!!
            val key = when (table) { "sync_outbox" -> "captureId"; "review_card_provenance", "review_schedules" -> "cardId"; else -> "id" }
            migrated.query("SELECT * FROM $table WHERE $key=?", arrayOf(row[key])).use { c ->
                assertTrue(c.moveToFirst())
                for ((column, value) in row.filterKeys { it != "__table" }) assertEquals("$table.$column", value, c.getString(c.getColumnIndexOrThrow(column)))
            }
        }
    }
    @Test fun migration2To8PreservesLegacyColumns() = runBlocking { assertMigration(2) }
    @Test fun migration3To8PreservesLegacyColumns() = runBlocking { assertMigration(3) }
    @Test fun migration7To8PreservesSchedulesAndLeavesDeliveryDisabled() = runBlocking {
        assertMigration(7); assertNull(db.reminders().activation()); assertNull(db.reminders().latest())
        assertTrue(db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }
    @Test fun migration6To8PreservesEveryLegacyTable() = runBlocking { assertMigration(6); assertTrue(db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() }) }
    @Test fun migration4To8PreservesEveryLegacyColumnAndConfigurations() = runBlocking { assertMigration(4); assertEquals(0, db.reviews().count("").first()) }
    @Test fun migration1To8PreservesOriginalSource() = runBlocking { assertMigration(1); assertEquals(0, db.reviews().count("").first()) }
    @Test fun migration5To8PreservesCardsEventsAudioOutboxAndConfiguration() = runBlocking {
        assertMigration(5)
        assertEquals(1, db.reviews().count("").first())
        assertEquals(1, db.reviews().statistics(0, Long.MAX_VALUE).first().events)
        assertEquals("MANUAL", db.reviews().candidates(false).single().origin)
        assertEquals(0, db.backups().provenance(100).size)
        assertTrue(db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }

}
