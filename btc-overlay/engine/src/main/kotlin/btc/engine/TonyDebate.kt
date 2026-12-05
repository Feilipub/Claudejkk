package btc.engine

import java.util.Locale
import kotlin.math.max

/*
 * TRADER TONY SUPREME 3.0 — the 50 specialists as accountable analysts, their personal assistants and the debate.
 *
 * The specialists themselves are the rules of [Specialists] (unchanged). What is new here:
 *  - SPECIALIST MEMORY: every directional call of every specialist is settled [SpecialistDesk.HORIZON] closed candles later
 *    against the price that came, overall and per market regime. A wrong call is recorded as an error with its context.
 *  - PERSONAL ASSISTANT: one per specialist, an independent audit of the call (the specialist's own record in this regime,
 *    a flip of opinion, a call against structure or against strong momentum, more evidence against than for). Each assistant
 *    has its own record: how often its objection or its endorsement turned out right.
 *  - DEBATE: when the specialists disagree, the two sides are compared by WHO has been right in this regime and by what
 *    data each side stands on. Heads are never counted: with no proven record the debate is declared inconclusive.
 *
 * Scores are records of this device's last candles, not forecasts. The debate's conclusion is evidence for Tony, who decides.
 */

enum class SpecStyle(val label: String) { TENDENCIA("seguidor de tendência"), MOMENTUM("momentum"), ROMPIMENTO("rompimento"), REVERSAO("reversão à média"), FLUXO("fluxo e volume"), VOLATILIDADE("volatilidade"), ESTRUTURA("estrutura e padrões"), CONTEXTO("contexto do ativo"), RISCO("gestão de risco") }

enum class AssistantVerdict(val label: String) { ENDOSSA("endossa"), RESSALVA("endossa com ressalva"), CONTESTA("contesta"), CALADO("sem chamada") }

/** One specialist as the user sees him: who he is, what he says now, what his assistant thinks and what his record is. */
class SpecialistProfile(val id: Int, val title: String, val style: SpecStyle, val dir: Int, val available: Boolean, val intensity: Int, val reading: String, val invalidation: List<String>,
                        /** Settled calls and the share that went his way, overall. */ val calls: Int, val hit: Double, /** Mean move in ATR in the direction of his calls, [SpecialistDesk.HORIZON] candles later. */ val score: Double,
                        /** The same in the regime of this candle. */ val regimeCalls: Int, val regimeScore: Double,
                        val errors: Int, /** His last wrong call, in words; empty = none recorded. */ val lastError: String, /** His last calls, newest first: +1/-1 = side, then whether it was right. */ val history: List<Pair<Int, Boolean>>,
                        val verdict: AssistantVerdict, val assistantNote: String, /** The assistant's own record: verdicts settled and the share that proved right. */ val assistantCalls: Int, val assistantHit: Double) {
    val assistantName get() = "Assistente de $title"
    val proven get() = regimeCalls >= SpecialistDesk.MIN_REGIME && regimeScore > 0
}

/** One side of a debate. */
class DebateSide(val dir: Int, val members: Int, /** Members whose record in this regime is positive with enough calls, and the sum of those records (ATR). */ val proven: Int, val record: Double,
                 val endorsed: Int, val contested: Int, /** Styles on this side, most members first. */ val styles: List<Pair<SpecStyle, Int>>, /** The strongest arguments, with the specialist's name. */ val arguments: List<String>, val best: List<String>)

class DebateView(val time: Long, val regime: TonyRegime, val buy: DebateSide, val sell: DebateSide, val neutral: Int, val missing: Int,
                 /** True when both sides have at least [SpecialistDesk.MIN_SIDE] members. */ val divergent: Boolean, /** Why they disagree, in one sentence. */ val reason: String,
                 /** +1, -1 or 0 = inconclusive. Never a head count. */ val conclusion: Int, val conclusionText: String, /** Share of the proven record on the winning side, 0..1; 0 when inconclusive. */ val quality: Double,
                 val profiles: List<SpecialistProfile>) {
    fun side(d: Int) = if (d > 0) buy else sell
}

