package btc.engine

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * ORÁCULO: the spokesman of the specialists. It does not decide trades and never sends orders. It
 * (1) consolidates the specialists into one weighted consensus, (2) projects how far the current M1 move
 * went in similar past situations, and (3) turns relevant changes into short messages.
 *
 * Every number shown comes from a table measured by the lab ([ScalpStats.oracle]); with no table for the
 * instrument or the market condition, the projection is reported as unavailable instead of being guessed.
 */
enum class OracleState(val label: String) {
    ANALISANDO("ANALISANDO"), COMPRA_DEV("COMPRA EM FORMAÇÃO"), VENDA_DEV("VENDA EM FORMAÇÃO"), ATIVA("OPERAÇÃO ATIVA"),
    BUSCANDO("BUSCANDO ALVO"), PROXIMO("ALVO PRÓXIMO"), ENFRAQUECENDO("MOMENTUM ENFRAQUECENDO"), ATUALIZADA("PROJEÇÃO ATUALIZADA"),
    INVALIDADA("ENTRADA INVALIDADA"), REVERSAO("POSSÍVEL REVERSÃO"), ALVO("ALVO ALCANÇADO"), ENCERRADA("OPERAÇÃO ENCERRADA"), BLOQUEADA("ENTRADA BLOQUEADA"),
}

/** The four operational commands of the Oráculo. They are states of the decision engine, never orders sent to a broker. */
enum class OracleCommand(val label: String) {
    NENHUM(""), COMPRA("ENTRE NO SCALP — COMPRA"), VENDA("ENTRE NO SCALP — VENDA"), SAIA("SAIA DO SCALP"), ATENCAO("ATENÇÃO"),
}

/**
 * How eager the Oráculo is to call an entry. A level changes detection only (consensus needed, fast-reading
 * threshold, how long a forming setup must hold inside the open candle); it never changes position size.
 * REFERENCIA reproduces the 5.2 behaviour (closed candles only) and exists for the lab comparison.
 */
enum class OracleLevel(val label: String, val dirScore: Double, val fastScore: Double, val holdSeconds: Int, val intrabar: Boolean, val activeOnly: Boolean, val blockBars: Int) {
    REFERENCIA("Referência 5.2", 0.25, 9.0, 0, false, false, 2),
    AGRESSIVO("Agressivo", 0.25, 0.50, 20, true, true, 1),
    MUITO("Muito agressivo", 0.18, 0.40, 10, true, true, 1),
    ULTRA("Ultra agressivo", 0.12, 0.30, 3, true, true, 0),
}

/** Weighted consensus of the specialists. [score] is -1 (all sell) .. +1 (all buy); [agree] the share of the weight on the winning side. */
data class OracleConsensus(
    val score: Double, val dir: Int, val agree: Int,
    /** Family name -> signed score of that family (-1..1); families with no data are absent. */
    val families: Map<String, Double>,
    /** Families pointing against [dir] with conviction: an important divergence. */
    val divergence: List<String>,
    val voters: Int, val missing: Int,
    /** Score of the fast-reacting families only (momentum, breakout, flow, continuation, price action) and how many of them take that side. */
    val fast: Double = 0.0, val fastN: Int = 0,
) {
    val strong get() = abs(score) >= Oracle.STRONG
}

/**
 * Statistical projection of the current move. [target] is the median favourable excursion of similar past
 * situations; [zoneLow]..[zoneHigh] the middle half of them. It is a range of what happened before, not a destination.
 */
data class Projection(
    val dir: Int, val price: Double, val target: Double, val zoneLow: Double, val zoneHigh: Double, val invalidation: Double,
    /** Distance from the price to the target, in percent of the price. */
    val distancePct: Double,
    val barsLow: Int, val barsHigh: Int,
    /** Share of similar past situations that reached the target before the invalidation level (0..1). */
    val probability: Double,
    val reversalRisk: Level, val samples: Int,
    /** The historical spread is wide: show the zone, not a single price. */
    val wide: Boolean, val basis: String,
) {
    /** Reward to risk: distance to the target divided by the distance to the invalidation (NaN when there is no stop distance). */
    val rr get() = Oracle.rr(abs(target - price), abs(price - invalidation))
    /** Share of target-before-stop outcomes needed to break even after the round-trip [cost] (see [Oracle.breakEven]). */
    fun breakEven(cost: Double) = Oracle.breakEven(abs(target - price), abs(price - invalidation), cost)
    /** The whole distance to the target does not pay the round-trip [cost]. */
    fun targetBelowCost(cost: Double) = abs(target - price) <= cost
}

/**
 * Knobs of the Oráculo SIGNAL (target, stop, filters, exits). The defaults come from [OracleSignalStats], written by the
 * signal lab (`Backtest signal`) under its adoption rule; [LEGACY] is the behaviour before that lab and restores it.
 */
data class OracleSignal(
    /** Stop distance in ATR of the entry candle. */
    val stopAtr: Double = OracleSignalStats.stopAtr,
    /** Fixed target distance in ATR; 0 = the projected target (median past excursion of the condition). */
    val targetAtr: Double = OracleSignalStats.targetAtr,
    /** No entry while the ATR is below this many times the round-trip cost (0 = no floor). */
    val minAtrCost: Double = OracleSignalStats.minAtrCost,
    /** A reading that flips to the other side closes the operation. */
    val flipExit: Boolean = OracleSignalStats.flipExit,
    /** After a flip exit, candles during which the new side is not entered (0 = it may enter on the same reading). */
    val flipWait: Int = OracleSignalStats.flipWait,
    /** No entry when the absolute consensus score is at or above this (a value above 1 = no cap). */
    val scoreCap: Double = OracleSignalStats.scoreCap,
    /** Time exit at the projection's upper candle estimate + 1 instead of [Oracle.HORIZON] candles. */
    val timeByProjection: Boolean = OracleSignalStats.timeByProjection,
    /** 4.0: a reversal against the operation at this stage or above ([ReversalStage] ordinal) closes it; 0 = off. Set by the intelligence lab. */
    val revExit: Int = OracleIntelStats.revExit,
    /** 4.0: no entry WITH a leg whose reversal is at this stage or above; 0 = off. Set by the intelligence lab. */
    val revBlock: Int = OracleIntelStats.revBlock,
) {
    companion object { /** The signal as it was before the signal lab: median target, 1 ATR stop, flip exits, no filters, 10-candle limit. */ val LEGACY = OracleSignal(Oracle.INVALID_ATR, 0.0, 0.0, true, 0, 9.0, false, 0, 0) }
}

