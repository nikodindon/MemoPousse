package com.nikodindon.memopousse.integration

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.*
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import com.nikodindon.memopousse.review.scheduling.*
import com.nikodindon.memopousse.backup.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FsrsPhoneTest {
    @Test fun realQuizUsesAtomicSchedulerAndIsolatedRestore()=runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fsrs_phone")=="true")
        val ins=InstrumentationRegistry.getInstrumentation();val app=ins.targetContext.applicationContext as MemoPousseApplication
        val name="fsrs-phone-${UUID.randomUUID()}";val targetName="$name-target"
        val db=Room.databaseBuilder(app,CaptureDatabase::class.java,name).build()
        val target=Room.databaseBuilder(app,CaptureDatabase::class.java,targetName).build()
        fun nodes(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
        fun visible():List<AccessibilityNodeInfo> { ins.uiAutomation.clearCache();return ins.uiAutomation.rootInActiveWindow?.let(::nodes).orEmpty().filter { it.isVisibleToUser } }
        fun waitFor(condition:()->Boolean) { val end=SystemClock.uptimeMillis()+20000;while(SystemClock.uptimeMillis()<end) { if(condition())return;SystemClock.sleep(100) };error("Synthetic FSRS condition timed out") }
        fun click(label:Int) {
            val text=app.getString(label)
            repeat(50) {
                var node=visible().firstOrNull { it.text?.toString()==text }
                while(node!=null&&!node.isClickable)node=node.parent
                if(node?.isEnabled==true) { check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK));return }
                visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(150)
            };error("Missing synthetic quiz action")
        }
        val source=UUID.randomUUID().toString();var time=1767225600000L
        try {
            db.captures().insert(RawCapture(source,"Fixture FSRS : les poulpes ont trois cœurs.",time))
            val repo=ReviewRepository(db){time};val card=repo.create(UUID.randomUUID().toString(),source,"Combien de cœurs ?","Trois, réponse synthétique.")
            val model=ReviewViewModel(repo,SavedStateHandle())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.setContent { MaterialTheme { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { ReviewArea(model,listOf(RawCapture(source,"Source synthétique",time)),{}) } } } }
                click(R.string.review_start)
                waitFor { visible().any { it.text?.toString()=="Combien de cœurs ?" } }
                assertFalse(visible().any { it.text?.toString()=="Trois, réponse synthétique." })
                click(R.string.review_reveal);waitFor { visible().any { it.text?.toString()=="Trois, réponse synthétique." } }
                click(R.string.review_good)
                waitFor { runBlocking { db.reviews().history(card,10).first().size }==1 }
                val event=db.reviews().history(card,10).first().single()
                assertEquals("LEARNING",ScheduleRepository(db).state(card)!!.phase)
                assertEquals(time+600000,ScheduleRepository(db).state(card)!!.due)
                for ((index,rating) in listOf(4,1).withIndex()) {
                    time+=86400000L
                    click(R.string.review_all_cards);click(R.string.review_start)
                    waitFor { visible().any { it.text?.toString()=="Combien de cœurs ?" } }
                    assertFalse(visible().any { it.text?.toString()=="Trois, réponse synthétique." })
                    click(R.string.review_reveal);click(ratingLabel(rating))
                    waitFor { runBlocking { db.reviews().history(card,10).first().size }==index+2 }
                }
                val schedule=ScheduleRepository(db).state(card)!!
                assertEquals("RELEARNING",schedule.phase)
                repo.grade(event.id,1);assertEquals(schedule,ScheduleRepository(db).state(card))
                // Recreate Activity: neither a reveal nor recreation records another evaluation.
                scenario.recreate();assertEquals(3,db.reviews().history(card,10).first().size)
                val archive=BackupFormat.read(BackupFormat.bytes(BackupRepository(db).snapshot()).inputStream())
                BackupRepository(target).restore(archive.payload);val s=ScheduleRepository(target);s.rebuild()
                assertEquals(schedule.state(),s.state(card)!!.state());assertEquals(0,BackupRepository(target).restore(archive.payload).newObjects)
                assertTrue(target.captures().operations().isEmpty())
            }
            db.close()
            val reopened=Room.databaseBuilder(app,CaptureDatabase::class.java,name).build()
            try { assertEquals("RELEARNING",ScheduleRepository(reopened).state(card)!!.phase);assertEquals(3,reopened.reviews().history(card,10).first().size) } finally { reopened.close() }
        } finally { if(db.isOpen)db.close();target.close();app.deleteDatabase(name);app.deleteDatabase(targetName) }
    }
}
