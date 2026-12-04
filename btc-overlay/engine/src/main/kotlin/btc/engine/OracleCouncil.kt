package btc.engine

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * THE ORÁCULO'S COUNCIL: its INTERPRETERS and its PROPHETS. Both are fixed rules over numbers the desk already has; there is
 * no language model here, nothing is invented and nothing is predicted.
 *
 * - An interpreter translates one subject of the current reading (structure, cost, time, consensus, volatility, exit,
 *   manual execution) into one sentence and a stance towards the side in question.
 * - A prophet owns ONE table counted by the lab (`Backtest oraclecouncil`) on the selection period and repeats what it
 *   counted there, with its n, its period and the same count on the test period. Without a table it says "não medido".
 *
 * The council never sends orders. It only vetoes an entry when the lab adopted a veto ([OracleCouncilStats.councilVetoes]).
 */
enum class CouncilStance(val label: String) { FAVOR("a favor"), CONTRA("contra"), NEUTRO("neutro") }

/** The seven interpreters, one subject each. */
enum class Interpreter(val label: String, val short: String) {
    ESTRUTURA("Intérprete da Estrutura", "Estrutura"), CUSTO("Intérprete do Custo", "Custo"), TEMPO("Intérprete do Tempo", "Tempo"),
    CONSENSO("Intérprete do Consenso", "Consenso"), REGIME("Intérprete da Volatilidade", "Volatilidade"), SAIDA("Intérprete da Saída", "Saída"),
    EXECUCAO("Intérprete da Execução manual", "Execução"),
}

/** The five prophets, one measured table each. */
enum class Prophet(val label: String) {
    ALCANCE("Profeta do Alcance"), CONTINUACAO("Profeta da Continuação"), NIVEL("Profeta do Nível"), HORA("Profeta da Hora"), DESFECHO("Profeta do Desfecho"),
}

/**
 * What one interpreter says now. [text] is assembled by rule from [fields] (the numbers behind the sentence, by name);
 * [stance] is towards the side in question, or towards entering at all when there is no side.
 */
data class InterpreterNote(val who: Interpreter, val stance: CouncilStance, val text: String, val fields: Map<String, Double> = emptyMap()) {
    val name get() = who.label
}

/**
 * What one prophet reads from its table. It is a frequency (or a mean) of the PAST with its [n] and [period]: never a
 * prediction and never a chance. [available] false = it does not speak, and [why] says so ("não medido", "amostra pequena",
 * "não se aplica agora").
 */
data class ProphetNote(
    val who: Prophet, val available: Boolean, val text: String, val why: String = "",
    /** Situations counted on the selection period and that period. */
    val n: Int = 0, val period: String = "",
    /** The table's main number on the selection period: a share (0..1) for Alcance, Continuação and Nível; gross result per operation for Hora and Desfecho. */
    val value: Double = Double.NaN,
    /** The same count on the test period (out of sample). */
    val nTest: Int = 0, val valueTest: Double = Double.NaN, val testPeriod: String = "",
    /** Selection and test differ by more than 2 standard errors of the difference (errors clustered by day). */
    val unstable: Boolean = false,
    val fields: Map<String, Double> = emptyMap(),
) {
    val name get() = who.label
}

/** The council's reading at one moment. */
data class CouncilView(
    val time: Long,
    /** Side the stances refer to: +1 buy, -1 sell, 0 = no side (stances are about entering at all). */
    val side: Int,
    val interpreters: List<InterpreterNote>, val prophets: List<ProphetNote>,
    val favor: Int, val contra: Int, val neutral: Int,
    /** One line assembled from the counts above. */
    val summary: String,
    /** Why the council vetoes an entry now under its veto configuration (empty = it does not). */
    val veto: String = "",
) {
    fun interpreter(who: Interpreter) = interpreters.first { it.who == who }
    fun prophet(who: Prophet) = prophets.first { it.who == who }
}

/**
 * Which council vetoes are on. The defaults come from [OracleCouncilStats], written by the lab under its adoption rule;
 * [OFF] is the behaviour before the council existed and restores it.
 */
data class CouncilVeto(
    /** No entry when at least this many interpreters are against it (0 = off). */
    val contraK: Int = OracleCouncilStats.vetoContraK,
    /** No entry when the Profeta do Desfecho's table shows a negative gross result on the selection period for entries like it. */
    val desfecho: Boolean = OracleCouncilStats.vetoDesfecho,
    /** No entry when the Intérprete do Custo or the Intérprete da Execução manual is against it. */
    val cost: Boolean = OracleCouncilStats.vetoCost,
) {
    val active get() = contraK > 0 || desfecho || cost
    companion object { /** No veto: the council is information only. */ val OFF = CouncilVeto(0, false, false) }
}

/**
 * The prophets' tables of ONE instrument. Every row is [n selection, n test, value selection, value test, standard error
 * selection, standard error test, extras...]; the extras of each table are documented in [OracleCouncilStats].
 */
class CouncilTables(
    val selection: String, val test: String, val cost: Double,
    val alcance: Map<Int, DoubleArray>, val continuacao: Map<Int, DoubleArray>, val nivel: Map<Int, DoubleArray>, val hora: Map<Int, DoubleArray>, val desfecho: Map<Int, DoubleArray>,
    /** Entries with |consensus| >= 0.5 against the rest: [n, gross, SE] strong, [n, gross, SE] rest on selection, then the same six on test. */
    val strong: DoubleArray? = null,
) {
    companion object {
        /** The generated tables of [symbol]; null = not measured (every instrument but BTCUSDT). */
        fun of(symbol: String): CouncilTables? {
            val s = OracleCouncilStats; val a = s.alcance[symbol]; val c = s.continuacao[symbol]; val n = s.nivel[symbol]; val h = s.hora[symbol]; val d = s.desfecho[symbol]
            if (a == null && c == null && n == null && h == null && d == null) return null
            return CouncilTables(s.selection, s.test, s.cost, a ?: emptyMap(), c ?: emptyMap(), n ?: emptyMap(), h ?: emptyMap(), d ?: emptyMap(), s.strong[symbol])
        }
    }
}

