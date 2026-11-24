package com.nikodindon.memopousse

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.audio.*
import com.nikodindon.memopousse.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "audio-test-${UUID.randomUUID()}.db"
    private val root = File(context.cacheDir, name)
    private lateinit var db: CaptureDatabase
    private lateinit var repo: AudioRepository
    private fun open() {
        db = Room.databaseBuilder(context, CaptureDatabase::class.java, name)
            .addMigrations(CaptureDatabase.MIGRATION_1_2, CaptureDatabase.MIGRATION_2_3, CaptureDatabase.MIGRATION_3_4, CaptureDatabase.MIGRATION_4_5, CaptureDatabase.MIGRATION_5_6, CaptureDatabase.MIGRATION_6_7, CaptureDatabase.MIGRATION_7_8).build()
        repo = AudioRepository(CaptureRepository(db), root)
    }
    @Before fun setup() { open() }
    @After fun cleanup() { db.close(); context.deleteDatabase(name); root.deleteRecursively() }
    private suspend fun draft(): AudioDraft {
        val d = repo.create("fr").copy(state = "TRANSCRIBED", receivedText = "Texte reçu 🌱", editedText = "Texte reçu 🌱")
        repo.dao.update(d); return d
    }
    @Test fun deniedPermissionNeverCreatesDraft() = runBlocking {
        val denied = object : android.content.ContextWrapper(context) {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                if (permission == android.Manifest.permission.RECORD_AUDIO) android.content.pm.PackageManager.PERMISSION_DENIED
                else super.checkPermission(permission, pid, uid)
        }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        try {
            val recorder = VoiceRecorder(denied, repo, scope)
            recorder.foreground.set(true)
            recorder.start("fr") { fail("Permission denied must never start") }
            kotlinx.coroutines.withTimeout(5000) { while (recorder.error.value.isEmpty()) kotlinx.coroutines.delay(20) }
            assertEquals("PERMISSION", recorder.error.value)
            assertTrue(repo.all.first().isEmpty())
            assertNull(recorder.active.value)
        } finally { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel() }
    }
    @Test fun doubleApprovalIsAtomicAndPreservesReceivedText() = runBlocking {
        val d = draft()
        val first = repo.approve(d.id, "  Texte corrigé 日本 🌱\n")
        assertEquals(first, repo.approve(d.id, "Un second clic ne remplace rien"))
        assertEquals("  Texte corrigé 日本 🌱\n", db.captures().find(first)!!.originalText)
        assertEquals("Texte reçu 🌱", repo.dao.find(d.id)!!.receivedText)
        assertEquals(1, db.captures().observeAll().first().size)
    }
    @Test fun approvalAndOutboxRollBackTogether() = runBlocking {
        repo.captures.configure(SyncConfig(url = "https://test.example.net", enabled = true, encryptedToken = "synthetic-ciphertext"), false)
        val d = draft()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_audio_approval BEFORE UPDATE ON audio_drafts BEGIN SELECT RAISE(ABORT, 'synthetic'); END")
        try { repo.approve(d.id, "Valid source"); fail("Expected rollback") } catch (_: android.database.sqlite.SQLiteException) { }
        assertNull(db.captures().find(d.captureId))
        assertTrue(db.captures().operations().isEmpty())
        assertEquals("TRANSCRIBED", repo.dao.find(d.id)!!.state)
    }
    @Test fun approvalUsesExistingSynchronization() = runBlocking {
        repo.captures.configure(SyncConfig(url = "https://test.example.net", enabled = true, encryptedToken = "synthetic-ciphertext"), false)
        val d = draft(); repo.approve(d.id, "Approved synthetic")
        assertEquals(d.captureId, db.captures().operations().single().captureId)
        assertEquals("PENDING", db.captures().find(d.captureId)!!.syncState)
    }
    @Test fun unapprovedDraftNeverCreatesCaptureAndSurvivesReopen() = runBlocking {
        val d = draft(); db.close(); open()
        assertEquals("TRANSCRIBED", repo.dao.find(d.id)!!.state)
        assertTrue(db.captures().observeAll().first().isEmpty())
        assertTrue(db.captures().operations().isEmpty())
    }
    @Test fun detectedJapaneseIsStoredWithApprovedSource() = runBlocking {
        val d = draft().copy(sha256 = "a".repeat(64), providerFingerprint = "b".repeat(64))
        repo.dao.update(d)
        repo.applyReply(d.id, SttReply(d.id, d.sha256, d.providerFingerprint, "READY", "今日は新しいことを学びました。", "", detectedLanguage = "ja"))
        val id = repo.approve(d.id, "今日は新しいことを学びました。")
        assertEquals("ja", db.captures().find(id)!!.language)
    }
    @Test fun humanEditSurvivesRepeatedResponse() = runBlocking {
        val d = draft().copy(sha256 = "a".repeat(64), providerFingerprint = "b".repeat(64))
        repo.dao.update(d); repo.edit(d.id, "Ma correction")
        repo.applyReply(d.id, SttReply(d.id, d.sha256, d.providerFingerprint, "READY", "Another response", ""))
        assertEquals("Ma correction", repo.dao.find(d.id)!!.editedText)
        assertEquals("Texte reçu 🌱", repo.dao.find(d.id)!!.receivedText)
    }
    @Test fun deleteApprovedAudioKeepsSourceCapture() = runBlocking {
        val d = draft(); repo.approve(d.id, "Approved source")
        repo.delete(d.id)
        assertNull(repo.dao.find(d.id))
        assertEquals("Approved source", db.captures().find(d.captureId)!!.originalText)
    }
    @Test fun lateResponseCannotResurrectDeletedDraft() = runBlocking {
        val d = draft().copy(serverUrl = "https://test.example.net", sha256 = "a".repeat(64), providerFingerprint = "b".repeat(64))
        repo.dao.update(d); repo.delete(d.id)
        repo.applyReply(d.id, SttReply(d.id, d.sha256, d.providerFingerprint, "READY", "Late", ""))
        assertTrue(repo.dao.find(d.id)!!.deleted)
        assertEquals("DELETE_PENDING", repo.dao.find(d.id)!!.state)
        assertTrue(repo.all.first().isEmpty())
    }
    @Test fun consentIsExplicitAndBoundToBackendEpoch() = runBlocking {
        repo.captures.configure(SyncConfig(url = "https://test.example.net", enabled = true, encryptedToken = "synthetic-ciphertext"), false)
        val d = repo.create("fr").copy(state = "LOCAL", sha256 = "a".repeat(64)); repo.dao.update(d)
        val server = db.captures().config()!!
        val config = SttConfiguration(true, "cloud", "exact-model", "https://cloud.example.net/v1", "b".repeat(64), server.url, server.epoch)
        try { repo.authorize(d.id, config, false); fail("Cloud consent required") } catch (_: IllegalArgumentException) { }
        assertEquals("LOCAL", repo.dao.find(d.id)!!.state)
        repo.authorize(d.id, config, true)
        assertEquals("QUEUED", repo.dao.find(d.id)!!.state)
        repo.captures.configure(server.copy(url = "https://another.example.net"), false)
        try { repo.authorize(d.id, config, true); fail("Destination mismatch") } catch (_: IllegalArgumentException) { }
    }
    @Test fun migrationV2KeepsCapturesAndOutbox() = runBlocking {
        db.close(); context.deleteDatabase(name)
        val schema = org.json.JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open(
            "com.nikodindon.memopousse.data.CaptureDatabase/2.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val id = UUID.randomUUID().toString()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                val indices = e.optJSONArray("indices")
                if (indices != null) for (j in 0 until indices.length()) old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
            }
            val queries = schema.getJSONArray("setupQueries")
            for (i in 0 until queries.length()) old.execSQL(queries.getString(i))
            old.execSQL("INSERT INTO captures VALUES (?,?,?,?,?,?,?,?,?)", arrayOf<Any>(id, "  Source 🌱\n", 123L, "fr", "saved", "PENDING", "https://test.example.net", 2, 0))
            old.execSQL("INSERT INTO sync_outbox VALUES (?,?,?,?,?,?,?,?)", arrayOf<Any>(id, UUID.randomUUID().toString(), "CREATE", "https://test.example.net", 123L, 1, 456L, "UNAVAILABLE"))
            old.version = 2
        }
        open()
        assertEquals("  Source 🌱\n", db.captures().find(id)!!.originalText)
        assertEquals(2, db.captures().find(id)!!.remoteRevision)
        assertEquals(1, db.captures().operations().single().attempts)
        assertTrue(repo.all.first().isEmpty())
    }
    @Test fun languageCorrectionSurvivesRefreshAndCannotChangeApprovedCapture() = runBlocking {
        val d = draft().copy(sha256 = "a".repeat(64), providerFingerprint = "b".repeat(64))
        repo.dao.update(d)
        val reply = SttReply(d.id, d.sha256, d.providerFingerprint, "READY", "Wrong result", "", detectedLanguage = "cs")
        repo.applyReply(d.id, reply)
        repo.selectLanguage(d.id, "fr")
        repo.edit(d.id, "Ma correction")
        repo.applyReply(d.id, reply)
        val saved = repo.dao.find(d.id)!!
        assertEquals("cs", saved.detectedLanguage)
        assertEquals("fr", saved.language)
        assertEquals("Ma correction", saved.editedText)
        val id = repo.approve(d.id, saved.editedText)
        try { repo.selectLanguage(d.id, "ja"); fail("Approved source must remain unchanged") } catch (_: IllegalStateException) { }
        assertEquals("fr", db.captures().find(id)!!.language)
        assertEquals("Ma correction", db.captures().find(id)!!.originalText)
    }
    @Test fun requestedLanguageIsAutoByDefaultAndLockedAfterConsent() = runBlocking {
        val d = repo.create("fr").copy(state = "LOCAL")
        repo.dao.update(d)
        assertEquals("", d.requestedLanguage)
        repo.selectLanguage(d.id, "ja")
        assertEquals("ja", repo.dao.find(d.id)!!.requestedLanguage)
        repo.dao.update(repo.dao.find(d.id)!!.copy(state = "QUEUED"))
        try { repo.selectLanguage(d.id, "fr"); fail("Submitted request must not change silently") } catch (_: IllegalStateException) { }
        assertEquals("ja", repo.dao.find(d.id)!!.requestedLanguage)
    }
    @Test fun migrationV3PreservesAudioAndUnknownLanguageProvenance() = runBlocking {
        db.close(); context.deleteDatabase(name)
        val schema = org.json.JSONObject(InstrumentationRegistry.getInstrumentation().context.assets.open(
            "com.nikodindon.memopousse.data.CaptureDatabase/3.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val id = UUID.randomUUID().toString()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                if (e.getString("tableName") == "audio_drafts") {
                    val values = android.content.ContentValues()
                    val fields = e.getJSONArray("fields")
                    for (j in 0 until fields.length()) {
                        val field = fields.getJSONObject(j)
                        if (field.getString("affinity") == "TEXT") values.put(field.getString("columnName"), "")
                        else values.put(field.getString("columnName"), 0)
                    }
                    values.put("id", id); values.put("language", "fr"); values.put("receivedText", "Original 日本")
                    values.put("editedText", "Correction 🌱"); values.put("state", "TRANSCRIBED")
                    old.insertOrThrow("audio_drafts", null, values)
                }
            }
            val queries = schema.getJSONArray("setupQueries")
            for (i in 0 until queries.length()) old.execSQL(queries.getString(i))
            old.version = 3
        }
        open()
        val d = repo.dao.find(id)!!
        assertEquals("Original 日本", d.receivedText)
        assertEquals("Correction 🌱", d.editedText)
        assertEquals("fr", d.language)
        assertEquals("", d.requestedLanguage)
        assertEquals("", d.detectedLanguage)
        assertFalse(d.languageCorrected)
    }
}
