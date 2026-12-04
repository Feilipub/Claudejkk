package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * MENTES DOS TRADERS: each of the 150 rule traders of [Rooms] gets a small deterministic state machine on top of
 * its rule, so that it behaves like someone who reads price action, waits, commits, admits a mistake and stops for
 * a while, instead of being an indicator that is on or off.
 *
 * Nothing here is random, learned on the device or a language model. Everything is a pure function of the closed M1
 * candles plus tables measured by the lab on the selection period ([MindStats]). No trader has a notion of position
 * size, and nothing here places an order: the output is a reading for the screen and, only when the lab says so, for
 * the alert desk. Every mind consults the analytical machines of its style ([Machines]): measuring instruments on the
 * same candles, which enter the conviction and may veto an entry only when the lab kept them there.
 */

private val MBR = Locale("pt", "BR")
private fun m1(x: Double) = String.format(MBR, "%.1f", x)
private fun m2(x: Double) = String.format(MBR, "%.2f", x)
private fun mi(x: Int) = String.format(MBR, "%,d", x)
private fun mpx(x: Double) = if (x.isNaN()) "–" else String.format(MBR, if (abs(x) >= 1000) "%,.0f" else "%,.2f", x)
private fun candlesWord(n: Int) = if (n == 1) "1 candle" else "$n candles"

/**
 * What every trader sees on one candle, computed once and shared by the 150 minds. Distances are in ATR(14).
 * All of it comes from the last [RoomCtx.WINDOW] candles; a swing is only visible [PIVOT_SPAN] candles after it formed.
 */
