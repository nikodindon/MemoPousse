package com.nikodindon.memopousse.integration

import android.app.*
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.*
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.reminders.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReminderPhoneTest {
    @Test fun isolatedPreferencesSurviveRecreationWithoutNotifications()=runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminder_phone")=="true")
        val ui=DailyDeviceUi("06A — préférences synthétiques","reminder-06a")
        val app=ui.app;val directory=File(app.noBackupFilesDir,"reminder-phone-${UUID.randomUUID()}").also { it.mkdirs() }
        val file=File(directory,"preferences");val store=ReminderStore(file)
        val dark=mutableStateOf(false);val back=mutableStateOf(false)
        val manager=app.getSystemService(NotificationManager::class.java)
        val beforeNotifications=manager.activeNotifications.map { it.key }.toSet()
        val callbacks=object:Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity:Activity) {
                if(activity is MainActivity) {
                    activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    activity.setContent {
                        val model:ReminderViewModel=viewModel(key="reminder-fixture-${directory.name}",factory=viewModelFactory { initializer { ReminderViewModel(store) { Instant.parse("2026-11-23T18:00:00Z") } } })
                        check(model.store === store) { "Isolated reminder preferences required" }
                        val density=LocalDensity.current
                        val colors=if(dark.value)darkColorScheme() else lightColorScheme()
                        MaterialTheme(colorScheme=colors) { CompositionLocalProvider(LocalDensity provides Density(density.density,1.3f)) {
                            Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                                Text("06A — préférences synthétiques")
                                BackHandler { back.value=true }
                                if(back.value) Text("06A — retour vérifié")
                                else ReminderScreen(model,{back.value=true},Modifier.weight(1f))
                            } }
                        } }
                    }
                }
            }
            override fun onActivityCreated(a:Activity,b:Bundle?){}
            override fun onActivityStarted(a:Activity){}
            override fun onActivityPaused(a:Activity){}
            override fun onActivityStopped(a:Activity){a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
            override fun onActivityDestroyed(a:Activity){}
        }
        fun prefs()=(store.state.value as? ReminderStorageState.Ready)?.preferences
        fun edit(label:Int,value:String) {
            var node:AccessibilityNodeInfo?=ui.control(app.getString(label))
            while(node!=null&&!node.isEditable)node=node.parent
            checkNotNull(node)
            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value) }))
        }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                ui.waitFor { prefs()!=null };assertFalse(prefs()!!.enabled)
                ui.control(app.getString(R.string.reminder_preview));ui.screenshot("light-130")
                ui.click(R.string.reminder_enabled);ui.waitFor { prefs()?.enabled==true }
                scenario.recreate();ui.control(app.getString(R.string.reminder_enabled));assertTrue(prefs()!!.enabled)
                edit(R.string.reminder_time,"18:30");ui.click(R.string.reminder_save_times)
                ui.waitFor { prefs()?.preferredTime==LocalTime.of(18,30) }
                edit(R.string.reminder_time,"23:00");ui.click(R.string.reminder_save_times)
                ui.control(app.getString(R.string.reminder_invalid));assertEquals(LocalTime.of(18,30),prefs()!!.preferredTime)
                edit(R.string.reminder_time,"18:30");ui.click(R.string.reminder_save_times)
                ui.click(R.string.reminder_snooze);ui.waitFor { prefs()?.snoozeUntil==Instant.parse("2026-11-24T18:00:00Z") }
                ui.click(R.string.reminder_resume);ui.waitFor { prefs()?.snoozeUntil==null }
                ui.click(R.string.reminder_vacation);ui.waitFor { prefs()?.vacationEnabled==true }
                edit(R.string.reminder_vacation_from,"2026-12-01");edit(R.string.reminder_vacation_through,"2026-12-07")
                ui.click(R.string.reminder_save_vacation);ui.waitFor { prefs()?.vacationThrough==LocalDate.parse("2026-12-07") }
                ui.click(R.string.reminder_vacation);ui.waitFor { prefs()?.vacationEnabled==false }
                scenario.onActivity { dark.value=true };ui.control(app.getString(R.string.reminder_enabled));ui.screenshot("dark-130")
                ui.click(R.string.reminder_enabled);ui.waitFor { prefs()?.enabled==false }
                scenario.recreate();ui.control(app.getString(R.string.reminder_enabled));assertFalse(prefs()!!.enabled)
                ui.click(R.string.back);ui.waitFor { ui.find("06A — retour vérifié")!=null }
            }
            val reopened=ReminderStore(file);reopened.load()
            assertFalse((reopened.state.value as ReminderStorageState.Ready).preferences.enabled)
            assertEquals(beforeNotifications,manager.activeNotifications.map { it.key }.toSet())
        }finally { app.unregisterActivityLifecycleCallbacks(callbacks);directory.deleteRecursively() }
    }
}