class SpecialistDesk {
    private class Mem { var calls = 0; var hits = 0; var score = 0.0; val rCalls = IntArray(REGIMES); val rScore = DoubleArray(REGIMES); var errors = 0; var lastError = ""; val hist = ArrayDeque<Pair<Int, Boolean>>()
        var aCalls = 0; var aHits = 0; var lastDir = 0; var flipBar = Long.MIN_VALUE }
    private class Pending(val dirs: ByteArray, val verdicts: ByteArray, val close: Double, val atr: Double, val regime: Int, val time: Long)
    private val mem = Array(Specialists.COUNT + 1) { Mem() }
    private val pending = ArrayDeque<Pending>(); private var lastTime = Long.MIN_VALUE
    @Volatile var view: DebateView? = null; private set
    /** Closed candles settled so far. */
    var settled = 0; private set

    companion object {
        const val HORIZON = 3; const val MIN_REGIME = 5; const val MIN_SIDE = 3; const val RATIO = 1.5; const val MIN_PROVEN = 2; const val FLIP_BARS = 3; private const val ALPHA = 1.0 / 30
        val REGIMES = TonyRegime.entries.size
        private val T = SpecStyle.TENDENCIA; private val M = SpecStyle.MOMENTUM; private val B = SpecStyle.ROMPIMENTO; private val R = SpecStyle.REVERSAO; private val F = SpecStyle.FLUXO; private val V = SpecStyle.VOLATILIDADE; private val E = SpecStyle.ESTRUTURA; private val C = SpecStyle.CONTEXTO
        /** Style of each specialist, by id (1..50): what kind of evidence his rule reads. */
        val STYLES: List<SpecStyle> = listOf(T, M, F, E, B, R, V, F, F, E, M, E, C, C, SpecStyle.RISCO, T, R, R, M, B, R, R, F, V, M, M, M, E, R, B, T, R, F, F, V, R, T, R, R, E, E, R, F, F, B, R, R, B, R, T)
        fun styleOf(id: Int) = STYLES[id - 1]
        private fun withTrend(s: SpecStyle) = s == T || s == M || s == B
    }

