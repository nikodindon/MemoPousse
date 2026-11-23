package com.nikodindon.memopousse.integration

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.*
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.daily.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.backup.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class DailyPhoneTest {
    @Test fun dailyQuizRecoveryAndRestorableHistory()=runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("daily_phone")=="true")
        val ui=DailyDeviceUi();val app=ui.app;val unique=DailyFixtures.id()
        val name="daily-phone-$unique";val targetName="$name-target"
        val source=Room.databaseBuilder(app,com.nikodindon.memopousse.data.CaptureDatabase::class.java,name).build()
        val target=Room.databaseBuilder(app,com.nikodindon.memopousse.data.CaptureDatabase::class.java,targetName).build()
        val sourceSchedules=ScheduleRepository(source);val targetSchedules=ScheduleRepository(target)
        val at=DailyFixtures.AT;val capture=DailyFixtures.id()
        val n1=DailyFixtures.card(source,id=DailyFixtures.stable(1),source=capture,question="Combien de cœurs possède un poulpe ?")
        val n2=DailyFixtures.card(source,id=DailyFixtures.stable(2),source=capture,origin="AI_EDITED",question="Les poulpes possèdent-ils un seul cœur ?",answer="Non, ils en possèdent trois.")
        val d1=DailyFixtures.card(source,id=DailyFixtures.stable(3),source=capture,question="Un poulpe possède combien de cœurs ?")
        val d2=DailyFixtures.card(source,id=DailyFixtures.stable(4),source=capture,origin="AI_ACCEPTED",question="Combien de cœurs faut-il retenir pour le poulpe ?")
        val f1=DailyFixtures.card(source,id=DailyFixtures.stable(5),source=capture,question="Quelle quantité de cœurs possède cet animal ?")
        // Genuine history/FSRS transitions, not handcrafted memory, for the round trip.
        DailyFixtures.realGrade(source,d1,at-4*86400000L-600000,3);DailyFixtures.realGrade(source,d1,at-4*86400000L,3)
        DailyFixtures.realGrade(source,d2,at-10*86400000L,4);DailyFixtures.realGrade(source,d2,at-600000,1)
        DailyFixtures.realGrade(source,f1,at-300000,3)
        val notes=source.captures().observeAll().first()
        val useTarget=mutableStateOf(false);val dark=mutableStateOf(false);val narrow=mutableStateOf(false)
        val guard=mutableStateOf<DailyState?>(null)
        val callbacks=object:Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a:Activity) {
                if(a is MainActivity) {
                    a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    a.setContent {
                    val chosen=if(useTarget.value)target else source
                    val schedules=if(useTarget.value)targetSchedules else sourceSchedules
                    val tag=if(useTarget.value)"target" else "source"
                    val reviews:ReviewViewModel=viewModel(key="daily-reviews-$tag",factory=viewModelFactory { initializer {
                        val saved=createSavedStateHandle()
                        if(!saved.contains("reviewRoute")) saved["reviewRoute"]="daily"
                        if(!saved.contains("reviewReturn")) saved["reviewReturn"]="daily"
                        ReviewViewModel(ReviewRepository(chosen){at},saved)
                    } })
                    val daily:DailyViewModel=viewModel(key="daily-calendar-$tag",factory=viewModelFactory { initializer {
                        DailyViewModel(DailyRepository(chosen,schedules),{at},{ZoneId.of("Europe/Paris")})
                    } })
                    val density=LocalDensity.current
                    SideEffect {
                        val bars=androidx.core.view.WindowCompat.getInsetsController(a.window,a.window.decorView)
                        bars.isAppearanceLightStatusBars=!dark.value;bars.isAppearanceLightNavigationBars=!dark.value
                    }
                    val colors=if(dark.value)darkColorScheme(primary=Color(0xFFA5D6A7),background=Color(0xFF121A15),surface=Color(0xFF18221B))
                        else lightColorScheme(primary=Color(0xFF356A44),background=Color(0xFFF7FAF4),surface=Color(0xFFF7FAF4),secondaryContainer=Color(0xFFE4F2DF))
                    MaterialTheme(colorScheme=colors) { CompositionLocalProvider(LocalDensity provides Density(density.density,1.3f)) {
                        Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                            Text("05B — corpus synthétique")
                            val modifier=Modifier.weight(1f).widthIn(max=if(narrow.value)280.dp else Dp.Infinity).fillMaxWidth()
                            val fake=guard.value
                            if(fake!=null) DailyContent(fake,false,false,false,{},{},{},{},{},{},modifier)
                            else ReviewArea(reviews,notes,{},modifier,daily=daily)
                        } }
                    } }
                }
            }
            }
            override fun onActivityCreated(a:Activity,b:Bundle?){}
            override fun onActivityStarted(a:Activity){}
            override fun onActivityPaused(a:Activity){}
            override fun onActivityStopped(a:Activity){ if(a is MainActivity) a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
            override fun onActivityDestroyed(a:Activity){}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.waitFor { ui.find(app.getString(R.string.daily_due_count,2))!=null }
                assertNotNull(ui.find(app.getString(R.string.daily_new_count,2)))
                assertNotNull(ui.find(app.getString(R.string.daily_overdue_count,1)))
                ui.screenshot("light-130")
                ui.instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
                ui.waitFor { ui.visible().any { it.isFocused } }
                val firstFocus=android.graphics.Rect().also(ui.visible().first { it.isFocused }::getBoundsInScreen)
                ui.instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
                ui.waitFor { ui.visible().any { it.isFocused && android.graphics.Rect().also(it::getBoundsInScreen)!=firstFocus } }
                scenario.onActivity { dark.value=true };ui.waitFor { ui.find(app.getString(R.string.daily_due_count,2))!=null };ui.screenshot("dark-130")
                val beforeEvents=source.reviews().statistics(0,Long.MAX_VALUE).first().events
                ui.click(R.string.daily_review_now)
                val session=source.reviews().active()!!;val first=source.reviews().next(session.id)!!
                assertEquals(d2,first.cardId)
                val firstQuestion=source.reviews().card(d2)!!.question
                ui.waitFor { ui.find(firstQuestion)!=null }
                assertNull(ui.find("Trois."));ui.click(R.string.review_reveal);ui.waitFor { ui.find("Trois.")!=null }
                ui.screenshot("quiz")
                ui.click(R.string.review_hard)
                ui.waitFor { runBlocking { source.reviews().event(first.id) }!=null }
                val firstSchedule=sourceSchedules.state(d2)!!
                assertEquals(at+900000,firstSchedule.due)
                val second=source.reviews().next(session.id)!!
                ui.click(R.string.review_pause)
                ui.control(app.getString(R.string.review_resume))
                assertNull(ui.find(app.getString(R.string.daily_review_now)))
                ui.click(R.string.review_resume)
                assertEquals(session.id,source.reviews().active()!!.id)
                assertEquals(second.id,source.reviews().next(session.id)!!.id)
                assertEquals(d1,second.cardId)
                val secondQuestion=source.reviews().card(d1)!!.question
                ui.waitFor { ui.find(secondQuestion)!=null }
                assertNull(ui.find("Trois."));ui.click(R.string.review_reveal)
                scenario.recreate();ui.waitFor { ui.find("Trois.")!=null }
                assertTrue(source.reviews().step(second.id)!!.revealed)
                ui.click(R.string.review_good)
                ui.waitFor { runBlocking { source.reviews().session(session.id)!!.state }=="COMPLETE" }
                ReviewRepository(source){at}.grade(first.id,1)
                assertEquals(firstSchedule,sourceSchedules.state(d2))
                assertEquals(beforeEvents+2,source.reviews().statistics(0,Long.MAX_VALUE).first().events)
                ui.click(R.string.review_done)
                ui.waitFor { ui.find(app.getString(R.string.daily_due_count,0))!=null }
                assertNotNull(ui.find(app.getString(R.string.daily_up_to_date)))
                ui.click(R.string.daily_discover)
                val newSession=source.reviews().active()!!
                repeat(2) {
                    val step=source.reviews().next(newSession.id)!!
                    assertTrue(step.cardId in listOf(n1,n2));ui.control(source.reviews().card(step.cardId)!!.question)
                    ui.click(R.string.review_reveal);ui.click(if(it==0) R.string.review_good else R.string.review_easy)
                    ui.waitFor { runBlocking { source.reviews().event(step.id) }!=null }
                }
                ui.click(R.string.review_done);ui.waitFor { ui.find(app.getString(R.string.daily_new_count,0))!=null }
                ui.click(R.string.daily_free)
                ui.control(app.getString(R.string.daily_free_hint));ui.click(R.string.review_start)
                val freeSession=source.reviews().active()!!;val freeStep=source.reviews().next(freeSession.id)!!
                val freeBefore=sourceSchedules.state(freeStep.cardId)!!
                ui.click(R.string.review_reveal);ui.click(R.string.review_good)
                ui.waitFor { runBlocking { source.reviews().event(freeStep.id) }!=null }
                assertNotEquals(freeBefore,sourceSchedules.state(freeStep.cardId))
                ui.click(R.string.review_end);ui.control(app.getString(R.string.daily_free_hint))
                assertEquals("STOPPED",source.reviews().session(freeSession.id)!!.state)
                ui.click(R.string.review_all_cards)
                ui.click(source.reviews().card(n2)!!.question)
                ui.control(app.getString(R.string.daily_planning));ui.screenshot("detail")
                ui.control(app.getString(R.string.proposal_card_origin))
                ui.instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                ui.click(R.string.daily_title)
                val payload=BackupFormat.read(BackupFormat.bytes(BackupRepository(source).snapshot()).inputStream()).payload
                assertEquals(2,payload.formatVersion)
                val expected=payload.cards.associate { it.id to sourceSchedules.state(it.id)!!.state() }
                val events=payload.events
                BackupRepository(target).restore(payload)
                scenario.onActivity { useTarget.value=true;narrow.value=true }
                ui.control(app.getString(R.string.daily_rebuilding))
                assertNull(ui.find(app.getString(R.string.daily_due_count,0)))
                ui.screenshot("loading")
                target.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_daily_ui BEFORE INSERT ON review_schedules BEGIN SELECT RAISE(ABORT,'synthetic'); END")
                targetSchedules.rebuild();ui.control(app.getString(R.string.daily_error));ui.screenshot("error")
                target.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_daily_ui")
                ui.click(R.string.daily_retry)
                ui.waitFor { runBlocking { DailyRepository(target,targetSchedules).snapshot(at,ZoneId.of("Europe/Paris")).counts.pending }==0 }
                for(card in payload.cards) assertEquals(expected[card.id],targetSchedules.state(card.id)!!.state())
                ui.control(app.getString(R.string.daily_due_count,0));ui.screenshot("narrow-ready")
                assertEquals(events.size,target.reviews().statistics(0,Long.MAX_VALUE).first().events)
                assertEquals(0,BackupRepository(target).restore(payload).newObjects)
                for(event in events) assertEquals(event.copy(sequence=target.reviews().event(event.id)!!.sequence),target.reviews().event(event.id))
                for(p in payload.provenance) assertEquals(p,target.proposals().provenance(p.cardId))
                assertTrue(target.captures().operations().isEmpty());assertNull(target.captures().config())
                // Defensive UI gate: READY from memory must not expose partial numbers.
                val snapshot=DailyRepository(target,targetSchedules).snapshot(at,ZoneId.of("Europe/Paris"))
                scenario.onActivity { guard.value=DailyState(CalendarPhase.READY,snapshot.copy(counts=snapshot.counts.copy(pending=1))) }
                ui.control(app.getString(R.string.daily_rebuilding));assertNull(ui.find(app.getString(R.string.daily_due_count,snapshot.counts.due)))
            }
        } finally { app.unregisterActivityLifecycleCallbacks(callbacks);source.close();target.close();app.deleteDatabase(name);app.deleteDatabase(targetName) }
    }
}