class Perception internal constructor(
    val close: Double, val atr: Double,
    /** Confirmed swing highs and lows, most recent first, at most [PIVOTS] of each. */
    val swingHighs: DoubleArray, val swingLows: DoubleArray,
    /** +1 = the last two swing highs and the last two swing lows are both rising, -1 = both falling, 0 = anything else. */
    val structure: Int,
    /** (close − the most recent swing) / ATR: how far the current leg has run. NaN without a swing. */
    val leg: Double,
    /** Share of the previous leg (between the last swing high and the last swing low) already retraced; NaN without both swings. [prevLegDir] is that leg's direction. */
    val pullback: Double, val prevLegDir: Int,
    /** Where the candle closed inside its own range: 0 = at the low, 1 = at the high. */
    val closeLocation: Double,
    /** Body, upper wick and lower wick as shares of the candle's range. */
    val bodyShare: Double, val upperWick: Double, val lowerWick: Double,
    val inside: Boolean, val outside: Boolean,
    /** The narrowest range of the last seven candles. */
    val nr7: Boolean,
    /** +1 bullish engulfing, -1 bearish, 0 none. */
    val engulfing: Int,
    /** The nearest level (a swing, the high or low of 20/60/120 candles, or a round number), its distance in ATR, its side (+1 above the price) and how many of the last [TOUCH_BARS] candles came within [TOUCH_ATR] ATR of it without closing beyond. */
    val level: Double, val levelDistance: Double, val levelSide: Int, val touches: Int,
    /** +1 = a close beyond the 20-candle extreme that the closes since then held; -1 = it closed back inside within three candles (trap), or pierced and closed back on this candle. [breakDir] is the side of the break, [breakLevel] the extreme. */
    val breakQuality: Int, val breakDir: Int, val breakLevel: Double,
    /** Range of 8 candles under [CP_RANGE] ATR and ATR(5)/ATR(30) under [CP_ATR]. [rangeSide] = which half of that range the close is in. */
    val compression: Boolean, val rangeSide: Int,
    /** Effort over result: (volume / 20-candle average) / (|body| / ATR). NaN without volume. */
    val effort: Double,
    /** Inputs of the six-cell market context of [RoomContext]. */
    val atrPct: Double, val efficiency: Double,
    /** +1 = the previous candle closed down and this one closed above its high (a pullback ending upward); -1 mirrored. */
    val pullbackEnd: Int,
    /** The six pieces of evidence as the side each one favours (+1 up, -1 down, 0 silent), in the order of [EVIDENCE]. */
    internal val codes: ByteArray,
    /** Identity of the latest pair of swings: changes when a new swing is confirmed. */
    internal val pivotStamp: Long) {

    val structureLabel get() = if (structure > 0) "de alta" else if (structure < 0) "de baixa" else "indefinida"
    /** One line for the screen, numbers only from this object. */
    val summary: String get() = "Estrutura $structureLabel · " + (if (level.isNaN()) "sem nível medido" else "nível ${mpx(level)} a ${m1(levelDistance)} ATR (${if (touches == 1) "1 toque" else "$touches toques"})") + " · compressão: ${if (compression) "sim" else "não"}"

    companion object {
        const val PIVOT_SPAN = 2; const val PIVOTS = 3
        const val NEAR_ATR = 0.5; const val TOUCH_ATR = 0.15; const val TOUCH_BARS = 120
        const val PB_LOW = 0.25; const val PB_HIGH = 0.75
        const val CL_EDGE = 0.7
        const val ER_LOW = 0.75; const val ER_HIGH = 2.0
        const val CP_BARS = 8; const val CP_RANGE = 2.0; const val CP_ATR = 0.6
        const val BREAK_BARS = 20; const val BREAK_LOOK = 3
        val EVIDENCE = listOf("estrutura", "pullback", "fechamento do candle", "qualidade do rompimento", "distância do nível", "esforço × resultado")

        private fun tr(x: RoomCtx, k: Int) = max(x.h[k] - x.l[k], max(abs(x.h[k] - x.c[k - 1]), abs(x.l[k] - x.c[k - 1])))

        /** The reading of the last candle of [x]; null while there are too few candles or no range at all. */
        fun of(x: RoomCtx): Perception? {
            if (!x.ready || x.atr <= 0.0) return null
            val i = x.i; val h = x.h; val l = x.l; val c = x.c; val o = x.o; val atr = x.atr; val p = c[i]
            // ---- confirmed swings, newest first ----
            val hs = DoubleArray(PIVOTS) { Double.NaN }; val ls = DoubleArray(PIVOTS) { Double.NaN }; var nh = 0; var nl = 0; var ah = 0; var al = 0
            var j = i - PIVOT_SPAN
            while (j >= PIVOT_SPAN && (nh < PIVOTS || nl < PIVOTS)) {
                if (nh < PIVOTS && h[j] > h[j - 1] && h[j] > h[j - 2] && h[j] > h[j + 1] && h[j] > h[j + 2]) { if (nh == 0) ah = i - j; hs[nh++] = h[j] }
                if (nl < PIVOTS && l[j] < l[j - 1] && l[j] < l[j - 2] && l[j] < l[j + 1] && l[j] < l[j + 2]) { if (nl == 0) al = i - j; ls[nl++] = l[j] }
                j--
            }
            val s = if (nh < 2 || nl < 2) 0 else if (hs[0] > hs[1] && ls[0] > ls[1]) 1 else if (hs[0] < hs[1] && ls[0] < ls[1]) -1 else 0
            val lastHigh = nh > 0 && (nl == 0 || ah <= al)
            val leg = if (nh == 0 && nl == 0) Double.NaN else (p - (if (lastHigh) hs[0] else ls[0])) / atr
            var pb = Double.NaN; var pld = 0
            if (nh > 0 && nl > 0 && hs[0] > ls[0]) { val size = hs[0] - ls[0]; if (lastHigh) { pld = 1; pb = (hs[0] - p) / size } else { pld = -1; pb = (p - ls[0]) / size } }
            // ---- the candle itself ----
            val rg = h[i] - l[i]; val top = max(o[i], c[i]); val bot = min(o[i], c[i])
            val cl = if (rg <= 0.0) 0.5 else (c[i] - l[i]) / rg
            val bs = if (rg <= 0.0) 0.0 else (top - bot) / rg; val uw = if (rg <= 0.0) 0.0 else (h[i] - top) / rg; val lw = if (rg <= 0.0) 0.0 else (bot - l[i]) / rg
            val inside = h[i] <= h[i - 1] && l[i] >= l[i - 1]; val outside = h[i] > h[i - 1] && l[i] < l[i - 1]
            var nr7 = true; for (k in i - 6 until i) if (h[k] - l[k] <= rg) nr7 = false
            val eng = if (c[i] > o[i] && c[i - 1] < o[i - 1] && c[i] >= o[i - 1] && o[i] <= c[i - 1]) 1 else if (c[i] < o[i] && c[i - 1] > o[i - 1] && c[i] <= o[i - 1] && o[i] >= c[i - 1]) -1 else 0
            // ---- nearest level ----
            var lv = Double.NaN; var best = Double.MAX_VALUE
            fun cand(v: Double) { if (!v.isNaN()) { val d = abs(v - p); if (d < best) { best = d; lv = v } } }
            for (k in 0 until nh) cand(hs[k]); for (k in 0 until nl) cand(ls[k])
            cand(x.hi(20)); cand(x.hi(60)); cand(x.hi(120)); cand(x.lo(20)); cand(x.lo(60)); cand(x.lo(120))
            val step = 10.0.pow(floor(log10(p))) / 20; val below = floor(p / step) * step; cand(below); cand(below + step)
            val dist = if (lv.isNaN()) Double.NaN else best / atr; val side = if (lv.isNaN()) 0 else RoomCtx.sgn(lv - p)
            var touches = 0
            if (!lv.isNaN()) { val tol = TOUCH_ATR * atr; val above = lv >= p
                for (k in max(0, i - TOUCH_BARS + 1)..i) if (if (above) h[k] >= lv - tol && c[k] <= lv else l[k] <= lv + tol && c[k] >= lv) touches++ }
            // ---- break quality on the 20-candle extreme ----
            var bq = 0; var bd = 0; var bl = Double.NaN
            val hi1 = x.hi(BREAK_BARS); val lo1 = x.lo(BREAK_BARS)
            if (h[i] > hi1 && c[i] <= hi1 && c[i - 1] <= hi1) { bq = -1; bd = 1; bl = hi1 }
            else if (l[i] < lo1 && c[i] >= lo1 && c[i - 1] >= lo1) { bq = -1; bd = -1; bl = lo1 }
            else { var b = 1
                while (b <= BREAK_LOOK && bq == 0) { val at = i - b; val up = x.hi(BREAK_BARS, b + 1); val dn = x.lo(BREAK_BARS, b + 1)
                    if (c[at] > up && c[at - 1] <= up) { var held = true; for (k in at + 1..i) if (c[k] <= up) held = false
                        if (held) { bq = 1; bd = 1; bl = up } else if (c[i] <= up) { bq = -1; bd = 1; bl = up } }
                    else if (c[at] < dn && c[at - 1] >= dn) { var held = true; for (k in at + 1..i) if (c[k] >= dn) held = false
                        if (held) { bq = 1; bd = -1; bl = dn } else if (c[i] >= dn) { bq = -1; bd = -1; bl = dn } }
                    b++ } }
            // ---- compression, effort, context ----
            val hi8 = x.hi(CP_BARS, 0); val lo8 = x.lo(CP_BARS, 0)
            var t5 = 0.0; var t30 = 0.0; for (k in i - 29..i) { val t = tr(x, k); t30 += t; if (k > i - 5) t5 += t }
            val cp = (hi8 - lo8) / atr < CP_RANGE && t30 > 0.0 && (t5 / 5) / (t30 / 30) < CP_ATR
            val va = x.volAvg(20); val body = abs(c[i] - o[i])
            val effort = if (va <= 0.0 || va.isNaN()) Double.NaN else if (body <= 0.0) Double.POSITIVE_INFINITY else (x.v[i] / va) / (body / atr)
            val barDir = RoomCtx.sgn(c[i] - o[i])
            val pe = if (c[i] > h[i - 1] && c[i - 1] <= c[i - 2]) 1 else if (c[i] < l[i - 1] && c[i - 1] >= c[i - 2]) -1 else 0
            // ---- evidence as the side each piece favours ----
            val near = !dist.isNaN() && dist < NEAR_ATR
            val codes = ByteArray(6)
            codes[0] = s.toByte()
            codes[1] = (if (pb.isNaN()) 0 else if (pb in PB_LOW..PB_HIGH) pld else if (pb > 1.0) -pld else 0).toByte()
            codes[2] = (if (cl >= CL_EDGE) 1 else if (cl <= 1 - CL_EDGE) -1 else 0).toByte()
            codes[3] = (bq * bd).toByte()
            codes[4] = (if (near) -side else 0).toByte()
            codes[5] = (if (effort.isNaN() || barDir == 0) 0 else if (effort < ER_LOW) barDir else if (effort > ER_HIGH) -barDir else 0).toByte()
            return Perception(p, atr, hs.copyOf(nh), ls.copyOf(nl), s, leg, pb, pld, cl, bs, uw, lw, inside, outside, nr7, eng, lv, dist, side, touches, bq, bd, bl, cp, RoomCtx.sgn(p - (hi8 + lo8) / 2), effort,
                atr / p * 100, x.er(RoomContext.ER_BARS), pe, codes, java.lang.Double.doubleToLongBits(hs[0]) * 31 + java.lang.Double.doubleToLongBits(ls[0]))
        }
    }
}

