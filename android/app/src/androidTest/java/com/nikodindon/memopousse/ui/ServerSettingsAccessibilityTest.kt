package com.nikodindon.memopousse.ui

import android.graphics.Rect
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.MainActivity
import com.nikodindon.memopousse.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real accessibility tree: edits drafts only, never saves credentials or enrolls notes. */
@RunWith(AndroidJUnit4::class)
class ServerSettingsAccessibilityTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
        listOf(node) + (0 until node.childCount).flatMap { index -> node.getChild(index)?.let(::nodes).orEmpty() }
    private fun visibleNodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
        return automation.rootInActiveWindow?.let(::nodes).orEmpty()
    }
    private fun label(id: Int) = instrumentation.targetContext.getString(id)
    private fun find(text: String): AccessibilityNodeInfo? = visibleNodes().firstOrNull {
        it.isVisibleToUser && (it.text?.toString()?.contains(text) == true || it.contentDescription?.toString()?.contains(text) == true)
    }
    private fun awaitNode(text: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            find(text)?.let { return it }
            SystemClock.sleep(100)
        }
        error("Missing UI control: $text")
    }
    private fun scroll(forward: Boolean) {
        val root = checkNotNull(automation.rootInActiveWindow)
        check(root.packageName == instrumentation.targetContext.packageName)
        val bounds = Rect().also(root::getBoundsInScreen)
        val x = bounds.exactCenterX()
        val start = bounds.top + bounds.height() * if (forward) 0.75f else 0.38f
        val end = bounds.top + bounds.height() * if (forward) 0.38f else 0.75f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, start)
        for (step in 1..12) {
            SystemClock.sleep(25)
            send(MotionEvent.ACTION_MOVE, start + (end - start) * step / 12)
        }
        send(MotionEvent.ACTION_UP, end)
        SystemClock.sleep(350)
    }
    private fun seek(text: String): AccessibilityNodeInfo {
        repeat(8) {
            find(text)?.let { return it }
            scroll(true)
        }
        return awaitNode(text)
    }
    private fun click(node: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = node
        while (target != null && !target.isClickable) target = target.parent
        assertNotNull("Control must have a clickable target", target)
        assertTrue(target!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun toggle(text: String): AccessibilityNodeInfo {
        var node = seek(text)
        while (!node.isCheckable) node = checkNotNull(node.parent)
        return node
    }

    @Test fun labelledTogglesAndVisibleValidationResult() {
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.serviceInfo = service
        ActivityScenario.launch(MainActivity::class.java).use {
            click(awaitNode(label(R.string.settings)))
            awaitNode(label(R.string.privacy_title))
            SystemClock.sleep(500)
            seek(label(R.string.sync_enabled))
            scroll(true) // Bring the entire target above the lower viewport edge.
            val switch = toggle(label(R.string.sync_enabled))
            assertTrue("Switch and label must expose one checkable control", switch.isCheckable)
            assertTrue(switch.isClickable)
            val bounds = Rect().also(switch::getBoundsInScreen)
            assertTrue(bounds.height() >= 48 * instrumentation.targetContext.resources.displayMetrics.density)
            val initial = switch.isChecked
            click(switch)
            SystemClock.sleep(200)
            assertEquals(!initial, toggle(label(R.string.sync_enabled)).isChecked)
            click(awaitNode(label(R.string.sync_enabled))) // Restore the unsaved draft.
            val consent = toggle(label(R.string.send_existing))
            assertTrue(consent.isCheckable)
            assertTrue(consent.isClickable)
            assertFalse("Existing-note consent must default off", consent.isChecked)
            click(consent)
            SystemClock.sleep(200)
            assertTrue(toggle(label(R.string.send_existing)).isChecked)
            click(awaitNode(label(R.string.send_existing)))
            // Scroll back to the address field, then use the same semantic action as assistive input.
            repeat(3) {
                scroll(false)
            }
            seek(label(R.string.server_url))
            val field = visibleNodes().first { it.className == "android.widget.EditText" }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "http://example.invalid")
            }))
            click(seek(label(R.string.test_server)))
            val result = awaitNode(label(R.string.sync_url_error))
            assertTrue(result.isVisibleToUser)
            assertEquals(1, result.liveRegion) // Polite announcement for accessibility services.
            val resultBounds = Rect().also(result::getBoundsInScreen)
            val rootBounds = Rect().also { automation.rootInActiveWindow.getBoundsInScreen(it) }
            assertTrue("Validation result must be brought into view", rootBounds.contains(resultBounds))
        }
    }
}
