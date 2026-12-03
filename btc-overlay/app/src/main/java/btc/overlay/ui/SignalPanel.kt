package btc.overlay.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.ConnStatus
import btc.engine.Level
import btc.engine.ScalpSignal
import btc.engine.ScalpState
import btc.overlay.PanelMode
import btc.overlay.Prefs
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the main floating panel displays. [signal] is null until the first analysis. */
class PanelData(val signal: ScalpSignal?, val conn: ConnStatus?, val secondsToClose: Int, val source: String, val lastAlert: String = "")

/**
 * FLOATING CONTROL CENTER: the main panel. Everything it prints comes from the [ScalpSignal] of the
 * scalping engine; it holds no logic of its own. Mode, theme, colours, text size and visible fields
 * follow [Prefs] and are re-applied with [restyle].
 */
class SignalPanel(ctx: Context, private val prefs: Prefs) : LinearLayout(ctx) {
    private val card = GradientDrawable()
    private val state = tv(19f, true); private val sub = tv(11.5f, false)
    private val compactLine = tv(14f, true)
    private val lines = List(9) { tv(11.5f, false).apply { maxLines = 3 } }
    private val body = LinearLayout(ctx).apply { orientation = VERTICAL }
    private var th = prefs.theme; private var sc = prefs.colors; private var scale = 1f
    private val hhmmss = SimpleDateFormat("HH:mm:ss", Locale.US)
    var mode = prefs.mode; private set
    private var last: PanelData? = null

