package com.nikodindon.memopousse.integration

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.nikodindon.memopousse.MemoPousseApplication
import java.io.File

/** Accessibility-tree checks on registered synthetic screens only. No owner UI dump or logs. */
internal class DailyDeviceUi(private val header: String = "05B — corpus synthétique", private val capturePrefix: String = "daily-05b") {
    val instrumentation=InstrumentationRegistry.getInstrumentation()
    val app get()=instrumentation.targetContext.applicationContext as MemoPousseApplication
    private val automation get()=instrumentation.uiAutomation
    private fun nodes(n:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(n)+(0 until n.childCount).flatMap { n.getChild(it)?.let(::nodes).orEmpty() }
    fun visible():List<AccessibilityNodeInfo> { automation.clearCache();return automation.rootInActiveWindow?.takeIf { it.packageName?.toString()==app.packageName }?.let(::nodes).orEmpty().filter { it.isVisibleToUser } }
    fun find(text:String)=visible().firstOrNull { (it.text?.toString()==text || it.contentDescription?.toString()==text || it.hintText?.toString()==text) }
    fun waitFor(condition:()->Boolean) { val end=SystemClock.uptimeMillis()+30000;while(SystemClock.uptimeMillis()<end) { if(condition())return;SystemClock.sleep(100) };error("Synthetic daily UI condition timed out") }
    fun control(text:String):AccessibilityNodeInfo {
        waitFor { find(header)!=null }
        repeat(35) { find(text)?.let { return it };visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);SystemClock.sleep(100) }
        repeat(35) { find(text)?.let { return it };visible().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);SystemClock.sleep(100) }
        error("Missing synthetic daily control: $text")
    }
    fun click(text:String) {
        fun actionable(node:AccessibilityNodeInfo?):AccessibilityNodeInfo? {
            var n=node;while(n!=null&&!n.isClickable)n=n.parent
            return n
        }
        control(text)
        waitFor { actionable(find(text))?.isEnabled==true }
        val n=checkNotNull(actionable(control(text)));check(n.isEnabled)
        check(android.graphics.Rect().also(n::getBoundsInScreen).height()>=48*app.resources.displayMetrics.density)
        check(n.performAction(AccessibilityNodeInfo.ACTION_CLICK));SystemClock.sleep(250)
    }
    fun click(id:Int)=click(app.getString(id))
    fun screenshot(name:String) {
        check(find(header)!=null) // Refuse to capture a normal owner's screen.
        SystemClock.sleep(300)
        val bitmap=checkNotNull(automation.takeScreenshot())
        File(app.cacheDir,"$capturePrefix-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
    }
}
