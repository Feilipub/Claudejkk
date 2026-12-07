package oraculo.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View
import btc.engine.Candle
import kotlin.math.max
import kotlin.math.min

private fun View.sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
private fun al(c: Int, a: Int) = (c and 0xFFFFFF) or (a.coerceIn(0, 255) shl 24)

/** Labelled horizontal bars, one per row: the three chances of the next candle, the scores, a reversal score. Values 0..1. */
/**
 * The banner behind the wordmark: a striped sun going down behind palms and a low skyline, drawn with the theme's colours.
 * An original drawing in the 1980s Miami manner; it reproduces no film frame, poster or logo.
 */
class Banner(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
    private fun palm(c: Canvas, x: Float, base: Float, h: Float, lean: Float, col: Int) { p.shader = null; p.color = col; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        val tx = x + lean; val ty = base - h; p.strokeWidth = h * 0.055f; path.reset(); path.moveTo(x, base); path.quadTo(x + lean * 0.2f, base - h * 0.55f, tx, ty); c.drawPath(path, p)
        p.strokeWidth = h * 0.035f; val r = h * 0.42f
        for (a in listOf(-170, -140, -110, -70, -40, -10, 20, 200)) { val rad = Math.toRadians(a.toDouble()); val ex = tx + (Math.cos(rad) * r).toFloat(); val ey = ty + (Math.sin(rad) * r * 0.55f).toFloat() + r * 0.38f
            path.reset(); path.moveTo(tx, ty); path.quadTo((tx + ex) / 2, ty - r * 0.42f, ex, ey); c.drawPath(path, p) }
        p.style = Paint.Style.FILL }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val hz = h * 0.72f
        p.style = Paint.Style.FILL; p.shader = android.graphics.LinearGradient(0f, 0f, 0f, hz, intArrayOf(Ui.SKY_TOP, Ui.mix(Ui.SKY_TOP, Ui.SKY_BOTTOM, 0.55f), Ui.SKY_BOTTOM), null, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, hz, p)
        // the sun, cut by horizontal bands that widen toward the horizon
        val cx = w * 0.70f; val r = h * 0.40f; val cy = hz - r * 0.30f
        p.shader = android.graphics.LinearGradient(0f, cy - r, 0f, cy + r, Ui.mix(Ui.SUN, android.graphics.Color.WHITE, 0.35f), Ui.mix(Ui.SUN, Ui.SKY_BOTTOM, 0.55f), android.graphics.Shader.TileMode.CLAMP)
        c.save(); c.clipRect(0f, 0f, w, hz); c.drawCircle(cx, cy, r, p); p.shader = null; p.color = Ui.mix(Ui.SKY_TOP, Ui.SKY_BOTTOM, 0.75f)
        var y = cy - r * 0.15f; var t = 1.2f * d; while (y < hz) { c.drawRect(cx - r, y, cx + r, y + t, p); y += t + 3.2f * d; t += 0.55f * d }; c.restore()
        // skyline and ground
        p.color = Ui.mix(Ui.BG, Ui.SKY_TOP, 0.25f); val hs = floatArrayOf(0.10f, 0.22f, 0.14f, 0.30f, 0.18f, 0.12f, 0.26f, 0.16f, 0.34f, 0.20f, 0.11f, 0.24f, 0.15f, 0.28f, 0.13f, 0.19f); val bw = w / hs.size
        for (i in hs.indices) c.drawRect(i * bw, hz - hs[i] * h * 0.55f, (i + 1) * bw - 1.5f * d, hz, p)
        p.shader = android.graphics.LinearGradient(0f, hz, 0f, h, Ui.mix(Ui.BG, Ui.SKY_BOTTOM, 0.18f), Ui.BG, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, hz, w, h, p); p.shader = null
        palm(c, w * 0.52f, hz + 2 * d, h * 0.62f, -w * 0.035f, Ui.BG); palm(c, w * 0.60f, hz + 2 * d, h * 0.46f, w * 0.02f, Ui.BG); palm(c, w * 0.93f, hz + 2 * d, h * 0.70f, -w * 0.03f, Ui.BG)
        // a shade on the left so the wordmark reads, and the metal rule under the banner
        p.shader = android.graphics.LinearGradient(0f, 0f, w * 0.62f, 0f, (Ui.BG and 0xFFFFFF) or (0xE6 shl 24), Ui.BG and 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w * 0.62f, h, p); p.shader = null
        p.color = Ui.GOLD; c.drawRect(0f, h - 1.5f * d, w, h, p); p.color = al(Ui.GOLD, 90); c.drawRect(0f, h - 4.5f * d, w, h - 3.5f * d, p) }
}

