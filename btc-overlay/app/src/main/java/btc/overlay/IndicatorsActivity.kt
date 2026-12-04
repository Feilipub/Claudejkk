package btc.overlay

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Group
import btc.engine.IndicatorRow
import btc.engine.Indicators
import btc.engine.Output
import btc.engine.Phase
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Detailed panel of the 86 indicators in their ten groups: value, direction, vote, weight,
 * availability and last update of each one, refreshed every second while the overlay runs.
 */
class IndicatorsActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val inds = Indicators.all()
    private lateinit var summary: TextView
    private lateinit var checks: TextView
    private lateinit var sourcesLine: TextView
    private val groupHeads = HashMap<Group, TextView>()
    private class RowViews(val value: TextView, val vote: TextView, val weight: TextView, val status: TextView)
    private val rows = HashMap<String, RowViews>()
    private val clock = SimpleDateFormat("HH:mm", Locale.US)
    private val tick = object : Runnable { override fun run() { refresh(); main.postDelayed(this, 1000) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(24), dpi(16), dpi(28))
            addView(text("86 indicadores · M1", 22f, Theme.TEXT, Theme.BOLD))
            addView(text("36 originais + 50 novos, em 10 grupos. Cada um vota compra (▲), venda (▼) ou neutro (●).", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }, lp(top = 4))
            addView(card().apply {
                summary = text("", 14f, Theme.TEXT, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM; setLineSpacing(dpi(3).toFloat(), 1f) }
                sourcesLine = text("", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }
                addView(summary); addView(sourcesLine, lp(top = 8))
            }, lp(top = 14))
            addView(card().apply {
                addView(text("10 verificações de entrada", 15f, Theme.TEXT, Theme.MEDIUM))
                checks = text("", 13f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
                addView(checks, lp(top = 8))
            }, lp(top = 12))
            for (g in Group.entries) addView(groupCard(g), lp(top = 12))
            addView(text("Peso = participação do indicador no consenso ponderado neste momento. Indicadores muito parecidos dividem um voto só. “Indisponível” = a fonte real não entregou dados; o indicador sai da conta e os pesos são redistribuídos. Nada é simulado.", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 8 }, lp(top = 16))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
    }

    private fun groupCard(g: Group) = card().apply {
        val head = text(g.label, 15f, Theme.TEXT, Theme.MEDIUM); groupHeads[g] = head
        addView(head)
        addView(headerRow(), lp(top = 10))
        for (ind in inds.filter { it.group == g }) {
            val name = text(ind.name + if (ind.isNew) " ·novo" else "", 12.5f, Theme.TEXT, Theme.REGULAR).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            val value = cell(Gravity.END); val vote = cell(Gravity.CENTER); val weight = cell(Gravity.END); val status = cell(Gravity.END)
            rows[ind.name] = RowViews(value, vote, weight, status)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(value, LinearLayout.LayoutParams(dpi(64), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(vote, LinearLayout.LayoutParams(dpi(26), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(weight, LinearLayout.LayoutParams(dpi(42), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(status, LinearLayout.LayoutParams(dpi(58), LinearLayout.LayoutParams.WRAP_CONTENT))
            }, lp(top = 7))
        }
    }

    private fun headerRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        fun h(s: String, w: Int, g: Int) = text(s, 10.5f, Theme.MUTED, Theme.MEDIUM).apply { gravity = g }.also {
            addView(it, if (w == 0) LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) else LinearLayout.LayoutParams(dpi(w), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        h("INDICADOR", 0, Gravity.START); h("VALOR", 64, Gravity.END); h("VOTO", 26, Gravity.CENTER); h("PESO", 42, Gravity.END); h("ATUALIZ.", 58, Gravity.END)
    }

    private fun cell(g: Int) = text("–", 12f, Theme.MUTED, Theme.REGULAR).apply { gravity = g; fontFeatureSettings = Theme.TNUM; maxLines = 1 }

    override fun onResume() { super.onResume(); main.post(tick) }
    override fun onPause() { main.removeCallbacks(tick); super.onPause() }

    private fun fmt(v: Double): String {
        val a = kotlin.math.abs(v)
        return when { v.isNaN() -> "–"; a >= 1000 -> String.format(Locale.US, "%.0f", v); a >= 10 -> String.format(Locale.US, "%.1f", v); a >= 0.1 -> String.format(Locale.US, "%.2f", v); else -> String.format(Locale.US, "%.4f", v) }
    }

    private fun refresh() {
        val o: Output? = LiveState.out
        val list = o?.rows
        if (o == null || list == null || LiveState.updatedAt == 0L) {
            summary.text = "Painel flutuante desligado.\nInicie o painel para ver os valores ao vivo."; sourcesLine.text = ""; checks.text = "–"; return
        }
        val v = o.consensus
        val lead = if (o.weightedBuy >= o.weightedSell) "compra" else "venda"
        summary.text = "${v.total} INDICADORES ANALISADOS" + (if (LiveState.stale) " · DADOS ATRASADOS" else "") +
            "\nCompra: ${v.buy}   Venda: ${v.sell}   Neutros: ${v.neutral}   Indisponíveis: ${v.unavailable}" +
            "\nConsenso ponderado: ${(maxOf(o.weightedBuy, o.weightedSell) * 100).toInt()}% $lead (alvo ${(o.effectiveThreshold * 100).toInt()}%)" +
            "\nConcordância entre os que votam: ${((if (o.weightedBuy >= o.weightedSell) v.agreeBuy else v.agreeSell) * 100).toInt()}%" +
            "\nQualidade: ${v.quality}/100   Estabilidade: ${(v.stability * 100).toInt()}%" +
            "\nRegime: ${o.regime.label}   Risco: ${o.risk}" + (if (o.attention) " · ATENÇÃO" else "") +
            (if (v.conflicts.isNotEmpty()) "\nGrupos contra: " + v.conflicts.joinToString { it.label } else "") +
            (if (o.phase != Phase.NENHUM) "\n${o.phase.label} (${if (o.phaseDir > 0) "compra" else "venda"})" else "") +
            (o.intraBar?.let { ib -> if (ib.volumePace.isNaN()) "" else "\nRitmo do candle: volume ${String.format(Locale.US, "%.1f", ib.volumePace)}× · consenso ${pct(ib.startNet)} → ${pct(ib.nowNet)}" } ?: "")
        val s = LiveState.sources
        sourcesLine.text = "Fontes ao vivo — preço/volume/fluxo: Binance spot · livro de ofertas: ${onOff(s?.book)} · futuros (liquidações, mark/index, basis): ${onOff(s?.futures)} · open interest: ${onOff(s?.openInterest)}"
        checks.text = o.checks.joinToString("\n") { c -> (when (c.ok) { true -> "✓ "; false -> "✗ "; null -> "– " }) + c.name + (if (c.ok == null) " (sem dados)" else if (c.note.isNotEmpty()) ": ${c.note}" else "") } +
            "\nNota: ${o.grade.label} · ${o.entryScore}/100"
        for (g in Group.entries) {
            val m = v.groupMean(g)
            groupHeads[g]?.text = g.label + if (m.isNaN()) "  ·  sem dados" else "  ·  " + (if (m > 0.2) "▲" else if (m < -0.2) "▼" else "●") + " ${String.format(Locale.US, "%+.2f", m)}  ·  ${v.groupAvail[g.ordinal]}/${v.groupTotal[g.ordinal]}"
        }
        for (r in list) bind(r)
    }

    private fun pct(x: Double) = String.format(Locale.US, "%+d%%", (x * 100).toInt())
    private fun onOff(b: Boolean?) = if (b == true) "ok" else "indisponível"

    private fun bind(r: IndicatorRow) {
        val w = rows[r.name] ?: return
        w.value.text = fmt(r.value)
        if (!r.available) {
            w.vote.text = "–"; w.vote.setTextColor(Theme.MUTED); w.weight.text = "–"; w.status.text = "indisp."; w.status.setTextColor(Theme.EXIT); return
        }
        w.vote.text = if (r.vote > 0) "▲" else if (r.vote < 0) "▼" else "●"
        w.vote.setTextColor(if (r.vote > 0) Theme.BUY else if (r.vote < 0) Theme.SELL else Theme.MUTED)
        w.weight.text = if (r.counted) String.format(Locale.US, "%.1f%%", r.weight * 100) else "fora"
        w.status.text = if (r.lastUpdate > 0) clock.format(Date(r.lastUpdate)) else "–"
        w.status.setTextColor(if (r.liveOnly) Color.parseColor("#FBBF24") else Theme.MUTED)
    }
}
