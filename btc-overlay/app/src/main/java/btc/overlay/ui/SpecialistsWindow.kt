package btc.overlay.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Advice
import btc.engine.DurationEstimate
import btc.engine.Opinion
import btc.engine.OpinionChange
import btc.engine.SpecialistPanel
import btc.engine.Specialists
import btc.overlay.PanelTheme
import btc.overlay.Prefs
import btc.overlay.SignalColors
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Shared helpers. Every drawing below is driven by real fields of the panel; null / unavailable
// data is always drawn empty or grey, never as a filled bar, ring or colour.
// ---------------------------------------------------------------------------------------------

private const val AA = Paint.ANTI_ALIAS_FLAG
private const val GREY = 0xFF64748B.toInt()
/** Panel size; nothing below assumes a fixed number of specialists. */
private const val N = Specialists.COUNT
/** Two-letter marks of the specialists (index = id - 1), used on the consensus graphic; ids beyond the table get "•". */
private val INITIALS = arrayOf("Te", "Mo", "Vo", "PA", "Ro", "Re", "Vl", "Li", "Fx", "Es", "In", "Ca", "₿", "Au", "Ri", "E2", "R2", "S3", "Ac", "MR", "VW", "Pv", "F2", "Ex", "Sq")
private fun initials(i: Int) = if (i < INITIALS.size) INITIALS[i] else "•"
private val SPECIALTY = arrayOf("Direção de curtíssimo prazo", "Aceleração e desaceleração", "Confirmação por volume", "Leitura do preço e contexto",
    "Rompimentos válidos", "Exaustão e reversões", "Expansão, compressão e perigo", "Varreduras e livro de ofertas", "Ordens agressoras",
    "Topos e fundos", "Consenso ponderado", "Padrões de candles", "Derivativos e liquidações", "Spread, horário e volatilidade", "Proteção de capital (veto)")
private fun specialty(id: Int) = if (id in Specialists.SCALPERS) "Scalping M1 de período curto" else SPECIALTY.getOrElse(id - 1) { "" }
private val NUM = Array(N + 1) { it.toString() }
private val BUCKETS = arrayOf("1–2", "2–3", "3–5", "5–8", "8+")

/** [color] with alpha 0..255. */
private fun a(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha shl 24)
private fun word(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
private fun Context.sp(v: Float, scale: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics) * scale
private fun TextView.put(s: CharSequence) { if (!TextUtils.equals(text, s)) text = s }

/** Runs [f] from 0 to 1 over [ms] (cancelling [old]); with animations off the final value is applied at once. */
private fun tween(on: Boolean, ms: Long, old: ValueAnimator?, f: (Float) -> Unit): ValueAnimator? {
    old?.cancel()
    if (!on) { f(1f); return null }
    return ValueAnimator.ofFloat(0f, 1f).apply { duration = ms; addUpdateListener { f(it.animatedValue as Float) }; start() }
}

/**
 * The second floating icon. The ring is split into buy / neutral / sell arcs (plus a faint grey arc for
 * specialists without data) by the real head-count; the centre prints the buy and sell counts.
 */
class SpecialistsIcon(ctx: Context, private val prefs: Prefs) : View(ctx) {
    private val fill = Paint(AA); private val arc = Paint(AA).apply { style = Paint.Style.STROKE }
    private val txt = Paint(AA).apply { textAlign = Paint.Align.CENTER; typeface = Theme.BOLD }
    private val box = RectF(); private val n = IntArray(4); private var total = N; private var has = false; private var overall = 0; private var label = NUM[N]
    private var th = prefs.theme; private var cols = prefs.colors; private var animOn = prefs.animLevel > 0
    private var angle = 0f; private var scan: ValueAnimator? = null

    fun set(p: SpecialistPanel?) {
        th = prefs.theme; cols = prefs.colors; animOn = prefs.animLevel > 0; alpha = prefs.iconAlpha / 100f
        var b = 0; var ne = 0; var s = 0; var m = 0
        if (p != null) for (o in p.opinions) { if (!o.available) m++ else if (o.dir > 0) b++ else if (o.dir < 0) s++ else ne++ }
        if (has != (p != null) || b != n[0] || ne != n[1] || s != n[2] || m != n[3]) label = if (p != null) "$b▲ $s▼" else NUM[N]
        has = p != null; n[0] = b; n[1] = ne; n[2] = s; n[3] = m; total = maxOf(1, b + ne + s + m); overall = p?.overall ?: 0
        scanner(); invalidate()
    }

    /** The only perpetual animation of the icon: a slow, faint arc. It carries no data and is off at animLevel 0. */
    private fun scanner() {
        val want = animOn && isAttachedToWindow
        if (want && scan == null) scan = ValueAnimator.ofFloat(0f, 360f).apply { duration = 9000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { val v = it.animatedValue as Float; if (kotlin.math.abs(v - angle) >= 3f) { angle = v; invalidate() } }; start() }   // about 13 redraws a second, not 60
        else if (!want && scan != null) { scan?.cancel(); scan = null }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); scanner() }
    override fun onDetachedFromWindow() { scan?.cancel(); scan = null; super.onDetachedFromWindow() }

    private fun color(g: Int) = when (g) { 0 -> cols.buy; 1 -> th.muted; 2 -> cols.sell; else -> a(GREY, 90) }

    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) / 2f; val cx = width / 2f; val cy = height / 2f; val sw = r * 0.14f
        fill.color = th.surface; c.drawCircle(cx, cy, r - 1f, fill)
        arc.strokeWidth = sw; box.set(cx - r + sw, cy - r + sw, cx + r - sw, cy + r - sw)
        if (!has) { arc.color = a(GREY, 90); c.drawCircle(cx, cy, r - sw, arc) } else {
            var start = -90f
            for (g in 0..3) { val sweep = n[g] * 360f / total; if (sweep > 0f) { arc.color = color(g); c.drawArc(box, start + 1f, maxOf(1f, sweep - 2f), false, arc) }; start += sweep }
        }
        if (scan != null) { arc.strokeWidth = r * 0.04f; arc.color = a(th.accent, 110); val q = r * 0.3f
            box.set(cx - r + q, cy - r + q, cx + r - q, cy + r - q); c.drawArc(box, angle, 50f, false, arc) }
        txt.color = if (!has) th.muted else if (overall > 0) cols.buy else if (overall < 0) cols.sell else th.text
        txt.textSize = r * 0.4f; c.drawText(label, cx, cy + r * 0.08f, txt)
        txt.color = th.muted; txt.textSize = r * 0.24f; c.drawText("ESPEC.", cx, cy + r * 0.46f, txt)
    }
}

