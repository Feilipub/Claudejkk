package btc.overlay

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import btc.engine.Metrics
import btc.engine.Regime
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Performance of the live (simulated) signals, filtered by 24 h / 7 d / 30 d. */
class StatsActivity : Activity() {
    private lateinit var body: LinearLayout
    private val periods = listOf("24 horas" to 1.0, "7 dias" to 7.0, "30 dias" to 30.0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Estatísticas", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("Só os sinais do PAINEL PRINCIPAL (motor de scalping) deste aparelho, simulados: BTCUSDT pelos preços da Binance com custo de US$ 6,40; XAUUSD, quando lido da corretora, entra na mesma soma em US$ por onça. As operações das Salas e do Oráculo NÃO entram aqui: o placar delas fica na faixa das salas e na janela do Oráculo. Não são resultados realizados.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
            addView(segmented(periods.map { it.first }, 0) { show(periods[it].second) }, lp(top = 18))
            addView(body, lp(top = 6))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
        show(1.0)
    }

    private fun show(days: Double) {
        body.removeAllViews()
        val since = System.currentTimeMillis() - (days * 86_400_000).toLong()
        val (trades, events) = TradeLog(this).read(since)
        val m = Metrics.of(trades, days)
        val entries = events.count { it.type == "ENTRY" }
        val fmt = { v: Double -> String.format(Locale("pt", "BR"), "%,.0f", v) }

        body.addView(card().apply {
            addView(text("Resumo", 16f, Theme.TEXT, Theme.MEDIUM))
            grid(this, listOf(
                "Sinais emitidos" to "$entries", "Operações encerradas" to "${m.trades}",
                "Vencedoras" to "${trades.count { it.win }}", "Perdedoras" to "${trades.count { !it.win }}",
                "Taxa de acerto" to if (m.trades == 0) "–" else "${"%.1f".format(m.winRate)}%",
                "Resultado líquido" to "${fmt(m.net)} US$ (por 1 BTC / 1 onça)",
                "Profit factor" to if (m.profitFactor.isNaN()) "–" else "%.2f".format(m.profitFactor),
                "Drawdown máximo" to "${fmt(m.maxDrawdown)} US$ (por 1 BTC / 1 onça)",
                "Alertas de saída" to "${events.count { it.type == "ALERT_SAIDA" }}",
                "Possíveis reversões" to "${events.count { it.type == "ALERT_REVERSAO" }}",
                "Falsos sinais" to "${m.falseSignals}", "Duração média" to if (m.trades == 0) "–" else "${"%.0f".format(m.avgBars)} min",
            ))
        }, lp(top = 12))

        body.addView(card().apply {
            addView(text("Por regime de mercado", 16f, Theme.TEXT, Theme.MEDIUM))
            val rows = Regime.entries.mapNotNull { r -> trades.filter { it.regime == r }.takeIf { it.isNotEmpty() }?.let { r.label to it } }
            if (rows.isEmpty()) addView(text("Sem operações no período.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
            rows.forEach { (label, l) -> addView(row(label, "${l.size} op · ${"%.0f".format(l.count { it.win } * 100.0 / l.size)}% · ${fmt(l.sumOf { it.pnlNet })} US$"), lp(top = 8)) }
        }, lp(top = 12))

        body.addView(card().apply {
            addView(text("Por horário (seu fuso)", 16f, Theme.TEXT, Theme.MEDIUM))
            val byHour = trades.groupBy { Instant.ofEpochMilli(it.entryTime).atZone(ZoneId.systemDefault()).hour }.toSortedMap()
            if (byHour.isEmpty()) addView(text("Sem operações no período.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
            byHour.forEach { (h, l) -> addView(row("%02d h".format(h), "${l.size} op · ${"%.0f".format(l.count { it.win } * 100.0 / l.size)}% · ${fmt(l.sumOf { it.pnlNet })} US$"), lp(top = 8)) }
        }, lp(top = 12))

        body.addView(card(stroke = android.graphics.Color.parseColor("#78350F"), fill = android.graphics.Color.parseColor("#1C1408")).apply {
            addView(text("Backtest fora da amostra (jul–dez/2026)", 15f, android.graphics.Color.parseColor("#FBBF24"), Theme.MEDIUM))
            addView(text("Paper trading: estes são os sinais do motor de scalping seguidos sobre preços reais, sem nenhuma ordem enviada. No laboratório (BTCUSDT M1, custo US$ 6,40) o modo padrão fez 200 operações fora da amostra, 32,5% com lucro, profit factor 0,86: nenhuma configuração testada deu lucro depois do spread", 13f, android.graphics.Color.parseColor("#FDE68A"), Theme.REGULAR).apply { maxLines = 14 }, lp(top = 6))
        }, lp(top = 12))
    }

    private fun grid(parent: LinearLayout, cells: List<Pair<String, String>>) {
        cells.chunked(2).forEach { pair ->
            parent.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                pair.forEach { (k, v) ->
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(text(k, 12f, Theme.MUTED, Theme.REGULAR))
                        addView(text(v, 17f, Theme.TEXT, Theme.BOLD).apply { fontFeatureSettings = Theme.TNUM }, lp(top = 3))
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
            }, lp(top = 12))
        }
    }

    private fun row(k: String, v: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(text(k, 13f, Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(dpi(120), LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(text(v, 13f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM; gravity = Gravity.END }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
}
