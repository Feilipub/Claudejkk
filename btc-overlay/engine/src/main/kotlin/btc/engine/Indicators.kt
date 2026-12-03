package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * One voting indicator. [votes] returns, for every bar, +1 (buy), -1 (sell) or
 * 0 (no opinion / not yet defined), using only data up to and including that bar.
 */
class Indicator(val name: String, val group: Group, val votes: (Series) -> IntArray)

/** Indicator families. Correlated indicators share a group so they share one weight. */
enum class Group(val label: String) {
    MEDIAS("Médias móveis"), OSCILADORES("Osciladores"), MOMENTUM("Momentum"),
    TENDENCIA("Tendência"), CANAIS("Canais"), VOLUME("Volume"), VELAS("Velas"),
}

/** Short-period (1-minute chart) indicator set. Periods live in [Periods] so they can be tuned. */
object Indicators {

    /** Tuning knobs: every period used by the indicator set, chosen for M1 scalping. */
    data class Periods(
        val smma: Int = 3, val emaFast: Int = 3, val emaSlow: Int = 8, val sma: Int = 5,
        val wmaFast: Int = 5, val wmaSlow: Int = 10, val hma: Int = 9, val dema: Int = 5, val tema: Int = 5,
        val kama: Int = 5, val macdFast: Int = 5, val macdSlow: Int = 13, val macdSignal: Int = 4,
        val rsi: Int = 7, val stochK: Int = 5, val stochD: Int = 3, val stochRsi: Int = 7, val cci: Int = 7,
        val willr: Int = 7, val mom: Int = 4, val roc: Int = 3, val aoFast: Int = 3, val aoSlow: Int = 8,
        val supertrend: Int = 7, val supertrendMult: Double = 2.0, val bb: Int = 10, val keltner: Int = 10,
        val donchian: Int = 10, val tenkan: Int = 5, val kijun: Int = 13, val dmi: Int = 7, val aroon: Int = 7,
        val trix: Int = 5, val uo1: Int = 3, val uo2: Int = 6, val uo3: Int = 12, val mfi: Int = 7, val obvEma: Int = 5,
        val vwap: Int = 30, val cmf: Int = 10, val vortex: Int = 7, val linreg: Int = 10, val elder: Int = 8,
        val psarStep: Double = 0.02, val psarMax: Double = 0.2,
    )

    private fun sign(x: Double): Int = if (x.isNaN() || x == 0.0) 0 else if (x > 0) 1 else -1
    private fun cmp(a: DoubleArray, b: DoubleArray) = IntArray(a.size) { sign(a[it] - b[it]) }
    private fun cmp(a: DoubleArray, level: Double) = IntArray(a.size) { sign(a[it] - level) }
    private fun rising(a: DoubleArray) = IntArray(a.size) { if (it == 0) 0 else sign(a[it] - a[it - 1]) }

