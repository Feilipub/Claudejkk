package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import btc.engine.ConnStatus
import btc.engine.Level
import btc.engine.ScalpSignal
import btc.engine.ScalpState
import btc.overlay.PanelMode
import btc.overlay.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the main floating panel displays. [signal] is null until the first analysis. */
class PanelData(val signal: ScalpSignal?, val conn: ConnStatus?, val secondsToClose: Int, val source: String, val lastAlert: String = "",
                /** Latest real M1 candles of the instrument (oldest first, the last one may still be open); empty when there is no data. */
                val recent: List<btc.engine.Candle> = emptyList(),
                /** The operation the rooms are in right now, in one line ("" = none): the same tag is shown on every window. */
                val room: String = "")

/**
 * FLOATING CONTROL CENTER: one Canvas-drawn HUD that adapts to any window size. It holds no logic of
 * its own: every number, bar length, wave amplitude and glow comes from the [ScalpSignal] of the
 * scalping engine, and with no valid signal the gauges are empty, the wave is flat and nothing glows.
 *
 * Strings and geometry are prepared in [apply] / on size change; drawing allocates nothing.
 * Animation is a single Choreographer loop that runs only while attached, visible and `animLevel > 0`.
 */
class SignalPanel(ctx: Context, private val prefs: Prefs) : FrameLayout(ctx), FloatWindow {
    private val den = ctx.resources.displayMetrics.density
    private var th = prefs.theme; private var sc = prefs.colors; private var scale = 1f; private var anim = 0; private var mode = prefs.mode
    private var last: PanelData? = null
    private val hhmmss = SimpleDateFormat("HH:mm:ss", Locale.US); private val br = Locale("pt", "BR")

    // ---- shared, pre-allocated drawing tools ----
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pBg = Paint(Paint.ANTI_ALIAS_FLAG); private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pB = text(true); private val pR = text(false)
    private val tbWarn = TB(text(false)); private val tbReason = TB(text(false)); private val tbInfo1 = TB(text(false)); private val tbInfo2 = TB(text(false))
    private fun text(bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = if (bold) Theme.BOLD else Theme.MEDIUM; fontFeatureSettings = Theme.TNUM }

    // ---- what apply() cached from the real data ----
    private var sSym = ""; private var sPrice = ""; private var sTitle = "AGUARDAR"; private var sCount = ""; private var sCountShort = ""
    private var sStr = "–"; private var sQual = ""; private var sConf = ""; private var sStrLine = ""; private var sDurShort = ""; private var sDurLong = ""
    private var sPress = ""; private var sMom = ""; private var sPill = ""; private var sCompact = ""
    /** Displayed state: 0 waiting, 1 buy, 2 sell, 3 exit. */
    private var key = 0
    private var col = Theme.IDLE; private var valid = false; private var strength = 0; private var secs = 0
    private var pressFrac = 0f; private var pressSide = 0; private var waveLevel = -1; private var waveDir = 0
    private var showStrength = true; private var showCharts = true; private var showCountdown = true
    private var nC = 0; private val cO = FloatArray(MAX_C); private val cH = FloatArray(MAX_C); private val cL = FloatArray(MAX_C); private val cC = FloatArray(MAX_C)
    private var transKind = 0; private var transCol = 0; private var transStart = 0L

    private val hud = Hud(ctx); private val btnMin = Glyph(ctx, 0); private val btnSize = Glyph(ctx, 1)
    override val handle: View get() = hud
    override val grip: View = Glyph(ctx, 2)
    override var onMinimize: (() -> Unit)? = null
    override var onCycleSize: (() -> Unit)? = null
    override var minimized = false
        set(v) { if (field == v) return; field = v; syncChrome() }

