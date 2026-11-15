package com.nikodindon.memopousse.data

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/** Explicit whitelist: server configuration, credentials and tombstones never enter exports. */
object CaptureExport {
    fun toJson(notes: List<RawCapture>): String {
        val rows = JSONArray()
        notes.filterNot { it.deleted }.forEach { note ->
            rows.put(JSONObject().put("id", note.id)
                .put("original_text", note.originalText).put("text", note.originalText)
                .put("created_at", Instant.ofEpochMilli(note.createdAt).toString())
                .put("updated_at", Instant.ofEpochMilli(note.createdAt).toString())
                .put("revision", 1).put("language", note.language))
        }
        return JSONObject().put("schema_version", 1).put("captures", rows).toString(2)
    }
}
