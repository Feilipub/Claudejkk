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
    ANALISANDO("ANALISANDO"), COMPRA_DEV("COMPRA EM DESENVOLVIMENTO"), VENDA_DEV("VENDA EM DESENVOLVIMENTO"), ATIVA("OPERAÇÃO ATIVA"),
    BUSCANDO("BUSCANDO ALVO"), PROXIMO("ALVO PRÓXIMO"), ENFRAQUECENDO("MOMENTUM ENFRAQUECENDO"), ATUALIZADA("PROJEÇÃO ATUALIZADA"),
    INVALIDADA("PROJEÇÃO INVALIDADA"), REVERSAO("POSSÍVEL REVERSÃO"),
}

/** Weighted consensus of the specialists. [score] is -1 (all sell) .. +1 (all buy); [agree] the share of the weight on the winning side. */
data class OracleConsensus(
    val score: Double, val dir: Int, val agree: Int,
    /** Family name -> signed score of that family (-1..1); families with no data are absent. */
    val families: Map<String, Double>,
    /** Families pointing against [dir] with conviction: an important divergence. */
    val divergence: List<String>,
    val voters: Int, val missing: Int,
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
)

data class OracleMessage(val time: Long, val symbol: String, val state: OracleState, val text: String, val dir: Int,
                         /** Entry time of the engine's scalp this message refers to (0 = none). */
                         val opId: Long)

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
)

object Oracle {
    const val DIR = 0.25; const val STRONG = 0.5
    /** Candles the projection looks ahead. */
    const val HORIZON = 10
    /** The projection is cancelled when the price moves this many ATR against it. */
    const val INVALID_ATR = 1.0
    const val MIN_SAMPLES = 300

    /**
     * Families of specialists that read the same kind of information. A family counts as one voice, so
     * five correlated momentum readings cannot outvote one independent flow reading.
     */
    val families: Map<String, List<Int>> = linkedMapOf(
        "Tendência" to listOf(1, 10, 11, 16, 37),
        "Momentum" to listOf(2, 17, 18, 19, 26),
        "Volume" to listOf(3, 33),
        "Fluxo" to listOf(9, 23, 34),
        "Price action" to listOf(4, 12, 22, 25, 28, 29),
        "Rompimento" to listOf(5, 20, 24, 27, 30, 35),
        "Reversão" to listOf(6, 21, 32, 36, 38),
        "Liquidez" to listOf(8, 39),
        "Volatilidade" to listOf(7),
        "Continuação" to listOf(31),
        "Mercado" to listOf(13, 14),
    )
    private val familyOf: Map<Int, String> = families.flatMap { (k, v) -> v.map { it to k } }.toMap()

    /**
     * Weight of one specialist from its measured hit rate (validation period), limited to 0.6..1.4 so that
     * none can dominate. Specialists without history weigh 1.
     */
    fun weight(id: Int): Double { val st = ScalpStats.specialist[id] ?: return 1.0; return (st.second / 0.35).coerceIn(0.6, 1.4) }

    /**
     * Consensus from each specialist's direction ([dirOf]: 1, -1, 0 neutral, 2 no data). Only directions and
     * fixed weights are used, so the lab can reproduce exactly what the app computes.
     */
    fun consensus(dirOf: (Int) -> Int): OracleConsensus {
        val fam = LinkedHashMap<String, Double>(); var num = 0.0; var den = 0.0; var buy = 0.0; var sell = 0.0; var voters = 0; var missing = 0
        for ((name, ids) in families) {
            var s = 0.0; var w = 0.0; var n = 0
            for (id in ids) { val d = dirOf(id); if (d == 2) { missing++; continue }; val wi = weight(id); s += d * wi; w += wi; n++ }
            if (n == 0) continue
            voters += n; val fs = s / w; fam[name] = fs
            val fw = minOf(2.0, sqrt(n.toDouble()))                // more members = a little more weight, capped at two voices
            num += fs * fw; den += fw; if (fs > 0) buy += fs * fw else sell -= fs * fw
        }
        val score = if (den == 0.0) 0.0 else num / den
        val dir = if (score >= DIR) 1 else if (score <= -DIR) -1 else 0
        val agree = if (buy + sell == 0.0) 0 else (100 * (if (score >= 0) buy else sell) / (buy + sell)).roundToInt()
        val div = if (dir == 0) emptyList() else fam.filter { it.value * dir <= -0.4 }.keys.toList()
        return OracleConsensus(score, dir, agree, fam, div, voters, missing)
    }