class Bars(ctx: Context) : View(ctx) {
    class Bar(val label: String, val value: Double, val text: String, val color: Int)
    private val d = resources.displayMetrics.density; private var bars: List<Bar> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.MEDIUM; textSize = sp(12.5f) }; private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rowH get() = lab.textSize + 5f * d + 7f * d + 9f * d
    fun set(b: List<Bar>) { val re = b.size != bars.size; bars = b; if (re) requestLayout(); invalidate() }
    override fun onMeasure(ws: Int, hs: Int) { setMeasuredDimension(MeasureSpec.getSize(ws), (bars.size * rowH).toInt()) }
    override fun onDraw(c: Canvas) { val w = width.toFloat()
        for ((i, b) in bars.withIndex()) { val y = i * rowH; lab.color = Ui.MUTED; c.drawText(b.label, 0f, y + lab.textSize * 0.86f, lab); lab.color = b.color; lab.typeface = Ui.BOLD; c.drawText(b.text, w - lab.measureText(b.text), y + lab.textSize * 0.86f, lab); lab.typeface = Ui.MEDIUM
            val by = y + lab.textSize + 5f * d; fill.color = al(Ui.MUTED, 40); c.drawRoundRect(0f, by, w, by + 7f * d, 3.5f * d, 3.5f * d, fill)
            fill.color = b.color; c.drawRoundRect(0f, by, (w * b.value.coerceIn(0.0, 1.0)).toFloat(), by + 7f * d, 3.5f * d, 3.5f * d, fill) } }
}

/**
 * Candle chart of the reference price: closed candles solid, the forming one outlined, horizontal levels (entry, stop, targets) and,
 * to the right of the last candle, the forecast of the next one as a dashed box — a forecast, never a drawn candle.
 */
