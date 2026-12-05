package btc.overlay

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as Sys
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import btc.engine.Instrument
import btc.engine.Mode
import btc.engine.Readiness
import btc.engine.RiskLimits
import btc.engine.Venue
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text

/**
 * Robot setup: what each permission is for (the user grants every one by hand in Android's own
 * screens), which instrument, which execution mode and venue, the mandatory risk limits and the
 * privacy bands. Nothing here grants a permission silently.
 */
class RobotSetupActivity : Activity() {
    private lateinit var s: RobotSettings
    private lateinit var permStatus: TextView
    private lateinit var venueStatus: TextView
    private val fields = LinkedHashMap<String, EditText>()
    private val labels = HashMap<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); s = RobotSettings(this); build() }
    override fun onResume() { super.onResume(); refreshStatus() }

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(24), dpi(16), dpi(28))
            addView(text("Configurar o robô", 22f, Theme.TEXT, Theme.BOLD))
            addView(text("O robô começa sempre em paper trading: analisa com dados reais e simula as ordens dentro do aparelho. Nada é enviado à corretora até você mudar isso aqui, de propósito.", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 5 }, lp(top = 4))
            addView(permissionsCard(), lp(top = 14))
            addView(checkedCard(), lp(top = 12))
            addView(instrumentCard(), lp(top = 12))
            addView(modeCard(), lp(top = 12))
            addView(limitsCard(), lp(top = 12))
            addView(venueCard(), lp(top = 12))
            addView(privacyCard(), lp(top = 12))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
    }

    private fun para(t: String) = text(t, 12.5f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 12 }
    private fun say(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    private fun applyNow() { RobotHub.controller?.reload() }
    /** The configuration cannot change under an open position: says why, redraws the untouched choices and returns true. */
    private fun locked(): Boolean {
        val why = RobotHub.controller?.configLock() ?: return false
        say(why.replaceFirstChar { it.uppercase() } + "."); window.decorView.post { build(); refreshStatus() }; return true
    }

    // ---- permissions ----
    private fun permissionsCard() = card().apply {
        addView(text("Permissões (você concede cada uma)", 16f, Theme.TEXT, Theme.MEDIUM))
        permStatus = text("", 12.5f, Theme.TEXT, Theme.REGULAR).apply { maxLines = 8; setLineSpacing(dpi(3).toFloat(), 1f) }
        addView(permStatus, lp(top = 8))
        addView(para("1. Sobrepor a outros apps — mostra o painel por cima do MetaTrader. Obrigatória.\n2. Notificações — aviso fixo enquanto o painel ou a leitura de tela estão ligados.\n3. Acessibilidade (opcional) — lê ativo, timeframe, preços e botões dentro do MetaTrader 4/5 e toca no botão que você aprovar. Restrita a esses dois aplicativos; nunca lê campos de senha.\n4. Captura de tela (opcional) — reconhece o texto do gráfico quando a acessibilidade não o enxerga. O Android pergunta toda vez; os quadros são lidos na memória e descartados, nada é gravado, e um selo vermelho fica visível enquanto ela estiver ligada.\n\nSem as opcionais o robô funciona para BTCUSDT em paper trading. XAUUSD precisa da 3 (ela também diz qual aplicativo está na frente) e, se a 3 não enxergar os preços do gráfico, também da 4. A 4 sozinha não lê nada."), lp(top = 8))
        addView(button("1 · Abrir permissão de sobreposição", Theme.STROKE, Theme.TEXT, false) { startActivity(Intent(Sys.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }, lp(top = 12, h = 44))
        addView(button("2 · Permitir notificações", Theme.STROKE, Theme.TEXT, false) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2) else say("Já permitido nesta versão do Android") }, lp(top = 8, h = 44))
        addView(button("3 · Abrir configurações de acessibilidade", Theme.STROKE, Theme.TEXT, false) {
            AlertDialog.Builder(this@RobotSetupActivity).setTitle("Acessibilidade")
                .setMessage("Na próxima tela, procure “BTC Signal — leitura do MetaTrader” e ligue. Você pode desligar quando quiser no mesmo lugar. O serviço só enxerga o MetaTrader 4/5.")
                .setPositiveButton("Abrir") { _, _ -> startActivity(Intent(Sys.ACTION_ACCESSIBILITY_SETTINGS)) }.setNegativeButton("Agora não", null).show() }, lp(top = 8, h = 44))
        addView(button("4 · Ligar leitura da tela", Theme.ACCENT, Theme.ACCENT, false) {
            if (!Sys.canDrawOverlays(this@RobotSetupActivity)) say("Conceda primeiro a sobreposição (1): o selo vermelho de captura depende dela.")
            else @Suppress("DEPRECATION") startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), REQ_CAPTURE) }, lp(top = 8, h = 44))
        addView(button("Parar leitura da tela agora", Theme.SELL, Theme.SELL, false) { CaptureService.stop(this@RobotSetupActivity); permStatus.postDelayed({ refreshStatus() }, 400) }, lp(top = 8, h = 44))
    }

    @Deprecated("platform callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) { CaptureService.start(this, resultCode, data); permStatus.postDelayed({ refreshStatus() }, 600) }
        else if (requestCode == REQ_CAPTURE) say("Captura não autorizada. O robô segue sem ler a tela.")
    }

    private fun refreshStatus() {
        fun mark(ok: Boolean) = if (ok) "✓" else "✕"
        val notif = Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        permStatus.text = "${mark(Sys.canDrawOverlays(this))} Sobreposição    ${mark(notif)} Notificações\n${mark(RobotHub.accessibility != null)} Acessibilidade (MetaTrader)    ${mark(RobotHub.captureActive)} Leitura da tela ligada"
        val r = s.readiness
        venueStatus.text = "Paper trading concluído: ${r.paperTrades}/${Readiness.MIN_PAPER} operações · conta demo: ${r.demoTrades}/${Readiness.MIN_DEMO} operações\n" +
            "Destino atual: ${s.venue.label}" + (r.advice(Venue.REAL)?.let { "\nAviso: $it." } ?: "")
    }

    // ---- after a problem: the user checks the platform and says so ----
    private fun checkedCard() = card(stroke = Theme.EXIT).apply {
        addView(text("Depois de um problema", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(para("Quando o painel mostra “estado seguro” (ordem sem confirmação, fechamento que falhou, posição que sumiu, posição restaurada depois de um reinício, erro interno) ou a pausa por perdas consecutivas, o robô não abre novas entradas até você conferir a plataforma e tocar aqui. Perda de conexão é o único caso que se libera sozinho quando a conexão volta."), lp(top = 4))
        addView(button("CONFERI", Theme.EXIT, Theme.TEXT, false) {
            val c = RobotHub.controller
            if (c == null) say("O painel não está ligado: não há nada para liberar.")
            else AlertDialog.Builder(this@RobotSetupActivity).setTitle("Conferiu a plataforma?")
                .setMessage("Antes de confirmar, abra o MetaTrader e olhe a aba Negociação:\n\n• Há posição aberta que o painel não mostra? Feche-a à mão antes: o robô só assume sozinho a posição de uma ordem dele que apareceu em até 1 minuto depois do envio; qualquer outra ele não registra e não vai cuidar do stop dela.\n• O painel mostra posição que não existe mais? Deixe a aba Negociação do MetaTrader aberta por alguns segundos: o robô registra o fechamento quando a posição não aparece mais lá. O botão FECHAR do painel só resolve isso quando o robô já tinha lido essa posição na aba Negociação.\n• O painel mostra “posição restaurada após reinício”? O robô só volta a confiar nela quando a lê no MetaTrader: abra a aba Negociação. Se ela não estiver mais lá, o resultado fica registrado como desconhecido, sem preço inventado.\n• Veja o resultado real do dia: uma operação com resultado aproximado ou desconhecido pode não estar na perda diária do robô.\n\nConfirmar libera o estado seguro, a ordem sem confirmação e a pausa por perdas consecutivas. Os demais limites continuam valendo e o AUTO fica desligado até você tocar nele.")
                .setPositiveButton("CONFERI") { _, _ -> c.conferi { say(it) } }.setNegativeButton("Cancelar", null).show()
        }, lp(top = 10, h = 44))
    }

    // ---- instrument / mode ----
    private fun instrumentCard() = card().apply {
        addView(text("Ativo (sempre M1)", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(segmented(Instrument.all.map { it.symbol }, Instrument.all.indexOf(s.instrument)) { if (!locked()) { s.instrument = Instrument.all[it]; applyNow() } }, lp(top = 10))
        addView(para("BTCUSDT: dados reais da Binance (velas, negócios, livro, open interest, liquidações).\nXAUUSD: não existe fonte pública gratuita equivalente; o preço e o spread vêm da tela da sua corretora (permissão 3, mais a 4 se preciso, com o gráfico XAUUSD M1 aberto). Sem volume, livro nem derivativos, 4 especialistas ficam indisponíveis para o ouro, e o robô precisa de cerca de 80 minutos de velas contínuas antes da primeira decisão. O ouro nunca passou por backtest neste aplicativo."), lp(top = 8))
    }

    private fun modeCard() = card().apply {
        addView(text("Modo de execução", 16f, Theme.TEXT, Theme.MEDIUM))
        val modes = Mode.entries.toList()
        addView(segmented(modes.map { it.label }, modes.indexOf(s.mode)) { if (!locked()) { s.mode = modes[it]; applyNow(); if (modes[it] == Mode.AUTONOMO) warnAuto() } }, lp(top = 10))
        addView(para("Observador: só analisa e avisa. Nenhuma ordem.\nCopiloto: prepara a entrada e espera você tocar em APROVAR; a aprovação vale 20 segundos. Depois de aberta, a posição é vigiada: quando o preço toca o stop ou o alvo técnico o robô tenta fechar sozinho, mesmo no Copiloto ou pausado.\nAutônomo: abre e fecha sozinho, mas só depois de você tocar em AUTO no painel e com todos os limites abaixo preenchidos. Em paper trading funciona por completo. No MetaTrader ele abre pelo botão BUY/SELL de um clique e fecha pela aba Negociação (toque longo na posição › Fechar posição › Fechar com lucro/prejuízo), identificando cada item pelo texto antes de tocar; se algo não for reconhecido ele para e pede que você feche. Na conta real o Autônomo só liga depois de ${ScreenBroker.NEED_CLOSES} fechamentos automáticos confirmados em conta demo neste aparelho (feitos: ${s.autoCloses}). O lote nunca é alterado pelo robô."), lp(top = 8))
    }

    private fun warnAuto() {
        AlertDialog.Builder(this).setTitle("Modo Autônomo")
            .setMessage("Leia antes de usar:\n\n• Nos testes com dados históricos, as estratégias deste aplicativo PERDERAM dinheiro depois dos custos (spread). Automatizar não muda isso: só executa mais rápido.\n• O robô não coloca stop no MetaTrader. O stop dele só funciona com o MetaTrader aberto na frente, a tela ligada, internet e este aplicativo rodando. Se algo disso falhar, a posição fica aberta sem proteção.\n• O fechamento automático pela tela do MetaTrader não foi testado pelo desenvolvedor em um aparelho real. Comece em paper trading, depois conta demo, olhando a plataforma.\n• Os limites de risco continuam obrigatórios e o lote nunca aumenta sozinho.\n\nA execução só começa quando você tocar em AUTO no painel.")
            .setPositiveButton("Entendi", null).show()
    }

    // ---- risk limits ----
    private fun limitsCard() = card(stroke = Theme.ACCENT).apply {
        addView(text("Limites de risco (obrigatórios)", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(para("Sem todos preenchidos o robô não envia nem simula ordem. O lote é calculado só pelo risco por operação e pela distância do stop técnico; nunca aumenta depois de uma perda. Não existe martingale."), lp(top = 4))
        val l = s.limits
        fun f(key: String, label: String, value: String, decimal: Boolean = true) {
            addView(text(label, 12.5f, Theme.MUTED, Theme.REGULAR), lp(top = 10))
            val e = EditText(context).apply { setText(value); setTextColor(Theme.TEXT); textSize = 15f; setSingleLine()
                inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
                background = GradientDrawable().apply { cornerRadius = dp(10f); setColor(Color.TRANSPARENT); setStroke(dpi(1), Theme.STROKE) }; setPadding(dpi(12), dpi(8), dpi(12), dpi(8)) }
            fields[key] = e; labels[key] = label.substringBefore(" (").substringBefore(":"); addView(e, lp(top = 4))
        }
        fun n(x: Double?) = x?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() } ?: ""
        f("risk", "Risco máximo por operação (moeda da conta)", n(l?.maxRiskPerTrade))
        f("daily", "Perda diária máxima (moeda da conta)", n(l?.maxDailyLoss))
        f("trades", "Número máximo de operações por dia", l?.maxTradesPerDay?.toString() ?: "", false)
        f("losses", "Perdas consecutivas máximas", l?.maxConsecutiveLosses?.toString() ?: "", false)
        f("lots", "Exposição máxima (lotes)", n(l?.maxExposureLots))
        f("spread", "Spread máximo (em preço: BTC ≈ 6.4, ouro ≈ 0.2)", n(l?.maxSpread))
        f("slip", "Slippage máximo (em preço)", n(l?.maxSlippage))
        f("gap", "Tempo mínimo entre operações (segundos)", l?.minSecondsBetweenTrades?.toString() ?: "", false)
        f("from", "Horário permitido: da hora (UTC, 0–23)", l?.allowedHoursUtc?.minOrNull()?.toString() ?: "", false)
        f("to", "até a hora (UTC, 0–23)", l?.allowedHoursUtc?.maxOrNull()?.toString() ?: "", false)
        f("stale", "Bloquear com dados mais velhos que (ms)", l?.staleMs?.toString() ?: "", false)
        addView(button("Salvar limites", Theme.BUY, Color.parseColor("#052E16"), true) { saveLimits() }, lp(top = 14, h = 48))
        addView(text("Parada de emergência", 14f, Theme.TEXT, Theme.MEDIUM), lp(top = 16))
        addView(segmented(listOf("Fechar posições", "Manter posições"), if (s.closeOnEmergency) 0 else 1) { s.closeOnEmergency = it == 0 }, lp(top = 8))
        addView(para("A emergência sempre bloqueia novas entradas, desliga a execução automática e guarda o registro. Com “Fechar posições”, a emergência fecha na hora em paper trading; no MetaTrader ela tenta fechar pela aba Negociação (na conta real, só depois dos ${ScreenBroker.NEED_CLOSES} fechamentos comprovados em demo) e, se não conseguir, avisa para você fechar à mão. Confira sempre a plataforma depois de uma emergência."), lp(top = 6))
    }

    private fun saveLimits() {
        fun d(k: String) = fields[k]!!.text.toString().replace(',', '.').toDoubleOrNull()
        fun i(k: String) = fields[k]!!.text.toString().toIntOrNull()
        val from = i("from"); val to = i("to")
        if (locked()) return
        val missing = fields.filter { it.value.text.isNullOrBlank() }.keys
        if (missing.isNotEmpty()) { say("Falta preencher: " + missing.joinToString { labels[it] ?: it }); fields[missing.first()]?.requestFocus(); return }
        if (from == null || to == null || from !in 0..23 || to !in 0..23 || from > to) { say("Horas entre 0 e 23, e a hora inicial não pode ser maior que a final (para o dia inteiro: 0 até 23)."); return }
        val l = RiskLimits(d("risk") ?: 0.0, d("daily") ?: 0.0, i("trades") ?: 0, i("losses") ?: 0, d("lots") ?: 0.0, d("spread") ?: 0.0, d("slip") ?: -1.0, i("gap") ?: -1, (from..to).toSet(), (i("stale") ?: 0).toLong())
        val bad = l.problems()
        if (bad.isNotEmpty()) { say("Valor inválido em: " + bad.joinToString()); return }
        s.limits = l; applyNow()
        val warn = if (l.maxSpread < s.instrument.defaultCost) " Atenção: o spread máximo (${l.maxSpread}) é menor que o spread normal de ${s.instrument.symbol} (${s.instrument.defaultCost}); assim o robô nunca entra." else ""
        say("Limites salvos. O robô volta pausado: toque em INICIAR na faixa do robô, no painel (ela aparece com \"Execução assistida\" ligada nas Configurações, ou enquanto houver posição aberta ou ordem sem confirmação).$warn")
    }

    // ---- venue ----
    private fun venueCard() = card().apply {
        addView(text("Para onde vão as ordens", 16f, Theme.TEXT, Theme.MEDIUM))
        venueStatus = text("", 12.5f, Theme.TEXT, Theme.REGULAR).apply { maxLines = 6; setLineSpacing(dpi(3).toFloat(), 1f) }
        addView(venueStatus, lp(top = 8))
        addView(button("Paper trading (padrão)", Theme.BUY, Theme.BUY, false) { if (!locked()) { s.venue = Venue.PAPER; applyNow(); say("Paper trading: nenhuma ordem sai do aparelho.") } }, lp(top = 10, h = 44))
        addView(button("Conta demo no MetaTrader", Theme.STROKE, Theme.TEXT, false) { confirmVenue(Venue.DEMO, "DEMO") }, lp(top = 8, h = 44))
        addView(button("Conta real no MetaTrader", Theme.SELL, Theme.SELL, false) { confirmVenue(Venue.REAL, "CONTA REAL") }, lp(top = 8, h = 44))
        addView(para("Recomendado: ${Readiness.MIN_PAPER} operações em paper trading e ${Readiness.MIN_DEMO} em conta demo antes da conta real. Não é mais obrigatório: a conta real só exige que você digite a confirmação. O aplicativo não consegue verificar pela tela se a conta aberta no MetaTrader é demo ou real: é você quem declara. Nestes dois destinos o robô toca no botão BUY/SELL do painel de um clique com o lote que estiver na tela (ele não altera o lote), nunca repete o toque de abertura se a plataforma não confirmar, e NÃO coloca stop no MetaTrader: o stop e o alvo só funcionam com este aplicativo rodando e o MetaTrader na frente. O fechamento é diferente: se não for confirmado, o robô tenta de novo desde o primeiro passo, até ${ScreenBroker.MAX_FAILS} vezes com ${ScreenBroker.RETRY_MS / 1000} s de intervalo, sempre relendo a tela, e depois pede que você feche à mão. Quando o preço toca o stop ou o alvo técnico, o robô tenta fechar a posição pela aba Negociação em qualquer modo (Copiloto, Autônomo com AUTO desligado e também pausado), desde que a posição esteja registrada no painel; na conta real isso só acontece depois de ${ScreenBroker.NEED_CLOSES} fechamentos automáticos comprovados em demo, e até lá é você quem fecha. Só a saída pedida pelos especialistas (SAIA DA OPERAÇÃO) depende do AUTO ligado: sem ele o painel avisa e você fecha. Exige a permissão de acessibilidade ligada."), lp(top = 8))
    }

    private fun confirmVenue(v: Venue, word: String) {
        if (locked()) return
        if (RobotHub.accessibility == null) { say("Ligue primeiro a permissão de acessibilidade (item 3): sem ela o robô não consegue tocar nos botões do MetaTrader."); return }
        val advice = s.readiness.advice(v)?.let { "\n\nAVISO: $it. Você está pulando a etapa de teste." } ?: ""
        val input = EditText(this).apply { hint = word; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Enviar ordens para ${v.label.lowercase()}?")
            .setMessage("As ordens passarão a ser toques reais no MetaTrader. Esta integração nunca foi testada pelo desenvolvedor em um aparelho real: acompanhe as primeiras ordens olhando a plataforma. O robô não coloca stop no MetaTrader; no stop ou no alvo técnico ele tenta fechar pela aba Negociação em qualquer modo (na conta real, só depois dos fechamentos comprovados em demo) e avisa quando não conseguir; fora disso, no Copiloto é você quem fecha.$advice\n\nPara confirmar, digite $word.")
            .setView(input).setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar") { _, _ ->
                if (input.text.toString().trim().uppercase() != word) { say("Texto diferente: nada foi alterado."); return@setPositiveButton }
                s.readiness = if (v == Venue.REAL) s.readiness.copy(realEnabledByUser = true, demoEnabledByUser = true) else s.readiness.copy(demoEnabledByUser = true)
                s.venue = v
                applyNow(); refreshStatus(); say("${v.label} selecionada, modo ${s.mode.label}.")
            }.show()
    }

    // ---- privacy ----
    private fun privacyCard() = card().apply {
        addView(text("Privacidade", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(para("Zonas de privacidade: faixas da tela que são apagadas antes de qualquer leitura (a barra de status com notificações, por exemplo). O painel do próprio BTC Signal também é sempre apagado."), lp(top = 4))
        val opts = listOf(0, 4, 8, 15)
        addView(text("Ocultar no topo (% da altura)", 12.5f, Theme.MUTED, Theme.REGULAR), lp(top = 10))
        addView(segmented(opts.map { "$it%" }, opts.indexOf(s.hideTopPct).coerceAtLeast(0)) { s.hideTopPct = opts[it] }, lp(top = 6))
        addView(text("Ocultar embaixo (% da altura)", 12.5f, Theme.MUTED, Theme.REGULAR), lp(top = 10))
        addView(segmented(opts.map { "$it%" }, opts.indexOf(s.hideBottomPct).coerceAtLeast(0)) { s.hideBottomPct = opts[it] }, lp(top = 6))
        addView(para("• Só o MetaTrader 4/5 é lido; com qualquer outro aplicativo na frente, o quadro é descartado sem ser analisado.\n• Telas com campo de senha, código de verificação ou dados de cartão são descartadas inteiras.\n• Nenhuma imagem ou vídeo é gravado, e nada da tela sai do aparelho: o reconhecimento de texto roda localmente.\n• Desligar: o selo vermelho, o botão Parar da notificação, ou as configurações de acessibilidade do Android."), lp(top = 10))
    }

    companion object { private const val REQ_CAPTURE = 41 }
}
