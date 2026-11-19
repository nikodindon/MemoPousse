package com.nikodindon.memopousse.integration

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.*
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.backup.*
import com.nikodindon.memopousse.data.*
import com.nikodindon.memopousse.review.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicReference

/** Real document picker, real production screen, synthetic databases only. Explicit physical opt-in. */
@RunWith(AndroidJUnit4::class)
class BackupSafTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as MemoPousseApplication
    private val automation get() = instrumentation.uiAutomation
    private fun nodes(n: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = listOf(n) +
        (0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
    private fun visible(): List<AccessibilityNodeInfo> {
        automation.clearCache()
        return automation.rootInActiveWindow?.let(::nodes).orEmpty().filter { it.isVisibleToUser }
    }
    private fun find(text: String) = visible().firstOrNull { it.text?.toString() == text }
    private fun waitFor(condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 20000
        while (SystemClock.uptimeMillis() < end) { if (condition()) return; SystemClock.sleep(100) }
        error("Synthetic SAF condition not reached")
    }
    private fun control(text: String): AccessibilityNodeInfo {
        repeat(18) {
            find(text)?.let { return it }
            visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            SystemClock.sleep(200)
        }
        repeat(18) {
            find(text)?.let { return it }
            visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            SystemClock.sleep(200)
        }
        error("Missing synthetic SAF control: $text")
    }
    private fun click(n: AccessibilityNodeInfo, appButton: Boolean = true) {
        var button: AccessibilityNodeInfo? = n
        while (button != null && !button.isClickable) button = button.parent
        checkNotNull(button); check(button.isEnabled)
        if (appButton) {
            val r = android.graphics.Rect().also(button::getBoundsInScreen)
            check(r.height() >= 48 * app.resources.displayMetrics.density)
        }
        check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK)); SystemClock.sleep(300)
    }
    private fun click(id: Int) = click(control(app.getString(id)))
    private fun pickerFile(name: String) {
        waitFor { visible().any { it.packageName?.toString()?.contains("documentsui") == true } }
        click(control(name), false)
    }
    @Test fun realSafRoundTripOnIsolatedDatabases() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("backup_saf") == "true")
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = service
        val token = UUID.randomUUID().toString()
        val sourceName = "backup-saf-$token-source.db"; val targetName = "backup-saf-$token-target.db"
        val source = Room.databaseBuilder(app, CaptureDatabase::class.java, sourceName).build()
        val target = Room.databaseBuilder(app, CaptureDatabase::class.java, targetName).build()
        val selectedDb = AtomicReference(source)
        val model = AtomicReference<BackupViewModel>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val seen = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
        var dark = false
        val callbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity !is MainActivity || !seen.add(activity)) return
                activity.setContent {
                    val vm: BackupViewModel = viewModel(key = "synthetic-saf", factory = viewModelFactory {
                        initializer { BackupViewModel(BackupRepository(selectedDb.get()), app.cacheDir) { file -> scope.launch { file.delete() }; Unit } }
                    })
                    model.set(vm)
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                            Surface(Modifier.fillMaxSize()) { BackupScreen(vm, {}) }
                        }
                    }
                }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        }
        var uri: android.net.Uri? = null
        try {
            val capture = UUID.randomUUID().toString(); val card = UUID.randomUUID().toString()
            source.captures().insert(RawCapture(capture, "[04B1 SAF] Les poulpes ont trois cœurs. 日本 🌱", 1000))
            source.reviews().insertCard(ReviewCard(card, capture, "Combien de cœurs ?", "Trois 🌱", 1000, 1000))
            app.registerActivityLifecycleCallbacks(callbacks)
            val name = "memopousse-04b1-saf-$token.json"
            ActivityScenario.launch(MainActivity::class.java).use {
                click(R.string.backup_prepare)
                waitFor { model.get()?.state?.value?.let { !it.busy && it.counts != null } == true }
                click(R.string.backup_export)
                waitFor { visible().any { n -> n.isEditable } }
                val field = visible().first { n -> n.isEditable }
                check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name)
                }))
                val save = visible().firstOrNull { n -> n.text?.toString()?.lowercase() in setOf("enregistrer", "save") }
                    ?: error("Save control absent from local document picker")
                click(save, false)
                waitFor { model.get().state.value.result == "EXPORTED" }
                uri = android.net.Uri.parse(model.get().state.value.documentUri)
                val archive = app.contentResolver.openInputStream(uri!!)!!.use(BackupFormat::read)
                assertEquals(1, archive.payload.captures.size); assertEquals(1, archive.payload.cards.size)
                assertEquals("", model.get().state.value.error)
            }
            selectedDb.set(target); dark = true
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                assertEquals(2, model.get().state.value.preview!!.newObjects)
                assertEquals(0, BackupRepository(target).snapshot().counts.total)
                click(R.string.cancel)
                assertEquals(0, BackupRepository(target).snapshot().counts.total)
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                scenario.recreate()
                waitFor { model.get().state.value.preview != null }
                assertEquals(0, BackupRepository(target).snapshot().counts.total)
                click(R.string.backup_restore)
                waitFor { find(app.getString(R.string.backup_confirm_title)) != null }
                click(R.string.backup_restore)
                waitFor { model.get().state.value.result == "RESTORED" }
                assertEquals(2, model.get().state.value.applied!!.newObjects)
                scenario.recreate()
                waitFor { model.get().state.value.result == "RESTORED" }
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                assertEquals(0, model.get().state.value.preview!!.newObjects)
                click(R.string.backup_restore); click(R.string.backup_restore)
                waitFor { model.get().state.value.result == "RESTORED" }
                assertEquals(0, model.get().state.value.applied!!.newObjects)
            }
            assertEquals(BackupFormat.payloadHash(BackupRepository(source).snapshot()), BackupFormat.payloadHash(BackupRepository(target).snapshot()))
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
            uri?.let { android.provider.DocumentsContract.deleteDocument(app.contentResolver, it) }
            source.close(); target.close(); app.deleteDatabase(sourceName); app.deleteDatabase(targetName)
            scope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() }; scope.cancel()
        }
    }
}