/**
 * Market facts of one candle the council needs, taken from [Features] by [OracleCouncil.market]; the lab builds the
 * prophets' tables with the same function, so the live key and the table key cannot drift apart.
 */
class CouncilMarket(
    /** Last confirmed swing high / low (NaN = none yet) and the swing structure (+1 rising, -1 falling, 0 mixed). */
    val swingHigh: Double, val swingLow: Double, val structure: Int,
    /** Highest high and lowest low of the last [OracleCouncil.RANGE] candles. */
    val rangeHigh: Double, val rangeLow: Double,
    /** ATR percentile against the last 300 candles (0..1, NaN = not enough history). */
    val atrPct: Double,
    /** Trend context: 0 weak, 1 moderate, 2 strong (the same reading as the projection table). */
    val trend: Int,
    /** Signed body (close - open) of the last CLOSED candle, in ATR. */
    val bodyAtr: Double,
    /** Pivot level touched for the first time by the last closed candle: key of the Nível table, -1 = none; and that level. */
    val levelKey: Int, val levelPrice: Double,
)

/** Everything the council reads at one moment. Built by [OracleDesk]; tests build it by hand. */
class CouncilInput(
    val time: Long, val price: Double,
    /** ATR of the current candle (NaN = not measured). */
    val atr: Double,
    /** Round-trip cost per unit the desk is using. */
    val cost: Double, val level: OracleLevel, val cons: OracleConsensus?,
    /** Side in question: the operation's, else the reading's (0 = none); and what detected it (CONSENSO, RAPIDA, MOTOR or empty). */
    val side: Int, val kind: String,
    val op: OracleOp? = null, val opBars: Int = 0,
    /** Entry the arithmetic is made from: the operation's entry, else the current price. */
    val entry: Double = price,
    /** Price the signal was given at: the operation's entry, else the price when the reading appeared (NaN = no signal). */
    val signalPrice: Double = Double.NaN,
    /** Target and stop of the operation or of the entry being considered (NaN = none: the arithmetic uses 1 ATR each and says so). */
    val target: Double = Double.NaN, val stop: Double = Double.NaN, val projection: Projection? = null,
    /** Seconds elapsed inside the M1 candle (60 = closed). */
    val second: Int = 60, val closed: Boolean = true,
    /** Candles after which the desk closes an operation by time. */
    val timeLimit: Int = Oracle.HORIZON,
    /** Families that supported the side when the operation was opened. */
    val entryFamilies: List<String> = emptyList(),
    val market: CouncilMarket? = null,
)

/**
 * The council of ONE instrument. Stateless: the same input always gives the same view. [tables] null = nothing was
 * measured for the instrument and every prophet answers "não medido"; the interpreters are plain arithmetic and still speak.
 */
class OracleCouncil(val inst: Instrument, val tables: CouncilTables? = CouncilTables.of(inst.symbol), val veto: CouncilVeto = CouncilVeto()) {
    private val btc = inst == Instrument.BTCUSDT
    private val unit = if (btc) "US$ " else ""

    // ---- formatting without String.format (the council is read on every update) ----
    private fun StringBuilder.num(x: Double, dec: Int, sign: Boolean = false): StringBuilder {
        if (x.isNaN() || x.isInfinite()) return append("—")
        var p = 1L; repeat(dec) { p *= 10 }; val s = Math.round(abs(x) * p)
        if (x < 0 && s != 0L) append('−') else if (sign && s != 0L) append('+')
        append(s / p); if (dec > 0) { append(','); val fr = (s % p).toString(); repeat(dec - fr.length) { append('0') }; append(fr) }
        return this
    }
    private fun StringBuilder.pct(x: Double, dec: Int = 0) = num(100 * x, dec).append('%')
    private fun StringBuilder.count(n: Int): StringBuilder { val s = n.toString(); for (k in s.indices) { if (k > 0 && (s.length - k) % 3 == 0) append('.'); append(s[k]) }; return this }
    /** A price: BTC without cents and with thousands separators, anything else with two decimals. */
    private fun StringBuilder.px(x: Double): StringBuilder {
        if (x.isNaN()) return append("—")
        if (!btc) return num(x, 2)
        if (x < 0) append('−'); return count(Math.round(abs(x)).toInt())
    }
    private fun side(d: Int) = if (d > 0) "compra" else "venda"
    private fun sideCap(d: Int) = if (d > 0) "Compra" else "Venda"

    /** The council's reading of [x]: seven interpreter notes, five prophet notes, the counts and one summary line. */
    fun read(x: CouncilInput): CouncilView {
        val ints = ArrayList<InterpreterNote>(7)
        ints += estrutura(x); ints += custo(x); ints += tempo(x); ints += consenso(x); ints += regime(x); ints += saida(x); ints += execucao(x)
        val pros = ArrayList<ProphetNote>(5)
        pros += alcance(x); pros += continuacao(x); pros += nivel(x); pros += hora(x); pros += desfecho(x)
        var fav = 0; var con = 0; for (n in ints) { if (n.stance == CouncilStance.FAVOR) fav++ else if (n.stance == CouncilStance.CONTRA) con++ }
        val sb = StringBuilder(160)
        sb.append(if (x.op != null) "Conselho sobre a ${side(x.side).uppercase()} aberta: " else if (x.side != 0) "Conselho sobre a ${side(x.side).uppercase()}: " else "Conselho sem lado: ")
        sb.append(fav).append(" a favor, ").append(con).append(" contra, ").append(ints.size - fav - con).append(if (ints.size - fav - con == 1) " neutro." else " neutros.")
        if (con > 0) { sb.append(" Contra: "); var first = true; for (n in ints) if (n.stance == CouncilStance.CONTRA) { if (!first) sb.append(", "); sb.append(n.who.short); first = false }; sb.append('.') }
        val avail = pros.count { it.available }; val unst = pros.count { it.available && it.unstable }
        if (tables == null) sb.append(" Profetas: não medido para ${inst.symbol}.") else { sb.append(" Profetas com tabela agora: ").append(avail).append(" de ").append(pros.size); if (unst > 0) sb.append(" (").append(unst).append(if (unst == 1) " instável)" else " instáveis)"); sb.append('.') }
        return CouncilView(x.time, x.side, ints, pros, fav, con, ints.size - fav - con, sb.toString(), vetoReason(x, ints, pros, con))
    }

