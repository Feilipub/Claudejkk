package tony.trader

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import btc.engine.AssistantVerdict
import btc.engine.CouncilStance
import btc.engine.SetupClass
import btc.engine.SetupKind
import btc.engine.SupremeAction
import btc.engine.SupremeStats
import btc.engine.SupremeView
import btc.engine.TonyComm
import btc.engine.TonyCoreView
import btc.engine.TonyJournal
import btc.engine.TonyMemory
import btc.engine.TonyOffice
import btc.engine.TonyOpportunity
import btc.engine.TonyPhase
import btc.engine.TonyProfile
import btc.engine.TonyRecord
import btc.engine.TonyStats
import btc.engine.TonyStatsLive
import btc.engine.TonyTrade
import tony.trader.Kit.button
import tony.trader.Kit.cap
import tony.trader.Kit.card
import tony.trader.Kit.dp
import tony.trader.Kit.dpi
import tony.trader.Kit.lp
import tony.trader.Kit.row
import tony.trader.Kit.segmented
import tony.trader.Kit.tv
import java.text.SimpleDateFormat
import java.util.Date

/**
 * TRADER TONY — THE SCALPING MASTER. One screen, seven sections. Everything shown comes from [TonyHub.view], published by [TonyService];
 * with the service stopped the screen says PARADO and shows no market reading at all.
 */
