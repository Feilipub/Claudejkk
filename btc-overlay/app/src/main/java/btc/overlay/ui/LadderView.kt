package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View
import btc.engine.Crypto
import btc.overlay.ui.Theme.dp

/**
 * Price ladder of the swing plan: real resistance and support levels, entry, stop and target on one
 * vertical scale, with the current price pulsing and an arrow running toward the target. Every line is
 * a number computed from the candles; the arrow shows the team's side, not a forecast.
 */
class LadderView(ctx: Context) : View(ctx) {
    private var price = Double.NaN; private var stop = Double.NaN; private var target = Double.NaN; private var dir = 0
    private var ups: List<Double> = emptyList(); private var downs: List<Double> = emptyList()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.MEDIUM; fontFeatureSettings = Theme.TNUM }
    private val dash = DashPathEffect(floatArrayOf(context.dp(4f), context.dp(4f)), 0f)

    private val again = Runnable { invalidate() }
    override fun onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow() }
    fun set(price: Double, stop: Double, target: Double, dir: Int, ups: List<Double>, downs: List<Double>) {
        this.price = price; this.stop = stop; this.target = target; this.dir = dir; this.ups = ups; this.downs = downs; invalidate() }
    override fun onMeasure(ws: Int, hs: Int) { setMeasuredDimension(MeasureSpec.getSize(ws), context.dp(230f).toInt()) }

    override fun onDraw(c: Canvas) {
        if (price.isNaN()) return
        val all = (ups + downs + listOf(price, stop, target)).filter { !it.isNaN() }; val hi = all.max(); val lo = all.min(); if (hi <= lo) return
        val d = context.dp(1f); val top = d * 14; val bot = height - d * 14; val x0 = d * 8; val x1 = width - d * 96
        fun y(v: Double) = (bot - (v - lo) / (hi - lo) * (bot - top)).toFloat()
        fun row(v: Double, label: String, col: Int, bold: Boolean, dashed: Boolean) { if (v.isNaN()) return
            line.color = col; line.strokeWidth = d * (if (bold) 2f else 1f); line.pathEffect = if (dashed) dash else null; c.drawLine(x0, y(v), x1, y(v), line); line.pathEffect = null
            txt.color = col; txt.textSize = d * (if (bold) 12f else 10.5f); c.drawText(label + " " + Crypto.fmt(v), x1 + d * 6, y(v) + d * 4, txt) }
        // zone between entry and target (green/red tint) and between entry and stop
        if (!target.isNaN()) { fill.color = if (dir > 0) 0x2222C55E else 0x22EF4444; c.drawRect(x0, minOf(y(price), y(target)), x1, maxOf(y(price), y(target)), fill) }
        if (!stop.isNaN()) { fill.color = 0x18F7931A; c.drawRect(x0, minOf(y(price), y(stop)), x1, maxOf(y(price), y(stop)), fill) }
        for (v in ups) row(v, "resist.", Theme.MUTED, false, true); for (v in downs) row(v, "suporte", Theme.MUTED, false, true)
        row(target, "ALVO", if (dir > 0) Theme.BUY else Theme.SELL, true, false); row(stop, "STOP", Theme.ACCENT, true, false); row(price, "PREÇO", Color.WHITE, true, false)
        // pulsing price dot and an arrow travelling from the price toward the target
        val t = (System.currentTimeMillis() % 1600L) / 1600f; val cx = (x0 + x1) / 2
        fill.color = Color.WHITE; c.drawCircle(cx, y(price), d * 4, fill); line.color = (0xFFFFFF) or (((1 - t) * 200).toInt() shl 24); line.strokeWidth = d * 1.5f; c.drawCircle(cx, y(price), d * (4 + 12 * t), line)
        // a fixed arrow at mid-way: the direction of the plan, never a promise that the price is travelling there
        if (!target.isNaN() && dir != 0) { val ay = (y(price) + y(target)) / 2; val s = if (y(target) < y(price)) -1 else 1
            line.color = if (dir > 0) Theme.BUY else Theme.SELL; line.strokeWidth = d * 2.5f
            c.drawLine(cx - d * 7, ay - s * d * 7, cx, ay, line); c.drawLine(cx + d * 7, ay - s * d * 7, cx, ay, line) }
        removeCallbacks(again); if (isShown) postDelayed(again, 100)          // one chain only: ten frames a second are enough for the pulse
    }
}