    private fun vetoReason(x: CouncilInput, ints: List<InterpreterNote>, pros: List<ProphetNote>, con: Int): String {
        if (!veto.active || x.side == 0 || x.op != null) return ""
        fun names(only: Boolean) = ints.filter { it.stance == CouncilStance.CONTRA && (!only || it.who == Interpreter.CUSTO || it.who == Interpreter.EXECUCAO) }.joinToString(", ") { it.who.short }
        if (veto.cost) names(true).let { if (it.isNotEmpty()) return "conselho contra ($it)" }
        if (veto.contraK > 0 && con >= veto.contraK) return "conselho: $con intérpretes contra (${names(false)})"
        // only the selection column decides: the test column of the table is never read by a rule
        if (veto.desfecho) pros[Prophet.DESFECHO.ordinal].let { if (it.available && it.value < 0) return "conselho: entradas como esta tiveram resultado bruto negativo no período de seleção (${it.n} casos)" }
        return ""
    }

    // =========================== interpreters ===========================

    private fun estrutura(x: CouncilInput): InterpreterNote {
        val m = x.market; val a = x.atr
        if (m == null || a.isNaN() || a <= 0) return InterpreterNote(Interpreter.ESTRUTURA, CouncilStance.NEUTRO, "Estrutura: sem candles suficientes para ler topos e fundos.")
        val w = m.rangeHigh - m.rangeLow; val pos = if (w > 0) ((x.price - m.rangeLow) / w).coerceIn(0.0, 1.0) else 0.5; val d = x.side
        val st = if (m.structure > 0) "topos e fundos ascendentes" else if (m.structure < 0) "topos e fundos descendentes" else "topos e fundos mistos"
        val piv = if (d > 0) m.swingLow else if (d < 0) m.swingHigh else Double.NaN; val pd = if (piv.isNaN()) Double.NaN else (x.price - piv) * d / a
        val sb = StringBuilder(150); val stance: CouncilStance
        if (d == 0) { stance = CouncilStance.NEUTRO; sb.append("Preço a ").pct(pos).append(" da faixa dos últimos $RANGE candles (").px(m.rangeLow).append(" a ").px(m.rangeHigh).append("); ").append(st).append('.') }
        else {
            val edge = if (d > 0) pos >= EDGE else pos <= 1 - EDGE; val room = if (d > 0) pos <= 1 - ROOM else pos >= ROOM
            if (edge) { stance = CouncilStance.CONTRA; sb.append(if (d > 0) "Comprando no topo" else "Vendendo no fundo").append(" da faixa de $RANGE candles (preço a ").pct(pos).append(" dela); ").append(st).append('.') }
            else if (m.structure == -d) { stance = CouncilStance.CONTRA; sb.append(sideCap(d)).append(" contra a estrutura: ").append(st).append("; preço a ").pct(pos).append(" da faixa.") }
            else if (m.structure == d) { stance = CouncilStance.FAVOR; sb.append(sideCap(d)).append(" a favor da estrutura: ").append(st).append("; preço a ").pct(pos).append(" da faixa.") }
            else if (room) { stance = CouncilStance.FAVOR; sb.append(sideCap(d)).append(if (d > 0) " na parte de baixo" else " na parte de cima").append(" da faixa de $RANGE candles (").pct(pos).append("); ").append(st).append('.') }
            else { stance = CouncilStance.NEUTRO; sb.append(sideCap(d)).append(" no meio da faixa de $RANGE candles (").pct(pos).append("); ").append(st).append('.') }
            if (!pd.isNaN()) { sb.append(if (d > 0) " Último fundo confirmado em " else " Último topo confirmado em ").px(piv)
                if (pd >= 0) sb.append(", a ").num(pd, 1).append(" ATR.") else sb.append(": o preço já está além dele.") }
        }
        return InterpreterNote(Interpreter.ESTRUTURA, stance, sb.toString(), mapOf("rangePos" to pos, "structure" to m.structure.toDouble(), "pivot" to piv, "pivotAtr" to pd))
    }

    private fun custo(x: CouncilInput): InterpreterNote {
        val a = x.atr; val c = x.cost
        val has = !x.target.isNaN() && !x.stop.isNaN()
        if (!has && (a.isNaN() || a <= 0)) return InterpreterNote(Interpreter.CUSTO, CouncilStance.NEUTRO, "Custo: sem alvo, stop ou volatilidade medida para fazer a conta.")
        val td = if (has) abs(x.target - x.entry) else a; val sd = if (has) abs(x.entry - x.stop) else a
        val be = Oracle.breakEven(td, sd, c); val r = Oracle.rr(td, sd); val sb = StringBuilder(200); val stance: CouncilStance
        if (td < Oracle.MIN_REWARD * c) { stance = CouncilStance.CONTRA; sb.append("Não paga o custo: alvo a ").append(unit).num(td, if (btc) 0 else 2).append(", menos de ").num(Oracle.MIN_REWARD, 0).append(" custos de ").num(c, 2).append('.') }
        else {
            stance = if (be.isNaN()) CouncilStance.NEUTRO else if (be >= BE_CONTRA) CouncilStance.CONTRA else if (be <= BE_FAVOR) CouncilStance.FAVOR else CouncilStance.NEUTRO
            sb.append(if (stance == CouncilStance.CONTRA) "Conta apertada: " else if (stance == CouncilStance.FAVOR) "Conta folgada: " else "Conta no limite: ")
            sb.append("alvo ").append(unit).num(td, if (btc) 0 else 2).append(", stop ").append(unit).num(sd, if (btc) 0 else 2).append(", custo ").num(c, 2).append("; retorno/risco ").num(r, 2)
            sb.append("; empata com ").pct(be, 1).append(" de alvo antes do stop (regra: contra a partir de ").pct(BE_CONTRA).append(", a favor até ").pct(BE_FAVOR).append(").")
        }
        if (!has) sb.append(" Sem projeção: conta feita com alvo e stop de 1 ATR.")
        val mh = x.op?.measuredHit ?: MeasuredHit.of(inst.symbol, x.level)
        if (mh != null) sb.append(" Contagem medida no nível (").append(mh.label).append("): ").pct(mh.share, 1).append(" em ").count(mh.n).append(" operações.") else sb.append(" Contagem medida: não medido para ${inst.symbol}.")
        return InterpreterNote(Interpreter.CUSTO, stance, sb.toString(), mapOf("targetDist" to td, "stopDist" to sd, "cost" to c, "rr" to r, "breakEven" to be, "costShare" to (if (td > 0) c / td else Double.NaN), "measuredShare" to (mh?.share ?: Double.NaN)))
    }

