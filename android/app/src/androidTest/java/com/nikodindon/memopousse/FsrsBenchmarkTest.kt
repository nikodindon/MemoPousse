package com.nikodindon.memopousse

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.backup.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.json.*
import java.util.UUID

/** Opt-in; synthetic named databases, no model, no owner data. */
@RunWith(AndroidJUnit4::class)
class FsrsBenchmarkTest {
    @Test fun syntheticReconstructionAndRestoration()=runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fsrs_benchmark")=="true")
        val context:android.content.Context=ApplicationProvider.getApplicationContext()
        val results=JSONArray()
        for (size in listOf(100,1000,10000)) {
            val name="fsrs-benchmark-${UUID.randomUUID()}";val targetName="$name-target"
            val db=Room.databaseBuilder(context,CaptureDatabase::class.java,name).build()
            val target=Room.databaseBuilder(context,CaptureDatabase::class.java,targetName).build()
            try {
                val startTime=1767225600000L;val capture=UUID.randomUUID().toString();val sessions=List(2){UUID.randomUUID().toString()}
                db.withTransaction {
                    db.captures().insert(RawCapture(capture,"Corpus synthétique FSRS 🌱",startTime))
                    sessions.forEach { db.reviews().insertSession(ReviewSession(it,startTime,"COMPLETE",startTime+86400000)) }
                    repeat(size) { index ->
                        val card=UUID.randomUUID().toString()
                        db.reviews().insertCard(ReviewCard(card,capture,"Question $index ?","Réponse $index",startTime,startTime))
                        repeat(2) { n ->
                            val step=UUID.randomUUID().toString()
                            db.reviews().insertSteps(listOf(ReviewStep(step,sessions[n],card,index,1,true,"GRADED")))
                            db.reviews().insertEvent(ReviewEvent(step,card,sessions[n],1,startTime+n*86400000,(index*2+n+1).toLong(),3,"Question $index ?","Réponse $index"))
                        }
                    }
                }
                val s=ScheduleRepository(db)
                fun memory()=Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory()
                val before=memory();var at=android.os.SystemClock.elapsedRealtime();s.rebuild();val rebuild=android.os.SystemClock.elapsedRealtime()-at
                assertEquals(0,s.counts(startTime).pending)
                at=android.os.SystemClock.elapsedRealtime();s.counts(startTime+86400000*30L);s.upcoming(50);val query=android.os.SystemClock.elapsedRealtime()-at
                val payload=BackupRepository(db).snapshot()
                at=android.os.SystemClock.elapsedRealtime();BackupRepository(target).restore(payload);val import=android.os.SystemClock.elapsedRealtime()-at
                val ts=ScheduleRepository(target);at=android.os.SystemClock.elapsedRealtime();ts.rebuild();val restoreRebuild=android.os.SystemClock.elapsedRealtime()-at
                // Every projection, not only counts; sequences may be rebased, identities/times/math must agree.
                for(card in payload.cards) {
                    val a=s.state(card.id)!!;val b=ts.state(card.id)!!
                    assertEquals(a.state(),b.state());assertEquals(a.lastEventId,b.lastEventId)
                }
                val review=ReviewRepository(db){startTime+86400000*30L};val session=review.start(false);val step=db.reviews().next(session)!!
                review.reveal(step.id);at=android.os.SystemClock.elapsedRealtime();review.grade(step.id,3);val grade=android.os.SystemClock.elapsedRealtime()-at
                val projectionBytes=db.openHelper.writableDatabase.query("SELECT SUM(length(cardId)+length(algorithm)+length(policy)+length(fingerprint)+length(status)+length(phase)+length(lastEventId)+8*8) FROM review_schedules").use { it.moveToFirst();it.getLong(0) }
                results.put(JSONObject().put("cards",size).put("events",size*2).put("rebuild_ms",rebuild).put("query_counts_and_50_ms",query)
                    .put("grade_ms",grade).put("restore_ms",import).put("rebuild_after_restore_ms",restoreRebuild)
                    .put("heap_before_bytes",before).put("heap_after_bytes",memory()).put("pss_kib",android.os.Debug.getPss())
                    .put("projection_logical_bytes_estimate",projectionBytes))
            } finally { db.close();target.close();context.deleteDatabase(name);context.deleteDatabase(targetName) }
        }
        java.io.File(context.cacheDir,"fsrs-benchmark.json").writeText(results.toString(2))
        println("FSRS_SYNTHETIC_BENCHMARK $results")
    }
}
