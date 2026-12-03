package btc.overlay

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import btc.engine.Agents
import btc.engine.BacktestStats
import btc.engine.CouncilConfig
import btc.engine.Mode
import btc.engine.Report
import btc.engine.RobotState
import btc.engine.Sample
import btc.engine.Stance
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.text
import java.util.Locale

/** TRADING WAR ROOM: the 15 specialists, what each one says right now and why, and the central decision. */
class WarRoomActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var central: TextView
    private lateinit var centralSub: TextView
    private lateinit var screenLine: TextView
    private class AgentViews(val stance: TextView, val why: TextView, val perf: TextView)
    private val views = HashMap<Int, AgentViews>()
    private val agents = Agents.specialists().map { Triple(it.id, it.name, it.specialty) } + Triple(Agents.MASTER, Agents.MASTER_NAME, Agents.MASTER_SPECIALTY)
    private val tick = object : Runnable { override fun run() { refresh(); main.postDelayed(this, 1000) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(24), dpi(16), dpi(28))
            addView(text("Trading War Room", 22f, Theme.TEXT, Theme.BOLD))
            addView(text("15 especialistas analisam cada vela M1 fechada. Cada um usa dados diferentes e diz o que viu; quem não tem dado real aparece como indisponível.", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 4 }, lp(top = 4))
            addView(card(stroke = Theme.ACCENT).apply {
                central = text("", 15f, Theme.TEXT, Theme.BOLD).apply { setLineSpacing(dpi(4).toFloat(), 1f); fontFeatureSettings = Theme.TNUM }
                centralSub = text("", 12.5f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 8; fontFeatureSettings = Theme.TNUM }
                addView(central); addView(centralSub, lp(top = 8))
            }, lp(top = 14))
            addView(controls(), lp(top = 12))
            addView(card().apply {
                addView(text("Leitura da tela do MetaTrader", 15f, Theme.TEXT, Theme.MEDIUM))
                screenLine = text("", 12.5f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 8 }
                addView(screenLine, lp(top = 6))
            }, lp(top = 12))
            for ((id, name, spec) in agents) addView(agentCard(id, name, spec), lp(top = 10))
            addView(text("Confiança = força da evidência do próprio especialista, de 0 a 100. Não é probabilidade de lucro. O histórico ao vivo só conta chamadas cujo resultado já foi observado, 5 velas depois, descontado o custo; com menos de ${CouncilConfig().minDecisions} chamadas ele não altera o peso de ninguém.", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 8 }, lp(top = 16))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
    }

    private fun controls() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        fun row(vararg b: TextView) = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL
            b.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, dpi(46), 1f).apply { if (i > 0) marginStart = dpi(8) }) } }
        fun c() = RobotHub.controller.also { if (it == null) say("Inicie o painel flutuante primeiro.") }
        addView(row(
            button("INICIAR ROBÔ", Theme.BUY, Color.parseColor("#052E16"), true) { c()?.start() },
            button("PAUSAR ROBÔ", Theme.STROKE, Theme.TEXT, false) { c()?.pause() }))
        addView(row(
            button("ATIVAR EXECUÇÃO AUTOMÁTICA", Theme.ACCENT, Theme.ACCENT, false) {
                AlertDialog.Builder(this@WarRoomActivity).setTitle("Ativar execução automática?")
                    .setMessage("O robô passará a abrir e fechar posições sozinho, dentro dos limites de risco que você configurou. Em paper trading nenhuma ordem sai do aparelho.")
                    .setPositiveButton("Ativar") { _, _ -> c()?.setAuto(true) { why -> say(if (why == null) "Execução automática LIGADA" else "Não ativada: $why") } }
                    .setNegativeButton("Cancelar", null).show() },
            button("MODO MANUAL", Theme.STROKE, Theme.TEXT, false) { c()?.setAuto(false) { say("Modo manual: nada é executado sem você") } }), lp(top = 8))
        addView(row(
            button("APROVAR ENTRADA", Theme.BUY, Theme.BUY, false) { c()?.approve { say(it.message) } },
            button("FECHAR POSIÇÃO", Theme.STROKE, Theme.TEXT, false) { c()?.closePosition { say(it) } }), lp(top = 8))
        addView(button("EMERGÊNCIA / STOP ALL", Theme.SELL, Color.WHITE, true) { c()?.emergency { say(it.joinToString("\n")) } }, lp(top = 8, h = 50))
        addView(row(
            button("Liberar emergência", Theme.STROKE, Theme.MUTED, false) { c()?.clearEmergency() },
            button("Conferi a plataforma", Theme.STROKE, Theme.MUTED, false) { c()?.reconcile(); say("Estado seguro encerrado. Confira sempre a posição real no MetaTrader.") }), lp(top = 8))
        addView(button("Configurar robô, limites e permissões", Theme.STROKE, Theme.TEXT, false) { startActivity(Intent(this@WarRoomActivity, RobotSetupActivity::class.java)) }, lp(top = 8, h = 46))
    }

    private fun agentCard(id: Int, name: String, specialty: String) = card().apply {
        setPadding(dpi(16), dpi(12), dpi(16), dpi(14))
        val stance = text("–", 13f, Theme.MUTED, Theme.BOLD).apply { gravity = Gravity.END; fontFeatureSettings = Theme.TNUM }
        addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(text(String.format(Locale.US, "%02d · %s", id, name), 14.5f, Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(stance) })
        addView(text(specialty, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 2))
        val why = text("", 12.5f, Theme.TEXT, Theme.REGULAR).apply { maxLines = 4 }
        val perf = text("", 11.5f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3; fontFeatureSettings = Theme.TNUM }
        addView(why, lp(top = 6)); addView(perf, lp(top = 4))
        views[id] = AgentViews(stance, why, perf)
    }

    private fun say(s: String) { if (s.isNotEmpty()) Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    private fun refresh() {
        val o = RobotHub.output; val d = o?.decision
        if (o == null) { central.text = "Robô parado"; centralSub.text = "Inicie o painel flutuante na tela principal e toque em INICIAR ROBÔ."; }
        else {
            val risk = d?.reports?.firstOrNull { it.agent == Agents.RISK }
            central.text = buildString {
                append("${o.instrument.symbol} — M1\n")
                if (d != null) {
                    val side = if (d.buy >= d.sell) "COMPRA" else "VENDA"
                    append("${maxOf(d.buy, d.sell)}/15 AGENTES: $side\n")
                    append("PESO PONDERADO: ${(d.score * 100).toInt()}%  ·  FONTES INDEPENDENTES: ${d.families}\n")
                    append("RISK MANAGER: ${if (d.vetoed) "VETOU" else "APROVADO"}\n")
                    append("MASTER STRATEGIST: ${d.action.label}\n")
                }
                append("STATUS: ${o.state.label}")
            }
            central.setTextColor(when (o.state) { RobotState.SAIA -> Theme.EXIT; RobotState.PAUSADO -> Theme.MUTED; else -> Theme.TEXT })
            centralSub.text = buildString {
                append("Modo ${o.mode.label}" + (if (o.mode == Mode.AUTONOMO) (if (o.autoEnabled) " (execução automática ligada)" else " (execução automática desligada)") else "") + " · ${o.venue.label}\n")
                if (d != null) append("Compra ${d.buy} · Venda ${d.sell} · Neutro ${d.neutral} · Sair ${d.exit} · Indisponível ${d.unavailable} · decisão em ${d.micros / 1000.0} ms\n")
                if (d?.vetoed == true && risk != null) append("Veto: ${risk.reasons.joinToString("; ")}\n")
                o.plan?.let { append(String.format(Locale.US, "Plano: %s %.2f lote · entrada %.2f · stop técnico %.2f · alvo técnico %.2f · risco %.2f · resultado estimado no alvo %.2f\n", if (it.dir > 0) "compra" else "venda", it.lots, it.entry, it.stop, it.target, it.risk, it.reward)) }
                o.position?.let { append(String.format(Locale.US, "Posição: %s %.2f lote a %.2f · stop %.2f · alvo %.2f · resultado %+.2f\n", if (it.dir > 0) "compra" else "venda", o.positionLots, it.entryPrice, o.stop, o.target, o.positionPnl)) }
                append(String.format(Locale.US, "Preço %.2f · spread %s · dados com %d ms · %s", o.price, if (o.spread.isNaN()) "desconhecido" else String.format(Locale.US, "%.2f", o.spread), minOf(o.dataAgeMs, 99_999), if (o.connected) "conectado" else "SEM CONEXÃO"))
                if (o.blocks.isNotEmpty()) append("\nBloqueios: " + o.blocks.joinToString("; "))
                if (o.message.isNotEmpty()) append("\n" + o.message)
            }
        }
        val s = RobotHub.screen
        screenLine.text = when {
            RobotHub.accessibility == null && !RobotHub.captureActive -> "Desligada. Só é necessária para ler XAUUSD, para usar o bid/ask real da corretora e para o robô tocar nos botões (modo Copiloto em conta demo/real)."
            s == null -> "Aguardando o MetaTrader ficar em primeiro plano. Nenhum outro aplicativo é lido."
            s.sensitive -> "Tela com dados sensíveis: leitura descartada."
            else -> "Plataforma: ${s.platform ?: "não identificada"} · ativo: ${s.symbolText ?: "–"} · timeframe: ${s.timeframe ?: "–"}\n" +
                (if (s.bid.isNaN()) "preços não lidos" else String.format(Locale.US, "venda %.2f · compra %.2f · lote %s", s.bid, s.ask, if (s.lots.isNaN()) "?" else s.lots.toString())) +
                "\nBotões: " + (if (s.buyButton != null && s.sellButton != null) "identificados" else "não identificados") +
                (if (s.position != null) " · posição vista: ${if (s.position!!.dir > 0) "compra" else "venda"} ${s.position!!.lots}" else "") +
                (if (s.issues.isEmpty()) "\nLeitura confiável." else "\nDÚVIDAS (o robô não age): " + s.issues.joinToString("; "))
        }
        val reports = d?.reports?.associateBy { it.agent } ?: emptyMap()
        val perf = RobotHub.perf; val inst = o?.instrument
        for ((id, v) in views) {
            val r: Report? = reports[id]
            v.stance.text = if (r == null) "–" else r.stance.label + if (r.stance != Stance.INDISPONIVEL && id < Agents.RISK) " ${(r.strength * 100).toInt()}" else if (r.veto) " · VETO" else ""
            v.stance.setTextColor(when (r?.stance) { Stance.COMPRA -> Theme.BUY; Stance.VENDA -> Theme.SELL; Stance.SAIR -> Theme.EXIT; Stance.INDISPONIVEL -> Theme.IDLE; else -> if (r?.veto == true) Theme.EXIT else Theme.MUTED })
            v.why.text = r?.reasons?.take(3)?.joinToString(" · ") ?: "sem análise ainda"
            v.perf.text = if (id >= Agents.RISK) (r?.data?.takeIf { it.isNotEmpty() }?.let { "Usa: " + it.joinToString(", ") } ?: "") else buildString {
                if (r != null && r.data.isNotEmpty()) append("Usa: " + r.data.take(6).joinToString(", ") + (if (r.data.size > 6) "…" else "") + "\n")
                append("Ao vivo: " + (if (inst == null) "–" else perf.status(id, inst, CouncilConfig().minDecisions)))
                BacktestStats.test[id]?.let { if (inst?.symbol == "BTCUSDT") append(String.format(Locale.US, " · backtest fora da amostra: %.1f%% bruto, %.1f%% após custo (%d chamadas)", it.second * 100, it.third * 100, it.first)) }
            }
        }
    }

    override fun onResume() { super.onResume(); main.post(tick) }
    override fun onPause() { main.removeCallbacks(tick); super.onPause() }
}