    fun all(p: Periods = Periods()): List<Indicator> = listOf(
        Indicator("SMMA(${p.smma})", Group.MEDIAS) { s -> cmp(s.c, Ta.smma(s.c, p.smma)) },
        Indicator("EMA ${p.emaFast}/${p.emaSlow}", Group.MEDIAS) { s -> cmp(Ta.ema(s.c, p.emaFast), Ta.ema(s.c, p.emaSlow)) },
        Indicator("SMA(${p.sma}) incl.", Group.MEDIAS) { s -> rising(Ta.sma(s.c, p.sma)) },
        Indicator("WMA ${p.wmaFast}/${p.wmaSlow}", Group.MEDIAS) { s -> cmp(Ta.wma(s.c, p.wmaFast), Ta.wma(s.c, p.wmaSlow)) },
        Indicator("HMA(${p.hma})", Group.MEDIAS) { s -> rising(Ta.hma(s.c, p.hma)) },
        Indicator("DEMA(${p.dema})", Group.MEDIAS) { s -> rising(Ta.dema(s.c, p.dema)) },
        Indicator("TEMA(${p.tema})", Group.MEDIAS) { s -> rising(Ta.tema(s.c, p.tema)) },
        Indicator("KAMA(${p.kama})", Group.MEDIAS) { s -> rising(Ta.kama(s.c, p.kama)) },
        Indicator("MACD", Group.MOMENTUM) { s ->
            val m = DoubleArray(s.size).also { val f = Ta.ema(s.c, p.macdFast); val sl = Ta.ema(s.c, p.macdSlow); for (i in it.indices) it[i] = f[i] - sl[i] }
            cmp(m, Ta.ema(m, p.macdSignal))
        },
        Indicator("RSI(${p.rsi})", Group.OSCILADORES) { s -> cmp(Ta.rsi(s.c, p.rsi), 50.0) },
        Indicator("Estocastico", Group.OSCILADORES) { s ->
            val hh = Ta.highest(s.h, p.stochK); val ll = Ta.lowest(s.l, p.stochK)
            val k = DoubleArray(s.size) { val r = hh[it] - ll[it]; if (r == 0.0 || r.isNaN()) 50.0 else 100 * (s.c[it] - ll[it]) / r }
            cmp(k, Ta.sma(k, p.stochD))
        },
        Indicator("StochRSI", Group.OSCILADORES) { s ->
            val r = Ta.rsi(s.c, p.stochRsi); val hh = Ta.highest(r, p.stochRsi); val ll = Ta.lowest(r, p.stochRsi)
            val k = Ta.sma(DoubleArray(s.size) { val d = hh[it] - ll[it]; if (d == 0.0 || d.isNaN()) 50.0 else 100 * (r[it] - ll[it]) / d }, 3)
            cmp(k, Ta.sma(k, 3))
        },
        Indicator("CCI(${p.cci})", Group.OSCILADORES) { s ->
            val m = Ta.sma(s.typical, p.cci)
            IntArray(s.size) { i ->
                // CCI's sign equals the sign of (typical - SMA); mean deviation only scales it.
                if (i < p.cci - 1) 0 else sign(s.typical[i] - m[i])
            }
        },
        Indicator("Williams %R", Group.OSCILADORES) { s ->
            val hh = Ta.highest(s.h, p.willr); val ll = Ta.lowest(s.l, p.willr)
            IntArray(s.size) { sign(s.c[it] - (hh[it] + ll[it]) / 2) }
        },
        Indicator("Momentum(${p.mom})", Group.MOMENTUM) { s -> IntArray(s.size) { if (it < p.mom) 0 else sign(s.c[it] - s.c[it - p.mom]) } },
        Indicator("ROC(${p.roc})", Group.MOMENTUM) { s -> IntArray(s.size) { if (it < p.roc) 0 else sign(s.c[it] / s.c[it - p.roc] - 1) } },
        Indicator("Awesome Osc.", Group.MOMENTUM) { s ->
            val ao = DoubleArray(s.size).also { val f = Ta.sma(s.median, p.aoFast); val sl = Ta.sma(s.median, p.aoSlow); for (i in it.indices) it[i] = f[i] - sl[i] }
            rising(ao)
        },
        Indicator("Parabolic SAR", Group.TENDENCIA) { s -> psar(s, p.psarStep, p.psarMax) },
        Indicator("Supertrend", Group.TENDENCIA) { s -> supertrend(s, p.supertrend, p.supertrendMult) },
        Indicator("Bollinger(${p.bb})", Group.CANAIS) { s -> cmp(s.c, Ta.sma(s.c, p.bb)) },
        Indicator("Keltner(${p.keltner})", Group.CANAIS) { s -> cmp(s.c, Ta.ema(s.typical, p.keltner)) },
        Indicator("Donchian(${p.donchian})", Group.CANAIS) { s ->
            val hh = Ta.highest(s.h, p.donchian); val ll = Ta.lowest(s.l, p.donchian)
            IntArray(s.size) { sign(s.c[it] - (hh[it] + ll[it]) / 2) }
        },
        Indicator("Ichimoku T/K", Group.TENDENCIA) { s ->
            val t = DoubleArray(s.size).also { val a = Ta.highest(s.h, p.tenkan); val b = Ta.lowest(s.l, p.tenkan); for (i in it.indices) it[i] = (a[i] + b[i]) / 2 }
            val k = DoubleArray(s.size).also { val a = Ta.highest(s.h, p.kijun); val b = Ta.lowest(s.l, p.kijun); for (i in it.indices) it[i] = (a[i] + b[i]) / 2 }
            cmp(t, k)
        },
        Indicator("DMI +DI/-DI", Group.TENDENCIA) { s ->
            val pdm = DoubleArray(s.size); val ndm = DoubleArray(s.size)
            for (i in 1 until s.size) {
                val up = s.h[i] - s.h[i - 1]; val dn = s.l[i - 1] - s.l[i]
                pdm[i] = if (up > dn && up > 0) up else 0.0; ndm[i] = if (dn > up && dn > 0) dn else 0.0
            }
            cmp(Ta.smma(pdm, p.dmi), Ta.smma(ndm, p.dmi))
        },
        Indicator("Aroon(${p.aroon})", Group.TENDENCIA) { s ->
            IntArray(s.size) { i ->
                if (i < p.aroon) 0 else {
                    var hi = i; var lo = i
                    for (k in i - p.aroon..i) { if (s.h[k] >= s.h[hi]) hi = k; if (s.l[k] <= s.l[lo]) lo = k }
                    sign((hi - lo).toDouble())
                }
            }
        },
        Indicator("TRIX(${p.trix})", Group.MOMENTUM) { s ->
            val e = Ta.ema(Ta.ema(Ta.ema(s.c, p.trix), p.trix), p.trix); rising(e)
        },
        Indicator("Ultimate Osc.", Group.OSCILADORES) { s ->
            val bp = DoubleArray(s.size); val tr = DoubleArray(s.size)
            for (i in 1 until s.size) { val lo = min(s.l[i], s.c[i - 1]); bp[i] = s.c[i] - lo; tr[i] = max(s.h[i], s.c[i - 1]) - lo }
            val a1 = Ta.sma(bp, p.uo1); val t1 = Ta.sma(tr, p.uo1); val a2 = Ta.sma(bp, p.uo2); val t2 = Ta.sma(tr, p.uo2)
            val a3 = Ta.sma(bp, p.uo3); val t3 = Ta.sma(tr, p.uo3)
            val uo = DoubleArray(s.size) { i -> if (t1[i] == 0.0 || t2[i] == 0.0 || t3[i] == 0.0) 50.0 else 100 * (4 * a1[i] / t1[i] + 2 * a2[i] / t2[i] + a3[i] / t3[i]) / 7 }
            cmp(uo, 50.0)
        },
        Indicator("MFI(${p.mfi})", Group.OSCILADORES) { s ->
            IntArray(s.size) { i ->
                if (i < p.mfi) 0 else {
                    var pos = 0.0; var neg = 0.0
                    for (k in i - p.mfi + 1..i) { val f = s.typical[k] * s.v[k]; if (s.typical[k] > s.typical[k - 1]) pos += f else if (s.typical[k] < s.typical[k - 1]) neg += f }
                    sign(pos - neg)
                }
            }
        },
        Indicator("OBV", Group.VOLUME) { s ->
            val obv = DoubleArray(s.size)
            for (i in 1 until s.size) obv[i] = obv[i - 1] + when { s.c[i] > s.c[i - 1] -> s.v[i]; s.c[i] < s.c[i - 1] -> -s.v[i]; else -> 0.0 }
            cmp(obv, Ta.ema(obv, p.obvEma))
        },
        Indicator("VWAP(${p.vwap})", Group.VOLUME) { s ->
            val pv = Ta.sma(DoubleArray(s.size) { s.typical[it] * s.v[it] }, p.vwap); val vv = Ta.sma(s.v, p.vwap)
            IntArray(s.size) { if (vv[it].isNaN() || vv[it] == 0.0) 0 else sign(s.c[it] - pv[it] / vv[it]) }
        },
        Indicator("Heikin-Ashi", Group.VELAS) { s ->
            val out = IntArray(s.size); var hao = s.o[0]; var hac = (s.o[0] + s.h[0] + s.l[0] + s.c[0]) / 4
            for (i in 1 until s.size) {
                hao = (hao + hac) / 2; hac = (s.o[i] + s.h[i] + s.l[i] + s.c[i]) / 4; out[i] = sign(hac - hao)
            }
            out
        },
        Indicator("Chaikin MF", Group.VOLUME) { s ->
            val mfv = DoubleArray(s.size) { val r = s.h[it] - s.l[it]; if (r == 0.0) 0.0 else ((s.c[it] - s.l[it]) - (s.h[it] - s.c[it])) / r * s.v[it] }
            cmp(Ta.sma(mfv, p.cmf), 0.0)
        },
        Indicator("Vortex(${p.vortex})", Group.TENDENCIA) { s ->
            val vp = DoubleArray(s.size); val vm = DoubleArray(s.size)
            for (i in 1 until s.size) { vp[i] = abs(s.h[i] - s.l[i - 1]); vm[i] = abs(s.l[i] - s.h[i - 1]) }
            cmp(Ta.sma(vp, p.vortex), Ta.sma(vm, p.vortex))
        },
        Indicator("Regressao Linear", Group.TENDENCIA) { s -> cmp(Ta.linRegSlope(s.c, p.linreg), 0.0) },
        Indicator("Elder Ray", Group.VELAS) { s ->
            val e = Ta.ema(s.c, p.elder); IntArray(s.size) { sign((s.h[it] - e[it]) + (s.l[it] - e[it])) }
        },
        Indicator("Vela atual", Group.VELAS) { s -> IntArray(s.size) { sign(s.c[it] - s.o[it]) } },
    )