    fun consensus(p: SpecialistPanel) = consensus { id -> p.opinions.getOrNull(id - 1)?.let { if (!it.available) 2 else it.dir } ?: 2 }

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

/** Live Oráculo of ONE instrument: keeps the current projection and speaks only when something relevant changes. */
class OracleDesk(val inst: Instrument, private val config: () -> EngineConfig) {
    private val history = ArrayDeque<OracleMessage>()
    private var anchor: Projection? = null; private var anchorScore = 0.0; private var anchorOp = 0L
    private val trail = ArrayList<Double>()
    private var saidNear = false; private var saidWeak = false; private var saidReversal = false; private var saidUnavailable = ""
    private var blockDir = 0; private var blockUntilBar = Long.MIN_VALUE
    private var state = OracleState.ANALISANDO; private var lastDev = 0

    fun reset() { history.clear(); drop(); state = OracleState.ANALISANDO; saidUnavailable = ""; lastDev = 0 }
    private fun drop() { anchor = null; trail.clear(); saidNear = false; saidWeak = false; saidReversal = false }

    private fun fmt(x: Double) = String.format(java.util.Locale.US, if (inst == Instrument.BTCUSDT) "%,.0f" else "%,.2f", x).replace(',', '.')
    private fun pct(x: Double) = String.format(java.util.Locale.US, "%.2f", x).replace('.', ',') + "%"
    private val name get() = if (inst == Instrument.BTCUSDT) "BTC" else inst.symbol

    private fun say(st: OracleState, text: String, dir: Int, time: Long, op: Long): OracleMessage {
        val m = OracleMessage(time, inst.symbol, st, text, dir, op); history.addFirst(m); while (history.size > 40) history.removeLast(); state = st; return m
    }

