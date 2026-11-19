package com.nikodindon.memopousse

import com.nikodindon.memopousse.review.*
import org.junit.Assert.*
import org.junit.Test

class ReviewRulesTest {
    @Test fun rejectsEmptyAndWhitespace() {
        for (blank in listOf("", " ", "\n\t", "\u2003")) {
            assertFalse(ReviewRules.valid(blank, "Answer"))
            assertFalse(ReviewRules.valid("Question", blank))
        }
    }
    @Test fun boundsAreInclusive() {
        assertTrue(ReviewRules.valid("q".repeat(2000), "a".repeat(10000)))
        assertFalse(ReviewRules.valid("q".repeat(2001), "a"))
        assertFalse(ReviewRules.valid("q", "a".repeat(10001)))
    }
    @Test fun unicodeAndOriginalSpacingRemainValid() {
        assertTrue(ReviewRules.valid("  Qu’est-ce que 日本 ? 🌱\n", "  Réponse : 三つ。\n"))
    }
    @Test fun onlyFourRatings() {
        assertTrue((1..4).all(ReviewRules::validRating))
        assertFalse(ReviewRules.validRating(0))
        assertFalse(ReviewRules.validRating(5))
    }
    @Test fun sessionTotalDoesNotInventReviewsForSkippedCards() {
        val p = SessionProgress(total = 10, pending = 4, again = 1, hard = 1, good = 1, easy = 1)
        assertEquals(4, p.reviewed)
    }
}
