package oraculo.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.NcFeatures
import btc.engine.NcStage
import btc.engine.Opportunity
import btc.engine.OracleIntelStats
import btc.engine.OracleLevel
import btc.engine.StationView
import oraculo.app.Ui.button
import oraculo.app.Ui.cap
import oraculo.app.Ui.card
import oraculo.app.Ui.chip
import oraculo.app.Ui.dp
import oraculo.app.Ui.dpi
import oraculo.app.Ui.lp
import oraculo.app.Ui.row
import oraculo.app.Ui.tv

/**
 * The Oráculo's nine screens over the live state of the two engines. Every number comes from [Hub] (the engines), the database
 * (this device's record) or the generated lab objects; a value that does not exist is written as "–" or "não medido".
 */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs; private lateinit var store: Store
    private lateinit var content: LinearLayout; private lateinit var scroll: ScrollView; private lateinit var nav: LinearLayout; private lateinit var assetBox: LinearLayout; private lateinit var status: TextView
    private var screen = 0; private val main = Handler(Looper.getMainLooper())
    private val names = listOf("HOME", "SCALPING", "NEXT CANDLE", "GRÁFICO", "PREVISÕES", "OPERAÇÕES", "LAB", "INTELIGÊNCIA", "AJUSTES")
    private var preds: List<PredRow> = emptyList(); private var trades: List<TradeRow> = emptyList(); private var sigs: List<SignalRow> = emptyList(); private var dbAt = 0L; private var dbKey = ""
    private val sym get() = prefs.asset; private val view: StationView? get() = Hub.views[sym]

    override fun onCreate(b: Bundle?) { super.onCreate(b); prefs = Prefs(this); Ui.apply(prefs.theme); store = Store(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); fitsSystemWindows = true }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; setPadding(dpi(16), dpi(10), dpi(14), dpi(12)) }
        head.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(tv("ORÁCULO", 25f, Ui.GOLD, Ui.DISPLAY).apply { letterSpacing = 0.2f; setShadowLayer(dp(6f), 0f, dp(1f), Color.BLACK) })
            addView(tv("SUPREME SCALPING INTELLIGENCE", 8.5f, Ui.INK, Ui.BOLD).apply { letterSpacing = 0.24f }, lp(3)); status = tv("", 10.5f, Ui.MUTED).apply { maxLines = 1 }; addView(status, lp(5)) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        assetBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; head.addView(assetBox)
        root.addView(android.widget.FrameLayout(this).apply { addView(Banner(context), android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); addView(head, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }, LinearLayout.LayoutParams(Ui.MATCH, dpi(104)))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(14), dpi(8), dpi(14), dpi(24)) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(content) }; root.addView(scroll, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(8), dpi(6), dpi(8), dpi(8)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(Ui.PANEL); addView(nav) })
        setContentView(root); go(intent?.getIntExtra("screen", 0) ?: 0)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif) { prefs.askedNotif = true; runCatching { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) } } }
    override fun onResume() { super.onResume(); Hub.service?.syncWindows(); main.removeCallbacks(loop); main.post(loop) }
    override fun onPause() { main.removeCallbacks(loop); super.onPause() }
    private val loop = object : Runnable { override fun run() { if (screen != 8) render(); main.postDelayed(this, 1000) } }

    private fun go(s: Int) { screen = s; nav.removeAllViews()
        for ((i, n) in names.withIndex()) nav.addView(tv(n, 11f, if (i == s) Ui.BG else Ui.MUTED, Ui.DISPLAY).apply { letterSpacing = 0.1f; setPadding(dpi(12), dpi(8), dpi(12), dpi(8)); isClickable = true; setOnClickListener { go(i) }
            background = if (i == s) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.mix(Ui.GOLD, Color.WHITE, 0.35f), Ui.GOLD, Ui.mix(Ui.GOLD, Color.BLACK, 0.3f))).apply { cornerRadius = dp(5f) } else GradientDrawable().apply { cornerRadius = dp(5f); setColor(Color.TRANSPARENT) } }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = dpi(4) })
        scroll.scrollTo(0, 0); render() }
    private fun setAsset(a: String) { prefs.asset = a; dbAt = 0; render() }
    private fun toggleEngine() { if (Hub.running) startService(Intent(this, OracleService::class.java).setAction(OracleService.ACTION_STOP)) else runCatching { startForegroundService(Intent(this, OracleService::class.java)) }; main.postDelayed({ render() }, 400) }

    private fun db() { val now = System.currentTimeMillis(); if (now - dbAt < 8000 && dbKey == sym) return; dbAt = now; dbKey = sym; preds = store.preds(sym); trades = store.trades(sym); sigs = store.signals(sym) }

    private fun render() {
        assetBox.removeAllViews(); for (a in Assets.all) assetBox.addView(tv(a.label, 11f, if (a.symbol == sym) Ui.BG else Ui.MUTED, Ui.BOLD).apply { setPadding(dpi(10), dpi(6), dpi(10), dpi(6)); isClickable = true; setOnClickListener { setAsset(a.symbol) }
            background = GradientDrawable().apply { cornerRadius = dp(10f); if (a.symbol == sym) setColor(Ui.CYAN) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), Ui.LINE) } } }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(6) })
        val v = view; status.text = if (!Hub.running) "motores desligados" else (Hub.conn[sym] ?: "conectando") + (v?.let { " · dados " + it.quality.label.lowercase() } ?: "")
        content.removeAllViews()
        when (screen) { 0 -> home(); 1 -> scalping(); 2 -> nextCandle(); 3 -> chart(); 4 -> predictions(); 5 -> operations(); 6 -> lab(); 7 -> intelligence(); else -> settings() }
    }

    // ---- small builders ----
    private fun add(v: View, top: Int = 10) = content.addView(v, lp(top))
    private fun section(title: String, color: Int = Ui.GOLD, stroke: Int = Ui.LINE, body: LinearLayout.() -> Unit): LinearLayout = card(stroke).apply { addView(cap(title, color)); body() }.also { add(it) }
    private fun LinearLayout.p(s: CharSequence, size: Float = 12.5f, color: Int = Ui.INK, top: Int = 6, bold: Boolean = false) = addView(tv(s, size, color, if (bold) Ui.BOLD else Ui.REGULAR), lp(top))
    private fun LinearLayout.kv(k: String, v: String, color: Int = Ui.INK) = addView(row(k, v, color), lp(2))
    private fun LinearLayout.note(s: String) = p(s, 11f, Ui.DIM, 8)
    private fun off(): Boolean { if (Hub.running) return false
        section("MOTORES DESLIGADOS", Ui.WARN, Ui.WARN) { p("Ligue os motores para o Oráculo analisar o mercado em tempo real. Enquanto estão desligados nenhuma leitura é mostrada: o aplicativo não exibe dado parado como se fosse atual."); addView(button("LIGAR OS MOTORES", Ui.GOLD, true) { toggleEngine() }, lp(12)) }; return true }
    private fun waiting(): Boolean { if (view != null) return false; section("CONECTANDO", Ui.CYAN) { p("Recebendo o histórico de ${Assets.of(sym).source}. As leituras aparecem assim que os primeiros candles chegarem.", color = Ui.MUTED); Hub.service?.notes()?.takeIf { it.isNotEmpty() }?.let { note(it) } }; return true }
    private fun bars(vararg b: Bars.Bar) = Bars(this).apply { set(b.toList()) }

    // ---- 1. HOME ----
    private fun home() {
        add(card(Ui.GOLD, Ui.PANEL2).apply { gravity = Gravity.CENTER_HORIZONTAL; addView(tv("SUPREME INTELLIGENCE", 11f, Ui.CYAN, Ui.BOLD).apply { letterSpacing = 0.3f; gravity = Gravity.CENTER }); addView(tv("Análise quantitativa contínua de scalping em M1", 12f, Ui.MUTED).apply { gravity = Gravity.CENTER }, lp(6))
            addView(button(if (Hub.running) "DESLIGAR OS MOTORES" else "LIGAR OS MOTORES", if (Hub.running) Ui.MUTED else Ui.GOLD, !Hub.running) { toggleEngine() }, lp(12)) }, 4)
        windowsCard()
        val v = view
        add(card(if (v != null) Ui.actionColor(v.signal.action) else Ui.LINE).apply { isClickable = true; setOnClickListener { go(1) }; addView(cap("SUPREME SCALPING")); addView(tv("Análise contínua e oportunidades", 11.5f, Ui.MUTED), lp(3))
            if (v == null) addView(tv(if (Hub.running) "conectando…" else "desligado", 14f, Ui.MUTED, Ui.BOLD), lp(8))
            else { addView(tv(v.signal.action, 22f, Ui.actionColor(v.signal.action), Ui.BOLD), lp(8)); addView(tv(v.opportunity.label + " · score " + v.signal.score + " · ref. " + Ui.px(v.price, sym), 12f, Ui.INK), lp(4)) } })
        add(card(if (v?.next != null) Ui.CYAN else Ui.LINE).apply { isClickable = true; setOnClickListener { go(2) }; addView(cap("NEXT CANDLE PREDICTION", Ui.CYAN)); addView(tv("Previsão matemática da próxima vela M1", 11.5f, Ui.MUTED), lp(3))
            val f = v?.next; if (f == null) addView(tv(if (!Hub.running) "desligado" else v?.nextNote ?: "conectando…", 13f, Ui.MUTED, Ui.BOLD), lp(8))
            else { addView(tv("PRÓXIMA VELA: " + f.callLabel, 20f, Ui.dirColor(f.call), Ui.BOLD), lp(8)); addView(tv("compra ${Ui.pct(f.up)} · venda ${Ui.pct(f.down)} · neutra ${Ui.pct(f.neutral)} · confiança ${f.confidence.lowercase()}", 12f, Ui.INK), lp(4)); addView(tv("previsão, não confirmação", 10.5f, Ui.DIM), lp(3)) } })
        section("OS DOIS ATIVOS", Ui.MUTED) { for (a in Assets.all) { val w = Hub.views[a.symbol]
            kv(a.label + " · " + a.source, if (w == null) (if (Hub.running) "conectando" else "–") else w.signal.action + (w.next?.let { " · vela " + it.callLabel.lowercase() } ?: ""), if (w == null) Ui.MUTED else Ui.actionColor(w.signal.action)) }
            note("Os dois motores rodam ao mesmo tempo para os dois ativos. O ouro usa a cotação do PAXG/USDT na Binance (ouro tokenizado, 1 token = 1 onça): acompanha a onça, mas não é a cotação XAUUSD da sua corretora.") }
        section("O QUE ESTE APLICATIVO É", Ui.MUTED) { p("Análise, previsão e acompanhamento. Não envia ordens, não lê conta de corretora, não guarda senha. Probabilidade não é garantia: os resultados medidos de cada motor estão na tela LAB, inclusive onde eles não pagam o custo de operar.", 12f, Ui.MUTED) }
    }

    /** The switches of the two floating windows, and the way to the system screen where the user allows them. */
    private fun windowsCard() { val ok = android.provider.Settings.canDrawOverlays(this)
        section("JANELAS FLUTUANTES", Ui.GOLD, if (ok) Ui.LINE else Ui.WARN) {
            if (!ok) { p("Para as janelas ficarem por cima do MetaTrader, o Android exige que você libere \"Sobrepor a outros apps\" para o Oráculo.", 12f, Ui.INK)
                addView(button("LIBERAR JANELAS", Ui.WARN, true) { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) } }, lp(10)) }
            else { for (k in 0..1) addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true; setPadding(0, dpi(8), 0, dpi(8)); setOnClickListener { prefs.setWindow(k, !prefs.window(k)); Hub.service?.syncWindows(); render() }
                    addView(tv("Janela " + Floats.titles[k], 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(chip(if (prefs.window(k)) "LIGADA" else "DESLIGADA", if (prefs.window(k)) Ui.UP else Ui.DIM)) })
                note(if (Hub.running) "Arraste para mover. BTC/OURO troca o ativo, – encolhe, × fecha, um toque abre o aplicativo." else "As janelas aparecem quando os motores estão ligados.") } } }

    // ---- 2. SUPREME SCALPING ----
    private fun scalping() { if (off() || waiting()) return; val v = view!!; val s = v.signal; val col = Ui.actionColor(s.action); val o = v.scalp; val x = o?.intel
        add(card(col, Ui.PANEL2).apply { addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(chip(v.opportunity.label, when (v.opportunity) { Opportunity.HIGH -> Ui.GOLD; Opportunity.ACTIVE -> Ui.dirColor(s.dir); Opportunity.EARLY -> Ui.CYAN; Opportunity.INVALID -> Ui.EXIT; else -> Ui.MUTED })); if (v.forming) addView(chip("VELA EM FORMAÇÃO", Ui.DIM), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(6) }) })
            addView(tv(s.action, 27f, col, Ui.DISPLAY), lp(8)); addView(tv(s.reason, 12.5f, Ui.INK), lp(6))
            addView(row("Preço de referência", Ui.px(s.price, sym) + " · " + Ui.clock(s.time)), lp(8)); addView(row("Direção", if (s.dir > 0) "COMPRA" else if (s.dir < 0) "VENDA" else "sem lado", Ui.dirColor(s.dir))); addView(row("Score de oportunidade", "${s.score} de 100")) }, 4)
        val gd = v.guided
        if (gd != null) { val lab = NcLab.of(sym); val r = lab.guideStats; val pays = lab.guidePays; val duo = !gd.long.isNaN() || gd.rule == 2; val u = if (sym == "BTCUSDT") "X" else sym
            section("OPERAÇÃO GUIADA PELOS MODELOS", Ui.dirColor(s.dir)) {
                if (gd.dir != 0) { kv("Entrada", Ui.px(gd.entry, sym) + " · " + Ui.clock(gd.entryTime)); kv("Resultado pelo preço", Ui.sg(gd.pnl, sym) + " em ${gd.bars} velas", if (gd.pnl >= 0) Ui.UP else Ui.DOWN); kv("Depois do custo", Ui.sg(gd.pnl - prefs.cost(sym), sym), if (gd.pnl - prefs.cost(sym) >= 0) Ui.UP else Ui.DOWN) } else kv("Entrada", "aguardando os modelos")
                kv("Próxima vela agora", Ui.pct(0.5 + gd.edge, 1) + " · entra a partir de " + Ui.pct(0.5 + gd.need, 1))
                if (duo) kv("Modelo longo agora", if (gd.long.isNaN()) "–" else (if (gd.long > 0.5) "compra " else "venda ") + Ui.pct(0.5 + kotlin.math.abs(gd.long - 0.5), 1) + " · exige " + Ui.pct(0.5 + gd.longNeed, 1))
                kv("Saída", when (gd.rule) { 0 -> "quando a previsão virar de lado"; 1 -> "previsão contrária de confiança moderada"; else -> "quando os dois modelos virarem" }); kv("Tempo máximo", "${gd.maxBars} velas"); kv("Stop e alvos", "não existem nesta regra")
                note((if (duo) "Entra na abertura da vela seguinte quando a previsão da próxima vela é forte E o modelo longo (treinado para dizer que lado o preço alcança primeiro em até ${gd.maxBars} velas) aponta o mesmo lado. Fica enquanto pelo menos um dos dois mantiver o lado." else "Entra na abertura da vela seguinte a uma previsão forte e fica enquanto a previsão mantém o lado.") + " Não tem stop nem alvo fixos porque foi assim que foi testada; proteger a conta é decisão sua. Custo em uso: ${String.format(Ui.BR, "%.2f", prefs.cost(sym))}.") }
            section("RESULTADO MEDIDO DESTA REGRA", if (pays) Ui.UP else Ui.WARN, if (pays) Ui.UP else Ui.WARN) {
                p(if (pays) "FICOU ACIMA DO CUSTO NO TESTE" else "AINDA NÃO PAGA O CUSTO NO TESTE", 13f, if (pays) Ui.UP else Ui.WARN, 8, true)
                kv("Líquido por operação (teste)", Ui.sg(r[0], u), if (r[0] >= 0) Ui.UP else Ui.DOWN); kv("Antes do custo", Ui.sg(r[0] + lab.cost, u)); kv("Operações no teste", String.format(Ui.BR, "%,d", r[1].toInt())); kv("Velas por operação", String.format(Ui.BR, "%.1f", r[2])); kv("Operações com ganho", Ui.pct(r[3], 1))
                note(if (sym == "BTCUSDT") "Período ${lab.period}, custo de ${String.format(Ui.BR, "%.2f", lab.cost)}. O motor clássico do Oráculo fez −6,47 por operação no mesmo período. Aqui o líquido é pequeno e está dentro da margem de erro do teste (±1,67): trate como empate com o custo, não como lucro garantido. Menos da metade das operações ganha; o resultado vem das que andam mais. Foram testadas dezenas de configurações, o que aumenta a chance de uma parecer boa por acaso." else "Período ${lab.period}, custo de ${String.format(Ui.BR, "%.2f", lab.cost)}, em candles do PAXG/USDT: o último preço de um mercado pouco negociado oscila entre compra e venda, o que pode inflar este resultado. Na sua corretora o XAUUSD tem outro preço e outro spread: não medido.") }
            section("SESSÃO DESTE MOTOR", Ui.MUTED) { kv("Operações virtuais", "${gd.ops} · ${gd.wins} com ganho"); kv("Líquido depois do custo", Ui.sg(gd.net, sym), if (gd.net >= 0) Ui.UP else Ui.DOWN) } }
        if (gd == null) section("OPERAÇÃO", Ui.dirColor(s.dir)) { val op = o?.op
            if (op != null) { kv("Entrada", Ui.px(op.entry, sym)); kv("Resultado pelo preço", Ui.sg(o.opPnl, sym) + " em ${o.opBars} velas", if (o.opPnl >= 0) Ui.UP else Ui.DOWN) } else kv("Entrada", if (s.dir != 0) "ainda não confirmada" else "sem oportunidade")
            kv("Stop", Ui.px(s.stop, sym), Ui.EXIT)
            if (s.targets.isEmpty()) kv("Alvos", "sem espaço ou sem lado: nenhum alvo") else for (t in s.targets) kv(t.name + " · " + t.role, Ui.px(t.price, sym) + " · " + Ui.sg(t.dist, sym) + (if (t.reach.isNaN()) "" else " · " + Ui.pct(t.reach) + " antes do stop") + (t.time?.let { " · ${it.fast}–${it.slow} min" } ?: "") + (if (!t.paysCost) " · não paga o custo" else ""), if (t.paysCost) Ui.INK else Ui.WARN)
            kv("Tempo estimado até o alvo 2", s.timeText); x?.remaining?.let { kv("Restante agora", "${it.fast} a ${it.slow} min (provável ${it.likely})") }; kv("Invalidação", s.invalidation)
            note("Preços da fonte de referência (${v.source}); a sua corretora tem outro preço e outro spread. O tempo é projeção, não prazo de saída. Custo em uso: ${Ui.px(prefs.cost(sym), "X")} por ${Assets.of(sym).unit}.") }
        section("REVERSAL SCORE", Ui.WARN) { addView(bars(Bars.Bar("Evidência de reversão: " + v.reversalBand, v.reversalScore / 100.0, v.reversalScore.toString(), if (v.reversalScore >= 70) Ui.EXIT else if (v.reversalScore >= 50) Ui.WARN else if (v.reversalScore >= 30) Ui.CYAN else Ui.MUTED)), lp(8))
            x?.reversal?.let { r -> for (e in r.evidence) p("• ${e.name}: ${e.fact}", 12f, Ui.INK, 3); r.measured?.let { m -> note("Medido no teste neste estágio: reverteu em ${Ui.pct(m[1])} e continuou em ${Ui.pct(m[2])} dos casos (base ${Ui.pct(r.base)}). O score conta evidências; não é a chance de reverter.") } } ?: note("Sem perna de pelo menos 2 ATR para reverter agora.")
            if (sym != "BTCUSDT") note("Não medido para o ouro: o score descreve o gráfico.") }
        section("VARREDURA CONTÍNUA", Ui.CYAN) { if (v.events.isEmpty()) p("Aguardando candles suficientes.", color = Ui.MUTED) else for (e in v.events) kv((if (e.dir > 0) "▲ " else if (e.dir < 0) "▼ " else "• ") + e.name, e.fact, Ui.dirColor(e.dir).let { if (e.dir == 0) Ui.INK else it })
            note("Treze detectores reavaliados a cada atualização do preço, inclusive na vela em formação. Cada um é uma regra escrita; nenhum é um sinal sozinho.") }
        if (x != null) { section("PREVISÃO DO MOVIMENTO", Ui.CYAN) { if (x.scenarios.isEmpty()) p("SEM PREVISÃO CONFIÁVEL: " + x.noForecast, color = Ui.MUTED) else { addView(Bars(context).apply { set(x.scenarios.map { Bars.Bar(it.name.lowercase().replaceFirstChar { c -> c.uppercase() } + " · " + it.horizon, it.share, Ui.pct(it.share), if (it.dir == 0) Ui.MUTED else if (it.dir == s.dir) Ui.dirColor(s.dir) else Ui.WARN) }) }, lp(8)); note("Parcela dos casos parecidos do histórico, antes do custo.") } }
            section("SCORES", Ui.MUTED) { val q = x.scores; addView(Bars(context).apply { set(listOf("Oportunidade" to q.opportunity, "Força direcional" to q.direction, "Continuidade" to q.continuation, "Qualidade da entrada" to q.entry, "Qualidade dos alvos" to q.targets, "Confiabilidade da previsão" to q.reliability, "Exaustão" to q.exhaustion).map { Bars.Bar(it.first, it.second / 100.0, it.second.toString(), if (it.first == "Exaustão") Ui.WARN else Ui.CYAN) }) }, lp(8)); note("Scores descrevem a leitura; no teste o score de oportunidade não ordenou o resultado das operações.") } }
        if (gd == null) o?.let { section("SESSÃO DESTE MOTOR", Ui.MUTED) { val r = it.record; kv("Operações virtuais", "${r.ops} · ${r.wins} com ganho · ${r.targets} no alvo · ${r.stops} no stop"); kv("Líquido depois do custo", Ui.sg(r.net, sym), if (r.net >= 0) Ui.UP else Ui.DOWN); kv("Nível", it.level.label)
            note("Medido em laboratório (BTCUSDT, ${OracleIntelStats.period}): " + (OracleIntelStats.summary.firstOrNull() ?: "") + ". O motor de scalping ainda não paga o custo na média.") } }
    }

    // ---- 3. NEXT CANDLE ----
    private fun nextCandle() { if (off() || waiting()) return; val v = view!!; val f = v.next; val lab = NcLab.of(sym)
        if (f == null) { section("PREVISÃO INDISPONÍVEL", Ui.WARN, Ui.WARN) { p(v.nextNote); for (q in v.quality.problems) p("• $q", 12f, Ui.MUTED, 3) }; return }
        val left = ((f.target - v.time) / 1000).coerceIn(0, 60)
        add(card(Ui.CYAN, Ui.PANEL2).apply { addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; addView(tv("NEXT CANDLE PREDICTION", 11f, Ui.CYAN, Ui.BOLD).apply { letterSpacing = 0.14f }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(tv("M1", 11f, Ui.MUTED, Ui.BOLD)) })
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; addView(chip(f.stage.label, when (f.stage) { NcStage.FINAL -> Ui.GOLD; NcStage.LIVE -> Ui.CYAN; else -> Ui.MUTED })); addView(chip("abre às ${Ui.hm(f.target)} · ${left}s", Ui.MUTED), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(6) }) }, lp(8))
            addView(tv("PRÓXIMA VELA: " + f.callLabel, 25f, Ui.dirColor(f.call), Ui.DISPLAY), lp(10))
            addView(bars(Bars.Bar("COMPRA · fecha acima da abertura", f.up, Ui.pct(f.up), Ui.UP), Bars.Bar("VENDA · fecha abaixo da abertura", f.down, Ui.pct(f.down), Ui.DOWN), Bars.Bar("NEUTRA · corpo menor que ${(NcFeatures.NEUTRAL * 100).toInt()}% do ATR", f.neutral, Ui.pct(f.neutral), Ui.MUTED)), lp(10))
            addView(tv("PREVISÃO, NÃO CONFIRMAÇÃO. É sobre a vela que ainda vai abrir, não sobre o resto da vela atual.", 11f, Ui.WARN), lp(4)) }, 4)
        section("LEITURA", Ui.CYAN) { kv("Confiança", f.confidence, when (f.confidence) { "MUITO ALTA", "ALTA" -> Ui.GOLD; "MODERADA" -> Ui.CYAN; else -> Ui.MUTED })
            kv("Divergência entre modelos", (if (f.uncertain) "ALTA" else "normal") + String.format(Ui.BR, " (desvio %.3f)", f.spread) + (if (f.uncertain && lab.divergenceHurts) " · INCERTEZA ELEVADA" else ""), if (f.uncertain) Ui.WARN else Ui.INK)
            kv("Modelos concordantes", "${f.agree} de ${f.votes.size}"); kv("Momentum", f.momentum); kv("Volatilidade", f.volatility); kv("Estrutura", f.structure); kv("Padrão da vela atual", f.pattern); kv("Qualidade dos dados", v.quality.label, if (v.quality.grade == 2) Ui.UP else Ui.WARN)
            for (q in v.quality.problems) p("• $q", 11.5f, Ui.WARN, 2); if (f.note.isNotEmpty()) note(f.note) }
        section("PREVISÃO DE AMPLITUDE", Ui.CYAN) { if (f.bodyLow.isNaN()) p("Não medida para esta condição.", color = Ui.MUTED) else { kv("Corpo provável (20% a 80% dos casos)", Ui.px(f.bodyLow, sym) + " a " + Ui.px(f.bodyHigh, sym)); kv("Amplitude provável (máxima − mínima)", Ui.px(f.rangeLow, sym) + " a " + Ui.px(f.rangeHigh, sym)); kv("Retorno esperado", Ui.sg(f.expected, "X"), Ui.dirColor(if (f.expected > 0) 1 else -1))
            note("Faixas de casos parecidos, não um preço futuro. O retorno esperado é a média ponderada pelas chances: compare com o custo de ${Ui.px(prefs.cost(sym), "X")}.") } }
        section("MODELOS", Ui.MUTED) { addView(Bars(context).apply { set(f.votes.map { Bars.Bar(it.name + " · peso " + String.format(Ui.BR, "%+.2f", it.weight), it.p, Ui.pct(it.p), if (it.p >= 0.5) Ui.UP else Ui.DOWN) }) }, lp(8))
            note("Cada barra é a chance de COMPRA que o modelo dá sozinho (50% = sem opinião). A fusão pondera pelos pesos ajustados fora da amostra" + (if (f.votes.any { it.recentN >= 50 }) " e pelo desempenho das últimas velas." else "; o fator de desempenho recente entra depois de 50 velas.")) }
        val last = Hub.service?.let { _ -> v }?.let { preds.firstOrNull() }; db(); val pr = preds.firstOrNull()
        section("ÚLTIMA VELA: PREVISÃO × RESULTADO", Ui.GOLD) { if (pr == null) p("Nenhuma previsão liquidada ainda neste aparelho.", color = Ui.MUTED) else { val ok = pr.call == pr.outcome
            kv("Vela das ${Ui.hm(pr.target)}", "previsto ${lbl(pr.call)} · fez ${lbl(pr.outcome)}", if (ok) Ui.UP else Ui.DOWN); kv("Abertura → fechamento", Ui.px(pr.open, sym) + " → " + Ui.px(pr.close, sym)) }
            val st = PredStats(preds); if (st.n > 0) kv("Neste aparelho", "${st.n} velas · direção ${Ui.pct(st.dirAcc, 1)} ± ${Ui.pct(st.dirSe, 1)}")
            kv("No laboratório (${lab.period})", "direção ${Ui.pct(lab.dirAcc, 1)} ± ${Ui.pct(lab.dirSe, 1)}", if (lab.useful) Ui.UP else Ui.WARN)
            note(if (lab.useful) "Fora da amostra a direção ficou acima das referências simples por mais de 2 erros-padrão. O ganho médio por previsão (${String.format(Ui.BR, "%+.2f", lab.gross)}) é menor que o custo (${String.format(Ui.BR, "%.2f", lab.cost)}): a previsão informa, não é sinal de entrada." else "Fora da amostra a previsão NÃO demonstrou vantagem sobre as referências simples para este ativo. Use como leitura do contexto, não como previsão confiável.") }
    }
    private fun lbl(c: Int) = if (c > 0) "COMPRA" else if (c < 0) "VENDA" else "NEUTRA"

    // ---- 4. LIVE CHART ----
    private fun chart() { if (off() || waiting()) return; val v = view!!; val o = v.scalp?.op; val f = v.next; val lv = ArrayList<CandleChart.Level>()
        if (o != null) { lv += CandleChart.Level(o.entry, "ENT", Ui.INK); lv += CandleChart.Level(o.stop, "STOP", Ui.EXIT); for ((i, t) in v.signal.targets.withIndex()) lv += CandleChart.Level(t.price, "T${i + 1}", if (i == 1) Ui.dirColor(o.dir) else Ui.CYAN) }
        section("GRÁFICO AO VIVO · M1 · ${Assets.of(sym).label}", Ui.GOLD) { val last = v.candles.lastOrNull()
            addView(CandleChart(context).apply { set(sym, v.candles, v.forming, lv, f?.call ?: 0, if (f == null || f.bodyLow.isNaN() || last == null) Double.NaN else last.close - f.rangeHigh / 2, if (f == null || f.bodyLow.isNaN() || last == null) Double.NaN else last.close + f.rangeHigh / 2, if (f == null) "" else lbl(f.call) + " " + Ui.pct(maxOf(f.up, f.down, f.neutral))) }, lp(8, 300))
            kv("Preço de referência", Ui.px(v.price, sym) + " · " + Ui.clock(v.time)); kv("Fonte", v.source)
            note("Velas fechadas preenchidas; a vela em formação é só contorno. A caixa tracejada à direita é a PREVISÃO da próxima vela (faixa provável de amplitude e lado mais provável), não uma vela desenhada. Linhas tracejadas: entrada, stop e alvos da operação do motor de scalping.") }
        section("AGORA", Ui.CYAN) { kv("Scalping", v.signal.action, Ui.actionColor(v.signal.action)); kv("Próxima vela", f?.let { it.callLabel + " · " + it.stage.label.lowercase() } ?: "indisponível", Ui.dirColor(f?.call ?: 0)); kv("Reversal score", "${v.reversalScore} · ${v.reversalBand}") }
    }

    // ---- 5. PREDICTIONS HISTORY ----
    private fun predictions() { db(); val st = PredStats(preds)
        section("HISTÓRICO DE PREVISÕES · ${Assets.of(sym).label}", Ui.CYAN) { if (st.n == 0) { p("Nenhuma previsão liquidada ainda. Cada vela fechada com os motores ligados entra aqui: a previsão congelada antes da abertura e o que a vela fez.", color = Ui.MUTED); return@section }
            kv("Velas previstas neste aparelho", st.n.toString()); kv("Acerto das 3 classes", Ui.pct(st.accuracy, 1)); kv("Acerto da direção", "${Ui.pct(st.dirAcc, 1)} ± ${Ui.pct(st.dirSe, 1)} (${st.dirN})"); kv("Repetir a vela anterior teria acertado", Ui.pct(st.persistence, 1))
            note("Amostra pequena engana: com menos de algumas centenas de velas o erro-padrão é maior que qualquer vantagem.") }
        if (st.n == 0) return
        fun table(title: String, key: (PredRow) -> String) = section(title, Ui.MUTED) { for ((k, s) in PredStats.slice(preds, key)) kv(k, "${s.n} velas · direção ${Ui.pct(s.dirAcc, 1)} (${s.dirN})") }
        table("POR HORÁRIO (do aparelho)") { r -> val h = java.util.Calendar.getInstance().apply { timeInMillis = r.target }.get(java.util.Calendar.HOUR_OF_DAY) / 4 * 4; String.format("%02d–%02dh", h, h + 4) }
        table("POR REGIME DE VOLATILIDADE") { it.vol.lowercase() }; table("POR CONFIANÇA") { it.conf.lowercase() }
        section("ÚLTIMAS PREVISÕES", Ui.GOLD) { for (r in preds.take(60)) { val ok = r.call == r.outcome
            kv(Ui.hm(r.target) + " · " + lbl(r.call) + " " + Ui.pct(maxOf(r.up, r.down, r.neutral)), (if (ok) "✓ " else "✕ ") + "fez " + lbl(r.outcome).lowercase() + " (" + Ui.sg(r.close - r.open, sym) + ")", if (ok) Ui.UP else Ui.DOWN) } }
    }

    // ---- 6. TRADE HISTORY ----
    private fun operations() { db(); val st = TradeStats(trades)
        section("OPERAÇÕES DO SUPREME SCALPING · ${Assets.of(sym).label}", Ui.GOLD) { if (st.n == 0) p("Nenhuma operação virtual encerrada ainda neste aparelho.", color = Ui.MUTED) else { kv("Operações", "${st.n} · ${st.targets} no alvo · ${st.stops} no stop"); kv("Taxa de acerto (líquida)", Ui.pct(st.hit, 1)); kv("Expectativa por operação", Ui.sg(st.expectancy, "X"), if (st.expectancy >= 0) Ui.UP else Ui.DOWN)
            kv("Profit factor", if (st.pf.isNaN()) "–" else String.format(Ui.BR, "%.2f", st.pf)); kv("Drawdown máximo", Ui.px(st.drawdown, "X")); kv("Resultado acumulado", Ui.sg(st.net, "X"), if (st.net >= 0) Ui.UP else Ui.DOWN) }
            note("Operações virtuais do motor, pelo preço de referência, depois do custo configurado. Não são ordens e não são a sua conta.") }
        if (trades.isNotEmpty()) section("ÚLTIMAS OPERAÇÕES", Ui.MUTED) { for (t in trades.take(60)) kv(Ui.hm(t.entryTime) + " " + (if (t.dir > 0) "COMPRA" else "VENDA") + " " + Ui.px(t.entry, sym) + " → " + Ui.px(t.exit, sym), t.why.lowercase() + " · " + Ui.sg(t.net, "X") + " · ${t.bars} velas", if (t.net >= 0) Ui.UP else Ui.DOWN) }
        section("SINAIS EMITIDOS", Ui.CYAN) { if (sigs.isEmpty()) p("Nenhum sinal emitido ainda.", color = Ui.MUTED) else for (g in sigs.take(40)) { addView(row(Ui.clock(g.time) + " · " + g.action, Ui.px(g.price, sym), Ui.actionColor(g.action)), lp(4)); p(g.text, 11.5f, Ui.MUTED, 1) } }
    }

    // ---- 7. PERFORMANCE LAB ----
    private fun lab() { db(); val lab = NcLab.of(sym); val live = PredStats(preds); val ts = TradeStats(trades)
        section("NEXT CANDLE · LABORATÓRIO · ${Assets.of(sym).label}", Ui.CYAN, if (lab.useful) Ui.UP else Ui.WARN) { p(if (lab.useful) "VANTAGEM ESTATÍSTICA FORA DA AMOSTRA: SIM" else "VANTAGEM ESTATÍSTICA FORA DA AMOSTRA: NÃO DEMONSTRADA", 13f, if (lab.useful) Ui.UP else Ui.WARN, 8, true)
            for ((k, x) in lab.lines) kv(k, x); note("Teste em candles reais que nenhum modelo viu (walk-forward, 60 velas descartadas entre os períodos). Referências: classe majoritária, frequência histórica e repetir a vela anterior.") }
        section("MATRIZ DE CONFUSÃO (laboratório)", Ui.MUTED) { val nm = listOf("VENDA", "NEUTRA", "COMPRA"); kv("fez \\ previsto", "venda · neutra · compra", Ui.MUTED); for (c in 0..2) kv(nm[c], lab.confusion[c].joinToString(" · ") { String.format(Ui.BR, "%,d", it) }) }
        section("CURVA DE CALIBRAÇÃO (laboratório)", Ui.MUTED) { addView(CalibChart(context).apply { set(lab.calibration) }, lp(8, 190)); note("Horizontal: chance de COMPRA prevista. Vertical: quanto de fato fechou em compra. Sobre a diagonal = bem calibrado; o tamanho do ponto é o número de previsões.") }
        for ((t, l) in listOf("POR CONFIANÇA" to lab.byConfidence, "POR DIVERGÊNCIA ENTRE MODELOS" to lab.byDivergence, "POR REGIME DE VOLATILIDADE" to lab.byRegime, "POR HORÁRIO (UTC)" to lab.byHour, "POR MODELO" to lab.byModel, "POR MOMENTO DA PREVISÃO" to lab.byHorizon, "SEGUIR A PREVISÃO POR 1 VELA (teste)" to lab.byPay, "SCALPING GUIADO PELA PREVISÃO (teste)" to lab.byRide, "STOP E ALVO POR TRIPLA BARREIRA (teste)" to lab.byBarrier, "ENTRADA COM OS DOIS MODELOS (teste)" to lab.byDuo)) if (l.isNotEmpty()) section(t, Ui.MUTED) { for (s in l) p(s, 12f, Ui.INK, 4) }
        section("NEXT CANDLE · NESTE APARELHO", Ui.CYAN) { if (live.n == 0) p("Sem previsões liquidadas ainda.", color = Ui.MUTED) else { kv("Velas", live.n.toString()); kv("Accuracy", Ui.pct(live.accuracy, 1)); kv("Balanced accuracy", Ui.pct(live.balanced, 1)); kv("Direção", "${Ui.pct(live.dirAcc, 1)} ± ${Ui.pct(live.dirSe, 1)}")
            kv("Precision compra / venda", Ui.pct(live.precision(2), 1) + " / " + Ui.pct(live.precision(0), 1)); kv("Recall compra / venda", Ui.pct(live.recall(2), 1) + " / " + Ui.pct(live.recall(0), 1)); kv("F1 compra / venda", String.format(Ui.BR, "%.3f / %.3f", live.f1(2), live.f1(0)))
            kv("Brier", String.format(Ui.BR, "%.4f", live.brier)); kv("Log loss", String.format(Ui.BR, "%.4f", live.logloss)); kv("Persistência (referência)", Ui.pct(live.persistence, 1)) } }
        section("SUPREME SCALPING · LABORATÓRIO (BTCUSDT)", Ui.GOLD) { for (s in OracleIntelStats.summary) p("• $s", 12f, Ui.INK, 4); note("Período de teste ${OracleIntelStats.period}. O ouro não tem laboratório de scalping: para ele as leituras não têm números medidos.") }
        section("SUPREME SCALPING · NESTE APARELHO", Ui.GOLD) { if (ts.n == 0) p("Sem operações virtuais encerradas ainda.", color = Ui.MUTED) else { kv("Operações", ts.n.toString()); kv("Taxa de acerto", Ui.pct(ts.hit, 1)); kv("Expectativa", Ui.sg(ts.expectancy, "X")); kv("Profit factor", if (ts.pf.isNaN()) "–" else String.format(Ui.BR, "%.2f", ts.pf)); kv("Drawdown", Ui.px(ts.drawdown, "X")); kv("Alvo / stop", "${ts.targets} / ${ts.stops}") } }
    }

    // ---- 8. INTELLIGENCE CENTER ----
    private fun intelligence() { val v = view; val pack = Assets.pack(sym)
        section("CICLO DE INTELIGÊNCIA", Ui.CYAN) { val up = Hub.updates[sym] ?: 0; val mic = Hub.computeMicros[sym]
            for ((i, s) in listOf("Receber dados" to (if (Hub.running) "$up atualizações de ${Assets.of(sym).source}" else "desligado"), "Validar dados" to (v?.quality?.let { it.label + (if (it.problems.isEmpty()) "" else ": " + it.problems.joinToString("; ")) } ?: "–"),
                "Atualizar indicadores" to (mic?.let { String.format(Ui.BR, "último ciclo completo em %.1f ms", it / 1000.0) } ?: "–"), "Detectar eventos" to (v?.let { "${it.events.size} eventos na varredura" } ?: "–"), "Executar previsões" to (v?.next?.let { it.stage.label.lowercase() + " da vela das " + Ui.hm(it.target) } ?: (v?.nextNote ?: "–")),
                "Atualizar probabilidades" to (v?.next?.let { "compra ${Ui.pct(it.up)} · venda ${Ui.pct(it.down)} · neutra ${Ui.pct(it.neutral)}" } ?: "–"), "Identificar oportunidades" to (v?.opportunity?.label ?: "–"), "Monitorar operações" to (v?.scalp?.op?.let { "operação aberta há ${v.scalp!!.opBars} velas" } ?: "nenhuma operação aberta"),
                "Registrar resultados" to "banco de dados do aparelho", "Avaliar desempenho" to "tela LAB").withIndex()) kv("${i + 1}. ${s.first}", s.second)
            note("Processamento por eventos: cada atualização do preço dispara o ciclo; uma vez por segundo ele roda também pelo relógio. Tudo é cálculo no aparelho; nenhuma IA externa é chamada.") }
        section("MODELOS DA PRÓXIMA VELA · ${Assets.of(sym).label}", Ui.GOLD) { kv("Pacote", pack.version); kv("Pesos", if (pack.dynamic) "ajustados fora da amostra + desempenho recente" else "ajustados fora da amostra (fixos)")
            for ((k, m) in pack.models.withIndex()) kv(m.name, m.kind + String.format(Ui.BR, " · peso %+.2f", pack.stackW[k])); kv("Classe neutra", "regressão logística própria")
            note("Dez linhas pedidas, nove modelos distintos: o XGBoost não foi incluído porque o Gradient Boosting é a implementação do mesmo tipo que roda no aparelho. Cada ativo tem o seu pacote, treinado só com os dados dele.") }
        section("VARIÁVEIS (CANDLE DNA + MICROESTRUTURA)", Ui.MUTED) { p(NcFeatures.names.joinToString(" · "), 12f, Ui.INK); v?.next?.let { f -> note("Agora: " + listOf(0, 3, 6, 11, 12, 14, 15, 17).joinToString(" · ") { NcFeatures.names[it] + String.format(Ui.BR, " %+.2f", f.x[it]) }) }
            note("Fluxo comprador = volume do agressor comprador informado pela Binance em cada vela. Livro de ofertas não entra nos modelos da próxima vela.") }
        section("O QUE NÃO ESTÁ VERIFICADO", Ui.WARN) { for (s in listOf("Nada foi testado em aparelho físico antes desta entrega.", "O ouro usa PAXG/USDT: a diferença para o XAUUSD da corretora não foi medida.", "O custo é fixo (o que você configurar); spread e escorregamento reais variam.", "O motor de scalping não tem laboratório para o ouro.", "A reação manual (segundos entre o aviso e o toque) não é modelada.")) p("• $s", 12f, Ui.INK, 4) }
    }

    // ---- 9. SETTINGS ----
    private fun settings() {
        fun toggle(box: LinearLayout, label: String, get: () -> Boolean, set: (Boolean) -> Unit) { box.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true; setPadding(0, dpi(8), 0, dpi(8)); setOnClickListener { set(!get()); Hub.service?.applySettings(); render() }
            addView(tv(label, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(chip(if (get()) "LIGADO" else "DESLIGADO", if (get()) Ui.UP else Ui.DIM)) }) }
        fun stepper(box: LinearLayout, label: String, value: () -> String, dec: () -> Unit, inc: () -> Unit) { box.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(6), 0, dpi(6))
            addView(tv(label, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(button("–", Ui.MUTED, false) { dec(); Hub.service?.applySettings(); render() }, LinearLayout.LayoutParams(dpi(44), Ui.WRAP)); addView(tv(value(), 13f, Ui.GOLD, Ui.BOLD).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dpi(96), Ui.WRAP)); addView(button("+", Ui.MUTED, false) { inc(); Hub.service?.applySettings(); render() }, LinearLayout.LayoutParams(dpi(44), Ui.WRAP)) }) }
        section("SUPREME SCALPING", Ui.GOLD) { toggle(this, "Alertar sinais de scalping", { prefs.scalpAlert }) { prefs.scalpAlert = it }
            stepper(this, "Motor", { if (prefs.scalpEngine == 0) "Guiado" else "Clássico" }, { prefs.scalpEngine = 0 }, { prefs.scalpEngine = 1 }); note("Guiado: entra quando os dois modelos concordam e sai quando os dois viram (melhor resultado medido). Clássico: o Oráculo anterior, com stop, alvos e nível de entrada.")
            stepper(this, "Nível de entrada", { OracleLevel.entries[prefs.level].label }, { prefs.level = prefs.level - 1 }, { prefs.level = prefs.level + 1 }); note("Níveis mais agressivos entram mais cedo dentro da vela e erram mais. O nível vale para os dois ativos.") }
        section("NEXT CANDLE", Ui.CYAN) { toggle(this, "Alertar a previsão final de cada vela", { prefs.nextAlert }) { prefs.nextAlert = it }
            stepper(this, "Só a partir da confiança", { listOf("qualquer", "moderada", "alta")[prefs.nextMinConf] }, { prefs.nextMinConf = prefs.nextMinConf - 1 }, { prefs.nextMinConf = prefs.nextMinConf + 1 }) }
        section("CUSTO POR OPERAÇÃO (spread + comissão)", Ui.MUTED) { stepper(this, "BTCUSDT, por 1 BTC", { String.format(Ui.BR, "%.1f", prefs.costBtc / 10.0) }, { prefs.costBtc = prefs.costBtc - 2 }, { prefs.costBtc = prefs.costBtc + 2 })
            stepper(this, "XAUUSD, por onça", { String.format(Ui.BR, "%.2f", prefs.costGold / 100.0) }, { prefs.costGold = prefs.costGold - 2 }, { prefs.costGold = prefs.costGold + 2 }); note("Veja o spread na sua corretora e ajuste. O resultado das operações virtuais é calculado depois deste custo.") }
        section("ALERTAS", Ui.MUTED) { toggle(this, "Som", { prefs.sound }) { prefs.sound = it }; toggle(this, "Vibração", { prefs.vibrate }) { prefs.vibrate = it }; toggle(this, "Alertar também o ativo que não está na tela", { prefs.bothAssets }) { prefs.bothAssets = it } }
        section("HISTÓRICOS · ${Assets.of(sym).label}", Ui.EXIT) { addView(button("APAGAR PREVISÕES DESTE ATIVO", Ui.EXIT, false) { store.clear("pred", sym); dbAt = 0; render() }, lp(8)); addView(button("APAGAR OPERAÇÕES E SINAIS DESTE ATIVO", Ui.EXIT, false) { store.clear("trade", sym); store.clear("sig", sym); dbAt = 0; render() }, lp(8)); note("Cada motor e cada ativo têm o seu histórico. Apagar um não afeta os outros.") }
        section("TEMA", Ui.GOLD) { for ((k, t) in Ui.themes.withIndex()) addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true; setPadding(0, dpi(8), 0, dpi(8)); setOnClickListener { if (prefs.theme != k) { prefs.theme = k; Ui.apply(k); Hub.service?.syncWindows(); intent = Intent(this@MainActivity, MainActivity::class.java).putExtra("screen", 8); recreate() } }
                for (col in listOf(t.bg, t.gold, t.accent, t.skyBottom)) addView(View(context).apply { background = GradientDrawable().apply { cornerRadius = dp(3f); setColor(Color.parseColor(col)); setStroke(1, Ui.LINE) } }, LinearLayout.LayoutParams(dpi(16), dpi(16)).apply { rightMargin = dpi(4) })
                addView(tv(t.name, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { leftMargin = dpi(8) }); addView(chip(if (prefs.theme == k) "EM USO" else "USAR", if (prefs.theme == k) Ui.GOLD else Ui.DIM)) }) }
        section("SOBRE", Ui.MUTED) { kv("Oráculo", "5.3.0"); kv("Timeframe das decisões", "M1"); kv("Ordens automáticas", "não existem"); kv("Credenciais", "nenhuma: só dados públicos de mercado") }
    }
}