/** Consensus graphic: a COMPRA | NEUTRO | VENDA bar whose widths are head-counts, and the specialists of each group wired to the centre. */
private class ConsensusView(ctx: Context, private val th: PanelTheme, private val cols: SignalColors, sc: Float, private val animOn: Boolean) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.sp(9f, sc); private val barH = 20f * d
    private val p = Paint(AA); private val line = Paint(AA).apply { style = Paint.Style.STROKE; strokeWidth = d }
    private val txt = Paint(AA).apply { typeface = Theme.BOLD }
    private val clip = Path(); private val grp = IntArray(N) { 3 }; private val order = IntArray(N) { it }; private val n = IntArray(4); private var total = N
    private val from = FloatArray(4); private val to = FloatArray(4); private val cur = FloatArray(4)
    private var overall = 0; private var has = false; private var miss = ""; private var run: ValueAnimator? = null

    /** [g] = group of the first [count] specialists by id - 1: 0 buy, 1 neutral, 2 sell, 3 no data. Skips when nothing changed. */
    fun set(g: IntArray, count: Int, ov: Int) {
        var same = has && ov == overall && count == total; for (i in 0 until count) if (g[i] != grp[i]) same = false
        if (same) return
        has = true; overall = ov; total = count; n.fill(0); for (i in 0 until count) { grp[i] = g[i]; n[g[i]]++ }
        var k = 0; for (gi in 0..3) for (i in 0 until count) if (grp[i] == gi) order[k++] = i
        miss = if (n[3] > 0) "hachurado: ${n[3]} sem dados" else ""
        for (i in 0..3) { from[i] = cur[i]; to[i] = n[i] / maxOf(1, total).toFloat() }
        run = tween(animOn, 300, run) { t -> for (i in 0..3) cur[i] = from[i] + (to[i] - from[i]) * t; invalidate() }
    }

    private fun color(g: Int) = when (g) { 0 -> cols.buy; 1 -> th.muted; 2 -> cols.sell; else -> GREY }
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, ws), (ts * 2 + barH + 62f * d).toInt())
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { clip.rewind(); clip.addRoundRect(0f, ts + 4f * d, w.toFloat(), ts + 4f * d + barH, 6f * d, 6f * d, Path.Direction.CW) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val top = ts + 4f * d; val bot = top + barH
        txt.textSize = ts; txt.textAlign = Paint.Align.LEFT; txt.color = cols.buy; c.drawText("COMPRA", 0f, ts, txt)
        txt.textAlign = Paint.Align.CENTER; txt.color = th.muted; c.drawText("NEUTRO", w / 2f, ts, txt)
        txt.textAlign = Paint.Align.RIGHT; txt.color = cols.sell; c.drawText("VENDA", w, ts, txt)
        txt.textAlign = Paint.Align.CENTER; txt.textSize = ts * 1.25f
        c.save(); c.clipPath(clip); p.color = a(th.muted, 28); c.drawRect(0f, top, w, bot, p)
        var x = 0f
        for (g in 0..3) { val sw = cur[g] * w; if (sw > 0.5f) {
            if (g == 3) { p.color = a(GREY, 60); c.drawRect(x, top, x + sw, bot, p); line.color = a(th.muted, 120)
                c.save(); c.clipRect(x, top, x + sw, bot); var hx = x - barH; while (hx < x + sw) { c.drawLine(hx, bot, hx + barH, top, line); hx += 6f * d }; c.restore() }
            else { p.color = a(color(g), if (g == 1) 130 else 255); c.drawRect(x, top, x + sw - d, bot, p) }
            if (sw > ts * 1.6f) { txt.color = if (g == 3) th.text else th.surface; c.drawText(NUM[n[g]], x + sw / 2f, top + barH / 2f + ts * 0.45f, txt) }
        }; x += sw }
        c.restore()
        // specialists of each group under their own segment, wired to the hub (no wire for "no data")
        val r = minOf(8f * d, w / maxOf(1, total) * 0.46f); val named = r >= 5.5f * d; val dy = bot + 6f * d + r; val hx = w / 2f; val hy = dy + r + 24f * d
        txt.textSize = r * 0.95f; x = 0f; var k = 0
        for (g in 0..3) { val sw = cur[g] * w; val cnt = n[g]; val col = color(g)
            for (j in 0 until cnt) { val id = order[k++]; val cx = x + (j + 0.5f) / cnt * sw
                if (g != 3) { line.color = a(col, 90); c.drawLine(cx, dy + r, hx, hy, line) }
                p.color = a(col, 45); c.drawCircle(cx, dy, r, p); line.color = col; c.drawCircle(cx, dy, r - d / 2f, line)
                if (named) { txt.color = if (g == 3) th.muted else th.text; c.drawText(initials(id), cx, dy + r * 0.34f, txt) } }
            x += sw }
        p.color = if (overall > 0) cols.buy else if (overall < 0) cols.sell else GREY; c.drawCircle(hx, hy, 4f * d, p)
        line.color = a(p.color, 110); c.drawCircle(hx, hy, 7f * d, line)
        if (miss.isNotEmpty()) { txt.textSize = ts * 0.9f; txt.textAlign = Paint.Align.RIGHT; txt.color = th.muted; c.drawText(miss, w, height - 2f * d, txt) }
    }
}

