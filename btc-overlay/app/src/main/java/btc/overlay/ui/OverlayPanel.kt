package btc.overlay.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.ConnStatus
import btc.engine.Display
import btc.engine.Output
import btc.engine.Phase
import btc.engine.SourceStatus
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** What the floating panel displays. [out] is null until the first computation. */
data class PanelState(val out: Output?, val conn: ConnStatus?, val secondsToClose: Int, val stale: Boolean, val sources: SourceStatus? = null, val robot: btc.engine.RobotOutput? = null)

/** The floating glass card: state badge, price, quality chips, vote gauge, consensus, risk, countdown. */
class OverlayPanel(ctx: Context, private val symbol: String, robotListener: RobotStrip.Listener? = null, private val onDetails: () -> Unit = {}) : LinearLayout(ctx) {
    private val robotStrip = robotListener?.let { RobotStrip(ctx, it) }
    private val card = GradientDrawable().apply { cornerRadius = ctx.dp(22f); setColor(Theme.SURFACE) }
    private val badge = SignalBadge(ctx)
    private val title = text(20f, Theme.TEXT, Theme.BOLD).apply { letterSpacing = 0.03f }
    private val subtitle = text(12f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM }
    private val ring = CountdownRing(ctx)
    private val gradeChip = chip(); private val regimeChip = chip(); private val connChip = chip()
    private val gauge = VoteGauge(ctx)
    private val raw = text(11.5f, Theme.TEXT, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }
    private val weighted = text(11.5f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM; gravity = Gravity.END }
    private val countLine = text(11.5f, Theme.TEXT, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }
    private val detailsLink = text(11.5f, Theme.ACCENT, Theme.MEDIUM).apply { text = "ver ›"; gravity = Gravity.END; setPadding(context.dpi(8), context.dpi(4), 0, context.dpi(4)) }
    private val qualityLine = text(11f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM }
    private val phaseLine = text(11.5f, Theme.ACCENT, Theme.BOLD).apply { letterSpacing = 0.02f; visibility = GONE }
    private val riskLabel = text(11.5f, Theme.MUTED, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }
    private val riskBar = RiskBar(ctx)
    private val posLine = text(11f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM; maxLines = 2 }
    private val hint = text(11f, Theme.MUTED, Theme.MEDIUM).apply { maxLines = 2 }
    private val details = LinearLayout(ctx).apply { orientation = VERTICAL }
    private var shown: Display? = null
    private var tint = Theme.IDLE
    private val priceFmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale("pt", "BR")))

    var compact = false
        set(v) { field = v; (listOf(details, ring, subtitle) + listOfNotNull(robotStrip)).forEach { it.visibility = if (v) GONE else VISIBLE } }

    init {
        orientation = VERTICAL; background = card; elevation = ctx.dp(12f)
        setPadding(ctx.dpi(14), ctx.dpi(12), ctx.dpi(14), ctx.dpi(12))
        val words = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; addView(title); addView(subtitle) }
        val header = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(badge, LayoutParams(ctx.dpi(46), ctx.dpi(46)))
            addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dpi(10) })
            addView(ring, LayoutParams(ctx.dpi(34), ctx.dpi(34)).apply { marginStart = ctx.dpi(8) })
        }
        val chips = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            addView(gradeChip); addView(regimeChip, lp(start = 6)); addView(connChip, lp(start = 6))
        }
        val consensus = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; addView(raw); addView(weighted, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        val risk = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(riskLabel, LayoutParams(ctx.dpi(104), LayoutParams.WRAP_CONTENT))
            addView(riskBar, LayoutParams(0, ctx.dpi(5), 1f))
        }
        val counts = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(countLine, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)); addView(detailsLink)
        }
        detailsLink.setOnClickListener { onDetails() }
        details.addView(phaseLine, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(8) })
        details.addView(chips, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(10) })
        details.addView(counts, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(8) })
        details.addView(FrameLayout(ctx).apply { addView(gauge, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ctx.dpi(8))) },
            LayoutParams(LayoutParams.MATCH_PARENT, ctx.dpi(12)).apply { topMargin = ctx.dpi(10) })
        details.addView(consensus, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(6) })
        details.addView(qualityLine, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })
        details.addView(risk, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(6) })
        details.addView(posLine, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(5) })
        details.addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })
        addView(header); addView(details); robotStrip?.let { addView(it) }
        apply(PanelState(null, null, 60, true))
    }

    private fun lp(start: Int) = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dpi(start) }

    private fun text(size: Float, color: Int, face: android.graphics.Typeface) = TextView(context).apply {
        textSize = size; setTextColor(color); typeface = face; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
    }

    private fun chip() = text(10.5f, Theme.TEXT, Theme.MEDIUM).apply {
        setPadding(context.dpi(7), context.dpi(3), context.dpi(7), context.dpi(3))
        background = GradientDrawable().apply { cornerRadius = context.dp(8f); setColor(Theme.CARD); setStroke(context.dpi(1), Theme.STROKE) }
    }

    private fun setChip(v: TextView, label: String, color: Int) {
        v.text = label; v.setTextColor(color)
        (v.background as GradientDrawable).setStroke(context.dpi(1), Color.argb(110, Color.red(color), Color.green(color), Color.blue(color)))
    }

    fun apply(st: PanelState) {
        robotStrip?.apply(st.robot)
        val o = st.out
        val display = if (o == null || st.stale) Display.AGUARDANDO else o.display
        if (display != shown) { animateTint(Theme.colorOf(display)); shown = display }
        badge.signal = display
        title.text = when (display) {
            Display.COMPRA -> "COMPRA"; Display.VENDA -> "VENDA"; Display.SAIA -> "SAIA DA OPERAÇÃO"
            Display.REVERSAO -> "POSSÍVEL REVERSÃO"; Display.AGUARDANDO -> "AGUARDANDO"
        }
        val direction = display == Display.COMPRA || display == Display.VENDA
        title.textSize = if (direction) 22f else 15f
        title.maxLines = if (direction) 1 else 2
        subtitle.text = o?.let { "US$ ${priceFmt.format(it.price)}" } ?: symbol

        ring.progress = st.secondsToClose / 60f; ring.label = "${st.secondsToClose}"
        ring.color = if (st.secondsToClose <= 5) Theme.ACCENT else Theme.MUTED

        // connection
        val c = st.conn
        val (connText, connColor) = when {
            c == null -> "● conectando" to Theme.MUTED
            st.stale && c.state == ConnStatus.State.AO_VIVO -> "● atrasado" to Theme.EXIT
            c.state == ConnStatus.State.AO_VIVO -> "● ${c.latencyMs ?: "–"} ms" to Theme.BUY
            c.state == ConnStatus.State.ATRASADO -> "● atrasado" to Theme.EXIT
            c.state == ConnStatus.State.RECONECTANDO -> "● reconectando" to Theme.REVERSAL
            else -> "● conectando" to Theme.MUTED
        }
        setChip(connChip, connText, connColor)
        if (o == null) {
            setChip(gradeChip, "Nota –", Theme.MUTED); setChip(regimeChip, "Regime –", Theme.MUTED)
            raw.text = ""; weighted.text = ""; riskLabel.text = ""; riskBar.value = 0; posLine.text = ""
            countLine.text = "86 ind."; qualityLine.text = ""; phaseLine.visibility = GONE
            hint.text = c?.note?.ifEmpty { null } ?: "Carregando histórico da Binance…"; return
        }
        setChip(gradeChip, "Nota ${o.grade.label}", when (o.grade) { btc.engine.Grade.A_PLUS, btc.engine.Grade.A -> Theme.BUY; btc.engine.Grade.B -> Theme.REVERSAL; else -> Theme.MUTED })
        setChip(regimeChip, o.regime.label, Theme.TEXT)

        val v = o.consensus
        // gauge: agreement among the indicators that took a side; ticks at the minimum agreement
        val votes = IntArray(v.buy + v.sell) { i -> if (i < v.buy) 1 else -1 }
        gauge.set(votes, o.agreeMin)
        countLine.text = "${v.total} ind. · ▲${v.buy} ▼${v.sell} ●${v.neutral}" + if (v.unavailable > 0) " ✕${v.unavailable}" else ""
        val buyLead = o.weightedBuy >= o.weightedSell
        raw.text = "Concordância ${((if (buyLead) v.agreeBuy else v.agreeSell) * 100).toInt()}%"
        weighted.text = "pond. ${(maxOf(o.weightedBuy, o.weightedSell) * 100).toInt()}% / ${(o.effectiveThreshold * 100).toInt()}%"
        qualityLine.text = "Qualidade ${v.quality} · estabilidade ${(v.stability * 100).toInt()}%" + if (v.conflicts.isNotEmpty()) " · ${v.conflicts.size} grupo(s) contra" else ""
        if (o.phase == Phase.NENHUM || st.stale) phaseLine.visibility = GONE
        else {
            phaseLine.visibility = VISIBLE
            phaseLine.text = (when (o.phase) { Phase.EM_FORMACAO -> "EM FORMAÇÃO"; Phase.CONFIRMADO -> "CONFIRMADO"; else -> "INVALIDADO" }) + if (o.phaseDir > 0) " ▲ compra" else " ▼ venda"
            phaseLine.setTextColor(when (o.phase) { Phase.EM_FORMACAO -> Theme.ACCENT; Phase.CONFIRMADO -> if (o.phaseDir > 0) Theme.BUY else Theme.SELL; else -> Theme.MUTED })
        }

        val p = o.position
        if (p != null) {
            riskBar.value = o.risk
            riskLabel.text = if (o.attention) "⚠ ATENÇÃO · ${o.risk}" else "Risco ${o.risk} · ${shortLevel(o.risk)}"
            riskLabel.setTextColor(Theme.riskColor(o.risk))
            val pnl = p.pnl(o.price, 0.0)
            posLine.text = String.format(Locale("pt", "BR"), "%s %s · %+.2f%% · %+,.0f US$/BTC simulado",
                if (p.dir > 0) "Compra" else "Venda", priceFmt.format(p.entryPrice), p.pct(o.price), pnl)
        } else {
            riskBar.value = 0; riskLabel.text = "Sem posição"; riskLabel.setTextColor(Theme.MUTED)
            posLine.text = "Nota da próxima entrada: ${o.grade.label} (${o.entryScore}/100)"
        }
        val hit = o.calibratedHitRate?.let { " · acerto histórico ${o.grade.label}: ${(it * 100).toInt()}%" } ?: ""
        hint.text = when {
            st.stale -> "Dados atrasados: sinais pausados"
            display == Display.SAIA -> "Motivo: " + o.riskReasons.take(3).joinToString(", ")
            display == Display.REVERSAO -> "Sinais: " + o.reversalReasons.take(3).joinToString(", ")
            o.attention -> "Atenção: " + o.riskReasons.take(3).joinToString(", ")
            p == null && o.entryNotes.isNotEmpty() -> "Aguardando: " + o.entryNotes.take(2).joinToString(", ")
            else -> "Consenso ≠ probabilidade$hit"
        }
        hint.setTextColor(if (display == Display.SAIA) Theme.EXIT else if (display == Display.REVERSAO || o.attention) Theme.REVERSAL else Theme.MUTED)
    }

    /** Compact risk band names for the panel (full names: [ExitIntelligence.level]). */
    private fun shortLevel(r: Int) = when { r >= 75 -> "sair"; r >= 60 -> "elevado"; r >= 40 -> "moderado"; else -> "normal" }

    private fun animateTint(to: Int) {
        ValueAnimator.ofObject(ArgbEvaluator(), tint, to).apply {
            duration = 350
            addUpdateListener {
                tint = it.animatedValue as Int
                badge.color = tint
                card.setStroke(context.dpi(1), Color.argb(150, Color.red(tint), Color.green(tint), Color.blue(tint)))
            }
            start()
        }
    }
}
