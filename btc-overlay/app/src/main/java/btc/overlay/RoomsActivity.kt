package btc.overlay

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Assistant
import btc.engine.Assistants
import btc.engine.MachineEffect
import btc.engine.Machines
import btc.engine.MindState
import btc.engine.MindStats
import btc.engine.MindsView
import btc.engine.RoomCtx
import btc.engine.TraderMinds
import btc.engine.RoomContext
import btc.engine.RoomStats
import btc.engine.Rooms
import btc.engine.RoomsDesk
import btc.engine.SuperAudit
import btc.engine.SuperRoomStats
import btc.engine.SuperRooms
import btc.engine.SuperView
import btc.engine.TraderMemory
import btc.engine.TraderPair
import btc.engine.Verdict
import btc.overlay.ui.HudView
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import java.util.Locale

/**
 * Avatar of a trader or of its assistant reviewer: a drawn disc in the colour of the style family with a short code inside, ringed in the
 * colour of the current vote. Drawn here; no image asset and no face of anybody.
 */
class PairAvatar(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Theme.BOLD; fontFeatureSettings = Theme.TNUM }
    private var label = ""; private var fill = Theme.STROKE; private var ring = Theme.STROKE
    /** [label] is the text inside the disc (a trader code such as "I-03"); [color] the disc, normally [familyColor]. */
    fun set(label: String, color: Int) { this.label = label; fill = color; invalidate() }
    /** Colour of the ring: the side of the current vote, or a neutral line. */
    fun ring(color: Int) { if (color != ring) { ring = color; invalidate() } }
    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) / 2f; val cx = width / 2f; val cy = height / 2f; val sw = r * 0.11f
        p.style = Paint.Style.FILL; p.color = fill; c.drawCircle(cx, cy, r - sw, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.color = ring; c.drawCircle(cx, cy, r - sw / 2, p)
        t.textSize = r * 0.56f; c.drawText(label, cx, cy - (t.descent() + t.ascent()) / 2, t)
    }
    companion object {
        /** One hue per style family (ten per room, shifted a little from room to room), dark enough for the white code; [soft] = the paler tone used for the assistant. */
        fun familyColor(room: Int, family: Int, soft: Boolean = false) = Color.HSVToColor(floatArrayOf((family * 36f + room * 12f) % 360f, if (soft) 0.35f else 0.62f, if (soft) 0.42f else 0.52f))
    }
}

/**
 * SALAS DE OPERAÇÃO and, with the Super Salas on, the SUPER SALA of the selected room: the three rooms, their fifty traders each, every rule
 * and every live vote; beside each trader its assistant reviewer, the weighted report of the room, the audit and what the lab measured.
 * Everything Super Salas shows is information and review: the lab could not show it to be a better signal.
 */