/** Five duration buckets (M1 candles). Filled cells = most likely range, thin underline = expected range. Empty without an estimate. */
private class DurationScale(ctx: Context, private val th: PanelTheme, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.sp(9f, sc)
    private val p = Paint(AA); private val txt = Paint(AA).apply { textAlign = Paint.Align.CENTER; typeface = Theme.MEDIUM; textSize = ts }
    private var lo = -1; private var hi = -1; private var elo = -1; private var ehi = -1
    /** Bucket of a range start (a value on a shared edge belongs to the bucket it opens). */
    private fun first(v: Int) = if (v < 2) 0 else if (v < 3) 1 else if (v < 5) 2 else if (v < 8) 3 else 4
    /** Bucket of a range end (a value on a shared edge belongs to the bucket it closes). */
    private fun last(v: Int) = if (v <= 2) 0 else if (v <= 3) 1 else if (v <= 5) 2 else if (v <= 8) 3 else 4
    fun set(e: DurationEstimate?) {
        val a = if (e == null) -1 else first(e.likelyLo); val b = if (e == null) -1 else maxOf(a, last(e.likelyHi))
        val ea = if (e == null) -1 else first(e.lo); val eb = if (e == null) -1 else maxOf(ea, last(e.hi))
        if (a == lo && b == hi && ea == elo && eb == ehi) return
        lo = a; hi = b; elo = ea; ehi = eb; invalidate()
    }
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, ws), (ts + 26f * d).toInt())
    override fun onDraw(c: Canvas) {
        val gap = 3f * d; val cw = (width - gap * 4) / 5f
        for (i in 0..4) { val l = i * (cw + gap); val on = lo >= 0 && i in lo..hi
            p.color = if (on) th.accent else a(th.muted, 40); c.drawRoundRect(l, 0f, l + cw, 12f * d, 3f * d, 3f * d, p)
            txt.color = if (on) th.text else th.muted; c.drawText(BUCKETS[i], l + cw / 2f, 22f * d + ts, txt) }
        if (elo >= 0) { p.color = a(th.accent, 130); c.drawRect(elo * (cw + gap), 15f * d, ehi * (cw + gap) + cw, 17f * d, p) }
    }
}

/** Three-step meter: [set] lights 0..3 steps in [color]. */
private class Steps(ctx: Context, private val off: Int) : View(ctx) {
    private val p = Paint(AA); private var n = 0; private var color = off
    fun set(steps: Int, col: Int) { if (steps != n || col != color) { n = steps; color = col; invalidate() } }
    override fun onDraw(c: Canvas) { val g = width * 0.08f; val sw = (width - 2 * g) / 3f; val r = height / 2f
        for (i in 0..2) { p.color = if (i < n) color else off; c.drawRoundRect(i * (sw + g), 0f, i * (sw + g) + sw, height.toFloat(), r, r, p) } }
}

/** Intensity bar of one specialist (0..100 of its own evidence; not a probability). Negative value = no data = empty. */
private class BarView(ctx: Context, private val th: PanelTheme, sc: Float, private val animOn: Boolean) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.sp(8.5f, sc)
    private val p = Paint(AA); private val txt = Paint(AA).apply { typeface = Theme.MEDIUM; textSize = ts; fontFeatureSettings = Theme.TNUM }
    private var value = -1; private var shown = 0f; private var color = GREY; private var label = "—"; private var run: ValueAnimator? = null
    fun set(v: Int, col: Int) {
        if (v == value && col == color) return
        val from = shown; val to = v.coerceIn(0, 100) / 100f; val moved = v != value
        value = v; color = col; label = if (v < 0) "—" else "$v/100"
        if (moved) run = tween(animOn, 300, run) { t -> shown = from + (to - from) * t; invalidate() } else invalidate()
    }
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, ws), (ts + 9f * d).toInt())
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val r = 2f * d
        txt.textAlign = Paint.Align.LEFT; txt.color = th.muted; c.drawText("INTENSIDADE", 0f, ts, txt)
        txt.textAlign = Paint.Align.RIGHT; txt.color = if (value < 0) th.muted else th.text; c.drawText(label, w, ts, txt)
        p.color = a(th.muted, 40); c.drawRoundRect(0f, h - 4f * d, w, h, r, r, p)
        if (shown > 0f) { p.color = color; c.drawRoundRect(0f, h - 4f * d, w * shown, h, r, r, p) } }
}

/** Confidence ring: arc = measured share of past calls that paid after costs. Negative = never measured = empty ring. */
private class RingView(ctx: Context, private val track: Int, private val color: Int) : View(ctx) {
    private val p = Paint(AA).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }; private val box = RectF(); private var v = -1f
    fun set(x: Float) { if (x != v) { v = x; invalidate() } }
    override fun onDraw(c: Canvas) { val sw = width * 0.16f; p.strokeWidth = sw; box.set(sw, sw, width - sw, height - sw)
        p.color = track; c.drawOval(box, p); if (v > 0f) { p.color = color; c.drawArc(box, -90f, 360f * v.coerceAtMost(1f), false, p) } }
}