    private fun tempo(x: CouncilInput): InterpreterNote {
        val o = x.op; val sb = StringBuilder(140); val stance: CouncilStance
        if (o != null) {
            val p = o.projection; val left = x.timeLimit - x.opBars
            if (p == null) { stance = CouncilStance.NEUTRO; sb.append("Operação no candle ").append(x.opBars).append("; sem projeção de duração.") }
            else if (x.opBars > p.barsHigh) { stance = CouncilStance.CONTRA; sb.append("Operação no candle ").append(x.opBars).append(": passou dos ").append(p.barsLow).append(" a ").append(p.barsHigh).append(" candles que movimentos parecidos levaram.") }
            else { stance = CouncilStance.FAVOR; sb.append("Operação no candle ").append(x.opBars).append(", dentro dos ").append(p.barsLow).append(" a ").append(p.barsHigh).append(" candles que movimentos parecidos levaram.") }
            sb.append(if (left > 0) " Saída por tempo em $left candle${if (left == 1) "" else "s"}." else " Saída por tempo neste candle.")
            if (!x.closed) sb.append(" Candle em ").append(x.second).append(" s de 60.")
            return InterpreterNote(Interpreter.TEMPO, stance, sb.toString(), mapOf("second" to x.second.toDouble(), "opBars" to x.opBars.toDouble(), "barsLow" to (p?.barsLow?.toDouble() ?: Double.NaN), "barsHigh" to (p?.barsHigh?.toDouble() ?: Double.NaN), "barsLeft" to left.toDouble()))
        }
        if (x.closed) sb.append("Candle fechado: leitura completa do minuto.")
        else { sb.append("Candle em formação: ").append(x.second).append(" s de 60, faltam ").append((60 - x.second).coerceAtLeast(0)).append(" s para fechar.")
            if (x.side != 0 && x.level.intrabar) sb.append(" O nível ${x.level.label} pede ${x.level.holdSeconds} s de leitura sustentada.") }
        val p = x.projection; if (p != null && x.side != 0) sb.append(" Movimentos parecidos levaram ").append(p.barsLow).append(" a ").append(p.barsHigh).append(" candles.")
        return InterpreterNote(Interpreter.TEMPO, CouncilStance.NEUTRO, sb.toString(), mapOf("second" to x.second.toDouble(), "barsLow" to (p?.barsLow?.toDouble() ?: Double.NaN), "barsHigh" to (p?.barsHigh?.toDouble() ?: Double.NaN)))
    }

    private fun consenso(x: CouncilInput): InterpreterNote {
        val c = x.cons ?: return InterpreterNote(Interpreter.CONSENSO, CouncilStance.NEUTRO, "Consenso: sem dados dos especialistas.")
        var buy = 0; var sell = 0; for (v in c.families.values) { if (v >= FAMILY) buy++ else if (v <= -FAMILY) sell++ }
        val sb = StringBuilder(220); val d = x.side
        if (d == 0) { sb.append("Sem lado: consenso em ").num(c.score, 2, true).append("; ").append(buy).append(" de ").append(c.families.size).append(" famílias em compra, ").append(sell).append(" em venda.")
            return InterpreterNote(Interpreter.CONSENSO, CouncilStance.NEUTRO, sb.toString(), mapOf("score" to c.score, "favor" to buy.toDouble(), "against" to sell.toDouble(), "families" to c.families.size.toDouble())) }
        val fav = if (d > 0) buy else sell; val ag = if (d > 0) sell else buy
        val div = c.families.filter { it.value * d <= -0.4 }.keys
        val s = tables?.strong; val stretched = abs(c.score) >= Oracle.STRONG
        val strongWorse = s != null && s.size >= 6 && s[0] >= MIN_N && s[3] >= MIN_N && s[1] - s[4] < -2 * sqrt(s[2] * s[2] + s[5] * s[5])
        val stance = if (div.isNotEmpty() || ag >= fav) CouncilStance.CONTRA else if (stretched && strongWorse) CouncilStance.CONTRA else if (fav >= 3 && ag == 0) CouncilStance.FAVOR else CouncilStance.NEUTRO
        sb.append("Consenso ").num(c.score, 2, true).append(" (").append(c.agree).append("% do peso): ").append(fav).append(" de ").append(c.families.size).append(" famílias a favor da ").append(side(d)).append(", ").append(ag).append(" contra")
        if (div.isNotEmpty()) sb.append("; divergência forte: ").append(div.joinToString(", "))
        sb.append('.')
        if (stretched) { if (s != null && s.size >= 6 && s[0] >= MIN_N && s[3] >= MIN_N) { sb.append(" Consenso acima de 0,5: medido (").append(tables!!.selection).append("), essas entradas tiveram bruto ").num(s[1], 2, true).append(" por operação (n=").count(s[0].toInt()).append(") contra ").num(s[4], 2, true).append(" nas demais (n=").count(s[3].toInt()).append(')')
                sb.append(if (strongWorse) ": pior, por mais de 2 erros-padrão." else ": diferença dentro de 2 erros-padrão.")
                if (s.size >= 12 && s[6] >= MIN_N && s[9] >= MIN_N) sb.append(" No teste (").append(tables.test).append("): ").num(s[7], 2, true).append(" (n=").count(s[6].toInt()).append(") contra ").num(s[10], 2, true).append(" (n=").count(s[9].toInt()).append(").") }
            else sb.append(" Consenso acima de 0,5: comparação com as demais entradas não medida para ${inst.symbol}.") }
        return InterpreterNote(Interpreter.CONSENSO, stance, sb.toString(), mapOf("score" to c.score, "favor" to fav.toDouble(), "against" to ag.toDouble(), "families" to c.families.size.toDouble(), "divergent" to div.size.toDouble(),
            "strongGross" to (s?.getOrNull(1) ?: Double.NaN), "restGross" to (s?.getOrNull(4) ?: Double.NaN)))
    }

