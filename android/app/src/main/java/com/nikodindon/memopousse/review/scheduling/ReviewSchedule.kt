package com.nikodindon.memopousse.review.scheduling

import androidx.room.*
import com.nikodindon.memopousse.review.ReviewCard
import com.nikodindon.memopousse.domain.fsrs.*

@Entity(tableName = "review_schedules", foreignKeys = [ForeignKey(
    entity = ReviewCard::class, parentColumns = ["id"], childColumns = ["cardId"], onDelete = ForeignKey.CASCADE,
)], indices = [Index(value = ["status", "phase", "due"]), Index("fingerprint")])
data class ReviewSchedule(
    @PrimaryKey val cardId: String,
    val cardRevision: Long,
    val algorithm: String = Fsrs.VERSION,
    val policy: String = Fsrs.POLICY_VERSION,
    val fingerprint: String = Fsrs().fingerprint,
    val status: String = "READY",
    val phase: String = "NEW",
    val step: Int? = null,
    val stability: Double? = null,
    val difficulty: Double? = null,
    val lastReview: Long? = null,
    val due: Long? = null,
    val lastSequence: Long = 0,
    val lastEventId: String = "",
    val clockRegressions: Long = 0,
) {
    fun state() = SchedulingState(MemoryPhase.valueOf(phase), step,
        stability?.let { MemoryState(it, requireNotNull(difficulty)) }, lastReview, due)
}
data class ScheduleCounts(val pending: Int, val newCards: Int, val due: Int, val learning: Int, val relearning: Int)
