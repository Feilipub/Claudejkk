package btc.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import btc.engine.Box
import btc.engine.ScreenText
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Reads the MetaTrader window and performs the taps the user authorised. Its XML restricts it to
 * the MetaTrader packages, and [texts] refuses any other window, so it never reads another app.
 * The user enables and disables it by hand in Android's accessibility settings.
 */
class RobotAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { RobotHub.accessibility = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { RobotHub.accessibility = null; return super.onUnbind(intent) }
    override fun onDestroy() { RobotHub.accessibility = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Package of the window in front, or null when it cannot be known. */
    fun foregroundPackage(): String? = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()

    /** Visible texts of the MetaTrader window; null when another app is in front. Password fields are never read. */
    fun texts(): Pair<String, List<ScreenText>>? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val pkg = root.packageName?.toString() ?: return null
        if (pkg !in ALLOWED) return null
        val out = ArrayList<ScreenText>(); val r = Rect(); var visited = 0
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 30 || visited++ > 600 || !n.isVisibleToUser) return
            if (n.isPassword) { out += ScreenText("password", Box(0, 0, 1, 1), fromTree = true); return }      // makes the reader discard the frame
            val t = (n.text ?: n.contentDescription)?.toString()
            if (!t.isNullOrBlank() && t.length <= 80) { n.getBoundsInScreen(r); if (r.width() > 0 && r.height() > 0) out += ScreenText(t, Box(r.left, r.top, r.right, r.bottom), n.isClickable, true) }
            for (k in 0 until n.childCount) walk(runCatching { n.getChild(k) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return pkg to out
    }

    /**
     * One short tap in the middle of [box]. Blocks (never on the main thread) until Android reports the gesture, for at
     * most 3 s: with no report by then it returns true ("sent, result unknown"), so the caller goes on reading the screen.
     */
    fun tap(box: Box): Boolean = gesture(box, 60)

    /**
     * Presses the element that was read at [box] in the current window. It first asks the element itself
     * (accessibility action on the node with exactly those bounds, or its nearest pressable parent), which
     * cannot land on another window; only when the platform exposes no such node does it send a gesture.
     * [strict] (order buttons): a parent is only pressed when it is no wider than 60% of the window, so a big
     * container that merely holds the button is never pressed in its place.
     */
    fun press(box: Box, long: Boolean, strict: Boolean = false): Boolean {
        val node = find(box)
        var n = node; var up = 0; val r = Rect()
        val maxW = if (strict) (runCatching { rootInActiveWindow }.getOrNull()?.let { it.getBoundsInScreen(r); r.width() } ?: 0) * 0.6 else Double.MAX_VALUE
        while (n != null && up < 5) {
            if (strict && n !== node) { n.getBoundsInScreen(r); if (r.width() > maxW) break }
            if (long && n.isLongClickable) return n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            if (!long && n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = runCatching { n?.parent }.getOrNull(); up++
        }
        return gesture(box, if (long) 750 else 60)
    }

    /** Android's BACK, used only to leave a MetaTrader menu the robot itself opened. */
    fun back(): Boolean = foregroundPackage() in ALLOWED && performGlobalAction(GLOBAL_ACTION_BACK)

    private fun find(box: Box): AccessibilityNodeInfo? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        if (root.packageName?.toString() !in ALLOWED) return null
        val r = Rect(); var visited = 0; var hit: AccessibilityNodeInfo? = null
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || hit != null || depth > 30 || visited++ > 600 || !n.isVisibleToUser) return
            n.getBoundsInScreen(r)
            if (r.left == box.l && r.top == box.t && r.right == box.r && r.bottom == box.b && !(n.text ?: n.contentDescription).isNullOrBlank()) { hit = n; return }
            for (k in 0 until n.childCount) walk(runCatching { n.getChild(k) }.getOrNull(), depth + 1)
        }
        walk(root, 0); return hit
    }

    private fun gesture(box: Box, ms: Long): Boolean {
        if (foregroundPackage() !in ALLOWED) return false        // never touch the screen while another app is in front
        val path = Path().apply { moveTo(box.cx.toFloat(), box.cy.toFloat()) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        val latch = CountDownLatch(1); var ok = false
        val sent = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        if (!sent) return false
        // no answer in 3 s is "unknown", not "refused": Android may still perform the tap, so the caller must go on reading the screen for the result
        if (!latch.await(3, TimeUnit.SECONDS)) return true
        return ok
    }

    companion object { val ALLOWED = setOf("net.metaquotes.metatrader5", "net.metaquotes.metatrader4") }
}