    private fun regime(x: CouncilInput): InterpreterNote {
        val a = x.atr; val c = x.cost; val m = x.market
        if (a.isNaN() || a <= 0 || c <= 0) return InterpreterNote(Interpreter.REGIME, CouncilStance.NEUTRO, "Volatilidade: não medida agora.")
        val ratio = a / c; val pc = m?.atrPct ?: Double.NaN
        val sd = if (x.stop.isNaN()) a else abs(x.entry - x.stop); val td = if (x.target.isNaN()) a else abs(x.target - x.entry)
        // 1.0 = the desk's cost gate binds (stop of 2 costs or target of MIN_REWARD costs)
        val margin = minOf(sd / (2 * c), td / (Oracle.MIN_REWARD * c)); val sb = StringBuilder(200); val stance: CouncilStance
        if (ratio < DEAD) { stance = CouncilStance.CONTRA; sb.append("Mercado morto: o candle médio de ").append(unit).num(a, if (btc) 0 else 2).append(" vale ").num(ratio, 1).append(" custos (regra: contra abaixo de ").num(DEAD, 0).append(").") }
        else if (!pc.isNaN() && pc < 0.10) { stance = CouncilStance.CONTRA; sb.append("Mercado parado: volatilidade no percentil ").num(100 * pc, 0).append(" dos últimos 300 candles; candle médio de ").num(ratio, 1).append(" custos.") }
        else if (ratio >= LIVE && !pc.isNaN() && pc >= 0.5) { stance = CouncilStance.FAVOR; sb.append("Volatilidade em expansão: candle médio de ").append(unit).num(a, if (btc) 0 else 2).append(" = ").num(ratio, 1).append(" custos, percentil ").num(100 * pc, 0).append(" dos últimos 300 candles.") }
        else { stance = CouncilStance.NEUTRO; sb.append("Volatilidade comum: candle médio de ").append(unit).num(a, if (btc) 0 else 2).append(" = ").num(ratio, 1).append(" custos"); if (!pc.isNaN()) sb.append(", percentil ").num(100 * pc, 0); sb.append('.') }
        sb.append(if (margin < 1.0) " O filtro de custo do Oráculo barra esta entrada." else if (margin < 1.5) " Filtro de custo perto de atuar (folga de " else " Folga do filtro de custo: ")
        if (margin >= 1.0) { sb.num(margin, 1).append("×"); sb.append(if (margin < 1.5) ")." else ".") }
        return InterpreterNote(Interpreter.REGIME, stance, sb.toString(), mapOf("atr" to a, "atrCost" to ratio, "atrPct" to pc, "gateMargin" to margin))
    }

    private fun saida(x: CouncilInput): InterpreterNote {
        val o = x.op ?: return InterpreterNote(Interpreter.SAIDA, CouncilStance.NEUTRO, "Sem operação aberta: nada a acompanhar.")
        val c = x.cons ?: return InterpreterNote(Interpreter.SAIDA, CouncilStance.NEUTRO, "Operação aberta sem dados dos especialistas: a tese não pode ser conferida agora.")
        val d = o.dir; var still = 0; for (f in x.entryFamilies) { val v = c.families[f]; if (v != null && v * d >= FAMILY) still++ }
        val total = x.entryFamilies.size; val ds = (x.price - o.stop) * d / o.atr; val dt = (o.target - x.price) * d / o.atr
        val flip = c.score * d < 0 || c.fast * d <= -0.25; val weak = total > 0 && still * 2 < total
        val stance = if (flip || weak) CouncilStance.CONTRA else if (c.score * d >= o.score0 * 0.5) CouncilStance.FAVOR else CouncilStance.NEUTRO
        val sb = StringBuilder(200)
        sb.append(if (stance == CouncilStance.CONTRA) "Tese enfraquecida: " else if (stance == CouncilStance.FAVOR) "Tese viva: " else "Tese em dúvida: ")
        if (total > 0) sb.append(still).append(" de ").append(total).append(" famílias da entrada ainda apoiam a ").append(side(d)) else sb.append("nenhuma família apoiava a ${side(d)} na entrada (gatilho do motor)")
        sb.append("; stop a ").num(ds, 1).append(" ATR, alvo a ").num(dt, 1).append(" ATR.")
        if (flip) sb.append(" Risco de virada: consenso em ").num(c.score, 2, true).append(", leitura rápida em ").num(c.fast, 2, true).append('.')
        return InterpreterNote(Interpreter.SAIDA, stance, sb.toString(), mapOf("stillSupport" to still.toDouble(), "entrySupport" to total.toDouble(), "stopAtr" to ds, "targetAtr" to dt, "flipRisk" to (if (flip) 1.0 else 0.0)))
    }