/** Small line-art avatar, one glyph per specialist id, tinted with the specialist's real stance colour. */
private class Avatar(ctx: Context, private val id: Int) : View(ctx) {
    private val pen = Paint(AA).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(AA).apply { typeface = Theme.BOLD; textAlign = Paint.Align.CENTER }
    private val path = Path(); private var tint = GREY
    fun tint(c: Int) { if (c != tint) { tint = c; invalidate() } }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val s = minOf(w, h).toFloat(); path.rewind(); pen.strokeWidth = s * 0.06f; txt.textSize = s * 0.46f
        fun m(v: Float) = (0.5f + (v - 0.5f) * 0.66f) * s
        fun ln(vararg v: Float) { path.moveTo(m(v[0]), m(v[1])); var i = 2; while (i < v.size) { path.lineTo(m(v[i]), m(v[i + 1])); i += 2 } }
        fun box(l: Float, t: Float, r: Float, b: Float) = path.addRect(m(l), m(t), m(r), m(b), Path.Direction.CW)
        when (id) {
            1 -> { ln(.1f, .85f, .4f, .55f, .55f, .68f, .88f, .2f); ln(.62f, .2f, .88f, .2f, .88f, .46f) }                       // trend line with arrow
            2 -> for (k in 0..2) { val x = .12f + k * .26f; ln(x, .2f, x + .24f, .5f, x, .8f) }                                 // chevrons (speed)
            3 -> { ln(.18f, .88f, .18f, .6f); ln(.4f, .88f, .4f, .4f); ln(.62f, .88f, .62f, .62f); ln(.84f, .88f, .84f, .12f) }  // volume bars
            4 -> { ln(.5f, .05f, .5f, .28f); ln(.5f, .72f, .5f, .95f); box(.32f, .28f, .68f, .72f) }                            // candle
            5 -> { box(.08f, .45f, .58f, .9f); ln(.34f, .66f, .9f, .1f); ln(.64f, .1f, .9f, .1f, .9f, .36f) }                   // breakout box
            6 -> { path.moveTo(m(.25f), m(.9f)); path.lineTo(m(.25f), m(.42f)); path.arcTo(m(.25f), m(.14f), m(.75f), m(.7f), 180f, 180f, false)
                path.lineTo(m(.75f), m(.8f)); ln(.56f, .62f, .75f, .84f, .94f, .62f) }                                          // U-turn
            7 -> ln(.04f, .62f, .24f, .22f, .44f, .78f, .64f, .22f, .84f, .78f, .96f, .5f)                                      // zig-zag wave
            8 -> { path.moveTo(m(.5f), m(.06f)); path.cubicTo(m(.14f), m(.5f), m(.16f), m(.94f), m(.5f), m(.94f))
                path.cubicTo(m(.84f), m(.94f), m(.86f), m(.5f), m(.5f), m(.06f)); ln(.32f, .68f, .68f, .68f) }                  // droplet with a layer
            9 -> { ln(.3f, .9f, .3f, .12f); ln(.12f, .32f, .3f, .12f, .48f, .32f); ln(.7f, .1f, .7f, .88f); ln(.52f, .68f, .7f, .88f, .88f, .68f) } // opposing arrows
            10 -> ln(.06f, .9f, .3f, .9f, .3f, .64f, .54f, .64f, .54f, .38f, .78f, .38f, .78f, .12f, .96f, .12f)                // stair steps
            11 -> { path.addCircle(m(.5f), m(.5f), .38f * .66f * s, Path.Direction.CW); ln(.5f, .12f, .5f, .26f); ln(.5f, .74f, .5f, .88f)
                ln(.12f, .5f, .26f, .5f); ln(.74f, .5f, .88f, .5f); ln(.5f, .5f, .7f, .3f) }                                    // dial with grid ticks
            12 -> { ln(.3f, .15f, .3f, .9f); box(.16f, .4f, .44f, .74f); ln(.7f, .05f, .7f, .92f); box(.56f, .2f, .84f, .62f) } // two candles
            in Specialists.SCALPERS -> { ln(.6f, .04f, .22f, .56f, .5f, .56f, .4f, .96f, .78f, .44f, .5f, .44f); path.close() }                         // lightning bolt (scalper)
            15 -> { path.moveTo(m(.5f), m(.04f)); path.lineTo(m(.88f), m(.2f)); path.lineTo(m(.88f), m(.5f)); path.cubicTo(m(.88f), m(.76f), m(.64f), m(.9f), m(.5f), m(.97f))
                path.cubicTo(m(.36f), m(.9f), m(.12f), m(.76f), m(.12f), m(.5f)); path.lineTo(m(.12f), m(.2f)); path.close() }  // shield
        }
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        pen.color = a(tint, 70); c.drawCircle(s / 2f, s / 2f, s / 2f - pen.strokeWidth, pen); pen.color = tint
        if (id == 13 || id == 14) { txt.color = tint; c.drawText(if (id == 13) "₿" else "Au", s / 2f, s / 2f + txt.textSize * 0.36f, txt) } else c.drawPath(path, pen)
    }
}

/** Track of the last opinion changes, oldest to newest; node colour = opinion it changed to, incoming segment = opinion it left. */
private class TrackView(ctx: Context, private val th: PanelTheme, private val cols: SignalColors, sc: Float) : View(ctx) {
    private val d = resources.displayMetrics.density; private val ts = ctx.sp(8.5f, sc); private val fmt = SimpleDateFormat("HH:mm", Locale.US)
    private val p = Paint(AA); private val txt = Paint(AA).apply { textAlign = Paint.Align.CENTER; typeface = Theme.BOLD; fontFeatureSettings = Theme.TNUM }
    private val time = arrayOf("", "", "", ""); private val from = IntArray(4); private val to = IntArray(4); private var n = 0
    fun set(l: List<OpinionChange>) { n = minOf(4, l.size); for (i in 0 until n) { val c = l[l.size - n + i]; time[i] = fmt.format(Date(c.time)); from[i] = c.from; to[i] = c.to }; invalidate() }
    private fun col(dir: Int) = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.muted
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, ws), (ts * 2 + 28f * d).toInt())
    override fun onDraw(c: Canvas) {
        if (n == 0) return
        val seg = width.toFloat() / n; val y = ts + 12f * d; txt.textSize = minOf(ts, seg / 4.4f); p.strokeWidth = 2f * d
        for (i in 0 until n) { val cx = seg * (i + 0.5f); val newest = i == n - 1; val r = (if (newest) 5.5f else 4f) * d
            p.style = Paint.Style.STROKE; p.color = a(col(from[i]), 160); c.drawLine(if (i == 0) 0f else cx - seg, y, cx, y, p)
            if (newest) { p.color = th.text; p.strokeWidth = d; c.drawCircle(cx, y, r + 3f * d, p); p.strokeWidth = 2f * d }
            p.style = Paint.Style.FILL; p.color = th.surface; c.drawCircle(cx, y, r + d, p); p.color = col(to[i]); c.drawCircle(cx, y, r, p)
            txt.color = col(to[i]); c.drawText(word(to[i]), cx, ts, txt)
            txt.color = if (newest) th.text else th.muted; c.drawText(time[i], cx, y + 12f * d + ts, txt) }
    }
}