class RoomsActivity : Activity() {
    private fun br(x: Double) = String.format(Locale("pt", "BR"), "%+.2f", x).replace("-", "−").replace("+", "+US$ ").replace("−", "−US$ ")
    private val h = Handler(Looper.getMainLooper()); private val br = Locale("pt", "BR")
    private lateinit var status: TextView; private lateinit var roomHead: TextView; private lateinit var list: LinearLayout
    private val voteViews = ArrayList<TextView>(); private var room = 0; private lateinit var hud: HudView
    // ---- Super Salas: rows are built once per room; their texts change only when the published reading changes ----
    private lateinit var prefs: Prefs; private var superOn = false
    private val assistants: List<Assistant>? by lazy { runCatching { Assistants.all }.getOrNull() }
    private lateinit var superHead: TextView; private lateinit var auditTv: TextView
    private val revViews = ArrayList<TextView>(); private val avatars = ArrayList<PairAvatar>(); private val relText = arrayOfNulls<String>(Rooms.SIZE)
    private var shownView: SuperView? = null; private var shownLate = false; private var shownCtx = -1; private var shownFindings: Any? = null; private var shownReadings = -1; private var superState = -1
    /** Refills the open trader × assistant dialog; null while none is open. The only place a pair's review text is asked for. */
    private var dialogFill: ((SuperLive?) -> Unit)? = null
    // ---- trader minds (information only): two lines per row, rewritten only when the published reading (or its lateness) changes ----
    private lateinit var mindsHead: TextView; private val mindLines = ArrayList<TextView>(); private val thoughtViews = ArrayList<TextView>()
    private var shownMinds: MindsView? = null; private var shownMindsLate = false; private var mindsState = -1
    // ---- the ten analytical machines: one row each (hint and name, then the machine's own line), rewritten with the minds ----
    private lateinit var machinesHead: TextView; private val machineNames = ArrayList<TextView>(); private val machineLines = ArrayList<TextView>()
    private fun n1(x: Double) = String.format(br, "%.1f", x).replace("-", "−"); private fun n2(x: Double) = String.format(br, "%.2f", x).replace("-", "−")
    private fun sideWord(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
    private fun TextView.put(s: CharSequence) { if (!TextUtils.equals(text, s)) text = s }
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this); superOn = prefs.superRooms && prefs.symbol == "BTCUSDT" && assistants != null
        superHead = text("", 12.5f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; auditTv = text("", 12.5f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        mindsHead = text("", 12.5f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f); fontFeatureSettings = Theme.TNUM }
        status = text("", 14f, Theme.TEXT, Theme.MEDIUM).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        roomHead = text("", 13f, Theme.TEXT, Theme.MEDIUM); list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Salas de operação", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("Três salas com 50 traders cada. Cada trader é um agente com uma regra fixa e parâmetros próprios; o voto dele é calculado dos candles reais do momento. São agentes de regras, não pessoas: nenhum nome ou opinião de trader real é usado. Quando a regra não tem dados, o trader se abstém.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
            hud = HudView(this@RoomsActivity)
            addView(card().apply {
                addView(text("Agora (${prefs.symbol})", 15f, Theme.TEXT, Theme.MEDIUM)); addView(hud, lp(top = 6)); addView(status, lp(top = 8))
                addView(button(if (prefs.roomsVisible) "Esconder a faixa flutuante das salas" else "Mostrar a faixa flutuante das salas", Theme.ACCENT, Theme.ACCENT, false) {
                    prefs.roomsVisible = !prefs.roomsVisible
                    if (LiveState.running) startService(Intent(this@RoomsActivity, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)); recreate() }, lp(top = 12, h = 44))
            }, lp(top = 14))
            addView(card(stroke = android.graphics.Color.parseColor("#78350F"), fill = android.graphics.Color.parseColor("#1C1408")).apply {
                addView(text("O que o laboratório mediu", 15f, android.graphics.Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(folded(text("BTCUSDT M1 real, teste fora da amostra (fev–dez 2026), custo de US$ 6,40 por operação a 1 BTC: os alertas das salas acertaram " + Math.round(RoomStats.deskWin * 100) + "% depois do custo e tiveram em média " + br(RoomStats.deskGross - RoomStats.cost) + " por operação com alvo de 2 ATR, stop de 1 ATR e sem fechar na virada das salas (US$ 5,16 na primeira versão; cerca de 4 centavos no lote 0,01). Antes do custo o resultado médio foi de " + br(RoomStats.deskGross) + ": existe um pequeno sinal, menor que o spread, e ele depende de sair exatamente no stop. Saindo no fechamento do candle que tocou o stop, o resultado antes do custo cai para " + br(RoomStats.deskGrossStopClose) + "; contando só os casos em que esse fechamento é pior, para " + br(RoomStats.deskGrossStopWorse) + ". São cenários, não limites: a saída real pode ser pior. Por hora do dia o bruto ficou entre " + br(RoomStats.hourLow) + " e " + br(RoomStats.hourHigh) + "; nenhuma hora paga US$ 6,40. Seguindo todos os alertas, " + Math.round(RoomStats.lossDays * 100) + "% dos dias do teste fecharam no prejuízo; em mercado parado o alvo fica menor que o custo e toda operação perde. Com o seu custo de US$ " + String.format(java.util.Locale("pt", "BR"), "%.2f", Prefs(this@RoomsActivity).costBtc) + " (Configurações › Avisos), o resultado médio com stop exato seria " + br(RoomStats.deskGross - Prefs(this@RoomsActivity).costBtc) + " por operação. A duração de cada alerta (1, 2 ou 5 minutos) é a que foi menos ruim no histórico daquela combinação de salas. A leitura do candle em formação não foi medida. As salas informam; não garantem resultado.", 13f, Theme.TEXT, Theme.REGULAR)), lp(top = 6))
            }, lp(top = 14))
            if (superOn) {
                addView(card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
                    addView(text("O que o laboratório mediu: Super Salas", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
                    addView(folded(text(superLabText(), 13f, Theme.TEXT, Theme.REGULAR)), lp(top = 6))
                }, lp(top = 14))
                addView(card().apply { addView(text("Auditoria das contagens das Super Salas", 15f, Theme.TEXT, Theme.MEDIUM)); addView(auditTv, lp(top = 6)) }, lp(top = 14))
            } else addView(text(if (!prefs.superRooms) "Super Salas desligadas em Configurações: abaixo, as salas atuais, sem assistentes revisores." else if (prefs.symbol != "BTCUSDT") "Super Salas: não medido para ${prefs.symbol}. Só há histórico de BTCUSDT; abaixo, as salas atuais, sem assistentes revisores."
                else "Super Salas indisponíveis: a tabela dos assistentes revisores não pôde ser lida. Abaixo, as salas atuais.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 14))
            addView(card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
                addView(text("O que o laboratório mediu: mentes dos traders", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(folded(text(mindsLabText(), 13f, Theme.TEXT, Theme.REGULAR)), lp(top = 6))
            }, lp(top = 14))
            addView(card().apply {
                addView(text("MÁQUINAS ANALÍTICAS · 10 instrumentos de medição (não são inteligência artificial)", 13f, Theme.TEXT, Theme.MEDIUM))
                machinesHead = text("", 11.5f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(2).toFloat(), 1f) }; addView(machinesHead, lp(top = 6))
                for (m in 0 until Machines.COUNT) {
                    val nm = text("• ${Machines.NAMES[m]}", 12.5f, Theme.TEXT, Theme.MEDIUM); val ln = text(Machines.WHAT[m], 11.5f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM; setLineSpacing(dpi(1).toFloat(), 1f) }
                    machineNames += nm; machineLines += ln; addView(nm, lp(top = if (m == 0) 10 else 8)); addView(ln, lp(top = 1)) }
            }, lp(top = 14))
            addView(card().apply {
                addView(text(if (superOn) "Super Sala: traders e assistentes revisores" else "Traders", 15f, Theme.TEXT, Theme.MEDIUM))
                addView(segmented(Rooms.names.map { "Sala $it" }, 0) { room = it; build() }, lp(top = 10))
                addView(roomHead, lp(top = 10))
                if (superOn) { addView(superHead, lp(top = 10)); addView(text("Toque em um par para ver o trader e o assistente lado a lado.", 11.5f, Theme.MUTED, Theme.REGULAR), lp(top = 8)) }
                addView(text("Depois de cada regra: em quantos % das chamadas dela houve lucro depois do custo, e de quantas chamadas (segurando 2 min, período de teste).", 11.5f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
                addView(mindsHead, lp(top = 10))
                addView(text("Em cada trader, a mente dele: estado, lado, convicção contra o limite do próprio trader, o que ela faz e o que ela diria. Toque na frase para ler inteira e ver as máquinas que ele consultou.", 11.5f, Theme.MUTED, Theme.REGULAR), lp(top = 8))
                addView(list, lp(top = 6))
            }, lp(top = 14))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
        build()
    }

    /** A long explanation shows its first lines (the measured result comes first in them) and opens whole on a tap. */
    private fun folded(tv: TextView) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
        tv.maxLines = 6; tv.ellipsize = android.text.TextUtils.TruncateAt.END; addView(tv)
        val more = text("Ler tudo ▾", 12.5f, Theme.ACCENT, Theme.BOLD).apply { setPadding(0, dpi(8), 0, dpi(2)) }
        addView(more); isClickable = true
        setOnClickListener { val open = tv.maxLines > 6; tv.maxLines = if (open) 6 else Int.MAX_VALUE; more.text = if (open) "Ler tudo ▾" else "Mostrar menos ▴" } }

    private fun build() {
        list.removeAllViews(); voteViews.clear(); revViews.clear(); avatars.clear(); shownView = null; shownCtx = -1; superState = -1; mindLines.clear(); thoughtViews.clear(); shownMinds = null; mindsState = -1
        for (t in Rooms.traders.filter { it.room == room }) {
            val st = RoomStats.traders[t.id]
            val measured = if (st == null) "sem medição" else String.format(br, "%.1f%% de %,d chamadas", st.second * 100, st.first)
            val a = if (superOn) assistants?.getOrNull(t.id - 1) else null
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(9), 0, dpi(9))
                if (a != null) { val av = PairAvatar(context).apply { set(t.code, PairAvatar.familyColor(t.room, ((t.id - 1) % Rooms.SIZE) / SuperRooms.VARIANTS)) }; avatars += av
                    addView(av, LinearLayout.LayoutParams(dpi(36), dpi(36)).apply { marginEnd = dpi(10); gravity = Gravity.TOP }) }
                // a row reads top-down: who and the vote on one line, the rule under it over the whole width, then the measured share and the reviewer
                val v = text("–", 12f, Theme.MUTED, Theme.BOLD).apply { gravity = Gravity.END; maxLines = 1 }
                voteViews += v
                addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL
                    addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
                        addView(text("${t.code} · ${t.style}", 13f, Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8) }) })
                    addView(text(t.rule, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 2))
                    addView(text(measured, 11.5f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM }, lp(top = 2))
                    if (a != null) { val rv = text("Assistente revisor: ${a.specialty}", 11.5f, Theme.MUTED, Theme.MEDIUM); revViews += rv; addView(rv, lp(top = 3)) }
                    val ml = text("Mente: aguardando candles", 11.5f, Theme.MUTED, Theme.MEDIUM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; fontFeatureSettings = Theme.TNUM }; mindLines += ml; addView(ml, lp(top = 3))
                    // the thought is one line until it is tapped; the tap belongs to the sentence, not to the row
                    val th = text("", 11.5f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; visibility = View.GONE; setPadding(0, dpi(2), 0, dpi(2)); setOnClickListener { maxLines = if (maxLines == 1) Int.MAX_VALUE else 1 } }
                    thoughtViews += th; addView(th, lp(top = 0))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (a != null) { isClickable = true; foreground = getDrawable(android.R.drawable.list_selector_background); setOnClickListener { openPair(t.id - 1) } }
            })
        }
        refresh()
    }

