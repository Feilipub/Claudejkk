package btc.overlay

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text

/** Home screen of BTC Signal: start/stop the floating control center, pick the instrument, open the tools. */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var s30: S30Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this); s30 = S30Prefs(this)
    }

    /** The user was sent to grant the overlay permission: start the panel when they come back with it granted. */
    private var pendingStart = false
    override fun onResume() { super.onResume(); build(); if (pendingStart && AndroidSettings.canDrawOverlays(this)) { pendingStart = false; start() } }

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(header())
            if (prefs.runFlag && !LiveState.running && !s30.enabled) addView(card().apply {          // the panel died without being stopped by the user
                addView(text("O painel parou sem você mandar", 15f, Theme.SELL, Theme.BOLD))
                addView(text("Último sinal de vida: " + WatchdogReceiver.whenText(prefs.alive) + ". Pode ter sido o sistema economizando bateria, o telefone reiniciado ou uma falha do aplicativo. Nenhum alerta foi entregue desde então; se você está em uma operação, confira no MetaTrader. Para evitar isso, tire o aplicativo da otimização de bateria nas configurações do telefone.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 4))
                addView(button("Religar a central", Theme.BUY, Color.parseColor("#052E16"), filled = true) { start() }, lp(top = 12, h = 46)) }, lp(top = 14))
            addView(modeCard(), lp(top = 22))
            addView(if (s30.enabled) scalp30Card() else startCard(), lp(top = 14))
            addView(reversalCard(), lp(top = 14))
            addView(toolsCard(), lp(top = 14))
            addView(gesturesCard(), lp(top = 14))
            addView(warningCard(), lp(top = 14))
            addView(text("${IntroActivity.CREDIT_1}\n${IntroActivity.CREDIT_2}", 11f, Theme.MUTED, Theme.MEDIUM).apply { gravity = Gravity.CENTER; letterSpacing = 0.08f }, lp(top = 22))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
    }

    private fun header() = btc.overlay.ui.NoirBanner(this, "BTC Signal ${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""} · scalp M1 · scalp 30s · swing · Oráculo")

    /** The three operation modes. They never run together: choosing one silences the others, and each keeps its own settings and history. */
    private fun modeCard() = card(stroke = if (s30.enabled) Theme.ACCENT else if (prefs.tonyMode) btc.overlay.ui.Miami.PINK else Theme.STROKE).apply {
        addView(text("Modo de operação", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(segmented(listOf("1 · Normal", "2 · Tony", "3 · Scalp"), if (s30.enabled) 2 else if (prefs.tonyMode) 1 else 0) { pickMode(it) }, lp(top = 10))
        if (s30.enabled) {
            addView(text("SCALP 30s E M5 · UM SINAL POR CANDLE", 14f, Theme.ACCENT, Theme.BOLD).apply { letterSpacing = 0.06f }, lp(top = 12))
            addView(text("A cada fechamento de candle do BTCUSDT, uma mesa de ${btc.engine.Scalp30.SPECS.size} traders especialistas dá COMPRA ou VENDA: no M1 para um scalp de 30 segundos, no M5 para segurar 5 minutos (você escolhe na tela do modo). Cada um pesa pelo que mostrou em dados reais; não é votação por maioria. Painel, salas, Oráculo e Tony ficam desligados neste modo e nada deles é apagado.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 4))
            addView(text(S30Hub.model(s30.tf)?.let { "Medido fora da amostra (" + (if (s30.tf == 5) "M5" else "M1") + "): acerto " + S30Hub.pct(it.all[4], 2) + ", ganho médio " + S30Hub.sg(it.all[5]) + " antes do custo e " + S30Hub.sg(it.all[5] - it.cost) + " depois do custo de " + String.format(S30Hub.BR, "%.1f", it.cost) + ". O acerto fica pouco acima da metade e não paga o custo. Quem executa no MetaTrader é você." } ?: "Sem medição do laboratório: sem sinal.", 12f, Color.parseColor("#FBBF24"), Theme.MEDIUM), lp(top = 6))
        } else if (prefs.tonyMode) {
            addView(text("TRADER TONY NO COMANDO", 14f, btc.overlay.ui.Miami.PINK, Theme.BOLD).apply { letterSpacing = 0.06f }, lp(top = 12))
            addView(text("Só o Tony fala: painel, especialistas, salas e Oráculo continuam analisando e entregam tudo a ele, mas não dão entrada nem saída, e as janelas deles saem da tela. Uma operação por vez, em sequência. Ativo, perfil, sons e histórico do Tony ficam na janela dele (botão ⚙). Voltar ao modo 1 não apaga nada dos dois lados.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 4))
            addView(text("O Tony recomenda; quem aperta o botão no MetaTrader é você. Nenhuma ordem é enviada pelo aplicativo neste modo, e a execução assistida fica desligada enquanto ele estiver ativo.", 12f, Color.parseColor("#FBBF24"), Theme.MEDIUM), lp(top = 6))
            addView(button("Histórico e desempenho do Tony", btc.overlay.ui.Miami.PINK, btc.overlay.ui.Miami.PINK, filled = false) { startActivity(Intent(this@MainActivity, TonyActivity::class.java)) }, lp(top = 10, h = 44))
        } else addView(text("Painel, especialistas, salas e Oráculo, como sempre. O Trader Tony e o Scalp 30s ficam desligados.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
    }

    /** 0 = normal, 1 = Tony, 2 = Scalp 30s. Whatever belongs to the mode being left is stopped; nothing is erased. */
    private fun pickMode(i: Int) {
        if (i == 2) { if (!s30.enabled) { s30.enabled = true; if (LiveState.running || prefs.runFlag) { prefs.runFlag = false; WatchdogReceiver.cancel(this); stopService(Intent(this, OverlayService::class.java)); LiveState.running = false } } }
        else { if (s30.enabled) { s30.enabled = false; stopService(Intent(this, Scalp30Service::class.java)); S30Hub.running = false }; prefs.tonyMode = i == 1; notifyService() }
        build()
    }

    private fun scalp30Card() = card(stroke = Theme.ACCENT).apply {
        addView(text("Scalp 30s / M5", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(button(if (S30Hub.running) "Abrir o Scalp (ligado)" else "Abrir e ligar o Scalp 30s / M5", Theme.BUY, Color.parseColor("#052E16"), filled = true) { startActivity(Intent(this@MainActivity, Scalp30Activity::class.java)) }, lp(top = 12, h = 50))
        if (S30Hub.running) addView(button("Parar", Theme.STROKE, Theme.TEXT, filled = false) { stopService(Intent(this@MainActivity, Scalp30Service::class.java)); S30Hub.running = false; build() }, lp(top = 10, h = 46))
        addView(text("Na tela do Scalp 30s ficam o sinal, a contagem para sair, os especialistas com o peso e o histórico de cada um, o placar deste celular e os ajustes de custo, som e vibração. Ligado, uma janela pequena fica por cima do MetaTrader.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 10))
        addView(button("Bateria: impedir que o sistema pare o sinal", Theme.STROKE, Theme.TEXT, filled = false) {
            android.widget.Toast.makeText(this@MainActivity, "Na lista, troque o filtro para \"Todos os apps\", procure BTC Signal e escolha \"Não otimizar\" / \"Sem restrições\"", android.widget.Toast.LENGTH_LONG).show()
            runCatching { startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }, lp(top = 10, h = 44))
    }

    private fun startCard() = card().apply {
        addView(text("Central flutuante", 16f, Theme.TEXT, Theme.MEDIUM))
        val syms = listOf("BTCUSDT", "XAUUSD")
        if (!prefs.tonyMode) addView(segmented(syms, syms.indexOf(prefs.symbol).coerceAtLeast(0)) { prefs.symbol = syms[it]; notifyService() }, lp(top = 10))
        addView(button(if (LiveState.running) "Reiniciar central" else "Iniciar central", Theme.BUY, Color.parseColor("#052E16"), filled = true) { start() }, lp(top = 12, h = 50))
        addView(button("Parar", Theme.STROKE, Theme.TEXT, filled = false) { prefs.runFlag = false; WatchdogReceiver.cancel(this@MainActivity); stopService(Intent(this@MainActivity, OverlayService::class.java)); LiveState.running = false; build() }, lp(top = 10, h = 46))
        addView(text("Medido em dados reais: nenhuma estratégia deste aplicativo mostrou vantagem depois do custo; os poucos resultados positivos são de amostra pequena ou da alta do mercado. Os sinais são informação, não garantia.", 12f, Color.parseColor("#FBBF24"), Theme.MEDIUM), lp(top = 12))
        addView(text("Fica por cima do MetaTrader: COMPRA, VENDA ou AGUARDAR, o alerta SAIA DA OPERAÇÃO, as salas e o Oráculo. BTCUSDT usa preço e fluxo reais da Binance. XAUUSD usa o preço da sua corretora lido da tela do MetaTrader (leitura de tela ligada e cerca de 90 minutos de coleta antes do primeiro sinal).", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
        // the phone may stop the panel to save battery: the user is shown where to change that, and changes it himself
        addView(button("Bateria: impedir que o sistema pare o painel", Theme.STROKE, Theme.TEXT, filled = false) {
            android.widget.Toast.makeText(this@MainActivity, "Na lista, troque o filtro para \"Todos os apps\", procure BTC Signal e escolha \"Não otimizar\" / \"Sem restrições\"", android.widget.Toast.LENGTH_LONG).show()
            runCatching { startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }, lp(top = 10, h = 44))
    }

    /** The fast-reversal alert: the specialists read closed candles, this reads every second. Works in the three modes, BTCUSDT only. */
    private fun reversalCard() = card(stroke = Theme.SELL).apply {
        addView(with(btc.overlay.ui.Form) { toggle("Alerta de reversão rápida", s30.revAlert, "BTCUSDT, lido segundo a segundo") { s30.revAlert = it; notifyService() } })
        addView(text("Os especialistas leem candles de 1 minuto fechados, então uma virada forte dentro do candle chega atrasada a eles. Este alerta toca e mostra uma faixa na tela no instante em que o preço devolve, em poucos segundos, várias vezes o movimento normal contra a corrida anterior.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
        addView(text(ReversalGuard.measured(), 12f, Color.parseColor("#FBBF24"), Theme.MEDIUM), lp(top = 6))
    }

    private fun toolsCard() = card().apply {
        addView(text("Ferramentas", 16f, Theme.TEXT, Theme.MEDIUM))
        fun open(label: String, c: Class<*>, filled: Boolean = false) = addView(button(label, Theme.ACCENT, if (filled) Color.parseColor("#1F1300") else Theme.ACCENT, filled) { startActivity(Intent(this@MainActivity, c)) }, lp(top = 10, h = 46))
        open("Salas de operação", RoomsActivity::class.java, true)
        open("Criptomoedas · scalp e swing", CryptoActivity::class.java, true)
        open("Configurações avançadas", SettingsActivity::class.java)
        open("Simulação: histórico dos sinais", StatsActivity::class.java)
        open("Indicadores ao vivo, por família", IndicatorsActivity::class.java)
        open("Execução assistida e leitura de tela", RobotSetupActivity::class.java)
    }

    private fun gesturesCard() = card().apply {
        addView(text("Gestos", 16f, Theme.TEXT, Theme.MEDIUM))
        for ((k, v) in listOf("Toque" to "painel e ícone: ação das configurações · faixa das salas: encolher", "Arrastar" to "mover (a posição fica salva)", "Dois dedos" to "redimensionar o painel", "Segurar 1,5 s" to "minimizar · na faixa das salas: abrir as salas", "Parar" to "pela notificação ou pelo botão Parar")) {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(text(k, 13f, Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(dpi(120), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(text(v, 13f, Theme.MUTED, Theme.REGULAR))
            }, lp(top = 10))
        }
    }

    private fun warningCard() = card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
        addView(text("O que o laboratório mediu", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
        addView(text("Com dados reais de BTCUSDT M1 (2025 e 2026) e o spread de US$ 6,40, nenhum dos três perfis de scalping deu lucro fora da amostra. " +
            "Perfis do painel principal (não são os níveis do Oráculo). Conservador: ~1 sinal por dia, 32% com lucro, profit factor 0,86. Agressivo: ~140 por dia, 32%, 0,84. Ultra agressivo: ~300 por dia, 30%, 0,82. " +
            "Os perfis agressivos dão mais sinais e mais curtos, mas não mais lucro: o pequeno ganho antes do custo é menor que o spread. " +
            "A confiança que o painel mostra é o acerto medido, não uma promessa; a duração em candles é uma faixa histórica. " +
            "A confirmação intrabar, os 10 scalpers e XAUUSD não têm validação de resultado. Use os sinais como informação; o aplicativo não garante resultado.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6))
    }

    private fun notifyService() { if (LiveState.running) startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)) }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) { super.onRequestPermissionsResult(code, perms, res)
        if (code == 1) { if (res.firstOrNull() != android.content.pm.PackageManager.PERMISSION_GRANTED) android.widget.Toast.makeText(this, "Notificações desligadas: se o painel for encerrado pelo sistema, você não será avisado.", android.widget.Toast.LENGTH_LONG).show(); start() } }
    private fun start() {
        // the notification permission is asked here, with its reason, once per opening of this screen; the panel starts either way
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) { prefs.askedNotif = true
            android.app.AlertDialog.Builder(this).setTitle("Notificações").setMessage("Permita notificações: é por elas que o aplicativo avisa se o painel for encerrado pelo sistema, e é nelas que fica o botão Parar.")
                .setPositiveButton("Continuar") { _, _ -> requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) }.setCancelable(false).show(); return }
        if (!AndroidSettings.canDrawOverlays(this)) { pendingStart = true; android.widget.Toast.makeText(this, "Ative \"Sobrepor a outros apps\" para o BTC Signal e volte: o painel inicia sozinho", android.widget.Toast.LENGTH_LONG).show(); startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); return }
        stopService(Intent(this, OverlayService::class.java))
        startForegroundService(Intent(this, OverlayService::class.java))
        android.widget.Toast.makeText(this, "Central ligada. Abra o MetaTrader: o painel fica por cima.", android.widget.Toast.LENGTH_LONG).show()
        moveTaskToBack(true)
    }
}