class CandleChart(ctx: Context) : View(ctx) {
    class Level(val price: Double, val label: String, val color: Int)
    private val d = resources.displayMetrics.density; private var cs: List<Candle> = emptyList(); private var forming = false; private var levels: List<Level> = emptyList()
    private var fDir = 0; private var fLow = Double.NaN; private var fHigh = Double.NaN; private var fText = ""; private var sym = "BTCUSDT"
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(9.5f); typeface = Ui.MEDIUM }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f * d, 3f * d), 0f) }
    fun set(symbol: String, candles: List<Candle>, lastForming: Boolean, lv: List<Level>, dir: Int, low: Double, high: Double, text: String) { sym = symbol; cs = candles.takeLast(60); forming = lastForming; levels = lv; fDir = dir; fLow = low; fHigh = high; fText = text; invalidate() }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); if (cs.isEmpty()) { t.color = Ui.MUTED; c.drawText("Aguardando candles…", 8f * d, h / 2, t); return }
        var lo = cs.minOf { it.low }; var hi = cs.maxOf { it.high }; for (l in levels) if (!l.price.isNaN()) { lo = min(lo, l.price); hi = max(hi, l.price) }
        if (!fLow.isNaN()) { lo = min(lo, fLow); hi = max(hi, fHigh) }; val pad = (hi - lo) * 0.06 + 1e-9; lo -= pad; hi += pad
        val right = w - 62f * d; val slot = right / (cs.size + 2.5f); val bw = slot * 0.66f
        fun y(v: Double) = (h - 14f * d - (v - lo) / (hi - lo) * (h - 22f * d)).toFloat()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = al(Ui.LINE, 255); for (k in 0..3) { val yy = 8f * d + k * (h - 22f * d) / 3; c.drawLine(0f, yy, right, yy, p) }
        for ((i, k) in cs.withIndex()) { val x = i * slot + slot / 2; val up = k.close >= k.open; val col = if (up) Ui.UP else Ui.DOWN; val live = forming && i == cs.size - 1
            p.color = col; p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; c.drawLine(x, y(k.high), x, y(k.low), p)
            p.style = if (live) Paint.Style.STROKE else Paint.Style.FILL; val a = y(max(k.open, k.close)); val b = max(y(min(k.open, k.close)), a + 1f); c.drawRect(x - bw / 2, a, x + bw / 2, b, p) }
        for (l in levels) { if (l.price.isNaN()) continue; val yy = y(l.price); dash.color = l.color; c.drawLine(0f, yy, right, yy, dash); t.color = l.color; c.drawText(l.label + " " + Ui.px(l.price, sym), right + 3f * d, yy + t.textSize * 0.35f, t) }
        val last = cs.last(); val yl = y(last.close); p.style = Paint.Style.FILL; p.color = Ui.INK; c.drawCircle(cs.size * slot - slot / 2, yl, 2.2f * d, p)
        if (fDir != 0 || !fLow.isNaN()) { val x = (cs.size + 0.9f) * slot; val col = if (fDir > 0) Ui.UP else if (fDir < 0) Ui.DOWN else Ui.MUTED; dash.color = col
            val a = if (fLow.isNaN()) yl - 10f * d else y(fHigh); val b = if (fLow.isNaN()) yl + 10f * d else y(fLow); c.drawRect(x - bw, a, x + bw, b, dash)
            val ar = Path(); val mid = (a + b) / 2; if (fDir > 0) { ar.moveTo(x, mid - 5f * d); ar.lineTo(x - 4f * d, mid + 3f * d); ar.lineTo(x + 4f * d, mid + 3f * d) } else if (fDir < 0) { ar.moveTo(x, mid + 5f * d); ar.lineTo(x - 4f * d, mid - 3f * d); ar.lineTo(x + 4f * d, mid - 3f * d) }
            ar.close(); p.color = col; p.style = Paint.Style.FILL; if (fDir != 0) c.drawPath(ar, p); t.color = col; c.drawText(fText, min(x - bw, right - t.measureText(fText)), h - 3f * d, t) } }
}

/** Calibration curve: predicted chance on the horizontal axis, realised share on the vertical; the diagonal is perfect calibration. Dot size follows the number of forecasts. */
class CalibChart(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density; private var pts: List<DoubleArray> = emptyList(); private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(9.5f); color = Ui.MUTED }
    fun set(points: List<DoubleArray>) { pts = points; invalidate() }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val l = 30f * d; val b = h - 16f * d; val lo = 0.35; val hi = 0.65
        fun x(v: Double) = (l + (v - lo) / (hi - lo) * (w - l - 8f * d)).toFloat()
        fun y(v: Double) = (b - (v - lo) / (hi - lo) * (b - 6f * d)).toFloat()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Ui.LINE; for (v in listOf(0.4, 0.5, 0.6)) { c.drawLine(l, y(v), w, y(v), p); c.drawLine(x(v), 0f, x(v), b, p); c.drawText("${(v * 100).toInt()}%", 2f * d, y(v) + 3f * d, t); c.drawText("${(v * 100).toInt()}%", x(v) - 9f * d, h - 3f * d, t) }
        p.color = Ui.DIM; p.strokeWidth = 1.2f * d; c.drawLine(x(lo), y(lo), x(hi), y(hi), p)
        val mx = pts.maxOfOrNull { it[2] } ?: 1.0; p.style = Paint.Style.FILL
        for (q in pts) { if (q[2] < 30) continue; p.color = al(Ui.CYAN, 220); c.drawCircle(x(q[0].coerceIn(lo, hi)), y(q[1].coerceIn(lo, hi)), (2.5f + 5f * Math.sqrt(q[2] / mx).toFloat()) * d, p) } }
}