/** The six states of a mind. [action] is the one word the screen shows for it. */
enum class MindState(val action: String, val label: String) {
    WATCHING("observar", "observando"), STALKING("armar", "armando"), READY("esperar gatilho", "pronto"), IN_IDEA("entrar", "na ideia"), INVALIDATED("sair", "invalidado"), COOLING("parar", "parado")
}

/**
 * Everything measured that the minds read, in one object: the generated one in production, a freshly fitted one per
 * fold in the lab. Tables come from the selection period only.
 */
class MindsModel(val volCuts: DoubleArray, val trendEr: Double, val cost: Double,
                 /** Per room: candles an idea lives (H). */ val horizon: IntArray,
                 /** Per room × evidence (3 × 6, room-major): the weights w of the conviction. */ val weights: DoubleArray,
                 /** Per style (30): added to the conviction threshold of its five traders. */ val thetaOffset: DoubleArray,
                 /** Minds in an idea one side of a room must lead by. Plays the part of [Rooms.MIN_LEAD]. */ val lead: Int,
                 /** Trader × context (150 × 6): calls of the trader's plain rule and their mean result before cost in USD per 1 BTC holding [TraderMemory.HOLD_BARS] candles. Only decides the contexts a trader skips. */
                 val priorN: IntArray, val priorMean: DoubleArray,
                 /** Per room × directional machine (3 × 6, room-major, in the order of [Machines.DIRECTIONAL]): the weight of a consulted machine's side in the conviction. */ val machineWeights: DoubleArray,
                 val plans: Map<Int, RoomPlan>,
                 /** The lab's counts for Relógio and Memória de contexto; null for an instrument that was not measured. */ val tables: MachineTables? = null,
                 /** Do the consulted machines add evidence to the conviction, and may they veto an entry or invalidate an idea. False = the machines are readings on the screen only. The lab decides both. */
                 val machineEvidence: Boolean = false, val machineVetoes: Boolean = false,
                 /** Lab switch: "one mind per family" (only the middle variant of each style thinks). The product keeps all 150 minds. */ val onePerFamily: Boolean = false) {
    /** Non-preferred cells: at least [MIN_CASES] calls and more than [TraderMemory.BAD_MARGIN] USD per call under the trader's own average (the rule [TraderMemory] already uses). */
    internal val bad = BooleanArray(SuperRooms.TRADERS * RoomContext.COUNT)
    val badCells get() = bad.count { it }

    init {
        require(volCuts.size == 2 && horizon.size == 3 && weights.size == 18 && machineWeights.size == 18 && thetaOffset.size == SuperRooms.FAMILIES && lead >= 1)
        require(priorN.size == 900 && priorMean.size == 900 && horizon.all { it in 1..30 } && machineWeights.all { abs(it) <= W_MAX + 1e-9 }) { "table out of bounds" }
        for (t in 0 until SuperRooms.TRADERS) { var n = 0; var g = 0.0; for (c in 0 until RoomContext.COUNT) { n += priorN[t * 6 + c]; g += priorN[t * 6 + c] * priorMean[t * 6 + c] }
            if (n > 0) for (c in 0 until RoomContext.COUNT) { val k = t * 6 + c; bad[k] = priorN[k] >= MIN_CASES && priorMean[k] < g / n - TraderMemory.BAD_MARGIN } }
    }

    /** Conviction threshold of one trader: [THETA_BASE] + [THETA_STEP] per variant + its style's offset. */
    fun theta(trader: Int) = THETA_BASE + THETA_STEP * (trader % SuperRooms.VARIANTS) + thetaOffset[trader / SuperRooms.VARIANTS]
    /** Candles a thesis may wait for its trigger: 2 / 4 / 8 by room, times (1 + variant / 2). */
    fun patience(trader: Int) = PATIENCE[trader / Rooms.SIZE] * (2 + trader % SuperRooms.VARIANTS) / 2
    /** Candles out after a losing idea: H × (1 + variant), doubled from the second straight loss, at most [COOL_MAX]. */
    fun cooling(trader: Int, losses: Int) = min(COOL_MAX, horizon[trader / Rooms.SIZE] * (1 + trader % SuperRooms.VARIANTS) * (if (losses >= 2) 2 else 1))
    fun context(p: Perception) = RoomContext.index(p.atrPct, p.efficiency, volCuts, trendEr)
    /** What the machines style [family] consults add to its conviction for a buyer on a packed reading: the sum of weight × side over its directional machines. 0 while [machineEvidence] is off. */
    internal fun machineTerm(family: Int, signal: Int): Double { if (!machineEvidence) return 0.0; val r = family / SuperRooms.ROOM_FAMILIES; var a = 0.0
        for (m in 0 until Machines.DIRECTIONAL.size) if (Machines.consults(family, Machines.DIRECTIONAL[m])) a += machineWeights[r * 6 + m] * Machines.code(signal, m)
        return a }
    fun with(machineEvidence: Boolean = this.machineEvidence, machineVetoes: Boolean = this.machineVetoes, onePerFamily: Boolean = this.onePerFamily, lead: Int = this.lead, plans: Map<Int, RoomPlan> = this.plans, tables: MachineTables? = this.tables) =
        MindsModel(volCuts, trendEr, cost, horizon, weights, thetaOffset, lead, priorN, priorMean, machineWeights, plans, tables, machineEvidence, machineVetoes, onePerFamily)

    companion object {
        const val THETA_BASE = 0.55; const val THETA_STEP = 0.03
        /** Under this conviction the evidence is against the thesis and the trader drops it. */
        const val K_NEUTRAL = 0.5
        const val COOL_MAX = 30
        /** A table cell with fewer cases than this says nothing. */
        const val MIN_CASES = 200
        /** The largest weight of a room's evidence table. */
        const val W_MAX = 0.10
        val PATIENCE = intArrayOf(2, 4, 8)

        /** No measurement at all: equal weights, no offsets, every context accepted, the machines as readings only. For tests and for an instrument that was not measured. */
        fun neutral(cost: Double, plans: Map<Int, RoomPlan> = emptyMap(), lead: Int = 3) = MindsModel(doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE), Double.MAX_VALUE, cost, intArrayOf(3, 3, 3),
            DoubleArray(18) { W_MAX / 2 }, DoubleArray(SuperRooms.FAMILIES), lead, IntArray(900), DoubleArray(900), DoubleArray(18), plans)

        /** Text of the trader × context table: `n,mean` per cell joined by ';'. */
        fun save(n: IntArray, mean: DoubleArray): String = n.indices.joinToString(";") { if (n[it] == 0) "" else n[it].toString() + "," + String.format(Locale.US, "%.4f", mean[it]) }
        internal fun load(s: String, size: Int, n: IntArray, mean: DoubleArray): Boolean = runCatching { val p = s.split(';'); if (p.size != size) return false
            for (k in 0 until size) if (p[k].isNotEmpty()) { val q = p[k].split(','); if (q.size != 2) return false; n[k] = q[0].toInt(); mean[k] = q[1].toDouble(); if (n[k] < 0 || mean[k].isNaN()) return false }
            true }.getOrDefault(false)

        /** The model generated by `Backtest minds`. A damaged table gives an empty one (every context accepted), never a made-up one. */
        val generated: MindsModel by lazy {
            val pn = IntArray(900); val pm = DoubleArray(900)
            if (!load(MindStats.prior, 900, pn, pm)) { pn.fill(0); pm.fill(0.0) }
            MindsModel(MindStats.volCuts, MindStats.trendEr, MindStats.cost, MindStats.horizon, MindStats.weights, MindStats.thetaOffset, MindStats.lead, pn, pm, MindStats.machineWeights, MindStats.plans,
                MachineTables.generated, MindStats.machinesInConviction, MindStats.machinesInConviction)
        }
    }
}

