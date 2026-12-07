package btc.overlay.ui

import btc.overlay.LiveState
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.CouncilStance
import btc.engine.CouncilView
import btc.engine.OracleCommand
import btc.engine.OracleMessage
import btc.engine.OracleState
import btc.engine.OracleView
import btc.engine.SuperView
import btc.engine.Verdict
import btc.overlay.PanelTheme
import btc.overlay.Prefs
import btc.overlay.SignalColors
import btc.overlay.SuperLive
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Helpers of the oracle window. Everything drawn below comes from real fields of [OracleView];
// with no projection nothing that looks like one is drawn, and a missing stamp is shown as "–".
// ---------------------------------------------------------------------------------------------

private const val O_AA = Paint.ANTI_ALIAS_FLAG
private val O_BR = Locale("pt", "BR")
private val O_GOLD = Color.parseColor("#FFD54A")
private val O_DARK = Color.parseColor("#0B1220")

/** [color] with alpha 0..255. */
private fun oa(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)
private fun Context.osp(v: Float, scale: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics) * scale
private fun TextView.oput(s: CharSequence) { if (!TextUtils.equals(text, s)) text = s }
private fun View.oshow(on: Boolean) { val v = if (on) View.VISIBLE else View.GONE; if (visibility != v) visibility = v }
/** Price: BTCUSDT without decimals, everything else with two; '.' separates thousands. */
private fun oprice(x: Double, btc: Boolean) = if (x.isNaN() || x.isInfinite()) "–" else String.format(O_BR, if (btc) "%,.0f" else "%,.2f", x)
private fun osigned(x: Double, btc: Boolean) = if (x.isNaN() || x.isInfinite()) "–" else String.format(O_BR, if (btc) "%+,.0f" else "%+,.2f", x)
private fun opct(x: Double) = if (x.isNaN() || x.isInfinite()) "–" else String.format(O_BR, "%.2f%%", x)
/** Readable ink over a filled band of colour [c]. */
private fun oink(c: Int) = if (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c) > 110f) O_DARK else Color.WHITE
/** Opaque blend of [a] towards [b] by [t]. */
private fun omix(a: Int, b: Int, t: Float): Int {
    val r = Color.red(a) + ((Color.red(b) - Color.red(a)) * t).toInt(); val g = Color.green(a) + ((Color.green(b) - Color.green(a)) * t).toInt()
    val bl = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * t).toInt(); return Color.rgb(r, g, bl)
}

/**
 * The oracle's own mark: a prism holding an eye, with a scanning arc around it. Frame and arc use the theme
 * accent, the pupil the colour of the current command or state. [angle] and [pulse] are driven by the window's loop.
 */
private class OracleAvatar(ctx: Context, private val accent: Int) : View(ctx) {
    private val pen = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(O_AA); private val prism = Path(); private val eye = Path(); private val box = RectF()
    var tint = accent; var angle = -90f
    /** 0 = no pulse, otherwise progress 0..1 of the activity ring (a new message arrived). */
    var pulse = 0f
    var drawMs = 0L

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val s = min(w, h).toFloat(); val cx = w / 2f; val cy = h / 2f; val r = s * 0.36f
        prism.rewind(); prism.moveTo(cx, cy - r); prism.lineTo(cx + r, cy); prism.lineTo(cx, cy + r); prism.lineTo(cx - r, cy); prism.close()
        val ew = s * 0.24f; val eh = s * 0.15f
        eye.rewind(); eye.moveTo(cx - ew, cy); eye.quadTo(cx, cy - eh * 2f, cx + ew, cy); eye.quadTo(cx, cy + eh * 2f, cx - ew, cy); eye.close()
    }

    override fun onDraw(c: Canvas) {
        val t = System.nanoTime(); val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
        pen.strokeWidth = s * 0.05f; pen.color = oa(accent, 80); c.drawPath(prism, pen)
        pen.color = accent; c.drawPath(eye, pen)
        fill.color = tint; c.drawCircle(cx, cy, s * 0.075f, fill)
        val q = s * 0.47f; box.set(cx - q, cy - q, cx + q, cy + q)
        pen.color = oa(accent, 60); pen.strokeWidth = s * 0.03f; c.drawCircle(cx, cy, q, pen)
        pen.color = accent; pen.strokeWidth = s * 0.06f; c.drawArc(box, angle, 64f, false, pen)
        if (pulse > 0f) { pen.strokeWidth = s * 0.05f; pen.color = oa(tint, ((1f - pulse) * 220).toInt()); c.drawCircle(cx, cy, s * (0.1f + 0.36f * pulse), pen) }
        drawMs = (System.nanoTime() - t) / 1_000_000
    }
}

/** Corner resize glyph (the service attaches the touch listener). */
private class OracleGrip(ctx: Context, color: Int) : View(ctx) {
    private val p = Paint(O_AA).apply { this.color = color; strokeWidth = 1.6f * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); for (i in 1..3) { val k = i * 0.2f + 0.1f; c.drawLine(w * (1f - k), h * 0.88f, w * 0.88f, h * (1f - k), p) } }
}

/** Thin consensus bar: centre = zero, filled towards +1 (buy, right) or -1 (sell, left). Empty without a consensus. */
private class OracleScoreBar(ctx: Context, private val th: PanelTheme, private val cols: SignalColors) : View(ctx) {
    private val p = Paint(O_AA); private var score = Float.NaN
    fun set(s: Float) { if (s != score && !(s.isNaN() && score.isNaN())) { score = s; invalidate() } }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = h / 2f; val m = w / 2f
        p.color = oa(th.muted, 40); c.drawRoundRect(0f, 0f, w, h, r, r, p)
        if (!score.isNaN() && score != 0f) { val x = m + score.coerceIn(-1f, 1f) * m; p.color = if (score > 0f) cols.buy else cols.sell; c.drawRoundRect(min(m, x), 0f, max(m, x), h, r, r, p) }
        p.color = th.text; c.drawRect(m - 0.5f * r, 0f, m + 0.5f * r, h, p)
    }
}

/**
 * COMMAND BAND: the one thing read first. A full-width coloured plate with the command (or, with no command,
 * the state) in the largest bold text that fits: one line, or two when [maxLines] allows and one is too narrow.
 * A thin bar at the bottom shows how long a forming setup has held. [flash] (0..1, colour [flashColor]) is the
 * overlay the window's loop animates; scale and alpha are plain view properties, so nothing here relayouts.
 */
