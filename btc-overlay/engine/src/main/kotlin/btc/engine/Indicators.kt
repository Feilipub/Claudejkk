package btc.engine

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The ten indicator families shown on the 86-indicator panel. */
enum class Group(val label: String) {
    TENDENCIA("Tendência"), MOMENTUM("Momentum"), VOLATILIDADE("Volatilidade"), VOLUME("Volume"),
    LIVRO("Livro de ofertas"), FLUXO("Fluxo de negócios"), CANDLES("Candles"), ESTRUTURA("Estrutura de preço"),
    REVERSAO("Reversão à média"), DERIVATIVOS("Derivativos"),
}

/** Independent data families: agreement inside one family is weaker evidence than agreement across families. */
enum class Source(val label: String) { PRECO("Preço"), VOLUME("Volume"), FLUXO("Fluxo"), LIVRO("Livro"), DERIVATIVOS("Derivativos") }

/** Result of one indicator over a series: its value and its vote (+1 buy, -1 sell, 0 neutral) per bar. */
class Calc(val value: DoubleArray, val vote: IntArray)

/**
 * One voting indicator. An indicator is *unavailable* at a bar when its value is NaN there
 * (warm-up, or the real data source did not deliver); unavailable indicators never vote.
 * [isNew] marks the 50 indicators added in 3.0.
 */
class Indicator(
    val name: String, val group: Group, val source: Source, val isNew: Boolean,
    val calc: (Series) -> Calc,
) {
    fun votes(s: Series): IntArray = calc(s).vote
    /** Fed only by live order-book / futures streams: no public 1-minute history exists, so never backtested. */
    val liveOnly: Boolean get() = source == Source.LIVRO || (source == Source.DERIVATIVOS && !name.startsWith("Basis"))
}

/** The 86 M1 indicators: the original 36 (unchanged votes) plus 50 short-period additions. */
object Indicators {

    /** Periods of the original 36 indicators. */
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

    // ---- vote builders ----
    private fun sign(x: Double): Int = if (x.isNaN() || x == 0.0) 0 else if (x > 0) 1 else -1
    private fun arr(n: Int, f: (Int) -> Double) = DoubleArray(n, f)
    /** vote = sign(value). */
    private fun dir(v: DoubleArray) = Calc(v, IntArray(v.size) { sign(v[it]) })
    private fun cmp(a: DoubleArray, b: DoubleArray) = dir(arr(a.size) { a[it] - b[it] })
    /** value shown as-is, vote = sign(value - level). */
    private fun lvl(a: DoubleArray, level: Double) = Calc(a, IntArray(a.size) { sign(a[it] - level) })
    /** value = a, vote = sign of its one-bar change. */
    private fun rising(a: DoubleArray) = Calc(arr(a.size) { if (it == 0) Double.NaN else a[it] - a[it - 1] }, IntArray(a.size) { if (it == 0) 0 else sign(a[it] - a[it - 1]) })
    private fun ofVotes(v: IntArray) = Calc(arr(v.size) { v[it].toDouble() }, v)
    /** +1 above +t, -1 below -t, neutral in between. */
    private fun band(v: DoubleArray, t: Double) = Calc(v, IntArray(v.size) { if (v[it] > t) 1 else if (v[it] < -t) -1 else 0 })
    /** Mean-reversion vote: sell when stretched above +t, buy when stretched below -t. */
    private fun revert(v: DoubleArray, t: Double) = Calc(v, IntArray(v.size) { if (v[it] > t) -1 else if (v[it] < -t) 1 else 0 })
    /** Condition indicators: when [on] holds they vote the sign of [d], otherwise neutral. */
    private inline fun gate(v: DoubleArray, d: DoubleArray, on: (Int) -> Boolean) =
        Calc(v, IntArray(v.size) { if (!v[it].isNaN() && on(it)) sign(d[it]) else 0 })

    private fun diff(x: DoubleArray) = arr(x.size) { if (it == 0) Double.NaN else x[it] - x[it - 1] }
    private fun move(s: Series, n: Int) = arr(s.size) { if (it < n) Double.NaN else s.c[it] - s.c[it - n] }
    private fun body(s: Series) = arr(s.size) { s.c[it] - s.o[it] }
    private fun range(s: Series) = arr(s.size) { s.h[it] - s.l[it] }
    private fun sd(x: DoubleArray, p: Int): DoubleArray {
        val m = Ta.mean(x, p)
        return arr(x.size) { i -> if (m[i].isNaN()) Double.NaN else { var q = 0.0; for (k in 0 until p) { val d = x[i - k] - m[i]; q += d * d }; sqrt(q / p) } }
    }
    private fun logRet(s: Series) = arr(s.size) { if (it == 0) Double.NaN else ln(s.c[it] / s.c[it - 1]) }

    fun all(p: Periods = Periods()): List<Indicator> = original(p) + added()