/**
 * What the signal lab counted for one level: of [n] operations, [target] ended at the target and [stop] at the stop (shares of
 * all operations; the rest ended by a reading flip or by time). [share] is target / (target + stop). Closed candles only,
 * test period: a count of the past, not a chance.
 */
data class MeasuredHit(val share: Double, val n: Int, val target: Double, val stop: Double,
                       /** Mean break-even share of the same operations, at the cost the lab used. */
                       val breakEven: Double, val label: String = LABEL) {
    companion object {
        /** The words that must go with the number wherever it is shown. */
        const val LABEL = "candle fechado, período de teste"
        /** The lab's count for [symbol] at [level]; null = not measured (every instrument but BTCUSDT). */
        fun of(symbol: String, level: OracleLevel): MeasuredHit? = OracleSignalStats.levels["$symbol/${level.name}"]?.let { MeasuredHit(it[3], it[0].toInt(), it[1], it[2], it[4]) }
    }
}

data class OracleMessage(val time: Long, val symbol: String, val state: OracleState, val text: String, val dir: Int,
                         /** Entry time of the Oráculo operation this message refers to (0 = none). */
                         val opId: Long, val command: OracleCommand = OracleCommand.NENHUM,
                         /** Latency trail in epoch ms (0 = not measured): exchange event, received by the app, decision computed. */
                         val eventMs: Long = 0, val receivedMs: Long = 0, val computedMs: Long = 0) {
    /** Set by the app when the message is actually shown / sounded. */
    @Volatile var emittedMs: Long = 0
    /** Event -> shown, in ms; -1 when a stamp is missing (never estimated). */
    val totalLatency get() = if (eventMs > 0 && emittedMs > 0) emittedMs - eventMs else -1L
}

/** The scalp the Oráculo is following (virtual: derived from prices, never a real fill). */
data class OracleOp(
    val dir: Int, val entry: Double, val time: Long, val bar: Long, val atr: Double, val stop: Double, val target: Double,
    /** False = no measured history for this instrument/condition: [target] is a plain 1 ATR technical target, not a projection. */
    val projected: Boolean, val projection: Projection?, val reason: String, val strength: Int, val score0: Double, val second: Int, val level: OracleLevel,
    /** What detected it: CONSENSO, RAPIDA (fast families) or MOTOR (main engine). */
    val kind: String = "CONSENSO",
    /** Round-trip cost per unit the desk was using at the entry (0 = not given). */
    val cost: Double = 0.0,
    /** The lab's measured target-before-stop count for the level in use; null = not measured for this instrument. */
    val measuredHit: MeasuredHit? = null,
) {
    /** Reward to risk: target distance / stop distance. */
    val rr get() = Oracle.rr(abs(target - entry), abs(entry - stop))
    /** Share of target-before-stop outcomes needed to break even after [cost]; above 1 = the target cannot pay it. */
    val breakEven get() = Oracle.breakEven(abs(target - entry), abs(entry - stop), cost)
    /** The whole distance to the target does not pay the round-trip cost. */
    val targetBelowCost get() = abs(target - entry) <= cost
}

/** A finished Oráculo operation. [net] is per 1 unit of the instrument after the round-trip cost. */
data class OracleTrade(val dir: Int, val entryTime: Long, val exitTime: Long, val entry: Double, val exit: Double, val net: Double, val bars: Int,
                       /** ALVO, STOP, REVERSAO or TEMPO. */
                       val why: String, val second: Int, val level: OracleLevel, val kind: String = "CONSENSO")

/** Session record of the Oráculo's own operations at the current level (virtual results, after cost). */
data class OracleRecord(val ops: Int = 0, val wins: Int = 0, val targets: Int = 0, val stops: Int = 0, val net: Double = 0.0)

/** What the decision engine needs from one market update. The lab builds it from history, the app from the live desk. */
class OracleTick(
    val time: Long, val bar: Long, val price: Double,
    /** Extremes traded since the previous tick (live: the price itself). The stop is checked before the target. */
    val high: Double, val low: Double,
    val closed: Boolean, val atr: Double, val cons: OracleConsensus,
    /** Direction of the main scalping engine (its followed scalp, else its forming signal). */
    val coreDir: Int,
    /** Non-empty = an entry must not be called now, and why (risk veto, spread, late data). */
    val block: String = "", val reversal: Boolean = false,
    /** Seconds elapsed inside the M1 candle (60 = at the close). */
    val second: Int = 60, val eventMs: Long = 0, val receivedMs: Long = 0,
    /** Side of the three operation rooms right now, asked only when an entry is about to be called (null = not available). */
    val rooms: (() -> Int)? = null,
    /** Market facts for the council ([OracleCouncil.market]); null = the council reads without them. */
    val market: CouncilMarket? = null,
    /** 4.0 reversal reading of the last closed candle: stage ordinal and the side the price would take (0 = no leg). */
    val revStage: Int = 0, val revDir: Int = 0,
)

/** Live facts the app adds to an update. */
data class OracleInput(val closed: Boolean, val now: Long, val eventMs: Long = 0, val receivedMs: Long = 0, val spreadHigh: Boolean = false,
                       /** Exchange event -> app, ms (-1 = unknown). */
                       val feedLatencyMs: Long = -1,
                       /** Reading of the three operation rooms at this moment; null = not computed. Reported with the entry, never used to gate it. */
                       val rooms: RoomsView? = null,
                       /** Highest and lowest trade since the previous update (NaN = only the price is known). */
                       val high: Double = Double.NaN, val low: Double = Double.NaN)

data class OracleView(
    val symbol: String, val time: Long, val state: OracleState, val headline: OracleMessage?, val consensus: OracleConsensus?,
    val projection: Projection?,
    /** Why there is no projection (empty when there is one). */
    val unavailable: String,
    /** Newest first. */
    val history: List<OracleMessage>,
    /** Recent closes, oldest first (for the small chart). */
    val path: List<Double>,
    /** Targets of the current projection since it was created, oldest first. */
    val targetTrail: List<Double>,
    val price: Double,
    /** The command in force right now and the message that gave it. */
    val command: OracleCommand = OracleCommand.NENHUM, val commandMessage: OracleMessage? = null,
    val op: OracleOp? = null,
    /** Candles since the entry and gross result in price units from the PRICE (it is not the broker's position). */
    val opBars: Int = 0, val opPnl: Double = 0.0,
    val level: OracleLevel = OracleLevel.AGRESSIVO,
    /** A setup being held inside the open candle: direction, seconds held, seconds needed. */
    val forming: Int = 0, val heldSeconds: Int = 0, val needSeconds: Int = 0,
    /** 0..100 strength of the current reading. Not a probability. */
    val strength: Int = 0,
    val momentum: String = "", val reversalRisk: Level? = null,
    val record: OracleRecord = OracleRecord(),
    /** Findings of the decision auditor about the specialists right now. */
    val audit: List<String> = emptyList(),
    /** Why entries are blocked right now (empty = not blocked). */
    val blocked: String = "",
    /** Round-trip cost per unit the desk is using (for [Projection.breakEven] and [Projection.targetBelowCost]). */
    val cost: Double = 0.0,
    /** The lab's measured target-before-stop count for [level]; null = not measured for this instrument. */
    val measuredHit: MeasuredHit? = null,
    /** What the interpreters and prophets read right now; null = no council attached to the desk, or no valid data. */
    val council: CouncilView? = null,
    /** ORÁCULO 4.0 intelligence layer (reversal, targets, time, scenarios, scores); null = no valid data. */
    val intel: OracleIntelView? = null,
)

