package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Primitive technical-analysis series functions. Every function returns an array the
 * same length as its input; positions before the indicator is defined hold NaN.
 */
object Ta {
    private fun nan(n: Int) = DoubleArray(n) { Double.NaN }

    /** Simple moving average. */
    fun sma(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); var sum = 0.0
        for (i in x.indices) {
            sum += x[i]; if (i >= p) sum -= x[i - p]
            if (i >= p - 1) out[i] = sum / p
        }
        return out
    }

    /** Exponential moving average, seeded with the first finite value. */
    fun ema(x: DoubleArray, p: Int): DoubleArray = emaAlpha(x, 2.0 / (p + 1))

    /** Smoothed (Wilder / MT5 SMMA) moving average. */
    fun smma(x: DoubleArray, p: Int): DoubleArray = emaAlpha(x, 1.0 / p)

    private fun emaAlpha(x: DoubleArray, a: Double): DoubleArray {
        val out = nan(x.size); var prev = Double.NaN
        for (i in x.indices) {
            val xi = x[i]
            if (xi.isNaN()) { out[i] = prev; continue }
            prev = if (prev.isNaN()) xi else prev + a * (xi - prev)
            out[i] = prev
        }
        return out
    }

    /** Linearly weighted moving average. */
    fun wma(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); val denom = p * (p + 1) / 2.0
        for (i in p - 1 until x.size) {
            var s = 0.0
            for (k in 0 until p) s += x[i - k] * (p - k)
            out[i] = s / denom
        }
        return out
    }

    /** Hull moving average. */
    fun hma(x: DoubleArray, p: Int): DoubleArray {
        val half = wma(x, max(1, p / 2)); val full = wma(x, p)
        val diff = DoubleArray(x.size) { 2 * half[it] - full[it] }
        return wmaNan(diff, max(1, sqrt(p.toDouble()).toInt()))
    }

    private fun wmaNan(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); val denom = p * (p + 1) / 2.0
        for (i in p - 1 until x.size) {
            var s = 0.0; var bad = false
            for (k in 0 until p) { val v = x[i - k]; if (v.isNaN()) { bad = true; break }; s += v * (p - k) }
            if (!bad) out[i] = s / denom
        }
        return out
    }

    fun dema(x: DoubleArray, p: Int): DoubleArray {
        val e1 = ema(x, p); val e2 = ema(e1, p)
        return DoubleArray(x.size) { 2 * e1[it] - e2[it] }
    }

    fun tema(x: DoubleArray, p: Int): DoubleArray {
        val e1 = ema(x, p); val e2 = ema(e1, p); val e3 = ema(e2, p)
        return DoubleArray(x.size) { 3 * e1[it] - 3 * e2[it] + e3[it] }
    }

    /** Kaufman adaptive moving average. */
    fun kama(x: DoubleArray, p: Int, fast: Int = 2, slow: Int = 30): DoubleArray {
        val out = nan(x.size); if (x.size <= p) return out
        val fa = 2.0 / (fast + 1); val sa = 2.0 / (slow + 1)
        var k = x[p - 1]
        for (i in p until x.size) {
            val change = abs(x[i] - x[i - p])
            var vol = 0.0; for (j in i - p + 1..i) vol += abs(x[j] - x[j - 1])
            val er = if (vol == 0.0) 0.0 else change / vol
            val sc = (er * (fa - sa) + sa).let { it * it }
            k += sc * (x[i] - k); out[i] = k
        }
        return out
    }

    fun highest(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size)
        for (i in p - 1 until x.size) { var m = x[i]; for (k in 1 until p) m = max(m, x[i - k]); out[i] = m }
        return out
    }

    fun lowest(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size)
        for (i in p - 1 until x.size) { var m = x[i]; for (k in 1 until p) m = min(m, x[i - k]); out[i] = m }
        return out
    }

    fun stdev(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); val m = sma(x, p)
        for (i in p - 1 until x.size) {
            var s = 0.0; for (k in 0 until p) { val d = x[i - k] - m[i]; s += d * d }
            out[i] = sqrt(s / p)
        }
        return out
    }

    fun trueRange(s: Series): DoubleArray = DoubleArray(s.size) {
        if (it == 0) s.h[0] - s.l[0]
        else max(s.h[it] - s.l[it], max(abs(s.h[it] - s.c[it - 1]), abs(s.l[it] - s.c[it - 1])))
    }

    fun atr(s: Series, p: Int): DoubleArray = smma(trueRange(s), p)

    /** Wilder RSI. */
    fun rsi(x: DoubleArray, p: Int): DoubleArray {
        val up = DoubleArray(x.size); val dn = DoubleArray(x.size)
        for (i in 1 until x.size) { val d = x[i] - x[i - 1]; up[i] = max(d, 0.0); dn[i] = max(-d, 0.0) }
        val au = smma(up, p); val ad = smma(dn, p)
        return DoubleArray(x.size) {
            if (it == 0) Double.NaN else if (ad[it] == 0.0) 100.0 else 100 - 100 / (1 + au[it] / ad[it])
        }
    }

    /** Linear-regression slope over the last [p] values. */
    fun linRegSlope(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); val mx = (p - 1) / 2.0
        var sxx = 0.0; for (k in 0 until p) sxx += (k - mx) * (k - mx)
        for (i in p - 1 until x.size) {
            var my = 0.0; for (k in 0 until p) my += x[i - p + 1 + k]; my /= p
            var sxy = 0.0; for (k in 0 until p) sxy += (k - mx) * (x[i - p + 1 + k] - my)
            out[i] = sxy / sxx
        }
        return out
    }

    /** Wilder ADX. Returns (adx, +DI, -DI). */
    fun adx(s: Series, p: Int): Triple<DoubleArray, DoubleArray, DoubleArray> {
        val pdm = DoubleArray(s.size); val ndm = DoubleArray(s.size)
        for (i in 1 until s.size) {
            val up = s.h[i] - s.h[i - 1]; val dn = s.l[i - 1] - s.l[i]
            pdm[i] = if (up > dn && up > 0) up else 0.0; ndm[i] = if (dn > up && dn > 0) dn else 0.0
        }
        val tr = smma(trueRange(s), p); val sp = smma(pdm, p); val sn = smma(ndm, p)
        val pdi = DoubleArray(s.size) { if (tr[it] == 0.0) 0.0 else 100 * sp[it] / tr[it] }
        val ndi = DoubleArray(s.size) { if (tr[it] == 0.0) 0.0 else 100 * sn[it] / tr[it] }
        val dx = DoubleArray(s.size) { val t = pdi[it] + ndi[it]; if (t == 0.0) 0.0 else 100 * abs(pdi[it] - ndi[it]) / t }
        val a = smma(dx, p); for (i in 0 until minOf(2 * p, s.size)) a[i] = Double.NaN
        return Triple(a, pdi, ndi)
    }

    /** Rank (0..1) of x[i] among the previous [p] values including itself. NaN until defined. */
    fun percentileRank(x: DoubleArray, p: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        for (i in x.indices) {
            val v = x[i]; if (v.isNaN() || i < 20) continue
            // mid-rank: ties count half, so a flat series ranks 0.5 instead of 1.0
            var below = 0.0; var n = 0
            for (k in maxOf(0, i - p + 1)..i) { val y = x[k]; if (y.isNaN()) continue; n++; if (y < v) below += 1.0 else if (y == v) below += 0.5 }
            out[i] = below / n
        }
        return out
    }

    /**
     * Swing pivots confirmed [k] bars later (no look-ahead): pivotHigh[j] is true when h[j] is the
     * strict maximum of h[j-k..j+k]; it becomes usable only at bar j+k.
     */
    fun pivots(h: DoubleArray, l: DoubleArray, k: Int): Pair<BooleanArray, BooleanArray> {
        val ph = BooleanArray(h.size); val pl = BooleanArray(h.size)
        for (j in k until h.size - k) {
            var isH = true; var isL = true
            for (d in 1..k) {
                if (h[j - d] >= h[j] || h[j + d] > h[j]) isH = false
                if (l[j - d] <= l[j] || l[j + d] < l[j]) isL = false
            }
            ph[j] = isH; pl[j] = isL
        }
        return ph to pl
    }

    /** Rolling z-score of x over [p] bars (NaN until the window is full of data; 0 when the window is flat). */
    fun zscore(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size)
        for (i in p - 1 until x.size) {
            var s = 0.0; var bad = false
            for (k in 0 until p) { val v = x[i - k]; if (v.isNaN()) { bad = true; break }; s += v }
            if (bad) continue
            val m = s / p; var q = 0.0
            for (k in 0 until p) { val d = x[i - k] - m; q += d * d }
            val sd = sqrt(q / p); out[i] = if (sd > 0) (x[i] - m) / sd else 0.0
        }
        return out
    }

    /** Rolling sum that yields NaN while any input in the window is NaN. */
    fun sum(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size)
        for (i in p - 1 until x.size) {
            var s = 0.0; var bad = false
            for (k in 0 until p) { val v = x[i - k]; if (v.isNaN()) { bad = true; break }; s += v }
            if (!bad) out[i] = s
        }
        return out
    }

    /** SMA that tolerates leading NaNs (NaN until a full window of finite values). */
    fun mean(x: DoubleArray, p: Int): DoubleArray = sum(x, p).also { for (i in it.indices) it[i] /= p }

    fun median(x: DoubleArray, p: Int): DoubleArray {
        val out = nan(x.size); val buf = DoubleArray(p)
        for (i in p - 1 until x.size) { for (k in 0 until p) buf[k] = x[i - k]; buf.sort(); out[i] = if (p % 2 == 1) buf[p / 2] else (buf[p / 2 - 1] + buf[p / 2]) / 2 }
        return out
    }

    /** Value of x [n] bars ago (NaN before). */
    fun lag(x: DoubleArray, n: Int) = DoubleArray(x.size) { if (it < n) Double.NaN else x[it - n] }
}