/** The 150 minds in primitive arrays: one slot per trader, in the order of [Rooms.traders]. */
internal class MindArrays {
    val state = ByteArray(N); val side = ByteArray(N); val timer = IntArray(N); val age = IntArray(N)
    val conv = DoubleArray(N) { Double.NaN }; val entry = DoubleArray(N) { Double.NaN }; val entryAtr = DoubleArray(N) { Double.NaN }; val invalid = DoubleArray(N) { Double.NaN }
    val losses = ByteArray(N); val sinceLoss = IntArray(N); val spentSide = ByteArray(N); val spentStamp = LongArray(N); val prevVote = ByteArray(N); val voteSince = LongArray(N)
    /** Why a trader has no vote on this candle apart from its state: [OK], [CONTEXT], [NO_DATA] or [ABSENT]. */
    val flag = ByteArray(N)
    /** Result in ATR of the idea that ended on this candle; NaN when none ended. */
    val result = DoubleArray(N) { Double.NaN }
    /** Machine index + 1 that stopped this mind on this candle (an entry vetoed, or an idea invalidated by Estrutura); 0 = none. */
    val veto = ByteArray(N)

    fun copy() = MindArrays().also { o -> state.copyInto(o.state); side.copyInto(o.side); timer.copyInto(o.timer); age.copyInto(o.age); conv.copyInto(o.conv); entry.copyInto(o.entry); entryAtr.copyInto(o.entryAtr)
        invalid.copyInto(o.invalid); losses.copyInto(o.losses); sinceLoss.copyInto(o.sinceLoss); spentSide.copyInto(o.spentSide); spentStamp.copyInto(o.spentStamp); prevVote.copyInto(o.prevVote); voteSince.copyInto(o.voteSince)
        flag.copyInto(o.flag); result.copyInto(o.result); veto.copyInto(o.veto) }