    private fun execucao(x: CouncilInput): InterpreterNote {
        val d = x.side; val sp = x.signalPrice; val a = x.op?.atr ?: x.atr
        if (d == 0 || sp.isNaN() || a.isNaN() || a <= 0) return InterpreterNote(Interpreter.EXECUCAO, CouncilStance.NEUTRO, "Sem sinal de entrada agora.")
        val drift = (x.price - sp) * d; val da = drift / a; val dc = if (x.cost > 0) drift / x.cost else Double.NaN
        val limit = sp + d * CHASE_ATR * a; val sd = if (x.stop.isNaN()) a else abs(sp - x.stop)
        val chased = da > CHASE_ATR; val sunk = drift < -HALF_STOP * sd; val sb = StringBuilder(220)
        if (chased) sb.append("Entrada passou: o preço já andou ").num(da, 2).append(" ATR (").num(dc, 1).append(" custos) a favor desde o sinal em ").px(sp).append("; a regra aceita até ").num(CHASE_ATR, 2).append(" ATR (").px(limit).append(").")
        else if (sunk) sb.append("Entrada passou: o preço já voltou ").num(-da, 2).append(" ATR contra o sinal em ").px(sp).append(", mais da metade do caminho até o stop.")
        else { sb.append("Entrada ainda válida até ").px(limit).append(" (regra: até ").num(CHASE_ATR, 2).append(" ATR além do preço sinalizado, ").px(sp).append("); agora a ").num(da, 2, true).append(" ATR")
            if (!dc.isNaN()) sb.append(" (").num(dc, 1, true).append(" custos)"); sb.append('.') }
        return InterpreterNote(Interpreter.EXECUCAO, if (chased || sunk) CouncilStance.CONTRA else CouncilStance.FAVOR, sb.toString(), mapOf("signalPrice" to sp, "driftAtr" to da, "driftCost" to dc, "validUntil" to limit, "passed" to (if (chased || sunk) 1.0 else 0.0)))
    }

    // =========================== prophets ===========================

    private fun silent(who: Prophet, why: String, text: String, n: Int = 0) = ProphetNote(who, false, text, why, n, tables?.selection ?: "", testPeriod = tables?.test ?: "")
    private fun unmeasured(who: Prophet) = silent(who, NOT_MEASURED, "${who.label}: não medido para ${inst.symbol}.")
    private fun small(who: Prophet, row: DoubleArray?, what: String) = silent(who, SMALL, "${who.label}: amostra pequena para $what (${row?.get(0)?.toInt() ?: 0} casos no período de seleção; mínimo $MIN_N).", row?.get(0)?.toInt() ?: 0)

    /** The test column next to the selection one, and the instability mark. Returns whether the table is unstable. */
    private fun StringBuilder.outOfSample(t: CouncilTables, row: DoubleArray, share: Boolean): Boolean {
        if (row[1] < MIN_N) { append(" No teste (").append(t.test).append(") a amostra é pequena (n=").count(row[1].toInt()).append("): não conferido fora da amostra."); return false }
        append(" No teste (").append(t.test).append(", n=").count(row[1].toInt()).append("): "); if (share) pct(row[3], 1) else num(row[3], 2, true); append('.')
        val u = unstable(row); if (u) append(" INSTÁVEL: seleção e teste diferem em mais de 2 erros-padrão; esta tabela não se repetiu fora da amostra.")
        return u
    }
    private fun note(who: Prophet, t: CouncilTables, row: DoubleArray, text: String, unstable: Boolean, fields: Map<String, Double>) =
        ProphetNote(who, true, text, "", row[0].toInt(), t.selection, row[2], row[1].toInt(), row[3], t.test, unstable, fields)

    private fun alcance(x: CouncilInput): ProphetNote {
        val t = tables ?: return unmeasured(Prophet.ALCANCE); val m = x.market
        val key = if (m == null) -1 else alcanceKey(m, x.kind)
        if (x.side == 0 || key < 0) return silent(Prophet.ALCANCE, NOT_NOW, "Profeta do Alcance: sem leitura de lado agora; a tabela é contada a partir de uma leitura do Oráculo.")
        val what = "${VOL_NAMES[key / 3]}, ${KIND_NAMES[key % 3]}"
        val row = t.alcance[key]?.takeIf { it[0] >= MIN_N && it.size >= 15 } ?: return small(Prophet.ALCANCE, t.alcance[key], what)
        val sb = StringBuilder(380); val a = x.atr
        sb.append("Em ").count(row[0].toInt()).append(" leituras parecidas (").append(what).append("; ").append(t.selection).append("), nos $REACH_BARS candles seguintes o preço andou ≥ ").num(REACH_ATR, 1).append(" ATR a favor antes de ≥ ").num(REACH_ATR, 1).append(" ATR contra em ").pct(row[2], 1)
        sb.append(" delas e o contrário em ").pct(row[14], 1).append(" (candle que toca os dois conta como contra). Mediana a favor ").num(row[7], 2).append(" ATR")
        if (!a.isNaN() && a > 0) sb.append(" (").append(unit).num(row[7] * a, if (btc) 0 else 2).append(')')
        sb.append(", contra ").num(row[10], 2).append(" ATR"); if (!a.isNaN() && a > 0) sb.append(" (").append(unit).num(row[10] * a, if (btc) 0 else 2).append(')'); sb.append('.')
        val u = sb.outOfSample(t, row, true); val k = if (a.isNaN()) Double.NaN else a
        return note(Prophet.ALCANCE, t, row, sb.toString(), u, mapOf("favFirst" to row[2], "advFirst" to row[14], "mfeQ25" to row[6], "mfeQ50" to row[7], "mfeQ75" to row[8], "maeQ25" to row[9], "maeQ50" to row[10], "maeQ75" to row[11],
            "mfeQ50Usd" to row[7] * k, "maeQ50Usd" to row[10] * k, "mfeQ50Test" to row[12], "maeQ50Test" to row[13]))
    }

