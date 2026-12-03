package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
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
import android.text.style.RelativeSizeSpan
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
import btc.engine.OracleMessage
import btc.engine.OracleState
import btc.engine.OracleView
import btc.overlay.PanelTheme
import btc.overlay.Prefs
import btc.overlay.SignalColors
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ---------------------------------------------------------------------------------------------
// Helpers of the oracle window. Everything drawn below comes from real fields of [OracleView];
// with no projection nothing that looks like one is drawn.
// ---------------------------------------------------------------------------------------------

private const val O_AA = Paint.ANTI_ALIAS_FLAG
private val O_BR = Locale("pt", "BR")

/** [color] with alpha 0..255. */
private fun oa(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)
private fun Context.osp(v: Float, scale: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics) * scale
private fun TextView.oput(s: CharSequence) { if (!TextUtils.equals(text, s)) text = s }
private fun View.oshow(on: Boolean) { val v = if (on) View.VISIBLE else View.GONE; if (visibility != v) visibility = v }
private fun oprice(x: Double) = if (x.isNaN()) "–" else String.format(O_BR, "%,.2f", x)
private fun opct(x: Double) = if (x.isNaN()) "–" else String.format(O_BR, "%.2f%%", x)

/**
 * The oracle's own mark: a prism holding an eye, with a scanning arc around it. Frame and arc use the theme
 * accent, the pupil the colour of the current state. [angle] and [pulse] are driven by the window's loop.
 */