    companion object { const val N = SuperRooms.TRADERS; const val OK = 0; const val CONTEXT = 1; const val NO_DATA = 2; const val ABSENT = 3 }
}

/** One mind on one reading, with every number its thought may quote. */
data class MindRead(val trader: RoomTrader, val state: MindState, /** +1 buy, -1 sell, 0 none. */ val side: Int,
                    /** False = "no vote": cooling, just invalidated, a context where its record is bad, or no data for its rule. */ val available: Boolean,
                    /** The side it votes: its [side] only while IN_IDEA and [available]. */ val vote: Int,
                    /** Conviction K (NaN while it has no thesis) and the threshold it must reach. */ val conviction: Double, val theta: Double,
                    /** Candles left: of patience (STALKING, READY), of the idea (IN_IDEA) or out (COOLING). */ val timer: Int,
                    /** Candles since the entry. */ val age: Int, val entry: Double,
                    /** The close beyond which the idea is wrong: the swing behind the entry or one ATR against it, whichever is nearer. */ val invalidation: Double,
                    /** Straight losing ideas. */ val losses: Int,
                    /** Index of the machine ([Machines.NAMES]) that vetoed its entry or invalidated its idea on this candle; -1 = none. */ val vetoBy: Int,
                    /** Its plain rule's record in this market context: calls and mean result before cost, USD per 1 BTC. */ val contextCalls: Int, val contextMean: Double,
                    val skipsContext: Boolean, val noData: Boolean)

/** One room of minds. [buy], [sell], [neutral] and [noVote] are head counts; [buyWeight] and [sellWeight] the same votes weighed by each mind's conviction. */
class MindRoom internal constructor(val index: Int, val name: String, val buy: Int, val sell: Int, val neutral: Int, val noVote: Int, val buyWeight: Double, val sellWeight: Double, val dir: Int,
                                    /** Minds in each state, in the order of [MindState]. */ val states: IntArray) {
    val label get() = if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "NEUTRA"
}

/**
 * The reading of the 150 minds on one candle. A snapshot: it does not change when the minds step again.
 * [closed] = false marks a tentative reading of a forming candle ([TraderMinds.peek]), which was never committed.
 */
