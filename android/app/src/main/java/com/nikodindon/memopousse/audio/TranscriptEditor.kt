package com.nikodindon.memopousse.audio

/** UI-thread state: a late server/database refresh cannot replace a human edit. */
class TranscriptEditor {
    private var selected = ""
    private val edits = mutableMapOf<String, String>()
    var text: String = ""
        private set
    fun select(id: String, persisted: String): String {
        selected = id
        text = edits[id] ?: persisted
        return text
    }
    fun edit(id: String, value: String): String {
        edits[id] = value
        if (id == selected) text = value
        return text
    }
    fun refresh(id: String, persisted: String): String {
        // Saved UI selection can precede the first asynchronous Room emission.
        if (selected.isEmpty()) return select(id, persisted)
        if (id == selected && id !in edits) text = persisted
        return text
    }
}
