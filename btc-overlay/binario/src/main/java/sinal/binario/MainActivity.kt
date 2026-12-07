package sinal.binario

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import btc.engine.BinOutcome
import btc.engine.BinPairStats
import btc.engine.BinTally
import btc.engine.BinaryEngine
import btc.engine.BinaryStats
import btc.engine.BinaryView
import sinal.binario.Ui.button
import sinal.binario.Ui.cap
import sinal.binario.Ui.card
import sinal.binario.Ui.dp
import sinal.binario.Ui.dpi
import sinal.binario.Ui.lp
import sinal.binario.Ui.row
import sinal.binario.Ui.tv
import java.text.SimpleDateFormat
import java.util.Date

/** The only screen: the signal of the minute, its countdown, what was measured about signals like it, the live record and the settings. */
class MainActivity : Activity() {
    private lateinit var prefs: BinPrefs; private lateinit var col: LinearLayout; private lateinit var scroll: ScrollView
    private val main = Handler(Looper.getMainLooper()); private val hm = SimpleDateFormat("HH:mm", Ui.BR)
    private val stats: BinPairStats? get() = BinaryStats.pairs[BinHub.STATS]
    private val names = listOf("fraca", "média", "forte")
    private var showAll = false
    private val tick = object : Runnable { override fun run() { render(); main.postDelayed(this, 500) } }

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); prefs = BinPrefs(this)
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(18), dpi(16), dpi(28)) }
        scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG); isFillViewport = true; clipToPadding = false; addView(col) }; setContentView(scroll)
        // Android 15 draws the app behind the status and navigation bars: keep the content out from under them
        scroll.setOnApplyWindowInsetsListener { v, insets -> val top: Int; val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) { val b = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); top = b.top; bottom = b.bottom }
            else { @Suppress("DEPRECATION") run { top = insets.systemWindowInsetTop; bottom = insets.systemWindowInsetBottom } }
            v.setPadding(0, top, 0, bottom); insets }
        render() }
    override fun onResume() { super.onResume(); main.removeCallbacks(tick); main.post(tick) }
    override fun onPause() { main.removeCallbacks(tick); super.onPause() }

    private fun start() {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) { prefs.askedNotif = true
            AlertDialog.Builder(this).setTitle("Notificação").setMessage("O Android vai perguntar se o app pode mostrar a notificação que mantém os sinais ligados em segundo plano. Você decide; depois toque em LIGAR de novo.")
                .setPositiveButton("Continuar") { _, _ -> requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) }.show(); return }
        runCatching { startForegroundService(Intent(this, SignalService::class.java)) }.onFailure { Toast.makeText(this, "Não foi possível ligar: " + it.message, Toast.LENGTH_LONG).show() } }
    private fun stop() { runCatching { startService(Intent(this, SignalService::class.java).setAction(SignalService.ACTION_STOP)) } }

    private fun render() { val y = scroll.scrollY; col.removeAllViews(); val v = BinHub.view; val st = stats; val pay = prefs.payout / 100.0; val be = BinaryEngine.breakEven(pay)
        col.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(tv("SINAL 30s", 24f, Ui.AMBER, Ui.BOLD).apply { letterSpacing = 0.04f }); addView(tv(BinHub.ASSET + " · um sinal por candle de 1 minuto", 12f, Ui.MUTED), lp(2)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(button(if (BinHub.running) "PARAR" else "LIGAR", if (BinHub.running) Ui.DOWN else Ui.UP, !BinHub.running) { if (BinHub.running) stop() else start() }, LinearLayout.LayoutParams(dpi(96), dpi(42))) })
        signalCard(v, st, pay, be); measuredCard(st, pay, be); liveCard(v, be); historyCard(v); settingsCard(); aboutCard()
        scroll.post { scroll.scrollTo(0, y) } }

    private fun signalCard(v: BinaryView?, st: BinPairStats?, pay: Double, be: Double) {
        if (!BinHub.running || v == null) { col.addView(card().apply { addView(cap("SINAL")); addView(tv(if (BinHub.running) "Conectando…" else "Desligado", 26f, Ui.MUTED, Ui.BOLD), lp(8))
            addView(tv(if (BinHub.running) BinHub.note else "Toque em LIGAR. O app lê o preço segundo a segundo e, no fechamento de cada candle de 1 minuto, diz ACIMA ou ABAIXO para os próximos 30 segundos.", 13f, Ui.MUTED), lp(6)) }, lp(14)); return }
        val s = v.signal; val a = v.active; val dir = a?.dir ?: s?.dir ?: 0; val color = if (!BinHub.connected) Ui.WARN else Ui.dirColor(dir); val left = ((v.nextAt - v.now) / 1000).coerceAtLeast(0)
        col.addView(card(color).apply {
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(cap(if (a != null) "SINAL DAS " + hm.format(Date(a.time)) else "ÚLTIMO SINAL"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(tv("preço " + Ui.px(v.price), 12f, Ui.MUTED, Ui.MEDIUM).apply { fontFeatureSettings = "tnum" }) })
            if (!BinHub.connected) { addView(tv("SEM CONEXÃO", 30f, Ui.WARN, Ui.BOLD), lp(10)); addView(tv(BinHub.note + ". Sem preço ao vivo não há sinal.", 13f, Ui.MUTED), lp(6)); return@apply }
            if (v.marketClosed) { addView(tv("MERCADO FECHADO", 28f, Ui.MUTED, Ui.BOLD), lp(10)); addView(tv("O câmbio fecha na sexta às 19h e reabre no domingo às 19h (horário de Brasília). Nesse intervalo a IQ Option só oferece pares OTC, com cotação própria dela, que nenhuma fonte pública mostra: o app não dá sinal para eles.", 13f, Ui.MUTED), lp(6)); return@apply }
            if (!v.ready) { addView(tv("AQUECENDO", 30f, Ui.MUTED, Ui.BOLD), lp(10)); addView(tv(if (v.note.isNotEmpty()) v.note else "Carregando os últimos minutos de preço (faltam ${v.missing} segundos). O primeiro sinal sai no próximo fechamento de candle.", 13f, Ui.MUTED), lp(6)); return@apply }
            addView(tv(if (s == null) "AGUARDE" else Ui.arrow(dir), 40f, if (s == null) Ui.MUTED else color, Ui.BOLD), lp(8))
            if (a != null) { val op = ((a.expiryAt - v.now) / 1000).coerceAtLeast(0); val toEntry = ((a.entryAt - v.now) / 1000)
                addView(tv(if (toEntry > 0) "Entre agora · 30 segundos" else "Operação de 30 s · expira em ${op}s", 15f, Ui.INK, Ui.MEDIUM), lp(4))
                addView(bar((1f - op / 32f).coerceIn(0f, 1f), color), lp(8, 6))
                if (a.userAt == 0L && v.now - a.time <= 25_000) addView(button("ENTREI AGORA", color, true) { BinHub.service?.userEntered { ok -> Toast.makeText(this@MainActivity, if (ok) "Entrada marcada: o resultado conta deste instante." else "Tarde demais para este sinal.", Toast.LENGTH_SHORT).show() } }, lp(12, 44))
                else if (a.userAt != 0L) addView(tv("Sua entrada foi marcada em " + Ui.px(a.userEntry) + ".", 12.5f, Ui.MUTED), lp(8)) }
            else addView(tv(if (s == null) "O primeiro sinal sai no fechamento deste candle." else if (s.dir == 0) s.note.replaceFirstChar { it.uppercase() } + "." else "Os 30 segundos deste sinal acabaram.", 14f, Ui.MUTED), lp(4))
            addView(row("Próximo sinal em", "${left}s"), lp(12))
            if (s != null && s.dir != 0 && st != null && s.cell in 0..5) { val c = st.cells[s.cell]; val good = c[3] >= be
                addView(row("Força da leitura", names[s.cell / 2] + (if (s.agree) " · confirmada" else " · sem confirmação")), lp(8))
                addView(row("Acerto medido de sinais assim", Ui.pct(c[3]) + " em " + c[2].toInt() + " sinais", if (good) Ui.UP else Ui.WARN), lp(8))
                addView(tv(if (good) "Acima do empate de ${Ui.pct(be)} no teste, mas confira a margem de erro no quadro abaixo." else "ABAIXO do empate de ${Ui.pct(be)} com payout de ${prefs.payout}%: entrar em sinais assim perde dinheiro no longo prazo.", 12f, if (good) Ui.MUTED else Ui.WARN), lp(4))
                if (s.note.isNotEmpty()) addView(tv(s.note.replaceFirstChar { it.uppercase() } + ".", 12f, Ui.WARN), lp(6))
                for (r in s.reasons) addView(tv("• $r", 12f, Ui.MUTED), lp(4)) }
        }, lp(14)) }

    private fun bar(f: Float, color: Int) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = GradientDrawable().apply { cornerRadius = dp(3f); setColor(Ui.LINE) }
        addView(android.view.View(context).apply { background = GradientDrawable().apply { cornerRadius = dp(3f); setColor(color) } }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, f.coerceAtLeast(0.001f)))
        addView(android.view.View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (1f - f).coerceAtLeast(0.001f))) }

    private fun measuredCard(st: BinPairStats?, pay: Double, be: Double) {
        col.addView(card(Ui.WARN).apply { addView(cap("O QUE FOI MEDIDO · LEIA ANTES DE OPERAR", Ui.WARN))
            if (st == null) { addView(tv("Este ativo ainda não foi medido pelo laboratório: sem regra e sem sinal.", 13f, Ui.MUTED), lp(6)); return@apply }
            val hit = st.all[3]; val n = st.all[2].toInt(); val se = if (n > 0) Math.sqrt(hit * (1 - hit) / n) else Double.NaN; val ev = BinaryEngine.expectancy(hit, pay)
            addView(row("Acerto de todos os sinais (teste)", Ui.pct(hit, 2) + " ± " + Ui.pct(se, 2), if (hit >= be) Ui.UP else Ui.DOWN), lp(8))
            addView(row("Acerto para empatar com payout de ${prefs.payout}%", Ui.pct(be, 2)), lp(6))
            addView(row("Resultado esperado a cada 100 apostados", Ui.n(ev * 100), if (ev >= 0) Ui.UP else Ui.DOWN), lp(6))
            addView(tv(st.verdict, 12.5f, Ui.INK), lp(10))
            addView(cap("POR FORÇA DA LEITURA (TESTE)", Ui.MUTED), lp(12))
            for (k in 0 until 6) { val c = st.cells[k]; val s2 = if (c[2] > 0) Math.sqrt(c[3] * (1 - c[3]) / c[2]) else Double.NaN
                addView(row(names[k / 2].replaceFirstChar { it.uppercase() } + (if (k % 2 == 0) " · confirmada" else " · sem confirmação"), Ui.pct(c[3]) + " ± " + Ui.pct(s2) + " · " + c[2].toInt(), if (c[3] - 2 * s2 >= be) Ui.UP else if (c[3] >= be) Ui.WARN else Ui.MUTED), lp(5)) }
            addView(row("Regra", st.primary.label + ", segunda: " + st.secondary.label), lp(10))
            addView(tv("Medido em ticks reais de EUR/USD (Dukascopy), teste em ${st.period}, fora do período em que a regra foi escolhida (${st.selection}), entrando ${BinaryStats.delaySec} s depois do sinal.", 11.5f, Ui.MUTED), lp(8))
            addView(tv("Atenção: ao vivo o app lê o EURUSDT da Binance, a única cotação sem cadastro. Ela anda em passos de 1 pip e fica parada na maior parte dos segundos, então é uma aproximação grosseira do EUR/USD e os números acima NÃO foram medidos nela. A IQ Option usa a cotação dela: em 30 segundos uma diferença mínima troca o resultado, e nada aqui foi medido na IQ Option.", 11.5f, Ui.WARN), lp(6))
        }, lp(12)) }

    private fun tallyRow(l: LinearLayout, name: String, t: BinTally, be: Double) { l.addView(row(name, if (t.n == 0) "nenhum ainda" else "${t.wins} certos · ${t.losses} errados · ${t.ties} empates", Ui.INK), lp(8))
        if (t.n > 0) l.addView(row("Acerto", Ui.pct(t.hit) + " ± " + Ui.pct(t.se) + (if (t.n < 100) " (poucos sinais: não prova nada)" else ""), if (t.n >= 100 && t.hit - 2 * t.se >= be) Ui.UP else Ui.MUTED), lp(4)) }
    private fun liveCard(v: BinaryView?, be: Double) { col.addView(card().apply { addView(cap("PLACAR NESTE APARELHO"))
        if (v == null) { addView(tv("Ligue para começar a contar. Cada sinal é conferido sozinho 30 segundos depois, pelo preço da fonte.", 13f, Ui.MUTED), lp(6)); return@apply }
        tallyRow(this, "Todos os sinais (entrada ${prefs.delaySec} s depois do alerta)", v.live, be); tallyRow(this, "Só os que você marcou ENTREI", v.liveUser, be)
        addView(tv("Placar pelo preço da fonte, não pelo da corretora: o resultado na IQ Option pode ser outro.", 11.5f, Ui.MUTED), lp(8)) }, lp(12)) }

    private fun historyCard(v: BinaryView?) { val rs = v?.records ?: return; if (rs.isEmpty()) return
        col.addView(card().apply { addView(cap("HISTÓRICO"))
            for (r in if (showAll) rs.take(200) else rs.take(8)) { val o = r.outcome; val c = when (o) { BinOutcome.WIN -> Ui.UP; BinOutcome.LOSS -> Ui.DOWN; null -> Ui.AMBER; else -> Ui.MUTED }
                addView(row(hm.format(Date(r.time)) + " · " + Ui.arrow(r.dir) + (if (r.userAt != 0L) " · você entrou" else ""), (o?.label ?: "em andamento") + (if (o == BinOutcome.WIN || o == BinOutcome.LOSS) " " + Ui.px(r.entry) + "→" + Ui.px(r.exit) else ""), c), lp(7)) }
            if (rs.size > 8) addView(button(if (showAll) "MOSTRAR MENOS" else "VER MAIS (${rs.size})", Ui.AMBER, false) { showAll = !showAll; render() }, lp(12, 40))
            addView(button("APAGAR HISTÓRICO", Ui.MUTED, false) { AlertDialog.Builder(this@MainActivity).setMessage("Apagar o histórico e o placar deste aparelho?").setPositiveButton("Apagar") { _, _ -> BinHub.service?.clearHistory() ?: run { prefs.history = "" } }.setNegativeButton("Cancelar", null).show() }, lp(8, 40)) }, lp(12)) }

    private fun stepper(l: LinearLayout, label: String, value: String, minus: () -> Unit, plus: () -> Unit) { l.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(tv(label, 13f, Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(button("−", Ui.AMBER, false) { minus(); render() }, LinearLayout.LayoutParams(dpi(40), dpi(38))); addView(tv(value, 15f, Ui.INK, Ui.BOLD).apply { gravity = Gravity.CENTER; fontFeatureSettings = "tnum" }, LinearLayout.LayoutParams(dpi(64), LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(button("+", Ui.AMBER, false) { plus(); render() }, LinearLayout.LayoutParams(dpi(40), dpi(38))) }, lp(10)) }
    private fun toggle(l: LinearLayout, label: String, on: Boolean, set: (Boolean) -> Unit) { l.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(tv(label, 13f, Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(button(if (on) "LIGADO" else "DESLIGADO", if (on) Ui.UP else Ui.MUTED, on) { set(!on); render() }, LinearLayout.LayoutParams(dpi(112), dpi(38))) }, lp(10)) }
    private fun settingsCard() { col.addView(card().apply { addView(cap("AJUSTES"))
        stepper(this, "Payout da corretora (veja na tela da IQ Option)", "${prefs.payout}%", { prefs.payout -= 1 }, { prefs.payout += 1 })
        stepper(this, "Seu atraso do alerta até o toque", "${prefs.delaySec} s", { prefs.delaySec -= 1 }, { prefs.delaySec += 1 })
        toggle(this, "Som (1 bipe = ACIMA, 2 bipes = ABAIXO)", prefs.sound) { prefs.sound = it }; toggle(this, "Vibração", prefs.vibrate) { prefs.vibrate = it }
        toggle(this, "Janela flutuante sobre a corretora", prefs.floating) { on ->
            if (on && !Settings.canDrawOverlays(this@MainActivity)) { AlertDialog.Builder(this@MainActivity).setTitle("Permissão sua").setMessage("Para a janela ficar por cima da IQ Option, o Android exige que você mesmo libere \"Sobrepor a outros apps\" para o Sinal 30s. Abro a tela do sistema; depois volte e ligue de novo.")
                .setPositiveButton("Abrir") { _, _ -> runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } }.setNegativeButton("Cancelar", null).show() }
            else { prefs.floating = on; BinHub.service?.applyFloat() } }
        addView(row("Fonte do preço", "Binance EURUSDT, meio entre compra e venda"), lp(12)); addView(row("Spread da fonte", if (BinHub.spread.isNaN()) "–" else Ui.px(BinHub.spread)), lp(6)); addView(row("Conexão", if (!BinHub.running) "desligado" else if (BinHub.connected) "ao vivo" else BinHub.note, if (BinHub.connected) Ui.UP else Ui.MUTED), lp(6))
        addView(row("Relógio da corretora de dados", if (BinHub.synced) "sincronizado" else "não sincronizado"), lp(6)); addView(row("Reconexões", BinHub.reconnects.toString()), lp(6)) }, lp(12)) }
    private fun aboutCard() { col.addView(tv("Este app não envia ordens, não acessa sua conta e não guarda senha. Ele mostra um lado a cada minuto porque você pediu um sinal por candle; o quadro \"O que foi medido\" diz quanto esses sinais acertaram de verdade. Opção binária de 30 segundos tem valor esperado negativo quando o acerto fica abaixo do empate. Versão 1.0.1.", 11.5f, Ui.DIM), lp(14)) }
}