class MindsView internal constructor(val time: Long, val closed: Boolean, val perception: Perception, /** The ten analytical machines on the same candle. */ val machines: MachinesView,
                                     /** Index of the market context, 0..5 ([RoomContext.label]). */ val context: Int, val model: MindsModel,
                                     /** Closed candles the minds have lived since their last restart; under [TraderMinds.REPLAY_BARS] they are still warming up. */ val warm: Int,
                                     private val s: MindArrays, private val base: () -> RoomsView?) {
    val rooms: List<MindRoom> = (0 until 3).map { r -> var b = 0; var se = 0; var ne = 0; var nv = 0; var bw = 0.0; var sw = 0.0; val st = IntArray(STATES.size)
        for (k in r * Rooms.SIZE until (r + 1) * Rooms.SIZE) { st[s.state[k].toInt()]++; val v = TraderMinds.vote(s, k)
            if (v > 0) { b++; bw += s.conv[k] } else if (v < 0) { se++; sw += s.conv[k] } else if (TraderMinds.available(s, k)) ne++ else nv++ }
        MindRoom(r, Rooms.names[r], b, se, ne, nv, bw, sw, TraderMinds.roomDir(b, se, model.lead), st) }
    val dir = RoomCtx.sgn(rooms.sumOf { it.dir }.toDouble())
    val key = if (dir == 0) -1 else Rooms.key(rooms.map { it.dir }, dir)
    val plan: RoomPlan? get() = model.plans[key]
    val label get() = if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "NEUTRA"
    val warmedUp get() = warm >= TraderMinds.REPLAY_BARS
    val contextLabel get() = RoomContext.label(context)

    fun state(trader: Int): MindState = STATES[s.state[trader].toInt()]
    fun side(trader: Int): Int = s.side[trader].toInt()
    fun conviction(trader: Int): Double = s.conv[trader]
    fun theta(trader: Int): Double = model.theta(trader)
    fun timer(trader: Int): Int = s.timer[trader]
    fun invalidation(trader: Int): Double = s.invalid[trader]
    fun available(trader: Int): Boolean = TraderMinds.available(s, trader)
    /** +1 / -1 only for a mind that is in an idea and may vote; 0 otherwise. */
    fun vote(trader: Int): Int = TraderMinds.vote(s, trader)
    /** The one word for what the mind is doing: observar, armar, esperar gatilho, entrar, sair or parar. */
    fun action(trader: Int): String = state(trader).action

    /** Every number of one mind, by index in [Rooms.traders] (0..149). */
    fun mind(trader: Int): MindRead { val sd = side(trader); val cell = trader * RoomContext.COUNT + context; val st = state(trader); val has = st != MindState.WATCHING
        return MindRead(Rooms.traders[trader], st, sd, available(trader), vote(trader), if (has) s.conv[trader] else Double.NaN, theta(trader), s.timer[trader], s.age[trader], s.entry[trader], s.invalid[trader],
            s.losses[trader].toInt(), s.veto[trader] - 1, model.priorN[cell], model.priorMean[cell], s.flag[trader].toInt() == MindArrays.CONTEXT, s.flag[trader].toInt() == MindArrays.NO_DATA) }

    /**
     * The machines this trader's style consults and what each told it on this candle: a veto of its entry, evidence for or
     * against its thesis (the sign of what the machine added to the conviction), or a plain reading. While the model keeps
     * the machines out of the conviction, or the mind has no thesis, every note is a reading.
     */
    fun consulted(trader: Int): List<MachineNote> { val g = trader / SuperRooms.VARIANTS; val r = trader / Rooms.SIZE; val st = state(trader); val sd = side(trader); val sig = machines.signal
        val thesis = sd != 0 && (st == MindState.STALKING || st == MindState.READY); val v = if (thesis && model.machineVetoes) Machines.veto(g, sd, sig) else -1
        return Machines.consultsRaw(g).map { m -> val q = machines.all[m]; val dm = Machines.DIRECTIONAL.indexOf(m)
            val push = if (!thesis || !model.machineEvidence || dm < 0) 0.0 else sd * model.machineWeights[r * 6 + dm] * Machines.code(sig, dm)
            if (m == v) MachineNote(q, MachineEffect.VETO, "${q.name}: ${Machines.vetoWords(m)} (veto)")
            else MachineNote(q, if (push > 0) MachineEffect.FAVOR else if (push < 0) MachineEffect.AGAINST else MachineEffect.READING, if (q.directional && q.brief == q.hint) "${q.name} ${q.hint}" else "${q.name}: ${q.brief}") } }

    private fun sideWord(d: Int) = if (d > 0) "compra" else "venda"
    private fun vetoed(m: MindRead) = if (m.vetoBy < 0) "" else " Veto da máquina ${Machines.NAMES[m.vetoBy]}: ${Machines.vetoWords(m.vetoBy)}."
    private fun trigger(t: RoomTrader) = when (t.room) { 0 -> "a minha regra disparar (${t.style}: ${t.rule})"; 1 -> "um candle fechando a meu favor ou uma armadilha contra o esticão"; else -> "o fim do pullback (fechar além do candle anterior)" }
    private fun thesis(t: RoomTrader, d: Int) = if (t.room != 0) "${t.style} (${t.rule})" else if (perception.structure == d) "estrutura ${perception.structureLabel}" else "compressão com o preço na metade de ${if (d > 0) "cima" else "baixo"} da faixa"

    /**
     * What the mind would say, in the first person, built only from numbers of this view ([mind]) and the trader's own
     * published rule. Built when asked for, never for all 150 at once by the engine itself.
     */
    fun thought(trader: Int): String { val m = mind(trader); val t = m.trader; val p = perception
        if (s.flag[trader].toInt() == MindArrays.ABSENT) return "Fora desta contagem."
        if (m.skipsContext) return "Neste contexto ($contextLabel) meu histórico é " + (if (m.contextCalls == 0) "sem chamadas medidas" else "${mi(m.contextCalls)} chamadas, média de US$ ${m2(m.contextMean)} por chamada antes do custo") + "; não voto."
        if (m.noData) return "Sem dados para a minha regra (${t.style}); não voto."
        return when (m.state) {
            MindState.WATCHING -> "Nada para mim: estrutura ${p.structureLabel}, " + (if (p.level.isNaN()) "sem nível medido." else "preço a ${m1(p.levelDistance)} ATR do nível ${mpx(p.level)}.")
            MindState.STALKING -> "Tenho uma tese de ${sideWord(m.side)}: ${thesis(t, m.side)}. Espero ${trigger(t)} por mais ${candlesWord(m.timer)}. Convicção ${m2(m.conviction)}, preciso de ${m2(m.theta)}."
            MindState.READY -> "Convicção ${m2(m.conviction)} ≥ ${m2(m.theta)}. Falta só o gatilho: ${trigger(t)}.${vetoed(m)}"
            MindState.IN_IDEA -> "Entrei há ${candlesWord(m.age)} em ${sideWord(m.side)} a ${mpx(m.entry)}; a ideia morre se fechar além de ${mpx(m.invalidation)}."
            MindState.INVALIDATED -> if (m.vetoBy == Machines.ESTRUTURA) "Errei: a máquina Estrutura marcou rompimento de pivô contra a ideia. Saio." else "Errei: fechou além de ${mpx(m.invalidation)}. Saio."
            MindState.COOLING -> "Perdi ${m.losses} ${if (m.losses == 1) "seguida" else "seguidas"}; fico fora ${candlesWord(m.timer)}."
        } }

    /**
     * This reading in the shape [RoomsDesk] takes: the minds' side, key and plan, and per room the minds' votes and
     * head counts. Levels, price and ATR are those of the plain rooms on the same candles. Null only when the plain
     * rooms have no reading.
     */
    val asRoomsView: RoomsView? by lazy(LazyThreadSafetyMode.NONE) { val b = base() ?: return@lazy null
        b.copy(rooms = b.rooms.mapIndexed { r, v -> val mr = rooms[r]
            v.copy(votes = v.votes.map { tv -> val k = tv.trader.id - 1; TraderVote(tv.trader, vote(k), available(k)) }, buy = mr.buy, sell = mr.sell, neutral = mr.neutral, dir = mr.dir) }, dir = dir, key = key, plan = plan) }

    private companion object { val STATES = MindState.values() }
}

/**
 * The 150 minds. Feed it every CLOSED M1 candle in order with [step]; ask about a forming candle with [peek], which
 * commits nothing; after a start or a gap rebuild the state with [replay]. Same candles in, same states out.
 */
class TraderMinds(val model: MindsModel = MindsModel.generated) {
    private var st = MindArrays(); private var lastTime = Long.MIN_VALUE; private var warm = 0
    /** Round-trip cost the Custo machine measures against, in price units. Starts at the model's; the app may write the user's own. */
    @Volatile var cost: Double = model.cost
    /** The reading of the last closed candle stepped; null before the first. */
    @Volatile var last: MindsView? = null; private set

    fun reset() { st = MindArrays(); lastTime = Long.MIN_VALUE; warm = 0; last = null }