private class OracleBand(ctx: Context, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(O_AA); private val pen = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeWidth = d }
    private val txt = TextPaint(O_AA).apply { typeface = Theme.BOLD; textAlign = Paint.Align.CENTER }
    private val minPx = ctx.osp(9f, sc); private val padH = 8f * d; private val capW = (270f * d).toInt()
    private var base = ctx.osp(19f, sc); private var maxLines = 2; private var padV = 6f * d
    private var text = ""; private var l1 = ""; private var l2 = ""; private var size = base; private var fitW = -1
    private var fill = 0; private var ink = 0; private var stroke = 0; private var prog = -1f; private var progCol = 0
    /** true = the band sizes itself to its text (minimised pill); false = it fills the given width. */
    var wrap = false
    /** Neon themes: the text of a tinted (status) band glows in its own colour. */
    var glow = false
    var flash = 0f; var flashColor = 0; var drawMs = 0L

    /** Text size (px), lines allowed and vertical padding (px) of the current size tier. Never requests a layout by itself. */
    fun mode(basePx: Float, lines: Int, padVPx: Float) {
        if (basePx == base && lines == maxLines && padVPx == padV) return
        base = basePx; maxLines = lines; padV = padVPx; fitW = -1; forceLayout()
    }

    /** [prog] < 0 = no progress bar. Relayouts only when the text no longer fits the height it has. */
    fun content(s: String, fill: Int, ink: Int, stroke: Int, prog: Float, progCol: Int) {
        if (s == text && fill == this.fill && ink == this.ink && stroke == this.stroke && prog == this.prog && progCol == this.progCol) return
        this.fill = fill; this.ink = ink; this.stroke = stroke; this.prog = prog; this.progCol = progCol
        if (s != text) { text = s
            if (wrap || width <= 0) requestLayout() else { fit(width); if (heightFor() != height) requestLayout() } }
        invalidate()
    }

    private fun heightFor() = (2f * padV + (if (l2.isEmpty()) 1 else 2) * size * LINE).toInt()

    /** Chooses the lines and the text size for a band [w] px wide. */
    private fun fit(w: Int) {
        fitW = w; val avail = w - 2f * padH; l1 = text; l2 = ""; size = base; txt.textSize = base
        if (avail <= 0f || text.isEmpty()) return
        val full = txt.measureText(text); if (full <= avail) return
        var cut = -1; var skip = 1
        if (maxLines >= 2) {
            cut = text.indexOf(" — ")
            if (cut >= 0) skip = 3 else { val mid = text.length / 2; var best = -1
                for (i in text.indices) if (text[i] == ' ' && (best < 0 || abs(i - mid) < abs(best - mid))) best = i
                cut = best }
        }
        var m = full
        if (cut > 0) { l1 = text.substring(0, cut); l2 = text.substring(cut + skip); m = max(txt.measureText(l1), txt.measureText(l2)) }
        if (m > avail) { size = max(minPx, base * avail / m); txt.textSize = size
            if (l2.isEmpty() && txt.measureText(l1) > avail) l1 = TextUtils.ellipsize(l1, txt, avail, TextUtils.TruncateAt.END).toString() }
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val mode = MeasureSpec.getMode(ws); val given = MeasureSpec.getSize(ws)
        val w = if (mode == MeasureSpec.EXACTLY) given else { txt.textSize = base
            val want = min(capW, (txt.measureText(text) + 2f * padH).toInt() + 1); if (mode == MeasureSpec.AT_MOST) min(want, given) else want }
        fit(w); setMeasuredDimension(w, heightFor())
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w != fitW) fit(w) }

    override fun onDraw(c: Canvas) {
        val t0 = System.nanoTime(); val w = width.toFloat(); val h = height.toFloat(); val r = min(10f * d, h / 2f)
        p.color = fill; c.drawRoundRect(0f, 0f, w, h, r, r, p)
        if (stroke != 0) { pen.color = stroke; c.drawRoundRect(d / 2f, d / 2f, w - d / 2f, h - d / 2f, r, r, pen) }
        if (flash > 0f) { p.color = oa(flashColor, (flash * 175f).toInt()); c.drawRoundRect(0f, 0f, w, h, r, r, p) }
        txt.textSize = size; txt.color = ink
        if (glow && stroke != 0) txt.setShadowLayer(5f * d, 0f, 0f, oa(ink, 190)) else txt.clearShadowLayer()
        val lh = size * LINE; val n = if (l2.isEmpty()) 1 else 2; val shift = if (prog >= 0f) 1.5f * d else 0f
        val y = (h - n * lh) / 2f - shift + lh / 2f - (txt.ascent() + txt.descent()) / 2f
        c.drawText(l1, w / 2f, y, txt); if (n == 2) c.drawText(l2, w / 2f, y + lh, txt)
        if (prog >= 0f) { val x0 = padH; val x1 = w - padH; val yb = h - 2f * d; val yt = yb - 2.5f * d
            p.color = oa(progCol, 70); c.drawRoundRect(x0, yt, x1, yb, d, d, p)
            if (prog > 0f) { p.color = progCol; c.drawRoundRect(x0, yt, x0 + (x1 - x0) * min(1f, prog), yb, d, d, p) } }
        drawMs = (System.nanoTime() - t0) / 1_000_000
    }

    private companion object { const val LINE = 1.16f }
}

/**
 * The six numbers of the followed operation as label / value cells: three columns when the width allows,
 * otherwise two. A value too wide for its cell is drawn smaller, never clipped. Fixed height for a given width.
 */
private class OracleGrid(ctx: Context, private val th: PanelTheme, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val lab = TextPaint(O_AA).apply { typeface = Theme.MEDIUM; textSize = ctx.osp(9.5f, sc); color = th.muted }
    private val valp = TextPaint(O_AA).apply { typeface = Theme.BOLD; fontFeatureSettings = Theme.TNUM }
    private val vs = ctx.osp(14f, sc); private val ls = lab.textSize; private val plate = Paint(O_AA).apply { color = oa(th.muted, 26) }
    private val labels = Array(N) { "" }; private val values = Array(N) { "" }; private val colors = IntArray(N) { th.text }
    private val gap = 3f * d; private val cellH = 4f * d + ls + 2f * d + vs + 5f * d
    private val minCell = 70f * d * sc; private var ncol = 3

    fun put(i: Int, label: String, value: String, color: Int) {
        if (labels[i] == label && values[i] == value && colors[i] == color) return
        labels[i] = label; values[i] = value; colors[i] = color; invalidate()
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); ncol = if (w / 3f >= minCell) 3 else 2; val rows = N / ncol
        setMeasuredDimension(w, (rows * cellH + (rows - 1) * gap).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cw = (width - (ncol - 1) * gap) / ncol; val avail = cw - 10f * d; if (avail <= 0f) return
        for (i in 0 until N) {
            val x = (i % ncol) * (cw + gap); val top = (i / ncol) * (cellH + gap)
            c.drawRoundRect(x, top, x + cw, top + cellH, 5f * d, 5f * d, plate)
            lab.textSize = ls; val lw = lab.measureText(labels[i]); if (lw > avail) lab.textSize = ls * avail / lw
            c.drawText(labels[i], x + 5f * d, top + 4f * d + ls * 0.85f, lab)
            val s = values[i]; valp.textSize = vs; valp.color = colors[i]
            val tw = valp.measureText(s); if (tw > avail) valp.textSize = vs * avail / tw
            c.drawText(s, x + 5f * d, top + 4f * d + ls + 2f * d + vs * 0.86f, valp)
        }
    }

    private companion object { const val N = 6 }
}

/**
 * Projection chart. Solid line = observed closes; dashed line = statistical projection to the target at the
 * right edge; band = target zone; dotted line = invalidation level; small dots = how the target moved.
 * With a followed operation its entry, target and stop are drawn as full-width lines.
 * Without a projection only the observed path, the operation lines and the reason text are drawn.
 */
