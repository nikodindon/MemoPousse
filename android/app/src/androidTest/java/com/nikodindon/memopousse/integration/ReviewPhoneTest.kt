package com.nikodindon.memopousse.integration

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nikodindon.memopousse.ui.CaptureViewModel
import com.nikodindon.memopousse.ui.MemoPousseApp
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.*
import com.nikodindon.memopousse.data.RawCapture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.UUID

/** Explicitly opted in, uses only a registered synthetic LOCAL_ONLY source. Never clears app data. */
@RunWith(AndroidJUnit4::class)
class ReviewPhoneTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as MemoPousseApplication
    private val automation get() = instrumentation.uiAutomation
    private val prefs get() = app.getSharedPreferences("review-04a-fixtures", Context.MODE_PRIVATE)
    private fun label(id: Int) = app.getString(id)
    private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = listOf(node) +
        (0 until node.childCount).flatMap { node.getChild(it)?.let(::nodes).orEmpty() }
    private fun visible(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
        return automation.rootInActiveWindow?.let(::nodes).orEmpty().filter { it.isVisibleToUser }
    }
    private fun find(text: String): AccessibilityNodeInfo? {
        val nodes = visible()
        return nodes.firstOrNull { it.text?.toString() == text }
            ?: nodes.firstOrNull { it.text?.toString()?.contains(text) == true }
    }
    private fun await(text: String): AccessibilityNodeInfo {
        val end = SystemClock.uptimeMillis() + 10000
        while (SystemClock.uptimeMillis() < end) { find(text)?.let { return it }; SystemClock.sleep(100) }
        error("Missing test control: $text")
    }
    private fun scroll(forward: Boolean) {
        visible().firstOrNull { it.isScrollable }?.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        SystemClock.sleep(250)
    }
    private fun seek(text: String): AccessibilityNodeInfo {
        repeat(12) { find(text)?.let { return it }; scroll(true) }
        repeat(12) { find(text)?.let { return it }; scroll(false) }
        return await(text)
    }
    private fun click(node: AccessibilityNodeInfo) {
        var button: AccessibilityNodeInfo? = node
        while (button != null && !button.isClickable) button = button.parent
        assertNotNull(button); assertTrue(button!!.isEnabled)
        val bounds = android.graphics.Rect().also(button::getBoundsInScreen)
        assertTrue("Touch target must be at least 48dp", bounds.height() >= 48 * app.resources.displayMetrics.density)
        assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(250)
    }
    private fun click(id: Int) = click(seek(label(id)))
    private fun set(id: Int, value: String) {
        val labelNode = seek(label(id))
        val labelBounds = android.graphics.Rect().also(labelNode::getBoundsInScreen)
        val field = visible().filter { it.isEditable }.minBy { node ->
            val bounds = android.graphics.Rect().also(node::getBoundsInScreen)
            kotlin.math.abs(bounds.top - labelBounds.top)
        }
        assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }))
        SystemClock.sleep(200)
    }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun baseline(exclude: String): String {
        val sql = app.database.openHelper.writableDatabase
        val rows = buildString {
            for (table in listOf("captures", "sync_outbox", "sync_config", "audio_drafts")) {
                val query = if (table == "captures") "SELECT * FROM captures WHERE id!=? ORDER BY id" else "SELECT * FROM $table ORDER BY 1"
                val args = if (table == "captures") arrayOf<Any>(exclude) else emptyArray()
                sql.query(query, args).use { c ->
                    while (c.moveToNext()) for (column in 0 until c.columnCount) {
                        val value = c.getString(column).orEmpty(); append(value.length).append(':').append(value)
                    }
                }
            }
            java.io.File(app.filesDir, "audio").listFiles()?.sortedBy { it.name }?.forEach {
                if (it.isFile) append(it.name).append(digest(it.readBytes()))
            }
        }
        return digest(rows.toByteArray(Charsets.UTF_8))
    }
    private suspend fun openCards() {
        click(R.string.review_title)
        await(label(R.string.review_cards))
    }
    @Test fun localCardsOnRegisteredSyntheticSource() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("review_phase")
        assumeTrue("Explicit review_phase required", phase != null)
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = service
        if (phase == "prepare") {
            check(!prefs.contains("source")) { "Preserve the existing test registry before another run" }
            check(app.captures.dao.config()?.enabled != true) { "Refuse an enabled personal server" }
            check(app.reviews.dao.count("").first() == 0) { "Never review preexisting user cards" }
            val id = UUID.randomUUID().toString()
            val original = baseline(id)
            check(prefs.edit().putString("source", id).putString("baseline", original).commit())
            app.captures.dao.insert(RawCapture(id, "[04A TEST] Les poulpes ont trois cœurs. $id", System.currentTimeMillis()))
            return@runBlocking
        }
        val source = checkNotNull(prefs.getString("source", null))
        if (phase == "cleanup") {
            app.captures.delete(source)
            prefs.getString("session", null)?.let { id ->
                app.database.openHelper.writableDatabase.execSQL("DELETE FROM review_sessions WHERE id=?", arrayOf(id))
            }
            assertEquals(prefs.getString("baseline", null), baseline(source))
            assertTrue(prefs.edit().clear().commit())
            return@runBlocking
        }
        val sourceText = checkNotNull(app.captures.dao.find(source)).originalText
        val firstQuestion = "[04A] Combien de cœurs possède un poulpe ?"
        val secondQuestion = "[04A] Quel animal possède trois cœurs ?"
        val firstAnswer = "Trois — réponse synthétique 🌱"
        val secondAnswer = "Un poulpe — réponse synthétique 日本"
        when (phase) {
            "visual" -> ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val fontScale = InstrumentationRegistry.getArguments().getString("review_font_scale")?.toFloat() ?: 1f
                require(fontScale in 1f..1.5f)
                if (fontScale != 1f) scenario.onActivity { activity ->
                    activity.setContent {
                        val density = LocalDensity.current.density
                        val model: CaptureViewModel = viewModel(factory = viewModelFactory {
                            initializer { CaptureViewModel(app.captures, createSavedStateHandle()) }
                        })
                        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                            MemoPousseApp(model, app)
                        }
                    }
                }
                check(app.reviews.dao.candidates(false).all { it.captureId == source })
                fun screenshot(name: String) {
                    val target = java.io.File(app.cacheDir, "review-04a-$name.png")
                    val bitmap = checkNotNull(automation.takeScreenshot())
                    target.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
                openCards()
                screenshot("list")
                click(R.string.review_statistics_title)
                await(label(R.string.review_metric_limit))
                screenshot("statistics")
                click(R.string.review_all_cards)
                click(seek(firstQuestion))
                await(firstAnswer)
                screenshot("detail")
                click(R.string.review_edit)
                val labelNode = seek(label(R.string.review_question))
                val bounds = android.graphics.Rect().also(labelNode::getBoundsInScreen)
                val field = visible().filter { it.isEditable }.minBy {
                    kotlin.math.abs(android.graphics.Rect().also(it::getBoundsInScreen).top - bounds.top)
                }
                val fieldBounds = android.graphics.Rect().also(field::getBoundsInScreen)
                val time = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, fieldBounds.exactCenterX(), fieldBounds.exactCenterY(), 0)
                    try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
                }
                val keyboardDeadline = SystemClock.uptimeMillis() + 5000
                while (automation.windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } && SystemClock.uptimeMillis() < keyboardDeadline) SystemClock.sleep(100)
                assertTrue("Real keyboard must be visible", automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                set(R.string.review_question, firstQuestion)
                seek(label(R.string.save))
                screenshot("editor-keyboard")
                // Hide only this keyboard; no global input-method setting is changed.
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                click(R.string.cancel)
                click(R.string.review_resume)
                await(secondQuestion)
                assertNull(find(secondAnswer))
                screenshot("question")
                click(R.string.review_reveal)
                await(secondAnswer)
                seek(label(R.string.review_good))
                screenshot("answer")
            }
            "exercise" -> ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openCards()
                for ((question, answer) in listOf(firstQuestion to firstAnswer, secondQuestion to secondAnswer)) {
                    click(R.string.review_create)
                    click(seek(sourceText))
                    await(label(R.string.review_editor))
                    set(R.string.review_question, question)
                    set(R.string.review_answer, answer)
                    val save = seek(label(R.string.save))
                    click(save)
                    await(question)
                    click(R.string.review_all_cards)
                }
                assertEquals(2, app.reviews.dao.count("").first())
                click(R.string.review_statistics_title)
                await(label(R.string.review_metric_limit))
                click(R.string.review_all_cards)
                click(R.string.review_start)
                await(firstQuestion)
                assertNull("Answer must be absent from accessibility tree before reveal", find(firstAnswer))
                click(R.string.review_reveal)
                await(firstAnswer)
                scenario.recreate() // Rotation/recreation must preserve reveal without recording a grade.
                await(firstAnswer)
                val button = seek(label(R.string.review_again))
                // Real double activation of the same semantic target; first rating wins.
                var clickable: AccessibilityNodeInfo? = button
                while (clickable != null && !clickable.isClickable) clickable = clickable.parent
                clickable!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                await(secondQuestion)
                assertNull(find(secondAnswer))
                val session = app.reviews.dao.active()!!
                check(prefs.edit().putString("session", session.id).commit())
                assertEquals(1, app.reviews.dao.progress(session.id).first().reviewed)
                assertEquals(sourceText, app.captures.dao.find(source)!!.originalText)
                assertEquals(prefs.getString("baseline", null), baseline(source))
            }
            "resume" -> ActivityScenario.launch(MainActivity::class.java).use {
                openCards()
                click(R.string.review_resume)
                await(secondQuestion)
                assertNull(find(secondAnswer))
                click(R.string.review_reveal)
                await(secondAnswer)
                click(R.string.review_good)
                await(label(R.string.review_summary))
                val session = checkNotNull(prefs.getString("session", null))
                val progress = app.reviews.dao.progress(session).first()
                assertEquals(2, progress.reviewed); assertEquals(1, progress.again); assertEquals(1, progress.good)
                click(R.string.review_done)
                click(seek(firstQuestion))
                click(R.string.review_edit)
                set(R.string.review_question, "$firstQuestion (modifiée)")
                click(R.string.save)
                await("$firstQuestion (modifiée)")
                val first = app.reviews.dao.candidates(false).first { c -> c.question.startsWith(firstQuestion) }
                assertEquals(2L, first.revision)
                assertEquals(1L, app.reviews.dao.history(first.id, 50).first().single().cardRevision)
                seek(label(R.string.review_history))
                repeat(3) { scroll(true) }
                assertNull("No more button for a single historical event", find(label(R.string.review_more)))
                click(R.string.delete)
                await(label(R.string.review_delete_title))
                click(R.string.delete)
                await(label(R.string.review_cards))
                assertEquals(1, app.reviews.dao.count("").first())
                // Source deletion uses the actual capture confirmation, not direct SQL.
                click(seek(secondQuestion))
                click(R.string.review_open_source)
                await(sourceText)
                click(R.string.delete)
                await(label(R.string.delete_help))
                assertTrue(label(R.string.delete_help).contains("cartes") || label(R.string.delete_help).contains("cards"))
                click(R.string.delete)
                val end = SystemClock.uptimeMillis() + 10000
                while (app.captures.dao.find(source) != null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100)
                assertNull(app.captures.dao.find(source))
                assertEquals(0, app.reviews.dao.count("").first())
                assertEquals(0, app.reviews.dao.statistics(0, Long.MAX_VALUE).first().events)
                assertEquals(prefs.getString("baseline", null), baseline(source))
                app.database.openHelper.writableDatabase.execSQL("DELETE FROM review_sessions WHERE id=?", arrayOf(session))
                assertTrue(prefs.edit().clear().commit())
            }
            else -> error("Unknown review phase")
        }
    }
}