class MainActivity : Activity() {
    private lateinit var prefs: TonyPrefs
    private val tabs = listOf("HOME", "LIVE", "GRÁFICO", "INTEL.", "HIST.", "PERF.", "CONFIG")
    private var tab = 0; private lateinit var scroll: ScrollView; private lateinit var nav: LinearLayout; private val navViews = ArrayList<TextView>()
    private val main = Handler(Looper.getMainLooper()); private var angle = 0f; private var staticKey = ""
    private val hms = SimpleDateFormat("HH:mm:ss", Kit.BR); private val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Kit.BR)
    private val loop = object : Runnable { override fun run() { angle = (angle + 24f) % 360f; if (tab <= 3) render(); main.postDelayed(this, 1000) } }
    private val btc get() = prefs.asset == "BTCUSDT"
    private val profile get() = TonyProfile.entries[prefs.profile.coerceIn(0, 2)]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = TonyPrefs(this); tab = savedInstanceState?.getInt("tab") ?: 0
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; setBackgroundColor(Kit.BLACK) }
        nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.parseColor("#0D0B07")); setPadding(dpi(4), dpi(6), dpi(4), dpi(8)) }
        tabs.forEachIndexed { i, l -> val v = tv(l, 10f, Kit.MUTED, Kit.BOLD).apply { gravity = Gravity.CENTER; maxLines = 1; letterSpacing = 0.02f; setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            background = GradientDrawable().apply { cornerRadius = dp(9f) }; isClickable = true; setOnClickListener { select(i) } }
            navViews += v; nav.addView(v, LinearLayout.LayoutParams(0, dpi(40), if (l.length > 6) 1.25f else 1f).apply { marginStart = dpi(2); marginEnd = dpi(2) }) }
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Kit.BLACK)
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)); addView(View(context).apply { setBackgroundColor(Kit.LINE) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(1))); addView(nav) })
        // Android 15 draws the app under the status and navigation bars: keep the content between them (and above the keyboard)
        (scroll.parent as View).setOnApplyWindowInsetsListener { v, ins -> if (Build.VERSION.SDK_INT >= 30) { val b = ins.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()); v.setPadding(b.left, b.top, b.right, b.bottom) }
            else @Suppress("DEPRECATION") v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom); ins }
        select(tab)
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }
    override fun onResume() { super.onResume(); staticKey = ""; render(); main.removeCallbacks(loop); main.postDelayed(loop, 1000) }
    override fun onPause() { main.removeCallbacks(loop); super.onPause() }

    private fun select(i: Int) { tab = i; navViews.forEachIndexed { k, v -> v.setTextColor(if (k == i) Kit.BLACK else Kit.MUTED); (v.background as GradientDrawable).setColor(if (k == i) Kit.GOLD else Color.TRANSPARENT) }; staticKey = ""; scroll.scrollTo(0, 0); render() }

    /** Rebuilds the visible section. The four live sections are redrawn every second (the scroll position is kept); the others only when their data changes. */
    private fun render() { val v = TonyHub.view?.takeIf { TonyHub.running && it.symbol == prefs.asset }
        if (tab > 3) { val key = "$tab/${prefs.asset}/${TonyHub.running}/${v?.stats?.closed}/${v?.tony?.op?.op?.id}"; if (key == staticKey) return; staticKey = key }
        val y = scroll.scrollY; val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(18), dpi(16), dpi(24)) }
        when (tab) { 0 -> home(col, v); 1 -> live(col, v); 2 -> charts(col, v); 3 -> intelligence(col, v); 4 -> history(col); 5 -> performance(col, v); else -> settings(col) }
        scroll.removeAllViews(); scroll.addView(col); scroll.post { scroll.scrollTo(0, y) }
    }

    // ---------------------------------------------------------------- shared pieces
    private fun statusColor(s: TonyStatus) = when (s) { TonyStatus.PARADO -> Kit.RED; TonyStatus.INSTAVEL -> Kit.WARN; TonyStatus.PAUSADO -> Kit.MUTED; TonyStatus.ACOMPANHANDO -> Kit.BUY; else -> Kit.GOLD }
    private fun header(col: LinearLayout, v: TonyCoreView?) { val st = if (TonyHub.running) TonyHub.status else TonyStatus.PARADO
        col.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(TonyAvatar(context).apply { live = TonyHub.running && st != TonyStatus.INSTAVEL; this.angle = this@MainActivity.angle; tint = statusColor(st) }, LinearLayout.LayoutParams(dpi(58), dpi(58)))
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL
                addView(tv("TRADER TONY", 22f, Kit.GOLD, Kit.deco(context)).apply { letterSpacing = 0.06f })
                addView(tv("THE SCALPING MASTER", 10f, Kit.INK, Kit.BOLD).apply { letterSpacing = 0.22f }, lp(2))
                addView(tv("● " + st.label, 12f, statusColor(st), Kit.BOLD), lp(5)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpi(12) }) })
        if (!TonyHub.running && prefs.wanted) col.addView(card(Kit.RED).apply { addView(tv("O Tony parou sem você mandar", 15f, Kit.SELL, Kit.BOLD))
            addView(tv("Último sinal de vida: " + (if (prefs.alive == 0L) "desconhecido" else stamp.format(Date(prefs.alive))) + ". O sistema pode ter encerrado o aplicativo para economizar bateria. Nenhum alerta foi entregue desde então; se você está em uma operação, confira na corretora. Ao religar, a operação que ele acompanhava é retomada e conferida contra os candles que passaram.", 12.5f, Kit.MUTED), lp(4)) }, lp(12))
        val note = if (!TonyHub.running) "" else (v?.blocked.orEmpty().ifEmpty { TonyHub.feedNote })
        if (note.isNotEmpty()) col.addView(tv(note.replaceFirstChar { it.uppercase() } + ".", 12.5f, Kit.WARN, Kit.MEDIUM), lp(10))
    }
    private fun startStop(col: LinearLayout) { col.addView(if (TonyHub.running) button("PARAR O TONY", Kit.RED, false) { prefs.wanted = false; stopService(Intent(this, TonyService::class.java)); TonyHub.clear(); main.postDelayed({ render() }, 150) }
        else button("LIGAR O TONY", Kit.GOLD, true) { start() }, lp(12, 48)) }
    private fun start() {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) { prefs.askedNotif = true
            AlertDialog.Builder(this).setTitle("Notificações").setMessage("Permita notificações: é por elas que os sinais do Tony aparecem por cima do aplicativo da corretora e é nelas que fica o botão Parar. Sem a permissão ele ainda toca e vibra, mas o texto só aparece aqui dentro.")
                .setPositiveButton("Continuar") { _, _ -> requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) }.setCancelable(false).show(); return }
        runCatching { startForegroundService(Intent(this, TonyService::class.java)) }.onFailure { Toast.makeText(this, "Não foi possível ligar: " + it.message, Toast.LENGTH_LONG).show() }
        main.postDelayed({ render() }, 400)
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) { super.onRequestPermissionsResult(code, perms, res); if (code == 1) start() }
    /** The floating window over the broker's app: only the user can grant the system permission, on the system's own screen. */
    private fun floatCard(col: LinearLayout) { val ok = TonyFloat.allowed(this); val on = prefs.floatOn
        col.addView(card(if (on && ok) Kit.GOLD_DIM else Kit.LINE).apply { addView(cap("JANELA FLUTUANTE DO TONY"))
            addView(tv(if (!ok) "Para o Tony aparecer por cima da corretora, o Android exige que você mesmo permita \"Sobrepor a outros apps\" para o Trader Tony. O aplicativo não consegue (nem tenta) conceder isso sozinho."
                else if (!on) "Desligada. Os sinais chegam só por notificação." else if (!TonyHub.running) "Ligada: aparece assim que você ligar o Tony." else "Ligada. Arraste pelo topo; \"–\" reduz a uma pílula e um toque nela reabre; \"⤢\" muda o tamanho.", 12f, Kit.MUTED), lp(6))
            if (!ok) addView(button("PERMITIR SOBREPOSIÇÃO", Kit.GOLD, true) { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) }.onFailure { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) } } }, lp(10, 42))
            else addView(button(if (on) "DESLIGAR A JANELA" else "LIGAR A JANELA", Kit.GOLD, !on) { prefs.floatOn = !on; if (!on) prefs.floatMin = false; main.postDelayed({ render() }, 100) }, lp(10, 42)) }, lp(12)) }
    private fun reload() { if (TonyHub.running) startService(Intent(this, TonyService::class.java).setAction(TonyService.ACTION_RELOAD)); staticKey = ""; main.postDelayed({ render() }, 300) }
    private fun lines(v: TonyCoreView?): List<ChartLine> { val op = v?.tony?.op ?: return emptyList(); val o = op.op; val out = ArrayList<ChartLine>()
        out += ChartLine(op.entry, "entrada", Kit.INK); out += ChartLine(op.stop, "stop", Kit.SELL); o.targets.forEachIndexed { k, t -> out += ChartLine(t.price, "alvo ${k + 1}", Kit.GOLD, k != o.active) }; return out }
    private fun lastMessage(v: TonyCoreView?) = v?.talk?.lastOrNull { !(v.blocked.isEmpty() && it.comm == TonyComm.DADOS) }
    private fun measured(col: LinearLayout) { val rec = TonyRecord.of(prefs.asset, profile)
        col.addView(tv(if (profile == TonyProfile.CONTINUO) (if (btc) TonyOffice.Measured.TEXT else "XAUUSD não foi medido.") else if (rec == null) "${prefs.asset} não foi medido em laboratório: aqui o Tony usa um modelo neutro e não mostra frequência de alvo." else
            "Medido em teste (${profile.label}): " + Kit.n(rec.perDay, 1) + " entradas por dia, " + Kit.sg(rec.net) + " ± " + Kit.n(rec.netSe) + " por operação depois do custo." + (if (rec.paysCost) "" else " Não paga o custo: não há evidência de lucro.") + " Detalhes em PERFORMANCE.", 11.5f, Kit.WARN, Kit.MEDIUM), lp(12)) }

    // ---------------------------------------------------------------- 1 HOME
    private fun home(col: LinearLayout, v: TonyCoreView?) { header(col, v); val t = v?.tony; val op = t?.op
        val syms = listOf("BTCUSDT", "XAUUSD")
        col.addView(segmented(syms, syms.indexOf(prefs.asset).coerceAtLeast(0)) { if (op != null) { Toast.makeText(this, "Há uma operação aberta: o ativo só troca depois que ela encerrar", Toast.LENGTH_LONG).show(); main.post { render() } } else { prefs.asset = syms[it]; reload() } }, lp(14))
        col.addView(segmented(listOf("MODERADO", "AGRESSIVO", "CONTÍNUO"), prefs.profile.coerceIn(0, 2)) { prefs.profile = it; reload() }, lp(8))
        col.addView(tv(when (prefs.profile) { 0 -> "Moderado: seletivo, cerca de 1 entrada por dia no teste."; 1 -> "Agressivo: cerca de 13 entradas por dia no teste."
            else -> "Contínuo: sem operação aberta, entra no lado do Escritório (500 capangas M1) a cada candle fechado. " + TonyOffice.Measured.TEXT }, 11.5f, Kit.MUTED), lp(6))
        startStop(col)
        floatCard(col)
        col.addView(card(if (op != null) (if (op.dir > 0) Kit.BUY else Kit.SELL) else Kit.LINE).apply {
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
                addView(tv(Kit.px(v?.price ?: Double.NaN, btc), 34f, Kit.INK, Kit.BOLD).apply { fontFeatureSettings = "tnum" }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(tv(prefs.asset + " · M1", 12f, Kit.MUTED, Kit.MEDIUM)) })
            addView(TonyChart(context).apply { set(v?.candles?.takeLast(45) ?: emptyList(), lines(v), btc, if (TonyHub.running) "aguardando candles" else "Tony parado") }, lp(8, 120))
            val dir = t?.consensus?.takeIf { it.available }?.dir
            addView(row("Direção predominante", if (dir == null) "–" else Kit.side(dir), if (dir == null || dir == 0) Kit.INK else if (dir > 0) Kit.BUY else Kit.SELL), lp(10))
            addView(row("Momentum", t?.momentum?.label ?: "–"), lp(6)); addView(row("Regime", t?.regime?.label ?: "–"), lp(6))
            addView(row("Volatilidade (ATR)", Kit.px(t?.frame?.atr ?: Double.NaN, btc)), lp(6))
            v?.office?.let { o -> addView(row("Escritório (500 capangas)", (if (o.dir == 0) "sem lado" else Kit.side(o.dir)) + " · ${o.buy} × ${o.sell}", if (o.dir > 0) Kit.BUY else if (o.dir < 0) Kit.SELL else Kit.INK), lp(6)) }
            addView(row("Estado operacional", when { op != null -> op.state.label; t?.phase == TonyPhase.ENTRY_CANDIDATE -> "AVALIANDO ENTRADA"; t == null -> "–"; else -> "PROCURANDO OPORTUNIDADE" }), lp(6)) }, lp(12))
        col.addView(card().apply { addView(cap(if (op != null) "OPERAÇÃO ATUAL" else "OPORTUNIDADE ATUAL"))
            if (op != null) { addView(tv(Kit.side(op.dir) + " · " + op.op.play.label, 16f, if (op.dir > 0) Kit.BUY else Kit.SELL, Kit.BOLD), lp(6))
                addView(row("Alvo principal", Kit.px(op.target, btc), Kit.GOLD), lp(6)); addView(row("Resultado bruto", Kit.sg(op.pnl, if (btc) 0 else 2), if (op.pnl >= 0) Kit.BUY else Kit.SELL), lp(6)); addView(tv(op.label.replaceFirstChar { it.uppercase() } + ".", 11.5f, Kit.MUTED), lp(6)) }
            else { val sc = t?.scanner
                if (sc == null) addView(tv(if (t == null) "Sem leitura." else if (!v.risk.ok) "Sem novas entradas: " + v.risk.blocks.first() + "." else "Nenhuma oportunidade passa nos critérios agora. Tony não inventa negócio.", 13f, Kit.MUTED), lp(6))
                else { addView(tv(sc.label, 15f, if (sc.dir > 0) Kit.BUY else Kit.SELL, Kit.BOLD), lp(6)); sc.plan?.let { addView(row("Alvo principal", Kit.px(it.main.price, btc), Kit.GOLD), lp(6)) }
                    addView(tv("Nota de qualidade " + Kit.n(sc.score * 100, 0) + "/100 (não é chance de acerto). " + sc.reason, 12f, Kit.MUTED), lp(6)) } } }, lp(12))
        val m = lastMessage(v)
        col.addView(card(Kit.GOLD_DIM).apply { addView(cap("TONY DIZ"))
            if (m == null) addView(tv(if (!TonyHub.running) "Ligue o Tony. Parado ele não analisa nada." else "Estou lendo o mercado. Só falo quando tenho o que dizer.", 13.5f, Kit.MUTED).apply { setTypeface(typeface, Typeface.ITALIC) }, lp(6))
            else { addView(tv(hms.format(Date(m.time)) + " · " + m.command, 14f, Kit.INK, Kit.BOLD), lp(6)); if (m.line.isNotEmpty()) addView(tv("“" + m.line + "”", 14f, Kit.GOLD).apply { setTypeface(typeface, Typeface.ITALIC) }, lp(4)); addView(tv(m.reason, 12.5f, Kit.MUTED), lp(4)) } }, lp(12))
        measured(col)
        col.addView(tv("Tony recomenda e acompanha preços. Quem executa na corretora é você: este aplicativo nunca envia ordens.", 11f, Kit.GOLD_DIM, Kit.MEDIUM), lp(8))
    }

    // ---------------------------------------------------------------- 2 TONY LIVE
    private fun live(col: LinearLayout, v: TonyCoreView?) { header(col, v); val t = v?.tony; val op = t?.op
        col.addView(tv("TONY LIVE · " + prefs.asset + " · " + profile.label.uppercase(Kit.BR) + " · " + Kit.px(v?.price ?: Double.NaN, btc), 12f, Kit.GOLD, Kit.BOLD).apply { letterSpacing = 0.06f; fontFeatureSettings = "tnum" }, lp(12))
        v?.supreme?.let { s -> decisionCard(col, s); targetCard(col, s); exitCard(col, s) }
        col.addView(card(if (op != null) (if (op.dir > 0) Kit.BUY else Kit.SELL) else Kit.LINE).apply { addView(cap("PAINEL DE OPERAÇÃO"))
            if (op == null) addView(tv(if (t == null) "Sem leitura do mercado." else "Nenhuma operação aberta. Uma por vez: a próxima só sai depois que a atual encerrar.", 13f, Kit.MUTED), lp(6))
            else { val o = op.op; val secs = ((System.currentTimeMillis() - o.time) / 1000).coerceAtLeast(0); val d0 = if (btc) 0 else 2
                addView(tv(Kit.side(op.dir) + " · " + op.state.label, 17f, if (op.dir > 0) Kit.BUY else Kit.SELL, Kit.BOLD), lp(6)); addView(tv(o.play.label + " · " + o.entryClass.label + " · " + op.label, 11.5f, Kit.MUTED), lp(3))
                addView(row("Entrada (referência)", Kit.px(op.entry, btc)), lp(10)); if (o.real) addView(row("Sua entrada informada", Kit.px(o.realEntry, btc)), lp(6))
                addView(row("Preço atual", Kit.px(op.price, btc)), lp(6))
                o.targets.forEachIndexed { k, tg -> addView(row("Alvo ${k + 1} · " + Kit.n(tg.r, 1) + " R" + (if (o.active == k) " · em vigor" else if (k == 0 && o.t1Done) " · tocado" else ""), Kit.px(tg.price, btc), if (o.active == k) Kit.GOLD else Kit.INK), lp(6))
                    addView(tv(tg.freqText + (if (tg.condition.isNotEmpty()) " · " + tg.condition else ""), 11f, Kit.MUTED), lp(2)) }
                addView(row("Stop", Kit.px(op.stop, btc), Kit.SELL), lp(6)); addView(row("Invalidação (fechamento além de)", Kit.px(op.invalidation, btc)), lp(6))
                addView(row("Distância até o alvo", Kit.n(op.distanceToTarget, d0)), lp(6)); addView(row("Tempo decorrido", String.format("%d:%02d", secs / 60, secs % 60) + " · ${op.bars} candles"), lp(6))
                if (op.estimatedBarsHigh > 0) addView(row("Duração estimada", "${op.estimatedBarsLow} a ${op.estimatedBarsHigh} candles"), lp(6))
                addView(row("Risco de reversão", op.reversalRisk.risk), lp(6)); addView(row("Momentum", op.momentum.label + (if (op.momentumFor) " a favor" else " contra")), lp(6))
                addView(row("Resultado bruto", Kit.sg(op.pnl, d0), if (op.pnl >= 0) Kit.BUY else Kit.SELL), lp(6)); addView(row("Custo estimado (ainda não descontado)", Kit.n(o.cost)), lp(6)) }
            if (op != null || t?.closed != null) { val canExit = op?.op?.real == true || (op == null && t?.closed?.let { !it.simulated && it.realExit.isNaN() } == true)
                if (op != null && !op.op.real) addView(button("ENTREI DE VERDADE", Kit.GOLD, false) { askPrice("A que preço você entrou?", op.price) { p -> TonyHub.service?.markReal(true, p) { ok -> toast(if (ok) "Posição real marcada" else "Nada para marcar agora") } } }, lp(12, 42))
                if (canExit) addView(button("SAÍ DE VERDADE", Kit.RED, false) { askPrice("A que preço você saiu?", v.price) { p -> TonyHub.service?.markReal(false, p) { ok -> toast(if (ok) "Saída real marcada" else "Nada para marcar agora") } } }, lp(8, 42)) } }, lp(12))
        col.addView(tv("FORÇA DO MOVIMENTO · " + (if (v == null || v.speed.isNaN()) "sem leitura" else Kit.sg(v.speed) + " ATR por candle · aceleração " + Kit.sg(v.accel)), 10.5f, Kit.MUTED, Kit.MEDIUM), lp(12))
        col.addView(TonyBar(this).apply { value = (v?.speed ?: Double.NaN).toFloat() }, lp(4, 6))
        v?.supreme?.let { s -> coresCard(col, s, false) }
        col.addView(cap("DIÁLOGO · HORÁRIOS REAIS"), lp(16))
        val talk = v?.talk.orEmpty()
        if (talk.isEmpty()) col.addView(tv(if (TonyHub.running) "Tony ainda não falou nesta sessão." else "Tony está parado.", 13f, Kit.MUTED), lp(6))
        for (m in talk.asReversed().take(40)) col.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(12), dpi(9), dpi(12), dpi(10)); background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(Kit.PANEL); setStroke(dpi(1), if (m.dir > 0) Kit.a(Kit.BUY, 120) else if (m.dir < 0) Kit.a(Kit.SELL, 120) else Kit.LINE) }
            addView(tv(hms.format(Date(m.time)) + " — TRADER TONY · " + m.comm.label, 10.5f, Kit.GOLD, Kit.BOLD)); addView(tv(m.command, 13.5f, Kit.INK, Kit.BOLD), lp(4))
            if (m.line.isNotEmpty()) addView(tv("“" + m.line + "”", 13.5f, Kit.GOLD).apply { setTypeface(typeface, Typeface.ITALIC) }, lp(3)); if (m.reason.isNotEmpty()) addView(tv(m.reason, 12f, Kit.MUTED), lp(3)) }, lp(8))
    }
    // ---------------------------------------------------------------- SUPREME 3.0 cards
    private fun actionColor(a: SupremeAction) = when (a) { SupremeAction.STRONG_BUY, SupremeAction.BUY -> Kit.BUY; SupremeAction.STRONG_SELL, SupremeAction.SELL -> Kit.SELL; SupremeAction.EXIT, SupremeAction.INVALIDATED -> Kit.WARN; else -> Kit.GOLD }
    private fun ms(us: Long) = if (us < 0) "–" else Kit.n(us / 1000.0, 1) + " ms"
    /** The decision of the Supreme engine: class, command, price, time, reason, stop, invalidation and who contributed. */
    private fun decisionCard(col: LinearLayout, s: SupremeView) { val d = s.decision; val color = actionColor(d.action)
        col.addView(card(color).apply {
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(cap("DECISÃO SUPREME"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(tv(d.action.label, 11f, Kit.BLACK, Kit.BOLD).apply { setPadding(dpi(9), dpi(4), dpi(9), dpi(4)); letterSpacing = 0.08f; background = GradientDrawable().apply { cornerRadius = dp(20f); setColor(color) } }) })
            addView(tv(d.command, 21f, color, Kit.deco(context)), lp(8))
            addView(tv(Kit.px(d.price, btc) + " · " + hms.format(Date(d.time)), 12f, Kit.MUTED, Kit.MEDIUM).apply { fontFeatureSettings = "tnum" }, lp(4))
            addView(tv(d.justification, 12.5f, Kit.INK), lp(8))
            if (!d.stop.isNaN()) addView(row("Stop", Kit.px(d.stop, btc), Kit.SELL), lp(8))
            if (d.invalidation.isNotEmpty()) addView(tv("Invalida se: " + d.invalidation.joinToString("; ") + ".", 11.5f, Kit.MUTED), lp(6))
            addView(tv("Contribuíram ${d.contributors.size} de 12 núcleos" + (if (d.missing.isEmpty()) "" else " · indisponíveis: " + d.missing.joinToString(", ")) + " · decisão em " + ms(d.tookMicros) + " (prazo ${d.deadlineMicros / 1000} ms)" + (if (d.onTime) "" else " · FORA DO PRAZO") +
                " · dados " + Kit.pct(d.dataQuality), 10.5f, if (d.onTime) Kit.GOLD_DIM else Kit.WARN), lp(8)) }, lp(12)) }
    /** Target Master 2.0: the three targets with points, percent, reward to risk, basis, condition and a probability only where a table was measured. */
    private fun targetCard(col: LinearLayout, s: SupremeView) { val tr = s.targets; if (tr.targets.isEmpty()) return; val d0 = if (btc) 0 else 2
        col.addView(card(if (tr.stale) Kit.WARN else Kit.LINE).apply { addView(cap("TARGET MASTER 2.0 · " + tr.source.uppercase(Kit.BR)))
            if (tr.note.isNotEmpty()) addView(tv(tr.note + " · recalculado às " + hms.format(Date(tr.updatedAt + 60_000)), 11f, if (tr.stale) Kit.WARN else Kit.MUTED), lp(4))
            for (t in tr.targets) { val c = if (t.hit) Kit.BUY else if (t.active) Kit.GOLD else Kit.INK
                addView(row(t.name + (if (t.hit) " · ATINGIDO" else if (t.active) " · em vigor" else ""), Kit.px(t.price, btc), c), lp(10))
                addView(tv(Kit.n(t.points, d0) + " pontos · " + Kit.n(t.percent, 3) + "% · " + Kit.n(t.rr, 2) + " R" + (if (t.hit) "" else " · faltam " + Kit.n(t.left, d0) + (if (t.rrLeft.isNaN()) "" else " (" + Kit.n(t.rrLeft, 2) + " R do stop atual)")), 11.5f, Kit.INK).apply { fontFeatureSettings = "tnum" }, lp(2))
                addView(tv("Base: " + t.basis + ". Condição: " + t.condition + ".", 11f, Kit.MUTED), lp(2)); addView(tv(t.probabilityText, 11f, if (t.freq == null) Kit.GOLD_DIM else Kit.INK), lp(2)) } }, lp(12)) }
    /** Exit Master: what is being watched on the open operation and every alert with its reason. */
    private fun exitCard(col: LinearLayout, s: SupremeView) { val e = s.exit ?: return; val bad = e.momentumLoss || e.microReversal || e.nearInvalidation
        col.addView(card(if (e.recommend.isNotEmpty()) Kit.RED else if (bad) Kit.WARN else Kit.a(Kit.BUY, 130)).apply { addView(cap("EXIT MASTER"))
            addView(tv(e.status, 16f, if (e.recommend.isNotEmpty()) Kit.RED else if (bad) Kit.WARN else Kit.BUY, Kit.BOLD), lp(6))
            addView(row("Momentum", if (e.momentumLoss) "perdendo força" else "sustentado", if (e.momentumLoss) Kit.WARN else Kit.INK), lp(8)); addView(row("Microestrutura", if (e.microReversal) "virou contra" else "sem reversão", if (e.microReversal) Kit.WARN else Kit.INK), lp(6))
            addView(row("Perto da invalidação", if (e.nearInvalidation) "sim" else "não", if (e.nearInvalidation) Kit.WARN else Kit.INK), lp(6)); addView(row("Retorno/risco restante", Kit.n(e.rrLeft, 2)), lp(6))
            addView(row("Lucro devolvido", Kit.pct(e.giveback)), lp(6)); addView(row("Volatilidade × entrada", Kit.n(e.volChange, 2) + "×"), lp(6))
            if (!e.protectLevel.isNaN()) addView(row("Nível que protege entrada + custo", Kit.px(e.protectLevel, btc), Kit.GOLD), lp(6))
            for (a in e.alerts.asReversed().take(4)) addView(tv(hms.format(Date(a.time)) + " · " + a.title + " — " + a.reason, 11.5f, Kit.MUTED), lp(6))
            addView(tv(if (TonyHub.service == null) "" else "Toda saída tem motivo registrado; nenhuma é por tempo aleatório. O Tony nunca envia ordem: quem fecha na corretora é você.", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12)) }
    /** The twelve cores: state, side, strength and how long each took on this tick. [full] adds the facts. */
    private fun coresCard(col: LinearLayout, s: SupremeView, full: Boolean) {
        col.addView(card().apply { addView(cap(if (full) "OS 12 NÚCLEOS DO TONY BRAIN" else "NÚCLEOS EM ATIVIDADE · TEMPO REAL DE CADA UM"))
            for (c in s.cores) { val color = if (!c.available) Kit.MUTED else if (c.dir > 0) Kit.BUY else if (c.dir < 0) Kit.SELL else Kit.INK
                addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (c.available) Kit.a(color, 90 + (165 * c.strength).toInt()) else Kit.LINE) } }, LinearLayout.LayoutParams(dpi(9), dpi(9)).apply { rightMargin = dpi(8) })
                    addView(tv(c.core.label, 12f, Kit.INK, Kit.MEDIUM).apply { maxLines = 1 }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(tv(c.micros.toString() + " µs", 10f, Kit.GOLD_DIM).apply { fontFeatureSettings = "tnum" }) }, lp(if (full) 12 else 8))
                addView(tv(c.state + (if (c.dir != 0) " · " + Kit.side(c.dir) else ""), 11.5f, color, Kit.BOLD), lp(2))
                if (full) { addView(tv(c.core.role, 10.5f, Kit.GOLD_DIM), lp(2)); for (f in c.facts.take(5)) addView(tv("• $f", 11.5f, Kit.MUTED), lp(2)) } }
            addView(tv("Cada núcleo é um cálculo sobre os candles deste instante; a intensidade do ponto é a força medida por ele (0 a 1), não probabilidade.", 10.5f, Kit.GOLD_DIM), lp(10)) }, lp(12)) }
    private fun setupsCard(col: LinearLayout, s: SupremeView) {
        col.addView(card().apply { addView(cap("SUPREME SCALPING ENGINE · 11 DETECTORES")); s.mood?.let { addView(tv("Psicologia do mercado: ${it.state} — ${it.note}", 12f, Kit.INK), lp(6)) }
            if (s.setups.isEmpty()) addView(tv("Nenhum dos onze detectores viu oportunidade neste candle.", 12.5f, Kit.MUTED), lp(6))
            for (x in s.setups.take(6)) { val c = when (x.cls) { SetupClass.STRONG -> Kit.GOLD; SetupClass.CONFIRMED -> if (x.dir > 0) Kit.BUY else Kit.SELL; SetupClass.EARLY -> Kit.INK; else -> Kit.MUTED }
                addView(tv(x.label, 12.5f, c, Kit.BOLD), lp(10)); addView(tv(x.note + " · ${x.confirmations} de ${x.checks} checagens · invalida em " + Kit.px(x.level, btc), 11.5f, Kit.MUTED), lp(2))
                if (x.against.isNotEmpty()) addView(tv("Contra: " + x.against.joinToString("; "), 11f, Kit.WARN), lp(2)) }
            addView(tv("Detector não é entrada: a entrada continua sendo só dos playbooks que o laboratório habilitou. A classe é contagem de checagens, não probabilidade.", 10.5f, Kit.GOLD_DIM), lp(10)) }, lp(12)) }
    private var allSpecs = false
    /** The 50 specialists, their assistants and the debate. */
    private fun debateCard(col: LinearLayout, s: SupremeView) { val d = s.debate
        col.addView(card(if (s.disagreesDebate) Kit.WARN else Kit.LINE).apply { addView(cap("DEBATE DOS 50 ESPECIALISTAS"))
            if (d == null) { addView(tv("O debate começa no primeiro candle fechado depois de ligar.", 12.5f, Kit.MUTED), lp(6)); return@apply }
            addView(tv(d.conclusionText.replaceFirstChar { it.uppercase() } + ".", 13f, if (d.conclusion > 0) Kit.BUY else if (d.conclusion < 0) Kit.SELL else Kit.INK, Kit.BOLD), lp(6))
            addView(tv("Motivo da divergência: " + d.reason + ".", 11.5f, Kit.MUTED), lp(6))
            for (sd in listOf(d.buy, d.sell)) { addView(tv(Kit.side(sd.dir) + " · ${sd.members} especialistas · ${sd.proven} com histórico positivo neste regime · assistentes: ${sd.endorsed} endossam, ${sd.contested} contestam", 12f, if (sd.dir > 0) Kit.BUY else Kit.SELL, Kit.MEDIUM), lp(10))
                for (a in sd.arguments) addView(tv("• $a", 11.5f, Kit.INK), lp(2)); if (sd.best.isNotEmpty()) addView(tv("Quem mais acerta aqui: " + sd.best.joinToString(", "), 11f, Kit.GOLD_DIM), lp(2)) }
            addView(row("Tony × debate", if (s.disagreesDebate) "Tony discorda" else "sem divergência", if (s.disagreesDebate) Kit.WARN else Kit.INK), lp(10))
            val ps = if (allSpecs) d.profiles else d.profiles.filter { it.dir != 0 }.sortedByDescending { it.regimeScore }.take(8)
            addView(cap(if (allSpecs) "OS 50 ESPECIALISTAS E SEUS ASSISTENTES" else "ESPECIALISTAS COM LADO AGORA"), lp(12))
            for (p in ps) { addView(tv("${p.id}. ${p.title} · ${p.style.label} · " + (if (!p.available) "sem dados" else Kit.side(p.dir)) + (if (p.dir != 0) " · força ${p.intensity}" else ""), 12f, if (p.dir > 0) Kit.BUY else if (p.dir < 0) Kit.SELL else Kit.MUTED, Kit.MEDIUM), lp(8))
                addView(tv("Histórico próprio: " + (if (p.calls == 0) "nenhuma chamada liquidada ainda" else "${p.calls} chamadas, " + Kit.pct(p.hit) + " a favor, " + Kit.sg(p.score) + " ATR" + (if (p.regimeCalls > 0) " · neste regime: ${p.regimeCalls} chamadas, " + Kit.sg(p.regimeScore) + " ATR" else "") + " · ${p.errors} erro(s) registrado(s)"), 11f, Kit.MUTED), lp(2))
                if (p.dir != 0) addView(tv(p.assistantName + " " + p.verdict.label + ": " + p.assistantNote + (if (p.assistantCalls > 0) " (assistente certo em " + Kit.pct(p.assistantHit) + " de ${p.assistantCalls})" else ""), 11f, if (p.verdict == AssistantVerdict.CONTESTA) Kit.WARN else Kit.GOLD_DIM), lp(2))
                if (allSpecs && p.reading.isNotEmpty()) addView(tv("Leitura: " + p.reading, 11f, Kit.MUTED), lp(2))
                if (allSpecs && p.invalidation.isNotEmpty()) addView(tv("Invalida: " + p.invalidation.take(2).joinToString("; "), 11f, Kit.MUTED), lp(2))
                if (allSpecs && p.lastError.isNotEmpty()) addView(tv("Último erro: " + p.lastError, 11f, Kit.MUTED), lp(2)) }
            addView(button(if (allSpecs) "MOSTRAR SÓ QUEM TEM LADO" else "VER OS 50 ESPECIALISTAS", Kit.GOLD, false) { allSpecs = !allSpecs; render() }, lp(12, 40))
            addView(tv("O debate nunca conta cabeças: vence o lado de quem tem histórico positivo neste regime neste aparelho; sem histórico, é inconclusivo. Placar é registro dos últimos candles, não previsão. Peso no consenso do Tony: 0 (não medido).", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12)) }
    private fun marketCard(col: LinearLayout, v: TonyCoreView) { val m = v.market ?: return
        col.addView(card(if (m.ok) Kit.LINE else Kit.WARN).apply { addView(cap("MARKET INTELLIGENCE CENTER · " + m.symbol))
            addView(row("Fonte", TonyHub.source), lp(6)); addView(row("Conexão", if (m.connected) "conectada (dados chegando)" else "sem conexão", if (m.connected) Kit.BUY else Kit.RED), lp(6))
            addView(row("Dados", if (m.stale) "atrasados há ${m.ageMs / 1000} s" else "em dia", if (m.stale) Kit.WARN else Kit.INK), lp(6)); addView(row("Qualidade dos dados", Kit.pct(m.quality), if (m.quality >= 0.99) Kit.BUY else Kit.WARN), lp(6))
            addView(row("Histórico M1 em memória", "${m.candles} candles · ${m.gaps} minuto(s) faltando", if (m.gaps == 0) Kit.INK else Kit.WARN), lp(6)); addView(row("Último candle aberto há", if (m.candleAgeSec < 0) "–" else "${m.candleAgeSec} s"), lp(6))
            addView(row("Spread", if (m.spread.isNaN()) "não informado pela fonte" else Kit.n(m.spread, 2) + " · média " + Kit.n(m.spreadMean, 2) + " · máx. " + Kit.n(m.spreadMax, 2) + " · limite " + Kit.n(m.spreadLimit, 2)), lp(6))
            addView(row("Latência da fonte", if (TonyHub.latencyMs < 0) "não medida" else "${TonyHub.latencyMs} ms"), lp(6)); addView(row("Reconexões", TonyHub.reconnects.toString()), lp(6))
            for (a in m.anomalies) addView(tv("⚠ $a", 12f, Kit.WARN, Kit.BOLD), lp(4)); addView(tv(m.contract.replaceFirstChar { it.uppercase() } + ".", 11f, Kit.MUTED), lp(8))
            addView(cap("REGISTRO DE EVENTOS"), lp(10)); for (e in m.events.asReversed().take(8)) addView(tv(hms.format(Date(e.time)) + " · " + e.type + " — " + e.text, 11f, Kit.MUTED), lp(3)) }, lp(12)) }
    /** Performance Lab: before and after the update, the detectors and the verdict, exactly as the lab wrote them. */
    private fun labCard(col: LinearLayout, v: TonyCoreView?) {
        col.addView(card(Color.parseColor("#78350F")).apply { addView(cap("PERFORMANCE LAB · SUPREME 3.0 × VERSÃO ANTERIOR", Kit.WARN))
            if (!SupremeStats.generated) { addView(tv("Ainda não medido: o laboratório da 3.0 não gerou resultados nesta versão.", 12.5f, Kit.MUTED), lp(6)); return@apply }
            addView(tv("BTCUSDT M1, período de teste ${SupremeStats.period} (fora da amostra), replay do pipeline real em candles fechados, custo de US$ 6,40. Backtest não é desempenho real.", 11.5f, Kit.MUTED), lp(6))
            for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) { val b = SupremeStats.before[p.name]; val a = SupremeStats.after[p.name]; if (b == null || a == null) continue
                addView(cap("TONY " + p.label.uppercase(Kit.BR)), lp(12))
                for ((nm, x) in listOf("Antes (2.x)" to b, "Depois (3.0)" to a)) addView(row(nm, "${x[0].toInt()} ops · " + Kit.sg(x[2]) + " ± " + Kit.n(x[3]) + " por op · acerto " + Kit.pct(x[4]) + " · PF " + Kit.n(x[5]) + " · DD " + Kit.n(x[6], 0)), lp(6)) }
            addView(row("Exit Master", if (SupremeStats.exitMaster) "LIGADO pelo laboratório" else "só avisa (não melhorou o período de escolha)"), lp(12))
            addView(tv("Veredito: " + SupremeStats.verdict, 12.5f, Kit.INK, Kit.MEDIUM), lp(8)); for (l in SupremeStats.summary) addView(tv("• $l", 11.5f, Kit.MUTED), lp(4))
            val top = SupremeStats.setups.entries.sortedByDescending { it.value[3] }
            if (top.isNotEmpty()) { addView(cap("DETECTORES COMO ENTRADA ISOLADA (TESTE, DEPOIS DO CUSTO)"), lp(12))
                for ((k, x) in top) { val (kd, cl) = k.split('/'); addView(row(SetupKind.valueOf(kd).label + " · " + cl, "${x[0].toInt()} casos · " + Kit.sg(x[3]) + " por op · " + Kit.pct(x[2]) + " a favor", if (x[3] > 0) Kit.INK else Kit.MUTED), lp(5)) } } }, lp(12))
        val s = v?.supreme ?: return
        col.addView(card().apply { addView(cap("LATÊNCIA NESTE APARELHO")); val l = s.latency
            addView(row("Decisão completa (média · p50 · p95 · p99)", if (l[0] < 0) "sem amostra" else ms(l[0]) + " · " + ms(l[1]) + " · " + ms(l[2]) + " · " + ms(l[3])), lp(6)); addView(row("Mais lenta", ms(l[4])), lp(6))
            addView(row("Fora do prazo de ${s.decision.deadlineMicros / 1000} ms", "${s.lateDecisions} de ${s.decisions}", if (s.lateDecisions == 0L) Kit.INK else Kit.WARN), lp(6))
            if (v.cached.isNotEmpty()) addView(tv("Modo rápido ativo: ${v.cached.joinToString(" e ")} respondem do último candle fechado até o próximo fechar.", 11.5f, Kit.WARN), lp(6))
            addView(tv("Medido neste aparelho, nas últimas decisões desta sessão. O prazo é configurável em CONFIG.", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12))
        s.review?.let { rv -> col.addView(card().apply { addView(cap("REVISÃO AUTOMÁTICA DA MEMÓRIA · ${rv.sample} SETUPS LIQUIDADOS"))
            for (f in rv.findings) addView(tv("• $f", 12f, Kit.INK), lp(6)); if (rv.proposals.isNotEmpty()) { addView(cap("PROPOSTAS (NÃO APLICADAS)", Kit.WARN), lp(10)); for (p in rv.proposals) addView(tv("• $p", 12f, Kit.MUTED), lp(5)) } }, lp(12)) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun askPrice(title: String, suggestion: Double, done: (Double) -> Unit) { val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL; setText(if (suggestion.isNaN()) "" else String.format(java.util.Locale.US, if (btc) "%.2f" else "%.2f", suggestion)) }
        AlertDialog.Builder(this).setTitle(title).setMessage("Use o preço que aparece na sua corretora. Ele entra no diário como posição real informada por você.").setView(e)
            .setPositiveButton("Marcar") { _, _ -> e.text.toString().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }?.let(done) ?: toast("Preço inválido") }.setNegativeButton("Cancelar", null).show() }

    // ---------------------------------------------------------------- 3 GRÁFICOS
    private fun charts(col: LinearLayout, v: TonyCoreView?) { header(col, v); val f = v?.tony?.frame
        col.addView(cap("GRÁFICO M1 · " + prefs.asset + " · " + TonyHub.source.ifEmpty { "fonte parada" }), lp(14))
        col.addView(TonyChart(this).apply { set(v?.candles ?: emptyList(), lines(v), btc, if (TonyHub.running) "aguardando candles" else "Tony parado") }, lp(6, 300))
        col.addView(tv("Velas reais de 1 minuto; a última está em formação. Linhas: entrada, stop e os três alvos da operação aberta (o alvo em vigor é a linha cheia). Um minuto sem dados fica em branco, nunca é preenchido.", 11.5f, Kit.MUTED), lp(6))
        col.addView(card().apply { addView(cap("LEITURA DO M1"))
            if (f == null) addView(tv("Sem leitura.", 13f, Kit.MUTED), lp(6)) else { val t = v.tony!!
                for ((k, x) in listOf("Regime" to (t.regime?.label ?: "–"), "Momentum" to (t.momentum?.label ?: "–"), "Velocidade (3 candles)" to Kit.sg(f.speed) + " ATR/candle", "Aceleração" to Kit.sg(f.accel), "ATR 14" to Kit.px(f.atr, btc),
                    "ATR contra a média de 100" to Kit.n(f.atrRatio) + "×", "Eficiência (30 candles)" to Kit.n(f.er30), "Estrutura" to (if (f.structure > 0) "topos e fundos subindo" else if (f.structure < 0) "topos e fundos caindo" else "indefinida"),
                    "Máxima / mínima de 20" to Kit.px(f.hi20, btc) + " / " + Kit.px(f.lo20, btc), "Volume contra a média de 20" to (if (f.relVol.isNaN()) "a fonte não informa" else Kit.n(f.relVol) + "×"),
                    "Compra agressora (5 candles)" to (if (f.buyShare5.isNaN()) "a fonte não informa" else Kit.pct(f.buyShare5)), "Nível acima / abaixo" to Kit.px(f.obstacle(1), btc) + " / " + Kit.px(f.obstacle(-1), btc), "RSI 7" to Kit.n(f.rsi7, 0)))
                    addView(row(k, x), lp(6)) } }, lp(12))
        col.addView(card().apply { addView(cap("CENTRAL DE DADOS"))
            addView(row("Fonte", TonyHub.source.ifEmpty { "–" }), lp(6)); addView(row("Latência", if (TonyHub.latencyMs < 0) "não medida" else "${TonyHub.latencyMs} ms"), lp(6)); addView(row("Reconexões", "${TonyHub.reconnects}"), lp(6))
            addView(row("Tempo de um ciclo de análise", if (v == null) "–" else Kit.n(v.micros / 1000.0, 1) + " ms"), lp(6)); addView(row("Provedores sem resposta", TonyHub.down.joinToString(", ").ifEmpty { "nenhum" }), lp(6)) }, lp(12))
    }

    // ---------------------------------------------------------------- 4 INTELIGÊNCIA
    private fun opp(o: TonyOpportunity): String = o.label + " · " + Kit.n(o.score * 100, 0) + "/100" + (if (o.late) " · atrasada" else "") + "\n" + o.reason
    private fun officeCard(col: LinearLayout, v: TonyCoreView) { val o = v.office
        col.addView(card(Kit.GOLD_DIM).apply { addView(cap("ESCRITÓRIO DO TONY · 500 CAPANGAS SCALPERS M1"))
            if (o == null) { addView(tv("Aquecendo: os capangas precisam de 70 candles fechados para começar a votar.", 12.5f, Kit.MUTED), lp(6)); return@apply }
            addView(tv(if (o.dir == 0) "SEM LADO" else "LADO DO ESCRITÓRIO: " + Kit.side(o.dir), 16f, if (o.dir > 0) Kit.BUY else if (o.dir < 0) Kit.SELL else Kit.INK, Kit.BOLD), lp(6))
            addView(row("Votos neste candle", "${o.buy} compram · ${o.sell} vendem · ${o.neutral} calados"), lp(6)); addView(row("Peso (placar de cada um)", Kit.n(o.buyWeight, 1) + " compra × " + Kit.n(o.sellWeight, 1) + " venda"), lp(6))
            addView(row("Com placar positivo / no banco", "${o.active} / ${o.benched}"), lp(6)); if (o.warming) addView(tv("Poucos capangas com placar ainda: o lado é a maioria simples.", 11.5f, Kit.WARN), lp(4))
            addView(cap("POR FAMÍLIA (50 CAPANGAS CADA)"), lp(12))
            for (f in o.families) { addView(row(f.family.label, "${f.buy} C · ${f.sell} V · ${f.active} ativos · placar " + Kit.sg(f.score)), lp(6)); addView(tv(f.family.rule, 10.5f, Kit.MUTED), lp(1)) }
            if (o.top.isNotEmpty()) { addView(cap("MELHORES PLACARES ENTRE OS QUE VOTARAM AGORA"), lp(12)); for (t in o.top) addView(row(t.name + " · " + t.family.label, Kit.side(t.dir) + " · " + Kit.sg(t.score) + " · ${t.calls} chamadas"), lp(5)) }
            addView(tv("Cada capanga é uma regra M1 diferente (10 famílias × 50 combinações de parâmetros). O placar é o resultado médio recente das chamadas dele, em ATR, conferido 3 candles depois; placar negativo = banco (peso zero). Isso é um registro do passado recente, não previsão. No perfil Contínuo o lado do escritório é o gatilho de entrada; nos outros perfis ele é só informação.", 11f, Kit.MUTED), lp(10))
            addView(tv(TonyOffice.Measured.TEXT, 11.5f, Kit.WARN, Kit.MEDIUM), lp(8)) }, lp(14)) }
    private fun intelligence(col: LinearLayout, v: TonyCoreView?) { header(col, v); val t = v?.tony
        if (v == null || t == null) { col.addView(tv("Sem leitura: ligue o Tony e aguarde os dados.", 13f, Kit.MUTED), lp(14)); return }
        val cs = t.consensus; val d = t.op?.dir ?: t.side
        col.addView(card(Kit.GOLD_DIM).apply { addView(cap("DECISÃO DO TONY"))
            val pick = t.op?.op?.play?.label ?: t.scanner?.play?.label
            addView(row("Estratégia selecionada", pick ?: "nenhuma"), lp(6)); addView(row("Convergência", if (!cs.available) "sem leitura" else cs.split(if (d != 0) d else cs.dir)), lp(6))
            addView(row("Tony × Oráculo", if (t.disagreesOracle) "discorda" else "sem divergência", if (t.disagreesOracle) Kit.WARN else Kit.INK), lp(6)); addView(row("Tony × salas", if (t.disagreesRooms) "discorda" else "sem divergência", if (t.disagreesRooms) Kit.WARN else Kit.INK), lp(6))
            if (cs.veto.isNotEmpty()) addView(tv("Veto: " + cs.veto, 12f, Kit.WARN, Kit.MEDIUM), lp(6))
            addView(tv("Justificativa: " + (t.op?.op?.reason ?: t.scanner?.reason ?: "nenhuma oportunidade passou nos critérios; ficar de fora é a decisão."), 12.5f, Kit.INK), lp(8))
            t.op?.op?.trace?.takeIf { it.isNotEmpty() }?.let { addView(tv("• " + it.joinToString("\n• "), 11.5f, Kit.MUTED), lp(6)) } }, lp(14))
        v.supreme?.let { s -> coresCard(col, s, true); setupsCard(col, s); debateCard(col, s) }
        marketCard(col, v)
        officeCard(col, v)
        col.addView(card().apply { addView(cap("RANKING DE OPORTUNIDADES"))
            if (t.ranking.isEmpty()) addView(tv("Nenhum gatilho nos playbooks neste instante.", 12.5f, Kit.MUTED), lp(6))
            for (o in t.ranking.take(5)) { addView(tv(opp(o), 12.5f, if (o.eligible) Kit.INK else Kit.MUTED), lp(8))
                addView(tv(TonyOpportunity.PARTS.mapIndexedNotNull { i, nme -> o.parts.getOrNull(i)?.takeIf { !it.isNaN() }?.let { nme + " " + Kit.n(it * 100, 0) } }.joinToString(" · "), 10.5f, Kit.MUTED), lp(2)) }
            addView(tv("As notas são de qualidade (0 a 100), não probabilidade.", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12))
        col.addView(card().apply { addView(cap("SALAS CONSULTADAS · 150 TRADERS E SEUS REVISORES"))
            val sv = v.superView; val rv = v.rooms
            if (rv == null) addView(tv("Sem leitura das salas.", 12.5f, Kit.MUTED), lp(6))
            else for (r in rv.rooms) { val rep = sv?.rooms?.getOrNull(r.index)
                addView(tv(r.name + " · " + (rep?.label ?: r.label), 14f, when (rep?.dir ?: r.dir) { 1 -> Kit.BUY; -1 -> Kit.SELL; else -> Kit.INK }, Kit.BOLD), lp(10))
                addView(tv("${r.buy} compram · ${r.sell} vendem · ${r.neutral} neutros de ${r.votes.size} traders" + (if (rep != null) " · depois dos revisores: peso " + Kit.n(rep.buy, 1) + " compra / " + Kit.n(rep.sell, 1) + " venda" else ""), 12f, Kit.MUTED), lp(3))
                if (rep != null) { val evd = if (rep.dir >= 0) rep.evidenceBuy else rep.evidenceSell
                    for (e in evd.take(2)) addView(tv("✓ $e", 11.5f, Kit.INK), lp(3)); for (e in rep.objections.take(1)) addView(tv("✕ $e", 11.5f, Kit.MUTED), lp(3)) } }
            if (!btc) addView(tv("XAUUSD: as salas leem os candles, mas os revisores e os pesos medidos existem só para BTCUSDT.", 11.5f, Kit.WARN), lp(8)) }, lp(12))
        v.minds?.let { mv -> col.addView(card().apply { addView(cap("MENTES E MÁQUINAS ANALÍTICAS"))
            for (r in mv.rooms) addView(row(r.name, "${r.buy} compra · ${r.sell} venda · ${r.label}"), lp(6))
            for (m in mv.machines.all) addView(tv(m.name + " " + m.hint + "  " + (if (m.available) m.summary else "sem leitura"), 11.5f, Kit.MUTED), lp(5))
            addView(tv("Chegam ao Tony e ficam no registro da decisão, com peso zero: o laboratório não mediu o valor delas na decisão dele.", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12)) }
        v.oracle?.let { ov -> col.addView(card().apply { addView(cap("ORÁCULO E CONSELHO"))
            val oc = ov.consensus
            addView(row("Consenso do Oráculo", if (oc == null) "sem leitura" else Kit.side(oc.dir) + " · " + oc.voters + " famílias"), lp(6))
            if (oc != null && oc.divergence.isNotEmpty()) addView(tv("Divergências: " + oc.divergence.joinToString(", "), 11.5f, Kit.MUTED), lp(4))
            ov.council?.let { cv -> addView(tv("Intérpretes: ${cv.favor} a favor · ${cv.contra} contra · ${cv.neutral} neutros", 12f, Kit.INK), lp(8))
                for (nt in cv.interpreters) addView(tv((if (nt.stance == CouncilStance.FAVOR) "● " else if (nt.stance == CouncilStance.CONTRA) "✕ " else "○ ") + nt.who.short + ": " + nt.text, 11.5f, Kit.MUTED), lp(4))
                for (pn in cv.prophets) addView(tv("◆ " + pn.who.name.lowercase().replaceFirstChar { it.uppercase() }.replace("Continuacao", "Continuação").replace("Nivel", "Nível") + ": " + (if (pn.available) pn.text else pn.why), 11.5f, Kit.MUTED), lp(4)) }
            addView(tv("O Oráculo entra no consenso do Tony como um grupo entre 31. Tony pode discordar dele.", 10.5f, Kit.GOLD_DIM), lp(8)) }, lp(12)) }
        col.addView(card().apply { addView(cap("CENTRAL DE RISCO")); val r = v.risk
            addView(row("Novas entradas", if (r.ok) "liberadas" else "suspensas", if (r.ok) Kit.BUY else Kit.WARN), lp(6)); for (b in r.blocks) addView(tv("• $b", 12f, Kit.WARN), lp(4))
            addView(row("Resultado do dia (com custo)", Kit.sg(r.dayNet)), lp(6)); addView(row("Operações hoje / nesta sessão", "${r.dayOps} / ${r.sessionOps}"), lp(6)); addView(row("Perdas seguidas", "${r.lossStreak}"), lp(6))
            for (al in r.alerts) addView(tv("⚠ $al", 12f, Kit.WARN, Kit.BOLD), lp(4)); v.degraded?.let { addView(tv(it, 12f, Kit.WARN), lp(6)) } }, lp(12))
    }

    // ---------------------------------------------------------------- 5 HISTÓRICO
    private fun journal(): TonyJournal { val j = TonyJournal(); runCatching { j.restore(prefs.journal(prefs.asset)) }; return j }
    private fun cost() = if (btc) prefs.costBtc.toDouble() else prefs.costGold.toDouble()
    private fun history(col: LinearLayout) { col.addView(tv("Histórico", 24f, Kit.GOLD, Kit.deco(this))); val j = journal(); val trades = j.trades.filter { it.symbol == prefs.asset }.asReversed(); val c = cost()
        col.addView(tv("${prefs.asset} · cada linha é uma recomendação do Tony acompanhada por preço. Entrada e saída são preços de referência do mercado, não execuções; só é REAL o que você marcou. Custo descontado: " + Kit.n(c) + " por operação.", 12f, Kit.MUTED), lp(6))
        if (trades.isEmpty()) col.addView(tv("Nenhuma operação encerrada ainda neste ativo.", 13f, Kit.MUTED), lp(14))
        for (t in trades.take(100)) col.addView(trade(t, c), lp(10))
        if (trades.isNotEmpty()) col.addView(button("APAGAR O DIÁRIO DE ${prefs.asset}", Kit.MUTED, false) { AlertDialog.Builder(this).setTitle("Apagar o diário?").setMessage("As operações deste ativo saem do diário e das estatísticas. O registro de auditoria (banco local) é mantido. Não dá para desfazer.")
            .setPositiveButton("Apagar") { _, _ -> val s = TonyHub.service; if (s != null) s.clearJournal { staticKey = ""; render() } else { prefs.saveJournal(prefs.asset, ""); staticKey = ""; render() } }.setNegativeButton("Cancelar", null).show() }, lp(16, 42))
    }
    private fun trade(t: TonyTrade, cost: Double): View = card(if (!t.known) Kit.LINE else if (t.gross - cost > 0) Kit.a(Kit.BUY, 130) else Kit.a(Kit.SELL, 130)).apply { val d = if (t.symbol == "BTCUSDT") 0 else 2; val net = if (!t.known) Double.NaN else t.gross - cost
        addView(tv(Kit.side(t.dir) + " · " + t.play.label + " · " + t.profile.label, 14f, if (t.dir > 0) Kit.BUY else Kit.SELL, Kit.BOLD))
        addView(tv(stamp.format(Date(t.entryTime)) + " → " + hms.format(Date(t.exitTime)) + " · ${t.bars} candles · " + t.regime.label, 11.5f, Kit.MUTED), lp(3))
        addView(tv("Entrada " + Kit.n(t.entry, d) + " · saída " + Kit.n(t.exit, d) + " · stop " + Kit.n(t.stop0, d) + " · alvos " + Kit.n(t.t1, d) + " / " + Kit.n(t.t2, d) + " / " + Kit.n(t.t3, d), 12f, Kit.INK), lp(4))
        if (!t.realEntry.isNaN()) addView(tv("Sua entrada: " + Kit.n(t.realEntry, d) + (if (!t.realExit.isNaN()) " · sua saída: " + Kit.n(t.realExit, d) else " · saída real não informada"), 12f, Kit.INK), lp(3))
        addView(tv(t.kind.label + ": " + t.exitReason, 12f, Kit.INK), lp(3))
        addView(tv((if (!t.known) "Sem resultado" else "Bruto " + Kit.sg(t.gross, d) + " · líquido " + Kit.sg(net, d)) + " · " + t.resultLabel, 12f, if (!t.known) Kit.MUTED else if (net > 0) Kit.BUY else Kit.SELL, Kit.MEDIUM), lp(3))
        val trace = tv("Motivo da entrada: " + t.entryReason + (if (t.trace.isEmpty()) "" else "\n• " + t.trace.joinToString("\n• ")), 11.5f, Kit.MUTED).apply { visibility = View.GONE }
        addView(tv("ver a decisão completa ▾", 12f, Kit.GOLD, Kit.MEDIUM).apply { isClickable = true; setOnClickListener { trace.visibility = if (trace.visibility == View.VISIBLE) View.GONE else View.VISIBLE } }, lp(6)); addView(trace, lp(4)) }

    // ---------------------------------------------------------------- 6 PERFORMANCE
    private fun stats(into: LinearLayout, title: String, st: TonyStatsLive) { into.addView(cap(title), lp(14)); val known = st.closed - st.unknown
        for ((k, x) in listOf("Oportunidades analisadas" to "${st.analysed}", "Entradas" to "${st.entries}", "Operações encerradas" to "${st.closed}" + (if (st.unknown > 0) " (${st.unknown} sem resultado)" else ""), "Reais informadas por você" to "${st.real} de $known",
            "Acertos (lucro depois do custo)" to Kit.pct(st.hitRate), "Profit factor" to Kit.n(st.profitFactor), "Expectativa por operação" to Kit.sg(st.expectancy), "Resultado líquido" to Kit.sg(st.net), "Drawdown máximo" to Kit.n(st.maxDrawdown),
            "Duração média" to (if (st.meanMinutes.isNaN()) "–" else Kit.n(st.meanMinutes, 1) + " min"))) into.addView(row(k, x), lp(6)) }
    private fun performance(col: LinearLayout, v: TonyCoreView?) { col.addView(tv("Performance", 24f, Kit.GOLD, Kit.deco(this)))
        labCard(col, v)
        col.addView(card(Color.parseColor("#78350F")).apply { addView(cap("O QUE O LABORATÓRIO MEDIU · BACKTEST", Kit.WARN))
            addView(tv("BTCUSDT M1, teste de ${TonyStats.testFrom} a ${TonyStats.testTo}, candles fechados, entrada na abertura do candle seguinte, custo de US$ 6,40 por operação de 1 BTC. Backtest não é desempenho real.", 11.5f, Kit.MUTED), lp(6))
            for (p in TonyProfile.entries) { val r = TonyRecord.of("BTCUSDT", p) ?: continue; addView(cap("TONY " + p.label.uppercase(Kit.BR)), lp(12))
                for ((k, x) in listOf("Operações" to "${r.ops} (" + Kit.n(r.perDay, 1) + " por dia)", "Com lucro depois do custo" to Kit.pct(r.hit), "Líquido por operação" to Kit.sg(r.net) + " ± " + Kit.n(r.netSe), "Antes do custo" to Kit.sg(r.gross),
                    "Com o stop pago no fechamento do candle" to Kit.sg(r.netStopAtClose), "Profit factor" to Kit.n(r.profitFactor), "Drawdown máximo" to Kit.n(r.maxDrawdown, 0), "Duração média" to Kit.n(r.meanMinutes, 1) + " min")) addView(row(k, x), lp(6))
                addView(tv(if (r.paysCost) "Passou no critério escrito antes da medição." else "Não paga o custo.", 12f, if (r.paysCost) Kit.BUY else Kit.WARN, Kit.BOLD), lp(6)) }
            addView(cap("TONY CONTÍNUO · ESCRITÓRIO DE 500 CAPANGAS"), lp(12)); addView(tv(TonyOffice.Measured.TEXT, 12f, Kit.INK), lp(6)); addView(tv("Não paga o custo.", 12f, Kit.WARN, Kit.BOLD), lp(6))
            addView(tv("Conclusão: o Tony NÃO mostrou lucro depois do custo. Ele perde menos por dia que as outras estratégias medidas principalmente porque opera menos. O período de teste já tinha sido usado antes, então não é uma medição virgem. Entradas dentro do candle em formação não foram validadas e estão desligadas nos dois perfis. XAUUSD não foi medido.", 12.5f, Kit.INK), lp(12)) }, lp(12))
        val j = journal(); val c = cost()
        col.addView(card().apply { addView(cap("PAPER TRADING NESTE APARELHO · " + prefs.asset))
            addView(tv("O diário é o teste em tempo real: operações simuladas por preço de referência, mais as que você marcou como reais. Com poucas operações os números abaixo não provam nada.", 11.5f, Kit.MUTED), lp(6))
            stats(this, "TUDO", TonyStatsLive.of(j, c, prefs.asset, null)); for (p in TonyProfile.entries) stats(this, "PERFIL " + p.label.uppercase(Kit.BR), TonyStatsLive.of(j, c, prefs.asset, p)) }, lp(12))
        col.addView(card().apply { addView(cap("MEMÓRIA DO TONY"))
            val obs = TonyMemory.observations(j, prefs.asset, c)
            if (obs.isEmpty()) addView(tv("Ainda sem operações suficientes para observar um padrão (mínimo de ${TonyMemory.MIN_GROUP} por estratégia ou regime).", 12.5f, Kit.MUTED), lp(6)) else for (o in obs) addView(tv("• $o", 12.5f, Kit.INK), lp(6))
            for (g in TonyMemory.byPlaybook(j, prefs.asset, c)) addView(row(g.label, "${g.n} op. · " + Kit.pct(g.hit) + " · " + Kit.sg(g.net) + " · ${g.falseSignals} falsos"), lp(6))
            for (g in TonyMemory.byRegime(j, prefs.asset, c)) addView(row(g.label, "${g.n} op. · " + Kit.pct(g.hit) + " · " + Kit.sg(g.net)), lp(6))
            val dg = TonyMemory.degraded(j, prefs.asset, profile, c); addView(row("Degradação contra o laboratório", if (dg == null) "não detectada" else "DETECTADA", if (dg == null) Kit.INK else Kit.WARN), lp(8)); dg?.let { addView(tv(it, 12f, Kit.WARN), lp(4)) }
            addView(tv("A memória observa e avisa; ela não muda nenhum parâmetro sozinha. Qualquer adaptação passa antes pelo laboratório (período de escolha, período de teste, arquivo de parâmetros versionado e reversível).", 11f, Kit.GOLD_DIM), lp(8)) }, lp(12))
        val (msgs, trs) = TonyDb(this).counts(); col.addView(tv("Auditoria local: $msgs mensagens e $trs operações gravadas no banco deste aparelho. Modelo do motor: parâmetros gerados em TonyStats (versão do laboratório), restauráveis.", 11f, Kit.MUTED), lp(12))
    }

    // ---------------------------------------------------------------- 7 CONFIGURAÇÕES
    private fun field(into: LinearLayout, label: String, value: String, hint: String = "", number: Boolean = true, onSave: (String) -> Unit) { into.addView(tv(label, 12.5f, Kit.MUTED), lp(10))
        into.addView(EditText(this).apply { setText(value); this.hint = hint; setTextColor(Kit.INK); setHintTextColor(Kit.GOLD_DIM); textSize = 14f; setSingleLine(true); inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            background = GradientDrawable().apply { cornerRadius = dp(10f); setColor(Kit.BLACK); setStroke(dpi(1), Kit.LINE) }; setPadding(dpi(10), dpi(8), dpi(10), dpi(8))
            setOnFocusChangeListener { _, has -> if (!has) { onSave(text.toString().trim()); reloadQuiet() } } }, lp(4)) }
    private fun reloadQuiet() { if (TonyHub.running) startService(Intent(this, TonyService::class.java).setAction(TonyService.ACTION_RELOAD)) }
    private fun toggle(into: LinearLayout, label: String, on: Boolean, set: (Boolean) -> Unit) { into.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(tv(label, 13f, Kit.INK), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); var state = on
        val chip = tv(if (on) "LIGADO" else "DESLIGADO", 11f, if (on) Kit.BLACK else Kit.MUTED, Kit.BOLD).apply { gravity = Gravity.CENTER; background = GradientDrawable().apply { cornerRadius = dp(9f); setColor(if (on) Kit.GOLD else Color.TRANSPARENT); setStroke(dpi(1), if (on) Kit.GOLD else Kit.LINE) } }
        chip.isClickable = true; chip.setOnClickListener { state = !state; set(state); chip.text = if (state) "LIGADO" else "DESLIGADO"; chip.setTextColor(if (state) Kit.BLACK else Kit.MUTED); (chip.background as GradientDrawable).apply { setColor(if (state) Kit.GOLD else Color.TRANSPARENT); setStroke(dpi(1), if (state) Kit.GOLD else Kit.LINE) }; reloadQuiet() }
        addView(chip, LinearLayout.LayoutParams(dpi(104), dpi(30))) }, lp(8)) }
    private fun num(s: String, d: Double) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 } ?: d
    private fun settings(col: LinearLayout) { col.addView(tv("Configurações", 24f, Kit.GOLD, Kit.deco(this)))
        col.addView(card().apply { addView(cap("TONY"))
            addView(tv("Ativo e perfil ficam na HOME.", 11.5f, Kit.MUTED), lp(6)); addView(tv("Intensidade das falas (não muda nenhuma regra)", 12.5f, Kit.MUTED), lp(10)); addView(segmented(listOf("DISCRETO", "NORMAL", "INTENSO"), prefs.intensity.coerceIn(0, 2)) { prefs.intensity = it; reloadQuiet() }, lp(4))
            field(this, "Seu custo por operação em BTCUSDT (spread + taxas, US$ por 1 BTC)", prefs.costBtc.toString()) { prefs.costBtc = num(it, 6.4).toFloat() }
            field(this, "Seu custo por operação em XAUUSD (US$ por onça)", prefs.costGold.toString()) { prefs.costGold = num(it, 0.3).toFloat() }
            field(this, "Prazo máximo de cada decisão (milissegundos, 20 a 5000)", prefs.deadlineMs.toString()) { prefs.deadlineMs = num(it, 250.0).toInt().coerceIn(20, 5000) }
            addView(tv("Decisão que passa do prazo é entregue marcada como FORA DO PRAZO e, até o candle fechar, os dois leitores mais pesados respondem do último candle fechado.", 11f, Kit.MUTED), lp(4)) }, lp(12))
        col.addView(card().apply { addView(cap("CENTRAL DE RISCO")); val r = prefs.risk
            addView(tv("Valores em US$ por unidade do ativo (1 BTC, 1 onça); 0 desliga o limite. Os limites só suspendem NOVAS entradas: uma operação aberta é acompanhada até o fim. O perfil Agressivo não passa por cima de nenhum deles. O Tony não conhece o tamanho da sua posição: multiplique pelo seu lote (0,01 lote de BTC = 1/100).", 11.5f, Kit.MUTED), lp(6))
            toggle(this, "Pausar o Tony (sem novas entradas)", r.paused) { prefs.risk = prefs.risk.copy(paused = it) }
            field(this, "Limite de perda do dia", r.dailyLoss.toString()) { prefs.risk = prefs.risk.copy(dailyLoss = num(it, 0.0)) }
            field(this, "Limite de operações por sessão", r.maxOpsSession.toString()) { prefs.risk = prefs.risk.copy(maxOpsSession = num(it, 0.0).toInt()) }
            field(this, "Limite de perdas seguidas no dia", r.maxConsecutiveLosses.toString()) { prefs.risk = prefs.risk.copy(maxConsecutiveLosses = num(it, 3.0).toInt()) }
            field(this, "Risco máximo por operação (distância do stop + custo)", r.maxRiskPerOp.toString()) { prefs.risk = prefs.risk.copy(maxRiskPerOp = num(it, 0.0)) }
            field(this, "Spread máximo permitido (quando a fonte informa)", r.maxSpread.toString()) { prefs.risk = prefs.risk.copy(maxSpread = num(it, 0.0)) }
            field(this, "Pausa depois de volatilidade anormal (minutos)", r.pauseMinutes.toString()) { prefs.risk = prefs.risk.copy(pauseMinutes = num(it, 5.0).toInt()) }
            addView(tv("Dados atrasados ou desconectados sempre suspendem novas entradas; isso não tem interruptor.", 11.5f, Kit.GOLD_DIM), lp(8)) }, lp(12))
        col.addView(card().apply { addView(cap("NOTIFICAÇÕES E ALERTAS"))
            toggle(this, "Som", prefs.sound) { prefs.sound = it }; toggle(this, "Vibração", prefs.vibrate) { prefs.vibrate = it }
            addView(tv("Som da compra", 12.5f, Kit.MUTED), lp(10)); addView(segmented(listOf("BIP", "PIP", "GRAVE"), prefs.soundStyle.coerceIn(0, 2)) { prefs.soundStyle = it }, lp(4))
            field(this, "Volume (0 a 100)", prefs.volume.toString()) { prefs.volume = num(it, 90.0).toInt().coerceIn(0, 100) }
            field(this, "Não repetir o mesmo aviso antes de (segundos)", prefs.antiRepeat.toString()) { prefs.antiRepeat = num(it, 20.0).toInt() }
            field(this, "Silêncio: da hora (0 a 23)", prefs.quietFrom.toString()) { prefs.quietFrom = num(it, 0.0).toInt().coerceIn(0, 23) }; field(this, "Silêncio: até a hora (0 a 23; igual = sem silêncio)", prefs.quietTo.toString()) { prefs.quietTo = num(it, 0.0).toInt().coerceIn(0, 23) }
            addView(tv("No silêncio, saídas e problemas com operação aberta ainda tocam.", 11.5f, Kit.GOLD_DIM), lp(6))
            for (al in TonyAlert.entries) toggle(this, al.label, prefs.alertOn(al)) { prefs.setAlert(al, it) }
            addView(button("ABRIR AS NOTIFICAÇÕES DO ANDROID", Kit.GOLD, false) { runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } }, lp(12, 42)) }, lp(12))
        col.addView(card().apply { addView(cap("FONTE DO XAUUSD"))
            addView(tv("O ouro precisa do preço da SUA corretora ou de um provedor de cotações: não existe fonte pública gratuita confiável embutida, e o Tony nunca usa o preço de outro ativo no lugar. Informe um endereço HTTPS que responda um JSON com bid e ask (consultado 1 vez por segundo). Se o provedor exigir chave, ela fica só neste aparelho. Sem fonte, o XAUUSD fica sem leitura e sem entradas. Depois de configurado, ele coleta cerca de 90 minutos de candles antes da primeira análise.", 11.5f, Kit.MUTED), lp(6))
            field(this, "Endereço (https://…)", prefs.goldUrl, "https://", false) { prefs.goldUrl = it }; field(this, "Cabeçalho opcional (Nome: valor)", prefs.goldHeader, "X-API-Key: …", false) { prefs.goldHeader = it }
            field(this, "Campo do bid no JSON", prefs.goldBid, "bid", false) { prefs.goldBid = it.ifEmpty { "bid" } }; field(this, "Campo do ask no JSON", prefs.goldAsk, "ask", false) { prefs.goldAsk = it.ifEmpty { "ask" } } }, lp(12))
        col.addView(card().apply { addView(cap("SEGUNDO PLANO"))
            addView(tv("O Tony roda em um serviço com notificação fixa, para continuar com a corretora na frente. Alguns telefones ainda encerram aplicativos para economizar bateria: se isso acontecer, esta tela avisa que ele parou em vez de fingir que analisa. Para reduzir o risco, tire o Trader Tony da otimização de bateria. Ele não religa sozinho depois que o telefone reinicia.", 11.5f, Kit.MUTED), lp(6))
            addView(button("BATERIA: NÃO OTIMIZAR O TRADER TONY", Kit.GOLD, false) { toast("Na lista, escolha \"Todos os apps\", procure Trader Tony e marque \"Não otimizar\""); runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }, lp(10, 42)) }, lp(12))
        col.addView(card().apply { addView(cap("SOBRE")); val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
            addView(tv("Trader Tony $ver · aplicativo independente. Usa a biblioteca de análise compartilhada (salas, 150 traders e revisores, mentes, máquinas, Oráculo e conselho) dentro dele mesmo; não precisa de nenhum outro aplicativo instalado. " +
                "Não há inteligência artificial externa nesta versão: as falas vêm de um banco fixo de frases originais e as decisões, de motores matemáticos. Timeframe único: M1. Nenhuma ordem é enviada. " +
                "Avatar: foto de tubos de neon de Christy Ash izelle (CC0). Fontes Righteous e Mr Dafoe (SIL OFL 1.1). Nenhum nome, imagem ou fala de filme é usado.", 11.5f, Kit.MUTED), lp(6))
            val ev = TonyDb(context).events(12); if (ev.isNotEmpty()) { addView(cap("REGISTRO RECENTE"), lp(12)); for ((tm, ty, de) in ev) addView(tv(stamp.format(Date(tm)) + "  " + ty + "  " + de, 10.5f, Kit.MUTED), lp(3)) } }, lp(12))
    }
}