    /**
     * @param closed the latest candle is final. Consensus-based messages are only produced on closed candles, so the
     *        Oráculo does not flicker with the open candle; price-based ones (target, invalidation) are checked on every update.
     * @return the view and the messages created by this update (empty most of the time).
     */
    fun update(sig: ScalpSignal, panel: SpecialistPanel?, f: Features?, closed: Boolean, now: Long): Pair<OracleView, List<OracleMessage>> {
        val out = ArrayList<OracleMessage>(); val px = sig.price
        val path = if (f == null) emptyList() else (maxOf(0, f.n - 30) until f.n).map { f.close[it] }
        if (panel == null || f == null) {
            val why = sig.blocked.ifEmpty { "dados insuficientes" }
            if (anchor != null) { out += say(OracleState.INVALIDADA, "$name: projeção suspensa, $why.", 0, now, anchorOp); drop() }
            if (why != saidUnavailable) { saidUnavailable = why; state = OracleState.ANALISANDO }
            return OracleView(inst.symbol, now, OracleState.ANALISANDO, history.firstOrNull(), null, null, "Projeção indisponível: $why", history.toList(), path, emptyList(), px) to out
        }
        saidUnavailable = ""
        val i = f.n - 1; val bar = sig.time / 60_000; val cons = Oracle.consensus(panel); val pos = sig.pos; val op = pos?.entryTime ?: 0L
        val want = pos?.dir ?: cons.dir
        val dir = if (want != 0 && want == blockDir && bar <= blockUntilBar) 0 else want      // after an invalidation the same side waits two candles
        var why = ""
        val a = anchor
        // 1. price-based checks, on every update
        if (a != null && (px - a.invalidation) * a.dir <= 0) {
            out += say(OracleState.INVALIDADA, "$name: projeção invalidada, preço passou de ${fmt(a.invalidation)}. Estrutura do movimento mudou. Reavaliar.", a.dir, now, anchorOp)
            blockDir = a.dir; blockUntilBar = bar + 2; drop()
        } else if (a != null && (px - a.target) * a.dir >= 0) {
            out += say(OracleState.ATUALIZADA, "$name: alvo ${fmt(a.target)} alcançado. Recalculando a projeção.", a.dir, now, anchorOp); drop()
        }
        // 2. direction gone or flipped
        val cur = anchor
        if (cur != null && dir != cur.dir) {
            out += say(if (dir == 0) OracleState.INVALIDADA else OracleState.REVERSAO,
                if (dir == 0) "$name: consenso voltou a neutro (${cons.agree}% do peso). Projeção encerrada." else "$name: possível reversão, especialistas viraram para ${if (dir > 0) "compra" else "venda"}.", dir, now, anchorOp); drop()
        }
        // 3. new projection (never in the same update as an event above: one message at a time)
        if (anchor == null && out.isEmpty() && dir != 0 && (closed || pos != null)) {
            val p = Oracle.project(inst.symbol, f, i, dir, cons.strong, config()) { why = it }
            val side = if (dir > 0) "compradora" else "vendedora"
            if (p != null) {
                anchor = p; anchorScore = abs(cons.score); anchorOp = op; trail += p.target
                val tgt = if (p.wide) "Zona provável ${fmt(minOf(p.zoneLow, p.zoneHigh))} a ${fmt(maxOf(p.zoneLow, p.zoneHigh))}" else "Alvo projetado ${fmt(p.target)}"
                out += say(if (pos != null) OracleState.ATIVA else if (dir > 0) OracleState.COMPRA_DEV else OracleState.VENDA_DEV,
                    "$name: pressão $side, ${cons.agree}% do peso dos especialistas. $tgt em ${p.barsLow} a ${p.barsHigh} candles. Chance histórica ${(p.probability * 100).roundToInt()}%. Invalida em ${fmt(p.invalidation)}.", dir, now, op)
            } else if (lastDev != dir) {
                out += say(if (pos != null) OracleState.ATIVA else if (dir > 0) OracleState.COMPRA_DEV else OracleState.VENDA_DEV,
                    "$name: pressão $side, ${cons.agree}% do peso dos especialistas. Projeção indisponível: $why.", dir, now, op)
            }
            lastDev = dir
        } else if (dir == 0) lastDev = 0
        // 4. follow the projection
        val p0 = anchor
        if (p0 != null && out.isEmpty()) {
            if (pos != null && anchorOp == 0L) { anchorOp = op; out += say(OracleState.ATIVA, "$name: operação ativa de ${if (pos.dir > 0) "compra" else "venda"}. Buscando ${fmt(p0.target)}.", pos.dir, now, op) }
            val total = abs(p0.target - p0.price); val left = abs(p0.target - px)
            if (out.isEmpty() && (sig.reversal || (closed && cons.dir == -p0.dir)) && !saidReversal) {
                saidReversal = true; out += say(OracleState.REVERSAO, "$name: possível reversão detectada. " + (if (cons.divergence.isNotEmpty()) "Divergem: ${cons.divergence.take(3).joinToString(", ")}. " else "") + "Risco para a continuação elevado.", p0.dir, now, anchorOp)
            } else if (out.isEmpty() && closed && !saidWeak && (sig.attention || abs(cons.score) < anchorScore * 0.5)) {
                saidWeak = true; out += say(OracleState.ENFRAQUECENDO, "$name: ${if (p0.dir > 0) "compradores" else "vendedores"} perdendo força, consenso caiu para ${cons.agree}%. Alvo ${fmt(p0.target)} sob revisão.", p0.dir, now, anchorOp)
            } else if (out.isEmpty() && !saidNear && total > 0 && left <= 0.25 * total) {
                saidNear = true; out += say(OracleState.PROXIMO, "$name: preço a ${pct(100 * left / px)} do alvo ${fmt(p0.target)}. Movimento ainda favorável.", p0.dir, now, anchorOp)
            } else if (out.isEmpty() && closed) {
                // the target follows the market: recomputed on every closed candle, announced when it moved enough to matter
                val fresh = Oracle.project(inst.symbol, f, i, p0.dir, cons.strong, config())
                if (fresh != null && abs(fresh.target - p0.target) >= 0.3 * f.atr[i]) {
                    val keepInv = if ((fresh.invalidation - p0.invalidation) * p0.dir > 0) fresh.invalidation else p0.invalidation     // the invalidation only tightens
                    anchor = fresh.copy(invalidation = keepInv); trail += fresh.target; if (trail.size > 20) trail.removeAt(0); saidNear = false
                    out += say(OracleState.ATUALIZADA, "$name: projeção atualizada para ${fmt(fresh.target)} (antes ${fmt(p0.target)}). Invalida em ${fmt(keepInv)}.", p0.dir, now, anchorOp)
                }
            }
            if (out.isEmpty() && state != OracleState.ENFRAQUECENDO && state != OracleState.PROXIMO && state != OracleState.REVERSAO) state = if (pos != null) OracleState.BUSCANDO else if (p0.dir > 0) OracleState.COMPRA_DEV else OracleState.VENDA_DEV
        }
        if (anchor == null && out.isEmpty() && dir == 0) state = OracleState.ANALISANDO
        val shown = anchor?.let { it.copy(price = px, distancePct = 100 * abs(it.target - px) / px) }
        val un = if (shown != null) "" else if (dir == 0) "Sem direção predominante: consenso em ${String.format(java.util.Locale.US, "%+.2f", cons.score)}" else "Projeção indisponível" + (if (why.isNotEmpty()) ": $why" else "")
        return OracleView(inst.symbol, now, state, history.firstOrNull(), cons, shown, un, history.toList(), path, trail.toList(), px) to out
    }
}
