package btc.overlay.ui

import btc.overlay.LiveState
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.RoomAlertKind
import btc.engine.MindState
import btc.engine.MindsView
import btc.engine.Rooms
import btc.engine.RoomsDesk
import btc.engine.SuperView
import btc.engine.Verdict
import btc.overlay.MindsLive
import btc.overlay.RoomsLive
import btc.overlay.SuperLive
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.util.Locale

/**
 * Floating strip of the operation rooms: one big instruction with a countdown
 * ("COMPRA — SCALP RÁPIDO (1 MIN) · 0:42", "FECHE A OPERAÇÃO"), the vote of each room and what
 * history measured for the combination on screen. Drag it anywhere; a tap shrinks or expands it, a long press opens the rooms screen.
 */
class RoomsWindow(ctx: Context) : LinearLayout(ctx) {
    private companion object { val BUY_DARK = Color.parseColor("#15803D"); val SELL_DARK = Color.parseColor("#B91C1C"); val EXIT_DARK = Color.parseColor("#7C2D12") }
    private val head = tv(10f, Theme.MUTED, false); private val big = tv(20f, Color.WHITE, true); private val votes = tv(11f, Theme.TEXT, false); private val stat = tv(10f, Theme.MUTED, false); private val team = tv(12f, Theme.TEXT, true); private val story = tv(11.5f, Theme.ACCENT, false)
    // Super Salas, expanded strip only: how many of the votes on the side carry a reservation from their assistant reviewer
    private val rev = tv(10f, Theme.MUTED, false); private var sup: SuperLive? = null; private var revView: SuperView? = null; private var revSide = 0; private var revCache = ""; private var revText = ""
    // trader minds, expanded strip only: one muted line of counts, labelled as information so it is never read as an instruction
    private val mindsTv = tv(10f, Theme.MUTED, false); private var mindsLive: MindsLive? = null; private var mindsView: MindsView? = null; private var mindsCache = ""; private var mindsText = ""
    private val bar = PulseBar(ctx); private val frame = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(Color.parseColor("#EB0B0809")) }
    private val bigBg = GradientDrawable().apply { cornerRadius = ctx.dp(9f) }
    /**
     * The colour of the instruction. The band is tinted glass in that colour and the first line is written in it (the same language as the
     * panel and the Oráculo); the other lines are small and neutral.
     */
    private fun band(c: Int) { val ink = when (c) { BUY_DARK -> Theme.BUY; SELL_DARK -> Theme.SELL; EXIT_DARK -> Theme.EXIT; Theme.STROKE -> Theme.TEXT; else -> c }
        if (ink != bandInk) { bandInk = ink; bigBg.setColor(if (c == Theme.STROKE) 0x14FFFFFF else (ink and 0xFFFFFF) or 0x2E000000); bigBg.setStroke(context.dpi(1), if (c == Theme.STROKE) 0x22FFFFFF else (ink and 0xFFFFFF) or 0x66000000); big.setTextColor(ink) } }
    private var bandInk = 1
    private val prefs by lazy { btc.overlay.Prefs(context) }
    private var live: RoomsLive? = null; private var fast = false; private var strokeW = -1; private var strokeC = 0
    /** One tap on the strip: only the instruction and the countdown bar stay, so the chart is not covered. */
    var compact = false
        set(v) { field = v; val vis = if (v) GONE else VISIBLE; for (x in listOf(head, team, story, votes, stat)) x.visibility = vis; rev.visibility = if (v || revText.isEmpty()) GONE else VISIBLE; mindsTv.visibility = if (v || mindsText.isEmpty()) GONE else VISIBLE; minimumWidth = context.dpi(if (v) 150 else 230); val mw = context.dpi(if (v) 250 else 300); for (x in listOf(head, big, team, story, votes, mindsTv, rev, stat)) x.maxWidth = mw; if (v) { big.minLines = 2; big.maxLines = 3 } else { big.minLines = 1; big.maxLines = 6 }; lastBig = "\u0000" }          // never as wide as the screen
    /**
     * The levels line. The levels are Binance prices and the broker can be far from them (USD against USDT): with MetaTrader being read
     * they are shown as broker prices; otherwise as the distance from the price now, which is the same on any chart.
     */
    /** The calculated exit: where the indicators put it, how long at the present speed, and the price that locks the profit once armed. */
    private fun calcLine(e: btc.engine.RoomExitView?, price: Double, now: Long): String { if (e == null || price.isNaN()) return ""; val br = Locale("pt", "BR"); val off = LiveState.offset(now)
        fun lv(x: Double) = if (!off.isNaN()) String.format(br, "%,.0f", x + off) else String.format(br, "%+,.0f", x - price)
        val where = if (e.calcTarget.isNaN()) "" else "SAÍDA CALC. " + lv(e.calcTarget) + (if (e.etaSec > 0) " ~" + (if (e.etaSec >= 60) "${e.etaSec / 60}min" else "${e.etaSec}s") else "")
        val lock = if (e.trail.isNaN()) "" else (if (where.isEmpty()) "" else " · ") + "TRAVA " + lv(e.trail)
        return if (where.isEmpty() && lock.isEmpty()) "" else "\n" + where + lock + (if (compact) "" else "\n" + e.note) }
    private fun levels(target: Double, stop: Double, price: Double, now: Long): String { if (target.isNaN()) return ""; val br = Locale("pt", "BR"); val off = LiveState.offset(now)
        return if (!off.isNaN()) String.format(br, "\nALVO %,.0f · STOP %,.0f MT5", target + off, stop + off)
            else if (price.isNaN()) String.format(br, "\nALVO %,.0f · STOP %,.0f BINANCE", target, stop)          // no price now: absolute levels, named, so they are not read as broker prices
            else if (compact) String.format(br, "\nALVO %+,.0f · STOP %+,.0f", target - price, stop - price)
            else String.format(br, "\nALVO %+,.0f · STOP %+,.0f do preço\nBinance: %,.0f · %,.0f", target - price, stop - price, target, stop) }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); removeCallbacks(tick); if (v == VISIBLE) post(tick) }          // no repaint loop while the window is not shown
    private val tick = object : Runnable { override fun run() { paint(); postDelayed(this, if (fast) 100 else 250) } }

    init {
        orientation = VERTICAL; setPadding(ctx.dpi(7), ctx.dpi(7), ctx.dpi(7), ctx.dpi(7)); minimumWidth = ctx.dpi(230)
        background = frame
        head.text = "SALA DE OPERAÇÃO · 150 regras em 3 salas"; head.letterSpacing = 0.08f
        big.background = bigBg; big.gravity = Gravity.START or Gravity.CENTER_VERTICAL; big.setPadding(ctx.dpi(10), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6)); big.setLineSpacing(ctx.dp(2f), 1f); big.maxLines = 6; big.ellipsize = TextUtils.TruncateAt.END; stat.maxLines = 5; story.maxLines = 2; votes.maxLines = 2; for (x in listOf(head, big, team, story, votes, mindsTv, rev, stat)) x.maxWidth = ctx.dpi(300)
        rev.maxLines = 2; rev.visibility = GONE; mindsTv.maxLines = 1; mindsTv.ellipsize = TextUtils.TruncateAt.END; mindsTv.visibility = GONE
        addView(head); addView(big, lp(5)); addView(bar, lp(4)); addView(team, lp(6)); addView(story, lp(2)); addView(votes, lp(5)); addView(mindsTv, lp(2)); addView(rev, lp(2)); addView(stat, lp(2))
        paint()
    }

    private fun tv(size: Float, color: Int, bold: Boolean) = TextView(context).apply { textSize = size; setTextColor(color); typeface = if (bold) Theme.BOLD else Theme.MEDIUM; includeFontPadding = false; fontFeatureSettings = Theme.TNUM }
    private fun lp(top: Int) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpi(top) }
    private fun TextView.put(s: String) { if (!TextUtils.equals(text, s)) text = s }
    private var lastBig = ""; private var hadData = false
    /** The instruction: the first line large in the band's colour (its "SALAS: " label small), every other line small and neutral, so the side and the time are what is read first. */
    private fun bigPut(s: String) { if (s == lastBig) return; lastBig = s
        val sp = android.text.SpannableString(s); val n = s.indexOf('\n'); val f = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        if (s.startsWith("SALAS: ")) { sp.setSpan(android.text.style.RelativeSizeSpan(0.58f), 0, 6, f); sp.setSpan(android.text.style.ForegroundColorSpan(Theme.MUTED), 0, 6, f) }
        if (n in 0 until s.length - 1) { sp.setSpan(android.text.style.RelativeSizeSpan(0.62f), n + 1, s.length, f); sp.setSpan(android.text.style.ForegroundColorSpan(Theme.TEXT), n + 1, s.length, f); sp.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), n + 1, s.length, f) }
        // the stop in the exit colour, as on the Oráculo; a late-data line in gold
        val st = s.indexOf("STOP ", maxOf(n, 0)); if (st > n && n >= 0) sp.setSpan(android.text.style.ForegroundColorSpan(Theme.EXIT), st, s.indexOf('\n', st).let { if (it < 0) s.length else it }, f)
        val lt = s.indexOf("DADOS ATRASADOS"); if (lt >= 0) sp.setSpan(android.text.style.ForegroundColorSpan(Theme.ACCENT), lt, lt + 15, f)
        big.text = sp }

    /** [s] = the Super Salas of the same symbol, or null when they are off or not measured for it; [m] = its trader minds (information only), or null while there is no reading. */
    fun set(l: RoomsLive?, s: SuperLive? = null, m: MindsLive? = null) { live = l; sup = s; mindsLive = m; paint() }

    /** The two machine readings worth a place on the strip: Custo when it says "sem espaço", then the machines that lean to a side, strongest first by their own quality. */
    private fun machineNotes(v: MindsView): String { val q = v.machines; val out = ArrayList<String>(2)
        if (q.cost.noRoom) out += "Custo: sem espaço"
        for (m in q.all.filter { it.available && it.dir != 0 }.sortedByDescending { it.quality }) if (out.size < 2) out += "${m.name} ${m.hint}"
        return if (out.isEmpty()) "máquinas sem lado" else out.joinToString(" · ") }

    /** "Mentes (informação): 12 prontos · 7 na ideia (5 compra · 2 venda) · Estrutura ▲ · Rejeição ▼", counted once per reading; only counters and the machines' numbers are read, no thought is built. */
    private fun mindsLine(now: Long): String { val m = mindsLive ?: return "Mentes (informação): aguardando candles"
        if (m.stale || now - m.at > 15_000) { mindsView = null; return "Mentes (informação): leitura atrasada" }
        val v = m.view; if (v === mindsView) return mindsCache
        val rd = MindState.READY.ordinal; val id = MindState.IN_IDEA.ordinal; val ready = v.rooms.sumOf { it.states[rd] }; val idea = v.rooms.sumOf { it.states[id] }
        var b = 0; var se = 0; for (r in v.rooms) for (k in r.index * Rooms.SIZE until (r.index + 1) * Rooms.SIZE) if (v.state(k) == MindState.IN_IDEA) { if (v.side(k) > 0) b++ else if (v.side(k) < 0) se++ }
        mindsView = v; mindsCache = "Mentes (informação): " + (if (v.warmedUp) "" else "aquecendo · ") + ready + (if (ready == 1) " pronto · " else " prontos · ") + idea + " na ideia" + (if (idea == 0) "" else " ($b compra · $se venda)") + " · " + machineNotes(v)
        return mindsCache }

    /** "revisores: N de M votos do lado com ressalva", counted once per reading; "" when there is no fresh Super Salas reading or no side. Only verdicts are read, no review text is built. */
    private fun reviewers(side: Int, now: Long): String { val s = sup
        if (s == null || s.stale || now - s.at > 15_000 || side == 0) { revView = null; return "" }
        if (s.view === revView && side == revSide) return revCache
        var m = 0; var n = 0; for (r in s.view.rooms) for (p in r.pairs) if (p.dir == side) { m++; if (p.verdict == Verdict.DISAGREE || p.verdict == Verdict.LATE) n++ }
        revView = s.view; revSide = side; revCache = if (m == 0) "" else "revisores: $n de $m votos do lado com ressalva"
        return revCache }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(tick); post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }

    private fun paint() {
        val l = live; val now = System.currentTimeMillis(); val v = l?.view
        val late = v == null || now - v.time > 15_000; val held = l?.op
        if (!compact || revText.isNotEmpty()) { revText = if (compact || late) "" else reviewers(held?.dir ?: v?.dir ?: 0, now); rev.put(revText); val rv = if (compact || revText.isEmpty()) GONE else VISIBLE; if (rev.visibility != rv) rev.visibility = rv }
        if (!compact || mindsText.isNotEmpty()) { mindsText = if (compact || late) "" else mindsLine(now); mindsTv.put(mindsText); val mv = if (compact || mindsText.isEmpty()) GONE else VISIBLE; if (mindsTv.visibility != mv) mindsTv.visibility = mv }
        head.put(if (sup?.alerts == true) "SALA DE OPERAÇÃO · consenso ponderado (Super Salas)" else "SALA DE OPERAÇÃO · 150 regras em 3 salas")
        if (l != null && late && held != null) {            // in a trade without data: never hide the trade, say the data is late
            val left = ((held.end - now) / 1000).coerceAtLeast(0)
            bigPut((if (held.dir > 0) "SALAS: COMPRA · " else "SALAS: VENDA · ") + left / 60 + ":" + String.format(Locale.US, "%02d", left % 60) + "\nDADOS ATRASADOS" + levels(held.target, held.stop, Double.NaN, now) +          // side and time first: three lines, none of them cut
                (if (compact) "" else "\ngerencie pela corretora"))
            band(if (held.dir > 0) BUY_DARK else SELL_DARK); bar.color = Theme.ACCENT; bar.frac = (held.end - now).toFloat() / (held.minutes * 60_000f); bar.invalidate(); votes.put("sem leitura das salas"); team.put(""); story.put(""); stat.put(""); fast = true; return }
        val shut = l?.last
        if (l != null && (v == null || late) && shut != null && shut.kind == RoomAlertKind.FECHE && now - shut.time < 12_000) { bigPut("SALAS: FECHE A " + (if (shut.dir > 0) "COMPRA" else "VENDA") + "\n" + shut.why); band(EXIT_DARK); votes.put("sem leitura das salas"); team.put(""); story.put(""); stat.put(""); bar.frac = -1f; bar.invalidate(); fast = true; return }          // a FECHE without data is still shown
        if (l == null || v == null || late) { fast = false; bigPut(if (hadData) "DADOS ATRASADOS\nsem leitura das salas" else "AGUARDANDO DADOS"); band(Theme.STROKE); votes.put(if (hadData) "a última leitura tem mais de 15 s" else "carregando o histórico de M1…"); stat.put(""); team.put(""); story.put(""); bar.frac = -1f; bar.invalidate(); frame.setStroke(context.dpi(1), Theme.STROKE); return }
        hadData = true; val op = l.op; val last = l.last
        when {
            op != null -> { val left = ((op.end - now) / 1000).coerceAtLeast(0)
                // two short lines that always fit: side and time, then the levels; the entry price only on the expanded strip
                val shutNow = l.closed?.takeIf { now - it.time < 12_000 }          // a close that came together with this entry is never hidden by it
                bigPut((if (shutNow != null) "FECHE A " + (if (shutNow.dir > 0) "COMPRA" else "VENDA") + " →\n" else "") +
                    (if (op.dir > 0) "SALAS: COMPRA · " else "SALAS: VENDA · ") + (if (compact) "" else "faltam ") + left / 60 + ":" + String.format(Locale.US, "%02d", left % 60) + (if (op.strong && !compact) " · ATR ALTO" else "") +
                    levels(op.target, op.stop, v.price, now) + calcLine(l.exit, v.price, now) +
                    // plain arithmetic with the user's own cost: a target closer than the cost loses even when it is hit
                    (if (op.target.isNaN() || Math.abs(op.target - op.entry) > prefs.costBtc) "" else if (compact) (if (shutNow != null) "" else "\nALVO NÃO PAGA O CUSTO") else String.format(Locale("pt", "BR"), "\nALVO A US$ %.1f NÃO PAGA O SEU CUSTO", Math.abs(op.target - op.entry))) +
                    (if (compact) "" else String.format(Locale("pt", "BR"), "\nentrada %,.0f · ", op.entry) + RoomsDesk.label(op.minutes)))
                band(if (op.dir > 0) BUY_DARK else SELL_DARK) }          // the side keeps its colour to the last second; the bar and the frame show the time
            last != null && last.kind == RoomAlertKind.FECHE && now - last.time < 12_000 -> { bigPut("SALAS: FECHE A " + (if (last.dir > 0) "COMPRA" else "VENDA") + "\n" + last.why); band(EXIT_DARK) }
            v.dir != 0 && v.plan == null -> { bigPut("SEM INSTRUÇÃO\ncombinação sem histórico medido"); band(Theme.STROKE) }
            v.dir != 0 -> { bigPut("SEM ENTRADA NOVA\nsalas seguem em " + (if (v.dir > 0) "COMPRA" else "VENDA")); band(Theme.STROKE) }
            else -> { bigPut("SEM LADO\nsalas divididas"); band(Theme.STROKE) }
        }
        // the frame breathes with the instruction: side colour while an operation runs, orange on FECHE
        fast = op != null && op.end - now < 10_000 || (last != null && last.kind == RoomAlertKind.FECHE && now - last.time < 12_000)
        val live = op != null || (last != null && last.kind == RoomAlertKind.FECHE && now - last.time < 12_000)
        val glow = if (op != null) (if (op.dir > 0) Theme.BUY else Theme.SELL) else Theme.EXIT          // an exit is orange everywhere, gold is for choices
        val k = (Math.sin(now / 260.0) * 0.5 + 0.5)
        val sw = context.dpi(if (live) 2 else 1); val sc = if (live) ((glow and 0xFFFFFF) or ((90 + (165 * k).toInt()) shl 24)) else Theme.STROKE
        if (sw != strokeW || sc != strokeC) { strokeW = sw; strokeC = sc; frame.setStroke(sw, sc) }
        bar.color = glow; bar.frac = if (op != null) ((op.end - now).toFloat() / (op.minutes * 60_000f)) else -1f; bar.invalidate()
        val t = l.team
        team.put(if (t == null) "" else "EQUIPE (maioria simples) " + t.label + " · " + t.buy + " × " + t.sell); team.setTextColor(if (t == null || t.dir == 0) Theme.TEXT else if (t.dir > 0) Theme.BUY else Theme.SELL)
        story.put(t?.story ?: "")
        votes.put(v.rooms.joinToString("  ") { it.name + " " + it.buy + "×" + it.sell + (if (it.dir > 0) " ▲" else if (it.dir < 0) " ▼" else " ·") })
        val p = op?.plan ?: v.plan
        // the measured gross with the exact stop and with the stop at the candle close, then the first against the user's own cost; the session so far comes after
        val rs = btc.engine.RoomStats
        val be = String.format(Locale("pt", "BR"), "Teste, 1 BTC, seu custo %.2f: %+.2f/op com stop exato · %+.2f com stop no fechamento do candle", prefs.costBtc, rs.deskGross - prefs.costBtc, rs.deskGrossStopClose - prefs.costBtc) + (if (rs.deskGross - prefs.costBtc > 0) " · positivo só no papel: depende de sair exatamente no stop" else "")
        stat.put(if (l.score.isEmpty()) be else be + "\n" + l.score)
    }
}
