package com.nikodindon.memopousse

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.daily.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.integration.DailyDeviceUi
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.*
import java.io.File
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/** One synthetic pass per size. No AI, benchmark 05A untouched, no personal database access. */
@RunWith(AndroidJUnit4::class)
class DailyBenchmarkTest {
    @Test fun boundedDashboardSelectionsAndReconstruction()=runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("daily_benchmark")=="true")
        val ui=DailyDeviceUi();val app=ui.app;val results=JSONArray()
        fun elapsed()=android.os.SystemClock.elapsedRealtime()
        for(size in listOf(100,1000,10000)) {
            val name="daily-benchmark-${DailyFixtures.id()}";val db=Room.databaseBuilder(app,CaptureDatabase::class.java,name).build()
            val schedules=ScheduleRepository(db);val data=DailyRepository(db,schedules);val vm=DailyViewModel(data,{DailyFixtures.AT},{ZoneId.of("Europe/Paris")})
            val callbackAt=AtomicLong(0)
            try {
                val source=DailyFixtures.id();val at=DailyFixtures.AT
                db.withTransaction { repeat(size) { i ->
                    val phase=when(i%5){0->"NEW";1->"RELEARNING";2->"LEARNING";else->"REVIEW"}
                    val due=if(i%5==4)at+(i%30+1)*86400000L else at-(i%3)*86400000L
                    DailyFixtures.card(db,phase,due,id=DailyFixtures.id(),source=source)
                } }
                var start=elapsed()
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { a -> a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); a.setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                        Text("05B — corpus synthétique")
                        DailyScreen(vm,false,false,false,{}, {}, {}, {callbackAt.set(elapsed())}, {},Modifier.weight(1f))
                    } } } } }
                    ui.waitFor { ui.find(app.getString(R.string.daily_due_count,size/5*3))!=null }
                    val screenLoad=elapsed()-start
                    start=elapsed();val snap=data.snapshot(at,ZoneId.of("Europe/Paris"));val counts=elapsed()-start
                    assertEquals(size,snap.counts.total);assertEquals(size/5*3,snap.counts.due);assertEquals(size/5,snap.counts.newCards)
                    start=elapsed();schedules.counts(at);schedules.upcoming(50);val oldQueries=elapsed()-start
                    start=elapsed();val due=db.daily().dueCards(data.fingerprint,at,30);val dueSql=elapsed()-start
                    assertEquals(minOf(30,size/5*3),due.size);assertEquals(due.size,due.map { it.id }.toSet().size)
                    val reviews=ReviewRepository(db){at}
                    start=elapsed();val dueSession=reviews.startDueReview(at)!!;val dueSessionTime=elapsed()-start;reviews.finish(dueSession)
                    start=elapsed();val new=db.daily().newCards(data.fingerprint,5);val newSql=elapsed()-start;assertEquals(5,new.size)
                    start=elapsed();val session=reviews.startNewCards()!!;val newSessionTime=elapsed()-start
                    val step=db.reviews().next(session)!!;reviews.reveal(step.id)
                    // Put the measured counter in view before starting the timer. Scrolling is
                    // navigation time, not invalidation/render latency.
                    ui.control(app.getString(R.string.daily_new_count,size/5))
                    start=elapsed();reviews.grade(step.id,3);val grade=elapsed()-start
                    ui.waitFor { ui.find(app.getString(R.string.daily_new_count,size/5-1))!=null };val gradeToVisible=elapsed()-start
                    reviews.finish(session)
                    // Observe an actual initial backfill while the screen remains usable.
                    db.withTransaction { db.openHelper.writableDatabase.execSQL("DELETE FROM review_schedules") }
                    ui.control(app.getString(R.string.daily_rebuilding))
                    assertNull(ui.find(app.getString(R.string.daily_due_count,0)))
                    val scope=CoroutineScope(Dispatchers.Default+SupervisorJob())
                    val rebuildStart=elapsed();val rebuild=scope.async { schedules.rebuild() }
                    val clickStart=elapsed();ui.click(R.string.review_cards);ui.waitFor { callbackAt.get()>0 }
                    val callbackLatency=callbackAt.get()-clickStart
                    rebuild.await();val rebuildTime=elapsed()-rebuildStart
                    withTimeout(30000){while(vm.state.value.phase!=CalendarPhase.READY)delay(50)}
                    assertEquals(0,data.snapshot(at,ZoneId.of("Europe/Paris")).counts.pending)
                    scope.cancel()
                    results.put(JSONObject().put("cards",size).put("initial_visible_ms",screenLoad).put("snapshot_ms",counts)
                        .put("legacy_counts_upcoming_ms",oldQueries).put("due_sql_ms",dueSql).put("due_session_and_steps_ms",dueSessionTime)
                        .put("new_sql_ms",newSql).put("new_session_and_steps_ms",newSessionTime).put("grade_commit_ms",grade)
                        .put("grade_to_visible_ms",gradeToVisible).put("rebuild_with_dashboard_ms",rebuildTime).put("ui_callback_during_rebuild_ms",callbackLatency)
                        .put("heap_sample_bytes",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory()).put("pss_sample_kib",android.os.Debug.getPss()))
                    File(app.cacheDir,"daily-05b-benchmark.json").writeText(results.toString(2))
                    println("DAILY_SYNTHETIC_METRICS ${results.getJSONObject(results.length()-1)}")
                }
            }finally { vm.viewModelScope.cancel();db.close();app.deleteDatabase(name) }
        }
    }
}
