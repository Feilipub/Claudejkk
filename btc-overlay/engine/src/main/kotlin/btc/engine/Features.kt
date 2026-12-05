package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Per-bar market context, computed column-wise over a candle series. Every value at index i
 * uses only bars 0..i (pivots become visible [PIVOT_K] bars after they form), so the same
 * arrays drive both the live engine (last index) and the backtest (every index).
 */
class Features(val s: Series, val indicators: List<Indicator>, keepValues: Boolean = false, useLiveOnly: Boolean = true,
               excluded: Set<String> = emptySet()) {
    val n = s.size
    /** votes[k][i]: vote of indicator k at bar i (-1, 0, +1); always 0 where unavailable. */
    val votes: Array<ByteArray>
    /** avail[k][i]: indicator k has real data at bar i and takes part in the consensus. */
    val avail: Array<BooleanArray>
    /** hasData[k][i]: the indicator's value is defined (may still be excluded from the consensus). */
    val hasData: Array<BooleanArray>
    /** values[k][i], kept only for the live panel (null in the backtest to save memory). */
    val values: Array<DoubleArray>?
    val groupOf: IntArray = IntArray(indicators.size) { indicators[it].group.ordinal }
    val sourceOf: IntArray = IntArray(indicators.size) { indicators[it].source.ordinal }
    /** Correlation cluster of each indicator (see [Clusters]); indicators in one cluster share one vote. */
    val clusterOf: IntArray
    val clusterCount: Int
    private val index: Map<String, Int> = indicators.withIndex().associate { it.value.name to it.index }
    fun idx(name: String) = index[name] ?: -1
    /** Vote of the named indicator at bar i, 0 when absent or unavailable. */
    fun voteOf(k: Int, i: Int) = if (k < 0) 0 else votes[k][i].toInt()

    init {
        val vs = ArrayList<DoubleArray>()
        votes = Array(indicators.size) { ByteArray(n) }
        hasData = Array(indicators.size) { BooleanArray(n) }
        avail = Array(indicators.size) { k ->
            val ind = indicators[k]; val c = ind.calc(s); val counted = (useLiveOnly || !ind.liveOnly) && ind.name !in excluded
            if (keepValues) vs += c.value
            val hd = hasData[k]; val vt = votes[k]
            BooleanArray(n) { i -> val ok = !c.value[i].isNaN(); hd[i] = ok; if (ok && counted) { vt[i] = c.vote[i].toByte(); true } else false }
        }
        values = if (keepValues) vs.toTypedArray() else null
        val ids = HashMap<String, Int>(); var next = 0
        Clusters.groups.forEach { g -> val id = next++; g.forEach { ids[it] = id } }
        clusterOf = IntArray(indicators.size) { k ->
            val id = ids[indicators[k].name]
            // a stored cluster only applies between indicators of the same group
            if (id != null) id * Group.entries.size + groupOf[k] + 1_000_000 else -1
        }
        val remap = HashMap<Int, Int>(); var cc = 0
        for (k in clusterOf.indices) clusterOf[k] = if (clusterOf[k] < 0) cc++ else remap.getOrPut(clusterOf[k]) { cc++ }
        clusterCount = cc
    }

    val close = s.c
    val atr = Ta.atr(s, 14)
    val ema20 = Ta.ema(s.c, 20)
    val ema50 = Ta.ema(s.c, 50)
    val adx: DoubleArray
    init { adx = Ta.adx(s, 14).first }
    /** EMA50 slope over 10 bars, in ATR units. */
    val slope = DoubleArray(n) { if (it < 10 || atr[it] == 0.0) 0.0 else (ema50[it] - ema50[it - 10]) / atr[it] }
    /** ATR as % of price, ranked against the last 300 bars (0..1). */
    val atrPct = Ta.percentileRank(DoubleArray(n) { atr[it] / s.c[it] }, 300)
    /** Bollinger(20) width ranked against the last 300 bars; low = compression. */
    val bbwPct: DoubleArray
    init {
        val m = Ta.sma(s.c, 20); val sd = Ta.stdev(s.c, 20)
        bbwPct = Ta.percentileRank(DoubleArray(n) { if (m[it].isNaN()) Double.NaN else 4 * sd[it] / m[it] }, 300)
    }
    /** Volume relative to the previous 20 bars. */
    val relVol: DoubleArray
    /** Short (5) vs long (20) volume average: < 0.7 = fading participation. */
    val volTrend: DoubleArray
    init {
        val v20 = Ta.sma(s.v, 20); val v5 = Ta.sma(s.v, 5)
        relVol = DoubleArray(n) { if (it < 21 || v20[it - 1] == 0.0) 1.0 else s.v[it] / v20[it - 1] }
        volTrend = DoubleArray(n) { if (v20[it].isNaN() || v20[it] == 0.0) 1.0 else v5[it] / v20[it] }
    }
    /** Sign changes of EMA3-EMA8 over the last 20 bars (whipsaw count). */
    val crosses = IntArray(n)
    init {
        val f = Ta.ema(s.c, 3); val sl = Ta.ema(s.c, 8)
        var prev = 0
        val flip = IntArray(n)
        for (i in 0 until n) { val sg = if (f[i] > sl[i]) 1 else -1; if (i > 0 && sg != prev) flip[i] = 1; prev = sg }
        var run = 0
        for (i in 0 until n) { run += flip[i]; if (i >= 20) run -= flip[i - 20]; crosses[i] = run }
    }
    val rsi = Ta.rsi(s.c, 14)
    val macdHist: DoubleArray
    init {
        val m = DoubleArray(n).also { val a = Ta.ema(s.c, 12); val b = Ta.ema(s.c, 26); for (i in it.indices) it[i] = a[i] - b[i] }
        val sig = Ta.ema(m, 9); macdHist = DoubleArray(n) { m[it] - sig[it] }
    }

    // --- structure (confirmed pivots only) ---
    /** Last confirmed swing high / low visible at bar i (NaN if none yet). */
    val swingHigh = DoubleArray(n) { Double.NaN }
    val swingLow = DoubleArray(n) { Double.NaN }
    /** +1 higher highs & higher lows, -1 lower highs & lower lows, 0 mixed. */
    val structure = IntArray(n)
    /** +1 bullish divergence active, -1 bearish, 0 none (RSI and MACD histogram separately). */
    val rsiDiv = IntArray(n)
    val macdDiv = IntArray(n)
    /** +1 a breakdown below swing low failed (bullish), -1 a breakout above swing high failed (bearish). */
    val fakeout = IntArray(n)
    /** +1 long lower wick rejection (bullish), -1 long upper wick (bearish). */
    val rejection = IntArray(n)

    init {
        val (ph, pl) = Ta.pivots(s.h, s.l, PIVOT_K)
        var h1 = -1; var h2 = -1; var l1 = -1; var l2 = -1   // last two confirmed pivot indices
        var bearDivUntil = -1; var bullDivUntil = -1; var bearMDivUntil = -1; var bullMDivUntil = -1
        for (i in 0 until n) {
            val j = i - PIVOT_K   // pivot that becomes confirmed at bar i
            if (j >= 0 && ph[j]) {
                h1 = h2; h2 = j
                if (h1 >= 0 && j - h1 <= 40 && s.h[h2] > s.h[h1]) {
                    if (rsi[h2] < rsi[h1]) bearDivUntil = i + 15
                    if (macdHist[h2] < macdHist[h1]) bearMDivUntil = i + 15
                }
            }
            if (j >= 0 && pl[j]) {
                l1 = l2; l2 = j
                if (l1 >= 0 && j - l1 <= 40 && s.l[l2] < s.l[l1]) {
                    if (rsi[l2] > rsi[l1]) bullDivUntil = i + 15
                    if (macdHist[l2] > macdHist[l1]) bullMDivUntil = i + 15
                }
            }
            if (h2 >= 0) swingHigh[i] = s.h[h2]
            if (l2 >= 0) swingLow[i] = s.l[l2]
            if (h1 >= 0 && l1 >= 0) {
                val hh = s.h[h2] > s.h[h1]; val hl = s.l[l2] > s.l[l1]
                structure[i] = if (hh && hl) 1 else if (!hh && !hl) -1 else 0
            }
            rsiDiv[i] = (if (i <= bullDivUntil) 1 else 0) - (if (i <= bearDivUntil) 1 else 0)
            macdDiv[i] = (if (i <= bullMDivUntil) 1 else 0) - (if (i <= bearMDivUntil) 1 else 0)

            // failed breakout: in the last 10 bars price traded beyond the swing level, now closes back inside
            if (h2 >= 0 && i >= 10) {
                var broke = false; for (k in i - 9..i) if (s.h[k] > s.h[h2] && k > h2) broke = true
                if (broke && s.c[i] < s.h[h2]) fakeout[i] = -1
            }
            if (l2 >= 0 && i >= 10) {
                var broke = false; for (k in i - 9..i) if (s.l[k] < s.l[l2] && k > l2) broke = true
                if (broke && s.c[i] > s.l[l2]) fakeout[i] = if (fakeout[i] == -1) 0 else 1
            }
            val range = s.h[i] - s.l[i]
            if (range > 0 && range >= 0.8 * atr[i]) {
                val upper = s.h[i] - max(s.o[i], s.c[i]); val lower = min(s.o[i], s.c[i]) - s.l[i]
                rejection[i] = if (upper / range >= 0.6) -1 else if (lower / range >= 0.6) 1 else 0
            }
        }
    }

    /** Close-to-close move over the last 5 bars in ATR units (late-entry / exhaustion filter). */
    val move5 = DoubleArray(n) { if (it < 5 || atr[it].isNaN() || atr[it] == 0.0) 0.0 else (s.c[it] - s.c[it - 5]) / atr[it] }
    /** Signed count of consecutive same-colour candles ending at bar i. */
    val runLen = IntArray(n)
    init { var run = 0; for (i in 0 until n) { val d = if (s.c[i] > s.o[i]) 1 else if (s.c[i] < s.o[i]) -1 else 0; run = if (d == 0) 0 else if (d * run > 0) run + d else d; runLen[i] = run } }
    /** Z-score of the bid-ask spread (NaN without order-book data). */
    val spreadZ = Ta.zscore(s.spreadBps, 10)

    /** Raw tally at bar i over the available indicators. */
    fun tally(i: Int): Tally {
        var b = 0; var sl = 0; var t = 0
        for (k in votes.indices) { if (!avail[k][i]) continue; t++; val v = votes[k][i]; if (v > 0) b++ else if (v < 0) sl++ }
        return Tally(b, sl, t)
    }

    companion object { const val PIVOT_K = 3 }
}

/** Absolute helper used by modules. */
internal fun Double.orZero() = if (isNaN()) 0.0 else this
internal fun clamp(x: Double, lo: Double, hi: Double) = max(lo, min(hi, x))
internal fun absD(x: Double) = abs(x)
