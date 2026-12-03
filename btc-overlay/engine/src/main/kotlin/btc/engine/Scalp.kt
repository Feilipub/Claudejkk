package btc.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/** The three operational states of the 5.0 scalping engine. SAIA DA OPERAÇÃO is an independent alert ([ScalpSignal.exit]). */
enum class ScalpState(val label: String) { COMPRA("COMPRA"), VENDA("VENDA"), AGUARDAR("AGUARDAR") }

/** Setup quality shown to the user. INVALID = the data needed by the signal is late or incomplete. */
enum class Quality(val label: String) {
    A_PLUS("A+"), A("A"), B("B"), C("C"), INVALID("INVÁLIDO");
    companion object { fun of(g: Grade) = entries[g.ordinal] }
}

/** Three-step scale used for momentum, pressure and reversal risk. */
enum class Level(val weak: String, val risk: String) { BAIXO("FRACO", "baixo"), MODERADO("MODERADO", "moderado"), ELEVADO("FORTE", "elevado") }

/** How demanding the engine is before it calls a trade: the lowest setup grade that may open one. */
enum class Sensitivity(val label: String, val minGrade: Grade) {
    CONSERVADOR("Conservador (só A+)", Grade.A_PLUS), EQUILIBRADO("Equilibrado (A+ e A)", Grade.A), AGRESSIVO("Agressivo (A+, A e B)", Grade.B),
}

/**
 * Tunables of the scalping layer. Defaults are the values chosen by the scalping lab on training +
 * validation data (`btc-overlay/docs/scalp-lab-report.md`); the report also shows what they did out of sample.
 */
data class ScalpConfig(
    val sensitivity: Sensitivity = Sensitivity.CONSERVADOR,
    /** The move is over when the close gives back this many ATR (ATR of the entry candle) from the best close. */
    val trailAtr: Double = 2.5,
    /** A scalp is never carried longer than this many M1 candles. */
    val maxBars: Int = 30,
    /** Close on the exit-risk score of the Exit Intelligence Engine as well. */
    val riskExit: Boolean = false,
    /** Candles the SAIA DA OPERAÇÃO alert stays on screen after the exit. */
    val exitHoldBars: Int = 2,
    /** Candles without a new entry after an exit (a confirmed opposite signal is never delayed). */
    val cooldownBars: Int = 1,
    /** Entries are taken only when the market regime of the signal candle is one of these (null = any regime). */
    val regimes: Set<Regime>? = null,
) {
    /** The regime filter also demands that a directional regime points the same way as the signal. */
    fun regimeAllows(r: Regime, dir: Int): Boolean {
        val set = regimes ?: return true
        if (r !in set) return false
        return when (r) { Regime.FORTE_ALTA, Regime.ALTA_MODERADA -> dir > 0; Regime.FORTE_BAIXA, Regime.BAIXA_MODERADA -> dir < 0; else -> true }
    }
}

/** The scalp being followed (virtual: derived from prices, never a real fill). */
data class ScalpPos(val dir: Int, val entry: Double, val entryTime: Long, val entryBar: Long, val atr0: Double, val best: Double, val quality: Quality, val bucket: Int, val regime: Regime = Regime.LATERAL)

/** A finished virtual scalp. [pnlNet] is in price units per 1 unit of the instrument, after the round-trip cost. */
data class ScalpTrade(val dir: Int, val entryTime: Long, val exitTime: Long, val entry: Double, val exit: Double, val pnlNet: Double,
                      val bars: Int, val quality: Quality, val reason: String, val bucket: Int, val regime: Regime) {
    val win get() = pnlNet > 0
}

data class ScalpStateData(val pos: ScalpPos? = null, val lastExitBar: Long = Long.MIN_VALUE, val lastExitWhy: String = "", val cooldownUntil: Long = Long.MIN_VALUE)

/** One family of indicators seen from the signal's direction. */
data class FamilyView(val group: Group, /** Mean vote toward the signal direction, -1..1. */ val toward: Double, val available: Int, val total: Int)

