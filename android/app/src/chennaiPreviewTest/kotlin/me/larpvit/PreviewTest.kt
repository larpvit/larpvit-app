package me.larpvit

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class PreviewTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val ui = inst.uiAutomation
    private fun nodes(n: AccessibilityNodeInfo?): Sequence<AccessibilityNodeInfo> = sequence {
        if (n == null) return@sequence
        yield(n)
        for (i in 0 until n.childCount) yieldAll(nodes(n.getChild(i)))
    }
    private fun find(label: String): AccessibilityNodeInfo {
        repeat(90) {
            val node = nodes(ui.rootInActiveWindow).firstOrNull {
                if (label == "editable") it.isEditable
                else (it.text ?: it.contentDescription)?.toString()?.contains(label, true) == true
            }
            if (node != null) return node
            SystemClock.sleep(150)
        }
        error("Missing $label in " + nodes(ui.rootInActiveWindow).map { it.text ?: it.contentDescription }.toList())
    }
    private fun click(label: String) {
        var node = find(label)
        while (!node.isClickable && node.parent != null) node = node.parent
        check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private fun capture(name: String) {
        SystemClock.sleep(1300)
        ctx.openFileOutput("$name.png", 0).use { ui.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun preview() {
        val activity = inst.startActivitySync(Intent(ctx, ChennaiPreviewActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            find("Chennai preview")
            capture("campus")
            if (InstrumentationRegistry.getArguments().getString("checkUpdate") == "yes") {
                click("Check for updates")
                find("Map v3")
                capture("updated")
            }
            click("Chennai ·")
            val field = find("editable")
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"AB2") }
            check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
            find("Academic Block 2")
            capture("search")
            click("Academic Block 2")
            find("Report a correction")
            capture("selected")
            click("Report a correction")
            find("Open report form")
            capture("consent")
            click("Cancel")
            find("Report a correction")
        } finally { inst.runOnMainSync { activity.finish() } }
    }
}