    /**
     * One closed candle: the last of [candles] (pass at least [RoomCtx.WINDOW]). A candle not newer than the last one
     * stepped changes nothing and returns the standing reading; a gap of more than one minute restarts every mind
     * from WATCHING first, because the timers count candles. Null while there is too little data.
     */
    fun step(candles: List<Candle>): MindsView? { val x = RoomCtx(candles); return step(x, votesOf(x), candles.last().openTime) { Rooms.evaluate(x, candles.last().openTime, model.plans) } }

    /** The same on a scan the caller already built for the Super Salas, so the candles are read once. [time] = open time of the scan's last candle. */
    fun step(scan: SuperRooms.Scan, time: Long): MindsView? = step(scan.x, scan.votes, time) { scan.base }

    private fun step(x: RoomCtx, votes: ByteArray, time: Long, base: () -> RoomsView?): MindsView? {
        if (time <= lastTime) return last
        val p = Perception.of(x) ?: return null; val q = Machines.read(x, time, cost, model.tables) ?: return null
        if (lastTime != Long.MIN_VALUE && time != lastTime + BAR_MS) { st = MindArrays(); warm = 0 }
        advance(p, q.signal, votes, 0, 0, MindArrays.N, st, time); lastTime = time; warm++
        return MindsView(time, true, p, q, model.context(p), model, warm, st.copy(), base).also { last = it }
    }

    /**
     * Tentative reading of a forming candle (the last of [candles]): what every mind would do if it closed as it is
     * now. Nothing is committed; the next [step] starts from the last closed candle as if this had never been asked.
     */
    fun peek(candles: List<Candle>): MindsView? { val x = RoomCtx(candles); val p = Perception.of(x) ?: return null; val time = candles.last().openTime; val q = Machines.read(x, time, cost, model.tables) ?: return null
        val tmp = st.copy(); advance(p, q.signal, votesOf(x), 0, 0, MindArrays.N, tmp, time)
        return MindsView(time, false, p, q, model.context(p), model, warm, tmp) { Rooms.evaluate(x, time, model.plans) } }

    /**
     * Rebuilds the state from nothing by stepping the last [n] closed candles of [candles] (all of them closed).
     * Needs [n] + [RoomCtx.WINDOW] − 1 candles for the full replay; with fewer it replays what there is and the view's
     * [MindsView.warm] says how many. The lab measures the minds as a continuous run and reports how closely a replay of
     * [REPLAY_BARS] candles reproduces it.
     */
    fun replay(candles: List<Candle>, n: Int = REPLAY_BARS): MindsView? { reset()
        for (e in max(RoomCtx.MIN_BARS, candles.size - n + 1)..candles.size) { val x = RoomCtx(candles.subList(max(0, e - RoomCtx.WINDOW), e)); val time = candles[e - 1].openTime
            if (e < candles.size) { val p = Perception.of(x) ?: continue; val q = Machines.read(x, time, cost, model.tables) ?: continue; if (lastTime != Long.MIN_VALUE && time != lastTime + BAR_MS) { st = MindArrays(); warm = 0 }
                advance(p, q.signal, votesOf(x), 0, 0, MindArrays.N, st, time); lastTime = time; warm++ }
            else return step(x, votesOf(x), time) { Rooms.evaluate(x, time, model.plans) } }
        return last }

    /** Lab entry: steps traders [from, to) on a reading already computed ([signal] = [MachinesView.signal] of the same candle). Returns the arrays, which the caller must only read. */
    internal fun stepRange(p: Perception, signal: Int, votes: ByteArray, off: Int, from: Int, to: Int, time: Long): MindArrays { advance(p, signal, votes, off, from, to, st, time); return st }

    private fun stamp(s: MindArrays, k: Int, room: Int, p: Perception) = when (room) { 0 -> p.pivotStamp; 1 -> s.voteSince[k]; else -> s.voteSince[k] * 31 + p.pivotStamp }

    /** The state machine, one closed candle for traders [from, to). The only place a state changes. */
    private fun advance(p: Perception, q: Int, votes: ByteArray, off: Int, from: Int, to: Int, s: MindArrays, time: Long) {
        val ctx = model.context(p); val w = model.weights; val cd = p.codes; val nv = SuperRooms.VARIANTS
        val ev = DoubleArray(3) { r -> var a = 0.0; for (j in 0 until 6) a += w[r * 6 + j] * cd[j]; a }
        var g = -1; var mev = 0.0; val breakNow = if (model.machineVetoes) Machines.breakNow(q) else 0
        for (k in from until to) {
            if (k / nv != g) { g = k / nv; mev = model.machineTerm(g, q) }
            if (model.onePerFamily && k % SuperRooms.VARIANTS != SuperRooms.VARIANTS / 2) { s.flag[k] = MindArrays.ABSENT.toByte(); continue }
            val raw = votes[off + k].toInt(); val noData = raw == RoomCtx.ABSTAIN; val rv = if (noData) 0 else raw
            if (rv != s.prevVote[k].toInt()) { s.prevVote[k] = rv.toByte(); s.voteSince[k] = time }
            val r = k / Rooms.SIZE; val bad = model.bad[k * RoomContext.COUNT + ctx]
            s.flag[k] = (if (bad) MindArrays.CONTEXT else if (noData) MindArrays.NO_DATA else MindArrays.OK).toByte(); s.result[k] = Double.NaN; s.veto[k] = 0
            if (s.losses[k] > 0 && ++s.sinceLoss[k] > FORGET_BARS) s.losses[k] = 0
            when (s.state[k].toInt()) {
                IN_IDEA -> { val d = s.side[k].toInt(); s.age[k]++; s.timer[k] = max(0, model.horizon[r] - s.age[k])
                    val res = (p.close - s.entry[k]) * d / s.entryAtr[k]; val broken = breakNow == -d && Machines.consults(g, Machines.ESTRUTURA); val dead = (p.close - s.invalid[k]) * d < 0 || broken
                    if (broken) s.veto[k] = (Machines.ESTRUTURA + 1).toByte()
                    if (dead || s.age[k] >= model.horizon[r]) { s.result[k] = res; s.spentSide[k] = d.toByte(); s.spentStamp[k] = stamp(s, k, r, p); s.conv[k] = Double.NaN
                        if (dead || res < 0) { s.losses[k] = min(s.losses[k] + 1, 99).toByte(); s.sinceLoss[k] = 0; s.timer[k] = model.cooling(k, s.losses[k].toInt()); s.state[k] = (if (dead) INVALIDATED else COOLING).toByte() }
                        else { s.losses[k] = 0; s.state[k] = WATCHING.toByte(); s.side[k] = 0; s.timer[k] = 0 } } }
                INVALIDATED -> s.state[k] = COOLING.toByte()
                COOLING -> if (--s.timer[k] <= 0) { s.state[k] = WATCHING.toByte(); s.side[k] = 0; s.timer[k] = 0 }
                else -> think(p, s, k, r, rv, bad || noData, ev[r] + mev, q)
            }
        }
    }