/** Everything the panels show about one instrument at one moment. Every number comes from real data of that moment. */
data class ScalpSignal(
    val symbol: String, val state: ScalpState,
    /** Direction being formed inside the open candle and not yet confirmed at a close (0 = none). */
    val early: Int,
    /** SAIA DA OPERAÇÃO: the scalp that was being followed lost its justification. */
    val exit: Boolean, val exitWhy: String,
    /** The followed scalp is losing strength (first exit level). */
    val attention: Boolean, val reversal: Boolean,
    val price: Double, val time: Long,
    /** Direction the numbers below refer to: the followed scalp, else the forming signal, else the dominant side. */
    val dir: Int,
    /** 0..100 description of how strong the evidence is. It is not a probability. */
    val strength: Int,
    /** Out-of-sample share of past signals of this quality that ended with profit after costs; null = never measured. */
    val confidence: Double?, val confidenceN: Int,
    val quality: Quality,
    val momentum: Level, val pressure: Level?, val pressureSide: Int,
    val pros: List<String>, val cons: List<String>, val families: List<FamilyView>,
    val reason: String, val validity: String,
    /** Share of the indicators that had real data, 0..100, and what is missing. */
    val dataQuality: Int, val dataProblems: List<String>,
    val latencyMicros: Long,
    val duration: DurationEstimate?,
    val risk: Int, val riskWhy: List<String>,
    val regime: Regime, val atr: Double,
    val pos: ScalpPos?, val ageBars: Int,
    /** Non-empty = signals are blocked and why (late data, missing history). */
    val blocked: String = "",
) {
    val favor get() = pros.size
    val against get() = cons.size
    /** Gross result of the followed scalp in price units. */
    val pnl get() = pos?.let { (price - it.entry) * it.dir } ?: 0.0
}

/** SCALPING ENGINE: one pure step per candle, shared by the app, the paper log and the lab. */
object ScalpEngine {
    class Step(val state: ScalpStateData, val signal: ScalpSignal?, val closed: ScalpTrade?, val opened: Boolean, val trigger: Int)

