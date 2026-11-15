package com.nikodindon.memopousse

import com.nikodindon.memopousse.data.CaptureExport
import com.nikodindon.memopousse.data.RawCapture
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CaptureExportTest {
    @Test fun losslessExportWhitelistsOnlyCaptureFields() {
        val source = "  Une découverte 🌱\n"
        val note = RawCapture("synthetic-id", source, 1000L, "fr", syncState = "SYNCED",
            serverUrl = "https://private.example.net")
        val encoded = CaptureExport.toJson(listOf(note))
        val root = JSONObject(encoded)
        assertEquals(setOf("schema_version", "captures"), root.keys().asSequence().toSet())
        val row = root.getJSONArray("captures").getJSONObject(0)
        assertEquals(setOf("id", "original_text", "text", "created_at", "updated_at", "revision", "language"), row.keys().asSequence().toSet())
        assertEquals(source, row.getString("original_text"))
        assertEquals(source, row.getString("text"))
        assertEquals("1970-01-01T00:00:01Z", row.getString("created_at"))
        assertFalse(encoded.contains(note.serverUrl))
        assertFalse(encoded.contains("encryptedToken"))
        assertFalse(encoded.contains("syncState"))
    }
    @Test fun hiddenPendingDeletionsAreNeverExported() {
        val hidden = RawCapture("hidden", "Removed source", 1, deleted = true)
        assertEquals(0, JSONObject(CaptureExport.toJson(listOf(hidden))).getJSONArray("captures").length())
    }
}