object Oracle {
    const val DIR = 0.25; const val STRONG = 0.5
    /** Candles the projection looks ahead. */
    const val HORIZON = 10
    /** The projection is cancelled when the price moves this many ATR against it. */
    const val INVALID_ATR = 1.0
    const val MIN_SAMPLES = 300
    /** An entry is only called within this many candles of the reading appearing. */
    const val FRESH_BARS = 1
    /** The target must be at least this many times the round-trip cost away. */
    const val MIN_REWARD = 3.0

    /** Reward to risk of a target and a stop given as distances from the entry; NaN when there is no stop distance. */
    fun rr(targetDist: Double, stopDist: Double) = if (stopDist > 0) targetDist / stopDist else Double.NaN

    /**
     * Share of operations that must reach the target before the stop to break even after the round-trip [cost]: a win pays
     * targetDist - cost, a loss takes stopDist + cost, so p = (stopDist + cost) / (targetDist + stopDist). Above 1 means the
     * target does not pay the cost at all. NaN when a distance is not positive. Other exits (flip, time) are not in this arithmetic.
     */
    fun breakEven(targetDist: Double, stopDist: Double, cost: Double) = if (targetDist > 0 && stopDist > 0) (stopDist + cost) / (targetDist + stopDist) else Double.NaN

    /**
     * Families of specialists that read the same kind of information. A family counts as one voice, so
     * five correlated momentum readings cannot outvote one independent flow reading.
     */
    val families: Map<String, List<Int>> = linkedMapOf(
        "Tendência" to listOf(1, 10, 11, 16, 37, 50),
        "Momentum" to listOf(2, 17, 18, 19, 26),
        "Volume" to listOf(3, 33),
        "Fluxo" to listOf(9, 23, 34, 43, 44),
        "Price action" to listOf(4, 12, 22, 25, 28, 29),
        "Rompimento" to listOf(5, 20, 24, 27, 30, 35, 45, 48),
        "Reversão" to listOf(6, 21, 32, 36, 38, 46, 47, 49),
        "Liquidez" to listOf(8, 39, 41, 42),
        "Volatilidade" to listOf(7),
        "Continuação" to listOf(31),
        "Mercado" to listOf(13, 14),
    )
    private val familyOf: Map<Int, String> = families.flatMap { (k, v) -> v.map { it to k } }.toMap()

    /**
     * Weight of one specialist from its measured hit rate (validation period), limited to 0.6..1.4 so that
     * none can dominate. Specialists without history weigh 1.
     */
    fun weight(id: Int, ctx: Int = -1): Double {
        if (ctx >= 0 && ScalpStats.ctxWeights) ScalpStats.specialistCtx[id]?.getOrNull(ctx)?.takeIf { it > 0 }?.let { return (it / 0.35).coerceIn(0.6, 1.4) }
        val st = ScalpStats.specialist[id] ?: return 1.0; return (st.second / 0.35).coerceIn(0.6, 1.4)
    }

    /** Families that react first to a short move; their own score is the "fast reading" of the rapid decision engine. */
    val fastFamilies = setOf("Momentum", "Rompimento", "Fluxo", "Continuação", "Price action")

    /**
     * Consensus from each specialist's direction ([dirOf]: 1, -1, 0 neutral, 2 no data). Only directions and
     * fixed weights are used, so the lab can reproduce exactly what the app computes.
     * @param activeOnly most scalping specialists are event detectors that stay neutral nearly always; when at least two
     *        members of a family take a side, the silent ones no longer dilute that family (5.3 rapid decision).
     * @param ctx trend context (0 weak, 1 moderate, 2 strong) for the per-context weights, -1 = static weights.
     */
    fun consensus(activeOnly: Boolean = false, ctx: Int = -1, weightOf: ((Int) -> Double)? = null, dirOf: (Int) -> Int): OracleConsensus {
        val fam = LinkedHashMap<String, Double>(); var num = 0.0; var den = 0.0; var buy = 0.0; var sell = 0.0; var voters = 0; var missing = 0
        var fnum = 0.0; var fden = 0.0
        for ((name, ids) in families) {
            var s = 0.0; var w = 0.0; var n = 0; var wa = 0.0; var na = 0
            for (id in ids) { val d = dirOf(id); if (d == 2) { missing++; continue }; val wi = weightOf?.invoke(id) ?: weight(id, ctx); s += d * wi; w += wi; n++; if (d != 0) { wa += wi; na++ } }
            if (n == 0) continue
            voters += n; val fs = if (activeOnly && na >= 2) s / wa else s / w; fam[name] = fs
            val fw = minOf(2.0, sqrt(n.toDouble()))                // more members = a little more weight, capped at two voices
            num += fs * fw; den += fw; if (fs > 0) buy += fs * fw else sell -= fs * fw
            if (name in fastFamilies) { fnum += fs * fw; fden += fw }
        }
        val score = if (den == 0.0) 0.0 else num / den
        val dir = if (score >= DIR) 1 else if (score <= -DIR) -1 else 0
        val agree = if (buy + sell == 0.0) 0 else (100 * (if (score >= 0) buy else sell) / (buy + sell)).roundToInt()
        val div = if (dir == 0) emptyList() else fam.filter { it.value * dir <= -0.4 }.keys.toList()
        val fast = if (fden == 0.0) 0.0 else fnum / fden
        val fastN = fam.count { it.key in fastFamilies && it.value * fast > 0 && abs(it.value) >= 0.2 }
        return OracleConsensus(score, dir, agree, fam, div, voters, missing, fast, fastN)
    }

    fun consensus(dirOf: (Int) -> Int) = consensus(false, -1, null, dirOf)