    /**
     * @param detail false = only the state machine (the lab runs millions of candles); true = also the full [ScalpSignal].
     * @param commit false = the candle is still open: nothing is opened or closed, the step only previews.
     */
    fun step(st: ScalpStateData, f: Features, i: Int, times: LongArray, c: EngineConfig, sc: ScalpConfig, inst: Instrument,
             detail: Boolean = true, commit: Boolean = true): Step {
        val t0 = System.nanoTime()
        val bar = times[i] / 60_000; val px = f.close[i]; val atr = f.atr[i]
        val sideways = SidewaysDetector.score(f, i, c)
        val regime = RegimeEngine.classify(f, i, c, sideways)
        val v = ConsensusEngine.view(f, i, c, regime)
        val cfg = if (c.minGrade == sc.sensitivity.minGrade) c else c.copy(minGrade = sc.sensitivity.minGrade)
        val trigger = EngineSignal.of(f, i, v, sideways, regime, cfg).let { if (it != 0 && !sc.regimeAllows(regime, it)) 0 else it }
        var pos = st.pos; var lastExit = st.lastExitBar; var exitWhy = st.lastExitWhy; var cooldown = st.cooldownUntil
        var closed: ScalpTrade? = null; var opened = false
        var risk = 0; var riskWhy: List<String> = emptyList(); var rev = 0; var closeWhy: String? = null
        val th = minOf(0.99, c.threshold + if (sideways >= c.sidewaysScoreOn) c.sidewaysThresholdBoost else 0.0)
        if (pos != null) {
            val p0 = pos
            val p = if ((px - p0.best) * p0.dir > 0) p0.copy(best = px) else p0
            val age = (bar - p.entryBar).toInt()
            if (age > 0) {
                rev = ReversalIntelligence.score(f, i, p.dir).first
                val pi = PositionInfo(p.dir, p.entry, p.entryTime, p.entryBar, Grade.entries[minOf(p.quality.ordinal, 3)], regime, p.best, p.entry)
                val e = ExitIntelligence.risk(f, i, pi, v, th, regime, rev, bar, c); risk = e.first; riskWhy = e.second
                closeWhy = when {
                    trigger == -p.dir -> "sinal contrário confirmado"
                    (p.best - px) * p.dir >= sc.trailAtr * p.atr0 -> "o preço devolveu ${fmt1(sc.trailAtr)} ATR desde o melhor ponto"
                    sc.riskExit && risk >= c.exitRiskOn -> "a operação perdeu a justificativa: " + riskWhy.take(3).joinToString(", ")
                    age >= sc.maxBars -> "tempo máximo de ${sc.maxBars} candles"
                    else -> null
                }
            }
            pos = p
            if (closeWhy != null && commit) {
                closed = ScalpTrade(p.dir, p.entryTime, times[i], p.entry, px, (px - p.entry) * p.dir - inst.defaultCost, age, p.quality, closeWhy, p.bucket, p.regime)
                pos = null; lastExit = bar; exitWhy = closeWhy; cooldown = bar + sc.cooldownBars
            }
        }
        val canOpen = pos == null && trigger != 0 && atr > 0 && (bar > cooldown || closed?.dir == -trigger)
        var grade: Grade? = null
        if (canOpen && commit) {
            grade = EntryConfirmation.evaluate(f, i, trigger, v, sideways, regime, c).grade
            pos = ScalpPos(trigger, px, times[i], bar, atr, px, Quality.of(grade), DurationModel.bucket(f, i, c), regime); opened = true
        }
        val next = if (commit) ScalpStateData(pos, lastExit, exitWhy, cooldown) else st
        if (!detail) return Step(next, null, closed, opened, trigger)

        // ---- the full description of this moment ----
        val shown = if (commit) pos else st.pos
        val early = if (!commit && st.pos == null && trigger != 0 && bar > st.cooldownUntil) trigger else if (!commit && st.pos != null && trigger == -st.pos.dir) trigger else 0
        val dir = shown?.dir ?: if (early != 0) early else if (v.dominant != 0) v.dominant else 1
        val entry = EntryConfirmation.evaluate(f, i, dir, v, sideways, regime, c)
        val with = if (dir > 0) v.weightedBuy else v.weightedSell; val agree = if (dir > 0) v.agreeBuy else v.agreeSell
        val strength = (100 * (0.4 * minOf(1.0, with / 0.6) + 0.2 * agree + 0.4 * entry.score / 100.0)).roundToInt().coerceIn(0, 100)
        val pros = ArrayList<String>(); val cons = ArrayList<String>()
        for (k in f.indicators.indices) if (f.avail[k][i]) { val vt = f.votes[k][i].toInt(); if (vt == dir) pros += f.indicators[k].name else if (vt == -dir) cons += f.indicators[k].name }
        val families = Group.entries.map { FamilyView(it, v.toward(it, dir), v.groupAvail[it.ordinal], v.groupTotal[it.ordinal]) }
        val mom = abs(v.groupMean(Group.MOMENTUM).orZero()).let { if (it >= 0.6) Level.ELEVADO else if (it >= 0.3) Level.MODERADO else Level.BAIXO }
        val flow = v.groupMean(Group.FLUXO)
        val pressure = if (!v.has(Group.FLUXO)) null else abs(flow).let { if (it >= 0.5) Level.ELEVADO else if (it >= 0.2) Level.MODERADO else Level.BAIXO }
        val quality = shown?.quality ?: Quality.of(entry.grade)
        val stat = ScalpStats.quality[inst.symbol]?.get(quality)
        val exitOn = shown == null && lastExit != Long.MIN_VALUE && bar - (if (commit) lastExit else st.lastExitBar) <= sc.exitHoldBars
        val sig = ScalpSignal(
            inst.symbol, if (shown == null) ScalpState.AGUARDAR else if (shown.dir > 0) ScalpState.COMPRA else ScalpState.VENDA,
            early, exitOn || (!commit && closeWhy != null), if (exitOn) exitWhy else closeWhy ?: "",
            shown != null && closeWhy == null && risk >= c.attentionRiskOn, shown != null && rev >= c.reversalScoreOn,
            px, times[i], dir, strength, stat?.second, stat?.first ?: 0, quality, mom, pressure, if (flow.orZero() >= 0) 1 else -1,
            pros, cons, families, reason(f, i, dir, families, shown != null || early != 0 || trigger != 0, entry),
            if (shown != null) "válido enquanto o preço não devolver ${fmt1(sc.trailAtr)} ATR (${fmt1(sc.trailAtr * shown.atr0)}) desde o melhor ponto e não surgir sinal contrário"
            else "o sinal só vale depois de confirmado no fechamento do candle M1",
            if (v.total == 0) 0 else 100 * v.available / v.total, emptyList(), (System.nanoTime() - t0) / 1000,
            DurationModel.estimate(inst, shown?.bucket ?: DurationModel.bucket(f, i, c), shown?.let { (bar - it.entryBar).toInt() } ?: 0, risk, f, i, c),
            risk, riskWhy, regime, atr, shown, shown?.let { (bar - it.entryBar).toInt() } ?: 0,
        )
        return Step(next, sig, closed, opened, trigger)
    }

    private fun reason(f: Features, i: Int, dir: Int, fam: List<FamilyView>, active: Boolean, e: EntryConfirmation.Result): String {
        val kind = when {
            f.voteOf(f.idx("Qualidade de Rompimento"), i) == dir -> "rompimento"
            f.fakeout[i] == dir -> "falso rompimento contra o lado oposto"
            f.rejection[i] == dir -> "rejeição com pavio longo"
            f.structure[i] == dir -> "continuação da estrutura"
            else -> "consenso dos indicadores"
        }
        val forIt = fam.filter { it.available > 0 && it.toward >= 0.3 }.sortedByDescending { it.toward }.take(3).map { it.group.label.lowercase() }
        val againstIt = fam.filter { it.available > 0 && it.toward <= -0.3 }.sortedBy { it.toward }.take(2).map { it.group.label.lowercase() }
        val sb = StringBuilder(if (active) kind else "sem configuração: " + (e.reasons.take(2).joinToString(", ").ifEmpty { "consenso insuficiente" }))
        if (forIt.isNotEmpty()) sb.append("; a favor: ").append(forIt.joinToString(", "))
        if (againstIt.isNotEmpty()) sb.append("; contra: ").append(againstIt.joinToString(", "))
        return sb.toString()
    }