    // ---- the one animation loop ----
    private var running = false; private var t0 = SystemClock.uptimeMillis(); private var drawMs = 0L
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!running) return
            hud.invalidate()
            // Frame budget: 10 / 20 / 30 fps by animLevel; a state transition always runs at 30 fps.
            // On a slow device the next frame waits at least four times what the last one cost, so drawing never takes
            // more than about a fifth of the main thread and touches and signals stay responsive.
            Choreographer.getInstance().postFrameCallbackDelayed(this, maxOf(if (transStart != 0L || anim >= 3) 33L else if (anim == 2) 50L else 100L, drawMs * 4))
        }
    }

    init {
        val b = (26 * den).toInt()
        addView(hud, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(btnSize, LayoutParams(b, b, Gravity.TOP or Gravity.END).apply { marginEnd = b })
        addView(btnMin, LayoutParams(b, b, Gravity.TOP or Gravity.END))
        addView(grip, LayoutParams(b, b, Gravity.BOTTOM or Gravity.END))
        btnMin.setOnClickListener { onMinimize?.invoke() }; btnSize.setOnClickListener { onCycleSize?.invoke() }
        restyle()
    }

    /** Alpha is applied per primitive, so a translucent panel never needs an off-screen layer. */
    override fun hasOverlappingRendering() = false

    private fun syncChrome() {
        grip.visibility = if (minimized) GONE else VISIBLE; btnSize.visibility = grip.visibility
        val s = if (minimized) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT
        hud.layoutParams = LayoutParams(s, s)
        (btnMin.layoutParams as LayoutParams).gravity = if (minimized) Gravity.CENTER_VERTICAL or Gravity.END else Gravity.TOP or Gravity.END
        hud.bgDirty = true; btnMin.invalidate(); requestLayout(); updateLoop()
    }

    private fun updateLoop() {
        val want = isAttachedToWindow && windowVisibility == VISIBLE && isShown && anim > 0 && !minimized
        if (want == running) return
        running = want; val ch = Choreographer.getInstance(); ch.removeFrameCallback(frame)
        if (want) { t0 = SystemClock.uptimeMillis(); ch.postFrameCallback(frame) } else { transStart = 0L; hud.invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateLoop() }
    override fun onDetachedFromWindow() { running = false; Choreographer.getInstance().removeFrameCallback(frame); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); updateLoop() }
    override fun onWindowVisibilityChanged(vis: Int) { super.onWindowVisibilityChanged(vis); updateLoop() }

    /** Re-reads the preferences (mode, theme, colours, text size, opacity, animation level, toggles). */
    fun restyle() {
        mode = prefs.mode; th = prefs.theme; sc = prefs.colors; scale = prefs.textScale / 100f; anim = prefs.animLevel.coerceIn(0, 3); alpha = prefs.panelAlpha / 100f
        hud.bgDirty = true; btnMin.invalidate(); btnSize.invalidate(); grip.invalidate()
        val d = last; if (d != null) apply(d) else { hud.relayout(); hud.invalidate() }
        requestLayout(); updateLoop()
    }

    fun colorOf(g: ScalpSignal?): Int = when { g == null || g.blocked.isNotEmpty() -> Theme.IDLE; g.exit -> Theme.EXIT; g.state == ScalpState.COMPRA -> sc.buy; g.state == ScalpState.VENDA -> sc.sell
        g.early != 0 -> Theme.REVERSAL; else -> Theme.IDLE }

    private fun price(x: Double) = if (x.isNaN()) "–" else String.format(br, "%,.2f", x)
    private fun arrow(d: Int) = if (d > 0) "compra" else "venda"
    private fun level(l: Level) = when (l) { Level.BAIXO -> "baixa"; Level.MODERADO -> "moderada"; Level.ELEVADO -> "elevada" }
    private fun conn(c: ConnStatus) = when (c.state) { ConnStatus.State.AO_VIVO -> "ao vivo"; ConnStatus.State.ATRASADO -> "ATRASADO"; ConnStatus.State.RECONECTANDO -> "reconectando"; ConnStatus.State.CONECTANDO -> "conectando" }
    private fun StringBuilder.line(s: String) { if (isNotEmpty()) append('\n'); append(s) }

    /** Caches every string and number the HUD draws. Main thread; called about once a second. */
    fun apply(d: PanelData) {
        last = d; val g = d.signal?.takeIf { it.blocked.isEmpty() }; val raw = d.signal
        valid = g != null; showStrength = prefs.showStrength; showCharts = prefs.showCharts; showCountdown = prefs.showCountdown
        val newCol = colorOf(raw)
        val k = when { g == null -> 0; g.exit -> 3; g.state == ScalpState.COMPRA -> 1; g.state == ScalpState.VENDA -> 2; else -> 0 }
        if (k != key) {
            if (running) { transKind = k; transCol = if (k == 0) col else newCol; transStart = SystemClock.uptimeMillis() }
            key = k
        }
        col = newCol
        val full = raw?.symbol ?: prefs.symbol; sSym = full.removeSuffix("USDT")
        sTitle = when { raw == null -> "CARREGANDO"; g == null -> "SEM LEITURA"; g.exit && g.pos != null -> "SAÍDA PROVÁVEL"; g.exit -> "SAIA DA OPERAÇÃO"; else -> g.state.label }          // on the open candle the exit is not decided yet
        sPrice = if (prefs.showPrice && raw != null) price(raw.price) else ""
        secs = d.secondsToClose.coerceIn(0, 60); sCount = "fecha em ${d.secondsToClose}s"; sCountShort = "${d.secondsToClose}s"
        strength = g?.strength?.coerceIn(0, 100) ?: 0; sStr = if (g != null) "$strength" else "–"
        sQual = if (g != null) "Qualidade ${g.quality.label}" else "sem dados válidos"
        sConf = if (g == null) "" else g.confidence?.let { "Acerto medido ${Math.round(it * 100)}%" } ?: "Acerto: sem medição"
        sStrLine = if (g == null) "" else "Força $strength/100 (${arrow(g.dir)}) · nota ${g.quality.label}" + (if (g.confidence != null) " · $sConf" else "")          // the unmeasured case says nothing; relayout() drops the tail parts that do not fit
        val sig = g != null && (g.state != ScalpState.AGUARDAR || g.early != 0); val du = g?.duration
        sDurShort = if (!sig || !prefs.showDuration) "" else if (du == null) "Duração: sem base estatística" else "Duração ${du.likely} · inversão ${du.reversalRisk.risk}"
        sDurLong = if (sDurShort.isEmpty() || du == null) sDurShort else "Duração ${du.likely} · esperado ${du.expected} · inversão ${du.reversalRisk.risk}"
        val pr = g?.pressure; pressFrac = if (pr != null) (pr.ordinal + 1) / 3f else 0f; pressSide = if (pr != null) g.pressureSide else 0
        sPress = if (pr == null) "Pressão: sem dados de fluxo" else "Pressão " + (if (pressSide > 0) "compradora " else "vendedora ") + level(pr)
        waveLevel = if (sig) g!!.momentum.ordinal else -1; waveDir = g?.dir ?: 0
        sMom = if (sig) "Momentum ${g!!.momentum.weak}" else "Momentum · sem sinal"

        val w = StringBuilder(); val i1 = StringBuilder(); val i2 = StringBuilder()
        if (g != null && g.exit && g.exitWhy.isNotEmpty()) w.line((if (g.pos != null) "Candle aberto, pode voltar atrás: " else if (g.exitWhy.startsWith("Saída rápida")) "" else "Motivo da saída: ") + g.exitWhy)          // the exit reason is never pushed out by a notice
        if (g != null && g.fastWarn.isNotEmpty()) w.line(g.fastWarn)          // first, so the two lines of the small panel hold it whole
        if (d.lastAlert.isNotEmpty()) w.line("Aviso: ${d.lastAlert}")          // the newest alert is the first warning line: the block is cut at its end
        if (raw != null && g == null) w.line(raw.blocked)
        if (g != null) {
            if (g.early != 0) w.line("SINAL EM FORMAÇÃO: ${arrow(g.early)} (não confirmado)")
            if (g.attention) w.line("ATENÇÃO: o sinal perdeu força (risco ${g.risk}/100)")
            if (g.reversal) w.line("POSSÍVEL REVERSÃO contra a operação")
            g.pos?.let { i1.line(String.format(Locale("pt", "BR"), "Resultado bruto %+,.2f · entrada %,.2f · %d candles", g.pnl, it.entry, g.ageBars)) }          // the result first: it was the part cut off
            if (mode == PanelMode.PROFISSIONAL) {
                i2.line("Momentum ${g.momentum.weak}  ·  " + (if (pr == null) "Pressão sem dados de fluxo" else sPress) + "  ·  ${g.regime.label}")
                if (prefs.showIndicators) {
                    i2.line("${g.favor} indicadores a favor  ·  ${g.against} contra")
                    i2.line(g.families.filter { it.available > 0 }.joinToString("  ") { it.group.label.take(4) + (if (it.toward >= 0.3) "▲" else if (it.toward <= -0.3) "▼" else "•") })
                }
                i2.line("Sinal às ${hhmmss.format(Date(g.time))} a ${price(g.pos?.entry ?: g.price)}  ·  análise em ${if (g.latencyMicros >= 1000) "${g.latencyMicros / 1000} ms" else "${g.latencyMicros} µs"}")
                i2.line("Validade: ${g.validity}")
            }
        }
        // the rooms' own operation: on the opposite side of what this panel says it is a warning (kept at every size), otherwise information
        val roomBuy = d.room.contains("COMPRA"); val against = d.room.isNotEmpty() && g != null && !g.exit && ((roomBuy && g.dir < 0) || (!roomBuy && g.dir > 0))
        if (against) w.line("SALAS DO OUTRO LADO: " + d.room.substringAfter(": ")) else if (d.room.isNotEmpty()) i1.line(d.room)
        if (prefs.showConnection) {
            i2.line(listOf(d.source, d.conn?.let { conn(it) } ?: "", g?.let { "dados ${it.dataQuality}%" } ?: "").filter { it.isNotEmpty() }.joinToString("  ·  "))
            raw?.dataProblems?.takeIf { it.isNotEmpty() }?.let { i2.line("Faltando: " + it.joinToString(", ")) }
        }
        tbWarn.s = w.toString(); tbWarn.p.color = if (raw != null && g == null) Theme.EXIT else Theme.REVERSAL
        tbReason.s = when { raw == null -> "Aguardando os primeiros dados reais…"; g == null -> ""; else -> "Motivo: ${g.reason}" }
        tbInfo1.s = i1.toString(); tbInfo2.s = i2.toString()
        tbReason.p.color = th.muted; tbInfo1.p.color = th.text; tbInfo2.p.color = th.muted

        // Real OHLC of the last candles, normalised to 0..1 of their own range.
        val r = d.recent; nC = if (showCharts) min(MAX_C, r.size) else 0
        if (nC > 0) {
            var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE; val from = r.size - nC
            for (i in from until r.size) { lo = min(lo, r[i].low); hi = max(hi, r[i].high) }
            val span = if (hi - lo > 0) hi - lo else 1.0
            for (j in 0 until nC) { val c = r[from + j]; cO[j] = ((c.open - lo) / span).toFloat(); cH[j] = ((c.high - lo) / span).toFloat(); cL[j] = ((c.low - lo) / span).toFloat(); cC[j] = ((c.close - lo) / span).toFloat() }
        }
        val pill = sSym + " · PAINEL " + sTitle + (if (g != null && showStrength) " · $strength" else "")
        if (pill != sPill) { sPill = pill; if (minimized) hud.requestLayout() }
        val parts = arrayListOf(sSym, sTitle)
        if (g != null && showStrength) parts += "$strength"
        if (prefs.showDuration) parts += du?.takeIf { sig }?.likely?.replace(" candles", "c")?.replace(" candle", "c") ?: "–"
        if (showCountdown) parts += sCountShort
        sCompact = parts.joinToString("  |  ")
        hud.relayout(); hud.invalidate()
    }

    /** A wrapped text block; its StaticLayout is rebuilt only when text, width, size or line cap change. */
    private class TB(val p: TextPaint) {
        var s = ""; var lay: StaticLayout? = null
        private var ks = ""; private var kw = 0; private var kl = 0; private var kt = 0f
        fun build(w: Int, lines: Int): Float {
            if (lines < 1 || w < 1 || s.isEmpty()) return 0f
            if (lay == null || ks != s || kw != w || kl != lines || kt != p.textSize) {
                ks = s; kw = w; kl = lines; kt = p.textSize
                lay = StaticLayout.Builder.obtain(s, 0, s.length, p, w).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            }
            return lay!!.height.toFloat()
        }
    }

    /** The minimise ("–" / "+"), quick-size ("⤢") and resize-grip glyphs: tiny child views above the HUD. */
    private inner class Glyph(c: Context, val kind: Int) : View(c) {
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = 4.5f * den; val a = 3.5f * den
            pLine.color = argb(th.muted, 220); pLine.strokeWidth = 1.5f * den
            when (kind) {
                0 -> { c.drawLine(cx - r, cy, cx + r, cy, pLine); if (minimized) c.drawLine(cx, cy - r, cx, cy + r, pLine) }
                1 -> { c.drawLine(cx - r, cy + r, cx + r, cy - r, pLine)
                    c.drawLine(cx + r, cy - r, cx + r - a, cy - r, pLine); c.drawLine(cx + r, cy - r, cx + r, cy - r + a, pLine)
                    c.drawLine(cx - r, cy + r, cx - r + a, cy + r, pLine); c.drawLine(cx - r, cy + r, cx - r, cy + r - a, pLine) }
                else -> { val m = 5f * den; val x = width - m; val y = height - m
                    for (i in 1..3) c.drawLine(x - i * a, y, x, y - i * a, pLine) }
            }
        }
    }

    /** The HUD canvas. Layout (tiers, block stacking, fitted strings) happens in [relayout]; [onDraw] only paints. */
    private inner class Hud(c: Context) : View(c) {
        var bgDirty = true
        private val bgPath = Path(); private val grid = Path(); private val circuit = Path(); private val rect = RectF()
        private val pts = FloatArray(4 * WAVE_N)
        private val top = FloatArray(BLOCKS); private val hh = FloatArray(BLOCKS); private val on = BooleanArray(BLOCKS); private val want = BooleanArray(BLOCKS)
        private var tier = 0; private var pad = 0f; private var cl = 0f; private var cr = 0f; private var fBody = 0f; private var fState = 0f; private var fTitle = 0f; private var fOne = 0f
        private var stroke = 0f; private var radius = 0f; private var gauge = false; private var gaugeD = 0f; private var stateR = 0f; private var headR = 0f
        private var cntMode = 0; private var showP = false; private var symW = 0f; private var durW = 0f; private var momW = 0f
        private var fitTitle = ""; private var fitSym = ""; private var fitStr = ""; private var fitQual = ""; private var fitConf = ""; private var fitDur = ""; private var fitPress = ""; private var fitOne = ""
        private var glowOn = false; private var gx = 0f; private var gy = 0f; private var gr = 0f; private var glowCol = 0

        override fun onMeasure(ws: Int, hs: Int) {
            if (!minimized) { super.onMeasure(ws, hs); return }
            pB.textSize = 13f * den * scale
            setMeasuredDimension(resolveSize((pB.measureText(sPill) + 44f * den).toInt(), ws), resolveSize((30f * den).toInt(), hs))
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { bgDirty = true; relayout() }

        private fun ell(s: String, p: TextPaint, avail: Float) = if (avail <= 0f) "" else TextUtils.ellipsize(s, p, avail, TextUtils.TruncateAt.END).toString()
        private fun fit(p: Paint, s: String, size: Float, avail: Float, floor: Float): Float { p.textSize = size; val m = p.measureText(s); return if (m <= avail || m <= 0f) size else max(floor, size * avail / m) }
        private fun base(p: Paint, y: Float, h: Float) = y + h / 2f - (p.ascent() + p.descent()) / 2f
        private fun lines(p: Paint, rem: Float, cap: Int) = min(cap, (rem / p.fontSpacing).toInt())

        /** Background gradient, outline and the deterministic circuit / grid artwork: once per size or theme. */
        private fun rebuildBg(w: Float, h: Float) {
            bgDirty = false; radius = min(18f * den, h / 2f)
            pBg.shader = LinearGradient(0f, 0f, 0f, h, th.surface, th.surface2, Shader.TileMode.CLAMP)
            rect.set(den, den, w - den, h - den); bgPath.rewind(); bgPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
            grid.rewind(); circuit.rewind()
            if (th.decor <= 0f || minimized) return
            val g = 28f * den; var x = g; while (x < w) { grid.moveTo(x, 0f); grid.lineTo(x, h); x += g }
            var y = g; while (y < h) { grid.moveTo(0f, y); grid.lineTo(w, y); y += g }
            var seed = (w.toInt() * 31 + h.toInt()) or 1
            fun rnd(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 16) and 0x7FFF) / 32767f }
            repeat((3 + (w * h / (130f * den * 130f * den)).toInt()).coerceAtMost(8)) {
                val sgn = if (rnd() < 0.5f) 1f else -1f; var px = if (sgn > 0) 0f else w; var py = h * rnd()
                circuit.moveTo(px, py); px += sgn * w * (0.08f + 0.2f * rnd()); circuit.lineTo(px, py)
                val dd = g * (0.3f + 0.6f * rnd()) * (if (rnd() < 0.5f) 1f else -1f); px += sgn * abs(dd); py += dd; circuit.lineTo(px, py)
                px += sgn * w * (0.05f + 0.15f * rnd()); circuit.lineTo(px, py); circuit.addCircle(px, py, 1.6f * den, Path.Direction.CW)
            }
        }

        /** Picks the size tier, stacks the blocks by priority inside the real height and fits every string to the real width. */
        fun relayout() {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
            if (bgDirty) rebuildBg(w, h)
            stroke = (if (key != 0) 2f else 1f) * den; glowOn = false
            if (minimized) return
            val wd = w / den; val hd = h / den
            val k = (min(wd, hd) / 220f).coerceIn(0.72f, 1.3f) * scale
            tier = when { wd < 170 || hd < 110 -> 0; wd < 210 || hd < 160 -> 1; wd < 250 || hd < 240 -> 2; else -> 3 }
            pad = (if (tier == 0) 8f else if (tier == 1) 10f else 12f) * den; cl = pad; cr = w - pad; val cw = cr - cl; val btn = 54f * den
            fBody = max(9f * den, 11f * den * k); fState = max(13f * den, 22f * den * k); val gap = max(3f * den, 4f * den * k)
            if (mode == PanelMode.COMPACTO) {   // one row, whatever the size
                val size = max(10f * den, 15f * den * k); val av = cw - (if (h < 2 * 26f * den + size * 1.4f) btn - pad else 0f)
                fOne = fit(pB, sCompact, size, av, 9f * den); pB.textSize = fOne; fitOne = ell(sCompact, pB, av); return
            }
            pR.textSize = fBody; val lh = fBody * 1.35f
            for (tb in arrayOf(tbWarn, tbReason, tbInfo1, tbInfo2)) tb.p.textSize = fBody
            gauge = tier >= 2 && showCharts; gaugeD = max(max(34f * den, 40f * den * k), 2.1f * lh)
            want[HEAD] = true; hh[HEAD] = lh
            want[STATE] = true; hh[STATE] = fState * 1.25f
            want[STR] = showStrength && tier >= 1 && (gauge || valid); hh[STR] = if (gauge) gaugeD else lh
            want[DUR] = tier >= 1 && sDurShort.isNotEmpty(); hh[DUR] = fBody * 1.8f
            want[WARN] = tier >= 1; want[REASON] = tier >= 2; want[INFO1] = tier >= 2; want[INFO2] = tier >= 2
            want[PRESS] = tier >= 2 && showCharts; hh[PRESS] = lh + 7f * den
            want[CHART] = tier >= 3 && nC >= 2; hh[CHART] = 30f * den
            want[WAVE] = tier >= 3 && showCharts; hh[WAVE] = max(18f * den, 20f * den * k)
            // Greedy by priority: a block is shown only if it fits in what is left of the height.
            val bottom = h - max(pad, 11f * den); var rem = bottom - pad; var n = 0; val cwi = cw.toInt()
            for (b in PRIO) {
                on[b] = false; if (!want[b]) continue
                val hb = when (b) {
                    WARN -> tbWarn.build(cwi, lines(tbWarn.p, rem, if (tier == 1) 2 else 3)); REASON -> tbReason.build(cwi, lines(tbReason.p, rem, tier))
                    INFO1 -> tbInfo1.build(cwi, lines(tbInfo1.p, rem, 2)); INFO2 -> tbInfo2.build(cwi, lines(tbInfo2.p, rem, 8)); else -> hh[b]
                }
                if (b != STATE && (hb <= 0f || hb > rem)) continue
                on[b] = true; hh[b] = hb; rem -= hb + gap; n++
            }
            rem = max(0f, rem + gap)
            if (on[CHART]) { val e = min(rem, max(0f, 90f * den * k - hh[CHART])); hh[CHART] += e; rem -= e }
            val step = gap + if (n > 1) min(rem / (n - 1), 5f * den) else 0f
            var y = pad; for (b in 0 until BLOCKS) if (on[b]) { top[b] = y; y += hh[b] + step }

            // Header: asset, price, countdown; always clear of the two buttons at the top-right.
            headR = w - btn; val total = headR - cl
            pB.textSize = fBody; fitSym = ell(sSym, pB, total); symW = pB.measureText(fitSym)
            showP = tier >= 1 && sPrice.isNotEmpty() && symW + gap * 2 + pR.measureText(sPrice) <= total
            val used = symW + (if (showP) gap * 2 + pR.measureText(sPrice) else 0f) + gap * 2; val ring = lh
            cntMode = if (!showCountdown || tier == 0) 0 else if (used + ring + gap + pR.measureText(sCount) <= total) 3
                else if (used + ring + gap + pR.measureText(sCountShort) <= total) 2 else if (used + ring <= total) 1 else 0
            // State word: shrinks, then ellipsizes; in the tiny tier the strength number sits at its right.
            stateR = if (top[STATE] < 26f * den) w - btn else cr
            val tinyStr = if (tier == 0 && valid && showStrength) { pB.textSize = fState * 0.85f; pB.measureText(sStr) + gap * 2 } else 0f
            val av = stateR - cl - fState - gap - tinyStr
            fTitle = fit(pB, sTitle, fState, av, 11f * den); pB.textSize = fTitle; fitTitle = ell(sTitle, pB, av)
            val side = cw - gaugeD - gap * 2
            pB.textSize = fBody; fitQual = ell(sQual, pB, side); fitConf = ell(sConf, pR, side); fitStr = sStrLine.let { f -> if (pR.measureText(f) <= cw) f else f.substringBefore(" · Acerto").let { m -> if (pR.measureText(m) <= cw) m else ell(m.substringBefore(" · nota").replace("/100", ""), pR, cw) } };          // the longest of three forms that fits, never a cut one
            fitPress = ell(sPress, pR, cw)
            fitDur = if (pR.measureText(sDurLong) <= cw - fBody * 1.4f) sDurLong else ell(sDurShort, pR, cw - fBody * 1.4f); durW = pR.measureText(fitDur) + fBody * 1.4f
            momW = pR.measureText(sMom).let { if (it <= cw * 0.5f) it else 0f }
            // Glow only for a real buy / sell / exit state; its shader is rebuilt only when colour or place change.
            glowOn = key != 0 && th.decor > 0f
            val nx = cl + cw * 0.35f; val ny = top[STATE] + hh[STATE] / 2f; val nr = max(hh[STATE] * 2.4f, cw * 0.4f)
            if (glowOn && (pGlow.shader == null || glowCol != col || nx != gx || ny != gy || nr != gr)) {
                glowCol = col; gx = nx; gy = ny; gr = nr
                pGlow.shader = RadialGradient(gx, gy, gr, col or (0xFF shl 24), col and 0xFFFFFF, Shader.TileMode.CLAMP)
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
            val now = SystemClock.uptimeMillis(); val t = if (running) ((now - t0) % 600_000L) / 1000f else 0f
            val ink = if (col == Theme.IDLE) th.text else col; val tone = if (col == Theme.IDLE) th.muted else col
            c.drawPath(bgPath, pBg)
            c.save(); c.clipPath(bgPath)
            if (th.decor > 0f && !minimized) {
                pLine.strokeWidth = 0.75f * den
                pLine.color = argb(th.accent, (10 * th.decor).toInt()); c.drawPath(grid, pLine)
                pLine.color = argb(th.accent, (38 * th.decor).toInt()); c.drawPath(circuit, pLine)
            }
            if (glowOn && mode != PanelMode.COMPACTO) {   // intensity = real strength (exit: fixed attention level)
                val base = if (key == 3) 0.5f else 0.15f + 0.45f * strength / 100f
                pGlow.alpha = (255 * th.decor * base * (if (running) 0.85f + 0.15f * sin(t * 2f) else 1f)).toInt(); c.drawCircle(gx, gy, gr, pGlow)
            }
            if (transStart != 0L) drawTransition(c, w, h, now)
            c.restore()
            pLine.color = argb(col, 200); pLine.strokeWidth = stroke; c.drawPath(bgPath, pLine)
            pB.textAlign = Paint.Align.LEFT; pR.textAlign = Paint.Align.LEFT; pB.clearShadowLayer()
            if (minimized) { pB.textSize = 13f * den * scale; pB.color = ink; c.drawText(sPill, 12f * den, base(pB, 0f, h), pB); return }
            if (mode == PanelMode.COMPACTO) { pB.textSize = fOne; pB.color = ink; c.drawText(fitOne, cl, base(pB, 0f, h), pB); return }
            if (on[HEAD]) drawHead(c, top[HEAD], hh[HEAD])
            drawState(c, top[STATE], hh[STATE], t, ink, tone)
            if (on[STR]) drawStrength(c, top[STR], hh[STR], tone)
            if (on[DUR]) { val y = top[DUR]; val hb = hh[DUR]
                val none = fitDur.startsWith("Duração: sem")          // nothing measured: plain muted text, not a pill that looks like a button
                if (!none) { rect.set(cl, y, cl + durW, y + hb); pFill.color = argb(tone, 34); c.drawRoundRect(rect, hb / 2f, hb / 2f, pFill)
                pLine.color = argb(tone, 150); pLine.strokeWidth = den; c.drawRoundRect(rect, hb / 2f, hb / 2f, pLine) }
                pR.textSize = fBody; pR.color = if (none) th.muted else th.text; c.drawText(fitDur, if (none) cl else cl + fBody * 0.7f, base(pR, y, hb), pR) }
            drawText(c, WARN, tbWarn); drawText(c, REASON, tbReason); drawText(c, INFO1, tbInfo1); drawText(c, INFO2, tbInfo2)
            if (on[PRESS]) drawPressure(c, top[PRESS], hh[PRESS])
            if (on[CHART]) drawChart(c, top[CHART], hh[CHART])
            if (on[WAVE]) drawWave(c, top[WAVE], hh[WAVE], t)
            drawMs = SystemClock.uptimeMillis() - now
        }

        private fun drawText(c: Canvas, b: Int, tb: TB) { val l = tb.lay; if (!on[b] || l == null) return; c.save(); c.translate(cl, top[b]); l.draw(c); c.restore() }

        private fun drawHead(c: Canvas, y: Float, hb: Float) {
            pB.textSize = fBody; pB.color = th.text; val bl = base(pB, y, hb); c.drawText(fitSym, cl, bl, pB)
            pR.textSize = fBody; pR.color = th.muted
            if (showP) c.drawText(sPrice, cl + symW + fBody * 0.6f, bl, pR)
            if (cntMode == 0) return
            val r = hb * 0.34f; val cx = headR - r - den; val cy = y + hb / 2f; rect.set(cx - r, cy - r, cx + r, cy + r)
            pLine.strokeWidth = 1.5f * den; pLine.color = argb(th.muted, 60); c.drawOval(rect, pLine)
            pLine.color = th.accent; c.drawArc(rect, -90f, 360f * secs / 60f, false, pLine)   // remaining share of the M1 candle
            if (cntMode > 1) { pR.textAlign = Paint.Align.RIGHT; c.drawText(if (cntMode == 3) sCount else sCountShort, cx - r - 4f * den, bl, pR); pR.textAlign = Paint.Align.LEFT }
        }

        /** Direction glyph + state word. Buy / sell: chevrons, lit count = strength band; waiting: slow radar; exit: pulsing warning triangle. */
        private fun drawState(c: Canvas, y: Float, hb: Float, t: Float, ink: Int, tone: Int) {
            val s = min(fTitle, hb) * 0.9f; val gy0 = y + (hb - s) / 2f; val cx = cl + s / 2f; val cy = gy0 + s / 2f
            pLine.strokeWidth = max(1.5f * den, s * 0.11f)
            when (key) {
                1, 2 -> { val up = if (key == 1) 1f else -1f; val lit = 1 + (if (strength >= 50) 1 else 0) + (if (strength >= 75) 1 else 0)
                    for (i in 0..2) { val yc = cy + up * s * (0.38f - i * 0.28f); val ph = if (running) 0.5f + 0.5f * sin(t * 4f - i * 1.1f) else 1f
                        pLine.color = argb(tone, if (i < lit) (255 * (0.55f + 0.45f * ph)).toInt() else 45)
                        c.drawLine(cx - s * 0.32f, yc, cx, yc - up * s * 0.2f, pLine); c.drawLine(cx, yc - up * s * 0.2f, cx + s * 0.32f, yc, pLine) } }
                3 -> { pLine.color = argb(tone, if (running) (255 * (0.6f + 0.4f * sin(t * 6f))).toInt() else 255); val a = s * 0.46f
                    c.drawLine(cx, cy - a, cx + a, cy + a * 0.8f, pLine); c.drawLine(cx + a, cy + a * 0.8f, cx - a, cy + a * 0.8f, pLine); c.drawLine(cx - a, cy + a * 0.8f, cx, cy - a, pLine)
                    c.drawLine(cx, cy - a * 0.3f, cx, cy + a * 0.2f, pLine); c.drawPoint(cx, cy + a * 0.52f, pLine) }
                else -> { val r = s * 0.42f; pLine.strokeWidth = 1.2f * den; pLine.color = argb(tone, 120); c.drawCircle(cx, cy, r, pLine); c.drawCircle(cx, cy, r * 0.45f, pLine)
                    if (valid && running) { val a = t * 1.3f; pLine.color = argb(tone, 230); c.drawLine(cx, cy, cx + r * kotlin.math.cos(a), cy + r * sin(a), pLine) } }
            }
            pB.textSize = fTitle; pB.color = ink; val x = cl + s + fBody * 0.5f
            if (key != 0 && th.decor > 0f) pB.setShadowLayer(fTitle * 0.3f * th.decor, 0f, 0f, argb(col, 150))
            c.drawText(fitTitle, x, base(pB, y, hb), pB); pB.clearShadowLayer()
            if (tier == 0 && valid && showStrength) { pB.textSize = fState * 0.85f; pB.color = tone; pB.textAlign = Paint.Align.RIGHT; c.drawText(sStr, stateR, base(pB, y, hb), pB); pB.textAlign = Paint.Align.LEFT }
        }

        /** Circular gauge of the real strength (empty without a valid signal) with quality and confidence, or one text line. */
        private fun drawStrength(c: Canvas, y: Float, hb: Float, tone: Int) {
            pR.textSize = fBody
            if (!gauge) { pR.color = th.text; c.drawText(fitStr, cl, base(pR, y, hb), pR); return }
            val sw = hb * 0.09f; rect.set(cl + sw, y + sw, cl + hb - sw, y + hb - sw); pLine.strokeWidth = sw
            pLine.color = argb(th.muted, 55); c.drawArc(rect, 135f, 270f, false, pLine)
            if (valid && strength > 0) { pLine.color = tone; c.drawArc(rect, 135f, 270f * strength / 100f, false, pLine) }
            pB.textSize = hb * 0.34f; pB.color = if (valid) th.text else th.muted; pB.textAlign = Paint.Align.CENTER; c.drawText(sStr, cl + hb / 2f, base(pB, y, hb), pB); pB.textAlign = Paint.Align.LEFT
            val x = cl + hb + fBody * 0.7f; val one = fitConf.isEmpty()
            pB.textSize = fBody; pB.color = if (valid) th.text else th.muted; c.drawText(fitQual, x, base(pB, if (one) y else y + hb / 2f - fBody * 1.3f, if (one) hb else fBody * 1.3f), pB)
            if (!one) { pR.color = th.muted; c.drawText(fitConf, x, base(pR, y + hb / 2f, fBody * 1.3f), pR) }
        }

        /** Centre-origin bar: grows right in the buy colour or left in the sell colour by the real pressure level; empty without flow data. */
        private fun drawPressure(c: Canvas, y: Float, hb: Float) {
            pR.textSize = fBody; pR.color = th.muted; c.drawText(fitPress, cl, base(pR, y, hb - 7f * den), pR)
            val bt = y + hb - 5f * den; val mid = (cl + cr) / 2f; val r = 2.5f * den
            rect.set(cl, bt, cr, y + hb); pFill.color = argb(th.muted, 45); c.drawRoundRect(rect, r, r, pFill)
            if (pressFrac > 0f) { val len = (cr - cl) / 2f * pressFrac
                if (pressSide > 0) rect.set(mid, bt, mid + len, y + hb) else rect.set(mid - len, bt, mid, y + hb)
                pFill.color = if (pressSide > 0) sc.buy else sc.sell; c.drawRoundRect(rect, r, r, pFill) }
            pFill.color = th.text; c.drawRect(mid - den / 2f, bt - den, mid + den / 2f, y + hb + den, pFill)
        }

        /** Real candles, or a sparkline of their closes when the area is short. */
        private fun drawChart(c: Canvas, y: Float, hb: Float) {
            val step = (cr - cl) / max(nC, 12); val x0 = cr - step * nC
            if (hb >= 44f * den) {
                val bw = max(den, step * 0.6f); pLine.strokeWidth = den
                for (j in 0 until nC) { val x = x0 + step * (j + 0.5f); val colr = if (cC[j] >= cO[j]) sc.buy else sc.sell
                    pLine.color = colr; c.drawLine(x, y + hb * (1f - cH[j]), x, y + hb * (1f - cL[j]), pLine)
                    val a = y + hb * (1f - max(cO[j], cC[j])); pFill.color = colr; c.drawRect(x - bw / 2f, a, x + bw / 2f, max(y + hb * (1f - min(cO[j], cC[j])), a + den), pFill) }
            } else {
                val n = min(nC, WAVE_N + 1)
                for (j in 0 until n - 1) { pts[4 * j] = x0 + step * (j + 0.5f); pts[4 * j + 1] = y + hb * (1f - cC[j]); pts[4 * j + 2] = x0 + step * (j + 1.5f); pts[4 * j + 3] = y + hb * (1f - cC[j + 1]) }
                pLine.strokeWidth = 1.5f * den; pLine.color = argb(th.text, 210); c.drawLines(pts, 0, 4 * (n - 1), pLine)
                pFill.color = th.accent; c.drawCircle(x0 + step * (n - 0.5f), y + hb * (1f - cC[n - 1]), 2f * den, pFill)
            }
        }

        /** Momentum wave: amplitude and speed from the real momentum level, direction colour only with a signal; flat grey otherwise. */
        private fun drawWave(c: Canvas, y: Float, hb: Float, t: Float) {
            var x0 = cl
            if (momW > 0f) { pR.textSize = fBody; pR.color = th.muted; c.drawText(sMom, cl, base(pR, y, hb), pR); x0 = cl + momW + fBody * 0.8f }
            val mid = y + hb / 2f; val ww = cr - x0; pLine.strokeWidth = 1.5f * den
            if (waveLevel < 0) { pLine.color = argb(Theme.IDLE, 170); c.drawLine(x0, mid, cr, mid, pLine); return }
            val amp = WAVE_AMP[waveLevel] * (hb / 2f - den); val ph = t * WAVE_SPEED[waveLevel]; val cyc = (2f + waveLevel) * 6.2832f
            var px = x0; var py = mid
            for (i in 1..WAVE_N) { val u = i / WAVE_N.toFloat(); val nx = x0 + ww * u; val ny = mid - amp * sin(u * cyc - ph) * (0.35f + 0.65f * sin(u * 3.1416f))
                val o = 4 * (i - 1); pts[o] = px; pts[o + 1] = py; pts[o + 2] = nx; pts[o + 3] = ny; px = nx; py = ny }
            pLine.color = if (waveDir > 0) sc.buy else sc.sell; c.drawLines(pts, pLine)
        }

        /** ~450 ms activation effect after a real state change: buy sweeps up, sell sweeps down, exit pulses 3 times, waiting closes in and fades. */
        private fun drawTransition(c: Canvas, w: Float, h: Float, now: Long) {
            val p = (now - transStart) / 450f; if (p >= 1f || p < 0f) { transStart = 0L; return }
            when (transKind) {
                1, 2 -> { val band = h * 0.35f; val up = transKind == 1; val yy = if (up) h - p * (h + band) else -band + p * (h + band)
                    for (i in 0..3) { val a0 = yy + (if (up) i else 3 - i) * band / 4f; pFill.color = argb(transCol, ((1f - p) * (80 - i * 18)).toInt()); c.drawRect(0f, a0, w, a0 + band / 4f, pFill) } }
                3 -> { val s = abs(sin(p * 3f * 3.1416f)); pFill.color = argb(Theme.EXIT, (s * 55).toInt()); c.drawRect(0f, 0f, w, h, pFill)
                    pLine.color = argb(Theme.EXIT, (s * 255).toInt()); pLine.strokeWidth = 4f * den; c.drawPath(bgPath, pLine) }
                else -> { val ins = den + p * 10f * den; rect.set(ins, ins, w - ins, h - ins); pFill.color = argb(transCol, ((1f - p) * 40).toInt()); c.drawRect(0f, 0f, w, h, pFill)
                    pLine.color = argb(transCol, ((1f - p) * 220).toInt()); pLine.strokeWidth = 2f * den; c.drawRoundRect(rect, radius, radius, pLine) }
            }
        }
    }

    private companion object {
        const val MAX_C = 24; const val WAVE_N = 40
        // Blocks in display order (top to bottom) ...
        const val HEAD = 0; const val STATE = 1; const val STR = 2; const val DUR = 3; const val WARN = 4; const val REASON = 5; const val INFO1 = 6
        const val PRESS = 7; const val CHART = 8; const val WAVE = 9; const val INFO2 = 10; const val BLOCKS = 11
        // ... and in the order they claim height: state > asset/price > strength > duration > warnings > reason > charts > the rest.
        val PRIO = intArrayOf(STATE, HEAD, STR, DUR, WARN, REASON, INFO1, PRESS, CHART, WAVE, INFO2)
        /** Wave amplitude (share of the half height) and angular speed (rad/s) per momentum [Level]. */
        val WAVE_AMP = floatArrayOf(0.25f, 0.55f, 1f); val WAVE_SPEED = floatArrayOf(1.2f, 2.6f, 4.6f)
        fun argb(c: Int, a: Int) = (c and 0xFFFFFF) or (a.coerceIn(0, 255) shl 24)
    }
}
