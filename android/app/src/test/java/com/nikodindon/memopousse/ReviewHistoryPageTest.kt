package com.nikodindon.memopousse

import com.nikodindon.memopousse.review.ReviewEvent
import com.nikodindon.memopousse.review.ReviewHistoryPage
import org.junit.Assert.*
import org.junit.Test

class ReviewHistoryPageTest {
    private fun rows(count: Int) = (count downTo 1).map {
        ReviewEvent("event-$it", "card", "session", 1, it.toLong(), it.toLong(), 3, "Question", "Answer")
    }
    @Test fun emptyShortAndExactlyFullHistoryHaveNoMoreButton() {
        for (count in listOf(0, 1, 49, 50)) {
            val page = ReviewHistoryPage.from(rows(count), 50)
            assertEquals(count, page.events.size)
            assertFalse(page.hasMore)
        }
    }
    @Test fun lookaheadIsHiddenUntilNextPageAndOrderRemainsStable() {
        val rows = rows(51)
        val first = ReviewHistoryPage.from(rows, 50)
        assertTrue(first.hasMore)
        assertEquals(rows.take(50), first.events)
        val last = ReviewHistoryPage.from(rows, 100)
        assertFalse(last.hasMore)
        assertEquals(rows, last.events)
    }
    @Test fun exactLastPageDoesNotOfferAnEmptyNextPage() {
        val page = ReviewHistoryPage.from(rows(100), 100)
        assertEquals(100, page.events.size)
        assertFalse(page.hasMore)
    }
}