    private fun continuacao(x: CouncilInput): ProphetNote {
        val t = tables ?: return unmeasured(Prophet.CONTINUACAO); val m = x.market ?: return silent(Prophet.CONTINUACAO, NOT_NOW, "Profeta da Continuação: sem candles suficientes.")
        val key = continuacaoKey(m.bodyAtr)
        if (key < 0) return silent(Prophet.CONTINUACAO, NOT_NOW, StringBuilder(120).append("Profeta da Continuação: o último candle fechado não foi de impulso (corpo de ").num(abs(m.bodyAtr), 1).append(" ATR; a tabela começa em ").num(IMPULSE[0], 1).append(" ATR).").toString())
        val up = key % 2 == 1; val cls = key / 2; val what = "impulso de ${if (up) "alta" else "baixa"} com corpo ${IMPULSE_NAMES[cls]}"
        val row = t.continuacao[key]?.takeIf { it[0] >= MIN_N && it.size >= 9 } ?: return small(Prophet.CONTINUACAO, t.continuacao[key], what)
        val sb = StringBuilder(340)
        sb.append("Depois de ").count(row[0].toInt()).append(" candles de ").append(what).append(" (").append(t.selection).append("), o fechamento $CONT_BARS candles depois estava além do fechamento do impulso em ").pct(row[2], 1)
        sb.append(" deles e tinha devolvido metade do corpo ou mais em ").pct(row[6], 1).append("; movimento médio de ").num(row[7], 2, true).append(" ATR no sentido do impulso.")
        val u = sb.outOfSample(t, row, true)
        return note(Prophet.CONTINUACAO, t, row, sb.toString(), u, mapOf("continued" to row[2], "gaveBackHalf" to row[6], "meanMoveAtr" to row[7], "gaveBackHalfTest" to row[8], "impulseDir" to (if (up) 1.0 else -1.0), "bodyAtr" to m.bodyAtr))
    }

    private fun nivel(x: CouncilInput): ProphetNote {
        val t = tables ?: return unmeasured(Prophet.NIVEL); val m = x.market ?: return silent(Prophet.NIVEL, NOT_NOW, "Profeta do Nível: sem candles suficientes.")
        val key = m.levelKey
        if (key < 0) return silent(Prophet.NIVEL, NOT_NOW, "Profeta do Nível: o último candle fechado não tocou pela primeira vez um topo ou fundo confirmado.")
        val row = t.nivel[key]?.takeIf { it[0] >= MIN_N && it.size >= 7 } ?: return small(Prophet.NIVEL, t.nivel[key], LEVEL_NAMES[key])
        val sb = StringBuilder(320)
        sb.append("Nível ").px(m.levelPrice).append(": depois de ").count(row[0].toInt()).append(" casos de ").append(LEVEL_NAMES[key]).append(" (").append(t.selection).append("), o fechamento $LEVEL_BARS candles depois estava além do nível em ").pct(row[2], 1)
        sb.append(" deles (rompimento sustentado) e de volta para dentro em ").pct(1 - row[2], 1).append("; distância média de ").num(row[6], 2, true).append(" ATR além do nível.")
        val u = sb.outOfSample(t, row, true)
        return note(Prophet.NIVEL, t, row, sb.toString(), u, mapOf("held" to row[2], "failed" to 1 - row[2], "meanBeyondAtr" to row[6], "level" to m.levelPrice, "breakDir" to (if (key < 2) 1.0 else -1.0)))
    }

    private fun hora(x: CouncilInput): ProphetNote {
        val t = tables ?: return unmeasured(Prophet.HORA); val h = hourOf(x.time)
        val row = t.hora[h]?.takeIf { it[0] >= MIN_N && it.size >= 10 } ?: return small(Prophet.HORA, t.hora[h], "as $h h UTC")
        val sb = StringBuilder(320)
        sb.append("Entradas do Oráculo às ").append(h).append(" h UTC (").count(row[0].toInt()).append(" operações, nível ${OracleLevel.AGRESSIVO.label}, candle fechado; ").append(t.selection).append("): bruto ").num(row[2], 2, true).append(" e líquido ").num(row[6], 2, true)
        sb.append(" por operação, com custo de ").num(t.cost, 2).append("; amplitude média do candle de 1 minuto nessa hora: ").append(unit).num(row[8], if (btc) 0 else 2).append('.')
        val u = sb.outOfSample(t, row, false)
        return note(Prophet.HORA, t, row, sb.toString(), u, mapOf("hour" to h.toDouble(), "gross" to row[2], "net" to row[6], "grossTest" to row[3], "netTest" to row[7], "meanRange" to row[8], "meanRangeTest" to row[9]))
    }

    private fun desfecho(x: CouncilInput): ProphetNote {
        val t = tables ?: return unmeasured(Prophet.DESFECHO); val m = x.market
        val key = if (m == null) -1 else desfechoKey(m, x.kind)
        if (x.side == 0 || key < 0) return silent(Prophet.DESFECHO, NOT_NOW, "Profeta do Desfecho: sem leitura de lado agora; o placar é das entradas do Oráculo.")
        val what = "${TREND_NAMES[key / 6]}, volatilidade ${if (key / 3 % 2 == 1) "alta" else "baixa"}, ${KIND_NAMES[key % 3]}"
        val row = t.desfecho[key]?.takeIf { it[0] >= MIN_N && it.size >= 16 } ?: return small(Prophet.DESFECHO, t.desfecho[key], what)
        val sb = StringBuilder(400)
        sb.append("Em ").count(row[0].toInt()).append(" entradas do Oráculo como esta (").append(what).append("; nível ${OracleLevel.AGRESSIVO.label}, candle fechado; ").append(t.selection).append("): ")
        sb.pct(row[6]).append(" terminaram no alvo, ").pct(row[7]).append(" no stop, ").pct(row[8]).append(" por virada e ").pct(row[9]).append(" por tempo; bruto ").num(row[2], 2, true).append(" e líquido ").num(row[10], 2, true).append(" por operação, com custo de ").num(t.cost, 2).append('.')
        val u = sb.outOfSample(t, row, false)
        return note(Prophet.DESFECHO, t, row, sb.toString(), u, mapOf("gross" to row[2], "net" to row[10], "target" to row[6], "stop" to row[7], "flip" to row[8], "time" to row[9], "grossTest" to row[3], "netTest" to row[11],
            "targetTest" to row[12], "stopTest" to row[13], "flipTest" to row[14], "timeTest" to row[15]))
    }

