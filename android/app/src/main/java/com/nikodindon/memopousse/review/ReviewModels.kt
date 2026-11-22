package com.nikodindon.memopousse.review

import androidx.room.*
import com.nikodindon.memopousse.data.RawCapture

object ReviewRules {
    const val MAX_QUESTION = 2000
    const val MAX_ANSWER = 10000
    fun valid(question: String, answer: String) = question.isNotBlank() && answer.isNotBlank() &&
        question.length <= MAX_QUESTION && answer.length <= MAX_ANSWER
    fun validRating(rating: Int) = rating in 1..4
}

@Entity(tableName = "review_cards", foreignKeys = [ForeignKey(
    entity = RawCapture::class, parentColumns = ["id"], childColumns = ["captureId"], onDelete = ForeignKey.CASCADE,
)], indices = [Index("captureId"), Index(value = ["createdAt", "id"])])
data class ReviewCard(
    @PrimaryKey val id: String,
    val captureId: String,
    val question: String,
    val answer: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val revision: Long = 1,
    val origin: String = "MANUAL",
)

@Entity(tableName = "review_sessions", indices = [Index("state")])
data class ReviewSession(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val state: String = "ACTIVE",
    val finishedAt: Long = 0,
)

@Entity(tableName = "review_steps", foreignKeys = [
    ForeignKey(entity = ReviewCard::class, parentColumns = ["id"], childColumns = ["cardId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = ReviewSession::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE),
], indices = [Index("cardId"), Index(value = ["sessionId", "position"], unique = true), Index(value = ["sessionId", "cardId"], unique = true)])
data class ReviewStep(
    @PrimaryKey val id: String,
    val sessionId: String,
    val cardId: String,
    val position: Int,
    val cardRevision: Long,
    val revealed: Boolean = false,
    val state: String = "PENDING",
)

@Entity(tableName = "review_events", foreignKeys = [
    ForeignKey(entity = ReviewCard::class, parentColumns = ["id"], childColumns = ["cardId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = ReviewSession::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE),
], indices = [Index(value = ["cardId", "sequence"]), Index(value = ["cardId", "cardRevision", "sequence"]), Index("sessionId"), Index("occurredAt")])
data class ReviewEvent(
    @PrimaryKey val id: String, // Same stable identity as the session step.
    val cardId: String,
    val sessionId: String,
    val cardRevision: Long,
    val occurredAt: Long,
    val sequence: Long,
    val rating: Int,
    val question: String,
    val answer: String,
)

data class CardSummary(
    @Embedded val card: ReviewCard,
    val lastRating: Int?,
    val lastReviewedRevision: Long?,
    val reviews: Int,
)

data class ReviewStatistics(
    val total: Int = 0,
    val neverReviewed: Int = 0,
    val difficult: Int = 0,
    val positive: Int = 0,
    val events: Int = 0,
    val today: Int = 0,
)

data class SessionProgress(
    val total: Int = 0,
    val pending: Int = 0,
    val again: Int = 0,
    val hard: Int = 0,
    val good: Int = 0,
    val easy: Int = 0,
) { val reviewed: Int get() = again + hard + good + easy }

data class ReviewQuestion(@Embedded val step: ReviewStep, val question: String, val answer: String)

/** One extra row proves there is another page without loading the entire history. */
data class ReviewHistoryPage(val events: List<ReviewEvent>, val hasMore: Boolean) {
    companion object {
        fun from(rows: List<ReviewEvent>, limit: Int): ReviewHistoryPage {
            require(limit > 0)
            return ReviewHistoryPage(rows.take(limit), rows.size > limit)
        }
    }
}