private class OracleAvatar(ctx: Context, private val accent: Int) : View(ctx) {
    private val pen = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(O_AA); private val prism = Path(); private val eye = Path(); private val box = RectF()
    var tint = accent; var angle = -90f
    /** 0 = no pulse, otherwise progress 0..1 of the new-message ring. */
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
 * Projection chart. Solid line = observed closes; dashed line = statistical projection to the target at the
 * right edge; band = target zone; dotted line = invalidation level; small dots = how the target moved.
 * Without a projection only the observed path and the reason text are drawn.
 */
private class OracleChart(ctx: Context, private val th: PanelTheme, private val cols: SignalColors, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.osp(9f, sc)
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
    private var lo = 0.0; private var hi = 0.0
    private var sPrice = ""; private var sTarget = ""; private var sTargetShort = ""
    private var msg = ""; private var msgLayout: StaticLayout? = null

    /** true when there is anything real to draw. */
    var hasContent = false; private set

    fun bind(v: OracleView?) {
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
            sTarget = if (wide) "zona ${oprice(zLo)}–${oprice(zHi)} · $dist" else "alvo ${oprice(target)} · $dist"
            sTargetShort = if (wide) "zona · $dist" else "alvo · $dist"
        }
        if (a > b) { a = 0.0; b = 0.0 }
        if (b - a <= 0.0) { val e = max(abs(b) * 1e-4, 1e-9); a -= e; b += e }
        lo = a; hi = b
        sPrice = if (v == null || v.price.isNaN()) "" else oprice(v.price)
        val m = if (v == null || p != null) "" else v.unavailable
        if (m != msg) { msg = m; layoutMsg() }
        hasContent = n > 0 || has || msg.isNotEmpty()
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
        if (bot - top < 6f * d || (n == 0 && !has)) return
        val span = hi - lo; val col = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.muted
        val xNow = if (has) w * 0.6f else w - 4f * d
        fun y(v: Double) = (bot - (v - lo) / span * (bot - top)).toFloat()

        if (has) {
            val yA = y(zHi); val yB = y(zLo)
            pFill.color = oa(col, 40); c.drawRect(xNow, yA, w, yB, pFill)
            pLine.strokeWidth = d; pLine.color = oa(col, 110); c.drawLine(xNow, yA, w, yA, pLine); c.drawLine(xNow, yB, w, yB, pLine)
            val yI = y(inv); aux.rewind(); aux.moveTo(0f, yI); aux.lineTo(w, yI); c.drawPath(aux, pDot)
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

        // labels: price and target share one edge (top when the target is above), "invalida" sits on the other side
        val up = !has || dir >= 0; val edge = if (up) ts + 1f * d else h - 3f * d
        var wP = if (sPrice.isEmpty()) 0f else txt.measureText(sPrice)
        if (has) {
            var st = sTarget; var wT = txt.measureText(st)
            if (wT + wP + 10f * d > w) { st = sTargetShort; wT = txt.measureText(st) }
            if (wT + wP + 10f * d > w) wP = 0f
            if (wT <= w) label(c, st, w - wT, edge, col)
            val yI = y(inv); val wI = txt.measureText("invalida")
            val base = if (up) min(h - 3f * d, yI + ts + 2f * d) else max(ts + 1f * d, yI - 4f * d)
            label(c, "invalida", min(xNow + 4f * d, w - wI), base, Theme.EXIT)
        }
        if (wP > 0f && wP <= w) label(c, sPrice, 0f, edge, th.text)
    }

    private companion object { const val MAX_P = 60; const val MAX_T = 12 }
}

/**
 * ORACLE WINDOW: the spokesman of the specialists. A small message window that shows the [OracleView] built
 * by the engine: the current state, the most important message, a chart of the statistical projection, its
 * numbers, the consensus and the message history. It adapts to whatever size the service gives it by hiding
 * lower-priority blocks; [set] returns at once when the content did not change.
 */
class OracleWindow(ctx: Context, private val prefs: Prefs, onClose: () -> Unit) : FrameLayout(ctx), FloatWindow {
    private val th = prefs.theme; private val cols = prefs.colors; private val sc = prefs.textScale / 100f
    private val anim = prefs.animLevel.coerceIn(0, 3); private val den = ctx.resources.displayMetrics.density
    private val hhmmss = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val avatar = OracleAvatar(ctx, th.accent)
    private val title = tv(10f, true, th.muted).apply { text = "ORÁCULO"; letterSpacing = 0.08f; one() }
    private val pillChipBg = chipBg(); private val pillChip = tv(8.5f, true, th.muted).apply { letterSpacing = 0.05f; one(); pad(6, 3); background = pillChipBg; maxWidth = ctx.dpi(150) }
    private val pillHead = tv(11.5f, true, th.text).apply { one(); maxWidth = ctx.dpi(180) }
    private val btnMin = ctl("–") { onMinimize?.invoke() }; private val btnSize = ctl("⤢") { onCycleSize?.invoke() }; private val btnClose = ctl("✕") { onClose() }
    private val row1 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(avatar, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)))
        addView(title, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dpi(6) })
        addView(pillChip, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dpi(6) })
        addView(pillHead, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dpi(6); rightMargin = ctx.dpi(2) })
        addView(btnMin); addView(btnSize); addView(btnClose) }
    private val chipBg = chipBg(); private val chip = tv(8.5f, true, th.muted).apply { letterSpacing = 0.05f; one(); pad(7, 3); background = chipBg }
    private val symbol = tv(9.5f, true, th.muted).apply { one() }
    private val chipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(FrameLayout(ctx).apply { addView(chip, LayoutParams(WRAP, WRAP)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(symbol, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dpi(6) }) }
    private val header = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(row1); addView(chipRow, lp(1)) }
    private val divider = View(ctx).apply { setBackgroundColor(oa(th.muted, 50)) }
    private val headline = tv(13.5f, true, th.text).apply { ellipsize = TextUtils.TruncateAt.END; maxLines = 4 }
    private val chart = OracleChart(ctx, th, cols, sc)
    private val stats = tv(10.5f, false, th.text).apply { maxLines = 5; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(ctx.dp(1.5f), 1f) }
    private val bar = OracleScoreBar(ctx, th, cols)
    private val histBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, ctx.dpi(12), ctx.dpi(16)) }
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(histBox, LayoutParams(MATCH, WRAP)) }
    private val disclaimer = tv(8.5f, false, th.muted).apply { text = "Projeção estatística de movimentos passados parecidos. Não é garantia."; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        setPadding(0, 0, ctx.dpi(16), 0) }
    private val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val circuit = Path(); private val trace = Paint(O_AA).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1f); color = oa(th.accent, (70 * th.decor).toInt()) }

    // ---- what set() cached ----
    private var cur: OracleView? = null; private var started = false; private var key = 0L
    private var headTime = 0L; private var histKey = 0L; private var histN = 0; private var statsHas = false; private var hasCons = false
    private var headLines = 4; private var natText: CharSequence = ""; private var natW = -1; private var natN = 1

    override val handle: View = header
    override val grip: View = OracleGrip(ctx, oa(th.muted, 200))
    override var onMinimize: (() -> Unit)? = null
    override var onCycleSize: (() -> Unit)? = null
    override var minimized: Boolean = false
        set(v) { if (field != v) { field = v; applyMinimized() } }

    // ---- the one animation loop: scanning arc (speed = |consensus score|) and the new-message pulse ----
    private var running = false; private var speed = 0f; private var pulseStart = 0L; private var tPrev = 0L
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running) return
            val now = SystemClock.uptimeMillis(); val dt = (now - tPrev).coerceIn(0L, 250L); tPrev = now
            avatar.angle = (avatar.angle + speed * dt / 1000f) % 360f
            if (pulseStart != 0L) { val t = (now - pulseStart) / PULSE_MS.toFloat(); if (t >= 1f) { pulseStart = 0L; avatar.pulse = 0f } else avatar.pulse = max(0.01f, t) }
            avatar.invalidate()
            if (speed <= 0f && pulseStart == 0L) { running = false; return }
            // 10 / 15 / 20 fps by animLevel (30 during the short pulse); never more than about a fifth of the main thread
            Choreographer.getInstance().postFrameCallbackDelayed(this, maxOf(if (pulseStart != 0L) 33L else if (anim >= 3) 50L else if (anim == 2) 66L else 100L, avatar.drawMs * 4))
        }
    }

    init {
        setWillNotDraw(false); alpha = prefs.oracleAlpha.coerceIn(30, 100) / 100f
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(th.surface2, th.surface)).apply { cornerRadius = ctx.dp(16f); setStroke(ctx.dpi(1), oa(th.accent, 70)) }
        setPadding(ctx.dpi(10), ctx.dpi(5), ctx.dpi(10), ctx.dpi(8))
        column.addView(header); column.addView(divider, LinearLayout.LayoutParams(MATCH, ctx.dpi(1)).apply { topMargin = ctx.dpi(3) })
        column.addView(headline, lp(5)); column.addView(chart, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = ctx.dpi(5) })
        column.addView(stats, lp(5)); column.addView(bar, LinearLayout.LayoutParams(MATCH, ctx.dpi(4)).apply { topMargin = ctx.dpi(4) })
        column.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = ctx.dpi(6) }); column.addView(disclaimer, lp(3))
        addView(column, LayoutParams(MATCH, MATCH)); addView(grip, LayoutParams(ctx.dpi(26), ctx.dpi(26), Gravity.BOTTOM or Gravity.END))
        applyMinimized(); set(null)
    }

    // ---- small builders ----
    private fun tv(size: Float, bold: Boolean, color: Int) = TextView(context).apply { textSize = size * sc; typeface = if (bold) Theme.BOLD else Theme.REGULAR; setTextColor(color); includeFontPadding = false }
    private fun TextView.one() { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun ctl(s: String, f: () -> Unit) = tv(15f, true, th.text).apply { text = s; gravity = Gravity.CENTER; minWidth = context.dpi(27); setPadding(context.dpi(5), context.dpi(5), context.dpi(5), context.dpi(5)); setOnClickListener { f() } }
    private fun lp(top: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(top) }
    private fun View.pad(h: Int, v: Int) = setPadding(context.dpi(h), context.dpi(v), context.dpi(h), context.dpi(v))
    private fun chipBg() = GradientDrawable().apply { cornerRadius = context.dp(20f) }
    private fun sig(dir: Int) = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.text
    private fun stateColor(s: OracleState, dir: Int) = when (s) {
        OracleState.COMPRA_DEV -> cols.buy; OracleState.VENDA_DEV -> cols.sell
        OracleState.ATIVA, OracleState.BUSCANDO, OracleState.PROXIMO -> sig(dir)
        OracleState.ENFRAQUECENDO, OracleState.INVALIDADA -> Theme.EXIT; OracleState.REVERSAO -> Theme.REVERSAL
        OracleState.ANALISANDO -> th.muted; OracleState.ATUALIZADA -> th.accent }

    /** Pill mode: avatar + state chip + one-line headline + restore control; the window wraps it. */
    private fun applyMinimized() {
        val m = minimized
        title.oshow(!m); pillChip.oshow(m); pillHead.oshow(m); btnSize.oshow(!m); btnClose.oshow(!m); grip.oshow(!m); btnMin.text = if (m) "+" else "–"
        if (m) { chipRow.oshow(false); divider.oshow(false); headline.oshow(false); chart.oshow(false); stats.oshow(false); bar.oshow(false); scroll.oshow(false); disclaimer.oshow(false) }
        else { divider.oshow(true); headline.oshow(true) }      // the rest is decided by plan() from the real size
        column.layoutParams = LayoutParams(if (m) WRAP else MATCH, if (m) WRAP else MATCH)
        requestLayout(); invalidate(); updateLoop()
    }

    private fun updateLoop() {
        val want = isAttachedToWindow && windowVisibility == VISIBLE && isShown && anim > 0 && !minimized && (speed > 0f || pulseStart != 0L)
        if (want == running) return
        running = want; val ch = Choreographer.getInstance(); ch.removeFrameCallback(frame)
        if (want) { tPrev = SystemClock.uptimeMillis(); ch.postFrameCallback(frame) } else { pulseStart = 0L; avatar.pulse = 0f; avatar.invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateLoop() }
    override fun onDetachedFromWindow() { running = false; Choreographer.getInstance().removeFrameCallback(frame); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); updateLoop() }
    override fun onWindowVisibilityChanged(vis: Int) { super.onWindowVisibilityChanged(vis); updateLoop() }

    /** Fingerprint of everything the window shows, with prices rounded to what is displayed. */
    private fun keyOf(v: OracleView): Long {
        var k = 17L
        fun add(x: Long) { k = k * 31 + x }
        fun num(x: Double, m: Double = 100.0) = add(if (x.isNaN()) -1L else Math.round(x * m))
        add(v.symbol.hashCode().toLong()); add(v.state.ordinal.toLong()); num(v.price); add(v.unavailable.hashCode().toLong())
        val h = v.headline; if (h != null) { add(h.time); add(h.text.hashCode().toLong()); add(h.dir.toLong()) } else add(-7)
        val p = v.projection
        if (p != null) { add(p.dir.toLong()); num(p.target); num(p.zoneLow); num(p.zoneHigh); num(p.invalidation); num(p.distancePct); add(p.barsLow.toLong()); add(p.barsHigh.toLong())
            num(p.probability); add(p.reversalRisk.ordinal.toLong()); add(if (p.wide) 1 else 0) } else add(-3)
        val c = v.consensus
        if (c != null) { num(c.score); add(c.agree.toLong()); add(c.voters.toLong()); add(c.dir.toLong()); add(c.divergence.hashCode().toLong()) } else add(-5)
        add(v.history.size.toLong()); if (v.history.isNotEmpty()) { add(v.history[0].time); add(v.history[0].text.hashCode().toLong()) }
        add(v.path.size.toLong()); if (v.path.isNotEmpty()) { num(v.path[v.path.size - 1]); num(v.path[0]) }
        add(v.targetTrail.size.toLong()); if (v.targetTrail.isNotEmpty()) num(v.targetTrail[v.targetTrail.size - 1])
        return k
    }

    /** Called about once a second on the main thread. Returns at once when nothing shown has changed. */
    fun set(v: OracleView?) {
        val al = prefs.oracleAlpha.coerceIn(30, 100) / 100f; if (alpha != al) alpha = al
        if (v == null) {
            if (started && cur == null) return
            started = true; cur = null; key = 0L; headTime = 0L; histKey = 0L; histN = 0; statsHas = false; hasCons = false; speed = 0f
            chip.oput("AGUARDANDO"); pillChip.oput("AGUARDANDO"); paintChip(th.muted); symbol.oput(""); avatar.tint = th.muted; avatar.invalidate()
            headline.oput(WAITING); pillHead.oput(WAITING); chart.bind(null); stats.oput(""); bar.set(Float.NaN)
            for (i in 0 until histBox.childCount) histBox.getChildAt(i).oshow(false)
            requestLayout(); updateLoop(); return
        }
        val k = keyOf(v); if (started && cur != null && k == key) return
        val first = cur == null; started = true; cur = v; key = k
        val p = v.projection; val c = v.consensus; val h = v.headline
        val dir = p?.dir ?: h?.dir ?: c?.dir ?: 0; val col = stateColor(v.state, dir)
        chip.oput(v.state.label); pillChip.oput(v.state.label); paintChip(col); symbol.oput(v.symbol)
        if (avatar.tint != col) { avatar.tint = col; avatar.invalidate() }
        val text = h?.text?.takeIf { it.isNotEmpty() } ?: WAITING
        headline.oput(text); pillHead.oput(text)
        // real events only: a new headline pulses once, the arc turns faster the stronger the consensus
        if (!first && h != null && headTime != 0L && h.time != headTime && anim > 0) pulseStart = SystemClock.uptimeMillis()
        headTime = h?.time ?: 0L
        speed = if (c == null) 0f else 25f + 110f * abs(c.score).toFloat().coerceAtMost(1f)
        chart.bind(v)
        hasCons = c != null; bar.set(c?.score?.toFloat() ?: Float.NaN)
        val sb = StringBuilder()
        if (p != null) {
            sb.append(if (p.wide) "Zona provável ${oprice(min(p.zoneLow, p.zoneHigh))} a ${oprice(max(p.zoneLow, p.zoneHigh))}" else "Alvo ${oprice(p.target)}")
            sb.append("  ·  ").append(p.barsLow).append('–').append(p.barsHigh).append(" candles")
            sb.append("\nChance histórica ").append(Math.round(p.probability * 100)).append("%  ·  Risco de reversão ").append(p.reversalRisk.risk)
        }
        if (c != null) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append("Consenso ").append(c.agree).append("% · ").append(c.voters).append(" especialistas")
            if (c.divergence.isNotEmpty()) sb.append("\nDivergem: ").append(c.divergence.joinToString(", "))
        }
        statsHas = sb.isNotEmpty(); stats.oput(sb)
        history(v.history)
        requestLayout(); updateLoop()
    }

    private fun paintChip(col: Int) {
        chip.setTextColor(col); pillChip.setTextColor(col)
        for (g in arrayOf(chipBg, pillChipBg)) { g.setColor(oa(col, 40)); g.setStroke(context.dpi(1), oa(col, 150)) }
    }

    /** Rebuilt only when the newest message changed; rows are reused. */
    private fun history(l: List<OracleMessage>) {
        val n = min(MAX_ROWS, l.size); val hk = if (n == 0) 0L else l[0].time * 31 + l[0].text.hashCode() + l.size * 1_000_003L
        if (hk == histKey && n == histN) return
        histKey = hk; histN = n
        for (i in 0 until n) { val m = l[i]
            val row = (histBox.getChildAt(i) as TextView?) ?: tv(10.5f, false, th.text).also { it.setLineSpacing(context.dp(1.5f), 1f); histBox.addView(it, lp(if (i == 0) 0 else 7)) }
            val sb = SpannableStringBuilder(); sb.append(hhmmss.format(Date(m.time))); sb.setSpan(ForegroundColorSpan(th.muted), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append("  "); val s = sb.length; sb.append(m.state.label)
            sb.setSpan(ForegroundColorSpan(stateColor(m.state, m.dir)), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(0.82f), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); sb.setSpan(StyleSpan(Typeface.BOLD), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append('\n').append(m.text)
            row.text = sb; row.oshow(true) }
        for (i in n until histBox.childCount) histBox.getChildAt(i).oshow(false)
    }

    /** Lines the headline would take at [w] px, up to 4 (cached). */
    private fun naturalLines(w: Int): Int {
        val t = headline.text
        if (w != natW || !TextUtils.equals(t, natText)) { natW = w; natText = t.toString()
            natN = if (w <= 0 || t.isEmpty()) 1 else StaticLayout.Builder.obtain(t, 0, t.length, headline.paint, w).build().lineCount.coerceIn(1, 4) }
        return natN
    }

    /**
     * Decides, from the real window size, which blocks fit. Priority: header, headline, chart (+ disclaimer),
     * statistics, history. A block that does not fit whole is hidden, never clipped.
     */
    private fun plan(w: Int, h: Int) {
        val iw = w - paddingLeft - paddingRight; val ih = h - paddingTop - paddingBottom; if (iw <= 0 || ih <= 0) return
        val wd = w / den; val hd = h / den; val v = cur
        val exact = MeasureSpec.makeMeasureSpec(iw, MeasureSpec.EXACTLY); val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        chipRow.oshow(hd >= 100f); divider.oshow(true); headline.oshow(true)
        header.measure(exact, free)
        val rest = ih - header.measuredHeight - context.dpi(4)
        val lineH = headline.lineHeight; val nat = naturalLines(iw); val gap = context.dpi(7)
        fun headH(n: Int) = n * lineH + gap
        val tiny = hd < 120f || wd < 200f; val large = !tiny && hd >= 300f && wd >= 240f
        val proj = v?.projection != null
        var showChart = !tiny && chart.hasContent; var showStats = large && statsHas; var showHist = large && histN > 0
        var n = min(nat, if (large) 4 else 3)
        val chartMin = context.dpi(52); val histMin = context.dpi(64)
        var discH = 0; var statsH = 0
        if (showChart && proj) { disclaimer.measure(exact, free); discH = disclaimer.measuredHeight + context.dpi(3) }
        if (showStats) { stats.measure(exact, free); statsH = stats.measuredHeight + context.dpi(5) + (if (hasCons) context.dpi(8) else 0) }
        fun need() = headH(n) + (if (showChart) chartMin + context.dpi(5) + discH else 0) + (if (showStats) statsH else 0) + (if (showHist) histMin + context.dpi(6) else 0)
        while (need() > rest && n > 2) n--
        if (need() > rest) showHist = false
        if (need() > rest) showStats = false
        while (need() > rest && n > 1) n--
        if (need() > rest) showChart = false
        if (!showChart && !showStats && !showHist) n = min(nat, max(1, (rest - gap) / max(1, lineH)))
        if (n != headLines) { headLines = n; headline.maxLines = n }
        // the last visible text keeps clear of the corner grip
        val padR = if (!showChart && !showStats && !showHist) context.dpi(12) else 0
        if (headline.paddingRight != padR) headline.setPadding(0, 0, padR, 0)
        chart.oshow(showChart); disclaimer.oshow(showChart && proj); stats.oshow(showStats); bar.oshow(showStats && hasCons); scroll.oshow(showHist)
        val cl = chart.layoutParams as LinearLayout.LayoutParams; var ch = 0; var cw = 1f
        if (showChart && showHist) { val flex = rest - headH(n) - discH - (if (showStats) statsH else 0) - context.dpi(11)
            ch = (flex * 0.45f).toInt().coerceIn(chartMin, max(chartMin, min(context.dpi(170), flex - histMin))); cw = 0f }
        if (cl.height != ch || cl.weight != cw) { cl.height = ch; cl.weight = cw; chart.forceLayout(); column.forceLayout() }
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
        const val MAX_ROWS = 40; const val PULSE_MS = 700L; const val WAITING = "Aguardando a primeira leitura…"
    }
}
