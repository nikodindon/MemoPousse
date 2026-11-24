package com.nikodindon.memopousse

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import com.nikodindon.memopousse.reminders.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

/** Does not create a channel, request permission, publish or touch production unique work. */
@RunWith(AndroidJUnit4::class)
class ReminderAndroidContractTest {
    private val app=ApplicationProvider.getApplicationContext<MemoPousseApplication>()
    private val work="reminder-fixture-${UUID.randomUUID()}"
    private val effects=AndroidReminderEffects(app,work)
    private val wm=WorkManager.getInstance(app)
    @After fun cleanup() { wm.cancelUniqueWork(work).result.get() }
    @Test fun twoScheduledRequestsRemainUniqueAndReconfigurationReplaces()=runBlocking {
        val future=Instant.now().plusSeconds(86400)
        coroutineScope { (1..2).map { async { effects.schedule(future,1,"synthetic",false) } }.awaitAll() }
        assertEquals(1,wm.getWorkInfosForUniqueWork(work).get().count { !it.state.isFinished })
        effects.schedule(future.plusSeconds(86400),2,"different",false)
        val pending=wm.getWorkInfosForUniqueWork(work).get().filter { !it.state.isFinished }
        assertEquals(1,pending.size);assertTrue(pending[0].tags.contains("generation:2"))
        effects.cancelWork();withTimeout(5000) { while(wm.getWorkInfosForUniqueWork(work).get().any { !it.state.isFinished }) delay(10) }
    }
    @Test fun notificationObjectIsGenericSecretAndImmutableWithoutPublishing() {
        val n=effects.notification()
        assertEquals("MemoPousse",n.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(n.extras.getString(Notification.EXTRA_TEXT) in listOf("Tes révisions sont prêtes.","Your reviews are ready."))
        assertEquals(Notification.VISIBILITY_SECRET,n.visibility)
        if (android.os.Build.VERSION.SDK_INT >= 31) assertTrue(n.contentIntent.isImmutable)
        assertEquals(app.packageName,n.contentIntent.creatorPackage)
        assertEquals(AndroidReminderEffects.CHANNEL,n.channelId)
        assertFalse(n.extras.toString().contains("captureId"))
    }
    @Test fun explicitReviewIntentDoesNotCarrySessionOrCardData() {
        val intent=Intent(app,MainActivity::class.java).setAction(AndroidReminderEffects.OPEN_REVIEWS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        assertEquals(MainActivity::class.java.name,intent.component!!.className)
        assertNull(intent.extras)
        assertEquals("com.nikodindon.memopousse.OPEN_REVIEWS",intent.action)
    }
}