    /** The original 36 (votes identical to 1.0/2.0), mapped onto the ten groups. */
    fun original(p: Periods = Periods()): List<Indicator> {
        fun i(name: String, g: Group, src: Source = Source.PRECO, f: (Series) -> Calc) = Indicator(name, g, src, false, f)
        return listOf(
            i("SMMA(${p.smma})", Group.TENDENCIA) { s -> cmp(s.c, Ta.smma(s.c, p.smma)) },
            i("EMA ${p.emaFast}/${p.emaSlow}", Group.TENDENCIA) { s -> cmp(Ta.ema(s.c, p.emaFast), Ta.ema(s.c, p.emaSlow)) },
            i("SMA(${p.sma}) incl.", Group.TENDENCIA) { s -> rising(Ta.sma(s.c, p.sma)) },
            i("WMA ${p.wmaFast}/${p.wmaSlow}", Group.TENDENCIA) { s -> cmp(Ta.wma(s.c, p.wmaFast), Ta.wma(s.c, p.wmaSlow)) },
            i("HMA(${p.hma})", Group.TENDENCIA) { s -> rising(Ta.hma(s.c, p.hma)) },
            i("DEMA(${p.dema})", Group.TENDENCIA) { s -> rising(Ta.dema(s.c, p.dema)) },
            i("TEMA(${p.tema})", Group.TENDENCIA) { s -> rising(Ta.tema(s.c, p.tema)) },
            i("KAMA(${p.kama})", Group.TENDENCIA) { s -> rising(Ta.kama(s.c, p.kama)) },
            i("MACD", Group.MOMENTUM) { s ->
                val f = Ta.ema(s.c, p.macdFast); val sl = Ta.ema(s.c, p.macdSlow); val m = arr(s.size) { f[it] - sl[it] }
                cmp(m, Ta.ema(m, p.macdSignal))
            },
            i("RSI(${p.rsi})", Group.MOMENTUM) { s -> lvl(Ta.rsi(s.c, p.rsi), 50.0) },
            i("Estocastico", Group.MOMENTUM) { s ->
                val hh = Ta.highest(s.h, p.stochK); val ll = Ta.lowest(s.l, p.stochK)
                val k = arr(s.size) { val r = hh[it] - ll[it]; if (r == 0.0 || r.isNaN()) 50.0 else 100 * (s.c[it] - ll[it]) / r }
                cmp(k, Ta.sma(k, p.stochD))
            },
            i("StochRSI", Group.MOMENTUM) { s ->
                val r = Ta.rsi(s.c, p.stochRsi); val hh = Ta.highest(r, p.stochRsi); val ll = Ta.lowest(r, p.stochRsi)
                // 3.0 fix: NaN-safe averages. The plain SMA carried the warm-up NaN of the RSI forever, so this indicator never voted in 1.0/2.0.
                val k = Ta.mean(arr(s.size) { val d = hh[it] - ll[it]; if (r[it].isNaN() || d.isNaN()) Double.NaN else if (d == 0.0) 50.0 else 100 * (r[it] - ll[it]) / d }, 3)
                cmp(k, Ta.mean(k, 3))
            },
            // CCI's sign equals the sign of (typical - SMA); mean deviation only scales it.
            i("CCI(${p.cci})", Group.MOMENTUM) { s -> cmp(s.typical, Ta.sma(s.typical, p.cci)) },
            i("Williams %R", Group.MOMENTUM) { s ->
                val hh = Ta.highest(s.h, p.willr); val ll = Ta.lowest(s.l, p.willr); dir(arr(s.size) { s.c[it] - (hh[it] + ll[it]) / 2 })
            },
            i("Momentum(${p.mom})", Group.MOMENTUM) { s -> dir(move(s, p.mom)) },
            i("ROC(${p.roc})", Group.MOMENTUM) { s -> dir(arr(s.size) { if (it < p.roc) Double.NaN else s.c[it] / s.c[it - p.roc] - 1 }) },
            i("Awesome Osc.", Group.MOMENTUM) { s ->
                val f = Ta.sma(s.median, p.aoFast); val sl = Ta.sma(s.median, p.aoSlow); rising(arr(s.size) { f[it] - sl[it] })
            },
            i("Parabolic SAR", Group.TENDENCIA) { s -> ofVotes(psar(s, p.psarStep, p.psarMax)) },
            i("Supertrend", Group.TENDENCIA) { s -> ofVotes(supertrend(s, p.supertrend, p.supertrendMult)) },
            i("Bollinger(${p.bb})", Group.ESTRUTURA) { s -> cmp(s.c, Ta.sma(s.c, p.bb)) },
            i("Keltner(${p.keltner})", Group.ESTRUTURA) { s -> cmp(s.c, Ta.ema(s.typical, p.keltner)) },
            i("Donchian(${p.donchian})", Group.ESTRUTURA) { s ->
                val hh = Ta.highest(s.h, p.donchian); val ll = Ta.lowest(s.l, p.donchian); dir(arr(s.size) { s.c[it] - (hh[it] + ll[it]) / 2 })
            },
            i("Ichimoku T/K", Group.TENDENCIA) { s ->
                val a = Ta.highest(s.h, p.tenkan); val b = Ta.lowest(s.l, p.tenkan); val c = Ta.highest(s.h, p.kijun); val d = Ta.lowest(s.l, p.kijun)
                cmp(arr(s.size) { (a[it] + b[it]) / 2 }, arr(s.size) { (c[it] + d[it]) / 2 })
            },
            i("DMI +DI/-DI", Group.TENDENCIA) { s ->
                val pdm = DoubleArray(s.size); val ndm = DoubleArray(s.size)
                for (k in 1 until s.size) {
                    val up = s.h[k] - s.h[k - 1]; val dn = s.l[k - 1] - s.l[k]
                    pdm[k] = if (up > dn && up > 0) up else 0.0; ndm[k] = if (dn > up && dn > 0) dn else 0.0
                }
                cmp(Ta.smma(pdm, p.dmi), Ta.smma(ndm, p.dmi))
            },
            i("Aroon(${p.aroon})", Group.TENDENCIA) { s ->
                dir(arr(s.size) { k ->
                    if (k < p.aroon) Double.NaN else {
                        var hi = k; var lo = k
                        for (j in k - p.aroon..k) { if (s.h[j] >= s.h[hi]) hi = j; if (s.l[j] <= s.l[lo]) lo = j }
                        (hi - lo).toDouble()
                    }
                })
            },
            i("TRIX(${p.trix})", Group.MOMENTUM) { s -> rising(Ta.ema(Ta.ema(Ta.ema(s.c, p.trix), p.trix), p.trix)) },
            i("Ultimate Osc.", Group.MOMENTUM) { s ->
                val bp = DoubleArray(s.size); val tr = DoubleArray(s.size)
                for (k in 1 until s.size) { val lo = min(s.l[k], s.c[k - 1]); bp[k] = s.c[k] - lo; tr[k] = max(s.h[k], s.c[k - 1]) - lo }
                val a1 = Ta.sma(bp, p.uo1); val t1 = Ta.sma(tr, p.uo1); val a2 = Ta.sma(bp, p.uo2); val t2 = Ta.sma(tr, p.uo2)
                val a3 = Ta.sma(bp, p.uo3); val t3 = Ta.sma(tr, p.uo3)
                lvl(arr(s.size) { k -> if (t1[k] == 0.0 || t2[k] == 0.0 || t3[k] == 0.0) 50.0 else 100 * (4 * a1[k] / t1[k] + 2 * a2[k] / t2[k] + a3[k] / t3[k]) / 7 }, 50.0)
            },
            i("MFI(${p.mfi})", Group.MOMENTUM, Source.VOLUME) { s ->
                dir(arr(s.size) { k ->
                    if (k < p.mfi) Double.NaN else {
                        var pos = 0.0; var neg = 0.0
                        for (j in k - p.mfi + 1..k) { val f = s.typical[j] * s.v[j]; if (s.typical[j] > s.typical[j - 1]) pos += f else if (s.typical[j] < s.typical[j - 1]) neg += f }
                        pos - neg
                    }
                })
            },
            i("OBV", Group.VOLUME, Source.VOLUME) { s ->
                val obv = DoubleArray(s.size)
                for (k in 1 until s.size) obv[k] = obv[k - 1] + when { s.c[k] > s.c[k - 1] -> s.v[k]; s.c[k] < s.c[k - 1] -> -s.v[k]; else -> 0.0 }
                cmp(obv, Ta.ema(obv, p.obvEma))
            },
            i("VWAP(${p.vwap})", Group.VOLUME, Source.VOLUME) { s ->
                val pv = Ta.sma(arr(s.size) { s.typical[it] * s.v[it] }, p.vwap); val vv = Ta.sma(s.v, p.vwap)
                dir(arr(s.size) { if (vv[it].isNaN() || vv[it] == 0.0) Double.NaN else s.c[it] - pv[it] / vv[it] })
            },
            i("Heikin-Ashi", Group.CANDLES) { s ->
                val out = arr(s.size) { Double.NaN }; var hao = s.o[0]; var hac = (s.o[0] + s.h[0] + s.l[0] + s.c[0]) / 4
                for (k in 1 until s.size) { hao = (hao + hac) / 2; hac = (s.o[k] + s.h[k] + s.l[k] + s.c[k]) / 4; out[k] = hac - hao }
                dir(out)
            },
            i("Chaikin MF", Group.VOLUME, Source.VOLUME) { s ->
                lvl(Ta.sma(arr(s.size) { val r = s.h[it] - s.l[it]; if (r == 0.0) 0.0 else ((s.c[it] - s.l[it]) - (s.h[it] - s.c[it])) / r * s.v[it] }, p.cmf), 0.0)
            },
            i("Vortex(${p.vortex})", Group.TENDENCIA) { s ->
                val vp = DoubleArray(s.size); val vm = DoubleArray(s.size)
                for (k in 1 until s.size) { vp[k] = abs(s.h[k] - s.l[k - 1]); vm[k] = abs(s.l[k] - s.h[k - 1]) }
                cmp(Ta.sma(vp, p.vortex), Ta.sma(vm, p.vortex))
            },
            i("Regressao Linear", Group.TENDENCIA) { s -> lvl(Ta.linRegSlope(s.c, p.linreg), 0.0) },
            i("Elder Ray", Group.CANDLES) { s -> val e = Ta.ema(s.c, p.elder); dir(arr(s.size) { (s.h[it] - e[it]) + (s.l[it] - e[it]) }) },
            i("Vela atual", Group.CANDLES) { s -> dir(body(s)) },
        )
    }