    fun consensus(p: SpecialistPanel, activeOnly: Boolean = false, ctx: Int = -1) = consensus(activeOnly, ctx, null) { id -> p.opinions.getOrNull(id - 1)?.let { if (!it.available) 2 else it.dir } ?: 2 }

    /** Table cell of a situation: market-condition bucket of the duration model x consensus strength. */
    fun cell(bucket: Int, strong: Boolean) = bucket * 2 + (if (strong) 1 else 0)

    /**
     * Favourable excursion (in ATR of candle [i]) reached within [HORIZON] candles after [i] in direction [dir],
     * the candles it took to reach [targetAtr] (0 = never), and whether the invalidation came first.
     * Uses highs and lows; a candle that touches both counts as invalidated (pessimistic). Lab and tests only.
     */
    fun outcome(f: Features, i: Int, dir: Int, targetAtr: Double): Triple<Double, Int, Boolean> {
        val a = f.atr[i]; val px = f.close[i]; var mfe = 0.0; var hitAt = 0; var dead = false
        for (k in i + 1..minOf(f.n - 1, i + HORIZON)) {
            val fav = (if (dir > 0) f.s.h[k] - px else px - f.s.l[k]) / a; val adv = (if (dir > 0) px - f.s.l[k] else f.s.h[k] - px) / a
            if (adv >= INVALID_ATR) { dead = true; break }
            if (fav > mfe) mfe = fav
            if (hitAt == 0 && targetAtr > 0 && fav >= targetAtr) hitAt = k - i
        }
        return Triple(mfe, hitAt, dead && hitAt == 0)
    }

    /** Projection for a move in [dir] seen at candle [i]; null (with the reason in [why]) when there is no statistical basis. */
    fun project(symbol: String, f: Features, i: Int, dir: Int, strong: Boolean, c: EngineConfig, why: (String) -> Unit = {}): Projection? {
        val a = f.atr[i]; val px = f.close[i]
        if (dir == 0 || a.isNaN() || a <= 0) { why("sem direção ou volatilidade medida"); return null }
        val table = ScalpStats.oracle[symbol] ?: run { why("sem histórico de movimentos para $symbol"); return null }
        val b = DurationModel.bucket(f, i, c)
        val row = table[cell(b, strong)]?.takeIf { it[0] >= MIN_SAMPLES } ?: table[cell(b, !strong)]?.takeIf { it[0] >= MIN_SAMPLES } ?: run { why("poucos casos parecidos no histórico"); return null }
        val q25 = row[1]; val q50 = row[2]; val q75 = row[3]; val p = row[4]
        val wide = q50 <= 0 || (q75 - q25) / q50 >= 1.5
        val risk = if (p >= 0.5) Level.BAIXO else if (p >= 0.38) Level.MODERADO else Level.ELEVADO
        return Projection(dir, px, px + dir * q50 * a, px + dir * q25 * a, px + dir * q75 * a, px - dir * INVALID_ATR * a, 100 * q50 * a / px,
            row[5].roundToInt().coerceAtLeast(1), row[6].roundToInt().coerceAtLeast(1), p, risk, row[0].toInt(), wide,
            "${row[0].toInt()} movimentos parecidos (${DurationModel.describe(b)}, consenso ${if (strong) "forte" else "moderado"})")
    }
}

/**
 * Strategic memory of the specialists: every directional call made at a closed candle is checked [LOOK] candles
 * later against the real price (right = moved more than the cost in the called direction). Kept per specialist
 * and per trend context. It is shown and audited; it does not change weights (those come from the lab, out of sample).
 */
class SpecialistMemory(private val cost: Double) {
    private class Call(val id: Int, val dir: Int, val price: Double, val bar: Long, val ctx: Int)
    private val pending = ArrayDeque<Call>(); private val last = HashMap<Int, Int>()
    /** id -> [calls, hits] x 3 contexts. */
    private val stat = HashMap<Int, IntArray>()

    fun onClosed(p: SpecialistPanel, price: Double, bar: Long, ctx: Int) {
        while (pending.isNotEmpty() && bar - pending.first().bar >= LOOK) { val c = pending.removeFirst()
            if (bar - c.bar > LOOK + 2) continue                           // a gap in the data: the call cannot be judged
            val s = stat.getOrPut(c.id) { IntArray(6) }; s[c.ctx * 2]++; if ((price - c.price) * c.dir > cost) s[c.ctx * 2 + 1]++ }
        for (o in p.opinions) { if (o.id == Specialists.RISK) continue; val d = if (o.available) o.dir else 0
            if (d != 0 && last[o.id] != d) pending += Call(o.id, d, price, bar, ctx.coerceIn(0, 2)); last[o.id] = d }
    }

    fun calls(id: Int, ctx: Int = -1) = stat[id]?.let { if (ctx < 0) it[0] + it[2] + it[4] else it[ctx * 2] } ?: 0
    fun hits(id: Int, ctx: Int = -1) = stat[id]?.let { if (ctx < 0) it[1] + it[3] + it[5] else it[ctx * 2 + 1] } ?: 0
    /** Specialists with at least [min] judged calls whose live hit rate is below [below]. */
    fun fading(min: Int = 20, below: Double = 0.25) = stat.keys.filter { calls(it) >= min && hits(it).toDouble() / calls(it) < below }.sorted()

    fun serialize() = stat.entries.joinToString(";") { "${it.key}:" + it.value.joinToString(",") }
    fun restore(s: String) { stat.clear(); for (e in s.split(';')) { val p = e.split(':'); if (p.size != 2) continue
        val v = p[1].split(',').mapNotNull { it.toIntOrNull() }; val id = p[0].toIntOrNull() ?: continue; if (v.size == 6) stat[id] = v.toIntArray() } }

    companion object { const val LOOK = 5 }
}

/**
 * Live Oráculo of ONE instrument: the rapid decision engine. Stage 1 (fast detection) looks for a side on every
 * update, inside the open candle too; stage 2 (validation) checks risk, spread, data and the stop before the
 * command is given. It follows its own virtual operation to the target, the stop, a reversal or the time limit.
 */
