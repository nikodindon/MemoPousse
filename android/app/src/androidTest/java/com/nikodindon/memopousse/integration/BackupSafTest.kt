package com.nikodindon.memopousse.integration

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.flow.first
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
    private fun screenshot(name: String) {
        SystemClock.sleep(600) // Let the system document-picker transition finish before visual inspection.
        val shot = checkNotNull(automation.takeScreenshot())
        java.io.File(app.cacheDir, "backup-saf-$name.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }
    private fun find(text: String) = visible().firstOrNull { it.text?.toString() == text }
    private fun waitFor(condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 20000
        while (SystemClock.uptimeMillis() < end) { if (condition()) return; SystemClock.sleep(100) }
        val shot = automation.takeScreenshot()
        if (shot != null) {
            java.io.File(app.cacheDir, "backup-saf-diagnostic.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            shot.recycle()
        }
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
                            Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { BackupScreen(vm, {}) }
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
        var persistedGrant = false
        var primaryFailure: Throwable? = null
        try {
            val capture = UUID.randomUUID().toString(); val card = UUID.randomUUID().toString()
            source.captures().insert(RawCapture(capture, "[04B1 SAF] Les poulpes ont trois cœurs. 日本 🌱", 1000))
            source.reviews().insertCard(ReviewCard(card, capture, "Combien de cœurs ?", "Trois 🌱", 1000, 1000))
            val other = UUID.randomUUID().toString()
            source.reviews().insertCard(ReviewCard(other, capture, "Quel animal ?", "Un poulpe", 1000, 1000))
            val complete = ReviewSession(UUID.randomUUID().toString(), 1000, "COMPLETE", 2000)
            source.reviews().insertSession(complete)
            for ((index, cardId) in listOf(card, other).withIndex()) {
                val c = source.reviews().card(cardId)!!
                val step = ReviewStep(UUID.randomUUID().toString(), complete.id, cardId, index, 1, true, "GRADED")
                source.reviews().insertSteps(listOf(step))
                source.reviews().insertEvent(ReviewEvent(step.id, cardId, complete.id, 1, 1500, index + 1L, if (index == 0) 2 else 4, c.question, c.answer))
            }
            val stopped = ReviewSession(UUID.randomUUID().toString(), 3000, "STOPPED", 4000)
            source.reviews().insertSession(stopped)
            source.reviews().insertSteps(listOf(ReviewStep(UUID.randomUUID().toString(), stopped.id, card, 0, 1, true)))
            val expected = BackupRepository(source).snapshot()
            val total = expected.counts.total
            assertEquals(10, total)
            app.registerActivityLifecycleCallbacks(callbacks)
            val name = "memopousse-04b1-saf-$token.json"
            ActivityScenario.launch(MainActivity::class.java).use {
                click(R.string.backup_prepare)
                waitFor { model.get()?.state?.value?.let { !it.busy && it.counts != null } == true }
                screenshot("light-preview-130")
                click(R.string.backup_export)
                waitFor { visible().any { n -> n.isEditable } }
                val field = visible().first { n -> n.isEditable }
                click(field, false)
                waitFor { automation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
                click(field, false)
                waitFor { automation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
                check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name)
                }))
                val save = visible().firstOrNull { n -> n.text?.toString()?.lowercase() in setOf("enregistrer", "save") }
                    ?: error("Save control absent from local document picker")
                click(save, false)
                waitFor { model.get().state.value.result == "EXPORTED" }
                uri = android.net.Uri.parse(model.get().state.value.documentUri)
                app.contentResolver.takePersistableUriPermission(uri!!, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                persistedGrant = true
                val archive = app.contentResolver.openInputStream(uri!!)!!.use(BackupFormat::read)
                assertEquals(1, archive.payload.captures.size); assertEquals(2, archive.payload.cards.size)
                assertEquals(2, archive.payload.events.size)
                assertEquals("", model.get().state.value.error)
                control(app.getString(R.string.backup_exported)); screenshot("exported-130")
            }
            selectedDb.set(target); dark = true
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                click(R.string.backup_open)
                waitFor { visible().any { it.packageName?.toString()?.contains("documentsui") == true } }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                waitFor { model.get().state.value.result == "CANCELLED" }
                assertEquals(0, BackupRepository(target).snapshot().counts.total)
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                assertEquals(total, model.get().state.value.preview!!.newObjects)
                screenshot("dark-preview-130")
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
                screenshot("confirmation-130")
                click(R.string.cancel)
                assertEquals(0, BackupRepository(target).snapshot().counts.total)
                click(R.string.backup_restore)
                click(R.string.backup_restore)
                waitFor { model.get().state.value.result == "RESTORED" }
                assertEquals(total, model.get().state.value.applied!!.newObjects)
                screenshot("restored-130")
                scenario.recreate()
                waitFor { model.get().state.value.result == "RESTORED" }
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                assertEquals(0, model.get().state.value.preview!!.newObjects)
                click(R.string.backup_restore); click(R.string.backup_restore)
                waitFor { model.get().state.value.result == "RESTORED" }
                assertEquals(0, model.get().state.value.applied!!.newObjects)
                assertEquals(BackupFormat.payloadHash(expected), BackupFormat.payloadHash(BackupRepository(target).snapshot()))
                assertEquals(source.reviews().statistics(0, Long.MAX_VALUE).first(), target.reviews().statistics(0, Long.MAX_VALUE).first())
                val originalHash = BackupFormat.payloadHash(BackupRepository(target).snapshot())
                app.contentResolver.openOutputStream(uri!!, "wt")!!.use { it.write("{invalid".toByteArray()) }
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.error == "INVALID" }
                control(app.getString(R.string.backup_invalid)); screenshot("invalid-130")
                assertEquals(originalHash, BackupFormat.payloadHash(BackupRepository(target).snapshot()))
                app.contentResolver.openOutputStream(uri!!, "wt")!!.use { BackupFormat.write(expected, 1000, it) }
                ReviewRepository(target).edit(card, 1, "Question corrigée localement ?", "Trois 🌱")
                val localHash = BackupFormat.payloadHash(BackupRepository(target).snapshot())
                click(R.string.backup_open); pickerFile(name)
                waitFor { model.get().state.value.preview != null }
                assertTrue(model.get().state.value.preview!!.conflicts > 0)
                control(app.getString(R.string.backup_conflict)); screenshot("conflict-130")
                instrumentation.runOnMainSync { model.get().confirm() }
                assertEquals(localHash, BackupFormat.payloadHash(BackupRepository(target).snapshot()))
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                waitFor { model.get().state.value.result == "CANCELLED" }
                assertEquals(localHash, BackupFormat.payloadHash(BackupRepository(target).snapshot()))
            }
            // Reopen the restored database, then use the actual quiz screen on these synthetic cards.
            val history = BackupRepository(target).snapshot().events
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent {
                    val quiz: ReviewViewModel = viewModel(key = "restored-quiz", factory = viewModelFactory {
                        initializer { ReviewViewModel(ReviewRepository(target), androidx.lifecycle.SavedStateHandle()) }
                    })
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                        MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                            ReviewArea(quiz, listOf(RawCapture(capture, expected.captures.single().originalText, 1000)), {})
                        } }
                    }
                } }
                click(R.string.review_start)
                waitFor { runBlocking { target.reviews().active() } != null }
                val step = target.reviews().next(target.reviews().active()!!.id)!!
                val answer = target.reviews().card(step.cardId)!!.answer
                assertNull(find(answer))
                screenshot("restored-quiz-question-130")
                click(R.string.review_reveal); waitFor { find(answer) != null }
                screenshot("restored-quiz-answer-130")
                click(R.string.review_good)
                waitFor { runBlocking { BackupRepository(target).snapshot().events.size } == history.size + 1 }
                assertTrue(BackupRepository(target).snapshot().events.containsAll(history))
                click(R.string.review_end)
            }
            val reopened = Room.databaseBuilder(app, CaptureDatabase::class.java, targetName).build()
            try {
                assertEquals(2, BackupRepository(reopened).snapshot().cards.size)
                assertEquals(3, BackupRepository(reopened).snapshot().events.size)
            } finally { reopened.close() }
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
            uri?.let {
                try { android.provider.DocumentsContract.deleteDocument(app.contentResolver, it) }
                finally { runCatching { app.contentResolver.releasePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
            }
            source.close(); target.close(); app.deleteDatabase(sourceName); app.deleteDatabase(targetName)
            scope.coroutineContext[Job]?.children?.toList()?.forEach { it.join() }; scope.cancel()
        }
    }
}
