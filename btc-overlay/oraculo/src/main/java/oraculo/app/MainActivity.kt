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
import btc.engine.Board
import btc.engine.BoardForecast
import btc.engine.BoardHz
import btc.engine.BoardView
import btc.engine.NcStage
import btc.engine.SpecReport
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
 * The binary desk's eight screens over the live state of the board of 100 specialists. Every number comes from [Hub] (the engines),
 * the database (this device's record) or the generated lab objects; a value that does not exist is written as "–" or "não medido".
 */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs; private lateinit var store: Store
    private lateinit var content: LinearLayout; private lateinit var scroll: ScrollView; private lateinit var nav: LinearLayout; private lateinit var assetBox: LinearLayout; private lateinit var status: TextView
    private var screen = 0; private val main = Handler(Looper.getMainLooper())
    private val names = listOf("PAINEL", "ESPECIALISTAS", "EXPIRAÇÃO", "GRÁFICO", "HISTÓRICO", "LABORATÓRIO", "SISTEMA", "AJUSTES")
    private var rows: List<BinRow> = emptyList(); private var logs: List<LogRow> = emptyList(); private var dbAt = 0L; private var dbKey = ""
    private var dept = 0; private var detail = -1; private var order = 0; private var labHz = 0
    private val sym get() = prefs.asset; private val view: BoardView? get() = Hub.views[sym]; private val h get() = prefs.expiry; private val lab get() = Assets.lab(sym)

    override fun onCreate(b: Bundle?) { super.onCreate(b); prefs = Prefs(this); Ui.apply(prefs.theme); store = Store(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Ui.BG); fitsSystemWindows = true }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; setPadding(dpi(16), dpi(10), dpi(14), dpi(12)) }
        head.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(tv("ORÁCULO", 25f, Ui.GOLD, Ui.DISPLAY).apply { letterSpacing = 0.2f; setShadowLayer(dp(6f), 0f, dp(1f), Color.BLACK) })
            addView(tv("BINARY INTELLIGENCE · 100 ESPECIALISTAS", 8.5f, Ui.INK, Ui.BOLD).apply { letterSpacing = 0.24f }, lp(3)); status = tv("", 10.5f, Ui.MUTED).apply { maxLines = 1 }; addView(status, lp(5)) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        assetBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; head.addView(assetBox)
        root.addView(android.widget.FrameLayout(this).apply { addView(Banner(context), android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); addView(head, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }, LinearLayout.LayoutParams(Ui.MATCH, dpi(104)))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(14), dpi(8), dpi(14), dpi(24)) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(content) }; root.addView(scroll, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(8), dpi(6), dpi(8), dpi(8)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(Ui.PANEL); addView(nav) })
        setContentView(root); dept = (intent?.getIntExtra("dept", 0) ?: 0).coerceIn(0, 3); detail = intent?.getIntExtra("detail", -1) ?: -1; go(intent?.getIntExtra("screen", 0) ?: 0)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedNotif) { prefs.askedNotif = true; runCatching { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) } } }
    override fun onResume() { super.onResume(); Hub.service?.syncWindows(); main.removeCallbacks(loop); main.post(loop) }
    override fun onPause() { main.removeCallbacks(loop); super.onPause() }
    private val loop = object : Runnable { override fun run() { if (screen != 7 && !(screen == 5)) render(); main.postDelayed(this, 1000) } }

    private fun go(s: Int) { screen = s; if (s != 1) detail = -1; nav.removeAllViews()
        for ((i, n) in names.withIndex()) nav.addView(tv(n, 11f, if (i == s) Ui.BG else Ui.MUTED, Ui.DISPLAY).apply { letterSpacing = 0.1f; setPadding(dpi(12), dpi(8), dpi(12), dpi(8)); isClickable = true; setOnClickListener { go(i) }
            background = if (i == s) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.mix(Ui.GOLD, Color.WHITE, 0.35f), Ui.GOLD, Ui.mix(Ui.GOLD, Color.BLACK, 0.3f))).apply { cornerRadius = dp(5f) } else GradientDrawable().apply { cornerRadius = dp(5f); setColor(Color.TRANSPARENT) } }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { rightMargin = dpi(4) })
        scroll.scrollTo(0, 0); render() }
    private fun setAsset(a: String) { prefs.asset = a; dbAt = 0; render() }
    private fun toggleEngine() { if (Hub.running) startService(Intent(this, OracleService::class.java).setAction(OracleService.ACTION_STOP)) else runCatching { startForegroundService(Intent(this, OracleService::class.java)) }; main.postDelayed({ render() }, 400) }
    private fun db() { val now = System.currentTimeMillis(); if (now - dbAt < 8000 && dbKey == sym) return; dbAt = now; dbKey = sym; rows = store.bins(sym); logs = store.logs() }

    private fun render() {
        assetBox.removeAllViews(); for (a in Assets.all) assetBox.addView(tv(a.label, 11f, if (a.symbol == sym) Ui.BG else Ui.MUTED, Ui.BOLD).apply { setPadding(dpi(10), dpi(6), dpi(10), dpi(6)); isClickable = true; setOnClickListener { setAsset(a.symbol) }
            background = GradientDrawable().apply { cornerRadius = dp(10f); if (a.symbol == sym) setColor(Ui.CYAN) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), Ui.LINE) } } }, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(6) })
        val v = view; status.text = if (!Hub.running) "motores desligados" else (Hub.conn[sym] ?: "conectando") + (v?.let { " · dados " + it.data.label.lowercase() } ?: "")
        content.removeAllViews()
        when (screen) { 0 -> panel(); 1 -> if (detail >= 0) specialist(detail) else center(); 2 -> expiry(); 3 -> chart(); 4 -> history(); 5 -> laboratory(); 6 -> system(); else -> settings() }
    }

    // ---- small builders ----
    private fun add(v: View, top: Int = 10) = content.addView(v, lp(top))
    private fun section(title: String, color: Int = Ui.GOLD, stroke: Int = Ui.LINE, body: LinearLayout.() -> Unit): LinearLayout = card(stroke).apply { addView(cap(title, color)); body() }.also { add(it) }
    private fun LinearLayout.p(s: CharSequence, size: Float = 12.5f, color: Int = Ui.INK, top: Int = 6, bold: Boolean = false) = addView(tv(s, size, color, if (bold) Ui.BOLD else Ui.REGULAR), lp(top))
    private fun LinearLayout.kv(k: String, v: String, color: Int = Ui.INK) = addView(row(k, v, color), lp(2))
    private fun LinearLayout.note(s: String) = p(s, 11f, Ui.DIM, 8)
    private fun off(): Boolean { if (Hub.running) return false
        section("MOTORES DESLIGADOS", Ui.WARN, Ui.WARN) { p("Ligue os motores para os 100 especialistas analisarem o mercado em tempo real. Enquanto estão desligados nenhuma leitura é mostrada: o aplicativo não exibe dado parado como se fosse atual."); addView(button("LIGAR OS MOTORES", Ui.GOLD, true) { toggleEngine() }, lp(12)) }; return true }
    private fun waiting(): Boolean { if (view != null) return false; section("CONECTANDO", Ui.CYAN) { p("Recebendo o histórico de ${Assets.of(sym).source}. As leituras aparecem assim que os primeiros candles chegarem.", color = Ui.MUTED); Hub.service?.notes()?.takeIf { it.isNotEmpty() }?.let { note(it) } }; return true }
    private fun bars(vararg b: Bars.Bar) = Bars(this).apply { set(b.toList()) }

    private fun pc(x: Double, d: Int = 1) = Ui.pct(x, d)
    private fun ms(micros: Long) = if (micros < 1000) "$micros µs" else String.format(Ui.BR, "%.1f ms", micros / 1000.0)
    private fun num(x: Double, d: Int = 3) = if (x.isNaN()) "–" else String.format(Ui.BR, "%+.${d}f", x)
    private fun se(p: Double, n: Double) = if (n <= 0) Double.NaN else Math.sqrt(p * (1 - p) / n)
    private fun chips(labels: List<String>, sel: Int, color: Int = Ui.CYAN, on: (Int) -> Unit) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
        for ((i, n) in labels.withIndex()) addView(tv(n, 11.5f, if (i == sel) Ui.BG else Ui.MUTED, Ui.BOLD).apply { gravity = Gravity.CENTER; setPadding(dpi(4), dpi(8), dpi(4), dpi(8)); isClickable = true; setOnClickListener { on(i) }
            background = GradientDrawable().apply { cornerRadius = dp(6f); if (i == sel) setColor(color) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), Ui.LINE) } } }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { if (i > 0) leftMargin = dpi(5) }) }
    private fun expiryChips() = chips(Board.EXPIRY.map { "$it min" }, h) { prefs.expiry = it; render() }
    private fun toggle(box: LinearLayout, label: String, get: () -> Boolean, set: (Boolean) -> Unit) { box.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true; setPadding(0, dpi(8), 0, dpi(8)); setOnClickListener { set(!get()); Hub.service?.applySettings(); render() }
        addView(tv(label, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(chip(if (get()) "LIGADO" else "DESLIGADO", if (get()) Ui.UP else Ui.DIM)) }) }
    private fun stepper(box: LinearLayout, label: String, value: () -> String, dec: () -> Unit, inc: () -> Unit) { box.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(6), 0, dpi(6))
        addView(tv(label, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(button("–", Ui.MUTED, false) { dec(); Hub.service?.applySettings(); render() }, LinearLayout.LayoutParams(dpi(44), Ui.WRAP)); addView(tv(value(), 13f, Ui.GOLD, Ui.BOLD).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dpi(80), Ui.WRAP)); addView(button("+", Ui.MUTED, false) { inc(); Hub.service?.applySettings(); render() }, LinearLayout.LayoutParams(dpi(44), Ui.WRAP)) }) }
    private fun payoutStepper(box: LinearLayout) = stepper(box, "Payout da corretora", { "${prefs.payout}%" }, { prefs.payout = prefs.payout - 1 }, { prefs.payout = prefs.payout + 1 })
    /** What the lab measured for recommendations at the payout in use: [calls, wins, ties] of the test at the threshold the app applies. */
    private fun measured(z: BoardHz, need: Double): DoubleArray = z.at(need)
    private fun verdict(z: BoardHz, need: Double, payout: Double): Triple<String, Int, String> { val t = measured(z, need); val c = t[1] - t[3]; if (c < 100) return Triple("AMOSTRA PEQUENA", Ui.MUTED, "menos de 100 entradas no teste com esta exigência")
        val w = t[2] / c; val e = se(w, c); val be = 1 / (1 + payout); val txt = "${t[1].toInt()} entradas no teste (${String.format(Ui.BR, "%.1f", t[1] / z.days)} por dia) · acerto ${pc(w)} ± ${pc(e)} · equilíbrio ${pc(be)} · resultado por entrada ${num(w * payout - (1 - w))}"
        return if (w - 2 * e > be) Triple("PAGOU NO TESTE", Ui.UP, txt) else if (w > be) Triple("NO LIMITE", Ui.WARN, "$txt · dentro da margem de erro") else Triple("NÃO PAGOU NO TESTE", Ui.DOWN, txt) }

    /** What survives of the test when the entry is the one a person can make: the forecast issued before the candle closes, and a tap that lands after the open. Null when the asset has no 1-second data. */
    private fun practical(z: BoardHz): Pair<String, Int>? { val st = z.stages.lastOrNull() ?: return null; val a = st[4] / maxOf(1.0, st[3]); val e = se(a, st[3]); val be = 1 / 1.83
        val dl = z.delay.firstOrNull { it[0] == 2.0 }?.let { val c = it[1] - it[3]; " Entrando 2 s depois da abertura: ${pc(it[2] / maxOf(1.0, c))} ± ${pc(se(it[2] / maxOf(1.0, c), c))}." } ?: ""
        return ("Na prática (a 83%, equilíbrio ${pc(be)}): com a previsão emitida aos ${st[0].toInt()} s da vela — a que dá tempo de usar — o acerto foi ${pc(a)} ± ${pc(e)} em ${st[3].toInt()} entradas.$dl " + (if (a - 2 * e > be) "Ficou acima do equilíbrio." else if (a > be) "Acima do equilíbrio, mas dentro da margem de erro." else "Não ficou acima do equilíbrio.")) to (if (a - 2 * e > be) Ui.UP else Ui.WARN) }

    // ---- 1. PAINEL ----
    private fun panel() {
        add(card(Ui.GOLD, Ui.PANEL2).apply { gravity = Gravity.CENTER_HORIZONTAL; addView(tv("ORÁCULO BINARY INTELLIGENCE", 12f, Ui.CYAN, Ui.BOLD).apply { letterSpacing = 0.22f; gravity = Gravity.CENTER }); addView(tv("100 especialistas preveem a próxima vela M1 para opções binárias", 12f, Ui.MUTED).apply { gravity = Gravity.CENTER }, lp(5))
            addView(button(if (Hub.running) "DESLIGAR OS MOTORES" else "LIGAR OS MOTORES", if (Hub.running) Ui.MUTED else Ui.GOLD, !Hub.running) { toggleEngine() }, lp(12)) }, 4)
        windowCard()
        if (off() || waiting()) { about(); return }
        val v = view!!; val f = v.forecasts.getOrNull(h); val side = v.side(h); val z = lab.hz[h]; val last = v.candles.lastOrNull(); val be = 1 / (1 + v.payout)
        add(expiryChips())
        if (v.block != null) section("PREVISÃO BLOQUEADA", Ui.WARN, Ui.WARN) { p(v.block!!, 13f, Ui.INK); note("Com dados atrasados, com lacunas ou inconsistentes o Oráculo não conclui nada: uma conclusão sobre dados ruins seria inventada. A previsão volta sozinha quando a fonte normalizar.") }
        else if (f == null) section("AQUECENDO", Ui.CYAN) { p("Os especialistas precisam de ${btc.engine.Cx.L + 2} velas seguidas. Recebidas: ${v.candles.size}.", color = Ui.MUTED) }
        else { val bd = z.bands.getOrNull(f.level)?.takeIf { it[0] > 0 }; val hit = bd?.let { it[1] / it[0] }
            add(card(Ui.callColor(side), Ui.PANEL2).apply {
                addView(cap("CONCLUSÃO DOS 100 · EXPIRAÇÃO DE ${f.expiry} MIN · ${Assets.of(sym).label}", Ui.CYAN))
                addView(tv(Ui.arrow(side) + f.callLabel, 40f, Ui.callColor(side), Ui.DISPLAY).apply { letterSpacing = 0.06f }, lp(8))
                addView(tv(if (f.expiry == 1) "a próxima vela fecha ${f.candleLabel}" else "em ${f.expiry} min o preço fecha ${if (side > 0) "ACIMA" else "ABAIXO"} da abertura da próxima vela", 14f, Ui.callColor(side), Ui.BOLD), lp(2))
                addView(tv("FORÇA ${f.strength}", 17f, Ui.levelColor(f.level), Ui.BOLD).apply { letterSpacing = 0.08f }, lp(12))
                if (bd != null && hit != null) addView(tv("No teste, as conclusões com esta força acertaram ${pc(hit)} ± ${pc(se(hit, bd[0]))} (${bd[0].toInt()} velas). " + (if (hit - 2 * se(hit, bd[0]) > be) "Fica acima do equilíbrio do payout de ${prefs.payout}% (${pc(be)})." else if (hit > be) "Fica no limite do equilíbrio do payout de ${prefs.payout}% (${pc(be)})." else "Fica abaixo do equilíbrio do payout de ${prefs.payout}% (${pc(be)})."), 12f, Ui.INK), lp(4))
                addView(bars(Bars.Bar("A FAVOR · especialistas com evidência", if (f.active == 0) 0.0 else f.inFavour.toDouble() / f.active, "${f.inFavour}", Ui.callColor(side)), Bars.Bar("CONTRA", if (f.active == 0) 0.0 else (f.active - f.inFavour).toDouble() / f.active, "${f.active - f.inFavour}", Ui.callColor(-side)), Bars.Bar("SEM EVIDÊNCIA AGORA", (Board.N - f.active) / Board.N.toDouble(), "${Board.N - f.active}", Ui.MUTED)), lp(12))
                addView(row("Departamentos a favor", "${f.deptsInFavour} de 4", if (f.deptsInFavour >= 3) Ui.callColor(side) else Ui.MUTED), lp(8))
                addView(row(f.stage.label, "abre às " + Ui.hm(f.target) + " · em ${v.secondsLeft}s", if (f.stage == NcStage.FINAL) Ui.GOLD else Ui.MUTED))
                addView(row("Previsão calculada às", Ui.clock(f.made) + " · " + ms(f.micros))); addView(row("Preço de referência", Ui.px(v.price, sym) + " · " + v.source))
                if (last != null) addView(row("Vela atual" + (if (v.forming) " (aberta)" else ""), "A ${Ui.px(last.open, sym)} · M ${Ui.px(last.high, sym)} · m ${Ui.px(last.low, sym)} · F ${Ui.px(last.close, sym)}"))
                addView(tv("O Oráculo sempre conclui um lado: a fusão pesa cada especialista pelo que ele acertou, não conta votos. A força diz quanto essa conclusão valeu no teste. É previsão, não confirmação; o aplicativo não envia ordens.", 11f, Ui.DIM), lp(8)) })
            section("QUALIDADE DA PREVISÃO", Ui.GOLD) {
                kv("Força da conclusão", f.strength + (bd?.let { " · no teste acertou ${pc(it[1] / it[0])}" } ?: ""), Ui.levelColor(f.level))
                kv("Chance calibrada do lado · bruta", pc(maxOf(f.up, f.down)) + " · " + pc(if (f.up >= 0.5) f.raw else 1 - f.raw)); kv("Cobre o payout de ${prefs.payout}%", if (f.pays) "sim · precisa de ${pc(v.need)}" else "não · precisa de ${pc(v.need)}", if (f.pays) Ui.UP else Ui.MUTED)
                kv("Chance de vela neutra (corpo menor que ${Ui.px(v.neutralBody, "XAUUSD")})", if (f.neutral.isNaN()) "só em 1 min" else pc(f.neutral)); kv("Especialistas contra", "${100 - f.agreement}% dos que têm evidência")
                kv("Prediction quality score", "${f.quality} de 100"); kv("Collective agreement score", "${f.agreement}% de ${f.active} com evidência"); kv("Sem evidência agora", "${Board.N - f.active} especialistas"); kv("Regime", f.regime)
                kv("Dados", v.data.label + (if (v.data.problems.isNotEmpty()) " · " + v.data.problems.joinToString(" · ") else ""), if (v.data.grade == 2) Ui.UP else Ui.WARN)
                note("Score não é probabilidade: os scores resumem força e concordância; a chance calibrada é a única que foi comparada com o que aconteceu no teste. Ela fica perto de 50% porque uma vela de 1 minuto é quase imprevisível — a conclusão é o lado para o qual ela pende.") }
            section("OS QUATRO DEPARTAMENTOS", Ui.CYAN, if (f.deptSplit) Ui.WARN else Ui.LINE) {
                val names = listOf("PRICE ACTION SCORE", "TECHNICAL SCORE", "STATISTICAL SCORE", "PATTERN SCORE")
                for ((d, x) in f.depts.withIndex()) addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; isClickable = true; setOnClickListener { dept = d; go(1) }
                    addView(bars(Bars.Bar(names[d] + " · " + (if (x.side > 0) "compra" else "venda"), x.score / 100.0, "${x.score}", Ui.callColor(x.side))))
                    addView(tv("chance de verde ${pc(x.p)} · ${x.up} compram · ${x.down} vendem · ${25 - x.active} sem evidência · divergência interna ${x.divergence}%", 10.5f, Ui.MUTED), lp(0)) }, lp(8))
                if (f.deptSplit) p("Os departamentos discordam entre si: " + f.depts.joinToString(" · ") { it.name.lowercase() + " " + (if (it.side > 0) "compra" else "venda") }, 12f, Ui.WARN, 10, true)
                addView(button("ABRIR OS 100 ESPECIALISTAS", Ui.GOLD, true) { go(1) }, lp(12)) }
            section("CADA FORÇA NO TESTE · PAYOUT DE ${prefs.payout}%", Ui.GOLD) {
                for (b in z.bands.indices.reversed()) { val x = z.bands.getOrNull(b)?.takeIf { it[0] > 0 } ?: continue; val a = x[1] / x[0]; val e = se(a, x[0])
                    kv(btc.engine.BoardForecast.STRENGTH[b] + (if (b == f.level) "  ◄ agora" else ""), "${pc(a)} ± ${pc(e)} · ${String.format(Ui.BR, "%.0f", x[0] / z.days)} por dia", if (a - 2 * e > be) Ui.UP else if (a > be) Ui.WARN else Ui.MUTED) }
                note("Verde = ficou acima do equilíbrio do payout (${pc(be)}) com folga; amarelo = no limite; cinza = abaixo. Medido com entrada ideal: previsão com a vela já fechada e entrada exatamente no preço de abertura.")
                practical(z)?.let { (tx, c) -> p(tx, 12.5f, c, 8, true) }
                payoutStepper(this); note("O payout não muda o lado concluído: muda quais forças pagam. Ponto de equilíbrio = 1 ÷ (1 + payout). Veja o payout na corretora antes de cada entrada.") } }
        section("ÚLTIMA PREVISÃO E RESULTADO", Ui.MUTED) { val s = v.lastSettled.getOrNull(h); val r = v.record[h]
            if (s == null) p("Nenhuma previsão desta expiração foi liquidada desde que os motores ligaram.", color = Ui.MUTED)
            else { kv("Vela das " + Ui.hm(s.f.target), Ui.arrow(s.f.side) + s.f.callLabel + " · força " + s.f.strength, Ui.callColor(s.f.side)); kv("Resultado", (if (s.outcome > 0) "VERDE" else if (s.outcome < 0) "VERMELHA" else "EMPATE") + " · ${Ui.px(s.open, sym)} → ${Ui.px(s.close, sym)}", Ui.callColor(s.outcome))
                kv("A conclusão", if (s.outcome == 0) "empate" else if (s.f.side == s.outcome) "acertou" else "errou", if (s.outcome == 0) Ui.MUTED else if (s.f.side == s.outcome) Ui.UP else Ui.DOWN) }
            kv("Nesta sessão · conclusões certas", if (r[3] == 0) "–" else "${r[4]} de ${r[3]} (${pc(r[4].toDouble() / r[3])})"); kv("Nesta sessão · as que cobriam o payout", "${r[0]} · ${r[1]} certas · ${r[2]} empates") }
        section("OS DOIS ATIVOS", Ui.MUTED) { for (a in Assets.all) { val w = Hub.views[a.symbol]; val c = w?.side(h) ?: 0
            kv(a.label + " · " + a.source, if (w == null) "conectando" else if (w.block != null) "bloqueado" else w.forecasts.getOrNull(h)?.let { Ui.arrow(c) + it.callLabel + " · força " + it.strength } ?: "aquecendo", if (w?.block != null) Ui.WARN else Ui.callColor(c)) }
            note("Cada ativo tem os seus próprios modelos, tabelas e métricas. Outros ativos só entram depois de um laboratório próprio; ativos OTC não são simulados.") }
        about()
    }
    private fun about() = section("ANTES DE USAR", Ui.WARN) { p("A previsão é calculada sobre as velas da Binance (${Assets.of(sym).source}). A corretora de opções tem a sua própria cotação: a vela dela pode abrir e fechar em outro preço, e nesse caso a previsão não vale para ela. Compare os dois gráficos antes de confiar.", 12f)
        p("Análise e previsão. Não envia ordens, não lê conta de corretora, não guarda senha, não usa martingale. Probabilidade não é garantia, e o que foi medido no passado pode não se repetir.", 12f, Ui.MUTED) }

    /** The switch of the floating window, and the way to the system screen where the user allows it. */
    private fun windowCard() { val ok = android.provider.Settings.canDrawOverlays(this)
        section("JANELA FLUTUANTE", Ui.GOLD, if (ok) Ui.LINE else Ui.WARN) {
            if (!ok) { p("Para a janela ficar por cima da corretora, o Android exige que você libere \"Sobrepor a outros apps\" para o Oráculo.", 12f, Ui.INK)
                addView(button("LIBERAR JANELA", Ui.WARN, true) { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) } }, lp(10)) }
            else { toggle(this, "Janela por cima da corretora", { prefs.window }) { prefs.window = it }
                note(if (Hub.running) "Arraste para mover. BTC/OURO troca o ativo, 1m troca a expiração, – encolhe, × fecha, um toque abre o aplicativo." else "A janela aparece quando os motores estão ligados.") } } }

    // ---- 2. LIVE SPECIALIST COMMAND CENTER ----
    private fun state(r: SpecReport?, f: BoardForecast?, blocked: Boolean): Pair<String, Int> = if (f == null || r == null || blocked) "INDISPONÍVEL" to Ui.DIM else if (r.side == 0) "SEM EVIDÊNCIAS" to Ui.MUTED else if (r.side == (if (f.up >= 0.5) 1 else -1)) "CONCORDANDO" to Ui.UP else "DIVERGINDO" to Ui.WARN
    private fun center() { val v = view; val f = v?.forecasts?.getOrNull(h); val blocked = v?.block != null; val z = lab.hz[h]
        section("LIVE SPECIALIST COMMAND CENTER", Ui.GOLD) {
            p(if (!Hub.running) "Motores desligados: nenhum especialista está analisando." else if (f == null || blocked) "Especialistas indisponíveis: " + (v?.block ?: "aguardando as primeiras velas") else if (f.stage == NcStage.FINAL) "PREVISÃO EMITIDA para a vela das ${Ui.hm(f.target)} · exp. ${f.expiry} min" else "ANALISANDO a vela em formação · previsão ${f.stage.label.lowercase()} para as ${Ui.hm(f.target)}", 13f, if (f != null && !blocked && f.stage == NcStage.FINAL) Ui.GOLD else Ui.INK, 6, true)
            if (f != null && !blocked) { val side = if (f.up >= 0.5) 1 else -1; kv("Concordando · divergindo · sem evidências", "${f.reports.count { it.side == side }} · ${f.reports.count { it.side == -side }} · ${Board.N - f.active}"); kv("Tempo do ciclo dos 100", ms(f.micros)) }
            note("Os 100 especialistas são métodos quantitativos, não 100 modelos de linguagem: 92 medem uma coisa nas velas, 5 são modelos treinados sobre as mesmas 48 variáveis e 3 são derivados desses modelos. Todos leem os mesmos candles; o que cada leitura significou foi contado no histórico, por especialista.") }
        add(expiryChips()); add(chips(listOf("PRICE ACTION", "TÉCNICA", "ESTATÍSTICA", "PADRÕES"), dept, Ui.GOLD) { dept = it; render() })
        add(chips(listOf("ordem do departamento", "acerto no teste", "acerto neste aparelho"), order, Ui.CYAN) { order = it; render() }, 6)
        var ids = (dept * 25 until dept * 25 + 25).toList(); val mem = v?.memory
        if (order == 1) ids = ids.sortedByDescending { if (z.specN[it] == 0) -1.0 else z.specHit[it].toDouble() / z.specN[it] } else if (order == 2 && mem != null) ids = ids.sortedByDescending { mem[it].lower.let { x -> if (x.isNaN()) -1.0 else x } }
        for (k in ids) { val s = Board.specs[k]; val r = f?.reports?.getOrNull(k); val (st, col) = state(r, f, blocked)
            add(card(if (st == "DIVERGINDO") Ui.WARN else Ui.LINE).apply { setPadding(dpi(12), dpi(9), dpi(12), dpi(10)); isClickable = true; setOnClickListener { detail = k; scroll.scrollTo(0, 0); render() }
                addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; addView(tv(s.code + "  " + s.name, 13f, Ui.INK, Ui.BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f)); addView(chip(st, col)) })
                val now = if (r == null || r.side == 0 || blocked) "–" else (if (r.side > 0) "▲ compra" else "▼ venda") + " · chance de verde ${pc(r.p)} · convicção ${r.conviction}"
                addView(tv(now, 11.5f, if (r == null || blocked) Ui.DIM else Ui.callColor(r.side), Ui.MEDIUM), lp(4))
                val m = mem?.get(k); addView(tv("teste: " + (if (z.specN[k] == 0) "sem amostra" else pc(z.specHit[k].toDouble() / z.specN[k]) + " em ${z.specN[k]}") + " · aparelho: " + (if (m == null || m.n == 0) "sem histórico" else "${m.hits} de ${m.n}"), 10.5f, Ui.MUTED), lp(3)) }, 6) }
    }
    private fun specialist(k: Int) { val s = Board.specs[k]; val v = view; val f = v?.forecasts?.getOrNull(h); val blocked = v?.block != null; val r = f?.reports?.getOrNull(k); val (st, col) = state(r, f, blocked); val z = lab.hz[h]; val pack = lab.packs[h]
        add(button("‹ VOLTAR AOS ESPECIALISTAS", Ui.MUTED, false) { detail = -1; render() }, 4)
        section(s.code + " · " + s.name.uppercase(), Ui.GOLD) { addView(chip(st, col), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = dpi(8) })
            kv("Departamento", Board.DEPT[s.dept]); kv("Identificador da metodologia", s.code + " v6.0"); kv("Tipo", listOf("medido diretamente nas velas", "modelo treinado sobre as 48 variáveis", "derivado dos cinco modelos treinados")[s.kind])
            p("METODOLOGIA", 10.5f, Ui.CYAN, 10, true); p(s.method, 12.5f); kv("Variáveis", s.vars)
            p("COMO VIRA PREVISÃO", 10.5f, Ui.CYAN, 10, true); p(if (s.cats > 0) "A leitura é uma de ${s.cats} situações. Para cada situação e regime de volatilidade, o laboratório contou quantas vezes a vela de expiração fechou verde. Essa frequência é a chance do especialista." else "A leitura é um número. O laboratório dividiu as leituras do histórico em faixas e contou, por faixa e por regime de volatilidade, quantas vezes a vela de expiração fechou verde. Essa frequência é a chance do especialista.", 12f, Ui.MUTED)
            note("Com menos de ${btc.engine.SpecTable.MIN} casos na faixa, ou sem a condição que ele estuda, o especialista responde: NÃO TENHO EVIDÊNCIAS SUFICIENTES.") }
        section("RELATÓRIO DESTA PREVISÃO · EXP. ${Board.EXPIRY[h]} MIN", Ui.CYAN) {
            if (r == null || blocked) p("Indisponível: " + (v?.block ?: "motores desligados ou aquecendo"), color = Ui.MUTED)
            else if (r.side == 0) { p("NÃO TENHO EVIDÊNCIAS SUFICIENTES.", 14f, Ui.MUTED, 6, true); p(if (r.reading.isNaN()) "A condição que este especialista estuda não está presente nesta vela." else "A leitura atual (${String.format(Ui.BR, "%.3f", r.reading)}) caiu numa faixa com ${r.cases} casos no histórico — abaixo do mínimo.", 12f, Ui.MUTED) }
            else { val side = if (f!!.up >= 0.5) 1 else -1; kv("Direção prevista", if (r.side > 0) "COMPRA (verde)" else "VENDA (vermelha)", Ui.callColor(r.side)); kv("Chance de verde do especialista", pc(r.p)); kv("Score de convicção", "${r.conviction} de 100")
                kv("Evidência usada", "leitura ${String.format(Ui.BR, "%.3f", r.reading)} · ${r.cases} casos iguais no histórico"); kv("Regime considerado", f.regime)
                kv("Condições contrárias", "${f.reports.count { it.side == -r.side }} especialistas e ${f.depts.count { it.side == -r.side }} de 4 departamentos apontam o outro lado", if (r.side != side) Ui.WARN else Ui.INK)
                kv("Incerteza", "± ${pc(se(r.p, r.cases.toDouble()) * 2)} (95%, pelos casos da faixa)"); kv("Qualidade dos dados", v!!.data.label); kv("Tempo de processamento", "${r.micros} µs (parte dele no ciclo dos 100)")
                kv("Peso na fusão", String.format(Ui.BR, "%+.3f", r.weight) + (if (pack.dynamic) " (com o fator de desempenho recente)" else "")) }
            note("O peso é ajustado junto com os outros 99, no período de fusão: especialistas parecidos dividem o peso em vez de contar como confirmações independentes. Peso negativo significa que a fusão usa esta leitura para descontar um especialista parecido.") }
        section("DESEMPENHO NO TESTE · ${lab.test}", Ui.GOLD) {
            for ((q, zz) in lab.hz.withIndex()) { val n = zz.specN[k]; val a = if (n == 0) Double.NaN else zz.specHit[k].toDouble() / n; kv("Expiração ${zz.expiry} min", if (n == 0) "sem amostra" else "${pc(a)} ± ${pc(se(a, n.toDouble()))} · opinou em ${pc(n.toDouble() / zz.n, 0)} das velas", if (q == h) Ui.INK else Ui.MUTED) }
            val vn = listOf("volatilidade baixa", "volatilidade normal", "volatilidade alta"); for (g in 0..2) { val n = lab.regN[g][k]; kv("1 min · " + vn[g], if (n == 0) "sem amostra" else pc(lab.regHit[g][k].toDouble() / n) + " em $n") }
            note("Acerto = o lado da tabela dele contra a vela de expiração, só quando teve evidência. Empates fora.") }
        section("MEMÓRIA NESTE APARELHO · 1 MIN", Ui.MUTED) { val m = v?.memory?.get(k)
            if (m == null || m.n == 0) p("Ainda sem previsões liquidadas deste especialista neste aparelho.", color = Ui.MUTED)
            else { kv("Previsões liquidadas", "${m.n}"); kv("Acertos", "${m.hits} (${pc(m.hits.toDouble() / m.n)})"); kv("Limite inferior (95%, Wilson)", if (m.lower.isNaN()) "amostra menor que ${btc.engine.SpecMemory.MIN}: sem ranking" else pc(m.lower))
                if (m.last.isNotEmpty()) kv("Últimas (mais recente primeiro)", m.last.joinToString("") { if (it == 1) "✓" else "✗" })
                val vn = listOf("baixa", "normal", "alta"); kv("Por volatilidade", (0..2).joinToString(" · ") { vn[it] + " " + (if (m.rn[it] == 0) "–" else "${m.rh[it]}/${m.rn[it]}") }) }
            note("A memória registra acertos e erros reais deste aparelho. Ela não muda a metodologia nem o peso treinado: qualquer mudança de modelo passa pelo laboratório e chega numa nova versão do aplicativo.") }
    }

    // ---- 3. BINARY OPTIONS EXPIRY INTELLIGENCE ----
    private fun expiry() { val v = view; val payout = prefs.payout / 100.0; val need = 1 / (1 + payout) + btc.engine.BoardEngine.MARGIN
        section("PAYOUT E PONTO DE EQUILÍBRIO", Ui.GOLD) { payoutStepper(this); kv("Ponto de equilíbrio", pc(1 / (1 + payout), 2) + " de acerto"); kv("Para a conclusão cobrir o payout", pc(need, 2) + " de chance calibrada")
            note("A cada 1,00 arriscado: ganha ${String.format(Ui.BR, "%.2f", payout)} se acertar, perde 1,00 se errar, recebe de volta no empate. Abaixo do ponto de equilíbrio o valor esperado é negativo, mesmo acertando mais da metade.") }
        section("AS QUATRO EXPIRAÇÕES AGORA", Ui.CYAN) {
            if (v == null) p(if (Hub.running) "conectando…" else "motores desligados", color = Ui.MUTED) else if (v.block != null) p("Bloqueado: " + v.block, color = Ui.WARN)
            else { val best = v.strongest; for ((q, f) in v.forecasts.withIndex()) { if (f == null) { kv("${Board.EXPIRY[q]} min", "aquecendo", Ui.MUTED); continue }; val x = lab.hz[q].bands.getOrNull(f.level)?.takeIf { it[0] > 0 }
                kv("${f.expiry} min · " + Ui.arrow(f.side) + f.callLabel + (if (q == best) "  ◄ mais forte" else ""), "força ${f.strength}" + (x?.let { " · no teste ${pc(it[1] / it[0])}" } ?: ""), Ui.callColor(f.side)) }
                if (best >= 0 && best != h) addView(button("USAR A EXPIRAÇÃO DE ${Board.EXPIRY[best]} MIN", Ui.GOLD, false) { prefs.expiry = best; Hub.service?.applySettings(); render() }, lp(10)) }
            note("Cada expiração tem modelos, tabelas e fusão próprios, e todas concluem um lado. Entrada na abertura da próxima vela; resultado no fechamento da vela de expiração contra essa abertura. \"Mais forte\" compara a força e depois a chance calibrada; o acerto é o que cada força mediu no teste.") }
        for (z in lab.hz) section("EXPIRAÇÃO DE ${z.expiry} MIN · MEDIDO NO TESTE", Ui.GOLD) { val (t, col, txt) = verdict(z, need, payout); p("ENTRADAS QUE COBREM O PAYOUT: " + t + " · ENTRADA IDEAL", 13.5f, col, 6, true); p(txt, 12f); practical(z)?.let { (tx, c) -> p(tx, 12.5f, c, 8, true) }
            kv("Acerto do lado em todas as velas", "${pc(z.acc)} ± ${pc(z.se)} · ${z.n} velas · ${z.ties} empates"); kv("Classe majoritária · persistência", "${pc(z.majority)} · ${pc(z.persistence)}")
            if (z.delay.isNotEmpty()) { p("ATRASO DA ENTRADA (entradas a 83% de payout)", 10.5f, Ui.CYAN, 10, true)
                for (dl in z.delay) { val c = dl[1] - dl[3]; if (c < 30) continue; val w = dl[2] / c; kv("${dl[0].toInt()} s depois da abertura", "${pc(w)} ± ${pc(se(w, c))} · ${dl[1].toInt()} entradas", if (w - 2 * se(w, c) > 1 / 1.83) Ui.UP else Ui.MUTED) } }
            if (z.stages.isNotEmpty()) { p("MOMENTO DA PREVISÃO (vela atual ainda aberta)", 10.5f, Ui.CYAN, 10, true)
                for (sg in z.stages) kv("aos ${sg[0].toInt()} s da vela", "lado ${pc(sg[2] / maxOf(1.0, sg[1]))} · entradas ${pc(sg[4] / maxOf(1.0, sg[3]))} em ${sg[3].toInt()}") } }
        section("O QUE ESTA TELA NÃO SABE", Ui.MUTED) { p("O preço de entrada, o de liquidação, o spread e a regra de empate são os da sua corretora, e o aplicativo não os lê. Aqui o empate é devolvido e a entrada é o preço da Binance no segundo indicado. Se a corretora liquida de outro jeito, o resultado muda.", 12f, Ui.MUTED) }
    }

    // ---- 4. GRÁFICO ----
    private fun chart() { if (off() || waiting()) return; val v = view!!; val f = v.forecasts.getOrNull(h); val c = v.side(h)
        section("GRÁFICO AO VIVO · M1 · ${Assets.of(sym).label}", Ui.GOLD) {
            addView(CandleChart(context).apply { set(sym, v.candles, v.forming, emptyList(), if (f == null || v.block != null) 0 else if (f.up >= 0.5) 1 else -1, Double.NaN, Double.NaN, if (f == null || v.block != null) "" else f.callLabel + " · " + f.strength) }, lp(8, 300))
            kv("Preço de referência", Ui.px(v.price, sym) + " · " + Ui.clock(v.now)); kv("Fonte", v.source); kv("Próxima vela · exp. ${Board.EXPIRY[h]} min", if (v.block != null) "bloqueado" else f?.let { Ui.arrow(c) + it.callLabel + " · força " + it.strength + " · " + it.stage.label.lowercase() } ?: "aquecendo", Ui.callColor(c))
            note("Velas fechadas preenchidas; a vela em formação é só contorno. O gráfico é o da Binance — compare com o da corretora: se as velas forem diferentes, a previsão não vale para ela.") }
        add(expiryChips())
    }

    // ---- 5. HISTÓRICO ----
    private fun history() { db(); val mine = rows.filter { it.expiry == Board.EXPIRY[h] }; val st = BinStats(mine)
        add(expiryChips(), 4)
        section("REGISTRO DESTE APARELHO · ${Assets.of(sym).label} · ${Board.EXPIRY[h]} MIN", Ui.GOLD) {
            if (mine.isEmpty()) { p("Nenhuma previsão liquidada ainda. Cada previsão é congelada quando a vela abre e gravada quando a vela de expiração fecha — nunca é alterada depois.", color = Ui.MUTED); return@section }
            kv("Previsões liquidadas", "${st.n}"); kv("Conclusões certas (todas as velas)", "${pc(st.dirAcc)} ± ${pc(st.dirSe)} (${st.dirN})", if (st.dirN < 100) Ui.MUTED else Ui.INK); kv("As que cobriam o payout", "${st.calls} · ${st.wins} certas · ${st.ties} empates")
            kv("Acerto das que cobriam o payout", if (st.decided == 0) "–" else "${pc(st.hit)} ± ${pc(st.hitSe)}", if (st.decided < 30) Ui.MUTED else Ui.INK); kv("Resultado por 1,00 arriscado nelas", num(st.perCall), if (st.perCall.isNaN() || st.decided < 30) Ui.MUTED else if (st.perCall > 0) Ui.UP else Ui.DOWN)
            kv("Brier · log loss", String.format(Ui.BR, "%.4f · %.4f", st.brier, st.logloss) + " (referência 0,2500 · 0,6931)")
            if (st.dirN < 100) note("Menos de 100 previsões decididas: os números acima ainda não dizem nada sobre o motor.") }
        if (mine.isNotEmpty()) { section("POR FORÇA · NESTE APARELHO E NO TESTE", Ui.CYAN) { val z = lab.hz[h]; for (b in btc.engine.BoardForecast.LEVELS.indices.reversed()) { val s = BinStats(mine.filter { it.conf == btc.engine.BoardForecast.LEVELS[b] }); val x = z.bands.getOrNull(b)?.takeIf { it[0] > 0 }
                kv(btc.engine.BoardForecast.STRENGTH[b], (if (s.dirN == 0) "–" else "${pc(s.dirAcc)} em ${s.dirN}") + (x?.let { " · teste ${pc(it[1] / it[0])}" } ?: ""), if (s.dirN < 30) Ui.MUTED else Ui.INK) } }
            section("ÚLTIMAS PREVISÕES", Ui.MUTED) { for (r in mine.take(40)) { val side = if (r.up >= 0.5) 1 else -1
                kv(Ui.hm(r.target) + " · " + Ui.arrow(side) + Ui.callLabel(side) + " · " + Ui.strength(r.conf).lowercase(), (if (r.outcome > 0) "verde" else if (r.outcome < 0) "vermelha" else "empate") + (if (r.outcome == 0) "" else if (side == r.outcome) " ✓" else " ✗"), if (r.outcome == 0) Ui.MUTED else if (side == r.outcome) Ui.UP else Ui.DOWN) }
                note("✓ e ✗ marcam se a conclusão acertou. Cada linha guarda a abertura, o fechamento, a fonte e o payout em uso.") } }
    }

    // ---- 6. BACKTESTING & VALIDATION LAB ----
    private fun laboratory() { val z = lab.hz[labHz]
        section("BACKTESTING & VALIDATION LAB · ${Assets.of(sym).label}", Ui.GOLD) { kv("A · treino dos 5 modelos", lab.train); kv("B · tabela de cada especialista", lab.tables); kv("C · fusão, calibração, faixas", lab.fusion); kv("D · teste (nada disto foi visto antes)", lab.test, Ui.GOLD)
            note("Walk-forward em ordem de tempo, com 60 velas descartadas entre as etapas. O pacote testado é exatamente o que este aplicativo carrega. " + lab.check + ".") }
        add(chips(Board.EXPIRY.map { "$it min" }, labHz) { labHz = it; render() })
        section("DIREÇÃO EM TODAS AS VELAS", Ui.CYAN) { for ((nm, b) in z.bench) kv(nm + (if (b[2] < 0.999) " · cobre ${pc(b[2], 0)}" else ""), pc(b[0]) + (if (b[1].isNaN()) "" else " · log loss " + String.format(Ui.BR, "%.4f", b[1])), if (nm.startsWith("Fusão")) Ui.GOLD else Ui.INK)
            kv("Erro-padrão da fusão", "± ${pc(z.se)} (${z.n} velas, ${z.ties} empates)"); kv("Brier · referência", String.format(Ui.BR, "%.4f · %.4f", z.brier, z.brierRef)); kv("Erro de calibração", String.format(Ui.BR, "%.2f pp", z.ece * 100)) }
        section("CALIBRAÇÃO", Ui.CYAN) { addView(CalibChart(context).apply { set(z.calib) }, lp(8, 170)); for (c in z.calib) kv("previu verde ${pc(c[0])}", "veio verde ${pc(c[1])} · ${c[2].toInt()} velas"); note("Na diagonal, a chance prevista é a que aconteceu. Dez faixas com o mesmo número de velas.") }
        section("ENTRADAS POR CHANCE MÍNIMA", Ui.GOLD) { for (t in z.thr) { val c = t[1] - t[3]; if (c < 30 || (Math.round(t[0] * 1000) % 10 != 0L)) continue; val w = t[2] / c; val p83 = w * 0.83 - (1 - w)
                kv("≥ ${pc(t[0], 0)} · ${t[1].toInt()} entradas · ${String.format(Ui.BR, "%.1f", t[1] / z.days)}/dia", "${pc(w)} ± ${pc(se(w, c))} · a 83%: ${num(p83)}", if (w - 2 * se(w, c) > 1 / 1.83) Ui.UP else if (p83 > 0) Ui.WARN else Ui.MUTED) }
            note("Verde = acerto acima do equilíbrio de 83% por mais de 2 erros-padrão. Amarelo = acima, mas dentro da margem de erro. Use a tela EXPIRAÇÃO para o seu payout.") }
        section("POR CONFIANÇA", Ui.CYAN) { listOf("BAIXA", "MODERADA", "ALTA", "MUITO ALTA").forEachIndexed { b, nm -> val x = z.bands[b]; val a = x[1] / maxOf(1.0, x[0]); kv(nm, "${pc(a)} ± ${pc(se(a, x[0]))} · ${x[0].toInt()} velas") } }
        section("POR HORÁRIO (UTC)", Ui.CYAN) { z.byHour.forEachIndexed { b, x -> kv("${b * 4}h–${b * 4 + 4}h · lado ${pc(x[1] / maxOf(1.0, x[0]))}", "entradas a 83%: ${pc(x[3] / maxOf(1.0, x[2]))} em ${x[2].toInt()}") } }
        section("POR REGIME", Ui.CYAN) { for ((nm, x) in z.byRegime) kv(nm + " · lado ${pc(x[1] / maxOf(1.0, x[0]))}", "entradas a 83%: ${pc(x[3] / maxOf(1.0, x[2]))} em ${x[2].toInt()}") }
        section("RANKING DOS ESPECIALISTAS NO TESTE", Ui.GOLD) { val ok = (0 until Board.N).filter { z.specN[it] >= 500 }.sortedByDescending { z.specHit[it].toDouble() / z.specN[it] }
            p("OS 10 MELHORES", 10.5f, Ui.UP, 8, true); for (k in ok.take(10)) kv(Board.specs[k].code + " " + Board.specs[k].name, pc(z.specHit[k].toDouble() / z.specN[k]) + " em ${z.specN[k]}")
            p("OS 10 PIORES", 10.5f, Ui.DOWN, 10, true); for (k in ok.takeLast(10).reversed()) kv(Board.specs[k].code + " " + Board.specs[k].name, pc(z.specHit[k].toDouble() / z.specN[k]) + " em ${z.specN[k]}")
            kv("Com menos de 500 opiniões no teste", "${Board.N - ok.size} especialistas (fora do ranking)"); note("Ranking com amostra mínima de 500 opiniões. Um especialista perto de 50% não é enfeite: a fusão dá a ele peso perto de zero.") }
        section("O QUE NÃO FOI MEDIDO", Ui.WARN) { p("A cotação da corretora (as velas são da Binance). Ativos OTC. A latência do seu aparelho e da rede. O payout variando ao longo do dia. Nada foi validado em aparelho físico.", 12f, Ui.MUTED) }
    }

    // ---- 7. SISTEMA ----
    private fun system() { db(); val v = view
        section("DADOS E FONTE", Ui.CYAN) { kv("Fonte", Assets.of(sym).source); kv("Conexão", if (Hub.running) Hub.conn[sym] ?: "conectando" else "motores desligados"); kv("Qualidade", v?.data?.label ?: "–", if (v?.data?.grade == 2) Ui.UP else Ui.WARN)
            v?.data?.problems?.forEach { p("• $it", 12f, Ui.WARN, 4) }; kv("Latência do último evento", v?.let { if (it.latencyMs < 0) "não medida" else "${it.latencyMs} ms" } ?: "–"); kv("Velas em memória", "${v?.candles?.size ?: 0}"); kv("Atualizações recebidas", "${Hub.updates[sym] ?: 0}"); kv("Último ciclo dos 100 × 4 expirações", Hub.computeMicros[sym]?.let { ms(it) } ?: "–")
            note("WebSocket da Binance com reconexão automática e relógio sincronizado com o servidor. Lacuna, OHLC inconsistente, fonte parada, relógio fora de sincronia ou latência acima de 5 s bloqueiam a previsão. Velas de fontes diferentes nunca são misturadas.") }
        section("O QUE ESTÁ ATIVO", Ui.GOLD) { val z = lab.hz[0]; val silent = (0 until Board.N).count { z.specN[it] == 0 }
            kv("Especialistas implementados", "${Board.N} (4 departamentos × 25)"); kv("Opinaram no teste de 1 min", "${Board.N - silent} de ${Board.N}"); kv("Expirações com modelos próprios", Board.EXPIRY.joinToString(", ") + " min"); kv("Ativos com laboratório próprio", "BTCUSDT e XAUUSD (via PAXG)")
            kv("Peso por desempenho recente", lab.packs.mapIndexed { q, p -> "${Board.EXPIRY[q]} min: " + (if (p.dynamic) "ligado" else "desligado") }.joinToString(" · ")); kv("Versão dos modelos", "6.0 · treino até " + lab.fusion.takeLast(10))
            p("EM TESTE (medindo, sem influência no peso treinado)", 10.5f, Ui.CYAN, 10, true); p("Memória de acertos por especialista neste aparelho e registro de todas as previsões.", 12f, Ui.MUTED, 3)
            p("DEPENDE DE SERVIÇO EXTERNO", 10.5f, Ui.CYAN, 10, true); p("Só os dados públicos da Binance. Nenhuma IA externa é chamada a cada vela; nada é enviado para fora do aparelho.", 12f, Ui.MUTED, 3)
            p("NÃO EXISTE NESTE APLICATIVO", 10.5f, Ui.CYAN, 10, true); p("Ordens automáticas, leitura de conta, credenciais, cotação da corretora, ativos OTC, martingale, re-treino no aparelho.", 12f, Ui.MUTED, 3) }
        section("MELHORIA DOS MODELOS", Ui.MUTED) { p("Nenhum modelo altera a própria metodologia em produção. A memória do aparelho mostra quem piorou; a correção é feita no laboratório, com validação temporal, e chega numa nova versão.", 12f, Ui.MUTED)
            val mem = v?.memory; if (mem != null) { val ranked = (0 until Board.N).filter { !mem[it].lower.isNaN() }; val z = lab.hz[0]; val worse = ranked.filter { z.specN[it] > 0 && mem[it].hits.toDouble() / mem[it].n < z.specHit[it].toDouble() / z.specN[it] - 0.10 }
                kv("Com amostra mínima neste aparelho", "${ranked.size} de ${Board.N}"); kv("Mais de 10 pontos abaixo do teste", if (ranked.isEmpty()) "–" else if (worse.isEmpty()) "nenhum" else worse.take(6).joinToString(", ") { Board.specs[it].code }, if (worse.isEmpty()) Ui.INK else Ui.WARN) } }
        section("LOG DE AUDITORIA", Ui.MUTED) { if (logs.isEmpty()) p("vazio", color = Ui.MUTED) else for (l in logs.take(40)) kv(Ui.clock(l.time) + " · " + (if (l.symbol.isEmpty()) "" else l.symbol + " · ") + l.kind, l.text, when (l.kind) { "COMPRA" -> Ui.UP; "VENDA" -> Ui.DOWN; "BLOQUEIO" -> Ui.WARN; else -> Ui.MUTED })
            Hub.service?.notes()?.takeIf { it.isNotEmpty() }?.let { note(it) } }
    }

    // ---- 8. AJUSTES ----
    private fun settings() {
        section("OPÇÕES BINÁRIAS", Ui.GOLD) { payoutStepper(this); stepper(this, "Expiração na tela e nos alertas", { "${Board.EXPIRY[h]} min" }, { prefs.expiry = prefs.expiry - 1 }, { prefs.expiry = prefs.expiry + 1 })
            note("O payout não muda o lado concluído; ele diz quais forças pagam. Confira o da corretora: ele muda por ativo e por horário.") }
        section("ALERTAS", Ui.CYAN) { toggle(this, "Alertar na previsão final de cada vela", { prefs.alert }) { prefs.alert = it }; stepper(this, "Força mínima do alerta", { listOf("todas", "MÉDIA +", "FORTE +", "MUITO FORTE +", "EXTREMA")[prefs.alertLevel] }, { prefs.alertLevel = prefs.alertLevel - 1 }, { prefs.alertLevel = prefs.alertLevel + 1 }); toggle(this, "Som", { prefs.sound }) { prefs.sound = it }; toggle(this, "Vibração", { prefs.vibrate }) { prefs.vibrate = it }; toggle(this, "Alertar também o ativo que não está na tela", { prefs.bothAssets }) { prefs.bothAssets = it }
            note("O alerta sai nos últimos 5 segundos da vela atual. Um toque para COMPRA, dois para VENDA.") }
        windowCard()
        section("HISTÓRICO · ${Assets.of(sym).label}", Ui.EXIT) { addView(button("APAGAR AS PREVISÕES DESTE ATIVO", Ui.EXIT, false) { store.clear("bin", sym); dbAt = 0; render() }, lp(8)); addView(button("APAGAR A MEMÓRIA DOS ESPECIALISTAS DESTE ATIVO", Ui.EXIT, false) { store.clear("mem", sym); render() }, lp(8)); note("Cada ativo tem o seu histórico. A memória apagada volta a zero na próxima vez que os motores ligarem.") }
        section("TEMA", Ui.GOLD) { for ((k, t) in Ui.themes.withIndex()) addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true; setPadding(0, dpi(8), 0, dpi(8)); setOnClickListener { if (prefs.theme != k) { prefs.theme = k; Ui.apply(k); Hub.service?.syncWindows(); intent = Intent(this@MainActivity, MainActivity::class.java).putExtra("screen", 7); recreate() } }
                for (col in listOf(t.bg, t.gold, t.accent, t.skyBottom)) addView(View(context).apply { background = GradientDrawable().apply { cornerRadius = dp(3f); setColor(Color.parseColor(col)); setStroke(1, Ui.LINE) } }, LinearLayout.LayoutParams(dpi(16), dpi(16)).apply { rightMargin = dpi(4) })
                addView(tv(t.name, 13f, Ui.INK), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { leftMargin = dpi(8) }); addView(chip(if (prefs.theme == k) "EM USO" else "USAR", if (prefs.theme == k) Ui.GOLD else Ui.DIM)) }) }
        section("SOBRE", Ui.MUTED) { kv("Oráculo Binary Intelligence", "6.1.0"); kv("Timeframe", "M1 · expirações de 1, 2, 3 e 5 min"); kv("Ordens automáticas", "não existem"); kv("Credenciais", "nenhuma: só dados públicos de mercado") }
    }
}
