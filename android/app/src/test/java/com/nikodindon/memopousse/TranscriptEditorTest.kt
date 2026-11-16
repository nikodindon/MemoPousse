package com.nikodindon.memopousse

import com.nikodindon.memopousse.audio.TranscriptEditor
import org.junit.Assert.*
import org.junit.Test

class TranscriptEditorTest {
    @Test fun lateServerResponseCannotReplaceUnsavedHumanEdit() {
        val editor = TranscriptEditor()
        editor.select("a", "Machine")
        editor.edit("a", "  Ma correction 日本 🌱\n")
        assertEquals("  Ma correction 日本 🌱\n", editor.refresh("a", "Late machine response"))
    }
    @Test fun switchingBackBeforeRoomCommitPreservesDraft() {
        val editor = TranscriptEditor()
        editor.select("a", "Old persisted")
        editor.edit("a", "Pending Room write")
        editor.select("b", "Other source")
        assertEquals("Other source", editor.refresh("a", "Old persisted"))
        assertEquals("Pending Room write", editor.select("a", "Old persisted"))
    }
    @Test fun emptyHumanEditCannotBeReplacedByAutomaticText() {
        val editor = TranscriptEditor()
        editor.select("a", "Machine")
        editor.edit("a", "")
        assertEquals("", editor.refresh("a", "Machine"))
    }
    @Test fun untouchedDraftReceivesCompletedTranscriptionAndPersistedCorrection() {
        val editor = TranscriptEditor()
        editor.select("a", "")
        assertEquals("Completed", editor.refresh("a", "Completed"))
        assertEquals("Previously corrected", editor.refresh("a", "Previously corrected"))
    }
    @Test fun delayedEditForPreviousSelectionDoesNotChangeCurrentSource() {
        val editor = TranscriptEditor()
        editor.select("a", "A")
        editor.select("b", "B")
        assertEquals("B", editor.edit("a", "Last edit A"))
        assertEquals("Last edit A", editor.select("a", "Old A"))
    }
}
