package com.nikodindon.memopousse.domain.fsrs

import java.security.MessageDigest
import kotlin.math.*

/** FSRS-6 equations ported from py-fsrs v6.3.3, e40a5a7 (MIT; see THIRD_PARTY). */
data class FsrsParameters(val weights: List<Double> = STANDARD) {
    init {
        require(weights.size == 21)
        val lower = listOf(.001,.001,.001,.001,1.0,.001,.001,.001,0.0,0.0,.001,.001,.001,.001,0.0,0.0,1.0,0.0,0.0,0.0,.1)
        val upper = listOf(100.0,100.0,100.0,100.0,10.0,4.0,4.0,.75,4.5,.8,3.5,5.0,.25,.9,4.0,1.0,6.0,2.0,2.0,.8,.8)
        require(weights.indices.all { weights[it].isFinite() && weights[it] in lower[it]..upper[it] })
    }
    companion object {
        val STANDARD: List<Double> = listOf(.212,1.2931,2.3065,8.2956,6.4133,.8334,3.0194,.001,1.8722,.1666,.796,1.4835,.0614,.2629,1.6483,.6014,1.8729,.5425,.0912,.0658,.1542)
    }
}
enum class FsrsRating(val value: Int) { AGAIN(1), HARD(2), GOOD(3), EASY(4);
    companion object { fun from(value: Int): FsrsRating { require(value in 1..4); return entries[value - 1] } }
}
enum class MemoryPhase { NEW, LEARNING, REVIEW, RELEARNING }
data class MemoryState(val stability: Double, val difficulty: Double) {
    init { require(stability.isFinite() && stability >= .001 && difficulty.isFinite() && difficulty in 1.0..10.0) }
}
data class SchedulingState(
    val phase: MemoryPhase = MemoryPhase.NEW,
    val step: Int? = null,
    val memory: MemoryState? = null,
    val lastReview: Long? = null,
    val due: Long? = null,
) {
    init {
        require((phase == MemoryPhase.NEW) == (memory == null))
        if (phase == MemoryPhase.NEW) require(lastReview == null && due == null && step == null)
        else {
            require(lastReview != null && due != null && lastReview in 0..Fsrs.MAX_TIME && due in lastReview..Fsrs.MAX_TIME)
            require(if (phase == MemoryPhase.REVIEW) step == null else step != null && step >= 0)
        }
    }
}
data class SchedulingPolicy(
    val retention: Double = .90,
    val maximumDays: Int = 36500,
    val learning: List<Long> = listOf(60000L, 600000L),
    val relearning: List<Long> = listOf(600000L),
) {
    init {
        require(retention.isFinite() && retention in .01.. .99 && maximumDays in 1..36500)
        require(listOf(learning, relearning).all { it.size <= 10 && it.all { ms -> ms in 1..Fsrs.DAY } })
    }
}
data class ReviewTransition(val state: SchedulingState, val intervalMillis: Long, val clockRegressed: Boolean)