private class OracleChart(ctx: Context, private val th: PanelTheme, private val cols: SignalColors, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.osp(10f, sc)
    private val pFill = Paint(O_AA); private val pLine = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pDash = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; pathEffect = DashPathEffect(floatArrayOf(6f * d, 4f * d), 0f) }
    private val pDot = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeWidth = d; pathEffect = DashPathEffect(floatArrayOf(1.5f * d, 3f * d), 0f); color = Theme.EXIT }
    private val txt = TextPaint(O_AA).apply { typeface = Theme.MEDIUM; textSize = ts; fontFeatureSettings = Theme.TNUM }
    private val msgPaint = TextPaint(O_AA).apply { typeface = Theme.REGULAR; textSize = ctx.osp(10.5f, sc); color = th.muted }
    private val path = Path(); private val aux = Path()
    private val pts = DoubleArray(MAX_P); private var n = 0
    private val trail = DoubleArray(MAX_T); private var nT = 0
    private var has = false; private var dir = 0; private var wide = false
    private var target = 0.0; private var zLo = 0.0; private var zHi = 0.0; private var inv = 0.0; private var start = 0.0
    private var hasOp = false; private var opDir = 0; private var opEntry = 0.0; private var opTarget = 0.0; private var opStop = 0.0
    private var lo = 0.0; private var hi = 0.0
    private var sPrice = ""; private var sTarget = ""; private var sTargetShort = ""
    private var msg = ""; private var msgLayout: StaticLayout? = null

    /** true when there is anything real to draw. */
    var hasContent = false; private set

    fun bind(v: OracleView?, btc: Boolean) {
        val p = v?.projection; val src = v?.path ?: emptyList()
        n = min(MAX_P, src.size); val off = src.size - n; var a = Double.MAX_VALUE; var b = -Double.MAX_VALUE
        for (i in 0 until n) { val x = src[off + i]; pts[i] = x; if (!x.isNaN()) { a = min(a, x); b = max(b, x) } }
        has = p != null; nT = 0
        if (p != null) {
            dir = p.dir; wide = p.wide; target = p.target; zLo = min(p.zoneLow, p.zoneHigh); zHi = max(p.zoneLow, p.zoneHigh); inv = p.invalidation
            start = if (n > 0) pts[n - 1] else p.price
            a = min(a, min(start, min(zLo, inv))); b = max(b, max(start, max(zHi, inv)))
            if (!wide) { a = min(a, target); b = max(b, target) }
            val tr = v.targetTrail; nT = if (wide) 0 else min(MAX_T, tr.size); val o = tr.size - nT
            for (i in 0 until nT) { trail[i] = tr[o + i]; a = min(a, trail[i]); b = max(b, trail[i]) }
            val dist = opct(p.distancePct)
            sTarget = if (wide) "zona ${oprice(zLo, btc)}–${oprice(zHi, btc)} · $dist" else "alvo ${oprice(target, btc)} · $dist"
            sTargetShort = if (wide) "zona · $dist" else "alvo · $dist"
        }
        val op = v?.op; hasOp = op != null
        if (op != null) { opDir = op.dir; opEntry = op.entry; opTarget = op.target; opStop = op.stop
            a = min(a, min(opEntry, min(opTarget, opStop))); b = max(b, max(opEntry, max(opTarget, opStop))) }
        if (a > b) { a = 0.0; b = 0.0 }
        if (b - a <= 0.0) { val e = max(abs(b) * 1e-4, 1e-9); a -= e; b += e }
        lo = a; hi = b
        sPrice = if (v == null || v.price.isNaN()) "" else oprice(v.price, btc)
        val m = if (v == null || p != null) "" else v.unavailable
        if (m != msg) { msg = m; layoutMsg() }
        hasContent = n > 0 || has || hasOp || msg.isNotEmpty()
        invalidate()
    }

    private fun layoutMsg() {
        val w = (width - 16f * d).toInt()
        msgLayout = if (msg.isEmpty() || w <= 0) null else StaticLayout.Builder.obtain(msg, 0, msg.length, msgPaint, w).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutMsg() }

    /** Text on a small surface plate so a line passing behind never makes it unreadable. [left] is clamped into the view. */
    private fun label(c: Canvas, s: String, left: Float, base: Float, color: Int) {
        val tw = txt.measureText(s); val x = left.coerceIn(0f, max(0f, width - tw))
        pFill.color = oa(th.surface, 200); c.drawRect(x - 2f * d, base - ts, x + tw + 2f * d, base + 3f * d, pFill)
        txt.color = color; c.drawText(s, x, base, txt)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val ml = msgLayout
        val top = ts + 6f * d; val bot = if (ml != null) h - ml.height - 5f * d else h - ts - 6f * d
        if (ml != null) { c.save(); c.translate(0f, h - ml.height); ml.draw(c); c.restore() }
        if (bot - top < 6f * d || (n == 0 && !has && !hasOp)) return
        val span = hi - lo; val col = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.muted
        val opCol = if (opDir > 0) cols.buy else cols.sell
        val xNow = if (has) w * 0.6f else w - 4f * d
        fun y(v: Double) = (bot - (v - lo) / span * (bot - top)).toFloat()

        if (has) {
            val yA = y(zHi); val yB = y(zLo)
            pFill.color = oa(col, 40); c.drawRect(xNow, yA, w, yB, pFill)
            pLine.strokeWidth = d; pLine.color = oa(col, 110); c.drawLine(xNow, yA, w, yA, pLine); c.drawLine(xNow, yB, w, yB, pLine)
            if (!hasOp) { val yI = y(inv); aux.rewind(); aux.moveTo(0f, yI); aux.lineTo(w, yI); c.drawPath(aux, pDot) }
        }
        // the followed operation: entry, target and stop across the whole chart
        if (hasOp) {
            pLine.strokeWidth = d
            val yE = y(opEntry); pLine.color = oa(th.muted, 210); c.drawLine(0f, yE, w, yE, pLine)
            val yT = y(opTarget); pLine.color = oa(opCol, 220); c.drawLine(0f, yT, w, yT, pLine)
            val yS = y(opStop); pLine.color = Theme.EXIT; c.drawLine(0f, yS, w, yS, pLine)
        }
        // observed path: solid
        if (n > 0) {
            path.rewind(); var first = true
            for (i in 0 until n) { val v = pts[i]; if (v.isNaN()) continue
                val x = if (n == 1) xNow else i * xNow / (n - 1); if (first) { path.moveTo(x, y(v)); first = false } else path.lineTo(x, y(v)) }
            pLine.strokeWidth = 1.8f * d; pLine.color = th.text; c.drawPath(path, pLine)
        }
        if (has) {
            val yS = y(start)
            if (!wide) {
                val xT = w - 5f * d; val yT = y(target)
                if (nT >= 2) { val x0 = xNow + (w - xNow) * 0.2f; val x1 = xT - 8f * d; pFill.color = oa(col, 150)
                    for (i in 0 until nT - 1) c.drawCircle(x0 + (x1 - x0) * i / (nT - 1), y(trail[i]), 1.7f * d, pFill) }
                aux.rewind(); aux.moveTo(xNow, yS); aux.lineTo(xT, yT); pDash.color = col; c.drawPath(aux, pDash)
                pFill.color = th.surface; c.drawCircle(xT, yT, 3.5f * d, pFill); pLine.strokeWidth = 1.5f * d; pLine.color = col; c.drawCircle(xT, yT, 3.5f * d, pLine)
            }
            pFill.color = th.text; c.drawCircle(xNow, yS, 2.6f * d, pFill)
        } else if (n > 0 && !pts[n - 1].isNaN()) { pFill.color = th.text; c.drawCircle(xNow, y(pts[n - 1]), 2.6f * d, pFill) }

        // labels: price and target share one edge (top when the target is above), "invalida" / "stop" sits on the other side
        val topBase = ts + 1f * d; val botBase = h - 3f * d
        val up = if (has) dir >= 0 else if (hasOp) opDir >= 0 else true; val edge = if (up) topBase else botBase
        var wP = if (sPrice.isEmpty()) 0f else txt.measureText(sPrice)
        if (has) {
            var st = sTarget; var wT = txt.measureText(st)
            if (wT + wP + 10f * d > w) { st = sTargetShort; wT = txt.measureText(st) }
            if (wT + wP + 10f * d > w) wP = 0f
            if (wT <= w) label(c, st, w - wT, edge, col)
            if (!hasOp) { val yI = y(inv); val wI = txt.measureText("invalida")
                val base = if (up) min(botBase, yI + ts + 2f * d) else max(topBase, yI - 4f * d)
                label(c, "invalida", min(xNow + 4f * d, w - wI), base, Theme.EXIT) }
        }
        if (hasOp) {
            val yE = y(opEntry); val yS = y(opStop); val wS = txt.measureText("stop")
            label(c, "entrada", 3f * d, (yE - 4f * d).coerceIn(topBase, botBase), th.muted)
            label(c, "stop", w - wS - 2f * d, (if (opDir > 0) yS - 4f * d else yS + ts + 2f * d).coerceIn(topBase, botBase), Theme.EXIT)
            if (!has) { val yT = y(opTarget); val wA = txt.measureText("alvo")
                label(c, "alvo", w - wA - 2f * d, (if (opDir > 0) yT + ts + 2f * d else yT - 4f * d).coerceIn(topBase, botBase), opCol) }
        }
        if (wP > 0f && wP <= w) label(c, sPrice, 0f, edge, th.text)
    }

    private companion object { const val MAX_P = 60; const val MAX_T = 12 }
}

/**
 * ORACLE WINDOW: the operational message centre of the Oráculo, meant to be read in under a second. On top,
 * in every size, the COMMAND BAND (entre / saia / atenção, or the current state). Below it, by size tier:
 * tiny bar and minimised pill = one line; compact = the numbers of the followed operation (or the reading
 * when there is none); full = also the projection chart, the latency trail of the command, the session
 * record, the auditor's findings, the Super Salas block and the message history. It only shows the [OracleView] built by the engine:
 * a statistical reading that never sends orders. Blocks that do not fit whole are hidden, never clipped.
 */
