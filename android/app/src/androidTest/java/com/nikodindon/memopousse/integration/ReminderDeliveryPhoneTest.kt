package com.nikodindon.memopousse.integration

import android.app.*
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.room.Room
import androidx.test.core.app.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.MainActivity
import com.nikodindon.memopousse.MemoPousseApplication
import com.nikodindon.memopousse.data.CaptureDatabase
import com.nikodindon.memopousse.domain.reminders.ReminderPermission
import com.nikodindon.memopousse.reminders.*
import com.nikodindon.memopousse.review.daily.DailyRepository
import com.nikodindon.memopousse.review.scheduling.ScheduleRepository
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReminderDeliveryPhoneTest {
    @Test fun isolatedRealConsentControlsWithFakeEffects()=runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminder_delivery_phone")=="true")
        val app=ApplicationProvider.getApplicationContext<MemoPousseApplication>()
        val dir=File(app.noBackupFilesDir,"reminder-delivery-ui-${UUID.randomUUID()}").also { it.mkdirs() }
        val store=ReminderStore(File(dir,"preferences"))
        val db=Room.inMemoryDatabaseBuilder(app,CaptureDatabase::class.java).build()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        val fake=object:ReminderEffects {
            override fun permission()=ReminderPermission.DENIED
            override fun prepareChannel() {}
            override suspend fun schedule(at:Instant,generation:Long,configuration:String,successor:Boolean) { error("Permission denied must not schedule") }
            override fun cancelWork() {}
            override fun cancelNotification() {}
            override fun publish():Boolean { error("No real or fake delivery required in UI") }
        }
        val runtime=ReminderRuntime(store,DailyRepository(db,ScheduleRepository(db)),fake,scope)
        runtime.reconcile()
        val dark=mutableStateOf(false)
        val header="06B — consentement synthétique"
        val ui=DailyDeviceUi(header,"reminder-06b")
        val manager=app.getSystemService(NotificationManager::class.java)
        val before=manager.activeNotifications.map { it.key }.toSet()
        val permissionBefore=app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
        val callbacks=object:Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity:Activity) {
                if(activity is MainActivity) {
                    activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.setContent {
                        check(runtime.store === store)
                        check(db !== app.database)
                        val density=LocalDensity.current
                        MaterialTheme(colorScheme=if(dark.value) darkColorScheme() else lightColorScheme()) {
                            CompositionLocalProvider(LocalDensity provides Density(density.density,1.3f)) {
                                Surface(Modifier.fillMaxSize()) {
                                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                                        Text(header)
                                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { ReminderDeliveryControls(runtime) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            override fun onActivityCreated(a:Activity,b:Bundle?){}
            override fun onActivityStarted(a:Activity){}
            override fun onActivityPaused(a:Activity){}
            override fun onActivityStopped(a:Activity){ a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
            override fun onActivityDestroyed(a:Activity){}
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.control(app.getString(R.string.reminder_delivery_enable));assertFalse(runtime.state.value.enabled)
                ui.click(R.string.reminder_delivery_enable);ui.waitFor { runtime.state.value.enabled }
                assertTrue(db.reminders().activation()!!.enabled)
                scenario.recreate();ui.control(app.getString(R.string.reminder_delivery_disable));assertTrue(runtime.state.value.enabled)
                ui.instrumentation.runOnMainSync { dark.value=true }
                ui.control(app.getString(R.string.reminder_delivery_disable))
                ui.click(R.string.reminder_delivery_disable)
                ui.waitFor { runBlocking { db.reminders().activation()?.enabled == false } }
                scenario.recreate();ui.control(app.getString(R.string.reminder_delivery_enable));assertFalse(runtime.state.value.enabled)
                val reopened=ReminderStore(File(dir,"preferences"));reopened.load()
                assertFalse((reopened.state.value as ReminderStorageState.Ready).preferences.enabled)
                assertEquals(permissionBefore,app.checkSelfPermission("android.permission.POST_NOTIFICATIONS"))
                assertEquals(before,manager.activeNotifications.map { it.key }.toSet())
            }
        } finally { app.unregisterActivityLifecycleCallbacks(callbacks);scope.cancel();db.close();dir.deleteRecursively() }
    }
}