    private fun refresh() {
        refreshMinds(); if (superOn) refreshSuper()
        val live = LiveState.rooms[prefs.symbol]; val v = live?.view?.takeIf { System.currentTimeMillis() - it.time < 15_000 }
        if (v == null) { status.text = if (live?.op != null) (if (live.op.dir > 0) "COMPRA" else "VENDA") + " · DADOS ATRASADOS · gerencie pela corretora" else if (LiveState.running) "Aguardando dados: as salas precisam de 140 candles de M1." else "A central está parada. Inicie a central para ver as salas ao vivo."
            roomHead.text = Rooms.focus[room]; voteViews.forEach { it.text = "–"; it.setTextColor(Theme.MUTED) }; avatars.forEach { it.ring(Theme.STROKE) }; hud.set(0, 0, 0, "AGUARDANDO", ""); return }
        val op = live.op
        (live.team ?: v.team()).let { hud.set(it.dir, it.buy, it.sell, it.label, "${it.buy} × ${it.sell}") }
        val line = if (op != null) (if (op.dir > 0) "COMPRA" else "VENDA") + " — " + RoomsDesk.label(op.minutes) + " · faltam " + ((op.end - System.currentTimeMillis()) / 1000).coerceAtLeast(0) + " s"
            else if (v.dir == 0) "AGUARDE: salas sem lado definido" else (if (v.plan == null) "SEM INSTRUÇÃO: combinação sem histórico medido" else "SEM ENTRADA NOVA: salas seguem em " + (if (v.dir > 0) "COMPRA" else "VENDA"))
        status.text = line + "\n" + v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda, ${it.neutral} neutros, ${50 - it.buy - it.sell - it.neutral} sem dados" } +
            (live.last?.let { "\nÚltimo alerta: ${it.text} (${it.why})" + (if (LiveState.superRooms[Prefs(this).symbol]?.alerts == true) " · lado pelo consenso ponderado; as contagens são votos brutos" else "") } ?: "")
        val r = v.rooms[room]; roomHead.text = "Sala ${r.name}: ${r.focus}"
        r.votes.forEachIndexed { k, t -> val tv = voteViews.getOrNull(k) ?: return@forEachIndexed
            tv.put(if (!t.available) "SEM DADOS" else if (t.dir > 0) "▲ COMPRA" else if (t.dir < 0) "▼ VENDA" else "· NEUTRO")
            tv.setTextColor(if (!t.available) Theme.MUTED else if (t.dir > 0) Theme.BUY else if (t.dir < 0) Theme.SELL else Theme.TEXT)
            avatars.getOrNull(k)?.ring(if (!t.available || t.dir == 0) Theme.STROKE else if (t.dir > 0) Theme.BUY else Theme.SELL) }
    }

    // ---------------------------------------------------------------------------------------------
    // Trader minds: information only
    // ---------------------------------------------------------------------------------------------