    /**
     * One CLOSED candle: settles the calls made [HORIZON] candles ago, audits the new ones and holds the debate. [panel] is the
     * specialists' reading of this candle, [f] Tony's frame of the same candle. A candle already seen changes nothing; a gap in
     * time drops the calls that can no longer be settled honestly.
     */
    fun onClosed(panel: SpecialistPanel, f: TonyFrame): DebateView? {
        if (!f.closed || f.time <= lastTime) return view
        if (lastTime != Long.MIN_VALUE && f.time - lastTime > 60_000L) pending.clear()
        lastTime = f.time; val rg = f.regime.ordinal
        if (pending.size == HORIZON) { val p = pending.removeFirst(); val mv = (f.price - p.close) / p.atr; settled++
            for (id in 1..Specialists.COUNT) { val d = p.dirs[id].toInt(); if (d == 0) continue; val m = mem[id]; val r = mv * d; val ok = r > 0
                m.calls++; if (ok) m.hits++; m.score += ALPHA * (r - m.score); m.rCalls[p.regime]++; m.rScore[p.regime] += (r - m.rScore[p.regime]) / minOf(m.rCalls[p.regime], 30)
                m.hist.addFirst(d to ok); while (m.hist.size > 10) m.hist.removeLast()
                if (r <= -0.5) { m.errors++; m.lastError = String.format(Locale("pt", "BR"), "chamou %s em %s (%s) e o preço andou %.1f ATR contra em %d candles", TonyFmt.side(d).lowercase(), java.time.Instant.ofEpochMilli(p.time).toString().substring(11, 16) + " UTC", TonyRegime.entries[p.regime].label.lowercase(), -r, HORIZON) }
                val v = p.verdicts[id].toInt(); if (v == AssistantVerdict.CONTESTA.ordinal) { m.aCalls++; if (!ok) m.aHits++ } else if (v == AssistantVerdict.ENDOSSA.ordinal) { m.aCalls++; if (ok) m.aHits++ } } }
        val dirs = ByteArray(Specialists.COUNT + 1); val verdicts = ByteArray(Specialists.COUNT + 1); val profiles = ArrayList<SpecialistProfile>(Specialists.COUNT)
        for (o in panel.opinions) { val id = o.id; if (id < 1 || id > Specialists.COUNT) continue; val m = mem[id]; val style = styleOf(id); val d = if (o.available && style != SpecStyle.RISCO) o.dir else 0
            if (d != 0 && m.lastDir != 0 && d != m.lastDir) m.flipBar = f.time
            if (d != 0) m.lastDir = d
            var verdict = AssistantVerdict.CALADO; var note = ""
            if (d != 0) { val flags = ArrayList<String>(3)
                val weak = m.rCalls[rg] >= MIN_REGIME && m.rScore[rg] < 0
                if (weak) flags += String.format(Locale("pt", "BR"), "o histórico dele em %s é negativo (%.2f ATR em %d chamadas)", f.regime.label.lowercase(), m.rScore[rg], m.rCalls[rg])
                if (m.flipBar != Long.MIN_VALUE && (f.time - m.flipBar) / 60_000 < FLIP_BARS && m.flipBar != f.time) flags += "mudou de lado há menos de $FLIP_BARS candles"
                if (withTrend(style) && f.structure == -d) flags += "chamada contra a estrutura de topos e fundos"
                if (style == SpecStyle.REVERSAO && f.mDir == -d && f.momentum == TonyMomentum.STRONG) flags += "opera contra momentum forte"
                if (o.cons.size > o.pros.size) flags += "${o.cons.size} evidências contra e ${o.pros.size} a favor na própria leitura"
                verdict = if (weak || flags.size >= 2) AssistantVerdict.CONTESTA else if (flags.size == 1) AssistantVerdict.RESSALVA else AssistantVerdict.ENDOSSA
                note = if (flags.isEmpty()) (if (m.rCalls[rg] >= MIN_REGIME) String.format(Locale("pt", "BR"), "nada contra: histórico de %+.2f ATR em %d chamadas neste regime", m.rScore[rg], m.rCalls[rg]) else "nada contra; ainda sem histórico suficiente neste regime") else flags.joinToString("; ") }
            dirs[id] = d.toByte(); verdicts[id] = verdict.ordinal.toByte()
            profiles += SpecialistProfile(id, o.title, style, d, o.available, o.intensity, o.reading, o.invalidation, m.calls, if (m.calls == 0) Double.NaN else m.hits.toDouble() / m.calls, m.score, m.rCalls[rg], m.rScore[rg], m.errors, m.lastError, m.hist.toList(),
                verdict, note, m.aCalls, if (m.aCalls == 0) Double.NaN else m.aHits.toDouble() / m.aCalls) }
        pending.addLast(Pending(dirs, verdicts, f.price, f.atr, rg, f.time))
        val v = debate(profiles, f); view = v; return v
    }

