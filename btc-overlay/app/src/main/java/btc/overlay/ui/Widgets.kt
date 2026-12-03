package btc.overlay.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import btc.engine.Signal
import btc.overlay.ui.Theme.dp

/** Round badge with a drawn arrow; glows in the signal colour and pulses on change. */
class SignalBadge(ctx: Context) : View(ctx) {
    var signal: Signal = Signal.NEUTRO
        set(v) { if (field != v) { field = v; pulse() }; invalidate() }
    var color: Int = Theme.IDLE
        set(v) { field = v; invalidate() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(ctx.dp(8f), BlurMaskFilter.Blur.NORMAL) }
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.TEXT; style = Paint.Style.FILL }
    private val path = Path()
    private var scale = 1f

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }   // BlurMaskFilter needs software layer

    private fun pulse() {
        ValueAnimator.ofFloat(1f, 1.18f, 1f).apply {
            duration = 420; addUpdateListener { scale = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = (minOf(width, height) / 2f - context.dp(6f)) * scale
        glow.color = color; glow.alpha = 140; c.drawCircle(cx, cy, r, glow)
        fill.color = color; c.drawCircle(cx, cy, r, fill)
        val a = r * 0.46f
        path.reset()
        when (signal) {
            Signal.COMPRA -> { path.moveTo(cx, cy - a); path.lineTo(cx + a, cy + a * 0.6f); path.lineTo(cx - a, cy + a * 0.6f) }
            Signal.VENDA -> { path.moveTo(cx, cy + a); path.lineTo(cx + a, cy - a * 0.6f); path.lineTo(cx - a, cy - a * 0.6f) }
            Signal.NEUTRO -> { val w = a * 0.9f; path.addRoundRect(RectF(cx - w, cy - a * 0.18f, cx + w, cy + a * 0.18f), a, a, Path.Direction.CW) }
        }
        path.close(); c.drawPath(path, arrow)
    }
}

/** One thin segment per indicator: green = buy vote, red = sell, grey = neutral. Sorted so it reads as a gauge. */
class VoteGauge(ctx: Context) : View(ctx) {
    private var votes = IntArray(0)
    private var threshold = 0.8
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.TEXT; strokeWidth = ctx.dp(1.5f) }
    private val rect = RectF()

    fun set(v: IntArray, th: Double) { votes = v.sortedArrayDescending(); threshold = th; invalidate() }

    override fun onDraw(c: Canvas) {
        val n = votes.size; if (n == 0) return
        val gap = context.dp(1.5f); val w = (width - gap * (n - 1)) / n; val rad = context.dp(1.5f)
        for (i in 0 until n) {
            p.color = when { votes[i] > 0 -> Theme.BUY; votes[i] < 0 -> Theme.SELL; else -> Theme.STROKE }
            val x = i * (w + gap); rect.set(x, 0f, x + w, height.toFloat()); c.drawRoundRect(rect, rad, rad, p)
        }
        // threshold ticks from each side
        val left = (width * threshold).toFloat(); val right = (width * (1 - threshold)).toFloat()
        mark.alpha = 160
        c.drawLine(left, -context.dp(2f), left, height + context.dp(2f), mark)
        c.drawLine(right, -context.dp(2f), right, height + context.dp(2f), mark)
    }
}

/** Ring that empties as the current 1-minute candle approaches its close. */
class CountdownRing(ctx: Context) : View(ctx) {
    var progress = 0f
        set(v) { field = v; invalidate() }
    var color = Theme.MUTED
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(2.5f); color = Theme.STROKE }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(2.5f); strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.TEXT; textAlign = Paint.Align.CENTER; typeface = Theme.MEDIUM; fontFeatureSettings = Theme.TNUM }
    private val r = RectF()
    var label = ""

    override fun onDraw(c: Canvas) {
        val s = arc.strokeWidth; r.set(s, s, width - s, height - s)
        c.drawOval(r, track); arc.color = color; c.drawArc(r, -90f, 360f * progress, false, arc)
        text.textSize = height * 0.34f
        c.drawText(label, width / 2f, height / 2f - (text.descent() + text.ascent()) / 2, text)
    }
}