/** Corner resize glyph (the service attaches the touch listener). */
private class GripView(ctx: Context, color: Int) : View(ctx) {
    private val p = Paint(AA).apply { this.color = color; strokeWidth = 1.6f * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); for (i in 1..3) { val k = i * 0.2f + 0.1f; c.drawLine(w * (1f - k), h * 0.88f, w * 0.88f, h * (1f - k), p) } }
}

/** Header divider; with [on] (animLevel >= 2) a faint segment slides along it while the view is attached and shown. Decorative only. */
private class ScanLine(ctx: Context, private val base: Int, private val glow: Int, private val on: Boolean) : View(ctx) {
    private val p = Paint(); private var t = 0f; private var run: ValueAnimator? = null
    private fun sync(attached: Boolean) {
        val want = on && attached && isShown
        if (want && run == null) run = ValueAnimator.ofFloat(-0.2f, 1f).apply { duration = 5000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { val v = it.animatedValue as Float; if (kotlin.math.abs(v - t) >= 0.02f) { t = v; invalidate() } }; start() }
        else if (!want && run != null) { run?.cancel(); run = null; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); sync(true) }
    override fun onDetachedFromWindow() { sync(false); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); sync(isAttachedToWindow) }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); p.color = base; c.drawRect(0f, 0f, w, h, p)
        if (run != null) { p.color = glow; c.drawRect(t * w, 0f, (t + 0.2f) * w, h, p) } }
}

/** Lays the cards out in 1 column, or 2 once the grid is about 340dp wide (a 360dp window); rows take the height of their tallest card. */
private class CardGrid(ctx: Context) : ViewGroup(ctx) {
    private val d = resources.displayMetrics.density; private val gap = (6 * d).toInt(); private val rowH = IntArray(N + 1); private var cols = 1
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); cols = if (w >= 340 * d) 2 else 1; val cw = (w - gap * (cols - 1)) / cols
        val cs = MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY); val us = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED); var total = 0; var i = 0
        while (i < childCount) { var rh = 0; for (k in 0 until cols) if (i + k < childCount) { val ch = getChildAt(i + k); ch.measure(cs, us); rh = maxOf(rh, ch.measuredHeight) }
            rowH[i / cols] = rh; total += rh + gap; i += cols }
        setMeasuredDimension(w, maxOf(0, total - gap))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cw = (width - gap * (cols - 1)) / cols; var y = 0; var i = 0
        while (i < childCount) { val rh = rowH[i / cols]; for (k in 0 until cols) if (i + k < childCount) getChildAt(i + k).layout(k * (cw + gap), y, k * (cw + gap) + cw, y + rh); y += rh + gap; i += cols }
    }
}

/**
 * SPECIALISTS WINDOW: the floating command centre opened by the second icon. It shows the [SpecialistPanel]
 * computed by the engine from real data: consensus graphic, duration statistics, divergences, the opinion
 * timeline and one card per specialist (tap to expand). The view tree is built once; [set] only touches what changed.
 */