    /** The measured facts of the minds lab, every number from the generated [MindStats] (`docs/minds-lab.md` has the full tables). What the generated file does not carry is said without a number. */
    private fun mindsLabText(): String { val st = MindStats
        fun mon(d: String) = d.substring(5, 7) + "/" + d.substring(0, 4)
        fun sg(x: Double) = String.format(br, "%+.2f", x).replace("-", "−")
        val fewer = st.mindsTestPerDay < st.baseTestPerDay; val lessLoss = st.mindsTestNet > st.baseTestNet
        // the measured result first: it is what stays visible while the card is folded
        val head = "Resultado no teste, depois do custo: salas atuais ${n2(st.baseTestNet)} por operação, ${n1(st.baseTestPerDay)} operações por dia; mentes ${n2(st.mindsTestNet)} por operação, ${n1(st.mindsTestPerDay)} por dia. " +
            (if (fewer && lessLoss && !st.paysCost) "As mentes operaram menos e perderam menos que as salas, mas nada paga o custo: perdem menos, não ganham. " else if (!st.paysCost) "Nada paga o custo. " else "") +
            (if (st.mindsDriveAlerts) "" else "As mentes aparecem só como informação: não comandam alertas.") + "\n\n"
        return head + "Cada um dos 150 traders ganhou uma mente: uma sequência fixa de estados (" + MindState.values().joinToString(", ") { it.label } + ") com tese, convicção, gatilho, invalidação e pausa, calculada dos mesmos candles de M1. " +
            "São agentes de regras, não pessoas: as frases de cada mente são montadas dos números da própria leitura e da regra publicada do trader.\n\n" +
            "Cada trader consulta as máquinas analíticas do seu estilo. São dez instrumentos de medição (contas fixas sobre os mesmos candles), não inteligência artificial. " +
            "No teste, as mentes sem as máquinas tiveram ${n2(st.plainTestNet)} por operação depois do custo (${n1(st.plainTestPerDay)} por dia) e as mentes com as máquinas ${n2(st.machinesTestNet)} (${n1(st.machinesTestPerDay)} por dia): " +
            "diferença de ${sg(st.machinesDiff)} por operação, com erro-padrão de ${n2(st.machinesDiffSe)}; com o stop preenchido no fechamento do candle, ${sg(st.machinesDiffClose)} com erro-padrão de ${n2(st.machinesDiffCloseSe)}. " +
            (if (st.machinesInConviction) "A regra do laboratório era manter as máquinas dentro da convicção se elas não piorassem o resultado por mais de um erro-padrão: ficaram. Isso não mostra que elas deixam o aplicativo mais certeiro; com e sem elas o resultado depois do custo é negativo."
            else "A regra do laboratório era manter as máquinas dentro da convicção só se elas não piorassem o resultado por mais de um erro-padrão: pioraram. Por isso as máquinas aparecem como leituras e não entram na convicção de nenhum trader.") + "\n\n" +
            "BTCUSDT M1 real, simulação em histórico, não operação real. Tudo que foi ajustado saiu do período de escolha (${mon(st.selFrom)} a ${mon(st.selTo)}); o teste vai de ${mon(st.testFrom)} a ${mon(st.testTo)}. Custo de US$ ${n2(st.cost)} por operação a 1 BTC. " +
            "Mentes no teste: ${n2(st.mindsTestNet)} por operação depois do custo (${n2(st.mindsTestGross)} antes), ${Math.round(st.mindsTestWin * 100)}% das operações com ganho depois do custo. " +
            "Diferença para as salas atuais: ${sg(st.testDiff)} por operação, com erro-padrão de ${n2(st.testDiffSe)}. Em ${st.walkForwardFolds} trechos seguidos, as mentes ficaram acima das salas em ${st.walkForwardBetter}. " +
            "Com o stop preenchido no fechamento do candle que o tocou, a diferença para as salas é de ${sg(st.testDiffClose)} com erro-padrão de ${n2(st.testDiffCloseSe)}" + (if (st.testDiffClose > 2 * st.testDiffCloseSe) "." else ": dentro do ruído. A vantagem depende de sair exatamente no nível do stop.") + "\n\n" +
            (if (!st.mindsDriveAlerts) "O período de teste já foi medido ${st.testRuns} vezes, com mudanças entre uma medição e outra. " + (if (st.ruleMetOnThisRun) "Nesta medição a regra de decisão valeu, mas uma" else "Uma") + " medição repetida nos mesmos dados não basta para ligar as mentes aos alertas; por isso elas são mostradas como informação e os alertas continuam vindo das salas.\n\n"
            else "O laboratório gravou a chave das mentes como ligada, mas esta versão do aplicativo não liga as mentes aos alertas: eles continuam vindo das salas.\n\n") +
            "Não medido: XAUUSD (no ouro as mentes rodam com um modelo neutro, sem nada calibrado, e as máquinas não entram na convicção), o candle em formação (marcado aqui como leitura antecipada), um custo diferente de US$ ${n2(st.cost)}, " +
            "o tempo de avaliação no celular (no computador do laboratório: ${st.benchMeanMicros} µs em média por candle, dos quais ${n1(st.machinesMeanMicros)} µs das dez máquinas) e qualquer execução real. Não garantem resultado." }

    /** "31 observando", "4 prontos": the engine's own label of the state, in the plural where the word has one. */
    private fun stateCount(s: MindState, n: Int) = "$n " + (if (n != 1 && s.label.endsWith("o") && !s.label.endsWith("ndo")) s.label + "s" else s.label)