class OracleWindow(ctx: Context, private val prefs: Prefs, onClose: () -> Unit) : FrameLayout(ctx), FloatWindow {
    private val th = prefs.theme; private val cols = prefs.colors; private val sc = prefs.textScale / 100f
    private val anim = prefs.animLevel.coerceIn(0, 3); private val den = ctx.resources.displayMetrics.density
    private val hhmmss = SimpleDateFormat("HH:mm:ss", Locale.US); private val hhmmssMs = SimpleDateFormat("HH:mm:ss.SSS", Locale.US); private val date = Date()

    private val avatar = OracleAvatar(ctx, th.accent)
    private val title = tv(10f, true, th.muted).apply { text = "ORÁCULO"; letterSpacing = 0.08f; one() }
    private val symbol = tv(9.5f, true, th.muted).apply { one() }
    private val btnMin = ctl("–") { onMinimize?.invoke() }; private val btnSize = ctl("⤢") { onCycleSize?.invoke() }; private val btnClose = ctl("✕") { android.widget.Toast.makeText(context, "Segure o ✕ para ocultar o Oráculo", android.widget.Toast.LENGTH_SHORT).show() }.apply { setOnLongClickListener { onClose(); true } }          // beside the size buttons: one slip in a trade must not hide the window
    private val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(avatar, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)))
        // the tag takes the free width and is the part that is cut: the three buttons always stay in the window
        addView(title, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dpi(6) })
        addView(symbol.apply { gravity = Gravity.END; ellipsize = TextUtils.TruncateAt.START }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dpi(6); rightMargin = ctx.dpi(2) })
        addView(btnMin); addView(btnSize); addView(btnClose) }
    private val band = OracleBand(ctx, sc).apply { glow = prefs.theme == PanelTheme.VICE }
    private val line = tv(11f, false, th.text).apply { one(); fontFeatureSettings = Theme.TNUM; setPadding(0, 0, ctx.dpi(14), 0) }
    private val grid = OracleGrid(ctx, th, sc)
    private val info = tv(10.5f, false, th.text).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    private val blockedTv = tv(10.5f, true, Theme.REVERSAL).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END }
    private val headTv = tv(11.5f, false, th.text).apply { maxLines = 7; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    private val chart = OracleChart(ctx, th, cols, sc)
    // 4.0: the intelligence layer (forecast scenarios, targets 1–3, duration, reversal stage, scores) as one drawn block
    private val intel = OracleIntelPanel(ctx, th, cols, sc, prefs.animLevel > 0)
    // the Oráculo's interpreters and prophets: rule-built notes and counts of the past, information unless the lab adopted a veto
    private val councilTv = tv(10.5f, false, th.text).apply { setLineSpacing(ctx.dp(2f), 1f) }
    private var councilHas = false; private var councilView: CouncilView? = null
    private val bar = OracleScoreBar(ctx, th, cols)
    private val meta = tv(10f, false, th.text).apply { maxLines = 8; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    private val audit = tv(10f, false, th.muted).apply { maxLines = 8; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    // Super Salas, full tier only: one line per room and the state of the reviewers. The first block to go when the window is short.
    private val salas = tv(10f, false, th.text).apply { maxLines = 8; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    private var sup: SuperLive? = null; private var salasHas = false; private var salasView: SuperView? = null; private var salasLate = false; private var salasAt = 0L; private var salasVoice = ""
    private val histBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val histCap = tv(10f, true, th.accent).apply { text = "HISTÓRICO" }
    // everything under the six numbers lives in one scrolling column: nothing is dropped for lack of room, the most important comes first
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, ctx.dpi(14)) }
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(ctx.dpi(14)); overScrollMode = View.OVER_SCROLL_NEVER; addView(body, LayoutParams(MATCH, WRAP)) }
    private val disclaimer = tv(10f, false, th.muted).apply { text = "Leitura estatística, sem garantia · nunca envia ordens"; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, ctx.dpi(16), 0) }
    private val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val circuit = Path(); private val trace = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1f); color = oa(th.accent, (70 * th.decor).toInt()) }

    // ---- what set() cached ----
    private var cur: OracleView? = null; private var started = false; private var seen = false; private var btc = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var headTime = 0L; private var cmdKey = 0L; private var chartKey = 0L; private var chartBound = false
    private var histKey = 0L; private var histN = 0
    private var hasOp = false; private var infoHas = false; private var blockHas = false; private var metaHas = false; private var auditHas = false; private var hasCons = false
    /** Which blocks have content; a layout is requested only when this changes. */
    private var mask = -1
    private var tier = -1

    override val handle: View = header
    override val grip: View = OracleGrip(ctx, oa(th.muted, 200))
    override var onMinimize: (() -> Unit)? = null
    override var onCycleSize: (() -> Unit)? = null
    override var minimized: Boolean = false
        set(v) { if (field != v) { field = v; applyMinimized() } }

    // ---- the one animation loop: scanning arc (speed = |consensus score|), activity pulse and the band's one-shot ----
    private var running = false; private var speed = 0f; private var pulseStart = 0L; private var tPrev = 0L
    private var bandKind = 0; private var bandStart = 0L; private var bandDur = 1L; private var bandC1 = 0; private var bandC2 = 0
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running) return
            val now = SystemClock.uptimeMillis(); val dt = (now - tPrev).coerceIn(0L, 250L); tPrev = now
            avatar.angle = (avatar.angle + speed * dt / 1000f) % 360f
            if (pulseStart != 0L) { val t = (now - pulseStart) / PULSE_MS.toFloat(); if (t >= 1f) { pulseStart = 0L; avatar.pulse = 0f } else avatar.pulse = max(0.01f, t) }
            avatar.invalidate()
            if (bandKind != 0) { val t = (now - bandStart) / bandDur.toFloat(); if (t >= 1f) endBand() else bandStep(t) }
            val busy = pulseStart != 0L || bandKind != 0
            if (speed <= 0f && !busy) { running = false; return }
            // 10 / 15 / 20 fps by animLevel (30 during a short one-shot); never more than about a fifth of the main thread
            Choreographer.getInstance().postFrameCallbackDelayed(this, maxOf(if (busy) 33L else if (anim >= 3) 50L else if (anim == 2) 66L else 100L, max(avatar.drawMs, band.drawMs) * 4))
        }
    }

    init {
        setWillNotDraw(false); alpha = prefs.oracleAlpha.coerceIn(30, 100) / 100f
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(th.surface2, th.surface)).apply { cornerRadius = ctx.dp(16f); setStroke(ctx.dpi(1), oa(th.accent, if (th == PanelTheme.VICE) 150 else 70)) }
        setPadding(ctx.dpi(10), ctx.dpi(5), ctx.dpi(10), ctx.dpi(6))
        column.addView(header); column.addView(band, lp(BAND_TOP)); column.addView(line, lp(3)); column.addView(grid, lp(5))
        body.addView(blockedTv, lp(4)); body.addView(headTv, lp(5)); body.addView(info, lp(5)); body.addView(intel, lp(4)); body.addView(councilTv, lp(6))
        body.addView(chart, LinearLayout.LayoutParams(MATCH, ctx.dpi(96)).apply { topMargin = ctx.dpi(5) })
        body.addView(bar, LinearLayout.LayoutParams(MATCH, ctx.dpi(4)).apply { topMargin = ctx.dpi(4) })
        body.addView(meta, lp(6)); body.addView(salas, lp(6)); body.addView(audit, lp(6)); body.addView(histCap, lp(6)); body.addView(histBox, lp(2)); body.addView(disclaimer, lp(8))
        column.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = ctx.dpi(2) })
        addView(column, LayoutParams(MATCH, MATCH)); addView(grip, LayoutParams(ctx.dpi(26), ctx.dpi(26), Gravity.BOTTOM or Gravity.END))
        applyMinimized(); set(null)
    }

    // ---- small builders ----
    private fun tv(size: Float, bold: Boolean, color: Int) = TextView(context).apply { textSize = size * sc; typeface = if (bold) Theme.BOLD else Theme.REGULAR; setTextColor(color); includeFontPadding = false }
    private fun TextView.one() { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun ctl(s: String, f: () -> Unit) = tv(15f, true, th.text).apply { text = s; gravity = Gravity.CENTER; minWidth = context.dpi(27); setPadding(context.dpi(5), context.dpi(5), context.dpi(5), context.dpi(5)); setOnClickListener { f() } }
    private fun lp(top: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(top) }
    private fun sig(dir: Int) = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.text
    private fun px(x: Double) = oprice(x, btc)
    private fun clock(t: Long): String { date.time = t; return hhmmss.format(date) }
    private fun stateColor(s: OracleState, dir: Int) = when (s) {
        OracleState.COMPRA_DEV -> cols.buy; OracleState.VENDA_DEV -> cols.sell
        OracleState.ATIVA, OracleState.BUSCANDO, OracleState.PROXIMO -> sig(dir)
        OracleState.ENFRAQUECENDO, OracleState.INVALIDADA -> Theme.EXIT; OracleState.REVERSAO, OracleState.BLOQUEADA -> Theme.REVERSAL
        OracleState.ALVO -> O_GOLD; OracleState.ANALISANDO, OracleState.ENCERRADA -> th.muted; OracleState.ATUALIZADA -> th.accent }
    private fun cmdColor(c: OracleCommand) = when (c) {
        OracleCommand.COMPRA -> cols.buy; OracleCommand.VENDA -> cols.sell; OracleCommand.SAIA -> Theme.EXIT
        OracleCommand.ATENCAO -> Theme.REVERSAL; OracleCommand.NENHUM -> th.text }

    /** Pill mode: avatar + restore control, the command band and one line; the window wraps it. */
    private fun applyMinimized() {
        val m = minimized
        symbol.oshow(!m); btnSize.oshow(!m); btnClose.oshow(!m); grip.oshow(!m); btnMin.text = if (m) "+" else "–"
        band.wrap = m; line.maxWidth = if (m) context.dpi(250) else Int.MAX_VALUE
        tier = -1                                               // plan() sets the band for the real size again
        if (m) { band.mode(context.osp(13f, sc), 1, context.dp(4f)); line.oshow(true)
            grid.oshow(false); info.oshow(false); blockedTv.oshow(false); headTv.oshow(false); chart.oshow(false); bar.oshow(false)
            meta.oshow(false); audit.oshow(false); salas.oshow(false); scroll.oshow(false); disclaimer.oshow(false); councilTv.oshow(false) }
        column.layoutParams = LayoutParams(if (m) WRAP else MATCH, if (m) WRAP else MATCH)
        if (!m && started) render(cur)                          // the blocks below the band were not kept up to date while minimised
        band.requestLayout(); requestLayout(); invalidate(); updateLoop()
    }

    private fun updateLoop() {
        val want = isAttachedToWindow && windowVisibility == VISIBLE && isShown && anim > 0 && !minimized && (speed > 0f || pulseStart != 0L || bandKind != 0)
        if (!want) { pulseStart = 0L; if (avatar.pulse != 0f) { avatar.pulse = 0f; avatar.invalidate() }; endBand() }
        if (want == running) return
        running = want; val ch = Choreographer.getInstance(); ch.removeFrameCallback(frame)
        if (want) { tPrev = SystemClock.uptimeMillis(); ch.postFrameCallback(frame) }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateLoop() }
    override fun onDetachedFromWindow() { main.removeCallbacksAndMessages(null); running = false; Choreographer.getInstance().removeFrameCallback(frame); endBand(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); updateLoop() }
    override fun onWindowVisibilityChanged(vis: Int) { super.onWindowVisibilityChanged(vis); updateLoop() }

    // ---- one-shot animation of the band: only its scale, alpha and flash overlay ----
    private fun startBand(m: OracleMessage) {
        val kind = if (m.state == OracleState.ALVO) A_TARGET else when (m.command) {
            OracleCommand.COMPRA -> A_BUY; OracleCommand.VENDA -> A_SELL; OracleCommand.SAIA -> A_EXIT; OracleCommand.ATENCAO -> A_WARN; OracleCommand.NENHUM -> 0 }
        if (kind == 0) return
        endBand(); bandKind = kind; bandStart = SystemClock.uptimeMillis()
        when (kind) {
            A_BUY -> { bandDur = 500L; bandC1 = omix(cols.buy, Color.WHITE, 0.6f) }
            A_SELL -> { bandDur = 500L; bandC1 = omix(cols.sell, Color.WHITE, 0.6f) }
            A_EXIT -> bandDur = 600L
            A_WARN -> { bandDur = 600L; bandC1 = omix(Theme.REVERSAL, Color.WHITE, 0.6f) }
            else -> { bandDur = 700L; bandC1 = sig(m.dir); bandC2 = O_GOLD }
        }
        bandStep(0f)
        if (running) { val ch = Choreographer.getInstance(); ch.removeFrameCallback(frame); ch.postFrameCallback(frame) }
    }

    private fun bandStep(t: Float) {
        when (bandKind) {
            A_BUY, A_SELL -> { val e = 1f - (1f - t) * (1f - t); val s = 0.9f + 0.1f * e; band.scaleX = s; band.scaleY = s; band.flashColor = bandC1; band.flash = 1f - t }
            A_EXIT -> band.alpha = 0.3f + 0.7f * abs(cos(2.0 * Math.PI * t).toFloat())             // two quick blinks
            A_WARN -> { band.flashColor = bandC1; band.flash = sin(Math.PI * t).toFloat() }
            A_TARGET -> if (t < 0.45f) { band.flashColor = bandC1; band.flash = 1f - 0.7f * t / 0.45f }
                else { band.flashColor = bandC2; band.flash = 0.8f * sin(Math.PI * (t - 0.45f) / 0.55f).toFloat() }
        }
        band.invalidate()
    }

    private fun endBand() {
        bandKind = 0
        if (band.scaleX != 1f) { band.scaleX = 1f; band.scaleY = 1f }
        if (band.alpha != 1f) band.alpha = 1f
        if (band.flash != 0f) { band.flash = 0f; band.invalidate() }
    }

    /** Called about once a second and on every message, on the main thread. */
    private var mind: btc.engine.MindView? = null; private var roomTag = ""
    fun set(v: OracleView?, m: btc.engine.MindView? = null, room: String = "", superRooms: SuperLive? = null) {
        mind = m; roomTag = room; sup = superRooms
        val al = prefs.oracleAlpha.coerceIn(30, 100) / 100f; if (alpha != al) alpha = al
        if (v == null && started && cur == null) return
        started = true; cur = v; render(v)
    }

    private fun tint(col: Int) { if (avatar.tint != col) { avatar.tint = col; avatar.invalidate() } }
    private fun blocks(m: Int) { if (m != mask) { mask = m; requestLayout() } }

    /** Fingerprint of what the chart draws, with prices rounded to what is displayed. */
    private fun chartKeyOf(v: OracleView): Long {
        var k = 17L
        fun add(x: Long) { k = k * 31 + x }
        fun num(x: Double) = add(if (x.isNaN()) -1L else Math.round(x * 100.0))
        add(v.symbol.hashCode().toLong()); num(v.price); add(v.unavailable.hashCode().toLong())
        val p = v.projection
        if (p != null) { add(p.dir.toLong()); num(p.target); num(p.zoneLow); num(p.zoneHigh); num(p.invalidation); num(p.distancePct); add(if (p.wide) 1L else 0L) } else add(-3L)
        val o = v.op
        if (o != null) { add(o.dir.toLong()); num(o.entry); num(o.target); num(o.stop) } else add(-5L)
        add(v.path.size.toLong()); if (v.path.isNotEmpty()) { num(v.path[v.path.size - 1]); num(v.path[0]) }
        add(v.targetTrail.size.toLong()); if (v.targetTrail.isNotEmpty()) num(v.targetTrail[v.targetTrail.size - 1])
        return k
    }

    /** Updates the texts and repaints; asks for a layout only when the set of blocks with content changed. */
    private fun render(v: OracleView?) {
        if (v == null) {
            seen = false; cmdKey = 0L; headTime = 0L; speed = 0f
            band.content("AGUARDANDO", oa(th.muted, 46), th.muted, oa(th.muted, 120), -1f, 0)
            line.oput(WAITING); symbol.oput(""); tint(th.muted)
            if (!minimized) {
                hasOp = false; infoHas = false; blockHas = false; metaHas = false; auditHas = false; hasCons = false; histKey = 0L; histN = 0; salasHas = false; salasView = null
                councilHas = false; councilView = null; councilTv.oput(""); intel.bind(null, false, 0.0, ""); info.oput(""); blockedTv.oput(""); headTv.oput(WAITING); meta.oput(""); audit.oput(""); salas.oput(""); bar.set(Float.NaN)
                chart.bind(null, false); chartBound = false
                for (i in 0 until histBox.childCount) histBox.getChildAt(i).oshow(false)
                blocks(0)
            }
            updateLoop(); return
        }
        val first = !seen; seen = true; btc = v.symbol == "BTCUSDT"
        val p = v.projection; val c = v.consensus; val h = v.headline; val o = v.op; val cmd = v.command; val cm = v.commandMessage
        val dir = o?.dir ?: (if (v.forming != 0) v.forming else (p?.dir ?: h?.dir ?: c?.dir ?: 0))
        val sCol = stateColor(v.state, dir); val col = if (cmd == OracleCommand.NENHUM) sCol else cmdColor(cmd)
        val prog = if (v.forming != 0 && v.needSeconds > 0) (v.heldSeconds.toFloat() / v.needSeconds).coerceIn(0f, 1f) else -1f

        // ---- the command band ----
        if (cmd == OracleCommand.NENHUM) band.content(v.state.label, oa(th.muted, 46), if (v.state == OracleState.ANALISANDO) th.muted else sCol, oa(sCol, 150), prog, sig(v.forming))
        else { val ink = oink(col); val age = if (cm == null) 0L else System.currentTimeMillis() - cm.time
            // the band is a command only while it is fresh: later it says where the Oráculo is, not "enter now" or "leave" again
            val small = minimized || tier == TINY; val side = if (o != null && o.dir > 0) "COMPRA" else "VENDA"
            val fresh = !((cmd == OracleCommand.COMPRA || cmd == OracleCommand.VENDA) && o != null && age > 10_000) && !(cmd == OracleCommand.SAIA && o == null && age > 10_000)
            // the small sizes have one line for it: side, entry price and, once it is a status, the result by the price
            val label = if ((cmd == OracleCommand.COMPRA || cmd == OracleCommand.VENDA) && o != null && small) side + " " + px(o.entry) + (if (fresh) "" else " · " + osigned(v.opPnl, btc))
                else if ((cmd == OracleCommand.COMPRA || cmd == OracleCommand.VENDA) && o != null && age > 10_000) "NA " + side + " · " + v.state.label
                else if (cmd == OracleCommand.SAIA && o == null && age > 10_000) (if (age < 60_000) "SAÍDA há " + age / 1000 + " s" else "SAÍDA há mais de 1 min") else cmd.label
            // solid colour only for a fresh command (act now); once it is a status the band is tinted glass, like the rooms strip
            if (fresh) band.content(label, col, ink, 0, prog, ink) else band.content(label, oa(col, 56), col, oa(col, 170), prog, col) }
        symbol.oput(if (roomTag.isEmpty()) v.symbol else roomTag); tint(col)
        title.oput(if (roomTag.isEmpty() && tier != TINY) "ORÁCULO" else "")          // the rooms tag takes the place of the name instead of leaving "OR…"; the eye is the name
        // the rooms closing, or on the other side of the open operation: the tag takes the warning colour
        val tagWarn = roomTag.contains("FECHE") || (o != null && ((roomTag.contains("COMPRA") && o.dir < 0) || (roomTag.contains("VENDA") && o.dir > 0))); val tagCol = if (roomTag.contains("FECHE")) Theme.EXIT else if (tagWarn) Theme.REVERSAL else th.muted; if (symbol.currentTextColor != tagCol) symbol.setTextColor(tagCol)
        // real events only: a new command animates the band once, a new headline pulses the avatar
        val ck = if (cm == null) 0L else cm.time * 31 + cm.command.ordinal + 1
        if (ck != cmdKey) { cmdKey = ck
            if (cm != null && anim > 0 && !minimized && (!first || abs(v.time - cm.time) < FRESH_MS)) startBand(cm) }
        if (!first && h != null && headTime != 0L && h.time != headTime && anim > 0 && !minimized) pulseStart = SystemClock.uptimeMillis()
        headTime = h?.time ?: 0L
        speed = if (c == null) 0f else 25f + 110f * abs(c.score).toFloat().coerceAtMost(1f)

        // ---- the one line of the tiny bar and of the pill ----
        // the Oráculo speaks as one: its own sentence first, then what the whole says; the raw message stays in the history
        val mv = mind; val top = mv?.talk?.firstOrNull(); val said = (mv?.talk?.firstOrNull { it.time == top?.time && it.spoken.isNotEmpty() } ?: top)?.text          // at an exit the command is the headline, not the scoreboard said in the same second
        val head = if (said != null) "“$said”\n${mv!!.verdict}" + mv.talk.drop(1).take(2).joinToString("") { "\n${clock(it.time)}  ${it.text}" } else h?.text?.takeIf { it.isNotEmpty() } ?: WAITING
        if (o != null) { val lb = SpannableStringBuilder()
            val off = LiveState.offset(System.currentTimeMillis()).takeIf { btc && !it.isNaN() }; val pr = o.projection
            if (minimized && mv != null && mv.voices.any { it.name == "Salas" && it.dir == -o.dir }) lb.append("SALAS CONTRA · ")
            if (off != null) lb.append("MT5 ")
            var a = lb.length; lb.append("alvo ").append(px(o.target + (off ?: 0.0))); lb.setSpan(ForegroundColorSpan(sig(o.dir)), a, lb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            lb.append(" · "); a = lb.length; lb.append("stop ").append(px(o.stop + (off ?: 0.0))); lb.setSpan(ForegroundColorSpan(Theme.EXIT), a, lb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            lb.append(" · ").append(v.opBars.toString()); if (pr != null) lb.append("/").append(pr.barsLow.toString()).append("–").append(pr.barsHigh.toString()); lb.append("c")
            line.oput(lb) }
        else line.oput(if (head.length > LINE_CHARS) head.substring(0, LINE_CHARS).trimEnd() + "…" else head)
        if (minimized) { updateLoop(); return }

        // ---- the operation, or the reading when there is none ----
        hasOp = o != null; infoHas = true
        val sb = SpannableStringBuilder()
        if (o != null) {
            val pr = o.projection; val tag = if (LiveState.offset(System.currentTimeMillis()).let { btc && !it.isNaN() }) " MT5" else ""
            // broker prices when MetaTrader is being read: Binance and the broker can be far apart
            val off = LiveState.offset(System.currentTimeMillis()).takeIf { btc && !it.isNaN() } ?: 0.0
            val rr = o.rr; val be = o.breakEven
            grid.put(0, "Entrada$tag", px(o.entry + off), th.text)
            grid.put(1, (if (o.projected) "Alvo" else "Alvo técnico") + tag, px(o.target + off), sig(o.dir))
            grid.put(2, "Stop$tag", px(o.stop + off), Theme.EXIT)
            grid.put(3, "Agora " + px(v.price + off), osigned(v.opPnl, btc), if (v.opPnl > 0.0) cols.buy else if (v.opPnl < 0.0) cols.sell else th.text)
            grid.put(4, "Candles", if (pr != null) "${v.opBars} de ${pr.barsLow}–${pr.barsHigh}" else v.opBars.toString(), th.text)
            // what the target pays for each unit risked at the stop; under 1 the operation risks more than it aims for
            // and the share of targets-before-stop that this target, stop and cost need just to break even
            if (o.targetBelowCost) grid.put(5, "Alvo ÷ stop", "não paga custo", Theme.EXIT)
            else grid.put(5, if (be.isNaN() || o.cost <= 0.0) "Alvo ÷ stop" else "Alvo÷stop · precisa", if (rr.isNaN()) "–" else String.format(O_BR, "%.1f", rr) + (if (be.isNaN() || o.cost <= 0.0) "" else " · " + Math.round(be * 100) + "%"), if (!rr.isNaN() && rr < 1.0) Theme.EXIT else th.text)
            sb.append("Momentum: ${v.momentum.ifEmpty { "–" }} · Reversão: ${v.reversalRisk?.risk ?: "–"}")
            sb.append("\nResultado pelo preço, sem o custo; não é a posição da corretora")
        } else {
            sb.append("Preço ${px(v.price)} · Momentum ${v.momentum.ifEmpty { "–" }}")
            if (p != null) {
                sb.append(if (p.wide) "\nZona indicativa ${px(min(p.zoneLow, p.zoneHigh))} a ${px(max(p.zoneLow, p.zoneHigh))}"
                    else "\nAlvo indicativo ${px(p.target)} (zona ${px(min(p.zoneLow, p.zoneHigh))} a ${px(max(p.zoneLow, p.zoneHigh))})")
                sb.append(" · ${p.barsLow}–${p.barsHigh} candles · alvo antes do stop em ${Math.round(p.probability * 100)}% do histórico (não é lucro depois do custo)")
            } else if (v.unavailable.isNotEmpty()) sb.append('\n').append(v.unavailable)
        }
        info.oput(sb)
        val hadIntel = intel.hasContent
        runCatching { intel.bind(v, tier == FULL, LiveState.offset(System.currentTimeMillis()).takeIf { btc && !it.isNaN() } ?: 0.0, clock(v.time)) }
        if (hadIntel != intel.hasContent) requestLayout()
        council(v.council)
        blockHas = o == null && v.blocked.isNotEmpty(); blockedTv.oput(if (blockHas) "Entradas bloqueadas: ${v.blocked}" else "")
        headTv.oput(if (tier == FULL) cap("PORQUÊ", head) else head)

        // ---- full tier: chart, consensus, clock, level, session record, latency trail, auditor, history ----
        val ckey = chartKeyOf(v); if (!chartBound || ckey != chartKey) { chartBound = true; chartKey = ckey; chart.bind(v, btc) }
        hasCons = c != null; bar.set(c?.score?.toFloat() ?: Float.NaN)
        val mb = SpannableStringBuilder()
        capInto(mb, "CONFIANÇA"); mb.append("Nível ").append(v.level.label)
        if (c != null) { mb.append(" · ").append(c.agree.toString()).append("% de ").append(c.voters.toString()).append(" especialistas do mesmo lado")
            if (c.divergence.isNotEmpty()) mb.append(" · divergem: ").append(c.divergence.joinToString(", ")) }
        mb.append("\nConcordância não é chance de acerto.")
        val mh = v.measuredHit
        if (mh != null) mb.append(" Medido neste nível (").append(mh.label).append(", custo 6,40): alvo antes do stop em ").append(String.format(O_BR, "%.1f%%", mh.share * 100)).append(" de ").append(String.format(O_BR, "%,d", mh.n))
            .append(" operações; para empatar precisava de ").append(String.format(O_BR, "%.1f%%", mh.breakEven * 100)).append(".")
        else mb.append(" Histórico deste nível: não medido para ").append(v.symbol).append(".")
        val r = v.record
        mb.append('\n'); capInto(mb, "SESSÃO"); mb.append(r.ops.toString()).append(" operações · ").append(r.wins.toString()).append(" com ganho · ").append(r.targets.toString()).append(" no alvo · ")
            .append(r.stops.toString()).append(" no stop · líquido ").append(osigned(r.net, btc)).append(" (virtual, custo ").append(if (v.cost > 0.0) String.format(O_BR, "%.2f", v.cost) else "não informado").append(")")
        val l0 = mb.length; mb.append("\nAtualizado ").append(clock(v.time))
        if (cm != null) { val tot = cm.totalLatency; mb.append(" · do evento à tela: ").append(if (tot >= 0L) "$tot ms" else "–") }
        mb.setSpan(ForegroundColorSpan(th.muted), l0, mb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        metaHas = true; meta.oput(mb)
        val wis = mv?.wisdom ?: emptyList(); auditHas = v.audit.isNotEmpty() || wis.isNotEmpty() || mv != null
        if (auditHas) { val ab = StringBuilder()
            if (mv != null) ab.append("PARTES  ").append(mv.voices.joinToString(" · ") { it.name + (if (it.dir > 0) " ▲" else if (it.dir < 0) " ▼" else " •") })
            for (w in wis) { if (ab.isNotEmpty()) ab.append('\n'); ab.append("Núcleo: ").append(w) }
            for (a in v.audit) { if (ab.isNotEmpty()) ab.append('\n'); ab.append("Auditor: ").append(a) }; audit.oput(ab) } else audit.oput("")
        if (tier == FULL) salasBlock(mv?.voices?.firstOrNull { it.name == "Salas" }?.detail ?: "") else if (salasHas) { salasHas = false; salasView = null; salas.oput("") }          // only the full size has room for it: nothing is built for a block that is not shown
        history(v.history)
        blocks((if (councilHas) 256 else 0) or (if (salasHas) 128 else 0) or 1 or (if (hasOp) 2 else 0) or (if (blockHas) 4 else 0) or (if (chart.hasContent) 8 else 0) or (if (hasCons) 16 else 0) or (if (auditHas) 32 else 0) or (if (histN > 0) 64 else 0))
        updateLoop()
    }

    /**
     * The "Salas" block: per room the side, the weighted buy × sell, the strongest surviving vote of that side with what its assistant reviewer
     * found in favour, and the first reservation; then how many pairs have data, how many reviewers have a vote to review, the measured
     * evaluation time and the state of the data. Information only. The texts are rebuilt when the reading changes and at most once a second
     * (they make the engine write the reviews of the votes with a side); main thread only.
     */
    /** The Super Salas block. Guarded: its texts are built lazily from the reading, and a failure there must cost this block only, never the window. */
    private fun salasBlock(voice: String) { runCatching { salasBlockNow(voice) }.onFailure { salasHas = false; salasView = null; salas.oput("") } }
    private fun salasBlockNow(voice: String) {
        val s = sup; if (s == null) { if (salasHas) { salasHas = false; salasView = null; salas.oput("") }; return }
        val now = System.currentTimeMillis(); val late = s.stale || now - s.at > 15_000
        if (salasHas && late == salasLate && ((s.view === salasView && voice == salasVoice) || now - salasAt < 1000)) return
        salasView = s.view; salasLate = late; salasAt = now; salasVoice = voice; salasHas = true
        val v = s.view; val sb = StringBuilder(600)
        if (late) sb.append("DADOS ATRASADOS (leitura das ").append(clock(s.at)).append(") · ")
        sb.append(if (s.alerts) "SALAS (definem os alertas das salas)\n" else "SALAS (informação, não é sinal)\n").append(v.label).append(if (v.early) " · leitura antecipada" else if (v.confirmed) " · candle fechado" else "").append(" · ").append(v.context.label)
        if (voice.isNotEmpty()) sb.append("\nVoz das salas: ").append(voice)
        var data = 0; var active = 0
        for (r in v.rooms) {
            for (p in r.pairs) { if (p.available) data++; if (p.verdict != Verdict.NO_VOTE) active++ }
            val side = if (r.dir != 0) r.dir else if (r.buy > r.sell) 1 else if (r.sell > r.buy) -1 else 0
            sb.append('\n').append(r.name).append(if (r.dir > 0) " ▲ " else if (r.dir < 0) " ▼ " else " • ").append(String.format(O_BR, "%.1f×%.1f", r.buy, r.sell))
            // "I-07 Momentum (3 candles…): texto" -> "I-07: texto"; the rule itself is on the rooms screen
            (if (side > 0) r.evidenceBuy else if (side < 0) r.evidenceSell else emptyList()).firstOrNull()?.let { e -> sb.append(if (side > 0) " · compra: " else " · venda: ").append(e.substringBefore(' ')).append(": ").append(e.substringAfter("): ")) }
            r.objections.firstOrNull()?.let { e -> sb.append(" · ressalva: ").append(e.substringBefore(' ')).append(": ").append(e.substringAfter(": ").ifEmpty { "sem texto" }) }
        }
        sb.append('\n').append(data).append(" de ").append(v.rooms.sumOf { it.pairs.size }).append(" pares com dados · ").append(active).append(" assistentes revisando um voto · avaliação em ").append(s.evalMicros).append(" µs · ")
            .append(if (late) "leitura antiga" else if (v.closed) "candle fechado" else "candle em formação")
        salas.oput(sb)
    }

    /** The council block; rebuilt only when the engine hands a new reading. Stances are coloured, a prophet that does not speak says why. */
    private fun council(cv: CouncilView?) {
        if (cv === councilView) return
        councilView = cv; councilHas = cv != null; if (cv == null) { councilTv.oput(""); return }
        val sb = SpannableStringBuilder()
        capInto(sb, "INTÉRPRETES · ${cv.favor} a favor · ${cv.contra} contra · ${cv.neutral} neutros")
        if (cv.veto.isNotEmpty()) { val a = sb.length; sb.append("Veto: ").append(cv.veto).append('\n'); sb.setSpan(ForegroundColorSpan(Theme.EXIT), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        for (n in cv.interpreters) { val a = sb.length
            val c = when (n.stance) { CouncilStance.FAVOR -> if (cv.side < 0) cols.sell else cols.buy; CouncilStance.CONTRA -> Theme.EXIT; else -> th.muted }
            sb.append(when (n.stance) { CouncilStance.FAVOR -> "● "; CouncilStance.CONTRA -> "✕ "; else -> "○ " }).append(n.name)
            sb.setSpan(ForegroundColorSpan(c), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(StyleSpan(Typeface.BOLD), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append(": ").append(n.text).append('\n') }
        capInto(sb, "PROFETAS · contagens do passado, não previsão")
        for (p in cv.prophets) { val a = sb.length; sb.append(p.who.label); sb.setSpan(StyleSpan(Typeface.BOLD), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (p.available) { sb.append(": ").append(p.text)
                if (p.unstable) sb.setSpan(ForegroundColorSpan(Theme.REVERSAL), a, a + p.who.label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            else { sb.append(": ").append(p.why.ifEmpty { "não medido" }); sb.setSpan(ForegroundColorSpan(th.muted), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            sb.append('\n') }
        while (sb.isNotEmpty() && sb[sb.length - 1] == '\n') sb.delete(sb.length - 1, sb.length)
        councilTv.oput(sb)
    }

    /** Section caption (accent, bold) on its own line, then [body]. */
    private fun cap(label: String, body: CharSequence): CharSequence { val sb = SpannableStringBuilder(); capInto(sb, label); sb.append(body); return sb }
    private fun capInto(sb: SpannableStringBuilder, label: String) { val a = sb.length; sb.append(label)
        sb.setSpan(ForegroundColorSpan(th.accent), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(StyleSpan(Typeface.BOLD), a, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.append('\n') }

    /** Delay of stamp [s] after the exchange event [e]; "–" when either was not measured (never estimated). */
    private fun delta(e: Long, s: Long) = if (e > 0L && s > 0L) (if (s >= e) "+" else "") + (s - e) + " ms" else "–"

    /** Rebuilt only when the newest message changed; rows are reused. Command messages are bold in the command's colour. */
    private fun history(l: List<OracleMessage>) {
        val n = min(MAX_ROWS, l.size); val hk = if (n == 0) 0L else l[0].time * 31 + l[0].text.hashCode() + l.size * 1_000_003L
        if (hk == histKey && n == histN) return
        histKey = hk; histN = n
        for (i in 0 until n) { val m = l[i]
            val row = (histBox.getChildAt(i) as TextView?) ?: tv(10f, false, th.text).also { it.maxLines = 3; it.ellipsize = TextUtils.TruncateAt.END; it.setLineSpacing(context.dp(1.5f), 1f); histBox.addView(it, lp(if (i == 0) 0 else 6)) }
            val sb = SpannableStringBuilder(); sb.append(clock(m.time)); sb.setSpan(ForegroundColorSpan(th.muted), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append("  "); val s = sb.length; sb.append(if (m.text.length > ROW_CHARS) m.text.substring(0, ROW_CHARS).trimEnd() + "…" else m.text)
            if (m.command != OracleCommand.NENHUM) { sb.setSpan(ForegroundColorSpan(cmdColor(m.command)), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            row.text = sb; row.oshow(true) }
        for (i in n until histBox.childCount) histBox.getChildAt(i).oshow(false)
    }

    /**
     * Decides the size tier from the real window size. The band is always there. Tiny bar: band + one line.
     * Compact and full: the six numbers of the operation stay fixed under the band and everything else (reason, reading,
     * chart, confidence, session, rooms, parts, history) is one scrolling column, most important first: nothing is dropped
     * for lack of room. The Super Salas block is built in the full size only.
     */
    private fun plan(w: Int, h: Int) {
        val iw = w - paddingLeft - paddingRight; val ih = h - paddingTop - paddingBottom; if (iw <= 0 || ih <= 0) return
        val wd = w / den; val hd = h / den
        val t = if (hd < 120f || wd < 200f) TINY else if (hd >= 300f && wd >= 240f) FULL else COMPACT
        if (t != tier) { tier = t
            if (t == TINY) band.mode(context.osp(15f, sc), 1, context.dp(3f)) else band.mode(context.osp(19f, sc), if (t == FULL) 2 else 1, context.dp(6f))          // one line in the middle size: the result line under it stays on screen
            column.forceLayout(); if (started) main.post { if (!minimized) render(cur) } }          // some texts depend on the size tier; a Handler, not View.post: it must run even before the window is attached
        val exact = MeasureSpec.makeMeasureSpec(iw, MeasureSpec.EXACTLY); val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        fun mh(v: View, top: Int): Int { v.measure(exact, free); return v.measuredHeight + context.dpi(top) }
        val rest = ih - mh(header, 0) - mh(band, BAND_TOP)
        if (t == TINY) { line.oshow(rest >= mh(line, 3)); grid.oshow(false); scroll.oshow(false); return }
        line.oshow(false); grid.oshow(hasOp); scroll.oshow(true)
        councilTv.oshow(councilHas); intel.oshow(intel.hasContent); info.oshow(infoHas); blockedTv.oshow(blockHas); headTv.oshow(true); chart.oshow(chart.hasContent); bar.oshow(hasCons)
        meta.oshow(metaHas); audit.oshow(auditHas); salas.oshow(t == FULL && salasHas); histCap.oshow(histN > 0); histBox.oshow(histN > 0); disclaimer.oshow(true)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        if (!minimized && MeasureSpec.getMode(ws) != MeasureSpec.UNSPECIFIED && MeasureSpec.getMode(hs) != MeasureSpec.UNSPECIFIED) plan(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs))
        super.onMeasure(ws, hs)
    }

    /** Thin circuit traces in the window margins, scaled by the theme's decor (none for the minimalist theme). */
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh); circuit.rewind(); val d = context.dp(1f)
        if (th.decor <= 0f || h < 200 * d) return
        val y = h * 0.34f; circuit.moveTo(4 * d, y); circuit.lineTo(4 * d, y + 46 * d); circuit.lineTo(7 * d, y + 50 * d); circuit.lineTo(7 * d, y + 84 * d); circuit.addCircle(7 * d, y + 86 * d, 1.5f * d, Path.Direction.CW)
        val x = w * 0.18f; circuit.moveTo(x, h - 4 * d); circuit.lineTo(x + 40 * d, h - 4 * d); circuit.lineTo(x + 44 * d, h - 7 * d); circuit.lineTo(w * 0.6f, h - 7 * d); circuit.addCircle(w * 0.6f + 2 * d, h - 7 * d, 1.5f * d, Path.Direction.CW)
        if (th.decor >= 1f) { val ry = h * 0.55f; circuit.moveTo(w - 4 * d, ry); circuit.lineTo(w - 4 * d, ry + 60 * d); circuit.lineTo(w - 7 * d, ry + 64 * d); circuit.lineTo(w - 7 * d, ry + 90 * d) }
    }
    override fun onDraw(c: Canvas) { super.onDraw(c); if (!minimized && th.decor > 0f) c.drawPath(circuit, trace) }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT; const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val MAX_ROWS = 12; const val PULSE_MS = 700L; const val WAITING = "Aguardando a primeira leitura…"
        const val TINY = 0; const val COMPACT = 1; const val FULL = 2; const val BAND_TOP = 3
        const val LINE_CHARS = 40; const val ROW_CHARS = 160; const val FRESH_MS = 5000L
        const val A_BUY = 1; const val A_SELL = 2; const val A_EXIT = 3; const val A_WARN = 4; const val A_TARGET = 5
    }
}