/** Pure: timestamps are explicit UTC epoch milliseconds; never consults a clock. */
class Fsrs(parameters: FsrsParameters = FsrsParameters(), policy: SchedulingPolicy = SchedulingPolicy()) {
    // Defensive copies: caller mutation must not alter a versioned scheduler.
    private val w = parameters.weights.toList()
    private val p = policy.copy(learning = policy.learning.toList(), relearning = policy.relearning.toList())
    val fingerprint: String = MessageDigest.getInstance("SHA-256").digest(
        (VERSION + "|" + POLICY_VERSION + "|" + w.joinToString(",") + "|" + p.retention + "|" + p.maximumDays + "|" +
            p.learning.joinToString(",") + "|" + p.relearning.joinToString(",")).toByteArray(Charsets.UTF_8)
    ).joinToString("") { "%02x".format(it) }
    private val decay = -w[20]
    private val factor = .9.pow(1.0 / decay) - 1.0
    fun recall(state: SchedulingState, at: Long): Double {
        require(at in 0..MAX_TIME)
        val m = state.memory ?: return 0.0
        val days = (max(at, state.lastReview!!) - state.lastReview) / DAY
        return (1 + factor * days / m.stability).pow(decay).coerceIn(0.0, 1.0)
    }
    fun intervalDays(stability: Double): Int {
        require(stability.isFinite() && stability >= .001)
        val days = stability / factor * (p.retention.pow(1 / decay) - 1)
        // Python round(): ties to even, independent of locale/timezone.
        return Math.rint(days).coerceIn(1.0, p.maximumDays.toDouble()).toInt()
    }
    private fun initialDifficulty(r: Int) = w[4] - exp(w[5] * (r - 1)) + 1
    fun review(old: SchedulingState, rating: FsrsRating, at: Long): ReviewTransition {
        require(at in 0..MAX_TIME)
        val time = max(at, old.lastReview ?: at)
        val r = rating.value
        val m = old.memory
        val nextMemory = if (m == null) MemoryState(w[r - 1].coerceAtLeast(.001), initialDifficulty(r).coerceIn(1.0,10.0)) else {
            val s = m.stability
            val d = m.difficulty
            val days = (time - old.lastReview!!) / DAY
            val nextS = if (days < 1) {
                var multiplier = exp(w[17] * (r - 3 + w[18])) * s.pow(-w[19])
                if (r >= 2) multiplier = max(1.0, multiplier)
                s * multiplier
            } else {
                val recall = recall(old, time)
                if (r == 1) min(w[11] * d.pow(-w[12]) * ((s + 1).pow(w[13]) - 1) * exp((1 - recall) * w[14]),
                    s / exp(w[17] * w[18]))
                else s * (1 + exp(w[8]) * (11 - d) * s.pow(-w[9]) * (exp((1 - recall) * w[10]) - 1) *
                    (if (r == 2) w[15] else 1.0) * (if (r == 4) w[16] else 1.0))
            }
            val nextD = w[7] * initialDifficulty(4) + (1 - w[7]) * (d - w[6] * (r - 3) * (10 - d) / 9)
            MemoryState(max(.001,nextS), nextD.coerceIn(1.0,10.0))
        }
        var phase = if (old.phase == MemoryPhase.NEW) MemoryPhase.LEARNING else old.phase
        var step = old.step ?: 0
        var interval: Long
        if (phase == MemoryPhase.REVIEW) {
            if (r == 1 && p.relearning.isNotEmpty()) {
                phase = MemoryPhase.RELEARNING; step = 0; interval = p.relearning[0]
            } else interval = intervalDays(nextMemory.stability) * DAY
        } else {
            val steps = if (phase == MemoryPhase.LEARNING) p.learning else p.relearning
            if (steps.isEmpty() || (step >= steps.size && r >= 2) || r == 4 || (r == 3 && step + 1 == steps.size)) {
                phase = MemoryPhase.REVIEW; interval = intervalDays(nextMemory.stability) * DAY
            } else when (rating) {
                FsrsRating.AGAIN -> { step = 0; interval = steps[0] }
                FsrsRating.HARD -> {
                    interval = if (step == 0) {
                        if (steps.size == 1) steps[0] * 3 / 2 else (steps[0] + steps[1]) / 2
                    } else steps[step]
                }
                FsrsRating.GOOD -> { step++; interval = steps[step] }
                FsrsRating.EASY -> error("Handled above")
            }
        }
        val due = Math.addExact(time, interval)
        require(due <= MAX_TIME) // No wrap, no silently fabricated overdue date.
        return ReviewTransition(SchedulingState(phase, if (phase == MemoryPhase.REVIEW) null else step, nextMemory, time, due), interval, at < time)
    }
    companion object {
        const val VERSION = "FSRS-6/py-fsrs-6.3.3"
        const val POLICY_VERSION = "memopousse-scheduling-1"
        const val DAY = 86400000L
        const val MAX_TIME = 253402300799999L // ISO year 9999; reject invalid input atomically.
    }
}