    /** Once a second. The header and the 50 pairs of lines are rewritten only when the published reading (or its lateness) changed: 50 thoughts are built then, on this thread, never in the service. */
    private fun refreshMinds() {
        val m = LiveState.minds[prefs.symbol]; val now = System.currentTimeMillis(); val title = "MENTES DOS TRADERS · informação, não comandam alertas"
        if (m == null) {
            if (mindsState != 0) { mindsState = 0; shownMinds = null
                mindsHead.put(title + "\n" + (if (LiveState.running) "Aguardando candles: as mentes precisam de ${RoomCtx.MIN_BARS} candles de M1 seguidos." else "A central está parada. Inicie a central para ver as mentes ao vivo."))
                mindLines.forEach { it.put("Mente: aguardando candles"); it.setTextColor(Theme.MUTED) }; thoughtViews.forEach { it.put(""); it.visibility = View.GONE }
                machinesHead.put(if (LiveState.running) "Aguardando candles: as máquinas precisam de ${RoomCtx.MIN_BARS} candles de M1 seguidos. Abaixo, o que cada uma mede." else "A central está parada. Abaixo, o que cada máquina mede.")
                for (k in 0 until Machines.COUNT) { machineNames[k].put("• ${Machines.NAMES[k]}"); machineNames[k].setTextColor(Theme.MUTED); machineLines[k].put(Machines.WHAT[k]) } }
            return }
        mindsState = 1; val late = m.stale || now - m.at > 15_000; val v = m.view
        if (v === shownMinds && late == shownMindsLate) return
        shownMinds = v; shownMindsLate = late; val r = v.rooms[room]
        fun hm(t: Long, f: String) = java.text.SimpleDateFormat(f, Locale.US).format(java.util.Date(t))
        mindsHead.put(title + "\n" + (if (late) "DADOS ATRASADOS: esta é a leitura das ${hm(m.at, "HH:mm:ss")}, não o mercado agora.\n" else "") +
            (if (v.warmedUp) "" else "Aquecendo: ${v.warm} de ${TraderMinds.REPLAY_BARS} candles vividos desde a última partida das mentes.\n") +
            "${r.name}: " + MindState.values().filter { it == MindState.WATCHING || r.states[it.ordinal] > 0 }.joinToString(" · ") { stateCount(it, r.states[it.ordinal]) } + "\n" +
            "Na ideia e votando: ${r.buy} compra · ${r.sell} venda · fora da contagem: ${r.noVote}\n" +
            v.perception.summary + "\n" + "Contexto: ${v.contextLabel} · " + (if (v.closed) "candle fechado das ${hm(v.time, "HH:mm")}" else "candle em formação: leitura antecipada, não medida no laboratório") +
            (if (m.measured) "" else "\n${prefs.symbol}: não medido. Aqui as mentes rodam com um modelo neutro, sem nada calibrado em histórico."))
        // the ten machines: the arrow is the machine's own side hint, the line its own numbers
        machinesHead.put((if (late) "DADOS ATRASADOS: leituras das ${hm(m.at, "HH:mm:ss")}. " else if (v.closed) "Candle fechado das ${hm(v.time, "HH:mm")}. " else "Candle em formação: leitura antecipada. ") +
            "Calculadas dos mesmos candles de M1; ▲ ▼ é o lado que a própria conta aponta, • é sem lado. " +
            (if (!m.measured) "${prefs.symbol}: não medido. As máquinas calculam sobre os candles dele, mas Relógio e Memória de contexto não têm tabela medida e nada delas entra na convicção."
            else if (v.model.machineEvidence) "Entram na convicção dos traders que as consultam e podem vetar uma entrada; o laboratório não mostrou que isso paga o custo." else "Aparecem como leituras: não entram na convicção de nenhum trader."))
        for (q in v.machines.all) { val nm = machineNames[q.index]; nm.put("${q.hint} ${q.name}"); nm.setTextColor(if (late || !q.available) Theme.MUTED else if (q.dir > 0) Theme.BUY else if (q.dir < 0) Theme.SELL else Theme.TEXT)
            machineLines[q.index].put(q.summary) }
        for (i in 0 until Rooms.SIZE) { val k = room * Rooms.SIZE + i; val tv = mindLines.getOrNull(i) ?: break; val st = v.state(k); val sd = if (st == MindState.WATCHING) 0 else v.side(k); val cv = if (st == MindState.WATCHING) Double.NaN else v.conviction(k)
            tv.put("Mente: ${st.label}" + (if (sd > 0) " · compra" else if (sd < 0) " · venda" else "") + (if (cv.isNaN()) "" else " · convicção ${n2(cv)} de ${n2(v.theta(k))}") + (if (v.available(k)) "" else " · não vota"))
            tv.setTextColor(if (late) Theme.MUTED else when (st) { MindState.READY, MindState.IN_IDEA -> Theme.TEXT; MindState.INVALIDATED -> Theme.EXIT; else -> Theme.MUTED })
            thoughtViews.getOrNull(i)?.let { it.put("Faz: ${v.action(k)} · ${v.thought(k)}\nConsultou: " + v.consulted(k).joinToString(" · ") { n -> n.text + (if (n.effect == MachineEffect.FAVOR) " (a favor)" else if (n.effect == MachineEffect.AGAINST) " (contra)" else "") }); if (it.visibility != View.VISIBLE) it.visibility = View.VISIBLE } }
    }

    // ---------------------------------------------------------------------------------------------
    // Super Salas
    // ---------------------------------------------------------------------------------------------

