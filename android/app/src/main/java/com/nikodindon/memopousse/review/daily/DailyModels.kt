package com.nikodindon.memopousse.review.daily

import com.nikodindon.memopousse.domain.fsrs.Fsrs
import com.nikodindon.memopousse.review.scheduling.ReviewSchedule
import java.time.Instant
import java.time.ZoneId

/** Product policy, not FSRS parameters. Limits are per session, never a daily quota. */
object DailyPolicy {
    const val VERSION = "memopousse-daily-1"
    const val DUE_LIMIT = 30
    const val NEW_LIMIT = 5
    fun dueLimit(value: Int) { require(value in 1..DUE_LIMIT) }
    fun newLimit(value: Int) { require(value in 1..NEW_LIMIT) }
}

data class ReviewWindow(val at: Long, val zone: String, val dayStart: Long, val todayEnd: Long, val tomorrowEnd: Long, val weekEnd: Long) {
    companion object {
        fun at(time: Long, zone: ZoneId): ReviewWindow {
            require(time in 0..Fsrs.MAX_TIME)
            val date = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
            fun start(days: Long) = date.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()
            return ReviewWindow(time, zone.id, start(0), start(1), start(2), start(7))
        }
    }
    /** Exact due/midnight boundary, with a 30s ceiling to notice clock/zone changes. */
    fun refreshDelay(nextDue: Long?, readFinishedAt: Long = at): Long = if(readFinishedAt < at) 1 else
        (minOf(at + 30000, todayEnd, nextDue ?: Long.MAX_VALUE) - readFinishedAt).coerceIn(1,30000)
}

data class DailyCandidate(val id: String, val revision: Long)

data class DailyCounts(val total: Int, val pending: Int, val due: Int, val overdue: Int, val newCards: Int, val learning: Int, val relearning: Int, val future: Int)
data class FutureBucket(val bucket: Int, val cards: Int, val nextDue: Long)
data class DailySnapshot(val window: ReviewWindow, val counts: DailyCounts, val future: List<FutureBucket>)
enum class CalendarPhase { INITIALIZING, REBUILDING, READY, RECOVERABLE_ERROR }
data class DailyState(val phase: CalendarPhase = CalendarPhase.INITIALIZING, val snapshot: DailySnapshot? = null)
data class CardPlanning(val window: ReviewWindow?, val schedule: ReviewSchedule?, val lastRating: Int? = null, val failed: Boolean = false)
class CalendarNotReady : IllegalStateException()