class OracleDesk(val inst: Instrument, var level: OracleLevel = OracleLevel.AGRESSIVO, private val clock: () -> Long = { 0L },
                 /** The Oráculo's own rules about its own behaviour; each one only vetoes when the lab switched it on. */
                 val wisdom: OracleWisdom = OracleWisdom(),
                 /** Target, stop, filters and exits of the signal; [OracleSignal.LEGACY] restores the behaviour before the signal lab. */
                 val signal: OracleSignal = OracleSignal(),
                 /** Interpreters and prophets. They are only described in the view, unless the lab adopted a veto ([CouncilVeto]); null = none. */
                 val council: OracleCouncil? = null, private val config: () -> EngineConfig) {
    /** Round-trip cost per unit used by the cost gates, the virtual results and the display fields; the app may set the user's own. */
    @Volatile var cost: Double = inst.defaultCost
    private val history = ArrayDeque<OracleMessage>()
    var op: OracleOp? = null; private set
    val memory = SpecialistMemory(inst.defaultCost)
    /** Finished operations not yet collected by [drainTrades]. */
    private val done = ArrayList<OracleTrade>()
    private var record = OracleRecord()
    private var formDir = 0; private var formSince = 0L; private var formSeen = 0L; private var formBar = 0L; private var fresh = false
    private var blockDir = 0; private var blockUntilBar = Long.MIN_VALUE; private var flipDir = 0; private var flipUntilBar = Long.MIN_VALUE
    private val saidOnce = HashSet<String>(); private var saidBlock = ""
    private var state = OracleState.ANALISANDO; private var command = OracleCommand.NENHUM; private var commandMsg: OracleMessage? = null
    private var tick: OracleTick? = null; private var memBar = Long.MIN_VALUE
    /** Side and detector (CONSENSO, RAPIDA, MOTOR) of the last update's reading; 0 and empty = no side. */
    var readDir = 0; private set
    var readKind = ""; private set
    /** Price at which the reading being held appeared (NaN = none). */
    var formPrice = Double.NaN; private set
    /** Families that supported the side of the current operation when it was opened. */
    var entryFamilies: List<String> = emptyList(); private set
    /** What the council read at the decision of the last entry called (null = no council, or no entry yet). */
    var entryCouncil: CouncilView? = null; private set

    fun reset() { wisdom.reset(); history.clear(); op = null; done.clear(); record = OracleRecord(); formDir = 0; fresh = false; blockDir = 0; blockUntilBar = Long.MIN_VALUE; flipDir = 0; flipUntilBar = Long.MIN_VALUE; saidOnce.clear(); saidBlock = ""
        state = OracleState.ANALISANDO; command = OracleCommand.NENHUM; commandMsg = null; tick = null
        readDir = 0; readKind = ""; formPrice = Double.NaN; entryFamilies = emptyList(); entryCouncil = null }
    fun drainTrades(): List<OracleTrade> { val l = done.toList(); done.clear(); return l }

    private fun fmt(x: Double) = String.format(java.util.Locale.US, if (inst == Instrument.BTCUSDT) "%,.0f" else "%,.2f", x).replace(',', '.')
    private val name get() = if (inst == Instrument.BTCUSDT) "BTC" else inst.symbol
    private fun side(d: Int) = if (d > 0) "compra" else "venda"

    private fun say(st: OracleState, cmd: OracleCommand, text: String, dir: Int, opId: Long): OracleMessage {
        val t = tick!!; val m = OracleMessage(t.time, inst.symbol, st, text, dir, opId, cmd, t.eventMs, t.receivedMs, clock())
        history.addFirst(m); while (history.size > 40) history.removeLast(); state = st
        if (cmd != OracleCommand.NENHUM) { command = cmd; commandMsg = m }
        return m
    }

    private fun close(o: OracleOp, px: Double, why: String, kind: String, out: MutableList<OracleMessage>) {
        val t = tick!!; val net = (px - o.entry) * o.dir - cost; val bars = (t.bar - o.bar).toInt()
        done += OracleTrade(o.dir, o.time, t.time, o.entry, px, net, bars, kind, o.second, o.level, o.kind)
        record = OracleRecord(record.ops + 1, record.wins + (if (net > 0) 1 else 0), record.targets + (if (kind == "ALVO") 1 else 0), record.stops + (if (kind == "STOP") 1 else 0), record.net + net)
        op = null; saidOnce.clear(); wisdom.onTrade(done.last())
        if (kind == "STOP" || kind == "TEMPO") { blockDir = o.dir; blockUntilBar = t.bar + o.level.blockBars }
        out += say(if (kind == "ALVO") OracleState.ALVO else if (kind == "STOP") OracleState.INVALIDADA else OracleState.ENCERRADA, OracleCommand.SAIA, "$name: SAIA DO SCALP. $why", o.dir, o.time)
    }

    /** Stage 1: which side, if any, the current reading points to, and what found it. */
    private fun detect(t: OracleTick): Triple<Int, String, String> {
        val c = t.cons; val lv = level
        if (abs(c.score) >= lv.dirScore) return Triple(if (c.score > 0) 1 else -1, "consenso ponderado ${c.agree}%", "CONSENSO")
        if (abs(c.fast) >= lv.fastScore && c.fast * c.score >= 0 && c.fastN >= 2) return Triple(if (c.fast > 0) 1 else -1, "leitura rápida: ${c.families.filter { it.key in Oracle.fastFamilies && it.value * c.fast > 0 }.entries.sortedByDescending { abs(it.value) }.take(2).joinToString(" e ") { it.key.lowercase() }}", "RAPIDA")
        if (t.coreDir != 0 && c.score * t.coreDir >= 0) return Triple(t.coreDir, "sinal do motor principal", "MOTOR")
        return Triple(0, "", "")
    }

    /**
     * One step of the decision engine. Pure with respect to market data: the lab replays history through it.
     * @param project projection for (direction, strong consensus) at this moment, or null when there is no measured history.
     */
    /** What the operation rooms were saying, appended to the next entry message (empty = no reading). */
    private var noDataSince = 0L
    private var roomsNote = ""
    private fun noteRooms(v: RoomsView?) { roomsNote = if (v == null) "" else " Salas: " + v.rooms.joinToString(", ") { "${it.name} ${it.label.lowercase()} (${it.buy}×${it.sell})" } + "." }

    fun step(t: OracleTick, project: (Int, Boolean) -> Projection?): List<OracleMessage> {
        tick = t; val out = ArrayList<OracleMessage>(); val lv = level; val c = t.cons; val sg = signal; val cost = cost
        // ---- exits by price: the stop is checked first (pessimistic when one update spans both) ----
        op?.let { o ->
            val adverse = if (o.dir > 0) t.low else t.high; val fav = if (o.dir > 0) t.high else t.low
            if ((adverse - o.stop) * o.dir <= 0) close(o, o.stop, "Stop técnico ${fmt(o.stop)} atingido. Estrutura de entrada invalidada.", "STOP", out)
            else if ((fav - o.target) * o.dir >= 0) close(o, o.target, "Alvo ${fmt(o.target)} alcançado.", "ALVO", out)
        }
        // ---- stage 1: fast detection, held for the level's time inside an open candle ----
        val (det, how, kind) = detect(t)
        readDir = det; readKind = kind
        if (det != 0) { if (det != formDir) { formDir = det; formSince = t.time; formBar = t.bar; formPrice = t.price; fresh = true; saidBlock = "" }; formSeen = t.time }
        else if (formDir != 0 && (t.closed || t.time - formSeen > 3000)) formDir = 0          // a one-tick flicker does not restart the clock
        val ready = det != 0 && det == formDir && (t.closed || (lv.intrabar && t.time - formSince >= lv.holdSeconds * 1000L))
        // ---- exits by reading ----
        op?.let { o ->
            val limit = timeLimit(o)
            if (sg.flipExit && ready && det == -o.dir) { close(o, t.price, "Leitura virou para ${side(det)} ($how).", "REVERSAO", out); if (sg.flipWait > 0) { flipDir = det; flipUntilBar = t.bar + sg.flipWait - 1 } }
            else if (sg.revExit > 0 && t.closed && t.revDir == -o.dir && t.revStage >= sg.revExit) close(o, t.price, "${ReversalStage.entries[t.revStage].label} contra a ${side(o.dir)}.", "REVERSAO", out)
            else if ((t.closed && t.bar - o.bar >= limit) || t.bar - o.bar > limit) close(o, t.price, "Movimento não chegou ao alvo em $limit candles.", "TEMPO", out)
        }
        // ---- stage 2: validation, then the entry command ----
        val cur = op
        // an entry is called when a reading APPEARS, never because an old one is still standing: at most [FRESH_BARS] candles after it showed up
        if (cur == null && ready && fresh && t.bar - formBar <= Oracle.FRESH_BARS && !(det == blockDir && t.bar <= blockUntilBar) && !(det == flipDir && t.bar <= flipUntilBar)) {
            val stopDist = sg.stopAtr * t.atr; val p = project(det, c.strong); val fixed = sg.targetAtr > 0
            val target = if (fixed) t.price + det * sg.targetAtr * t.atr else p?.target?.let { t.price + det * abs(it - p.price) } ?: (t.price + det * Oracle.INVALID_ATR * t.atr)
            var why = when {
                t.block.isNotEmpty() -> t.block
                t.atr.isNaN() || t.atr <= 0 -> "volatilidade não medida"
                stopDist < 2 * cost -> "stop de ${fmt(stopDist)} ficaria dentro do custo"
                abs(target - t.price) < Oracle.MIN_REWARD * cost -> "alvo a ${fmt(abs(target - t.price))} não paga o custo da operação"
                sg.minAtrCost > 0 && t.atr < sg.minAtrCost * cost -> "volatilidade baixa: o candle médio de ${fmt(t.atr)} não chega a ${String.format(java.util.Locale.US, "%.0f", sg.minAtrCost)} vezes o custo"
                abs(c.score) >= sg.scoreCap -> "consenso esticado demais para entrar"
                sg.revBlock > 0 && t.revDir == -det && t.revStage >= sg.revBlock -> "${ReversalStage.entries[t.revStage].label.lowercase()} contra a entrada"
                else -> wisdom.veto(det, t.time, t.rooms?.invoke() ?: 0)
            }
            // the council is read at the decision; it changes the decision only when a veto was adopted by the lab
            val cv = if (why.isEmpty() && council != null) council.read(councilInput(t, det, kind, null, formPrice, target, t.price - det * stopDist, p)) else null
            if (cv != null && cv.veto.isNotEmpty()) why = cv.veto
            if (why.isNotEmpty()) {
                if (saidBlock != why) { saidBlock = why; out += say(OracleState.BLOQUEADA, OracleCommand.ATENCAO, "$name: ATENÇÃO. Entrada de ${side(det)} bloqueada: $why.", det, 0) }
            } else {
                val strength = (100 * minOf(1.0, maxOf(abs(c.score), abs(c.fast)) / 0.8)).roundToInt()
                val o = OracleOp(det, t.price, t.time, t.bar, t.atr, t.price - det * stopDist, target, p != null && !fixed, p, how, strength, maxOf(abs(c.score), 0.05), t.second, lv, kind, cost, MeasuredHit.of(inst.symbol, lv))
                op = o; saidOnce.clear(); fresh = false; wisdom.onEntry(t.time)
                entryFamilies = c.families.filter { it.value * det >= OracleCouncil.FAMILY }.keys.toList(); entryCouncil = cv
                val tgt = if (fixed) "Alvo fixo ${fmt(target)} (${String.format(java.util.Locale.US, "%.2f", sg.targetAtr)} ATR)" else if (p != null) "Alvo projetado ${fmt(target)} em ${p.barsLow} a ${p.barsHigh} candles (chance histórica ${(p.probability * 100).roundToInt()}%)" else "Alvo técnico ${fmt(target)} (1 ATR, sem histórico para projetar)"
                out += say(OracleState.ATIVA, if (det > 0) OracleCommand.COMPRA else OracleCommand.VENDA,
                    "$name: ${side(det).uppercase()} VALIDADA a ${fmt(t.price)}. Entre no scalp. Motivo: $how. $tgt. Stop técnico ${fmt(o.stop)}. Força $strength.$roomsNote", det, o.time)
            }
        }
        // ---- following the operation: warnings once per cause, never an order ----
        op?.let { o ->
            if (out.isNotEmpty()) return@let
            fun once(key: String, st: OracleState, cmd: OracleCommand, text: String) { if (saidOnce.add(key)) out += say(st, cmd, text, o.dir, o.time) }
            val total = abs(o.target - o.entry); val left = abs(o.target - t.price)
            when {
                t.block.isNotEmpty() -> once("block", OracleState.ENFRAQUECENDO, OracleCommand.ATENCAO, "$name: ATENÇÃO. Risco operacional: ${t.block}.")
                t.reversal -> once("rev", OracleState.REVERSAO, OracleCommand.ATENCAO, "$name: ATENÇÃO. Risco de reversão aumentando contra a ${side(o.dir)}.")
                t.closed && c.dir == o.dir && c.divergence.isNotEmpty() -> once("div", OracleState.ENFRAQUECENDO, OracleCommand.ATENCAO, "$name: ATENÇÃO. Especialistas divergindo: ${c.divergence.take(3).joinToString(", ")} contra a ${side(o.dir)}.")
                t.closed && c.score * o.dir < o.score0 * 0.5 -> once("weak", OracleState.ENFRAQUECENDO, OracleCommand.ATENCAO, "$name: ATENÇÃO. ${if (o.dir > 0) "Compradores" else "Vendedores"} perdendo força. Projeção em revisão.")
                total > 0 && left <= 0.25 * total -> once("near", OracleState.PROXIMO, OracleCommand.NENHUM, "$name: alvo próximo, faltam ${fmt(left)}.")
            }
            if (out.isEmpty() && state == OracleState.ATIVA && t.bar > o.bar) state = OracleState.BUSCANDO
        }
        if (op == null && out.isEmpty()) {
            state = if (formDir > 0) OracleState.COMPRA_DEV else if (formDir < 0) OracleState.VENDA_DEV else if (state == OracleState.BLOQUEADA && saidBlock.isNotEmpty() && det != 0) OracleState.BLOQUEADA else OracleState.ANALISANDO
            // a SAIA or ATENÇÃO stays on screen for a while, then the Oráculo is simply analysing again
            val cm = commandMsg; if (cm != null && t.time - cm.time > 90_000) { command = OracleCommand.NENHUM; commandMsg = null }
        } else if (op != null && command == OracleCommand.ATENCAO && commandMsg?.let { t.time - it.time > 60_000 } == true) {
            command = if (op!!.dir > 0) OracleCommand.COMPRA else OracleCommand.VENDA
        }
        return out
    }

    private fun timeLimit(o: OracleOp) = if (signal.timeByProjection) o.projection?.let { it.barsHigh + 1 } ?: Oracle.HORIZON else Oracle.HORIZON

    /** What the council reads at tick [t]: about operation [o] when there is one, else about an entry on [side] with that target and stop. */
    private fun councilInput(t: OracleTick, side: Int, kind: String, o: OracleOp?, signalPrice: Double, target: Double, stop: Double, p: Projection?) =
        CouncilInput(t.time, t.price, t.atr, cost, level, t.cons.takeIf { it.voters > 0 }, side, kind, o, if (o != null) (t.bar - o.bar).toInt().coerceAtLeast(0) else 0, o?.entry ?: t.price, signalPrice, target, stop, p,
            t.second, t.closed, if (o != null) timeLimit(o) else Oracle.HORIZON, if (o != null) entryFamilies else emptyList(), t.market)

    /** Live update: builds the tick from the desk's signal and panel, runs [step] and describes everything for the window. */
    fun update(sig: ScalpSignal, panel: SpecialistPanel?, f: Features?, inp: OracleInput): Pair<OracleView, List<OracleMessage>> {
        val px = sig.price; val now = inp.now
        noteRooms(inp.rooms)
        val path = if (f == null) emptyList() else (maxOf(0, f.n - 30) until f.n).map { f.close[it] }
        if (panel == null || f == null) {
            val why = sig.blocked.ifEmpty { "dados insuficientes" }; val out = ArrayList<OracleMessage>(); val o = op
            if (o != null) tick = OracleTick(now, sig.time / 60_000, px, px, px, false, o.atr, OracleConsensus(0.0, 0, 0, emptyMap(), emptyList(), 0, 0), 0, why, eventMs = inp.eventMs, receivedMs = inp.receivedMs)
            if (o != null && saidOnce.add("nodata")) { tick = OracleTick(now, sig.time / 60_000, px, px, px, false, o.atr, OracleConsensus(0.0, 0, 0, emptyMap(), emptyList(), 0, 0), 0, why, eventMs = inp.eventMs, receivedMs = inp.receivedMs)
                out += say(OracleState.ENFRAQUECENDO, OracleCommand.ATENCAO, "$name: ATENÇÃO. Sem dados válidos ($why): operação sem acompanhamento. Decida no MetaTrader.", o.dir, o.time) }
            if (o != null) { if (noDataSince == 0L) noDataSince = now
                if (now - noDataSince >= NO_DATA_MS) {          // blind for too long: stop following, claim no result, keep it out of the record
                    op = null; saidOnce.clear(); noDataSince = 0
                    out += say(OracleState.ENCERRADA, OracleCommand.SAIA, "$name: SAIA DO SCALP. Sem dados há ${NO_DATA_MS / 1000} s: acompanhamento encerrado, resultado desconhecido. Decida no MetaTrader.", o.dir, o.time) } }
            return view(sig, null, null, path, "Projeção indisponível: $why", emptyList(), why, now) to out
        }
        saidOnce.remove("nodata"); noDataSince = 0
        val i = f.n - 1; val cfg = config(); val bucket = DurationModel.bucket(f, i, cfg); val ctx = bucket / 4
        val cons = Oracle.consensus(panel, level.activeOnly, ctx)
        if (inp.closed && sig.time / 60_000 != memBar) { memBar = sig.time / 60_000; memory.onClosed(panel, px, memBar, ctx) }
        val risk = panel.opinions.getOrNull(Specialists.RISK - 1)
        val block = when {
            risk?.veto == true -> "Risk Manager vetou" + risk.reading.removePrefix("NÃO OPERAR").take(90).let { if (it.isBlank()) "" else it }
            inp.spreadHigh -> "spread elevado"
            inp.feedLatencyMs > MAX_FEED_LATENCY -> "dados com atraso de ${inp.feedLatencyMs} ms"
            panel.dataQuality < 40 -> "poucos indicadores com dados válidos (${panel.dataQuality}%)"
            else -> ""
        }
        val second = ((now - sig.time) / 1000).toInt().coerceIn(0, 60)
        // 4.0: the reversal is read on the last CLOSED candle only, so a stage never appears and vanishes inside a forming candle
        val ic = if (inp.closed) i else i - 1; val rev = if (ic > 20) ReversalIntel.read(f, ic, inst.symbol) else null
        var why = ""
        val t = OracleTick(now, sig.time / 60_000, px, if (inp.high.isNaN()) px else maxOf(px, inp.high), if (inp.low.isNaN()) px else minOf(px, inp.low), inp.closed, f.atr[i], cons, sig.pos?.dir ?: sig.early, block, sig.reversal && sig.pos?.dir == op?.dir, if (inp.closed) 60 else second, inp.eventMs, inp.receivedMs, inp.rooms?.let { r -> { r.dir } },
            if (council != null) OracleCouncil.market(f, i, inp.closed, cfg) else null, rev?.stage?.ordinal ?: 0, rev?.dir ?: 0)
        val said = step(t) { d, strong -> Oracle.project(inst.symbol, f, i, d, strong, cfg) { why = it } }
        // what the window shows as projection: the operation's own, else the indicative one of the side being read
        val o = op; val look = if (o != null) 0 else if (formDir != 0) formDir else cons.dir
        val shown = o?.projection?.copy(price = px, target = o.target, invalidation = o.stop, distancePct = 100 * abs(o.target - px) / px)
            ?: if (look != 0) Oracle.project(inst.symbol, f, i, look, cons.strong, cfg) { why = it } else null
        val un = if (shown != null) "" else if (o != null) "Alvo técnico de 1 ATR: sem histórico para projetar" + (if (why.isNotEmpty()) " ($why)" else "")
            else if (look == 0) "Sem direção predominante: consenso em ${String.format(java.util.Locale.US, "%+.2f", cons.score)}" else "Projeção indisponível" + (if (why.isNotEmpty()) ": $why" else "")
        val cv = council?.let { cn -> val side = o?.dir ?: look; val p = o?.projection ?: shown
            cn.read(councilInput(t, side, o?.kind ?: (if (readDir == side) readKind else ""), o, o?.entry ?: (if (side != 0 && formDir == side) formPrice else Double.NaN), o?.target ?: shown?.target ?: Double.NaN, o?.stop ?: shown?.invalidation ?: Double.NaN, p)) }
        val v0 = view(sig, cons, shown, path, un, audit(panel, cons, shown), block, now, cv)
        val intel = if (ic > 20) runCatching { OracleIntel.read(inst.symbol, f, ic, v0, cfg) }.getOrNull() else null
        // 4.0 dynamic management: warnings of the intelligence layer about the operation in progress, once per cause; never an order
        val extra = ArrayList<OracleMessage>(); val cur = op
        if (cur != null && intel != null && said.isEmpty()) {
            fun once(key: String, st: OracleState, text: String) { if (saidOnce.add(key)) extra += say(st, OracleCommand.ATENCAO, text, cur.dir, cur.time) }
            val r = intel.reversal
            if (r != null && r.dir == -cur.dir && r.stage != ReversalStage.NONE) { val m = r.measured
                val meas = if (m == null) "" else " No teste, neste estágio o preço andou 1 ATR contra primeiro em ${(m[1] * 100).roundToInt()}% dos casos (base ${(r.base * 100).roundToInt()}%)."
                when (r.stage) {
                    ReversalStage.CONFIRMED -> once("rev3", OracleState.REVERSAO, "$name: REVERSÃO CONFIRMADA contra a ${side(cur.dir)}: ${r.evidence.take(3).joinToString(", ") { it.name.lowercase() }}.$meas A decisão de sair é sua.")
                    ReversalStage.DEVELOPING -> once("rev2", OracleState.REVERSAO, "$name: POSSÍVEL REVERSÃO em desenvolvimento contra a ${side(cur.dir)}: ${r.evidence.take(3).joinToString(", ") { it.name.lowercase() }}.$meas")
                    else -> once("rev1", OracleState.ENFRAQUECENDO, "$name: MOMENTUM PERDENDO FORÇA: primeiros sinais de reversão (${r.evidence.joinToString(", ") { it.name.lowercase() }}).")
                } }
            val rem = intel.remaining; val t0 = intel.targets.firstOrNull { it.name == "ALVO 2" }?.time
            if (rem != null && t0 != null && inp.closed && v0.opBars + rem.likely >= t0.slow + 2) once("time", OracleState.ATUALIZADA, "$name: TEMPO ESTIMADO REVISADO. Faltam de ${rem.fast} a ${rem.slow} min para o alvo (provável ${rem.likely}); a estimativa inicial ia até ${t0.slow} min. O tempo é projeção, não prazo de saída.")
        }
        return (if (intel == null && extra.isEmpty()) v0 else view(sig, cons, shown, path, un, v0.audit, block, now, cv).copy(intel = intel)) to (said + extra)
    }

    /** Decision auditor: what is questionable about the specialists' reading right now. */
    private fun audit(p: SpecialistPanel, c: OracleConsensus, proj: Projection?): List<String> {
        val a = ArrayList<String>()
        if (proj != null && c.agree >= 85 && proj.probability <= 0.55) a += "Excesso de confiança: ${c.agree}% de concordância, mas o histórico desta condição chegou ao alvo em ${(proj.probability * 100).roundToInt()}% dos casos"
        for ((name, ids) in Oracle.families) { val ds = ids.mapNotNull { id -> p.opinions.getOrNull(id - 1)?.takeIf { it.available && it.dir != 0 }?.dir }
            if (ds.size >= 4 && ds.all { it == ds[0] }) a += "Análise repetida: ${ds.size} leituras de ${name.lowercase()} apontam o mesmo lado e contam como uma voz" }
        for (name in c.divergence) { val o = Oracle.families.getValue(name).mapNotNull { p.opinions.getOrNull(it - 1) }.filter { it.available && it.dir == -c.dir }.maxByOrNull { it.intensity } ?: continue
            a += "Divergência: ${o.title} aponta ${o.stance.lowercase()}: ${o.reading.take(110)}" }
        if (c.missing >= 8) a += "Dados: ${c.missing} especialistas sem dados nesta leitura"
        for (id in memory.fading()) a += "Perdeu eficiência ao vivo: ${Specialists.titles[id - 1]} acertou ${memory.hits(id)} de ${memory.calls(id)} chamadas nesta sessão"
        return a.take(6)
    }

    private fun view(sig: ScalpSignal, cons: OracleConsensus?, proj: Projection?, path: List<Double>, un: String, audit: List<String>, blocked: String, now: Long, cv: CouncilView? = null): OracleView {
        val o = op; val px = sig.price
        val mom = if (cons == null) "" else if (o == null) (if (abs(cons.fast) >= 0.5) "forte" else if (abs(cons.fast) >= 0.25) "moderado" else "fraco")
            else (cons.fast * o.dir).let { if (it >= 0.25) "favorável" else if (it > -0.25) "perdendo força" else "contra a operação" }
        val strength = o?.strength ?: cons?.let { (100 * minOf(1.0, maxOf(abs(it.score), abs(it.fast)) / 0.8)).roundToInt() } ?: 0
        val held = if (formDir != 0 && o == null) ((now - formSince) / 1000).toInt().coerceAtLeast(0) else 0
        return OracleView(inst.symbol, now, state, history.firstOrNull(), cons, proj, un, history.toList(), path, if (o != null) listOf(o.target) else emptyList(), px,
            command, commandMsg, o, if (o != null) (sig.time / 60_000 - o.bar).toInt().coerceAtLeast(0) else 0, if (o != null) (px - o.entry) * o.dir else 0.0, level,
            if (o == null) formDir else 0, held, level.holdSeconds, strength, mom, proj?.reversalRisk, record, audit, blocked, cost, MeasuredHit.of(inst.symbol, level), cv)
    }

    companion object { /** Exchange event -> app delay above which no entry is called. */ const val MAX_FEED_LATENCY = 1500L; /** An operation without any valid data for this long is dropped. */ const val NO_DATA_MS = 120_000L }
}