    init {
        orientation = VERTICAL; background = card; elevation = ctx.dp(10f)
        addView(compactLine); addView(state); addView(sub); addView(body)
        lines.forEach { body.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(4) }) }
        restyle()
    }

    private fun tv(size: Float, bold: Boolean) = TextView(context).apply {
        tag = size; typeface = if (bold) Theme.BOLD else Theme.REGULAR; includeFontPadding = false; fontFeatureSettings = Theme.TNUM; ellipsize = TextUtils.TruncateAt.END
    }

    /** Applies the current preferences (mode, theme, colours, text size, opacity). */
    fun restyle(newMode: PanelMode = prefs.mode) {
        mode = newMode; th = prefs.theme; sc = prefs.colors; scale = prefs.textScale / 100f; alpha = prefs.panelAlpha / 100f
        card.cornerRadius = context.dp(if (mode == PanelMode.COMPACTO) 14f else 20f); card.setColor(th.surface)
        val pad = context.dpi(if (mode == PanelMode.COMPACTO) 9 else 13); setPadding(pad, pad, pad, pad)
        for (v in listOf(state, sub, compactLine) + lines) { v.textSize = (v.tag as Float) * scale; v.setTextColor(if (v === sub || v in lines) th.muted else th.text) }
        val compact = mode == PanelMode.COMPACTO
        compactLine.visibility = if (compact) VISIBLE else GONE; compactLine.maxLines = if (prefs.horizontal) 1 else 4
        state.visibility = if (compact) GONE else VISIBLE; sub.visibility = state.visibility; body.visibility = state.visibility
        last?.let { apply(it) }
    }

    fun colorOf(g: ScalpSignal?) = when { g == null || g.blocked.isNotEmpty() -> Theme.IDLE; g.exit -> Theme.EXIT; g.state == ScalpState.COMPRA -> sc.buy; g.state == ScalpState.VENDA -> sc.sell
        g.early != 0 -> Theme.REVERSAL; else -> Theme.IDLE }

    private fun title(g: ScalpSignal?) = when { g == null -> "AGUARDAR"; g.blocked.isNotEmpty() -> "AGUARDAR"; g.exit -> "SAIA DA OPERAÇÃO"; else -> g.state.label }
    private fun price(x: Double) = if (x.isNaN()) "–" else String.format(Locale("pt", "BR"), "%,.2f", x)
    private fun pct(x: Double?) = if (x == null) "sem calibração" else "${Math.round(x * 100)}%"
    private fun arrow(d: Int) = if (d > 0) "compra" else "venda"

    fun apply(d: PanelData) {
        last = d; val g = d.signal; val c = colorOf(g)
        card.setStroke(context.dpi(if (g != null && (g.state != ScalpState.AGUARDAR || g.exit)) 2 else 1), Color.argb(200, Color.red(c), Color.green(c), Color.blue(c)))
        val sym = (g?.symbol ?: prefs.symbol).removeSuffix("USDT")
        val dur = g?.duration?.takeIf { g.state != ScalpState.AGUARDAR || g.early != 0 }
        if (mode == PanelMode.COMPACTO) {
            val sep = if (prefs.horizontal) "  |  " else "\n"
            val parts = arrayListOf(sym, title(g))
            if (g != null && g.blocked.isEmpty() && prefs.showStrength) parts += "${g.strength}"
            if (prefs.showDuration) parts += dur?.likely?.replace(" candles", "c")?.replace(" candle", "c") ?: "–"
            if (prefs.showCountdown) parts += "${d.secondsToClose}s"
            compactLine.text = parts.joinToString(sep); compactLine.setTextColor(if (c == Theme.IDLE) th.text else c)
            return
        }
        state.text = title(g); state.setTextColor(if (c == Theme.IDLE) th.text else c)
        val head = arrayListOf(g?.symbol ?: prefs.symbol)
        if (prefs.showPrice && g != null) head += price(g.price)
        if (prefs.showCountdown) head += "fecha em ${d.secondsToClose}s"
        sub.text = head.joinToString("  ·  ")
        val t = ArrayList<String>()
        if (g == null) t += "Aguardando os primeiros dados reais…"
        else if (g.blocked.isNotEmpty()) t += g.blocked
        else {
            if (g.exit && g.exitWhy.isNotEmpty()) t += "Motivo da saída: ${g.exitWhy}"
            if (g.early != 0) t += "SINAL EM FORMAÇÃO: ${arrow(g.early)} — só vale se confirmar no fechamento"
            if (g.attention) t += "ATENÇÃO: o sinal perdeu força (risco ${g.risk}/100)"
            if (g.reversal) t += "POSSÍVEL REVERSÃO contra a operação"
            if (prefs.showStrength) t += "Força ${g.strength}/100 (${arrow(g.dir)})  ·  Qualidade ${g.quality.label}  ·  Confiança ${pct(g.confidence)}"
            if (prefs.showDuration) t += if (dur != null) "Duração provável ${dur.likely}  ·  esperado ${dur.expected}  ·  risco de inversão ${dur.reversalRisk.risk}"
                else if (g.duration == null) "Duração: sem base estatística para ${g.symbol}" else "Duração: aparece quando houver sinal"
            if (g.pos != null) t += String.format(Locale.US, "Entrada %.2f há %d candles  ·  resultado bruto %+.2f", g.pos!!.entry, g.ageBars, g.pnl)
            t += "Motivo: ${g.reason}"
            if (mode == PanelMode.PROFISSIONAL) {
                t += "Momentum ${g.momentum.weak}  ·  Pressão " + (g.pressure?.let { (if (g.pressureSide > 0) "compradora " else "vendedora ") + level(it) } ?: "sem dados de fluxo") + "  ·  ${g.regime.label}"
                if (prefs.showIndicators) {
                    t += "${g.favor} indicadores a favor  ·  ${g.against} contra"
                    t += g.families.filter { it.available > 0 }.joinToString("  ") { it.group.label.take(4) + (if (it.toward >= 0.3) "▲" else if (it.toward <= -0.3) "▼" else "•") }
                }
                t += "Sinal às ${hhmmss.format(Date(g.time))} a ${price(g.pos?.entry ?: g.price)}  ·  análise em ${if (g.latencyMicros >= 1000) "${g.latencyMicros / 1000} ms" else "${g.latencyMicros} µs"}"
                t += "Validade: ${g.validity}"
            }
        }
        if (prefs.showConnection) {
            val cs = d.conn; val q = g?.takeIf { it.blocked.isEmpty() }?.let { "dados ${it.dataQuality}%" } ?: ""
            t += listOf(d.source, cs?.let { conn(it) } ?: "", q).filter { it.isNotEmpty() }.joinToString("  ·  ") + (g?.dataProblems?.takeIf { it.isNotEmpty() }?.let { "\nFaltando: " + it.joinToString(", ") } ?: "")
        }
        if (d.lastAlert.isNotEmpty()) t += "Aviso: ${d.lastAlert}"
        lines.forEachIndexed { k, v -> if (k < t.size) { v.text = t[k]; v.visibility = VISIBLE; v.setTextColor(if (t[k].startsWith("ATENÇÃO") || t[k].startsWith("POSSÍVEL") || t[k].startsWith("SINAL EM") || t[k].startsWith("Motivo da saída")) Theme.REVERSAL else if (k == 0 && g?.blocked?.isNotEmpty() == true) Theme.EXIT else th.muted) } else v.visibility = GONE }
        if (t.size > lines.size) lines.last().text = t.subList(lines.size - 1, t.size).joinToString("\n").also { lines.last().maxLines = 6 }
    }

    private fun level(l: Level) = when (l) { Level.BAIXO -> "baixa"; Level.MODERADO -> "moderada"; Level.ELEVADO -> "elevada" }
    private fun conn(c: ConnStatus) = when (c.state) { ConnStatus.State.AO_VIVO -> "ao vivo"; ConnStatus.State.ATRASADO -> "ATRASADO"; ConnStatus.State.RECONECTANDO -> "reconectando"; ConnStatus.State.CONECTANDO -> "conectando" }
}