class SpecialistsWindow(ctx: Context, private val prefs: Prefs, onClose: () -> Unit) : FrameLayout(ctx), FloatWindow {
    private val th = prefs.theme; private val cols = prefs.colors; private val sc = prefs.textScale / 100f
    private val animOn = prefs.animLevel > 0; private val showDur = prefs.specDurations
    private val cardFill = if (th.surface2 == th.surface) a(th.text, 10) else th.surface2
    private val title = tv(10f, true, th.muted).apply { letterSpacing = 0.08f }; private val opinion = tv(15f, true, th.muted)
    private val lead = LinearLayout(ctx).apply { addView(title); addView(opinion) }
    private val btnMin = ctl("–") { onMinimize?.invoke() }; private val btnSize = ctl("⤢") { onCycleSize?.invoke() }
    private val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(lead, LinearLayout.LayoutParams(0, WRAP, 1f)); addView(btnMin); addView(btnSize); addView(ctl("✕") { onClose() }) }
    private val scan = ScanLine(ctx, a(th.muted, 50), a(th.accent, 200), prefs.animLevel >= 2)
    private val waiting = tv(12f, false, th.muted).apply { text = "Aguardando dados reais suficientes para analisar." }
    private val consensus = ConsensusView(ctx, th, cols, sc, animOn); private val why = tv(10.5f, false, th.muted)
    private val durLikely = tv(17f, true, th.text); private val durExpCap = cap("INTERVALO ESPERADO (TRAÇO FINO NA ESCALA)"); private val durExpected = tv(13f, true, th.text)
    private val durScale = DurationScale(ctx, th, sc); private val durSteps = Steps(ctx, a(th.muted, 50)); private val durRisk = tv(11f, true, th.text); private val durWhy = tv(10.5f, false, th.muted)
    private val durRiskRow = row(durSteps, 40, 8, durRisk)
    private val divCard = tv(11f, false, th.text).apply { pad(10, 8); background = plate(a(Theme.REVERSAL, 30), Theme.REVERSAL) }
    private val track = TrackView(ctx, th, cols, sc); private val trackText = tv(10.5f, false, th.muted)
    private val headCap = cap("MENSAGEM DOS SCALPERS"); private val headTv = tv(14f, true, th.text); private val headBg = plate(cardFill, a(th.muted, 90))
    private val headCard = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; pad(10, 9); background = headBg; addView(headCap); addView(headTv, lp(3)) }
    private val grid = CardGrid(ctx); private val scalpGrid = CardGrid(ctx)
    private val cards = Array(N) { Card(it + 1).also { c -> (if (it + 1 in Specialists.SCALPERS) scalpGrid else grid).addView(c) } }
    private val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false }
    private val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val circuit = Path(); private val trace = Paint(AA).apply { style = Paint.Style.STROKE; strokeWidth = ctx.dp(1f); color = a(th.accent, (70 * th.decor).toInt()) }
    private val grp = IntArray(N); private var last: SpecialistPanel? = null; private var started = false
    private var headKey = -1; private var headSym = ""; private var nb = 0; private var ns = 0; private var tlN = -1; private var tlT = 0L; private var tlOverall = 0

    override val handle: View = header
    override val grip: View = GripView(ctx, a(th.muted, 200))
    override var onMinimize: (() -> Unit)? = null
    override var onCycleSize: (() -> Unit)? = null
    override var minimized: Boolean = false
        set(v) { if (field != v) { field = v; applyMinimized() } }

    init {
        setWillNotDraw(false); alpha = prefs.panelAlpha.coerceAtLeast(70) / 100f
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(th.surface2, th.surface)).apply { cornerRadius = ctx.dp(16f); setStroke(ctx.dpi(1), a(th.accent, 70)) }
        setPadding(ctx.dpi(10), ctx.dpi(6), ctx.dpi(10), ctx.dpi(8))
        val durCard = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; pad(10, 9); background = plate(cardFill, a(th.accent, 170))
            addView(cap("DURAÇÃO MAIS PROVÁVEL")); addView(durLikely, lp(2)); addView(durExpCap, lp(7)); addView(durExpected, lp(2))
            addView(cap("ESCALA EM CANDLES M1"), lp(8)); addView(durScale, lp(4)); addView(durRiskRow, lp(8)); addView(durWhy, lp(6))
            addView(tv(10f, false, th.muted).apply { text = "Faixa histórica de sinais semelhantes; não é garantia." }, lp(6)) }
        content.apply { addView(headCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = ctx.dpi(10) })
            addView(cap("CONSENSO DOS $N ESPECIALISTAS")); addView(consensus, lp(5)); addView(why, lp(2)); addView(durCard, lp(10)); addView(divCard, lp(8))
            addView(cap("LINHA DO TEMPO DA OPINIÃO"), lp(10)); addView(track, lp(4)); addView(trackText, lp(4))
            if (scalpGrid.childCount > 0) { addView(cap("SCALPERS M1"), lp(12)); addView(scalpGrid, lp(5)) }
            addView(cap("ESPECIALISTAS DE ANÁLISE"), lp(12)); addView(grid, lp(5)) }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ctx.dpi(8), 0, ctx.dpi(22)); addView(waiting); addView(content) }
        scroll.addView(body, LayoutParams(MATCH, WRAP))
        column.addView(header); column.addView(scan, LinearLayout.LayoutParams(MATCH, ctx.dpi(1)).apply { topMargin = ctx.dpi(4) }); column.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        addView(column, LayoutParams(MATCH, MATCH)); addView(grip, LayoutParams(ctx.dpi(26), ctx.dpi(26), Gravity.BOTTOM or Gravity.END))
        applyMinimized(); set(null, emptyList())
    }

    // ---- small builders ----
    private fun tv(size: Float, bold: Boolean, color: Int) = TextView(context).apply { textSize = size * sc; typeface = if (bold) Theme.BOLD else Theme.REGULAR; setTextColor(color); includeFontPadding = false }
    private fun cap(s: String) = tv(8.5f, true, th.muted).apply { text = s; letterSpacing = 0.1f }
    private fun ctl(s: String, f: () -> Unit) = tv(16f, true, th.text).apply { text = s; gravity = Gravity.CENTER; minWidth = context.dpi(30); setPadding(context.dpi(6), context.dpi(6), context.dpi(6), context.dpi(6)); setOnClickListener { f() } }
    private fun lp(top: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = context.dpi(top) }
    private fun View.pad(h: Int, v: Int) = setPadding(context.dpi(h), context.dpi(v), context.dpi(h), context.dpi(v))
    private fun plate(fill: Int, stroke: Int) = GradientDrawable().apply { cornerRadius = context.dp(10f); setColor(fill); setStroke(context.dpi(1), stroke) }
    /** Horizontal row: a fixed [w]x[h] dp graphic followed by a wrapping text. */
    private fun row(g: View, w: Int, h: Int, t: TextView) = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(g, LinearLayout.LayoutParams(context.dpi(w), context.dpi(h))); addView(t, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = context.dpi(6) }) }
    private fun sig(dir: Int) = if (dir > 0) cols.buy else if (dir < 0) cols.sell else th.muted
    /** Colour of a scalper advice: exit / caution = warning, enter / add = the direction [dir] it refers to, stop = accent, the rest muted. */
    private fun adviceColor(k: Advice?, dir: Int) = when (k) { Advice.SAIR -> Theme.EXIT; Advice.CUIDADO -> Theme.REVERSAL
        Advice.ENTRAR, Advice.ADICIONAR -> if (dir == 0) th.text else sig(dir); Advice.STOP -> th.accent; else -> th.muted }

    /** Pill mode shows only the header ("ESPECIALISTAS · COMPRA · 9▲ 3▼") and lets the window wrap it. */
    private fun applyMinimized() {
        val m = minimized; val vis = if (m) GONE else VISIBLE
        scroll.visibility = vis; scan.visibility = vis; grip.visibility = vis; btnSize.visibility = vis; btnMin.text = if (m) "+" else "–"
        lead.orientation = if (m) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL; lead.gravity = Gravity.CENTER_VERTICAL
        title.maxLines = if (m) 1 else 2; opinion.maxLines = if (m) 1 else 2
        column.layoutParams = LayoutParams(if (m) WRAP else MATCH, if (m) WRAP else MATCH)
        headKey = -1; header(last)
    }

    private fun header(p: SpecialistPanel?) {
        val key = if (p == null) 0 else 1 + (p.overall + 1) + nb * 4 + ns * 4096
        if (key == headKey && (p == null || p.symbol == headSym)) return
        headKey = key; headSym = p?.symbol ?: ""
        title.put(if (minimized) "ESPECIALISTAS · " else if (p == null) "ESPECIALISTAS" else "ESPECIALISTAS · ${p.symbol}")
        opinion.put(if (p == null) "AGUARDANDO" else "${p.overallLabel} · $nb▲ $ns▼"); opinion.setTextColor(if (p == null) th.muted else if (p.overall == 0) th.text else sig(p.overall))
    }

    /** Called about once a second. Compares with the previous panel and updates only the parts whose data changed. */
    fun set(p: SpecialistPanel?, changes: List<OpinionChange>) {
        if (p == null) {
            if (started && last == null) return
            started = true; last = null; tlN = -1; nb = 0; ns = 0; waiting.visibility = VISIBLE; content.visibility = GONE; header(null); return
        }
        val prev = last; last = p; started = true
        if (prev == null) { waiting.visibility = GONE; content.visibility = VISIBLE }
        grp.fill(3); nb = 0; ns = 0
        val count = minOf(N, p.opinions.size)
        for (o in p.opinions) { if (o.id !in 1..N) continue
            grp[o.id - 1] = if (!o.available) 3 else if (o.dir > 0) 0 else if (o.dir < 0) 2 else 1
            if (o.available && o.dir > 0) nb++ else if (o.available && o.dir < 0) ns++ }
        header(p); consensus.set(grp, count, p.overall)
        if (prev == null || prev.headline != p.headline || prev.headlineAdvice != p.headlineAdvice || prev.overall != p.overall) {
            headCard.visibility = if (p.headline.isEmpty()) GONE else VISIBLE; headTv.put(p.headline)
            val hc = adviceColor(p.headlineAdvice, p.overall); headTv.setTextColor(if (p.headlineAdvice == null) th.text else hc); headBg.setColor(a(hc, 30)); headBg.setStroke(context.dpi(1), a(hc, 190)) }
        if (prev == null || prev.why != p.why || prev.dataQuality != p.dataQuality) why.text = "${p.why}\nQualidade dos dados: ${p.dataQuality}% dos indicadores com dado real."
        if (prev == null || prev.duration != p.duration || prev.symbol != p.symbol) duration(p)
        if (prev == null || prev.divergences != p.divergences) { divCard.visibility = if (p.divergences.isEmpty()) GONE else VISIBLE
            if (p.divergences.isNotEmpty()) divCard.text = "⚠ DIVERGÊNCIAS\n" + p.divergences.joinToString("\n") { "• $it" } }
        val lt = if (changes.isEmpty()) 0L else changes[changes.size - 1].time
        if (changes.size != tlN || lt != tlT || p.overall != tlOverall) { tlN = changes.size; tlT = lt; tlOverall = p.overall; timeline(p, changes) }
        for (o in p.opinions) if (o.id in 1..N) cards[o.id - 1].bind(o, o.available && o.dir != 0 && p.overall != 0 && o.dir != p.overall)
    }

    private fun duration(p: SpecialistPanel) {
        val e = p.duration; val vis = if (e == null) GONE else VISIBLE
        durLikely.text = e?.likely ?: "Sem base estatística para ${p.symbol}"; durLikely.setTextColor(if (e == null) th.muted else th.text)
        durExpCap.visibility = vis; durExpected.visibility = vis; durRiskRow.visibility = vis; durWhy.visibility = vis; durScale.set(e)
        if (e == null) { durSteps.set(0, GREY); return }
        durExpected.text = e.expected; durWhy.text = "Base: ${e.why} (${e.samples} sinais)"
        val lvl = e.reversalRisk.ordinal; durSteps.set(lvl + 1, if (lvl == 0) Theme.WAIT else if (lvl == 1) Theme.REVERSAL else Theme.EXIT)
        durRisk.text = "Risco de inversão: ${e.reversalRisk.risk}"
    }

    private fun timeline(p: SpecialistPanel, changes: List<OpinionChange>) {
        if (changes.isEmpty()) { track.visibility = GONE; trackText.text = "Opinião ${p.overallLabel} desde o início desta sessão"; return }
        val l = changes.takeLast(4); track.visibility = VISIBLE; track.set(l)
        val fmt = SimpleDateFormat("HH:mm", Locale.US); val sb = SpannableStringBuilder()
        for (i in l.indices.reversed()) { val c = l[i]; val start = sb.length
            sb.append(fmt.format(Date(c.time))).append("  ").append(word(c.from)).append(" → ").append(word(c.to)).append(" · ").append(c.why)
            if (i == l.size - 1) sb.setSpan(ForegroundColorSpan(th.text), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (i > 0) sb.append("\n") }
        trackText.text = sb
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

    /** One specialist. Built once; [bind] returns immediately when the opinion and its divergence flag are unchanged. */
    private inner class Card(private val id: Int) : LinearLayout(context) {
        private val avatar = Avatar(context, id); private val name = tv(12f, true, th.text); private val chip = tv(9f, true, th.text).apply { pad(7, 3); letterSpacing = 0.06f }
        private val chipBg = GradientDrawable().apply { cornerRadius = context.dp(20f) }; private val durTv = tv(10f, false, th.muted).apply { gravity = Gravity.END }
        private val bar = BarView(context, th, sc, animOn); private val ring = RingView(context, a(th.muted, 60), th.text); private val confTv = tv(9.5f, false, th.muted)
        private val advChip = tv(8.5f, true, th.text).apply { letterSpacing = 0.06f }; private val msg = tv(11f, true, th.text)
        private val msgBg = GradientDrawable().apply { cornerRadius = context.dp(7f) }
        private val msgBox = LinearLayout(context).apply { orientation = VERTICAL; pad(7, 5); background = msgBg; visibility = GONE; addView(advChip); addView(msg, lp(2)) }
        private val arg = tv(10.5f, false, th.text); private val detail = tv(10.5f, false, th.muted).apply { visibility = GONE }
        private val bg = plate(cardFill, a(th.muted, 45)); private val fx = GradientDrawable().apply { cornerRadius = context.dp(10f); setColor(th.text); alpha = 0 }
        private var last: Opinion? = null; private var div = false; private var open = false; private var flash: ValueAnimator? = null

        init {
            orientation = VERTICAL; pad(9, 8); background = bg; foreground = fx; chip.background = chipBg; arg.maxLines = 3; arg.ellipsize = TextUtils.TruncateAt.END
            val names = LinearLayout(context).apply { orientation = VERTICAL; addView(name); addView(tv(9.5f, false, th.muted).apply { text = specialty(id) }, lp(1)) }
            addView(LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(avatar, LayoutParams(context.dpi(30), context.dpi(30))); addView(names, LayoutParams(0, WRAP, 1f).apply { leftMargin = context.dpi(7) }) })
            addView(LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(chip); addView(durTv, LayoutParams(0, WRAP, 1f).apply { leftMargin = context.dpi(6) }) }, lp(7)); addView(msgBox, lp(7))
            addView(bar, lp(7)); addView(row(ring, 16, 16, confTv), lp(6)); addView(arg, lp(6)); addView(detail, lp(6))
            setOnClickListener { open = !open; detail.visibility = if (open) VISIBLE else GONE; arg.maxLines = if (open) Int.MAX_VALUE else 3; last?.let { if (open) detail.text = describe(it) } }
        }

        fun bind(o: Opinion, diverge: Boolean) {
            val prev = last; if (o == prev && diverge == div) return
            last = o; div = diverge
            val veto = o.veto && id == Specialists.RISK; val c = if (!o.available) GREY else if (veto) Theme.EXIT else sig(o.dir)
            name.put(o.title); chip.put(if (veto) "NÃO OPERAR" else o.stance); chip.setTextColor(if (o.available) c else th.muted); chipBg.setColor(a(c, 40)); chipBg.setStroke(context.dpi(1), a(c, 150))
            avatar.tint(c); bar.set(if (o.available) o.intensity else -1, c); alpha = if (o.available) 1f else 0.55f
            val cf = if (o.available) o.confidence else null; ring.set(cf?.toFloat() ?: -1f)
            confTv.put(if (!o.available) "sem dados" else if (cf != null) "acerto medido ${Math.round(cf * 100)}% · ${o.confidenceN} chamadas" else if (o.dir == 0) "sem chamada direcional" else "sem calibração")
            arg.put(if (!o.available) o.reading.ifEmpty { "sem dados" } else o.pros.firstOrNull() ?: o.reading.ifEmpty { "sem leitura clara" })
            // scalper message: shown only when the engine sent one; never synthesised here
            val hasMsg = o.available && o.message.isNotEmpty(); msgBox.visibility = if (hasMsg) VISIBLE else GONE
            if (hasMsg) { val ac = adviceColor(o.advice, o.dir); msg.put(o.message); advChip.put(o.advice?.label ?: ""); advChip.visibility = if (o.advice == null) GONE else VISIBLE
                advChip.setTextColor(if (ac == th.muted) th.text else ac); msgBg.setColor(a(ac, 34)); msgBg.setStroke(context.dpi(1), a(ac, 150)) }
            durTv.put(if (showDur && o.available && o.duration != null) "≈ ${o.duration!!.likely}" else "")
            // real states only: veto (risk desk), opposite side to the overall opinion, or plain
            if (veto) bg.setStroke(context.dpi(2), Theme.EXIT) else if (diverge) bg.setStroke(context.dpi(1), Theme.REVERSAL, context.dp(5f), context.dp(3f)) else bg.setStroke(context.dpi(1), a(th.muted, 45))
            if (open) detail.text = describe(o)
            if (animOn && prev != null && (prev.available != o.available || prev.dir != o.dir)) flash = tween(true, 600, flash) { t -> fx.alpha = ((1f - t) * 90).toInt() }
        }

        private fun describe(o: Opinion): CharSequence {
            val sb = StringBuilder("Leitura: ").append(o.reading.ifEmpty { "sem leitura clara" })
            if (!o.available) return sb
            if (o.pros.isNotEmpty()) sb.append("\nA favor: ").append(o.pros.joinToString("; "))
            if (o.cons.isNotEmpty()) sb.append("\nContra: ").append(o.cons.joinToString("; "))
            if (o.dir != 0) sb.append("\nConfiança calibrada: ").append(o.confidence?.let { "${Math.round(it * 100)}% das ${o.confidenceN} chamadas passadas terminaram com lucro depois do custo" } ?: "sem histórico para calibrar")
            if (o.invalidation.isNotEmpty()) sb.append("\nInvalida se: ").append(o.invalidation.joinToString("; "))
            if (showDur && o.dir != 0) sb.append("\nDuração: ").append(o.duration?.let { "mais provável ${it.likely} · esperado ${it.expected}" } ?: "sem histórico")
            if (div) sb.append("\nDiverge da opinião geral do painel.")
            return sb
        }
    }

    private companion object { const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT; const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT }
}
