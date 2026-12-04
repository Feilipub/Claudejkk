package btc.overlay

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import btc.engine.AlertType
import btc.engine.Group
import btc.engine.OracleLevel
import btc.engine.ScalpProfile
import btc.engine.ScalpProfiles
import btc.engine.ScalpStats
import btc.engine.SuperRoomStats
import btc.overlay.ui.Form.slider
import btc.overlay.ui.Form.toggle
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text

/**
 * The single place for every 5.0 preference: signals, families, main panel, specialists icon,
 * alerts, appearance, saved layouts and the opening. Changes are saved at once and pushed to the
 * running overlay; they survive closing the app.
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private var dirty = false

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); prefs = Prefs(this); build() }
    override fun onPause() { super.onPause(); push() }

    /** Sends the new preferences to the running overlay (once per batch of changes). */
    private fun push() { if (dirty && LiveState.running) startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)); dirty = false }
    private fun changed() { dirty = true }

    private fun section(title: String, note: String = "", fill: LinearLayout.() -> Unit) = card().apply {
        addView(text(title, 16f, Theme.TEXT, Theme.MEDIUM)); if (note.isNotEmpty()) addView(text(note, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 4)); fill()
    }
    private fun LinearLayout.label(s: String) = addView(text(s, 13f, Theme.TEXT, Theme.MEDIUM), lp(top = 14))
    private fun LinearLayout.sw(label: String, v: Boolean, desc: String = "", set: (Boolean) -> Unit) = addView(toggle(label, v, desc) { set(it); changed() }, lp(top = 8))
    private fun LinearLayout.sl(label: String, min: Int, max: Int, v: Int, step: Int = 1, fmt: (Int) -> String = { "$it" }, set: (Int) -> Unit) = addView(slider(label, min, max, v, step, fmt) { set(it); changed() }, lp(top = 12))
    private fun <T> LinearLayout.pick(all: List<T>, cur: T, name: (T) -> String, set: (T) -> Unit) = addView(segmented(all.map(name), all.indexOf(cur).coerceAtLeast(0)) { set(all[it]); changed() }, lp(top = 8))

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Configurações avançadas", 22f, Theme.TEXT, Theme.BOLD))
            addView(section("Perfil de scalping", "Mais agressivo = mais sinais e mais curtos, não mais lucro: no laboratório os três perfis perderam depois do spread.") {
                val pr = prefs.profile
                pick(ScalpProfile.entries, pr, { it.label }) { prefs.profile = it; build() }
                addView(text(listOf("Só o consenso dos indicadores com nota A+; cerca de 1 sinal por dia no teste.", "Aceita setups A e B, rompimentos, impulsos e retrações; cerca de 140 sinais por dia no teste.", "Reage a micro movimentos e, ao vivo, antes do candle fechar; cerca de 300 sinais por dia no teste.")[pr.ordinal], 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
                val k = prefs.knobs(pr); val d = ScalpProfiles.defaults(pr)
                if (k != d) addView(text("Ajuste manual ativo: sem calibração de confiança e duração (os números do laboratório valem só para o padrão do perfil).", 12f, Theme.REVERSAL, Theme.REGULAR), lp(top = 8))
                fun knob(label: String, name: String, v: Int, max: Int = 100, min: Int = 0) = sl(label, min, max, v, 5, { "$it" }) { prefs.setKnob(pr, name, it) }
                knob("Sensibilidade de entrada", "entry", k.entry)
                knob("Velocidade de confirmação", "speed", k.speed)
                knob("Sensibilidade ao momentum", "momentum", k.momentum)
                knob("Detecção antecipada de rompimentos", "breakout", k.breakout)
                knob("Detecção de microtendências", "microtrend", k.microtrend)
                knob("Sensibilidade a pullbacks", "pullback", k.pullback)
                knob("Detecção de reversões rápidas", "reversal", k.reversal)
                knob("Peso do momentum", "wMomentum", k.wMomentum, 200)
                knob("Peso do volume", "wVolume", k.wVolume, 200)
                knob("Peso do price action", "wPrice", k.wPrice, 200)
                knob("Tolerância a divergências", "divergence", k.divergence)
                knob("Sensibilidade à volatilidade", "volatility", k.volatility)
                sw("Confirmação intrabar", k.intrabar, "Entra antes do candle fechar, depois de o gatilho se manter por alguns segundos. Não pode ser testada com histórico de M1.") { prefs.setIntrabar(pr, it) }
                addView(button("Restaurar padrão do perfil ${pr.label}", Theme.STROKE, Theme.TEXT, false) { prefs.resetKnobs(pr); changed(); build() }, lp(top = 12))
                sw("Livro de ofertas e derivativos no consenso", prefs.liveOnly, "Dados reais ao vivo, mas sem histórico para backtest") { prefs.liveOnly = it }
            }, lp(top = 16))
            addView(section("Peso das famílias de indicadores", "100% = peso medido no laboratório. 0% tira a família do consenso (ela continua sendo mostrada). Candles vale 0 no padrão validado.") {
                for (g in Group.entries) sl(g.label, 0, 200, prefs.familyWeight(g), 10, { "$it%" }) { prefs.setFamilyWeight(g, it) }
            }, lp(top = 14))
            addView(section("Painel principal") {
                sw("Mostrar o painel", prefs.panelVisible) { prefs.panelVisible = it }
                label("Formato"); pick(PanelMode.entries, prefs.mode, { it.label }) { prefs.mode = it }
                label("Ao tocar no painel"); pick(listOf(TapAction.ALTERNAR, TapAction.ESPECIALISTAS, TapAction.INDICADORES, TapAction.CONFIGURAR, TapAction.NADA), prefs.panelTap, { it.label.substringAfter(' ').replaceFirstChar { c -> c.uppercase() } }) { prefs.panelTap = it }
                addView(button("Restaurar tamanho padrão das janelas", Theme.STROKE, Theme.TEXT, false) { prefs.resetSizes(); changed(); say("Tamanhos restaurados") }, lp(top = 12))
                sl("Opacidade", 30, 100, prefs.panelAlpha, 2, { "$it%" }) { prefs.panelAlpha = it }
                sl("Tamanho do texto", 80, 150, prefs.textScale, 5, { "$it%" }) { prefs.textScale = it }
                label("O que aparece")
                sw("Preço", prefs.showPrice) { prefs.showPrice = it }
                sw("Força, qualidade e confiança", prefs.showStrength) { prefs.showStrength = it }
                sw("Duração estimada", prefs.showDuration) { prefs.showDuration = it }
                sw("Indicadores e famílias (modo profissional)", prefs.showIndicators) { prefs.showIndicators = it }
                sw("Contagem regressiva do candle", prefs.showCountdown) { prefs.showCountdown = it }
                sw("Conexão e qualidade dos dados", prefs.showConnection) { prefs.showConnection = it }
                addView(text("Para ver só o sinal, desligue todos os itens acima.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
            }, lp(top = 14))
            addView(section("Ícone e painel dos especialistas", "O ícone tem posição própria; se for solto em cima do painel principal ele é afastado sozinho.") {
                sw("Mostrar o ícone dos especialistas", prefs.iconVisible) { prefs.iconVisible = it }
                label("Ao tocar no ícone"); pick(listOf(TapAction.ESPECIALISTAS, TapAction.INDICADORES, TapAction.CONFIGURAR, TapAction.NADA), prefs.iconTap, { it.label.substringAfter(' ').replaceFirstChar { c -> c.uppercase() } }) { prefs.iconTap = it }
                sl("Tamanho do ícone", 36, 80, prefs.iconSize, 2, { "$it dp" }) { prefs.iconSize = it }
                sl("Opacidade do ícone", 30, 100, prefs.iconAlpha, 2, { "$it%" }) { prefs.iconAlpha = it }
                sw("Mostrar a duração de cada especialista", prefs.specDurations) { prefs.specDurations = it }
            }, lp(top = 14))
            addView(section("Oráculo", "Porta-voz operacional dos especialistas: ENTRE NO SCALP (compra ou venda), SAIA DO SCALP e ATENÇÃO, com alvo, stop técnico e acompanhamento da operação. São avisos para você decidir no MetaTrader: o Oráculo nunca envia ordens.") {
                sw("Mostrar a janela do Oráculo", prefs.oracleVisible) { prefs.oracleVisible = it }
                sw("Oráculo fala em voz alta (entrada, saída e atenção)", prefs.oracleVoice) { prefs.oracleVoice = it }
                label("Agressividade das entradas do Oráculo"); pick(OracleLevel.entries.filter { it != OracleLevel.REFERENCIA }, prefs.oracleLevel, { it.label }) { prefs.oracleLevel = it; build() }
                addView(text(prefs.oracleLevel.let { "Consenso mínimo ${it.dirScore} · leitura rápida ${it.fastScore} · a leitura precisa durar ${it.holdSeconds} s dentro da vela. O nível muda só a sensibilidade para achar entradas: nunca o tamanho da posição. Mais sinais não significa mais acerto." + (ScalpStats.oracleLevels[it.name]?.let { s -> String.format(java.util.Locale("pt", "BR"), " Medido fora da amostra em BTCUSDT (candles fechados, custo incluído): %.0f operações por dia, %.0f%% terminaram com ganho, profit factor %.2f, resultado médio de US$ %.2f por operação por 1 BTC (US$ %.3f no lote 0,01).%s", s[0], s[1] * 100, s[2], s[3], s[3] / 100, if (s[3] < 0) " Resultado médio negativo: seguir todos os comandos perdeu dinheiro nesse período." else "") + " O aplicativo decide dentro do candle, não no fechamento: no teste curto desse modo (5 dias, leitura a cada 10 s) houve mais operações e o resultado médio foi pior, entre US$ −6,97 e −7,91 conforme o nível (docs/oracle-rapid-lab.md)." } ?: " Sem estatística medida para este nível.") }, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
                sl("Opacidade do Oráculo", 30, 100, prefs.oracleAlpha, 2, { "$it%" }) { prefs.oracleAlpha = it }
            }, lp(top = 14))
            addView(section("Super Salas", "Cada um dos 150 traders das salas tem um assistente revisor: uma lista fixa de conferências aritméticas sobre os mesmos candles, com uma memória de contagens. Nada aprende no aparelho. Medido só em BTCUSDT; XAUUSD: não medido.") {
                val st = SuperRoomStats; fun n(x: Double) = String.format(java.util.Locale("pt", "BR"), "%.2f", x).replace("-", "−")
                sw("Super Salas: assistentes revisores e relatório (informação)", prefs.superRooms, "Mostra, na tela das salas e no Oráculo (tamanho completo), a revisão de cada voto, o consenso ponderado, o contexto do mercado e a auditoria. Desligado, nada disso é calculado e as telas voltam a mostrar só as salas atuais.") { prefs.superRooms = it }
                sw("Usar o consenso ponderado das Super Salas nos alertas das salas", prefs.superAlerts, "Desligado por padrão: os alertas seguem as salas atuais. No teste: ${n(st.useTestNet)} contra ${n(st.baseTestNet)} por operação a 1 BTC depois do custo de US$ ${n(st.cost)}, " +
                    (if (st.beatsBaselineClearly) "diferença maior que dois erros-padrão" else "diferença dentro do ruído") + "; " + (if (st.paysCost) "alguma versão ficou acima de zero no teste, o que não garante resultado" else "nenhuma versão paga o custo") +
                    ". Ligar troca o lado e a duração dos alertas das salas; não muda o Oráculo nem os sinais do painel. Só vale com a chave de cima ligada.") { prefs.superAlerts = it }
            }, lp(top = 14))
            addView(section("Aparência") {
                label("Tema das janelas flutuantes"); pick(PanelTheme.entries, prefs.theme, { it.label }) { prefs.theme = it }
                label("Animações"); pick(listOf(0, 1, 2, 3), prefs.animLevel, { listOf("Desligadas", "Leves", "Normais", "Intensas")[it] }) { prefs.animLevel = it }
                sw("Gráficos auxiliares", prefs.showCharts, "Mini gráfico de candles, ondas de momentum e indicadores circulares") { prefs.showCharts = it }
                label("Cores de compra / venda"); pick(SignalColors.entries, prefs.colors, { it.label }) { prefs.colors = it }
            }, lp(top = 14))
            addView(section("Avisos", "Um aviso só toca quando o fato muda; atualizações de preço sem mudança ficam em silêncio.") {
                for (t in AlertType.entries) sw(t.label, prefs.alertOn(t)) { prefs.setAlert(t, it) }
                // the panel's fast exit: every number below comes from the generated lab tables of the chosen profile
                run { val pr = prefs.profile; val br = java.util.Locale("pt", "BR"); val m = btc.engine.PanelExitStats.m1[pr.name]; val s = btc.engine.PanelExitStats.sec[pr.name]; val st = btc.engine.PanelExit.status(pr)
                    fun n(x: Double) = String.format(br, "%+.2f", x).replace("-", "−")
                    if (m == null || s == null || st == 0) addView(text("Saída rápida do painel: não oferecida para o perfil ${pr.label} (não se sustentou no laboratório).", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
                    else sw("Saída rápida do painel", prefs.fastExit, "Dá o SAIA DA OPERAÇÃO dentro do candle quando o preço devolve o ganho, sem esperar o fechamento. " + (if (st == 2) "Passou no teste" else "Não comprovado no teste") +
                        String.format(br, " (perfil %s, mesmas entradas, por operação a 1 BTC): %s ± %.2f no M1 e %s ± %.2f em %.0f operações com dados de 1 segundo; devolução média do melhor ponto de US$ %.0f para US$ %.0f. Sai antes e devolve menos, mas corta operações que continuariam; as entradas seguem perdendo depois do custo.", pr.label, n(m[1]), m[2], n(s[1]), s[2], s[0], s[3], s[4])) { prefs.fastExit = it }
                    if (s != null) sw("Aviso: operação devolvendo", prefs.fastWarn, if (s[5] < 30) String.format(br, "Informação, não é comando. Desligado por padrão no perfil %s: só %.0f casos nos dados de 1 segundo, amostra insuficiente.", pr.label, s[5])
                        else String.format(br, "Informação, não é comando. Nos dados de 1 segundo veio antes da saída rápida em %.0f%% dos casos (mediana de %.0f s) e %.0f%% dos avisos foram alarme falso. Dispara em quase toda operação.", s[6] * 100, s[8], s[7] * 100)) { prefs.fastWarn = it } }
                label("Filtros")
                sw("Entradas só para notas A+ e A (no teste a nota não melhorou o acerto)", prefs.alertTopOnly) { prefs.alertTopOnly = it }
                sw("Avisos de BTCUSDT", prefs.alertBtc) { prefs.alertBtc = it }
                sw("Salas: saída calculada por indicadores", prefs.roomsCalcExit, "Em vez de só esperar alvo, stop ou relógio: fecha no alvo calculado (banda de 2 desvios da média de 20) e trava o lucro quando o preço devolve 0,2 ATR depois de andar 0,4 ATR a favor. " + btc.engine.RoomExit.MEASURED) { prefs.roomsCalcExit = it }
                sw("Salas: som e vibração de entrada e FECHE", prefs.roomsAlerts) { prefs.roomsAlerts = it }
                label("Seu custo")
                sl("Custo de ida e volta de uma operação a 1 BTC, em US$ (spread + comissão das duas pontas). Usado na faixa e na tela das salas e na tela de moedas; as estatísticas e o laboratório usam US$ 6,40", 5, 200, (prefs.costBtc * 10).toInt(), 1, { String.format(java.util.Locale("pt", "BR"), "US$ %.1f", it / 10f) }) { prefs.costBtc = it / 10f }
                addView(text(run {          // what MetaTrader really showed, by hour: a fact to set the cost with, not an estimate
                    val rows = prefs.spreadHours.split(';').mapIndexedNotNull { h, e -> val p = e.split(':'); val n = p.getOrNull(1)?.toIntOrNull() ?: 0; val sum = p.getOrNull(0)?.toDoubleOrNull() ?: 0.0
                        if (n < 20) null else String.format(java.util.Locale("pt", "BR"), "%02dh UTC: US$ %.2f (%d leituras)", h, sum / n, n) }
                    if (rows.isEmpty()) "Spread do BTC lido do MetaTrader: ainda sem leituras. Ele só é registrado quando a leitura da tela do MetaTrader está ligada (tela do robô) e o gráfico de BTC está na frente."
                    else "Spread do BTC lido do MetaTrader neste aparelho, média por hora (só o spread; some a comissão, se houver):\n" + rows.joinToString("\n") }, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
                sw("Avisos de XAUUSD", prefs.alertGold) { prefs.alertGold = it }
                sl("Não repetir o mesmo aviso por", 10, 600, prefs.alertRepeatSec, 10, { "$it s" }) { prefs.alertRepeatSec = it }
                label("Som e vibração")
                sw("Som", prefs.sound) { prefs.sound = it }
                pick(listOf(0, 1, 2), prefs.soundStyle, { listOf("Bipes", "Tons duplos", "Suave")[it] }) { prefs.soundStyle = it }
                sl("Volume", 10, 100, prefs.soundVolume, 5, { "$it%" }) { prefs.soundVolume = it }
                sw("Vibração", prefs.vibrate) { prefs.vibrate = it }
                sl("Intensidade da vibração", 30, 255, prefs.vibrateStrength, 15) { prefs.vibrateStrength = it }
            }, lp(top = 14))
            addView(section("Layouts salvos", "Guarda posição, tamanho, tema e campos visíveis dos dois elementos flutuantes.") {
                for (slot in 1..3) addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(button("Salvar layout $slot", Theme.STROKE, Theme.TEXT, false) { prefs.saveLayout(slot); say("Layout $slot salvo"); build() }, LinearLayout.LayoutParams(0, dpi(44), 1f))
                    addView(button(if (prefs.hasLayout(slot)) "Usar layout $slot" else "Vazio", Theme.ACCENT, Theme.ACCENT, false) { if (prefs.loadLayout(slot)) { changed(); push(); say("Layout $slot aplicado"); build() } },
                        LinearLayout.LayoutParams(0, dpi(44), 1f).apply { marginStart = dpi(10) })
                }, lp(top = 10))
            }, lp(top = 14))
            addView(section("Abertura e execução") {
                sw("Mostrar a introdução ao abrir o aplicativo", prefs.intro) { prefs.intro = it }
                sw("Execução assistida (experimental)", prefs.execEnabled, "Desligada por padrão. Mostra a faixa do robô no painel. No Copiloto cada ordem precisa da sua aprovação; no Autônomo com AUTO ligado o robô envia e fecha sozinho, dentro dos seus limites. Desligar aqui impede novas entradas, mas NÃO interrompe o stop e o alvo de uma posição já aberta: o robô continua cuidando dela até fechar. Nunca foi confirmada em um aparelho.") { prefs.execEnabled = it }
            }, lp(top = 14))
            addView(button("Restaurar configurações padrão", Theme.EXIT, Theme.EXIT, false) {
                AlertDialog.Builder(this@SettingsActivity).setTitle("Restaurar o padrão?").setMessage("Volta sinais, painéis, avisos e aparência ao padrão. Layouts salvos e histórico são mantidos.")
                    .setPositiveButton("Restaurar") { _, _ -> prefs.restoreDefaults(); changed(); push(); say("Padrão restaurado"); build() }.setNegativeButton("Cancelar", null).show()
            }, lp(top = 16, h = 48))
            addView(text(btc.overlay.ui.Miami.CREDITS, 11f, Theme.MUTED, Theme.REGULAR), lp(top = 16))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
    }

    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
