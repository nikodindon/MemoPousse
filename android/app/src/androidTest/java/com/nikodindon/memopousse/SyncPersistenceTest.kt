package com.nikodindon.memopousse

import android.content.Context
import android.security.NetworkSecurityPolicy
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.sync.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncPersistenceTest {
    private lateinit var context: Context
    private lateinit var db: CaptureDatabase
    private lateinit var repository: CaptureRepository
    private lateinit var name: String
    private val url = "https://sync.example.net"
    private var now = 1_000_000L
    private fun open() = Room.databaseBuilder(context, CaptureDatabase::class.java, name)
        .addMigrations(CaptureDatabase.MIGRATION_1_2, CaptureDatabase.MIGRATION_2_3, CaptureDatabase.MIGRATION_3_4, CaptureDatabase.MIGRATION_4_5, CaptureDatabase.MIGRATION_5_6, CaptureDatabase.MIGRATION_6_7, CaptureDatabase.MIGRATION_7_8).build()
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        name = "sync-test-${UUID.randomUUID()}.db"
        db = open(); repository = CaptureRepository(db)
    }
    @After fun cleanup() { db.close(); context.deleteDatabase(name) }
    private suspend fun configure(enabled: Boolean = true, origin: String = url, include: Boolean = false) {
        repository.configure(SyncConfig(url = origin, encryptedToken = "synthetic-ciphertext", enabled = enabled), include)
    }
    private class FakeApi : SyncApi {
        var readiness: SyncFailure? = null
        var failure: SyncFailure? = null
        var sends = 0
        val remote = mutableSetOf<String>()
        val deleted = mutableSetOf<String>()
        val destinations = mutableListOf<String>()
        var afterSend: (() -> Unit)? = null
        var beforeReady: (() -> Unit)? = null
        var beforeSend: (() -> Unit)? = null
        override fun ready(credentials: Credentials): SyncFailure? { beforeReady?.invoke(); return readiness }
        override fun send(credentials: Credentials, capture: RawCapture, kind: String): SyncFailure? {
            sends++; destinations += credentials.url
            beforeSend?.invoke()
            if (failure != null) return failure
            if (kind == "DELETE") { remote.remove(capture.id); deleted += capture.id }
            else if (capture.id !in deleted) remote += capture.id
            afterSend?.invoke()
            return null
        }
    }
    private fun engine(api: FakeApi) = SyncEngine(repository, api,
        { Credentials(it.url, "synthetic-" + "x".repeat(32)) }, { now })

    @Test fun captureAndOutboxCommitTogether() = runBlocking {
        configure()
        val id = repository.save("  Source 🌱\n", "fr")
        assertEquals("PENDING", db.captures().find(id)!!.syncState)
        assertEquals(id, db.captures().operations().single().captureId)
        assertEquals(url, db.captures().operations().single().serverUrl)
    }
    @Test fun failedOutboxInsertRollsBackCapture() = runBlocking {
        configure()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_outbox BEFORE INSERT ON sync_outbox BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        try { repository.save("Synthetic source", "fr"); fail("Expected transaction rollback") }
        catch (_: android.database.sqlite.SQLiteException) { }
        assertTrue(db.captures().observeAll().first().isEmpty())
        assertTrue(db.captures().operations().isEmpty())
    }
    @Test fun existingNotesNeedExplicitConsent() = runBlocking {
        val id = repository.save("Old private local note", "fr")
        configure()
        assertEquals("LOCAL_ONLY", db.captures().find(id)!!.syncState)
        assertTrue(db.captures().operations().isEmpty())
        configure(include = true)
        assertEquals(id, db.captures().operations().single().captureId)
        assertEquals("PENDING", db.captures().find(id)!!.syncState)
    }
    @Test fun disableKeepsQueueAndNewCapturesLocal() = runBlocking {
        configure(); val id = repository.save("Synthetic pending", "fr")
        configure(enabled = false)
        val local = repository.save("Offline disabled", "fr")
        val api = FakeApi(); assertFalse(engine(api).run())
        assertEquals(0, api.sends)
        assertEquals("LOCAL_ONLY", db.captures().find(local)!!.syncState)
        assertEquals(id, db.captures().operations().single().captureId)
    }
    @Test fun changedServerNeverReceivesOldOperations() = runBlocking {
        configure(); val old = repository.save("Old destination", "fr")
        configure(origin = "https://other.example.net")
        val api = FakeApi(); engine(api).run(); assertEquals(0, api.sends)
        assertEquals(url, db.captures().find(old)!!.serverUrl)
        configure(); engine(api).run()
        assertEquals(listOf(url), api.destinations)
    }
    @Test fun retryBackoffAndStableIdPreventDuplicates() = runBlocking {
        configure(); val id = repository.save("Retry", "fr")
        val op = db.captures().operations().single().operationId
        val api = FakeApi().apply { failure = SyncFailure.RETRY }
        val engine = engine(api)
        assertTrue(engine.run())
        assertEquals("RETRY_WAIT", db.captures().find(id)!!.syncState)
        assertEquals(1, db.captures().operations().single().attempts)
        assertEquals(now + 30_000, db.captures().operations().single().nextAttemptAt)
        engine.run(); assertEquals(1, api.sends)
        assertEquals(op, db.captures().operations().single().operationId)
        now += 30_001; api.failure = null
        assertFalse(engine.run()); engine.run()
        assertEquals(2, api.sends); assertEquals(setOf(id), api.remote)
        assertEquals("SYNCED", db.captures().find(id)!!.syncState)
    }
    @Test fun lostResponseAndRestartRecoverSameUuid() = runBlocking {
        configure(); val id = repository.save("Lost reply", "fr")
        val api = FakeApi().apply { afterSend = { throw IOException("synthetic lost response") } }
        try { engine(api).run(); fail("Expected lost response") } catch (_: IOException) { }
        assertEquals(setOf(id), api.remote)
        db.close(); db = open(); repository = CaptureRepository(db)
        assertEquals(id, db.captures().operations().single().captureId)
        now += 30_001; api.afterSend = null
        assertFalse(engine(api).run())
        assertEquals(setOf(id), api.remote)
        assertEquals("SYNCED", db.captures().find(id)!!.syncState)
    }
    @Test fun authWaitsForActionAndConfigurationRepairResumes() = runBlocking {
        configure(); val id = repository.save("Auth", "fr")
        val api = FakeApi().apply { readiness = SyncFailure.AUTH }
        assertFalse(engine(api).run()); assertEquals(0, api.sends)
        assertEquals("AUTH_REQUIRED", db.captures().find(id)!!.syncState)
        api.readiness = null; engine(api).run(); assertEquals(0, api.sends)
        configure(); assertFalse(engine(api).run())
        assertEquals("SYNCED", db.captures().find(id)!!.syncState)
    }
    @Test fun conflictsWaitForExplicitRetryWithoutChangingRevision() = runBlocking {
        configure(); val id = repository.save("Conflict", "fr")
        val api = FakeApi().apply { failure = SyncFailure.CONFLICT }
        assertFalse(engine(api).run()); engine(api).run()
        assertEquals(1, api.sends)
        repository.retryNow(); assertFalse(engine(api).run())
        assertEquals(2, api.sends); assertEquals("CONFLICT", db.captures().find(id)!!.syncState)
        assertEquals(1, db.captures().find(id)!!.remoteRevision)
        assertEquals(1, db.captures().operations().size)
    }
    @Test fun lateAuthFailureCannotBlockRepairedConfiguration() = runBlocking {
        configure(); val id = repository.save("Configuration race", "fr")
        val api = FakeApi().apply { readiness = SyncFailure.AUTH }
        api.beforeReady = {
            runBlocking { repository.configure(SyncConfig(url = url, encryptedToken = "repaired-ciphertext", enabled = true), false) }
        }
        assertFalse(engine(api).run())
        assertEquals("PENDING", db.captures().find(id)!!.syncState)
        assertEquals("", db.captures().config()!!.lastError)
        assertEquals(0L, db.captures().operation(id)!!.nextAttemptAt)
        api.beforeReady = null; api.readiness = null
        assertFalse(engine(api).run())
        assertEquals("SYNCED", db.captures().find(id)!!.syncState)
    }
    @Test fun explicitRetryInvalidatesOldFailureWithoutChangingCaptureUuid() = runBlocking {
        configure(); val id = repository.save("Manual retry race", "fr")
        val operationId = db.captures().operation(id)!!.operationId
        val api = FakeApi().apply { failure = SyncFailure.AUTH }
        api.beforeSend = { runBlocking { repository.retryNow() } }
        assertTrue(engine(api).run())
        assertEquals("PENDING", db.captures().find(id)!!.syncState)
        assertNotEquals(operationId, db.captures().operation(id)!!.operationId)
        assertEquals(id, db.captures().operation(id)!!.captureId)
        api.beforeSend = null; api.failure = null
        assertFalse(engine(api).run())
        assertEquals(setOf(id), api.remote)
        assertEquals("SYNCED", db.captures().find(id)!!.syncState)
    }
    @Test fun unsentDeleteReplacesCreateAndIsImmediatelyHidden() = runBlocking {
        configure(); val id = repository.save("Unsent", "fr")
        val create = db.captures().operations().single().operationId
        repository.delete(id)
        assertTrue(db.captures().observeAll().first().isEmpty())
        val op = db.captures().operations().single()
        assertEquals("DELETE", op.kind); assertNotEquals(create, op.operationId)
        val api = FakeApi(); engine(api).run()
        assertEquals(setOf(id), api.deleted); assertTrue(api.remote.isEmpty())
        assertNull(db.captures().find(id))
    }
    @Test fun confirmedCreateThenDeleteIsPropagated() = runBlocking {
        configure(); val id = repository.save("Delete synced", "fr")
        val api = FakeApi(); engine(api).run(); assertTrue(id in api.remote)
        repository.delete(id); engine(api).run()
        assertFalse(id in api.remote); assertTrue(id in api.deleted)
        assertNull(db.captures().find(id)); assertTrue(db.captures().operations().isEmpty())
    }
    @Test fun staleCreateAckCannotClearConcurrentDelete() = runBlocking {
        configure(); val id = repository.save("Race", "fr")
        val reviews = com.nikodindon.memopousse.review.ReviewRepository(db)
        val cardId = reviews.create(java.util.UUID.randomUUID().toString(), id, "Race?", "Synthetic")
        val session = reviews.start(false)
        val step = db.reviews().next(session)!!
        reviews.reveal(step.id); reviews.grade(step.id, 3)
        val api = FakeApi().apply { afterSend = { runBlocking { repository.delete(id) } } }
        assertTrue(engine(api).run())
        assertEquals("DELETE", db.captures().operations().single().kind)
        assertTrue(db.captures().find(id)!!.deleted)
        assertNull(db.reviews().card(cardId))
        assertTrue(db.reviews().history(cardId, 50).first().isEmpty())
        api.afterSend = null; engine(api).run()
        assertNull(db.reviews().card(cardId))
        assertFalse(id in api.remote); assertTrue(id in api.deleted)
        assertNull(db.captures().find(id))
    }
    @Test fun malformedResponseRetainsLocalDataAndDurableError() = runBlocking {
        configure(); val id = repository.save("Malformed", "fr")
        val api = FakeApi().apply { failure = SyncFailure.INCOMPATIBLE }
        assertFalse(engine(api).run())
        assertEquals("ERROR", db.captures().find(id)!!.syncState)
        assertEquals("Malformed", db.captures().find(id)!!.originalText)
        assertEquals("INCOMPATIBLE", db.captures().operations().single().lastError)
    }
    @Test fun localOnlyDeleteDoesNotCreateRemoteWork() = runBlocking {
        val id = repository.save("Local", "fr"); repository.delete(id)
        assertNull(db.captures().find(id)); assertTrue(db.captures().operations().isEmpty())
    }
    @Test fun migrationPreservesOriginalAndNeverEnrollsOldNotes() = runBlocking {
        db.close()
        context.deleteDatabase(name)
        val id = UUID.randomUUID().toString()
        // Build the historical database from the committed schema, then let Room's
        // real open/migration path validate the entire v2 schema and preserved data.
        val schemaText = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "com.nikodindon.memopousse.data.CaptureDatabase/1.json").bufferedReader().use { it.readText() }
        val schema = org.json.JSONObject(schemaText).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO captures VALUES (?, ?, ?, ?, ?)", arrayOf<Any>(id, "  Original 🌱\n", 123L, "fr", "saved"))
            old.version = 1
        }
        db = open(); repository = CaptureRepository(db)
        val note = db.captures().find(id)!!
        assertEquals("  Original 🌱\n", note.originalText); assertEquals(123L, note.createdAt)
        assertEquals("fr", note.language); assertEquals("LOCAL_ONLY", note.syncState)
        assertEquals("", note.serverUrl); assertFalse(note.deleted)
        assertTrue(db.captures().operations().isEmpty())
    }
    @Test fun keystoreProtectsTokenAndAuthenticatesDestination() {
        val cipher = TokenCipher()
        val secret = "synthetic-" + UUID.randomUUID().toString()
        val encoded = cipher.encrypt(secret, url)
        assertFalse(encoded.contains(secret))
        assertEquals(secret, TokenCipher().decrypt(encoded, url))
        assertThrows(Exception::class.java) { cipher.decrypt(encoded, "https://other.example.net") }
        val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { cipher.decrypt(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), url) }
        val policy = NetworkSecurityPolicy.getInstance()
        assertTrue(policy.isCleartextTrafficPermitted("127.0.0.1"))
        assertFalse(policy.isCleartextTrafficPermitted("100.64.1.2"))
        assertFalse(policy.isCleartextTrafficPermitted("example.net"))
    }
}
