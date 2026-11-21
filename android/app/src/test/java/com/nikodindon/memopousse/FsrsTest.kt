package com.nikodindon.memopousse

import com.nikodindon.memopousse.domain.fsrs.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FsrsTest {
    private fun vectors() = JSONObject(javaClass.classLoader!!.getResource("fsrs/py-fsrs-6.3.3.json")!!.readText())
    @Test fun independentPyFsrsVectors() {
        val root = vectors()
        assertEquals("e40a5a74799a12c9b15e01559a9b2c9f6be7a648", root.getString("commit"))
        val cases = root.getJSONArray("cases")
        val engine = Fsrs()
        var transitions = 0
        for (i in 0 until cases.length()) {
            var state = SchedulingState()
            val rows = cases.getJSONObject(i).getJSONArray("rows")
            for (j in 0 until rows.length()) {
                val row = rows.getJSONObject(j)
                val at = row.getLong("at")
                val transition = engine.review(state, FsrsRating.from(row.getInt("rating")), at)
                state = transition.state
                val label = "${cases.getJSONObject(i).getString("name")}/$j"
                assertEquals(label, row.getDouble("stability"), state.memory!!.stability, 1e-9 * maxOf(1.0, row.getDouble("stability")))
                assertEquals(label, row.getDouble("difficulty"), state.memory.difficulty, 1e-10)
                assertEquals(label, row.getString("phase"), state.phase.name)
                assertEquals(label, if(row.isNull("step")) null else row.getInt("step"), state.step)
                assertEquals(label, row.getLong("due"), state.due)
                assertEquals(label, row.getLong("due")-at, transition.intervalMillis)
                assertEquals(label, row.getDouble("recall"), engine.recall(state, at+10*Fsrs.DAY), 1e-12)
                transitions++
            }
        }
        assertEquals(963, transitions)
    }
    @Test fun demonstrationUsesActualEngineOutput() {
        val cases = vectors().getJSONArray("cases")
        val example = (0 until cases.length()).map { cases.getJSONObject(it) }.single { it.getString("name") == "example" }.getJSONArray("rows")
        var state = SchedulingState()
        for (i in 0 until example.length()) {
            val row = example.getJSONObject(i)
            val transition = Fsrs().review(state, FsrsRating.from(row.getInt("rating")), row.getLong("at"))
            state = transition.state
            println("FSRS_EXAMPLE|${java.time.Instant.ofEpochMilli(row.getLong("at"))}|${row.getInt("rating")}|${state.memory!!.difficulty}|${state.memory.stability}|${transition.intervalMillis}|${java.time.Instant.ofEpochMilli(state.due!!)}")
        }
        assertEquals(MemoryPhase.REVIEW, state.phase)
    }
    @Test fun rollbackClockUsesMonotoneEffectiveTime() {
        val e = Fsrs(); val first = e.review(SchedulingState(), FsrsRating.GOOD, 1000).state
        val same = e.review(first, FsrsRating.GOOD, 1000)
        val backwards = e.review(first, FsrsRating.GOOD, 0)
        assertEquals(same.state, backwards.state); assertTrue(backwards.clockRegressed)
        assertEquals(1.0,e.recall(first, 0),0.0)
    }
    @Test fun numericBoundsAndMaximumInterval() {
        val e = Fsrs()
        assertEquals(36500,e.intervalDays(1e100))
        assertEquals(1,e.intervalDays(.001))
        for (r in FsrsRating.entries) {
            val s = e.review(SchedulingState(),r,0).state
            assertTrue(s.memory!!.stability>0); assertTrue(s.memory.difficulty in 1.0..10.0)
        }
        for (action in listOf<()->Unit>(
            { FsrsParameters(List(21) { Double.NaN }) },
            { MemoryState(0.0,5.0) }, { MemoryState(1.0,11.0) },
            { Fsrs().review(SchedulingState(),FsrsRating.GOOD,Fsrs.MAX_TIME) },
            { Fsrs().review(SchedulingState(),FsrsRating.GOOD,-1) },
            { SchedulingPolicy(retention=1.0) }, { FsrsRating.from(0) },
        )) {
            try { action(); fail("invalid values accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun configurationFingerprintAndCopiesAreStable() {
        val w = FsrsParameters.STANDARD.toMutableList()
        val e = Fsrs(FsrsParameters(w)); val expected = e.fingerprint
        w[0]=1.0
        assertEquals(Fsrs().fingerprint,expected)
        assertNotEquals(Fsrs(FsrsParameters(w)).fingerprint,expected)
        assertEquals(.212,e.review(SchedulingState(),FsrsRating.AGAIN,0).state.memory!!.stability,0.0)
    }
    @Test fun learningRelearningAndNoAutomaticRepeat() {
        val e = Fsrs(); var s=e.review(SchedulingState(),FsrsRating.GOOD,0).state
        assertEquals(600000L,s.due); assertEquals(1,s.step)
        s=e.review(s,FsrsRating.GOOD,600000).state
        assertEquals(MemoryPhase.REVIEW,s.phase)
        s=e.review(s,FsrsRating.AGAIN,s.due!!).state
        assertEquals(MemoryPhase.RELEARNING,s.phase)
        assertEquals(600000L,s.due!!-s.lastReview!!)
        s=e.review(s,FsrsRating.GOOD,s.due!!).state
        assertEquals(MemoryPhase.REVIEW,s.phase)
    }
}