    /** Parabolic SAR direction: +1 when SAR is below price. */
    fun psar(s: Series, step: Double, maxAf: Double): IntArray {
        val out = IntArray(s.size); if (s.size < 2) return out
        var up = s.c[1] >= s.c[0]; var sar = if (up) s.l[0] else s.h[0]
        var ep = if (up) s.h[1] else s.l[1]; var af = step
        for (i in 1 until s.size) {
            sar += af * (ep - sar)
            if (up) {
                sar = min(sar, min(s.l[i - 1], if (i > 1) s.l[i - 2] else s.l[i - 1]))
                if (s.l[i] < sar) { up = false; sar = ep; ep = s.l[i]; af = step }
                else if (s.h[i] > ep) { ep = s.h[i]; af = min(af + step, maxAf) }
            } else {
                sar = max(sar, max(s.h[i - 1], if (i > 1) s.h[i - 2] else s.h[i - 1]))
                if (s.h[i] > sar) { up = true; sar = ep; ep = s.h[i]; af = step }
                else if (s.l[i] < ep) { ep = s.l[i]; af = min(af + step, maxAf) }
            }
            out[i] = if (up) 1 else -1
        }
        return out
    }

    /** Supertrend direction. */
    fun supertrend(s: Series, period: Int, mult: Double): IntArray {
        val atr = Ta.atr(s, period); val out = IntArray(s.size)
        var upper = Double.NaN; var lower = Double.NaN; var dir = 1
        for (i in s.indices()) {
            val mid = s.median[i]; val bu = mid + mult * atr[i]; val bl = mid - mult * atr[i]
            if (i == 0) { upper = bu; lower = bl; continue }
            upper = if (bu < upper || s.c[i - 1] > upper) bu else upper
            lower = if (bl > lower || s.c[i - 1] < lower) bl else lower
            dir = if (dir == -1 && s.c[i] > upper) 1 else if (dir == 1 && s.c[i] < lower) -1 else dir
            out[i] = if (i < period) 0 else dir
        }
        return out
    }

    private fun Series.indices() = 0 until size
}