    /** The 50 indicators added in 3.0, in the order of the specification (groups 1-10). */
    fun added(): List<Indicator> {
        fun i(name: String, g: Group, src: Source = Source.PRECO, f: (Series) -> Calc) = Indicator(name, g, src, true, f)
        return listOf(
            // ---- 1. Momentum avançado ----
            i("CMO(5)", Group.MOMENTUM) { s ->
                val d = diff(s.c); val up = Ta.sum(arr(s.size) { if (d[it].isNaN()) Double.NaN else max(d[it], 0.0) }, 5)
                val dn = Ta.sum(arr(s.size) { if (d[it].isNaN()) Double.NaN else max(-d[it], 0.0) }, 5)
                band(arr(s.size) { val t = up[it] + dn[it]; if (t.isNaN()) Double.NaN else if (t == 0.0) 0.0 else 100 * (up[it] - dn[it]) / t }, 20.0)
            },
            i("Fisher(5)", Group.MOMENTUM) { s ->
                val hh = Ta.highest(s.median, 5); val ll = Ta.lowest(s.median, 5); val out = arr(s.size) { Double.NaN }
                var x = 0.0; var fish = 0.0
                for (k in 0 until s.size) {
                    if (hh[k].isNaN()) continue
                    val raw = if (hh[k] == ll[k]) 0.0 else 2 * ((s.median[k] - ll[k]) / (hh[k] - ll[k]) - 0.5)
                    x = clamp(0.33 * raw + 0.67 * x, -0.999, 0.999); fish = 0.5 * ln((1 + x) / (1 - x)) + 0.5 * fish; out[k] = fish
                }
                Calc(out, IntArray(s.size) { if (it == 0 || out[it - 1].isNaN()) 0 else sign(out[it] - out[it - 1]) })
            },
            i("SMI(5,3,3)", Group.MOMENTUM) { s ->
                val hh = Ta.highest(s.h, 5); val ll = Ta.lowest(s.l, 5)
                val ds = Ta.ema(Ta.ema(arr(s.size) { s.c[it] - (hh[it] + ll[it]) / 2 }, 3), 3); val rs = Ta.ema(Ta.ema(arr(s.size) { hh[it] - ll[it] }, 3), 3)
                val smi = arr(s.size) { if (rs[it].isNaN() || rs[it] == 0.0) Double.NaN else 200 * ds[it] / rs[it] }; val sig = Ta.ema(smi, 3)
                Calc(smi, IntArray(s.size) { sign(smi[it] - sig[it]) })
            },
            i("TSI(5,8)", Group.MOMENTUM) { s ->
                val m = diff(s.c); val a = Ta.ema(Ta.ema(m, 8), 5); val b = Ta.ema(Ta.ema(arr(s.size) { abs(m[it]) }, 8), 5)
                band(arr(s.size) { if (b[it].isNaN() || b[it] == 0.0) Double.NaN else 100 * a[it] / b[it] }, 10.0)
            },
            i("PPO(3,8,3)", Group.MOMENTUM) { s ->
                val f = Ta.ema(s.c, 3); val sl = Ta.ema(s.c, 8); val ppo = arr(s.size) { 100 * (f[it] - sl[it]) / sl[it] }; val sig = Ta.ema(ppo, 3)
                Calc(ppo, IntArray(s.size) { sign(ppo[it] - sig[it]) })
            },
            // ---- 2. Inteligência de tendência ----
            i("VHF(10)", Group.TENDENCIA) { s ->
                val hh = Ta.highest(s.c, 10); val ll = Ta.lowest(s.c, 10); val den = Ta.sum(arr(s.size) { if (it == 0) Double.NaN else abs(s.c[it] - s.c[it - 1]) }, 10)
                val v = arr(s.size) { if (den[it].isNaN()) Double.NaN else if (den[it] == 0.0) 0.0 else (hh[it] - ll[it]) / den[it] }
                gate(v, move(s, 10)) { v[it] > 0.35 }
            },
            i("Choppiness(10)", Group.TENDENCIA) { s ->
                val tr = Ta.sum(Ta.trueRange(s), 10); val hh = Ta.highest(s.h, 10); val ll = Ta.lowest(s.l, 10)
                val v = arr(s.size) { val r = hh[it] - ll[it]; if (tr[it].isNaN() || r.isNaN() || r <= 0.0) Double.NaN else 100 * log10(tr[it] / r) }
                gate(v, move(s, 5)) { v[it] < 50.0 }
            },
            i("Qstick(5)", Group.TENDENCIA) { s -> dir(Ta.mean(body(s), 5)) },
            i("Inclinação MM 3/5", Group.TENDENCIA) { s ->
                val a = Ta.ema(s.c, 3); val b = Ta.ema(s.c, 5); val atr = Ta.atr(s, 5)
                band(arr(s.size) { if (it == 0 || atr[it] == 0.0) Double.NaN else ((a[it] - a[it - 1]) + (b[it] - b[it - 1])) / 2 / atr[it] }, 0.1)
            },
            i("Eficiência Fractal(5)", Group.TENDENCIA) { s ->
                val den = Ta.sum(arr(s.size) { if (it == 0) Double.NaN else abs(s.c[it] - s.c[it - 1]) }, 5); val mv = move(s, 5)
                band(arr(s.size) { if (den[it].isNaN()) Double.NaN else if (den[it] == 0.0) 0.0 else mv[it] / den[it] }, 0.5)
            },
            // ---- 3. Volatilidade ultracurta (votam a direção do movimento quando a condição favorece) ----
            i("ATR(5)", Group.VOLATILIDADE) { s ->
                val atr = Ta.atr(s, 5); val avg = Ta.mean(atr, 10); val v = arr(s.size) { if (avg[it].isNaN()) Double.NaN else atr[it] }
                gate(v, move(s, 3)) { atr[it] > avg[it] }
            },
            i("NATR(5)", Group.VOLATILIDADE) { s ->
                val atr = Ta.atr(s, 5); val n = arr(s.size) { if (it < 5) Double.NaN else 100 * atr[it] / s.c[it] }
                gate(n, move(s, 2)) { it >= 7 && n[it] > 1.05 * n[it - 2] }
            },
            i("Vol. Histórica(10)", Group.VOLATILIDADE) { s ->
                val hv = sd(logRet(s), 10); val avg = Ta.mean(hv, 10); val v = arr(s.size) { if (avg[it].isNaN()) Double.NaN else 100 * hv[it] }
                gate(v, move(s, 5)) { hv[it] > 1.2 * avg[it] }
            },
            i("Parkinson(10)", Group.VOLATILIDADE) { s ->
                val pk = Ta.mean(arr(s.size) { val x = ln(s.h[it] / s.l[it]); x * x }, 10); val hv = sd(logRet(s), 10)
                val v = arr(s.size) { if (pk[it].isNaN() || hv[it].isNaN()) Double.NaN else 100 * sqrt(pk[it] / (4 * ln(2.0))) }
                // range-based vol below close-to-close vol = bars closing near their extremes (directional)
                gate(v, move(s, 3)) { v[it] < 100 * hv[it] }
            },
            i("Garman-Klass(10)", Group.VOLATILIDADE) { s ->
                val term = arr(s.size) { val a = ln(s.h[it] / s.l[it]); val b = ln(s.c[it] / s.o[it]); max(0.0, 0.5 * a * a - (2 * ln(2.0) - 1) * b * b) }
                val gk = Ta.mean(term, 10); val v = arr(s.size) { if (gk[it].isNaN()) Double.NaN else 100 * sqrt(gk[it]) }
                // abnormal bar: its own variance more than 4x the previous 10-bar average
                gate(v, body(s)) { it > 10 && gk[it - 1] > 0 && term[it] > 4 * gk[it - 1] }
            },
            // ---- 4. Volume inteligente ----
            i("Volume Relativo(5)", Group.VOLUME, Source.VOLUME) { s ->
                val avg = Ta.mean(s.v, 5); val v = arr(s.size) { if (it < 5 || avg[it - 1] == 0.0) Double.NaN else s.v[it] / avg[it - 1] }
                gate(v, body(s)) { v[it] > 1.5 }
            },
            i("Volume ROC(3)", Group.VOLUME, Source.VOLUME) { s ->
                val v = arr(s.size) { if (it < 3 || s.v[it - 3] == 0.0) Double.NaN else s.v[it] / s.v[it - 3] - 1 }
                gate(v, move(s, 3)) { v[it] > 0.5 }
            },
            i("Volume Z-Score(10)", Group.VOLUME, Source.VOLUME) { s -> val z = Ta.zscore(s.v, 10); gate(z, body(s)) { z[it] > 1.5 } },
            i("Delta de Volume", Group.VOLUME, Source.FLUXO) { s -> band(arr(s.size) { if (s.v[it] == 0.0) Double.NaN else s.delta[it] / s.v[it] }, 0.1) },
            i("Inclinação CVD(5)", Group.VOLUME, Source.FLUXO) { s ->
                val cvd = DoubleArray(s.size); var acc = 0.0
                for (k in 0 until s.size) { if (!s.delta[k].isNaN()) acc += s.delta[k]; cvd[k] = acc }
                val sl = Ta.linRegSlope(cvd, 5); val avg = Ta.mean(s.v, 5)
                band(arr(s.size) { if (it < 5 || s.delta[it - 4].isNaN() || s.delta[it].isNaN() || avg[it].isNaN() || avg[it] == 0.0) Double.NaN else sl[it] / avg[it] }, 0.05)
            },
            // ---- 5. Order book intelligence (dados reais do livro; indisponível sem eles) ----
            i("Desequilíbrio L1", Group.LIVRO, Source.LIVRO) { s -> band(s.bookL1, 0.2) },
            i("Desequilíbrio 5 níveis", Group.LIVRO, Source.LIVRO) { s -> band(s.bookDepth, 0.15) },
            i("Microprice", Group.LIVRO, Source.LIVRO) { s -> band(s.microDev, 0.1) },
            i("OFI", Group.LIVRO, Source.LIVRO) { s -> band(s.ofi, 0.2) },
            i("Spread Z-Score(10)", Group.LIVRO, Source.LIVRO) { s ->
                // tight book supports the bar's direction; a stressed (wide) book gives no vote
                val z = Ta.zscore(s.spreadBps, 10); gate(z, body(s)) { z[it] < -0.5 }
            },
            // ---- 6. Trade flow intelligence ----
            i("Intensidade de Negócios", Group.FLUXO, Source.FLUXO) { s ->
                val avg = Ta.mean(s.trades, 10); val v = arr(s.size) { if (it < 10 || avg[it - 1].isNaN() || avg[it - 1] == 0.0) Double.NaN else s.trades[it] / avg[it - 1] }
                gate(v, body(s)) { v[it] > 1.5 }
            },
            i("Desvio Tam. Médio", Group.FLUXO, Source.FLUXO) { s ->
                val z = Ta.zscore(arr(s.size) { if (s.trades[it].isNaN() || s.trades[it] == 0.0) Double.NaN else s.v[it] / s.trades[it] }, 10)
                gate(z, s.delta) { z[it] > 1.5 }
            },
            i("Taker Buy Ratio", Group.FLUXO, Source.FLUXO) { s ->
                val r = Ta.ema(arr(s.size) { if (s.v[it] == 0.0) Double.NaN else s.takerBuy[it] / s.v[it] }, 3)
                val v = arr(s.size) { if (s.takerBuy[it].isNaN()) Double.NaN else r[it] }
                Calc(v, IntArray(s.size) { if (v[it] > 0.55) 1 else if (v[it] < 0.45) -1 else 0 })
            },
            i("Pressão Taker Venda", Group.FLUXO, Source.FLUXO) { s ->
                val sell = Ta.sum(arr(s.size) { s.v[it] - s.takerBuy[it] }, 3); val buy = Ta.sum(s.takerBuy, 3)
                val v = arr(s.size) { if (buy[it].isNaN() || buy[it] == 0.0) Double.NaN else sell[it] / buy[it] }
                Calc(v, IntArray(s.size) { if (v[it] > 1.25) -1 else if (v[it] < 0.8) 1 else 0 })
            },
            i("Lambda de Kyle(10)", Group.FLUXO, Source.FLUXO) { s ->
                // price impact: slope of the 1-bar price change on net taker volume over 10 bars
                val dp = diff(s.c)
                val lam = arr(s.size) { k ->
                    if (k < 10 || s.delta[k - 9].isNaN() || s.delta[k].isNaN()) Double.NaN else {
                        var mx = 0.0; var my = 0.0; for (j in k - 9..k) { mx += s.delta[j]; my += dp[j] }; mx /= 10; my /= 10
                        var sxy = 0.0; var sxx = 0.0; for (j in k - 9..k) { sxy += (s.delta[j] - mx) * (dp[j] - my); sxx += (s.delta[j] - mx) * (s.delta[j] - mx) }
                        if (sxx == 0.0) 0.0 else sxy / sxx
                    }
                }
                Calc(lam, IntArray(s.size) { if (lam[it].isNaN() || s.v[it] == 0.0 || abs(s.delta[it]) / s.v[it] < 0.1) 0 else sign(lam[it] * s.delta[it]) })
            },
            // ---- 7. Análise avançada de candles ----
            i("Corpo/Range", Group.CANDLES) { s ->
                val v = arr(s.size) { val r = s.h[it] - s.l[it]; if (r == 0.0) 0.0 else abs(s.c[it] - s.o[it]) / r }
                gate(v, body(s)) { v[it] > 0.6 }
            },
            i("Desequilíbrio de Pavios", Group.CANDLES) { s ->
                band(arr(s.size) { val r = s.h[it] - s.l[it]; if (r == 0.0) 0.0 else ((min(s.o[it], s.c[it]) - s.l[it]) - (s.h[it] - max(s.o[it], s.c[it]))) / r }, 0.25)
            },
            i("CLV(3)", Group.CANDLES) { s ->
                band(Ta.mean(arr(s.size) { val r = s.h[it] - s.l[it]; if (r == 0.0) 0.0 else ((s.c[it] - s.l[it]) - (s.h[it] - s.c[it])) / r }, 3), 0.3)
            },
            i("Expansão de Range(5)", Group.CANDLES) { s ->
                val rg = range(s); val avg = Ta.mean(rg, 5); val v = arr(s.size) { if (it < 5 || avg[it - 1] == 0.0) Double.NaN else rg[it] / avg[it - 1] }
                gate(v, body(s)) { v[it] > 1.5 }
            },
            i("Pressão Consecutiva", Group.CANDLES) { s ->
                val n = DoubleArray(s.size); var run = 0
                for (k in 0 until s.size) { val d = sign(s.c[k] - s.o[k]); run = if (d == 0) 0 else if (d * run > 0) run + d else d; n[k] = run.toDouble() }
                // 2-4 candles in a row = pressure; 5 or more = exhaustion risk, no vote
                Calc(n, IntArray(s.size) { val a = abs(n[it]); if (a in 2.0..4.0) sign(n[it]) else 0 })
            },
            // ---- 8. Estrutura de preço ----
            i("Swing Failure", Group.ESTRUTURA) { s ->
                val hh = Ta.lag(Ta.highest(s.h, 10), 1); val ll = Ta.lag(Ta.lowest(s.l, 10), 1)
                val raw = IntArray(s.size) { if (hh[it].isNaN()) 0 else if (s.h[it] > hh[it] && s.c[it] < hh[it]) -1 else if (s.l[it] < ll[it] && s.c[it] > ll[it]) 1 else 0 }
                val vote = IntArray(s.size) { if (raw[it] != 0 || it == 0) raw[it] else raw[it - 1] }
                Calc(arr(s.size) { if (hh[it].isNaN()) Double.NaN else vote[it].toDouble() }, vote)
            },
            i("Proximidade de Pivô", Group.ESTRUTURA) { s ->
                val atr = Ta.atr(s, 5); val (ph, pl) = Ta.pivots(s.h, s.l, 2); val v = arr(s.size) { Double.NaN }; val vote = IntArray(s.size)
                var sh = Double.NaN; var sl = Double.NaN
                for (k in 0 until s.size) {
                    val j = k - 2; if (j >= 0 && ph[j]) sh = s.h[j]; if (j >= 0 && pl[j]) sl = s.l[j]
                    if (sh.isNaN() || sl.isNaN() || atr[k] == 0.0) continue
                    val up = (sh - s.c[k]) / atr[k]; val dn = (s.c[k] - sl) / atr[k]
                    v[k] = min(abs(up), abs(dn)); val nearRes = up in 0.0..0.3; val nearSup = dn in 0.0..0.3
                    vote[k] = if (nearRes && !nearSup) -1 else if (nearSup && !nearRes) 1 else 0
                }
                Calc(v, vote)
            },
            i("Qualidade de Rompimento", Group.ESTRUTURA, Source.VOLUME) { s ->
                val hh = Ta.lag(Ta.highest(s.h, 10), 1); val ll = Ta.lag(Ta.lowest(s.l, 10), 1); val atr = Ta.atr(s, 5); val avg = Ta.mean(s.v, 5)
                val v = arr(s.size) { if (hh[it].isNaN() || atr[it] == 0.0) Double.NaN else if (s.c[it] > hh[it]) (s.c[it] - hh[it]) / atr[it] else if (s.c[it] < ll[it]) (s.c[it] - ll[it]) / atr[it] else 0.0 }
                Calc(v, IntArray(s.size) {
                    val r = s.h[it] - s.l[it]
                    if (v[it].isNaN() || v[it] == 0.0 || r == 0.0 || it < 5) 0
                    else if (abs(s.c[it] - s.o[it]) / r > 0.5 && s.v[it] > 1.2 * avg[it - 1]) sign(v[it]) else 0
                })
            },
            i("Candle de Deslocamento", Group.ESTRUTURA) { s ->
                val atr = Ta.atr(s, 5); val v = arr(s.size) { if (it < 5 || atr[it - 1] == 0.0) Double.NaN else abs(s.c[it] - s.o[it]) / atr[it - 1] }
                val raw = IntArray(s.size) { val r = s.h[it] - s.l[it]; if (!v[it].isNaN() && v[it] >= 1.5 && r > 0 && abs(s.c[it] - s.o[it]) / r >= 0.7) sign(s.c[it] - s.o[it]) else 0 }
                Calc(v, IntArray(s.size) { if (raw[it] != 0 || it == 0) raw[it] else raw[it - 1] })
            },
            i("Rompimento Falho", Group.ESTRUTURA) { s ->
                val hh = Ta.lag(Ta.highest(s.h, 10), 1); val ll = Ta.lag(Ta.lowest(s.l, 10), 1); val vote = IntArray(s.size)
                for (k in 16 until s.size) for (j in 1..5) {
                    if (s.c[k - j] > hh[k - j] && s.c[k] < hh[k - j]) { vote[k] = -1; break }       // closed above, now back below
                    if (s.c[k - j] < ll[k - j] && s.c[k] > ll[k - j]) { vote[k] = 1; break }
                }
                Calc(arr(s.size) { if (it < 16) Double.NaN else vote[it].toDouble() }, vote)
            },
            // ---- 9. Reversão à média ----
            i("Z-Score vs EMA3", Group.REVERSAO) { s -> val e = Ta.ema(s.c, 3); revert(Ta.zscore(arr(s.size) { s.c[it] - e[it] }, 10), 2.0) },
            i("Desvio da Mediana(5)", Group.REVERSAO) { s ->
                val m = Ta.median(s.c, 5); val atr = Ta.atr(s, 5); revert(arr(s.size) { if (m[it].isNaN() || atr[it] == 0.0) Double.NaN else (s.c[it] - m[it]) / atr[it] }, 1.0)
            },
            i("VWAP Z-Score", Group.REVERSAO, Source.VOLUME) { s ->
                val pv = Ta.mean(arr(s.size) { s.typical[it] * s.v[it] }, 30); val vv = Ta.mean(s.v, 30)
                revert(Ta.zscore(arr(s.size) { if (vv[it].isNaN() || vv[it] == 0.0) Double.NaN else s.c[it] - pv[it] / vv[it] }, 10), 2.0)
            },
            i("Autocorrelação(5)", Group.REVERSAO) { s ->
                val r = diff(s.c)
                val ac = arr(s.size) { k ->
                    if (k < 6) Double.NaN else {
                        var mx = 0.0; var my = 0.0; for (j in k - 4..k) { mx += r[j]; my += r[j - 1] }; mx /= 5; my /= 5
                        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
                        for (j in k - 4..k) { sxy += (r[j] - mx) * (r[j - 1] - my); sxx += (r[j] - mx) * (r[j] - mx); syy += (r[j - 1] - my) * (r[j - 1] - my) }
                        if (sxx == 0.0 || syy == 0.0) 0.0 else sxy / sqrt(sxx * syy)
                    }
                }
                // positive autocorrelation: continuation of the last move; negative: reversal
                Calc(ac, IntArray(s.size) { if (ac[it] > 0.3) sign(r[it]) else if (ac[it] < -0.3) -sign(r[it]) else 0 })
            },
            i("Razão de Variância(10)", Group.REVERSAO) { s ->
                val v1 = sd(diff(s.c), 10); val v2 = sd(move(s, 2), 10); val mv = move(s, 2)
                val vr = arr(s.size) { if (v1[it].isNaN() || v2[it].isNaN()) Double.NaN else if (v1[it] == 0.0) 1.0 else v2[it] * v2[it] / (2 * v1[it] * v1[it]) }
                Calc(vr, IntArray(s.size) { if (vr[it] > 1.2) sign(mv[it]) else if (vr[it] < 0.8) -sign(mv[it]) else 0 })
            },
            // ---- 10. Derivativos e liquidez (dados reais de futuros; indisponível sem eles) ----
            i("OI ROC(1m)", Group.DERIVATIVOS, Source.DERIVATIVOS) { s ->
                val v = arr(s.size) { if (it == 0 || s.oi[it - 1].isNaN() || s.oi[it - 1] == 0.0) Double.NaN else 100 * (s.oi[it] / s.oi[it - 1] - 1) }
                // new positions opening in the direction of the bar
                gate(v, diff(s.c)) { v[it] > 0.02 }
            },
            i("Divergência OI/Preço(5)", Group.DERIVATIVOS, Source.DERIVATIVOS) { s ->
                val mv = move(s, 5); val v = arr(s.size) { if (it < 5 || s.oi[it - 5].isNaN() || s.oi[it - 5] == 0.0) Double.NaN else 100 * (s.oi[it] / s.oi[it - 5] - 1) }
                // price moving while positions close = move driven by covering/liquidation, likely to fade
                Calc(v, IntArray(s.size) { if (v[it] < -0.02) -sign(mv[it]) else 0 })
            },
            i("Basis Perp-Spot Z(10)", Group.DERIVATIVOS, Source.DERIVATIVOS) { s -> band(Ta.zscore(arr(s.size) { s.perp[it] - s.c[it] }, 10), 1.0) },
            i("Fluxo de Liquidações", Group.DERIVATIVOS, Source.DERIVATIVOS) { s ->
                band(arr(s.size) { val t = s.liqBuy[it] + s.liqSell[it]; if (t.isNaN()) Double.NaN else if (t == 0.0) 0.0 else (s.liqBuy[it] - s.liqSell[it]) / t }, 0.3)
            },
            i("Prêmio Mark/Index Z(10)", Group.DERIVATIVOS, Source.DERIVATIVOS) { s -> band(Ta.zscore(s.premium, 10), 1.0) },
        )
    }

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
