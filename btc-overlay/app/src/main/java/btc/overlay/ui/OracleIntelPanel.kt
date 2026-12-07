package btc.overlay.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import btc.engine.OracleIntelStats
import btc.engine.OracleView
import btc.engine.ReversalStage
import btc.engine.SignalStage
import btc.engine.TargetLevel
import btc.overlay.PanelTheme
import btc.overlay.SignalColors
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ORÁCULO VISUAL INTELLIGENCE 2.0: the four reading areas of the 4.0 layer in one drawn block — PRINCIPAL (stage, reference and
 * executable price, strength, quality), PREVISÃO (the three measured scenarios or the reason there is none), OPERAÇÃO (targets 1–3 and
 * the duration as an interval) and INTELIGÊNCIA (reversal stage with its evidences, the eight scores, the calculation audit).
 * Colour code: buy and sell in the user's signal colours, yellow = attention, blue = analysis and forecast, grey = nothing to act on.
 * Every number comes from [OracleView.intel]; what the lab did not measure is written as "não medido", never filled in.
 */
class OracleIntelPanel(ctx: Context, private val th: PanelTheme, private val cols: SignalColors, private val sc: Float, private val animate: Boolean) : View(ctx) {
    private val d = resources.displayMetrics.density
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics) * sc
    private val br = Locale("pt", "BR")
    private val blue = Color.parseColor("#38BDF8"); private val yellow = Theme.REVERSAL; private val grey = th.muted
    private val cap = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.BOLD; textSize = sp(9.5f); letterSpacing = 0.08f }
    private val txt = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.REGULAR; textSize = sp(10.5f); color = th.text; fontFeatureSettings = Theme.TNUM }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.REGULAR; textSize = sp(9.5f); color = th.muted; fontFeatureSettings = Theme.TNUM }
    private val bold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.BOLD; textSize = sp(11.5f); color = th.text; fontFeatureSettings = Theme.TNUM }
    private val chipP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Theme.BOLD; textSize = sp(10f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = a(th.muted, 26) }
    private fun a(c: Int, al: Int) = (c and 0xFFFFFF) or (al.coerceIn(0, 255) shl 24)
    private fun dirCol(dir: Int) = if (dir > 0) cols.buy else if (dir < 0) cols.sell else grey

    /** One drawn row; [h] is its height at the laid-out width. */
    private abstract class Row { var top = 0f; var h = 0f; abstract fun layout(w: Int); abstract fun draw(c: Canvas, w: Int) }
    private inner class Caption(val s: String, val col: Int) : Row() {
        override fun layout(w: Int) { h = cap.textSize + 9f * d }
        override fun draw(c: Canvas, w: Int) { cap.color = col; c.drawText(s, 0f, top + 6f * d + cap.textSize * 0.86f, cap); fill.color = a(col, 70); c.drawRect(cap.measureText(s) + 6f * d, top + 6f * d + cap.textSize * 0.5f, w.toFloat(), top + 6f * d + cap.textSize * 0.5f + d, fill) } }
    private inner class Para(val s: CharSequence, val p: TextPaint) : Row() { var sl: StaticLayout? = null
        override fun layout(w: Int) { sl = StaticLayout.Builder.obtain(s, 0, s.length, p, max(1, w)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(1.5f * d, 1f).setIncludePad(false).build(); h = sl!!.height + 2f * d }
        override fun draw(c: Canvas, w: Int) { c.save(); c.translate(0f, top); sl?.draw(c); c.restore() } }
    /** Coloured tags on one or more lines; the first [flash] chips pulse once when they change. */
    private inner class Chips(val items: List<Pair<String, Int>>) : Row() { val pos = ArrayList<FloatArray>(); val ch get() = chipP.textSize + 8f * d
        override fun layout(w: Int) { pos.clear(); var x = 0f; var y = 0f
            for ((s, _) in items) { val cw = chipP.measureText(s) + 12f * d; if (x > 0f && x + cw > w) { x = 0f; y += ch + 3f * d }; pos += floatArrayOf(x, y, min(cw, w.toFloat())); x += cw + 4f * d }
            h = y + ch + 3f * d }
        override fun draw(c: Canvas, w: Int) { for (i in items.indices) { val (s, col) = items[i]; val p = pos[i]; val boost = if (i < 2) (pulse * 90).toInt() else 0
            fill.color = a(col, 46 + boost); c.drawRoundRect(p[0], top + p[1], p[0] + p[2], top + p[1] + ch, ch / 2, ch / 2, fill)
            chipP.color = col; c.drawText(s, p[0] + 6f * d, top + p[1] + 4f * d + chipP.textSize * 0.86f, chipP) } } }
    /** A target: name and price on the left, the numbers on the right, the technical basis under them. */
    private inner class Target(val t: TargetLevel, val col: Int, val btc: Boolean, val off: Double) : Row() { var sub: StaticLayout? = null; var line2 = ""
        override fun layout(w: Int) {
            line2 = (if (btc) String.format(br, "%,.0f pts", t.dist) else String.format(br, "%,.2f", t.dist)) + String.format(br, " · %.2f%%", t.distPct) + (if (t.rr.isNaN()) "" else String.format(br, " · R:R %.1f", t.rr)) +
                " · " + (if (t.reach.isNaN()) "chance não medida" else "${(t.reach * 100).roundToInt()}% antes do stop") + (t.time?.let { " · ${it.fast}–${it.slow} min" } ?: "") + (if (!t.paysCost) " · NÃO paga o custo" else "")
            val s = line2 + "\n" + t.role + ": " + t.basis
            sub = StaticLayout.Builder.obtain(s, 0, s.length, small, max(1, w - (12f * d).toInt())).setLineSpacing(1f * d, 1f).setIncludePad(false).build()
            h = 5f * d + bold.textSize + 2f * d + sub!!.height + 6f * d }
        override fun draw(c: Canvas, w: Int) { c.drawRoundRect(0f, top, w.toFloat(), top + h - 3f * d, 5f * d, 5f * d, plate); fill.color = col; c.drawRoundRect(0f, top, 3f * d, top + h - 3f * d, 2f * d, 2f * d, fill)
            bold.color = th.text; c.drawText(t.name, 8f * d, top + 5f * d + bold.textSize * 0.86f, bold)
            val ps = oprice(t.price + off); bold.color = col; c.drawText(ps, w - 6f * d - bold.measureText(ps), top + 5f * d + bold.textSize * 0.86f, bold)
            c.save(); c.translate(8f * d, top + 5f * d + bold.textSize + 2f * d); sub?.draw(c); c.restore() }
        private fun oprice(x: Double) = String.format(br, if (btc) "%,.0f" else "%,.2f", x) }
    /** A scenario: name and share, a bar as long as the measured share, then region, horizon and condition. */
    private inner class Scen(val name: String, val share: Double, val col: Int, val body: String) : Row() { var sub: StaticLayout? = null
        override fun layout(w: Int) { sub = StaticLayout.Builder.obtain(body, 0, body.length, small, max(1, w)).setLineSpacing(1f * d, 1f).setIncludePad(false).build(); h = bold.textSize + 3f * d + 4f * d + 2f * d + sub!!.height + 6f * d }
        override fun draw(c: Canvas, w: Int) { bold.color = col; c.drawText(name, 0f, top + bold.textSize * 0.86f, bold); val s = "${(share * 100).roundToInt()}%"; c.drawText(s, w - bold.measureText(s), top + bold.textSize * 0.86f, bold)
            val y = top + bold.textSize + 3f * d; fill.color = a(th.muted, 40); c.drawRoundRect(0f, y, w.toFloat(), y + 4f * d, 2f * d, 2f * d, fill)
            fill.color = col; c.drawRoundRect(0f, y, (w * share.coerceIn(0.0, 1.0)).toFloat(), y + 4f * d, 2f * d, 2f * d, fill)
            c.save(); c.translate(0f, y + 6f * d); sub?.draw(c); c.restore() } }
    /** The eight scores as labelled bars, two per line. */
    private inner class Scores(val items: List<Triple<String, Int, Int>>) : Row() { val rh get() = small.textSize + 4f * d + 3f * d + 5f * d
        override fun layout(w: Int) { h = ((items.size + 1) / 2) * rh + 2f * d }
        override fun draw(c: Canvas, w: Int) { val cw = (w - 8f * d) / 2
            for (i in items.indices) { val (n, v, col) = items[i]; val x = (i % 2) * (cw + 8f * d); val y = top + (i / 2) * rh
                small.color = th.muted; c.drawText(n, x, y + small.textSize * 0.86f, small); val s = v.toString(); small.color = th.text; c.drawText(s, x + cw - small.measureText(s), y + small.textSize * 0.86f, small)
                val by = y + small.textSize + 4f * d; fill.color = a(th.muted, 40); c.drawRoundRect(x, by, x + cw, by + 3f * d, 1.5f * d, 1.5f * d, fill)
                fill.color = col; c.drawRoundRect(x, by, x + cw * v / 100f, by + 3f * d, 1.5f * d, 1.5f * d, fill) }
            small.color = th.muted } }

    private var rows: List<Row> = emptyList(); private var key = 0; private var stageKey = -1; private var laidW = -1; private var total = 0
    private var pulse = 0f; private var anim: ValueAnimator? = null
    val hasContent get() = rows.isNotEmpty()

    private fun px(x: Double, btc: Boolean) = if (x.isNaN()) "–" else String.format(br, if (btc) "%,.0f" else "%,.2f", x)

    /** [full] adds the calculation audit; [off] = broker minus reference price when MetaTrader is being read (0 = unknown). */
    fun bind(v: OracleView?, full: Boolean, off: Double, clock: String) {
        val x = v?.intel; if (v == null || x == null) { if (rows.isNotEmpty()) { rows = emptyList(); key = 0; requestLayout() }; return }
        val btc = v.symbol == "BTCUSDT"; val o = v.op; val dir = o?.dir ?: (if (v.forming != 0) v.forming else v.consensus?.dir ?: 0); val l = ArrayList<Row>(); val s = x.scores
        // ---- PRINCIPAL ----
        val stCol = when (x.signal) { SignalStage.NONE -> grey; SignalStage.EARLY -> blue; SignalStage.DEVELOPING -> yellow; SignalStage.INVALIDATED -> Theme.EXIT; else -> dirCol(dir) }
        val rv = x.reversal; val rvCol = when (rv?.stage) { null, ReversalStage.NONE -> grey; ReversalStage.WATCH -> blue; ReversalStage.DEVELOPING -> yellow; ReversalStage.CONFIRMED -> Theme.EXIT }
        l += Caption("PRINCIPAL", th.accent)
        l += Chips(listOf(x.signal.label to stCol, (rv?.stage?.label ?: "SEM PERNA PARA REVERTER") to rvCol, "FORÇA ${s.direction}" to (if (s.direction >= 60) dirCol(dir) else grey), "QUALIDADE ${s.entry}" to (if (s.entry >= 60) blue else grey)))
        l += Para("Preço de referência (Binance) ${px(v.price, btc)}" + (if (off != 0.0) " · executável na corretora ≈ ${px(v.price + off, btc)}" else " · preço da corretora não lido") + " · $clock", small)
        // ---- PREVISÃO ----
        l += Caption("PREVISÃO", blue)
        if (x.scenarios.isEmpty()) l += Para("SEM PREVISÃO CONFIÁVEL: ${x.noForecast.ifEmpty { "sem dados" }}.", TextPaint(txt).apply { color = grey })
        else { for (sn in x.scenarios) { val c = if (sn.dir == 0) grey else if (sn.dir == dir) dirCol(dir) else yellow
                l += Scen(sn.name + (if (sn.dir > 0) " ▲" else if (sn.dir < 0) " ▼" else " ↔"), sn.share, c, "Região ${px(sn.low + off, btc)} a ${px(sn.high + off, btc)} · ${sn.horizon} · ${sn.condition}" + (if (sn.dir == dir) " · invalida em ${px(sn.invalidation + off, btc)}" else "")) }
            l += Para("Parcela dos casos parecidos do histórico (candle fechado, antes do custo; erro de calibração no teste ${String.format(br, "%.1f", OracleIntelStats.calibrationError * 100)} pp). Não é chance de lucro: o alvo principal ainda perde para o custo na média.", small) }
        // ---- OPERAÇÃO ----
        if (x.targets.isNotEmpty()) {
            l += Caption(if (o != null) "OPERAÇÃO" else "OPERAÇÃO (se entrar agora)", dirCol(dir))
            val stop = x.scenarios.firstOrNull()?.invalidation ?: o?.stop ?: Double.NaN
            l += Para((if (o != null) "Entrada ${px(o.entry + off, btc)}" else "Entrada de referência ${px(v.price + off, btc)}") + " · Stop ${px((o?.stop ?: stop) + off, btc)}" + (if (off != 0.0) " (preços da corretora)" else ""), txt)
            x.targets.forEachIndexed { i, t -> l += Target(t, if (i == 0) blue else if (i == 1) dirCol(dir) else O_GOLD_C, btc, off) }
            val t2 = x.targets.getOrNull(1)?.time
            val dur = StringBuilder(if (t2 != null) "Duração até o alvo 2: rápida ${t2.fast} min · provável ${t2.likely} · lenta ${t2.slow}" else "Duração: não medida para ${v.symbol}")
            if (t2 != null && t2.within.isNotEmpty()) dur.append("\nJá tinha tocado o alvo 2: ").append(t2.within.joinToString(" · ") { "em ${it.first} min ${(it.second * 100).roundToInt()}%" })
            x.remaining?.let { r -> dur.append("\nRestante agora: ${r.fast} a ${r.slow} min (provável ${r.likely})"); if (!x.remainingReach.isNaN()) dur.append(" · ainda toca o alvo em ${(x.remainingReach * 100).roundToInt()}% dos casos nesta situação") }
            dur.append("\nO tempo é projeção, não prazo: nada se encerra só porque o tempo passou.")
            l += Para(dur, small)
        }
        // ---- INTELIGÊNCIA ----
        l += Caption("INTELIGÊNCIA", yellow)
        if (rv != null) { val sb = StringBuilder("${rv.stage.label} da ${if (rv.trend > 0) "alta" else "baixa"}" + (if (rv.pullback) " (por enquanto, recuo normal)" else ""))
            for (e in rv.evidence) sb.append("\n• ").append(e.name).append(": ").append(e.fact)
            val m = rv.measured; sb.append(if (m != null) "\nMedido no teste neste estágio: reverteu em ${(m[1] * 100).roundToInt()}% e continuou em ${(m[2] * 100).roundToInt()}% de ${String.format(br, "%,d", m[0].toInt())} casos (base ${(rv.base * 100).roundToInt()}%)." + (if (!OracleIntelStats.reversalPredictive) " O estágio descreve o gráfico; não previu a reversão melhor que a base." else "") else "\nNão medido para ${v.symbol}.")
            l += Para(sb, txt) }
        fun band(vv: Int, good: Boolean) = if (vv >= 60) (if (good) dirCol(dir).let { if (dir == 0) blue else it } else yellow) else if (vv >= 35) blue else grey
        l += Scores(listOf(Triple("Oportunidade", s.opportunity, band(s.opportunity, true)), Triple("Força direcional", s.direction, band(s.direction, true)), Triple("Reversão", s.reversal, band(s.reversal, false)), Triple("Continuidade", s.continuation, band(s.continuation, true)),
            Triple("Exaustão", s.exhaustion, band(s.exhaustion, false)), Triple("Qualidade da entrada", s.entry, band(s.entry, true)), Triple("Confiab. da previsão", s.reliability, band(s.reliability, true)), Triple("Qualidade dos alvos", s.targets, band(s.targets, true))))
        l += Para("Scores de 0 a 100 descrevem a leitura; não são chance de acerto" + (if (!scoreSorted) " (no teste, o score de oportunidade não ordenou o resultado das operações)." else "."), small)
        if (x.facts.isNotEmpty()) l += Para(x.facts.joinToString("\n"), small)
        if (full && x.audit.isNotEmpty()) { l += Caption("AUDITORIA DO CÁLCULO", grey); l += Para(x.audit.joinToString("\n"), small) }
        val k = l.fold(17) { acc, r -> acc * 31 + when (r) { is Caption -> r.s.hashCode(); is Para -> r.s.toString().hashCode(); is Chips -> r.items.hashCode(); is Target -> (r.t.price + r.off).hashCode() * 31 + r.t.reach.hashCode() + r.t.name.hashCode(); is Scen -> r.body.hashCode() + r.share.hashCode(); is Scores -> r.items.hashCode(); else -> 0 } }
        if (k == key) return
        key = k; rows = l; laidW = -1; requestLayout(); invalidate()
        // a real change of stage is the only thing that animates: one soft pulse of the two stage tags
        val sk = x.signal.ordinal * 8 + (rv?.stage?.ordinal ?: 0)
        if (sk != stageKey) { val first = stageKey < 0; stageKey = sk
            if (animate && !first) { anim?.cancel(); anim = ValueAnimator.ofFloat(1f, 0f).apply { duration = 600; addUpdateListener { pulse = it.animatedValue as Float; invalidate() }; start() } } }
    }

    private val scoreSorted: Boolean by lazy { val b = OracleIntelStats.scoreBands; b.size == 5 && (1..4).all { b[it][1] >= b[it - 1][1] } }

    private fun layoutRows(w: Int) { if (w == laidW) return; laidW = w; var y = 0f; for (r in rows) { r.layout(w); r.top = y; y += r.h }; total = y.toInt() }
    override fun onMeasure(ws: Int, hs: Int) { val w = MeasureSpec.getSize(ws); layoutRows(w); setMeasuredDimension(w, total) }
    override fun onDraw(c: Canvas) { layoutRows(width); for (r in rows) r.draw(c, width) }
    override fun onDetachedFromWindow() { anim?.cancel(); pulse = 0f; super.onDetachedFromWindow() }

    private companion object { val O_GOLD_C: Int = Color.parseColor("#FFD54A") }
}