    companion object {
        /** Candles of the range the structure interpreter measures the entry against. */
        const val RANGE = 20
        /** Buying at or above this share of the range (selling at or below 1 - it) is "at the edge"; [ROOM] is the far side of the range. */
        const val EDGE = 0.80; const val ROOM = 0.65
        /** Break-even share at or above which the cost interpreter is against, and at or below which it is in favour. */
        const val BE_CONTRA = 0.62; const val BE_FAVOR = 0.55
        /** ATR in round-trip costs: below [DEAD] the market is dead for a scalp, from [LIVE] on (with the ATR in its upper half) it is expanding. */
        const val DEAD = 4.0; const val LIVE = 8.0
        /** A family counts as taking a side from this absolute score. */
        const val FAMILY = 0.2
        /** The manual entry is still valid up to this many ATR beyond the signalled price, and down to [HALF_STOP] of the stop distance against it. */
        const val CHASE_ATR = 0.25; const val HALF_STOP = 0.5
        /** A prophet does not speak from fewer cases than this. */
        const val MIN_N = 300
        /** Alcance: candles looked ahead and the distance, in ATR, of the "which came first" count. */
        const val REACH_BARS = 5; const val REACH_ATR = 0.5
        /** Continuação: candles looked ahead; lower bounds, in ATR, of the three impulse classes. */
        const val CONT_BARS = 3
        val IMPULSE = doubleArrayOf(1.0, 1.5, 2.5)
        /** Nível: candles looked ahead. */
        const val LEVEL_BARS = 5
        const val NOT_MEASURED = "não medido"; const val SMALL = "amostra pequena"; const val NOT_NOW = "não se aplica agora"
        val KINDS = listOf("CONSENSO", "RAPIDA", "MOTOR")
        val KIND_NAMES = listOf("consenso ponderado", "leitura rápida", "motor principal")
        val VOL_NAMES = listOf("volatilidade baixa", "volatilidade média", "volatilidade alta")
        val TREND_NAMES = listOf("tendência fraca", "tendência moderada", "tendência forte")
        val IMPULSE_NAMES = listOf("de 1,0 a 1,5 ATR", "de 1,5 a 2,5 ATR", "acima de 2,5 ATR")
        val LEVEL_NAMES = listOf("topo rompido com fechamento acima", "topo tocado com fechamento abaixo", "fundo rompido com fechamento abaixo", "fundo tocado com fechamento acima")

        fun hourOf(time: Long) = ((time / 3_600_000L) % 24).toInt()
        /** Alcance cell: ATR-percentile tercile x what detected the reading; -1 = no cell. */
        fun alcanceKey(m: CouncilMarket, kind: String): Int { val k = KINDS.indexOf(kind); if (k < 0 || m.atrPct.isNaN()) return -1; return (if (m.atrPct < 1.0 / 3) 0 else if (m.atrPct < 2.0 / 3) 1 else 2) * 3 + k }
        /** Continuação cell: impulse size class x direction (odd = up); -1 = the candle was not an impulse. */
        fun continuacaoKey(bodyAtr: Double): Int { val b = abs(bodyAtr); if (bodyAtr.isNaN() || b < IMPULSE[0]) return -1; return (if (b < IMPULSE[1]) 0 else if (b < IMPULSE[2]) 1 else 2) * 2 + (if (bodyAtr > 0) 1 else 0) }
        /** Desfecho cell: trend context x ATR above its median x what detected the entry; -1 = no cell. */
        fun desfechoKey(m: CouncilMarket, kind: String): Int { val k = KINDS.indexOf(kind); if (k < 0 || m.atrPct.isNaN()) return -1; return (m.trend * 2 + (if (m.atrPct >= 0.5) 1 else 0)) * 3 + k }
        /** Selection and test values of a table row differ by more than 2 standard errors of their difference. */
        fun unstable(row: DoubleArray) = abs(row[2] - row[3]) > 2 * sqrt(row[4] * row[4] + row[5] * row[5])

        /**
         * The market facts of candle [i] of [f]. [closed] false = candle [i] is still forming: the body and the level touch are then
         * read from the candle before it, the last closed one. Null when there is not enough history. Uses candles 0..i only.
         */
        fun market(f: Features, i: Int, closed: Boolean, c: EngineConfig): CouncilMarket? {
            val j = if (closed) i else i - 1
            if (j < RANGE + 1 || i >= f.n) return null
            var hi = f.s.h[i]; var lo = f.s.l[i]; for (k in i - RANGE + 1 until i) { if (f.s.h[k] > hi) hi = f.s.h[k]; if (f.s.l[k] < lo) lo = f.s.l[k] }
            val a = f.atr[j]; val body = if (a.isNaN() || a <= 0) Double.NaN else (f.s.c[j] - f.s.o[j]) / a
            // a level is the swing visible BEFORE candle j; the touch counts once, on the first candle that trades beyond it
            val lh = f.swingHigh[j - 1]; val ll = f.swingLow[j - 1]; var key = -1; var lp = Double.NaN
            if (!lh.isNaN() && f.s.h[j] > lh && f.s.h[j - 1] <= lh) { key = if (f.s.c[j] > lh) 0 else 1; lp = lh }
            else if (!ll.isNaN() && f.s.l[j] < ll && f.s.l[j - 1] >= ll) { key = if (f.s.c[j] < ll) 2 else 3; lp = ll }
            return CouncilMarket(f.swingHigh[i], f.swingLow[i], f.structure[i], hi, lo, f.atrPct[i], DurationModel.bucket(f, i, c) / 4, body, key, lp)
        }
    }
}