    private fun side(d: Int, ps: List<SpecialistProfile>): DebateSide { val ms = ps.filter { it.dir == d }; val proven = ms.filter { it.proven }
        val args = ms.sortedByDescending { it.intensity }.take(2).map { "${it.title}: ${it.reading.ifEmpty { "sem leitura em texto" }}" }
        val best = proven.sortedByDescending { it.regimeScore }.take(3).map { String.format(Locale("pt", "BR"), "%s (%+.2f ATR em %d chamadas)", it.title, it.regimeScore, it.regimeCalls) }
        return DebateSide(d, ms.size, proven.size, proven.sumOf { it.regimeScore }, ms.count { it.verdict == AssistantVerdict.ENDOSSA }, ms.count { it.verdict == AssistantVerdict.CONTESTA },
            ms.groupingBy { it.style }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }, args, best) }

    private fun debate(ps: List<SpecialistProfile>, f: TonyFrame): DebateView {
        val buy = side(1, ps); val sell = side(-1, ps); val divergent = buy.members >= MIN_SIDE && sell.members >= MIN_SIDE
        fun styles(s: DebateSide) = s.styles.take(2).joinToString(" e ") { "${it.second} de ${it.first.label}" }.ifEmpty { "ninguém" }
        val reason = if (!divergent) (if (buy.members + sell.members == 0) "nenhum especialista tomou lado neste candle" else "sem divergência relevante: ${buy.members} em compra, ${sell.members} em venda")
            else "compra sustentada por ${styles(buy)}; venda sustentada por ${styles(sell)}: leituras de naturezas diferentes sobre o mesmo candle (${f.regime.label.lowercase()}, ${f.momentum.label})"
        val total = buy.record + sell.record; var concl = 0; var text: String; var q = 0.0
        if (buy.proven + sell.proven < MIN_PROVEN + 1) text = "inconclusivo: só ${buy.proven + sell.proven} especialista(s) com histórico positivo suficiente em ${f.regime.label.lowercase()}; contar cabeças não decide"
        else if (buy.proven >= MIN_PROVEN && buy.record >= RATIO * sell.record) { concl = 1; q = if (total > 0) buy.record / total else 0.0; text = "COMPRA: quem acerta neste regime está em compra (${buy.proven} com histórico positivo, soma ${TonyFmt.n(buy.record, 2)} ATR, contra ${sell.proven} e ${TonyFmt.n(sell.record, 2)})" }
        else if (sell.proven >= MIN_PROVEN && sell.record >= RATIO * buy.record) { concl = -1; q = if (total > 0) sell.record / total else 0.0; text = "VENDA: quem acerta neste regime está em venda (${sell.proven} com histórico positivo, soma ${TonyFmt.n(sell.record, 2)} ATR, contra ${buy.proven} e ${TonyFmt.n(buy.record, 2)})" }
        else text = "equilibrado: os históricos dos dois lados neste regime se equivalem (${TonyFmt.n(buy.record, 2)} × ${TonyFmt.n(sell.record, 2)} ATR)"
        if (concl != 0) { val w = if (concl > 0) buy else sell; if (w.contested > w.endorsed) { text += "; ressalva: os assistentes contestam ${w.contested} dessas chamadas e endossam ${w.endorsed}" } }
        return DebateView(f.time, f.regime, buy, sell, ps.count { it.available && it.dir == 0 }, ps.count { !it.available }, divergent, reason, concl, text, q, ps)
    }

    /** Best specialists of a regime by their own record there, at least [minCalls] settled calls. */
    fun best(regime: TonyRegime, count: Int = 3, minCalls: Int = 10): List<String> = (1..Specialists.COUNT).filter { mem[it].rCalls[regime.ordinal] >= minCalls && mem[it].rScore[regime.ordinal] > 0 }.sortedByDescending { mem[it].rScore[regime.ordinal] }.take(count)
        .map { String.format(Locale("pt", "BR"), "%s (%+.2f ATR em %d chamadas)", Specialists.titles[it - 1], mem[it].rScore[regime.ordinal], mem[it].rCalls[regime.ordinal]) }

    fun reset() { for (m in mem) { m.calls = 0; m.hits = 0; m.score = 0.0; m.rCalls.fill(0); m.rScore.fill(0.0); m.errors = 0; m.lastError = ""; m.hist.clear(); m.aCalls = 0; m.aHits = 0; m.lastDir = 0; m.flipBar = Long.MIN_VALUE }; pending.clear(); lastTime = Long.MIN_VALUE; settled = 0; view = null }

    /** The memory as text, one line per specialist. Pending calls are not saved: after a restart they could not be settled against the right candle. */
    fun save(): String = "SPEC1|$settled\n" + (1..Specialists.COUNT).joinToString("\n") { id -> val m = mem[id]
        listOf(id, m.calls, m.hits, String.format(Locale.US, "%.5f", m.score), m.rCalls.joinToString(","), m.rScore.joinToString(",") { String.format(Locale.US, "%.5f", it) }, m.errors, TonyFmt.clean(m.lastError), m.aCalls, m.aHits).joinToString("|") }
    fun restore(s: String): Boolean = runCatching { val lines = s.split('\n'); val h = lines[0].split('|'); if (h[0] != "SPEC1") return false
        val rows = lines.drop(1).filter { it.isNotBlank() }.map { it.split('|') }; if (rows.any { it.size != 10 || it[4].split(',').size != REGIMES }) return false
        reset(); settled = h[1].toInt()
        for (p in rows) { val m = mem[p[0].toInt()]; m.calls = p[1].toInt(); m.hits = p[2].toInt(); m.score = p[3].toDouble(); p[4].split(',').forEachIndexed { k, x -> m.rCalls[k] = x.toInt() }; p[5].split(',').forEachIndexed { k, x -> m.rScore[k] = x.toDouble() }
            m.errors = p[6].toInt(); m.lastError = p[7]; m.aCalls = p[8].toInt(); m.aHits = max(0, p[9].toInt()) }
        true }.getOrDefault(false)
}
