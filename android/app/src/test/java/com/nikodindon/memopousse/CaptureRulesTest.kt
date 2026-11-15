package com.nikodindon.memopousse

import com.nikodindon.memopousse.domain.CaptureRules
import org.junit.Assert.*
import org.junit.Test

class CaptureRulesTest {
    @Test fun blankNotesAreRejected() {
        listOf("", "  ", "\n\t").forEach { assertFalse(CaptureRules.isValid(it)) }
    }
    @Test fun unicodeAndMultilineAreAccepted() {
        assertTrue(CaptureRules.isValid("Le Japon possède 47 préfectures. 🌱\n日本"))
    }
    @Test fun sizeIsBoundedWithoutTruncation() {
        assertTrue(CaptureRules.isValid("a".repeat(20_000)))
        assertFalse(CaptureRules.isValid("a".repeat(20_001)))
    }
}
