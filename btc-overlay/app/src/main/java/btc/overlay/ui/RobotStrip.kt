package btc.overlay.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.Action
import btc.engine.Agents
import btc.engine.ExecStatus
import btc.engine.Mode
import btc.engine.RobotOutput
import btc.engine.RobotState
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.util.Locale

/** Robot section of the floating panel: state, council, plan, risk, and the control buttons. */
class RobotStrip(ctx: Context, private val on: Listener) : LinearLayout(ctx) {
    interface Listener { fun startPause(); fun auto(); fun approve(); fun close(); fun emergency(); fun warRoom() }

    private val state = line(12.5f, Theme.TEXT, true).apply { maxLines = 2 }
    private val council = line(11.5f, Theme.TEXT, false)
    private val plan = line(11f, Theme.MUTED, false).apply { maxLines = 2 }
    private val status = line(11f, Theme.MUTED, false).apply { maxLines = 2 }
    private val bStart = btn("INICIAR") { on.startPause() }; private val bAuto = btn("AUTO") { on.auto() }
    private val bClose = btn("FECHAR") { on.close() }; private val bStop = btn("STOP") { on.emergency() }
    private val bApprove = btn("APROVAR ENTRADA") { on.approve() }

    init {
        orientation = VERTICAL
        addView(android.view.View(ctx).apply { setBackgroundColor(Theme.STROKE) }, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dpi(1)).apply { topMargin = ctx.dpi(8) })
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(state, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(line(11.5f, Theme.ACCENT, true).apply { text = "sala ›"; setPadding(ctx.dpi(8), ctx.dpi(4), 0, ctx.dpi(4)); setOnClickListener { on.warRoom() } }) }
        addView(head, lp(8)); addView(council, lp(4)); addView(plan, lp(3)); addView(status, lp(3))
        addView(bApprove, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dpi(34)).apply { topMargin = ctx.dpi(8) })
        val row = LinearLayout(ctx).apply { orientation = HORIZONTAL }
        for ((k, b) in listOf(bStart, bAuto, bClose, bStop).withIndex()) row.addView(b, LayoutParams(0, ctx.dpi(32), 1f).apply { if (k > 0) marginStart = ctx.dpi(5) })
        addView(row, lp(8))
        paint(bStop, Theme.SELL, true); paint(bApprove, Theme.BUY, true)
        apply(null)
    }

    private fun lp(top: Int) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpi(top) }
    private fun line(size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        textSize = size; setTextColor(color); typeface = if (bold) Theme.BOLD else Theme.REGULAR; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false; fontFeatureSettings = Theme.TNUM
    }
    private fun btn(label: String, click: () -> Unit) = TextView(context).apply {
        text = label; textSize = 10.5f; typeface = Theme.BOLD; gravity = Gravity.CENTER; maxLines = 1; letterSpacing = 0.03f
        background = GradientDrawable().apply { cornerRadius = context.dp(9f) }
        isClickable = true; setOnClickListener { click() }
    }.also { paint(it, Theme.STROKE, false) }
    private fun paint(v: TextView, color: Int, filled: Boolean) {
        (v.background as GradientDrawable).apply { setColor(if (filled) color else Color.TRANSPARENT); setStroke(context.dpi(1), color) }
        v.setTextColor(if (filled) Color.WHITE else Theme.TEXT)
    }

    fun apply(o: RobotOutput?) {
        if (o == null) { state.text = "ROBÔ · PAUSADO"; state.setTextColor(Theme.MUTED); council.text = "15 especialistas aguardando"; plan.text = ""; status.text = "Toque em INICIAR"; bApprove.visibility = GONE; return }
        val color = when (o.state) { RobotState.SAIA -> Theme.EXIT; RobotState.PAUSADO -> Theme.MUTED; RobotState.MONITORANDO -> Theme.REVERSAL
            RobotState.POSICAO_ABERTA, RobotState.EXECUTANDO -> if ((o.position?.dir ?: 1) > 0) Theme.BUY else Theme.SELL; RobotState.PREPARANDO -> Theme.ACCENT; else -> Theme.TEXT }
        // the strip is still shown for an open position after assisted execution was switched off: say so, or INICIAR and AUTO look alive
        state.text = "${o.instrument.symbol} · M1 · ${o.state.label}" + (if (o.entriesOff) " · execução assistida DESLIGADA: sem novas entradas" else ""); state.setTextColor(color)
        val d = o.decision
        council.text = if (d == null) "15 especialistas: sem decisão ainda" else {
            val lead = if (d.buy >= d.sell) "${d.buy}/15 COMPRA" else "${d.sell}/15 VENDA"
            val risk = if (d.vetoed) "RISCO: VETO" else "RISCO: OK"
            "$lead · ${(d.score * 100).toInt()}% · $risk" + if (d.unavailable > 0) " · ✕${d.unavailable}" else ""
        }
        council.setTextColor(if (d?.vetoed == true) Theme.EXIT else Theme.TEXT)
        val p = o.position; val pl = o.plan; val us = Locale.US
        plan.text = when {
            // no live quote = no result to show: never a number computed on a stale price
            p != null -> String.format(us, "%s %.2f lote · entrada %.2f · stop %.2f · alvo %.2f · ", if (p.dir > 0) "Compra" else "Venda", o.positionLots, p.entryPrice, o.stop, o.target) + (if (o.positionPnl.isNaN()) "sem cotação" else String.format(us, "%+.2f", o.positionPnl))
            pl != null -> String.format(us, "%s %.2f lote · entrada %.2f · stop %.2f · alvo %.2f · risco %.2f", if (pl.dir > 0) "Compra" else "Venda", pl.lots, pl.entry, pl.stop, pl.target, pl.risk)
            d != null && d.action == Action.NAO_OPERAR -> d.master.reasons.firstOrNull() ?: ""
            else -> ""
        }
        val modeTxt = o.mode.label + (if (o.mode == Mode.AUTONOMO) (if (o.autoEnabled) " LIGADO" else " desligado") else "") + " · " + o.venue.label
        status.text = if (o.message.isNotEmpty()) "$modeTxt · ${o.message}" else if (o.blocks.isNotEmpty() && p == null) "$modeTxt · ${o.blocks.first()}" else modeTxt
        status.setTextColor(if (o.state == RobotState.SAIA) Theme.EXIT else Theme.MUTED)
        bStart.text = if (o.state == RobotState.PAUSADO) "INICIAR" else "PAUSAR"
        bAuto.text = if (o.autoEnabled) "MANUAL" else "AUTO"; paint(bAuto, if (o.autoEnabled) Theme.ACCENT else Theme.STROKE, o.autoEnabled)
        bApprove.visibility = if (o.exec?.status == ExecStatus.AGUARDANDO_APROVACAO && o.state == RobotState.PREPARANDO) VISIBLE else GONE
        bClose.alpha = if (p != null) 1f else 0.4f
    }
}