    /** The measured facts of the Super Salas lab, built from the generated constants (`docs/super-rooms-lab.md` has the full tables). */
    private fun superLabText(): String { val st = SuperRoomStats
        val filterTestNet = st.filterTestNet; fun mon(d: String) = d.substring(5, 7) + "/" + d.substring(0, 4)          // "2026-02-25" -> "02/2026"
        // the measured result first: it is what stays visible while the card is folded
        val head = "Resultado no teste, depois do custo: salas atuais ${n2(st.baseTestNet)} por operação; Super Salas em uso ${n2(st.useTestNet)}. " + (if (st.paysCost) "" else "Nenhuma versão paga o custo. ") + (if (st.beatsBaselineClearly) "" else "A diferença fica dentro do ruído.") + "\n\n"
        return head + "Cada um dos 150 traders ganhou um assistente revisor: uma lista fixa de conferências aritméticas sobre os mesmos candles, escolhida para olhar o que a regra do trader não olha, com uma memória de contagens por contexto de mercado. " +
            "Nada aprende no aparelho: pesos e memória de referência foram gerados no laboratório e não mudam.\n\n" +
            "BTCUSDT M1 real. Tudo que foi ajustado saiu do período de escolha (${mon(st.selFrom)} a ${mon(st.selTo)}); o teste (${mon(st.testFrom)} a ${mon(st.testTo)}) não entrou em nenhum ajuste. Custo de US$ ${n2(st.cost)} por operação a 1 BTC. " +
            "Salas atuais no teste: ${n2(st.baseTestNet)} por operação depois do custo, ${n1(st.baseTestPerDay)} operações por dia. " +
            "Super Salas, versão em uso (${st.useName}: " + (if (st.use.weights && !st.use.filter && !st.use.decor) "só os pesos por família e contexto" else "filtro ${if (st.use.filter) "ligado" else "desligado"}, descorrelação ${if (st.use.decor) "ligada" else "desligada"}, pesos ${if (st.use.weights) "ligados" else "desligados"}") +
            "): ${n2(st.useTestNet)} por operação depois do custo (${n2(st.useTestGross)} antes), ${n1(st.useTestPerDay)} operações por dia, ${Math.round(st.useTestWin * 100)}% com ganho depois do custo. " +
            (if (st.beatsBaselineClearly) "A diferença passa de dois erros-padrão." else "A diferença de ${n2(st.useTestNet - st.baseTestNet)} por operação fica dentro do ruído: não dá para separar do acaso.") + " " +
            (if (st.paysCost) "Alguma versão ficou acima de zero no teste; isso não garante resultado." else "Nenhuma versão paga o custo: todas perdem depois dele.") + " " +
            "O filtro dos assistentes sozinho foi pior fora da amostra (${n2(filterTestNet)} contra ${n2(st.baseTestNet)})" + (if (st.use.filter) "." else ": por isso um voto com ressalva do assistente continua contando, e a revisão é mostrada como informação.") + " " +
            "Em ${st.walkForwardFolds} trechos seguidos, a versão em uso ficou acima das salas atuais em ${st.walkForwardBetter} e acima de zero em ${st.walkForwardPositive}.\n\n" +
            "Não medido: o candle em formação (marcado aqui como leitura antecipada), XAUUSD e qualquer outro ativo, e o tempo de avaliação no celular (no computador do laboratório: ${st.benchMeanMicros} µs em média; o tempo que aparece na auditoria é o medido neste aparelho). " +
            "As Super Salas são informação e revisão, não um sinal melhor que o das salas atuais. Não garantem resultado." }

    private fun verdictWord(p: TraderPair) = if (!p.available) "sem dados para a regra" else when (p.verdict) { Verdict.AGREE -> "CONCORDA"; Verdict.DISAGREE -> "DISCORDA"; Verdict.LATE -> "ATRASADO"; Verdict.NO_VOTE -> "sem voto para revisar" }
    private fun verdictColor(p: TraderPair) = if (!p.available) Theme.MUTED else when (p.verdict) { Verdict.AGREE -> Theme.TEXT; Verdict.DISAGREE -> Theme.REVERSAL; Verdict.LATE -> Theme.EXIT; Verdict.NO_VOTE -> Theme.MUTED }

    /** The trader's measured record in one context, from the generated reference memory (selection period, holding 2 candles): share of calls in profit after cost, with n. */
    private fun reliability(m: TraderMemory, trader: Int, ctx: Int): String { val k = trader * RoomContext.COUNT + ctx; val n = m.prior.calls[k]
        return if (n == 0) "neste contexto: sem chamadas medidas" else if (n < TraderMemory.MIN_CELL) "neste contexto: só $n chamadas medidas, sem conclusão"
            else String.format(br, "neste contexto: %.0f%% de %,d chamadas com ganho após o custo (escolha)", 100.0 * m.prior.wins[k] / n, n) }

