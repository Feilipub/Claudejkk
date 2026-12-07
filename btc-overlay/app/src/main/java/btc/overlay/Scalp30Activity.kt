package btc.overlay

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.S30Tally
import btc.engine.Scalp30
import btc.engine.Scalp30View
import btc.overlay.S30Hub.pct
import btc.overlay.S30Hub.px
import btc.overlay.S30Hub.sg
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
 * Mode 3 — Scalp 30s: one call at the close of every 1-minute candle, for a 30-second scalp, decided by a desk of specialist traders.
 * This screen shows the call, who voted for and against it with the weight the lab gave each one, what the lab measured (including
 * the result after cost) and what happened to the calls on this phone. It never sends an order.
 */
class Scalp30Activity : Activity() {
    private lateinit var prefs: S30Prefs
    private val ui = Handler(Looper.getMainLooper()); private val updaters = ArrayList<(Scalp30View?) -> Unit>()
    private var historyBox: LinearLayout? = null; private var historyKey = ""; private var pendingStart = false
    private val amber = Color.parseColor("#FBBF24")
    private val tf get() = prefs.tf; private val model get() = S30Hub.model(tf); private val holdSec get() = model?.holdSec ?: 30
    private val candle get() = if (tf == 5) "5 minutos" else "1 minuto"

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); prefs = S30Prefs(this) }
    override fun onResume() { super.onResume(); build(); if (pendingStart && AndroidSettings.canDrawOverlays(this)) { pendingStart = false; start() }; ui.post(tick) }
    override fun onPause() { ui.removeCallbacks(tick); super.onPause() }
    private val tick = object : Runnable { override fun run() { val v = S30Hub.view; for (u in updaters) runCatching { u(v) }; ui.postDelayed(this, 500) } }

    private fun muted(s: String, size: Float = 12f) = text(s, size, Theme.MUTED, Theme.REGULAR)
    private fun cap(s: String, color: Int = Theme.ACCENT) = text(s, 11f, color, Theme.BOLD).apply { letterSpacing = 0.12f }
    private fun row(k: String, v: String, color: Int = Theme.TEXT): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
        addView(text(k, 13f, Theme.MUTED, Theme.REGULAR), LinearLayout.LayoutParams(0, -2, 1f)); addView(text(v, 13f, color, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM; gravity = Gravity.END }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dpi(10) }) }
    private fun LinearLayout.live(view: TextView, top: Int = 0, f: (Scalp30View?) -> Unit) { addView(view, lp(top)); updaters += f }

    private fun build() { updaters.clear(); historyKey = ""
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(20), dpi(16), dpi(28))
            addView(text(S30Hub.name(tf) + " · BTCUSDT", 20f, Theme.TEXT, Theme.BOLD))
            addView(segmented(listOf("M1 · scalp de 30 s", "M5 · segura 5 min"), if (tf == 5) 1 else 0) { i -> val was = S30Hub.running; if (was) stop(); prefs.tf = if (i == 1) 5 else 1; build(); if (was) start() }, lp(10))
            addView(muted("Um sinal a cada fechamento de candle de $candle. Entre na hora, saia ${S30Hub.hold(holdSec)} depois. Você executa no MetaTrader; o aplicativo não envia ordem. Cada tempo gráfico tem seus pesos, seu laboratório e seu histórico.", 13f), lp(8))
            addView(signalCard(), lp(14)); addView(controlCard(), lp(12)); addView(measuredCard(), lp(12)); addView(liveCard(), lp(12)); addView(deskCard(), lp(12)); addView(historyCard(), lp(12)); addView(settingsCard(), lp(12)) }
        val scroll = ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) }
        scroll.setOnApplyWindowInsetsListener { v, insets -> val top = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(android.view.WindowInsets.Type.systemBars()).top else @Suppress("DEPRECATION") insets.systemWindowInsetTop
            val bottom = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom else @Suppress("DEPRECATION") insets.systemWindowInsetBottom; v.setPadding(0, top, 0, bottom); insets }
        setContentView(scroll) }

    private fun signalCard() = card().apply {
        val status = cap("DESLIGADO", Theme.MUTED); val side = text("—", 34f, Theme.MUTED, Theme.BOLD); val clock = text("", 16f, Theme.TEXT, Theme.BOLD).apply { fontFeatureSettings = Theme.TNUM }
        val detail = muted("", 13f); val votes = muted("", 12f)
        val enter = button("ENTREI AGORA", Theme.ACCENT, Color.parseColor("#1F1300"), filled = true) { S30Hub.service?.userEntered { ok -> android.widget.Toast.makeText(this@Scalp30Activity, if (ok) "Anotado: o resultado também conta a partir deste instante." else "Não há sinal para entrar agora (ou já passou do tempo de entrada).", android.widget.Toast.LENGTH_SHORT).show() } }
        addView(status); addView(side, lp(8)); addView(clock, lp(4)); addView(detail, lp(6)); addView(votes, lp(4)); addView(enter, lp(12, 46))
        updaters += { v -> val a = v?.active; val s = v?.signal
            if (!S30Hub.running || v == null) { status.text = "DESLIGADO"; status.setTextColor(Theme.MUTED); side.text = "—"; side.setTextColor(Theme.MUTED); clock.text = ""; detail.text = "Toque em Ligar para a mesa começar a falar."; votes.text = ""; enter.visibility = android.view.View.GONE }
            else if (!S30Hub.connected) { status.text = "SEM CONEXÃO"; status.setTextColor(Theme.REVERSAL); side.text = "SEM SINAL"; side.setTextColor(Theme.MUTED); clock.text = ""; detail.text = "Sem preço da Binance não há sinal. " + S30Hub.note; votes.text = ""; enter.visibility = android.view.View.GONE }
            else { val next = ((v.nextAt - v.now) / 1000).coerceAtLeast(0); status.text = "AO VIVO · BTC " + px(v.price) + (if (S30Hub.latencyMs >= 0) " · ${S30Hub.latencyMs} ms" else ""); status.setTextColor(Theme.BUY)
                if (a != null) { val left = ((a.exitAt - v.now) / 1000).coerceAtLeast(0); side.text = S30Hub.arrow(a.dir); side.setTextColor(if (a.dir > 0) Theme.BUY else Theme.SELL)
                    clock.text = if (left > 0) "saia em " + S30Hub.left(left) + " · próximo sinal em " + S30Hub.left(next) else "SAIA AGORA"; clock.setTextColor(if (left <= 5) Theme.EXIT else Theme.TEXT)
                    val m = model; val th = m?.tiers?.getOrNull(a.tier)
                    detail.text = "Preço do sinal " + px(a.price) + " · força " + S30Hub.tier(a.tier) + (if (th != null) " (no teste, essa força acertou " + pct(th[4]) + " e rendeu " + sg(th[5]) + " antes do custo)" else "")
                    enter.visibility = if (a.userAt == 0L && v.now - a.time <= v.enterMs) android.view.View.VISIBLE else android.view.View.GONE }
                else { side.text = if (!v.ready) "CARREGANDO" else if (s != null && s.dir == 0 && v.now - s.time < 30_000) "SEM SINAL" else "FORA"; side.setTextColor(Theme.MUTED); clock.setTextColor(Theme.TEXT); clock.text = "próximo sinal em " + S30Hub.left(next)
                    detail.text = if (!v.ready) "Carregando o histórico de preço (faltam ${v.missing} s)." else if (s != null && s.dir == 0) s.note else "Fora da operação até o próximo fechamento de candle."; enter.visibility = android.view.View.GONE }
                votes.text = if (s != null && s.dir != 0) "Mesa: ${s.forIt} especialistas com peso a favor, ${s.against} contra · placar ponderado " + sg(s.score, 1) else "" } }
    }

    private fun controlCard() = card().apply {
        val b = button("Ligar", Theme.BUY, Color.parseColor("#052E16"), filled = true) { if (S30Hub.running) stop() else start() }; addView(b, lp(0, 50))
        updaters += { _ -> b.text = (if (S30Hub.running) "Desligar o " else "Ligar o ") + (if (tf == 5) "Scalp M5" else "Scalp 30s") }
        addView(muted("Ligado, uma janela pequena fica por cima do MetaTrader com o lado, a contagem para sair e o tempo até o próximo sinal. 1 bipe = COMPRA, 2 bipes = VENDA, um tom longo = acabou o tempo da operação (${S30Hub.hold(holdSec)})."), lp(10))
    }

    private fun measuredCard() = card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
        addView(cap("O QUE O LABORATÓRIO MEDIU · " + (if (tf == 5) "M5" else "M1"), amber)); val m = model
        if (m == null) { addView(muted("O laboratório ainda não mediu este ativo. Sem medição não há pesos nem sinal.", 13f), lp(8)); return@apply }
        val cost = prefs.cost; val bars = (prefs.delaySec + m.unit - 1) / m.unit; val d = m.byDelay[bars] ?: doubleArrayOf(m.all[4], m.all[5])
        addView(muted("BTCUSDT em barras de ${m.unit} s da Binance, um sinal por candle de $candle, saída ${S30Hub.hold(m.holdSec)} depois da entrada. Pesos escolhidos em ${m.selection}; números abaixo do teste, ${m.period}, que não participou da escolha.", 12f), lp(6))
        addView(row("Sinais no teste", String.format(S30Hub.BR, "%,.0f", m.all[3])), lp(10))
        addView(row("Acerto da direção (entrada ${bars * m.unit} s depois)", pct(d[0], 2)), lp(6))
        addView(row("Ganho médio antes do custo", sg(d[1])), lp(6))
        addView(row("Seu custo por operação", String.format(S30Hub.BR, "%.1f", cost)), lp(6))
        addView(row("Resultado médio depois do custo", sg(d[1] - cost), if (d[1] - cost >= 0) Theme.BUY else Theme.SELL), lp(6))
        addView(row("Movimento médio em ${S30Hub.hold(m.holdSec)}", String.format(S30Hub.BR, "%.2f", m.meanAbsMove)), lp(6))
        for (t in 2 downTo 0) addView(row("Força " + S30Hub.tier(t), pct(m.tiers[t][4], 2) + " · " + sg(m.tiers[t][5])), lp(6))
        addView(row("Contagem simples de cabeças", pct(m.headCount[0], 2) + " · " + sg(m.headCount[1])), lp(6))
        addView(text(if (d[1] - cost < 0) "A mesa acerta um pouco mais que a metade, mas o ganho médio é menor que o custo. Operar todo candle, com este custo, perde dinheiro em média. O sinal é informação, não garantia; decida você." else "Com o custo informado, o resultado médio medido não é negativo. Isso não é garantia de lucro.", 13f, amber, Theme.MEDIUM), lp(10))
        addView(muted("Preço da Binance, não o da sua corretora: o preço e o spread da Exness são diferentes e não foram medidos. Nada foi validado em aparelho físico.", 12f), lp(6))
    }

    private fun tallyText(t: S30Tally, cost: Double) = if (t.all == 0) "nenhum ainda" else "${t.wins} certos · ${t.losses} errados" + (if (t.ties > 0) " · ${t.ties} empates" else "") + " · " + pct(t.hit) + "\nmédia " + sg(t.gross) + " antes e " + sg(t.gross - cost) + " depois do custo"
    private fun liveCard() = card().apply { addView(cap("PLACAR NESTE CELULAR"))
        val all = text("", 13f, Theme.TEXT, Theme.MEDIUM); val mine = text("", 13f, Theme.TEXT, Theme.MEDIUM); val tiers = muted("", 12f)
        addView(muted("Todos os sinais (entrada ${prefs.delaySec} s depois do alerta)"), lp(8)); live(all, 2) { v -> all.text = v?.let { tallyText(it.live, prefs.cost) } ?: "desligado" }
        addView(muted("Só os que você marcou ENTREI (contados do seu toque)"), lp(10)); live(mine, 2) { v -> mine.text = v?.let { tallyText(it.liveUser, prefs.cost) } ?: "desligado" }
        live(tiers, 10) { v -> tiers.text = v?.let { x -> (2 downTo 0).joinToString(" · ") { t -> S30Hub.tier(t) + " " + (if (x.byTier[t].n == 0) "–" else pct(x.byTier[t].hit, 0) + " de " + x.byTier[t].n) } } ?: "" }
        addView(muted("Poucos sinais não provam nada: com menos de algumas centenas, o acerto ao vivo é ruído."), lp(8))
        addView(button("Apagar o histórico deste modo", Theme.STROKE, Theme.TEXT, filled = false) { android.app.AlertDialog.Builder(this@Scalp30Activity).setMessage("Apagar o histórico e o placar deste tempo gráfico? O outro tempo e os outros modos não são afetados.").setPositiveButton("Apagar") { _, _ -> prefs.history = ""; S30Hub.service?.clearHistory() }.setNegativeButton("Cancelar", null).show() }, lp(12, 42))
    }

    /** Every specialist of the desk: what it reads, whether the lab follows or fades it, its weight, its measured record and its vote now. */
    private fun deskCard() = card().apply { val m = model
        addView(cap("A MESA · ${Scalp30.SPECS.size} TRADERS ESPECIALISTAS"))
        addView(muted("Não é votação por maioria: cada um só pesa se mostrou vantagem medida no período de escolha, e pesa na proporção dela. Quem não mostrou fica no banco: é ouvido e listado, mas não decide. \"Contrária\" = o laboratório mediu que o certo é operar contra a leitura dele." + (if (tf == 5) " No M5 todas as janelas são 5× mais longas do que o texto de cada um diz: \"5 s\" vale 25 s, \"1 min\" vale 5 min, e o candle é o de 5 minutos." else "")), lp(6))
        val order = Scalp30.SPECS.sortedByDescending { m?.specs?.get(it.id)?.weight ?: 0.0 }; var group = ""
        for (sp in order) { val st = m?.specs?.get(sp.id); val bench = st == null || st.weight <= 0.0; val g = if (bench) "NO BANCO · SEM VANTAGEM MEDIDA" else "PESAM NA DECISÃO"
            if (g != group) { group = g; addView(cap(g, if (bench) Theme.MUTED else Theme.BUY), lp(14)) }
            val vote = text("", 12f, Theme.MUTED, Theme.BOLD); val liveT = muted("", 11f)
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(text(sp.name, 13.5f, if (bench) Theme.MUTED else Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(0, -2, 1f)); addView(vote) }, lp(10))
            addView(muted(sp.text, 11.5f), lp(2))
            addView(muted(if (st == null) "sem medição" else (if (st.orient > 0) "segue a leitura" else "contrária à leitura") + (if (bench) "" else " · peso " + String.format(S30Hub.BR, "%.2f", st.weight)) + " · escolha " + pct(st.stat[1]) + " · teste " + pct(st.stat[3]), 11f), lp(2))
            addView(liveT, lp(1))
            updaters += { v -> val x = v?.signal?.votes?.firstOrNull { it.spec.id == sp.id }; val fresh = v != null && v.signal != null && v.now - v.signal!!.time < 60_000L * v.unit
                if (x == null || !fresh) { vote.text = "–"; vote.setTextColor(Theme.MUTED) } else { vote.text = if (x.dir > 0) "▲ compra" else if (x.dir < 0) "▼ venda" else "calado"; vote.setTextColor(if (bench || x.dir == 0) Theme.MUTED else if (x.dir > 0) Theme.BUY else Theme.SELL) }
                val l = v?.specs?.firstOrNull { it.spec.id == sp.id }; liveT.text = if (l == null || l.n == 0) "neste celular: sem registros" else "neste celular: ${l.wins} certos de ${l.n} (" + pct(l.hit, 0) + ")" } }
    }

    private fun historyCard() = card().apply { addView(cap("ÚLTIMOS SINAIS")); val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }; historyBox = box; addView(box, lp(4))
        updaters += { v -> val rs = v?.records?.take(20) ?: emptyList(); val key = rs.firstOrNull()?.let { "${it.time}/${it.done}/${it.userDone}/${rs.size}" } ?: "none"
            if (key != historyKey) { historyKey = key; box.removeAllViews(); if (rs.isEmpty()) box.addView(muted("Nenhum sinal registrado ainda."), lp(6))
                val f = java.text.SimpleDateFormat("HH:mm", S30Hub.BR)
                for (r in rs) box.addView(row(f.format(java.util.Date(r.time)) + "  " + (if (r.dir > 0) "▲ compra" else "▼ venda") + " · " + S30Hub.tier(r.tier) + (if (r.userAt != 0L) " · entrei" else ""),
                    if (!r.done) "em curso" else if (r.gross.isNaN()) "sem preço" else sg(r.gross), if (!r.done || r.gross.isNaN()) Theme.MUTED else if (r.gross > 0) Theme.BUY else if (r.gross < 0) Theme.SELL else Theme.TEXT), lp(8)) } }
        addView(muted("Valor = quanto o preço andou a favor em ${S30Hub.hold(holdSec)}, antes do custo."), lp(8))
    }

    private fun settingsCard() = card().apply { addView(cap("AJUSTES"))
        addView(slider("Custo por operação (spread + comissão)", 0, 300, prefs.costTenths, 1, { String.format(S30Hub.BR, "%.1f", it / 10.0) }) { prefs.costTenths = it }, lp(10))
        addView(muted("Na Exness, é a diferença entre o preço de compra e o de venda do BTCUSD no momento da ordem. O laboratório usou 6,4."), lp(2))
        addView(slider("Seu tempo do alerta até o toque", 0, 6, prefs.delaySec, 1, { "$it s" }) { prefs.delaySec = it }, lp(12))
        addView(toggle("Som", prefs.sound) { prefs.sound = it }, lp(10)); addView(toggle("Vibração", prefs.vibrate) { prefs.vibrate = it }, lp(8)); addView(toggle("Avisar o fim do tempo da operação", prefs.exitAlert) { prefs.exitAlert = it }, lp(8))
        addView(toggle("Alerta de reversão rápida", prefs.revAlert) { prefs.revAlert = it }, lp(8)); addView(muted(ReversalGuard.measured()), lp(4))
        addView(muted("Os números do cartão do laboratório acompanham o custo e o tempo ao reabrir esta tela."), lp(10))
    }

    private fun stop() { stopService(Intent(this, Scalp30Service::class.java)); S30Hub.running = false }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) { super.onRequestPermissionsResult(code, perms, res); if (code == 3) start() }
    private var askedNotif = false
    private fun start() {
        if (Build.VERSION.SDK_INT >= 33 && !askedNotif && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) { askedNotif = true
            android.app.AlertDialog.Builder(this).setTitle("Notificações").setMessage("Permita notificações: é nelas que fica o botão Parar e o estado do Scalp 30s.").setPositiveButton("Continuar") { _, _ -> requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3) }.setCancelable(false).show(); return }
        if (!AndroidSettings.canDrawOverlays(this)) { pendingStart = true; android.widget.Toast.makeText(this, "Ative \"Sobrepor a outros apps\" para o BTC Signal e volte: o Scalp 30s liga sozinho", android.widget.Toast.LENGTH_LONG).show(); startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); return }
        // the modes never run together: the floating control center of modes 1 and 2 is stopped first
        val p = Prefs(this); p.runFlag = false; WatchdogReceiver.cancel(this); stopService(Intent(this, OverlayService::class.java)); LiveState.running = false
        prefs.enabled = true; startForegroundService(Intent(this, Scalp30Service::class.java))
        android.widget.Toast.makeText(this, (if (tf == 5) "Scalp M5" else "Scalp 30s") + " ligado. Abra o MetaTrader: a janela fica por cima.", android.widget.Toast.LENGTH_LONG).show()
    }
}