    /** WATCHING, STALKING and READY: is there a thesis, is the conviction there, did the trigger candle close. */
    private fun think(p: Perception, s: MindArrays, k: Int, r: Int, rv: Int, skip: Boolean, ev: Double, q: Int) {
        val st0 = s.state[k].toInt(); val side0 = s.side[k].toInt()
        fun watch() { s.state[k] = WATCHING.toByte(); s.side[k] = 0; s.timer[k] = 0; s.conv[k] = Double.NaN }
        if (skip) { watch(); return }
        // the thesis: Impulso needs the structure (or a compression) to be there before its rule fires; in Reversão (thesis) and Tendência (bias) it is the trader's own rule, and it stays alive for the trader's patience after the rule goes quiet
        val ts = when (r) { 0 -> if (p.structure != 0) p.structure else if (p.compression) p.rangeSide else 0; else -> if (st0 != WATCHING && rv != -side0) side0 else rv }
        if (ts == 0) { watch(); return }
        val cur = stamp(s, k, r, p); var wasReady = false
        if (st0 == WATCHING || ts != side0) {
            if (ts == s.spentSide[k].toInt() && cur == s.spentStamp[k]) { watch(); return }          // this very thesis was already used up: wait for a new one
            s.side[k] = ts.toByte(); s.timer[k] = model.patience(k)
        } else { if (--s.timer[k] <= 0) { s.spentSide[k] = ts.toByte(); s.spentStamp[k] = cur; watch(); return }; wasReady = st0 == READY }
        val kk = MindsModel.K_NEUTRAL + ts * ev
        s.conv[k] = kk
        if (kk < MindsModel.K_NEUTRAL) { s.spentSide[k] = ts.toByte(); s.spentStamp[k] = cur; watch(); return }
        if (kk < model.theta(k)) { s.state[k] = STALKING.toByte(); return }
        val trigger = when (r) { 0 -> rv == ts; 1 -> p.codes[2].toInt() == ts || (p.breakQuality < 0 && p.breakDir == -ts); else -> p.pullbackEnd == ts }
        if (!(wasReady && trigger)) { s.state[k] = READY.toByte(); return }
        // a consulted machine may refuse the entry: the mind stays ready and its patience keeps running
        if (model.machineVetoes) { val v = Machines.veto(k / SuperRooms.VARIANTS, ts, q); if (v >= 0) { s.veto[k] = (v + 1).toByte(); s.state[k] = READY.toByte(); return } }
        // the idea: entry at this close; wrong beyond the swing behind it or one ATR against it, whichever is nearer
        var lvl = p.close - ts * p.atr
        for (q in if (ts > 0) p.swingLows else p.swingHighs) if ((p.close - q) * ts > 0 && (q - lvl) * ts > 0) lvl = q
        s.state[k] = IN_IDEA.toByte(); s.entry[k] = p.close; s.entryAtr[k] = p.atr; s.invalid[k] = lvl; s.age[k] = 0; s.timer[k] = model.horizon[r]
    }

    companion object {
        /** Closed candles replayed to rebuild the state at start-up. */
        const val REPLAY_BARS = 240
        /** Candles to keep for [replay]: the replay itself plus the window of the first replayed reading. */
        const val CANDLES = REPLAY_BARS + RoomCtx.WINDOW - 1
        /** A loss streak is forgotten after this many candles without a new loss. */
        const val FORGET_BARS = 120
        const val BAR_MS = 60_000L
        internal const val WATCHING = 0; internal const val STALKING = 1; internal const val READY = 2; internal const val IN_IDEA = 3; internal const val INVALIDATED = 4; internal const val COOLING = 5

        /** The 150 plain-rule votes on a context: +1, -1, 0 or [RoomCtx.ABSTAIN]. */
        fun votesOf(x: RoomCtx): ByteArray = ByteArray(MindArrays.N) { Rooms.traders[it].vote(x).toByte() }
        /** A room of minds takes a side when it leads by [lead] and is at least twice the other, the same shape as the plain rooms. */
        fun roomDir(buy: Int, sell: Int, lead: Int) = if (buy - sell >= lead && buy >= 2 * sell) 1 else if (sell - buy >= lead && sell >= 2 * buy) -1 else 0
        internal fun available(s: MindArrays, k: Int) = s.flag[k].toInt() == MindArrays.OK && s.state[k].toInt() <= IN_IDEA
        internal fun vote(s: MindArrays, k: Int) = if (s.state[k].toInt() == IN_IDEA && s.flag[k].toInt() == MindArrays.OK) s.side[k].toInt() else 0
    }
}
