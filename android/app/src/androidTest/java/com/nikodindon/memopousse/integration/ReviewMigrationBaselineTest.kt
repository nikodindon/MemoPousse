package com.nikodindon.memopousse.integration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

/** Reads private legacy data only on-device. Exports neither rows nor audio; persists hashes only. */
@RunWith(AndroidJUnit4::class)
class ReviewMigrationBaselineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun fingerprints(db: SQLiteDatabase, includeReview: Boolean = false, includeSchedule: Boolean = false): String {
        val result = JSONObject()
        for (table in listOf("captures", "sync_outbox", "sync_config", "audio_drafts") +
            (if (includeReview) listOf("review_cards", "review_events", "review_steps", "review_sessions", "review_card_provenance", "card_generation_requests", "card_proposal_drafts") else emptyList()) +
            if (includeSchedule) listOf("review_schedules") else emptyList()) {
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0
            db.rawQuery("SELECT * FROM $table ORDER BY 1", null).use { cursor ->
                while (cursor.moveToNext()) {
                    count++
                    for (index in 0 until cursor.columnCount) {
                        val value = cursor.getString(index).orEmpty()
                        digest.update("${value.length}:$value".toByteArray(Charsets.UTF_8))
                    }
                }
            }
            result.put(table, JSONObject().put("rows", count).put("sha256", digest.digest().joinToString("") { "%02x".format(it) }))
        }
        val audio = JSONObject()
        java.io.File(context.filesDir, "audio").listFiles()?.sortedBy { it.name }?.forEach { file ->
            if (file.isFile) audio.put(file.name, hash(file.readBytes()))
        }
        result.put("audioFiles", audio)
        return result.toString()
    }
    @Test fun privateLegacyFingerprintsRemainOnDevice() {
        val phase = InstrumentationRegistry.getArguments().getString("review_baseline")
        assumeTrue("Explicit baseline phase required", phase != null)
        val prefs = context.getSharedPreferences("review-04a-migration-proof", Context.MODE_PRIVATE)
        SQLiteDatabase.openDatabase(context.getDatabasePath("memopousse.db").path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            if (phase == "closure-before" || phase == "closure-after") {
                assertEquals(InstrumentationRegistry.getArguments().getString("expected_version")?.toInt() ?: 6, db.version)
                val id = checkNotNull(InstrumentationRegistry.getArguments().getString("review_closure_id"))
                java.util.UUID.fromString(id)
                val key = "closure:$id"
                if (phase == "closure-before") {
                    check(!prefs.contains(key)) { "Do not overwrite a closure baseline" }
                    assertTrue(prefs.edit().putString(key, fingerprints(db, includeReview = true, includeSchedule = InstrumentationRegistry.getArguments().getString("include_schedules") == "true")).commit())
                } else {
                    val original = checkNotNull(prefs.getString(key, null))
                    assertTrue("All existing rows, review history and audio files must remain unchanged", original == fingerprints(db, includeReview = true, includeSchedule = InstrumentationRegistry.getArguments().getString("include_schedules") == "true"))
                }
            } else if (phase == "before") {
                assertEquals(4, db.version)
                check(!prefs.contains("fingerprints")) { "Do not overwrite a prior migration baseline" }
                assertTrue(prefs.edit().putString("fingerprints", fingerprints(db)).commit())
            } else if (phase == "after-pipeline") {
                assertEquals(5, db.version)
                val original = JSONObject(checkNotNull(prefs.getString("fingerprints", null)))
                val current = JSONObject(fingerprints(db))
                for (key in listOf("captures", "sync_outbox", "audio_drafts", "audioFiles")) {
                    assertTrue("Legacy $key must remain identical after synthetic pipeline tests", original.get(key).toString() == current.get(key).toString())
                }
                // The isolated sync test explicitly forgets its credentials and renews its epoch.
                db.rawQuery("SELECT url,encryptedToken,enabled,lastSuccess,lastError FROM sync_config", null).use { c ->
                    if (c.moveToFirst()) {
                        assertEquals("", c.getString(0)); assertEquals("", c.getString(1)); assertEquals(0, c.getInt(2))
                        assertEquals(0L, c.getLong(3)); assertEquals("", c.getString(4))
                    }
                }
            } else if (phase == "after") {
                assertEquals(5, db.version)
                val original = checkNotNull(prefs.getString("fingerprints", null))
                // Keep private contents out of assertion failure messages as well.
                assertTrue("Legacy rows, configuration, outbox and audio hashes must be identical", original == fingerprints(db))
            } else error("Unknown baseline phase")
        }
    }
}
