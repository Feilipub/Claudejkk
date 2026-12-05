package btc.overlay

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import btc.engine.TonyJournal
import btc.engine.TonyProfile
import btc.engine.TonyRecord
import btc.engine.TonyStats
import btc.engine.TonyStatsLive
import btc.engine.TonyTrade
import btc.overlay.ui.Miami
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * History and performance of Trader Tony. Two things that are never mixed: what the LAB measured on past data (a count, not a promise), and
 * the JOURNAL of this device (every operation he recommended here). A journal result is a difference between reference prices, simulated,
 * unless the user marked the operation as really taken and really left.
 */
class TonyActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var body: LinearLayout
    private val br = Locale("pt", "BR"); private val stamp = SimpleDateFormat("dd/MM HH:mm:ss", br)
    private val gold = Color.parseColor("#E8C15A"); private val warn = Color.parseColor("#FBBF24")
    private var sym = "BTCUSDT"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this); sym = prefs.tonyAsset
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val syms = listOf("BTCUSDT", "XAUUSD")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Trader Tony", 30f, gold, Miami.script(this@TonyActivity)))
            addView(text("HISTÓRICO E DESEMPENHO", 12f, Theme.MUTED, Theme.BOLD).apply { letterSpacing = 0.14f }, lp(top = 2))
            addView(text("O Tony é o segundo modo de operação: um operador independente que recebe as salas, os revisores, as mentes, as máquinas, o Oráculo e o conselho dele, e decide sozinho, uma operação por vez. Ele recomenda preços; nunca envia ordem. A personalidade está só nas falas: nenhuma regra de risco muda com ela.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 10))
            addView(segmented(syms, syms.indexOf(sym).coerceAtLeast(0)) { sym = syms[it]; show() }, lp(top = 16))
            addView(body, lp(top = 4)) }
        setContentView(ScrollView(this).apply { background = Miami.backdrop(context, Miami.BG_STREET); addView(col) })
    }
    override fun onResume() { super.onResume(); show() }

    private fun n(x: Double, d: Int = 2) = if (x.isNaN() || x.isInfinite()) "–" else String.format(br, "%,.${d}f", x)
    private fun s(x: Double, d: Int = 2) = if (x.isNaN() || x.isInfinite()) "–" else String.format(br, "%+,.${d}f", x)
    private fun pct(x: Double) = if (x.isNaN()) "–" else String.format(br, "%.0f%%", x * 100)
    private fun rows(into: LinearLayout, items: List<Pair<String, String>>) { for ((k, v) in items) into.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
        addView(text(k, 13f, Theme.MUTED, Theme.REGULAR), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(text(v, 13f, Theme.TEXT, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }) }, lp(top = 7)) }

    private fun show() {
        body.removeAllViews()
        // the journal is read from what the service saved; while the service runs it is written when an operation closes and once a minute
        val j = TonyJournal(); runCatching { j.restore(prefs.tonyJournal(sym)) }
        val cost = if (sym == "BTCUSDT") prefs.costBtc.toDouble() else Double.NaN
        body.addView(labCard(), lp(top = 12))
        body.addView(card().apply {
            addView(text("Diário deste aparelho · $sym", 16f, Theme.TEXT, Theme.MEDIUM))
            addView(text("Cada linha é uma recomendação do Tony acompanhada por preço. Entrada e saída são preços de referência lidos do mercado, não execuções: o seu preço no MetaTrader pode ser outro (spread, atraso do toque, slippage). " +
                (if (sym == "BTCUSDT") "O custo descontado é o seu, das configurações: US$ ${n(cost)} por operação de 1 BTC." else "O custo descontado é o padrão do ouro; XAUUSD não tem medição de laboratório.") +
                " Só conta como REAL a operação que você marcou na janela (ENTREI DE VERDADE e SAÍ DE VERDADE).", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
            stats(this, "Tudo", TonyStatsLive.of(j, cost, sym, null))
            for (p in TonyProfile.entries) stats(this, "Perfil " + p.label, TonyStatsLive.of(j, cost, sym, p))
        }, lp(top = 14))
        val trades = j.trades.filter { it.symbol == sym }.asReversed()
        body.addView(card().apply {
            addView(text("Operações (${trades.size})", 16f, Theme.TEXT, Theme.MEDIUM))
            if (trades.isEmpty()) addView(text("Nenhuma operação encerrada ainda neste ativo. O Tony só entra quando a oportunidade passa nos critérios dele; no perfil Moderado isso foi cerca de 1 vez por dia no teste.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
            for (t in trades.take(100)) addView(trade(t, cost), lp(top = 12))
            if (trades.size > 100) addView(text("Mostrando as 100 mais recentes de ${trades.size}.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 10))
        }, lp(top = 14))
        if (trades.isNotEmpty()) body.addView(button("Apagar o diário de $sym", Theme.STROKE, Theme.TEXT, filled = false) {
            android.app.AlertDialog.Builder(this).setTitle("Apagar o diário do Tony em $sym?").setMessage("As operações e os contadores deste ativo serão apagados. Não dá para desfazer. Com a central ligada, pare a central antes: ela regrava o diário que tem na memória.")
                .setPositiveButton("Apagar") { _, _ -> prefs.saveTonyJournal(sym, ""); show() }.setNegativeButton("Cancelar", null).show() }, lp(top = 14, h = 44))
    }

    private fun stats(into: LinearLayout, title: String, st: TonyStatsLive) {
        into.addView(text(title.uppercase(br), 11f, gold, Theme.BOLD).apply { letterSpacing = 0.1f }, lp(top = 14))
        val known = st.closed - st.unknown
        rows(into, listOf("Oportunidades analisadas" to "${st.analysed}", "Entradas recomendadas" to "${st.entries}", "Operações encerradas" to "${st.closed}" + (if (st.unknown > 0) " (${st.unknown} sem resultado conhecido)" else ""),
            "Reais informadas por você" to "${st.real} de $known", "Com lucro depois do custo" to pct(st.hitRate), "Profit factor" to n(st.profitFactor), "Expectativa por operação" to s(st.expectancy),
            "Resultado líquido" to s(st.net) + " por unidade", "Drawdown máximo" to n(st.maxDrawdown), "Duração média" to (if (st.meanMinutes.isNaN()) "–" else n(st.meanMinutes, 1) + " min")))
    }

    private fun trade(t: TonyTrade, cost: Double): View = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
        val net = if (!t.known) Double.NaN else if (cost.isNaN()) t.net else t.gross - cost; val btc = t.symbol == "BTCUSDT"; val d = if (btc) 0 else 2
        addView(text((if (t.dir > 0) "COMPRA" else "VENDA") + " · " + t.play.label + " · " + t.profile.label, 14f, if (t.dir > 0) Theme.BUY else Theme.SELL, Theme.BOLD))
        addView(text(stamp.format(Date(t.entryTime)) + " → " + stamp.format(Date(t.exitTime)) + " · " + t.bars + " candles · " + t.regime.label, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 3))
        addView(text("Entrada ${n(t.entry, d)} · saída ${n(t.exit, d)} · stop ${n(t.stop0, d)}" + (if (t.stopFinal != t.stop0) " → ${n(t.stopFinal, d)}" else "") +
            " · alvos ${n(t.t1, d)} / ${n(t.t2, d)} / ${n(t.t3, d)}", 12f, Theme.TEXT, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM }, lp(top = 3))
        if (!t.realEntry.isNaN()) addView(text("Sua entrada informada: ${n(t.realEntry, d)}" + (if (!t.realExit.isNaN()) " · sua saída informada: ${n(t.realExit, d)}" else " · saída real não informada"), 12f, Theme.TEXT, Theme.REGULAR), lp(top = 3))
        addView(text(t.kind.label + ": " + t.exitReason, 12f, Theme.TEXT, Theme.REGULAR), lp(top = 3))
        addView(text((if (!t.known) "Sem resultado" else "Bruto ${s(t.gross, d)} · líquido ${s(net, d)}") + " · " + t.resultLabel + " · a favor até ${n(t.mfe, d)}, contra até ${n(t.mae, d)}", 12f,
            if (!t.known) Theme.MUTED else if (net > 0) Theme.BUY else Theme.SELL, Theme.MEDIUM), lp(top = 3))
        // the decision trace: what he saw and why, folded
        val trace = text("Motivo da entrada: " + t.entryReason + (if (t.trace.isEmpty()) "" else "\n• " + t.trace.joinToString("\n• ")), 11.5f, Theme.MUTED, Theme.REGULAR).apply { visibility = View.GONE }
        addView(text("ver a decisão completa ▾", 12f, gold, Theme.MEDIUM).apply { isClickable = true; setOnClickListener { trace.visibility = if (trace.visibility == View.VISIBLE) View.GONE else View.VISIBLE } }, lp(top = 5))
        addView(trace, lp(top = 4))
    }

    private fun labCard() = card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#E61C1408")).apply {
        addView(text("O que o laboratório mediu", 16f, warn, Theme.MEDIUM))
        if (sym != "BTCUSDT") { addView(text("XAUUSD não foi medido. Aqui o Tony usa um modelo neutro: lê estrutura, momentum e as salas, mas não tem tabela de frequência de alvo (mostra \"probabilidade indisponível\") nem resultado de teste. Trate como leitura, não como estratégia testada.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6)); return@apply }
        addView(text("BTCUSDT M1, período de teste ${TonyStats.testFrom} a ${TonyStats.testTo}, simulação em candles fechados com entrada na abertura do candle seguinte e custo de US$ 6,40 por operação de 1 BTC. Tudo o que foi ajustado veio do período anterior (${TonyStats.selFrom} a ${TonyStats.selTo}).", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
        for (p in TonyProfile.entries) { val r = TonyRecord.of(sym, p) ?: continue
            addView(text(("Tony " + p.label).uppercase(br), 11f, gold, Theme.BOLD).apply { letterSpacing = 0.1f }, lp(top = 12))
            rows(this, listOf("Operações no teste" to "${r.ops} (${n(r.perDay, 1)} por dia)", "Com lucro depois do custo" to pct(r.hit), "Líquido por operação" to s(r.net) + " ± " + n(r.netSe),
                "Antes do custo" to s(r.gross), "Stop pago no fechamento do candle" to s(r.netStopAtClose), "Profit factor" to n(r.profitFactor), "Líquido por dia" to s(r.netPerDay), "Duração média" to n(r.meanMinutes, 1) + " min"))
            addView(text(if (r.paysCost) "Passou no critério escrito antes da medição." else "Não paga o custo: o resultado não se distingue de zero ou é negativo.", 12f, if (r.paysCost) Theme.BUY else warn, Theme.MEDIUM), lp(top = 6)) }
        addView(text("Conclusão honesta: o Tony NÃO mostrou lucro depois do custo. Ele perde menos por dia que o Oráculo e que as salas principalmente porque opera muito menos, não porque acerta mais. Por operação, o perfil Agressivo não se distingue das salas. " +
            "O período de teste já tinha sido usado por laboratórios anteriores, então nem ele é uma medição virgem. Entradas dentro do candle em formação não foram validadas e estão desligadas. Nada foi medido em telefone. Relatório: docs/tony-lab.md.", 12.5f, Theme.TEXT, Theme.REGULAR), lp(top = 12))
    }
}
