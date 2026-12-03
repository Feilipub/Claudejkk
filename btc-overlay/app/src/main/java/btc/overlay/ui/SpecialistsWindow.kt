package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Opinion
import btc.engine.OpinionChange
import btc.engine.SpecialistPanel
import btc.overlay.Prefs
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The second floating icon: a disc coloured by the specialists' overall opinion, with the buy / sell head-count. */
class SpecialistsIcon(ctx: Context, private val prefs: Prefs) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Theme.BOLD }
    private var buy = 0; private var sell = 0; private var overall = 0; private var has = false

    fun set(p: SpecialistPanel?) { has = p != null; buy = p?.buyers?.size ?: 0; sell = p?.sellers?.size ?: 0; overall = p?.overall ?: 0; alpha = prefs.iconAlpha / 100f; invalidate() }

    override fun onDraw(c: Canvas) {
        val r = width / 2f; val col = if (overall > 0) prefs.colors.buy else if (overall < 0) prefs.colors.sell else Theme.IDLE
        fill.color = prefs.theme.surface; c.drawCircle(r, r, r - 2, fill)
        ring.color = col; ring.strokeWidth = r * 0.12f; c.drawCircle(r, r, r - ring.strokeWidth, ring)
        txt.color = prefs.theme.text; txt.textSize = r * 0.42f
        c.drawText(if (has) "$buy▲ $sell▼" else "15", r, r + txt.textSize * 0.1f, txt)
        txt.color = prefs.theme.muted; txt.textSize = r * 0.26f; c.drawText("ESPEC.", r, r + r * 0.55f, txt)
    }
}

/**
 * SPECIALISTS PANEL: the independent floating window opened by the second icon. It prints the
 * [SpecialistPanel] computed by the engine from real data; rows expand on tap.
 */
class SpecialistsWindow(ctx: Context, private val prefs: Prefs, onClose: () -> Unit) : LinearLayout(ctx) {
    private val th = prefs.theme
    private val head = tv(15f, true); private val summary = tv(11.5f, false); private val timeline = tv(11f, false)
    private val list = LinearLayout(ctx).apply { orientation = VERTICAL }
    private val rows = HashMap<Int, Pair<TextView, TextView>>(); private val open = HashSet<Int>()
    private val hhmm = SimpleDateFormat("HH:mm", Locale.US)
    /** The header is the drag handle (set by the service). */
    val handle: View

    init {
        orientation = VERTICAL; elevation = ctx.dp(14f); alpha = prefs.panelAlpha.coerceAtLeast(70) / 100f
        background = GradientDrawable().apply { cornerRadius = ctx.dp(18f); setColor(th.surface); setStroke(ctx.dpi(1), Theme.STROKE) }
        setPadding(ctx.dpi(12), ctx.dpi(10), ctx.dpi(12), ctx.dpi(10))
        val close = tv(15f, true).apply { text = "✕"; setPadding(ctx.dpi(12), ctx.dpi(4), ctx.dpi(4), ctx.dpi(4)); setOnClickListener { onClose() } }
        val top = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(head, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)); addView(close) }
        handle = top
        addView(top); addView(summary, lp(6)); addView(timeline, lp(6))
        val scroll = ScrollView(ctx).apply { addView(list); isVerticalScrollBarEnabled = false }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = ctx.dpi(8) })
        for (id in 1..15) {
            val line = tv(12f, true).apply { setPadding(0, ctx.dpi(7), 0, ctx.dpi(3)) }; val detail = tv(11f, false).apply { visibility = GONE; setPadding(ctx.dpi(10), 0, 0, ctx.dpi(6)) }
            line.setOnClickListener { if (!open.add(id)) open.remove(id); detail.visibility = if (id in open) VISIBLE else GONE }
            rows[id] = line to detail; list.addView(line); list.addView(detail)
        }
        set(null, emptyList())
    }

    private fun tv(size: Float, bold: Boolean) = TextView(context).apply { textSize = size * prefs.textScale / 100f; typeface = if (bold) Theme.BOLD else Theme.REGULAR; setTextColor(if (bold) th.text else th.muted); includeFontPadding = false }
    private fun lp(top: Int) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpi(top) }
    private fun name(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
    private fun color(d: Int) = if (d > 0) prefs.colors.buy else if (d < 0) prefs.colors.sell else th.text

    fun set(p: SpecialistPanel?, changes: List<OpinionChange>) {
        if (p == null) { head.text = "ESPECIALISTAS"; summary.text = "Aguardando dados reais suficientes para analisar."; timeline.text = ""; list.visibility = GONE; return }
        list.visibility = VISIBLE
        head.text = "ESPECIALISTAS · ${p.symbol} · ${p.overallLabel}"; head.setTextColor(color(p.overall))
        val sb = StringBuilder(p.why)
        sb.append("\nCompra: ").append(p.buyers.joinToString(", ") { it.title }.ifEmpty { "ninguém" })
        sb.append("\nVenda: ").append(p.sellers.joinToString(", ") { it.title }.ifEmpty { "ninguém" })
        if (p.divergences.isNotEmpty()) sb.append("\nDivergências: ").append(p.divergences.take(3).joinToString("; "))
        p.duration?.let { sb.append("\nDuração mais provável: ${it.likely} · intervalo esperado: ${it.expected} · risco de inversão: ${it.reversalRisk.risk}\nBase: ${it.why}") }
            ?: sb.append("\nDuração: sem base estatística para ${p.symbol}")
        sb.append("\nQualidade dos dados: ${p.dataQuality}% dos indicadores com dado real. A duração é uma faixa histórica, não uma garantia.")
        summary.text = sb
        timeline.text = if (changes.isEmpty()) "Linha do tempo: opinião ${p.overallLabel} desde o início desta sessão"
            else "Linha do tempo:\n" + changes.takeLast(4).joinToString("\n") { "${hhmm.format(Date(it.time))}  ${name(it.from)} → ${name(it.to)}  (${it.why})" }
        for (o in p.opinions) { val (line, detail) = rows.getValue(o.id)
            line.text = "${o.id}. ${o.title}: ${o.stance}" + (if (o.available && o.dir != 0) " · ${o.intensity}/100" else ""); line.setTextColor(if (!o.available) th.muted else color(o.dir))
            detail.text = describe(o) }
    }

    private fun describe(o: Opinion): String {
        val sb = StringBuilder("Leitura: ").append(o.reading.ifEmpty { "sem leitura clara" })
        if (!o.available) return sb.toString()
        if (o.pros.isNotEmpty()) sb.append("\nA favor: ").append(o.pros.joinToString("; "))
        if (o.cons.isNotEmpty()) sb.append("\nContra: ").append(o.cons.joinToString("; "))
        if (o.dir != 0) sb.append("\nConfiança calibrada: ").append(o.confidence?.let { "${Math.round(it * 100)}% das ${o.confidenceN} chamadas passadas terminaram com lucro depois do custo" } ?: "sem histórico para calibrar")
        if (o.invalidation.isNotEmpty()) sb.append("\nInvalida se: ").append(o.invalidation.joinToString("; "))
        if (prefs.specDurations && o.dir != 0) sb.append("\nDuração: ").append(o.duration?.let { "mais provável ${it.likely}, esperado ${it.expected}" } ?: "sem histórico")
        return sb.toString()
    }
}
