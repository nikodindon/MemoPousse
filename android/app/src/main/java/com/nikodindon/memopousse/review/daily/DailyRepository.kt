package com.nikodindon.memopousse.review.daily

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.domain.fsrs.Fsrs
import com.nikodindon.memopousse.review.scheduling.ScheduleRepository
import kotlinx.coroutines.flow.Flow
import java.time.ZoneId

class DailyRepository(val database: CaptureDatabase, val schedules: ScheduleRepository) {
    val fingerprint = Fsrs().fingerprint
    private val dao = database.daily()
    // Constant SELECT, observed tables explicit. This signal never reads note contents.
    val changes: Flow<Int> = dao.changes(SimpleSQLiteQuery("SELECT 1"))
    suspend fun snapshot(at: Long, zone: ZoneId): DailySnapshot = database.withTransaction {
        val window = ReviewWindow.at(at,zone)
        val counts = dao.counts(fingerprint,at,window.dayStart)
        val future = if (counts.pending == 0) dao.future(fingerprint,at,window.todayEnd,window.tomorrowEnd,window.weekEnd) else emptyList()
        DailySnapshot(window,counts,future)
    }
    suspend fun planning(id: String, at: Long, zone: ZoneId): CardPlanning = database.withTransaction {
        val row = schedules.state(id)
        // Only this revision's last grade, bounded; an old revision cannot label NEW as reviewed.
        val rating = row?.lastEventId?.takeIf { it.isNotEmpty() }?.let { database.reviews().event(it)?.rating }
        CardPlanning(ReviewWindow.at(at,zone),row,rating)
    }
}
