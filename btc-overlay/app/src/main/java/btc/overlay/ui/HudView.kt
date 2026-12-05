package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SweepGradient
import android.view.View
import btc.overlay.ui.Theme.dp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Animated cockpit header: a radar sweep over a hex grid, two counter-rotating rings, a pulse and a
 * buy × sell arc. Pure decoration around real numbers: [set] receives the side and the vote count, and
 * nothing drawn here is a signal by itself. It only animates while it is on screen.
 */
class HudView(ctx: Context) : View(ctx) {
    private val again = Runnable { invalidate() }; private var sweep: SweepGradient? = null; private var sweepCol = 0; private var sweepX = 0f; private var sweepY = 0f
    override fun onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow() }
    private var dir = 0; private var buy = 0; private var sell = 0; private var title = "AGUARDANDO"; private var sub = ""
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Theme.BOLD; fontFeatureSettings = Theme.TNUM }
    private val hex = Path(); private var t0 = 0L

    fun set(dir: Int, buy: Int, sell: Int, title: String, sub: String) { this.dir = dir; this.buy = buy; this.sell = sell; this.title = title; this.sub = sub; invalidate() }
    private fun color() = if (dir > 0) Theme.BUY else if (dir < 0) Theme.SELL else Theme.ACCENT
    private fun a(c: Int, alpha: Int) = (c and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    override fun onMeasure(ws: Int, hs: Int) { setMeasuredDimension(MeasureSpec.getSize(ws), context.dp(190f).toInt()) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); t0 = System.currentTimeMillis() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2; val r = min(w, h) * 0.44f
        val t = (System.currentTimeMillis() - t0) / 1000f; val col = color(); val d = context.dp(1f)
        // hex grid, drifting slowly
        line.strokeWidth = d * 0.7f; line.color = a(col, 26); val s = context.dp(18f); val dx = s * 1.5f; val dy = s * 0.866f
        var gx = -s + (t * 6f) % dx; var colN = 0
        while (gx < w + s) { var gy = -s + (if (colN % 2 == 0) 0f else dy); while (gy < h + s) { hex.rewind()
            for (k in 0..6) { val an = Math.toRadians(60.0 * k); val x = gx + s * 0.5f * cos(an).toFloat(); val y = gy + s * 0.5f * sin(an).toFloat(); if (k == 0) hex.moveTo(x, y) else hex.lineTo(x, y) }
            c.drawPath(hex, line); gy += dy * 2 }; gx += dx; colN++ }
        // radar sweep
        if (sweep == null || sweepCol != col || sweepX != cx || sweepY != cy) { sweep = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, a(col, 110)), floatArrayOf(0f, 0.72f, 1f)); sweepCol = col; sweepX = cx; sweepY = cy }
        fill.shader = sweep
        c.save(); c.rotate(t * 120f % 360f, cx, cy); c.drawCircle(cx, cy, r, fill); c.restore(); fill.shader = null
        // rings: one dashed turning each way, plus an expanding pulse
        line.color = a(col, 150); line.strokeWidth = d * 1.6f
        for ((k, rr) in floatArrayOf(r, r * 0.74f).withIndex()) { c.save(); c.rotate((if (k == 0) t * 24f else -t * 40f) % 360f, cx, cy)
            var ang = 0f; while (ang < 360f) { c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, ang, if (k == 0) 18f else 34f, false, line); ang += if (k == 0) 30f else 60f }; c.restore() }
        val p = (t % 1.6f) / 1.6f; line.color = a(col, (150 * (1 - p)).toInt()); line.strokeWidth = d * 2f; c.drawCircle(cx, cy, r * (0.5f + 0.6f * p), line)
        // buy × sell arc
        val tot = buy + sell; line.strokeWidth = d * 5f; val rr = r * 0.9f
        if (tot > 0) { val sweep = 300f * buy / tot; line.color = Theme.BUY; c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, 120f, sweep, false, line)
            line.color = Theme.SELL; c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, 120f + sweep, 300f - sweep, false, line) }
        // centre
        fill.color = a(Theme.BG, 215); c.drawCircle(cx, cy, r * 0.6f, fill)
        txt.color = col; txt.textSize = context.dp(21f); c.drawText(title, cx, cy + context.dp(2f), txt)
        txt.color = Theme.TEXT; txt.textSize = context.dp(12f); c.drawText(sub, cx, cy + context.dp(22f), txt)
        removeCallbacks(again); if (isShown) postDelayed(again, 50)          // 20 frames a second, one chain
    }
}

/** Countdown bar with a travelling highlight. [frac] is the share of the time still left (0..1); negative hides the fill. */
class PulseBar(ctx: Context) : View(ctx) {
    private val again = Runnable { invalidate() }
    override fun onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow() }
    var frac = -1f; var color = Theme.ACCENT
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    // asks for no width of its own: in a wrap-content strip the text decides the width and the bar is stretched to it
    override fun onMeasure(ws: Int, hs: Int) { setMeasuredDimension(if (MeasureSpec.getMode(ws) == MeasureSpec.EXACTLY) MeasureSpec.getSize(ws) else 0, context.dp(4f).toInt()) }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); p.color = Theme.STROKE; c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        if (frac < 0f) return
        val fw = w * frac.coerceIn(0f, 1f); p.color = color; c.drawRoundRect(0f, 0f, fw, h, h / 2, h / 2, p)
        val x = (System.currentTimeMillis() % 1200L) / 1200f * fw; p.color = 0x99FFFFFF.toInt(); c.drawRoundRect((x - h * 3).coerceAtLeast(0f), 0f, x.coerceAtMost(fw), h, h / 2, h / 2, p)
        removeCallbacks(again); if (isShown) postDelayed(again, 100)
    }
}