    internal fun fmt1(x: Double) = String.format(java.util.Locale.US, "%.2f", x).trimEnd('0').trimEnd('.')

    /** Outcome of the trailing rule from candle [i] in direction [d]: (candles held, exit close). Used by the lab to measure durations. */
    fun trailOutcome(f: Features, i: Int, d: Int, trailAtr: Double, maxBars: Int): Pair<Int, Double> {
        val a = f.atr[i]; var best = f.close[i]; val n = f.close.size
        var k = 1
        while (k <= maxBars && i + k < n) {
            val px = f.close[i + k]
            if ((px - best) * d > 0) best = px
            if ((best - px) * d >= trailAtr * a) return k to px
            k++
        }
        val last = minOf(i + maxBars, n - 1)
        return (last - i) to f.close[last]
    }
}

/** How long similar signals lasted in the past, as candle ranges. Never a promise that the price keeps going. */
data class DurationEstimate(
    /** Most likely range (25th to 75th percentile) and expected range (10th to 90th), in M1 candles still to go. */
    val likelyLo: Int, val likelyHi: Int, val lo: Int, val hi: Int,
    val reversalRisk: Level, val why: String, val samples: Int,
) {
    val likely get() = range(likelyLo, likelyHi)
    val expected get() = range(lo, hi)
    private fun range(a: Int, b: Int) = if (b >= DurationModel.MAX) (if (a >= DurationModel.MAX) "acima de ${DurationModel.MAX - 1} candles" else "$a–${DurationModel.MAX}+ candles") else if (a == b) "$a candle" + (if (a > 1) "s" else "") else "$a–$b candles"
}

/**
 * Statistical duration model. Signals are grouped by trend strength (ADX), volatility (ATR percentile) and
 * relative volume; for each group the lab stored how many candles past signals lasted under the trailing
 * rule of [ScalpConfig]. An estimate is the percentile range of that history, conditioned on the candles
 * already elapsed. No history for the instrument or too few samples = no estimate.
 */
object DurationModel {
    const val MAX = 30
    const val MIN_SAMPLES = 200

    fun bucket(f: Features, i: Int, c: EngineConfig): Int {
        val adx = f.adx[i]; val t = if (adx.isNaN() || adx < c.adxLow) 0 else if (adx < c.adxStrong) 1 else 2
        val vol = if (f.atrPct[i].orZero() >= 0.5) 1 else 0
        val rv = if (f.relVol[i].orZero() >= 1.0) 1 else 0
        return t * 4 + vol * 2 + rv
    }

    fun describe(bucket: Int) = listOf("tendência fraca", "tendência moderada", "tendência forte")[bucket / 4] + ", " +
        (if (bucket / 2 % 2 == 1) "volatilidade alta" else "volatilidade baixa") + ", " + (if (bucket % 2 == 1) "volume acima da média" else "volume abaixo da média")

    /** Percentile [q] of the histogram [h] (index 0 = 1 candle) restricted to durations longer than [age], as candles still to go. */
    fun remaining(h: IntArray, age: Int, q: Double): Int {
        var total = 0; for (k in age until h.size) total += h[k]
        if (total == 0) return 0
        var acc = 0; val target = q * total
        for (k in age until h.size) { acc += h[k]; if (acc >= target) return k + 1 - age }
        return h.size - age
    }

    fun estimate(inst: Instrument, bucket: Int, age: Int, risk: Int, f: Features, i: Int, c: EngineConfig): DurationEstimate? {
        val h = ScalpStats.duration[inst.symbol]?.get(bucket) ?: return null
        var n = 0; for (k in minOf(age, h.size) until h.size) n += h[k]
        if (n < MIN_SAMPLES) return null
        val a = minOf(age, h.size - 1)
        val base = ScalpStats.adverse[inst.symbol]?.get(bucket) ?: return null
        val all = ScalpStats.adverseAll[inst.symbol] ?: base
        var level = if (base >= all + 0.02) Level.ELEVADO else if (base <= all - 0.02) Level.BAIXO else Level.MODERADO
        if (risk >= c.exitRiskOn) level = Level.ELEVADO else if (risk >= c.attentionRiskOn && level == Level.BAIXO) level = Level.MODERADO
        val why = describe(bucket) + (if (age > 0) "; já decorridos $age candles" else "") + (if (risk >= c.attentionRiskOn) "; risco atual da operação $risk/100" else "") +
            String.format(java.util.Locale.US, "; %d sinais semelhantes no histórico, %.0f%% terminaram no prejuízo", n, base * 100)
        return DurationEstimate(remaining(h, a, 0.25), remaining(h, a, 0.75), remaining(h, a, 0.10), remaining(h, a, 0.90), level, why, n)
    }
}