    /** Once a second. The header, the 50 reviewer lines and the audit are rewritten only when the published reading (or its lateness) changed; no review text is built here. */
    private fun refreshSuper() {
        val s = LiveState.superRooms[prefs.symbol]; val now = System.currentTimeMillis()
        if (s == null) {
            if (superState != 0) { superState = 0; shownView = null; shownCtx = -1; shownFindings = null
                superHead.put(if (LiveState.superOff) "Super Salas desligadas por erro nesta sessão; abaixo, as salas atuais." else if (LiveState.running) "Super Sala: aguardando a primeira leitura (${SuperRooms.CANDLES} candles de M1)." else "Super Sala: a central está parada. Inicie a central para ver os assistentes revisores ao vivo.")
                auditTv.put("Sem leitura das Super Salas nesta sessão: nada foi auditado ainda.")
                assistants?.let { all -> revViews.forEachIndexed { k, tv -> tv.put("Assistente revisor: ${all[room * Rooms.SIZE + k].specialty}"); tv.setTextColor(Theme.MUTED) } }; dialogFill?.invoke(null) }
            return }
        superState = 1
        val late = s.stale || now - s.at > 15_000; val v = s.view
        if (v !== shownView || late != shownLate) {
            shownView = v; shownLate = late; val r = v.rooms[room]; val c = v.context
            val fb = r.families.filter { it.dir > 0 }; val fs = r.families.filter { it.dir < 0 }
            val unit = if (v.config.decor) "famílias ponderadas" else if (v.config.weights) "votos ponderados pelo peso da família neste contexto" else "votos, um por trader"
            superHead.put((if (late) "DADOS ATRASADOS: esta é a leitura das " + java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date(s.at)) + ", não o mercado agora.\n" else "") +
                "Sala ${r.name}, consenso ponderado (informação, não é sinal): ${r.label}\n" +
                "compra ${n1(r.buy)} · venda ${n1(r.sell)} · neutro ${n1(r.neutral)} ($unit)\n" +
                "Famílias em compra (${fb.size}): ${fb.joinToString(", ") { it.style }.ifEmpty { "nenhuma" }}\n" +
                "Famílias em venda (${fs.size}): ${fs.joinToString(", ") { it.style }.ifEmpty { "nenhuma" }}\n" +
                "Sem lado: ${r.families.size - fb.size - fs.size} de ${r.families.size} famílias\n" +
                "Contexto: ${c.label} · ATR de ${String.format(br, "%.3f", c.atrPct)}% do preço · eficiência de ${RoomContext.ER_BARS} candles ${n2(c.er)}\n" +
                "As três salas juntas: ${v.label}" + (if (v.dir == 0) "" else if (!v.closed) " · ANTECIPADO: candle ainda em formação (leitura não medida no laboratório), ${v.familiesOnSide} famílias do lado"
                    else if (v.early) " · ANTECIPADO: só ${v.familiesOnSide} famílias do lado (menos de ${SuperRooms.EARLY_FAMILIES})" else " · candle fechado, ${v.familiesOnSide} famílias do lado") + "\n" +
                "O que invalida a sala: ${r.invalidation}\n" + "O que invalida o conjunto: ${v.invalidation}")
            if (c.index != shownCtx) { shownCtx = c.index; for (k in 0 until Rooms.SIZE) relText[k] = reliability(s.memory, room * Rooms.SIZE + k, c.index) }
            r.pairs.forEachIndexed { k, p -> val tv = revViews.getOrNull(k) ?: return@forEachIndexed
                tv.put("Assistente ${p.assistant.specialty}: ${verdictWord(p)} · peso ${n2(p.weight)} · ${relText[k]}"); tv.setTextColor(verdictColor(p)) }
            dialogFill?.invoke(s)
        }
        if (s.findings !== shownFindings || s.readings != shownReadings) { shownFindings = s.findings; shownReadings = s.readings
            val bad = s.findings.filter { it.code != "TEMPO" && it.value > 0.0 }
            auditTv.put((if (bad.isEmpty()) "Nenhum problema encontrado nesta sessão." else "${bad.size} ponto(s) de atenção nesta sessão: " + bad.joinToString(", ") { it.code.lowercase().replace('_', ' ') } + ".") +
                " Conferido sobre ${s.readings} leitura(s) de candle fechado desta sessão (a auditoria guarda as últimas ${SuperAudit.WINDOW}): famílias que votam igual em mais de ${Math.round(SuperAudit.SAME_SHARE * 100)}% das leituras, " +
                "assistentes que concordam com o seu trader em mais de ${Math.round(SuperAudit.SAME_SHARE * 100)}% dos votos (essas duas contas só acusam algo a partir de ${SuperAudit.MIN_CASES} casos), " +
                "traders abaixo do medido no laboratório (a partir de ${SuperAudit.MIN_LIVE} chamadas neste aparelho), atraso dos dados e tempo da avaliação.\n" +
                s.findings.joinToString("\n") { "• " + it.text } + "\nA auditoria só conta e mostra: não muda voto, peso nem alerta.") }
    }

    /** One speech bubble of the dialogue: the trader speaks from the left, the assistant reviewer from the right. [tag] is the small label above the text. */
    private fun bubble(tag: String, body: String, right: Boolean, tagColor: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        val b = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(10), dpi(8), dpi(10), dpi(9))
            background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(if (right) Color.parseColor("#1C1408") else Theme.CARD); setStroke(dpi(1), if (right) Color.parseColor("#78350F") else Theme.STROKE) }
            addView(text(tag, 10.5f, tagColor, Theme.BOLD)); addView(text(body, 12.5f, Theme.TEXT, Theme.REGULAR), lp(top = 3)) }
        val gap = View(context)
        if (right) { addView(gap, LinearLayout.LayoutParams(0, 1, 0.14f)); addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.86f)) }
        else { addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.86f)); addView(gap, LinearLayout.LayoutParams(0, 1, 0.14f)) }
    }

    /**
     * Trader [g] (index in [Rooms.traders]) and its assistant reviewer side by side, then their dialogue on the current reading: the trader's
     * rule and vote, each point of the review marked as agreement or disagreement with its numbers, the memory of this context, what this
     * device recorded, and the joint conclusion. The review text is built here, for this one pair, and again only when the reading changes.
     */
    private fun openPair(g: Int) {
        val t = Rooms.traders[g]; val a = assistants?.getOrNull(g) ?: return; val sp = Assistants.specialties[g / SuperRooms.VARIANTS]; val fam = (g % Rooms.SIZE) / SuperRooms.VARIANTS
        val left = PairAvatar(this).apply { set(t.code, PairAvatar.familyColor(t.room, fam)) }; val right = PairAvatar(this).apply { set("rev", PairAvatar.familyColor(t.room, fam, soft = true)); ring(Theme.ACCENT) }
        fun who(av: PairAvatar, title: String, name: String, body: String) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            addView(av, LinearLayout.LayoutParams(dpi(44), dpi(44))); addView(text(title, 10.5f, Theme.MUTED, Theme.BOLD), lp(top = 6)); addView(text(name, 14f, Theme.TEXT, Theme.BOLD), lp(top = 2)); addView(text(body, 12f, Theme.MUTED, Theme.REGULAR), lp(top = 4)) }
        val talk = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val dialog = Dialog(this); pairDialog = dialog
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(16), dpi(16), dpi(14))
            addView(LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL
                addView(who(left, "TRADER ${t.code} · SALA ${Rooms.names[t.room].uppercase()}", t.style, "Regra fixa: ${t.rule}."), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(who(right, "ASSISTENTE REVISOR", a.specialty, "Olha o que a regra do trader não vê. O ponto cego dela: ${sp.blind}. Conferências: ${a.checkCodes.joinToString(", ")}."), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpi(12) }) })
            addView(talk, lp(top = 12))
            addView(text("Um assistente revisor é uma lista fixa de conferências aritméticas com uma memória de contagens. Ele não vota no mercado e nada aprende no aparelho. Informação, não garantia.", 11f, Theme.MUTED, Theme.REGULAR), lp(top = 12))
            addView(button("Fechar", Theme.ACCENT, Theme.ACCENT, false) { dialog.dismiss() }, lp(top = 12, h = 44)) }
        dialogFill = { s -> talk.removeAllViews(); fillPair(talk, left, t.room, g, s) }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE); dialog.setContentView(ScrollView(this).apply { addView(col) })
        dialog.setOnDismissListener { dialogFill = null }
        dialogFill?.invoke(LiveState.superRooms[prefs.symbol])
        dialog.show()
        dialog.window?.let { w -> w.setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(20f); setColor(Theme.BG); setStroke(dpi(1), Theme.STROKE) }); w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
    }

    /** Writes the dialogue of pair [g] for reading [s] into [talk]. Main thread: this is where the pair's lazy review is computed. */
    private fun fillPair(talk: LinearLayout, avatar: PairAvatar, room: Int, g: Int, s: SuperLive?) {
        fun say(v: View, top: Int = 8) = talk.addView(v, lp(top = top))
        if (s == null) { avatar.ring(Theme.STROKE); say(text(if (LiveState.running) "Aguardando a primeira leitura das Super Salas." else "A central está parada: não há leitura para revisar.", 12.5f, Theme.MUTED, Theme.REGULAR), 0); return }
        val v = s.view; val p = v.rooms[room].pairs[g % Rooms.SIZE]; val t = p.trader; val late = s.stale || System.currentTimeMillis() - s.at > 15_000
        avatar.ring(if (!p.available || p.dir == 0) Theme.STROKE else if (p.dir > 0) Theme.BUY else Theme.SELL)
        if (late) say(text("DADOS ATRASADOS: o que segue é a última leitura recebida, não o mercado agora.", 12f, Theme.EXIT, Theme.BOLD), 0)
        else if (!v.closed) say(text("Candle ainda em formação: leitura antecipada, pode mudar até o fechamento.", 12f, Theme.MUTED, Theme.REGULAR), 0)
        val age = if (p.age <= 0) "apareceu neste candle" else if (p.age >= SuperRooms.AGE_BARS) "está de pé há ${p.age} candles ou mais" else "está de pé há ${p.age} candle${if (p.age > 1) "s" else ""}"
        say(bubble("TRADER ${t.code}", if (!p.available) "Sem dados para a minha regra agora (${t.rule}): eu me abstenho." else if (p.dir == 0) "Neutro. A minha regra (${t.rule}) não acusa lado neste candle."
            else "Voto ${sideWord(p.dir)}. A minha regra acusou: ${t.rule}. O voto $age.", false, if (p.dir > 0) Theme.BUY else if (p.dir < 0) Theme.SELL else Theme.MUTED))
        val rv = p.review
        if (rv.verdict == Verdict.NO_VOTE) say(bubble("ASSISTENTE ${p.assistant.specialty}", "Sem voto do trader, não há o que revisar agora.", true, Theme.MUTED))
        else {
            if (rv.points.isEmpty()) say(bubble("ASSISTENTE ${p.assistant.specialty}", "Nenhuma das minhas conferências passou do limite, nem a favor nem contra o voto.", true, Theme.MUTED))
            for (pt in rv.points) say(bubble(if (pt.agrees) "CONCORDÂNCIA" else "DISCORDÂNCIA", pt.text.replaceFirstChar { it.uppercase() } + ".", true, if (pt.agrees) Theme.BUY else Theme.REVERSAL))
            val pro = rv.points.count { it.agrees }; val con = rv.points.size - pro
            say(bubble("VEREDITO DO ASSISTENTE", when (rv.verdict) { Verdict.AGREE -> "CONCORDA: $pro ponto(s) a favor e $con contra."; Verdict.DISAGREE -> "DISCORDA: $con ponto(s) contra e $pro a favor."
                Verdict.LATE -> "ATRASADO: o movimento que o voto pede já aconteceu."; Verdict.NO_VOTE -> "" }, true, verdictColor(p)))
        }
        val k = g * RoomContext.COUNT + v.context.index; val liveCalls = s.memory.live.calls[k]; val reviewed = s.audit.reviewedVotes(g); val share = s.audit.agreeShare(g)
        say(bubble("MEMÓRIA DO ASSISTENTE", rv.memory.replaceFirstChar { it.uppercase() } + ".\nReferência medida no período de escolha do laboratório, segurando ${TraderMemory.HOLD_BARS} candles, com custo de US$ ${n2(s.memory.cost)}. " +
            (if (liveCalls == 0) "Neste aparelho, neste contexto: nenhuma chamada deste trader acompanhada até o fim ainda." else "O registro deste aparelho é só exibido e auditado: não muda voto nem peso.") + "\n" +
            (if (reviewed == 0 || share.isNaN()) "Nesta sessão: nenhum voto deste trader revisado em candle fechado ainda." else "Nesta sessão: $reviewed voto(s) revisado(s) em candle fechado, concordância em ${Math.round(share * 100)}%."), true, Theme.ACCENT))
        val filter = v.config.filter
        say(text("CONCLUSÃO CONJUNTA", 10.5f, Theme.ACCENT, Theme.BOLD), 14)
        say(text(if (!p.available) "O trader se absteve por falta de dados: nada entra na contagem da sala."
            else if (p.dir == 0) "Sem voto: nada deste par entra em compra ou venda na sala."
            else if (!p.counted) "Voto de ${sideWord(p.dir)} RETIRADO da contagem da sala: o assistente ${if (rv.verdict == Verdict.LATE) "considera a entrada atrasada" else "discorda"}."
            else if (rv.verdict == Verdict.AGREE) "Voto de ${sideWord(p.dir)} CONTADO na sala com peso ${n2(p.weight)}" + (if (v.config.weights) " (o peso da família do trader neste contexto)" else "") + ". O assistente concorda."
            else "Voto de ${sideWord(p.dir)} CONTADO na sala com peso ${n2(p.weight)}, com ressalva: o assistente ${if (rv.verdict == Verdict.LATE) "considera a entrada atrasada" else "discorda"}." +
                (if (filter) "" else " Na versão em uso a revisão é informação e não tira o voto: no laboratório, tirar os votos com ressalva foi pior fora da amostra."), 12.5f, Theme.TEXT, Theme.REGULAR), 4)
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    private var pairDialog: Dialog? = null
    override fun onDestroy() { runCatching { pairDialog?.dismiss() }; pairDialog = null; super.onDestroy() }          // a dialog left open on rotation would leak its window
    override fun onPause() { h.removeCallbacks(tick); super.onPause() }
}
