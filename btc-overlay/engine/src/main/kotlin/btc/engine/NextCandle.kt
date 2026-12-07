package btc.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * NEXT CANDLE PREDICTION: the chance that the next 1-minute candle closes above or below its open, or practically flat.
 * Everything is a pure function of the last [NcFeatures.WINDOW] candles, so the lab and the phone compute the same numbers.
 * Models are trained per asset by `Backtest nextcandle` and shipped in a generated pack; nothing here is tuned by hand.
 */
object NcFeatures {
    const val WINDOW = 64
    /** A candle whose body is under this share of the ATR counts as NEUTRAL. */
    const val NEUTRAL = 0.10
    val names = listOf("corpo", "corpo-1", "corpo-2", "retorno 5", "retorno 15", "aceleração", "amplitude", "pavio sup.", "pavio inf.", "posição do fechamento", "corpo/amplitude",
        "distância da média 20", "RSI 14", "sequência", "volume relativo", "fluxo comprador", "fluxo 3 velas", "regime de volatilidade", "autocorrelação", "até a máxima 20", "até a mínima 20",
        "negócios relativos", "hora (sen)", "hora (cos)", "inside bar", "outside bar", "engolfo", "pin bar", "doji", "preço × volume",
        // 2.0: longer context, order flow over more candles, volume-weighted price, trade size and the clock inside the 5/15/60-minute blocks
        "retorno 2", "retorno 30", "retorno 60", "fluxo 10 velas", "fluxo 30 velas", "delta de volume 5", "tendência do volume", "posição na faixa 60", "volatilidade 5/14", "distância do VWAP 20",
        "tamanho médio do negócio", "fluxo × corpo", "pavio sup. anterior", "pavio inf. anterior", "minuto no bloco de 5", "minuto no bloco de 15", "minuto da hora", "fim de semana")
    val N = names.size

    /** Mean true range of the 14 candles ending at [i]. */
    fun atr(c: List<Candle>, i: Int): Double { var s = 0.0; for (k in i - 13..i) { val pc = c[k - 1].close; s += max(c[k].high - c[k].low, max(abs(c[k].high - pc), abs(c[k].low - pc))) }; return s / 14 }

    /**
     * Features of candle [i] of [c] (the candle whose successor is being predicted). [elapsed] in (0, 1] = share of the minute
     * already traded when [i] is still forming: volume and trades are scaled to the full minute. Null = not enough candles or bad data.
     */
    fun of(c: List<Candle>, i: Int, elapsed: Double = 1.0): DoubleArray? {
        if (i < WINDOW - 1) return null
        val a = atr(c, i); if (!(a > 0)) return null
        val x = DoubleArray(N); val k = c[i]; val p = c[i - 1]; val p2 = c[i - 2]
        fun body(q: Candle) = (q.close - q.open) / a
        val rng = k.high - k.low; val e = elapsed.coerceIn(0.05, 1.0)
        x[0] = body(k); x[1] = body(p); x[2] = body(p2); x[3] = (k.close - c[i - 5].close) / a; x[4] = (k.close - c[i - 15].close) / a; x[5] = x[0] - x[1]; x[6] = rng / a
        if (rng > 0) { x[7] = (k.high - max(k.open, k.close)) / rng; x[8] = (min(k.open, k.close) - k.low) / rng; x[9] = (k.close - k.low) / rng - 0.5; x[10] = (k.close - k.open) / rng }
        var ema = 0.0; for (j in i - WINDOW + 1..i - WINDOW + 20) ema += c[j].close; ema /= 20; for (j in i - WINDOW + 21..i) ema += (c[j].close - ema) * (2.0 / 21)
        x[11] = (k.close - ema) / a
        var g = 0.0; var l = 0.0; for (j in i - 13..i) { val d = c[j].close - c[j - 1].close; if (d > 0) g += d else l -= d }; x[12] = if (g + l > 0) (g / (g + l) - 0.5) * 2 else 0.0
        var st = 0; val s0 = sign(k.close - k.open); if (s0 != 0) { var j = i; while (j > i - 6 && sign(c[j].close - c[j].open) == s0) { st++; j-- } }; x[13] = s0 * st / 6.0
        var mv = 0.0; var mt = 0.0; var nt = 0; for (j in i - 20 until i) { mv += c[j].volume; if (!c[j].trades.isNaN()) { mt += c[j].trades; nt++ } }; mv /= 20
        val vol = k.volume / e; x[14] = if (mv > 0 && vol > 0) ln(vol / mv).coerceIn(-3.0, 3.0) else 0.0
        fun flow(q: Candle) = if (q.takerBuy.isNaN() || q.volume <= 0) 0.0 else 2 * q.takerBuy / q.volume - 1
        x[15] = flow(k); x[16] = (flow(k) + flow(p) + flow(p2)) / 3
        var a60 = 0.0; var n60 = 0; var j = i; while (j - 14 >= i - WINDOW + 1 && n60 < 4) { a60 += atr(c, j); n60++; j -= 14 }; a60 /= n60; x[17] = ln(a / a60).coerceIn(-2.0, 2.0)
        var m = 0.0; for (q in i - 19..i) m += c[q].close - c[q - 1].close; m /= 20; var num = 0.0; var den = 0.0
        for (q in i - 19..i) { val d = c[q].close - c[q - 1].close - m; den += d * d; if (q > i - 19) num += d * (c[q - 1].close - c[q - 2].close - m) }; x[18] = if (den > 0) (num / den).coerceIn(-1.0, 1.0) else 0.0
        var hh = -Double.MAX_VALUE; var ll = Double.MAX_VALUE; for (q in i - 19..i) { hh = max(hh, c[q].high); ll = min(ll, c[q].low) }; x[19] = (hh - k.close) / a; x[20] = (k.close - ll) / a
        x[21] = if (nt > 0 && mt > 0 && !k.trades.isNaN() && k.trades > 0) ln(k.trades / e / (mt / nt)).coerceIn(-3.0, 3.0) else 0.0
        val hr = (k.openTime / 60_000 % 1440) / 1440.0 * 2 * Math.PI; x[22] = kotlin.math.sin(hr); x[23] = kotlin.math.cos(hr)
        x[24] = if (k.high <= p.high && k.low >= p.low) 1.0 else 0.0; x[25] = if (k.high > p.high && k.low < p.low) 1.0 else 0.0
        val bk = k.close - k.open; val bp = p.close - p.open
        x[26] = if (bk > 0 && bp < 0 && k.close >= p.open && k.open <= p.close) 1.0 else if (bk < 0 && bp > 0 && k.close <= p.open && k.open >= p.close) -1.0 else 0.0
        x[27] = if (rng > 0 && abs(bk) <= 0.35 * rng) (if (x[8] >= 0.55) 1.0 else if (x[7] >= 0.55) -1.0 else 0.0) else 0.0
        x[28] = if (rng > 0 && abs(bk) <= 0.1 * rng) 1.0 else 0.0; x[29] = x[0] * x[14]
        x[30] = (k.close - p2.close) / a; x[31] = (k.close - c[i - 30].close) / a / 5.5; x[32] = (k.close - c[i - 60].close) / a / 7.7
        var f10 = 0.0; var f30 = 0.0; for (q in i - 29..i) { val fl = flow(c[q]); f30 += fl; if (q > i - 10) f10 += fl }; x[33] = f10 / 10; x[34] = f30 / 30
        var d5 = 0.0; var v5 = 0.0; for (q in i - 4..i) { val sc = if (q == i) 1 / e else 1.0; v5 += c[q].volume * sc; if (!c[q].takerBuy.isNaN()) d5 += (2 * c[q].takerBuy - c[q].volume) * sc }
        x[35] = if (mv > 0) (d5 / (5 * mv)).coerceIn(-5.0, 5.0) else 0.0; x[36] = if (mv > 0 && v5 > 0) ln(v5 / 5 / mv).coerceIn(-3.0, 3.0) else 0.0
        var h60 = -Double.MAX_VALUE; var l60 = Double.MAX_VALUE; for (q in i - 59..i) { h60 = max(h60, c[q].high); l60 = min(l60, c[q].low) }; x[37] = if (h60 > l60) (k.close - l60) / (h60 - l60) - 0.5 else 0.0
        var t5 = 0.0; for (q in i - 4..i) { val pc = c[q - 1].close; t5 += max(c[q].high - c[q].low, max(abs(c[q].high - pc), abs(c[q].low - pc))) }; x[38] = ln((t5 / 5 / a).coerceIn(0.05, 20.0))
        var pv = 0.0; var vv = 0.0; for (q in i - 19..i) { pv += (c[q].high + c[q].low + c[q].close) / 3 * c[q].volume; vv += c[q].volume }; x[39] = if (vv > 0) ((k.close - pv / vv) / a).coerceIn(-10.0, 10.0) else 0.0
        x[40] = if (nt > 0 && mt > 0 && mv > 0 && !k.trades.isNaN() && k.trades > 0 && k.volume > 0) ln((k.volume / k.trades) / (mv / (mt / nt))).coerceIn(-3.0, 3.0) else 0.0
        x[41] = x[15] * x[0]; val pr = p.high - p.low; if (pr > 0) { x[42] = (p.high - max(p.open, p.close)) / pr; x[43] = (min(p.open, p.close) - p.low) / pr }
        val mn = k.openTime / 60_000; x[44] = (mn % 5) / 4.0; x[45] = (mn % 15) / 14.0; x[46] = (mn % 60) / 59.0; x[47] = ((k.openTime / 86_400_000 + 4) % 7).let { if (it == 0L || it == 6L) 1.0 else 0.0 }
        for (q in 0 until N) if (x[q].isNaN() || x[q].isInfinite()) return null
        return x
    }
    fun sign(d: Double) = if (d > 0) 1 else if (d < 0) -1 else 0
    /** Outcome of candle [k] against the ATR [a] known before it opened: 1 green, -1 red, 0 neutral. */
    fun label(k: Candle, a: Double): Int { val b = k.close - k.open; return if (abs(b) < NEUTRAL * a) 0 else if (b > 0) 1 else -1 }

    /** The candle pattern of the feature vector, for the sequence model and the screen. */
    fun pattern(x: DoubleArray): Int = when {
        x[26] > 0 -> 1; x[26] < 0 -> 2; x[27] > 0 -> 3; x[27] < 0 -> 4; x[28] > 0 -> 5; x[24] > 0 -> 6; x[25] > 0 -> 7
        x[6] >= 1.8 && abs(x[10]) >= 0.7 -> if (x[0] > 0) 8 else 9                                   // momentum candle
        x[6] >= 1.5 && abs(x[13]) >= 0.66 && abs(x[10]) < 0.4 -> if (x[13] > 0) 10 else 11             // exhaustion after a run
        x[19] <= 0.05 && x[7] >= 0.5 -> 12; x[20] <= 0.05 && x[8] >= 0.5 -> 13                      // failed break of the 20-candle extreme
        else -> 0 }
    val patterns = listOf("sem padrão", "engolfo de alta", "engolfo de baixa", "martelo (pin bar)", "estrela cadente (pin bar)", "doji", "inside bar", "outside bar", "vela de momentum de alta", "vela de momentum de baixa",
        "exaustão compradora", "exaustão vendedora", "rompimento falho no topo", "rompimento falho no fundo")
}

fun ncSigmoid(z: Double) = 1 / (1 + exp(-z))
fun ncLogit(p: Double) = p.coerceIn(0.02, 0.98).let { ln(it / (1 - it)) }

/** A model of the next candle: the chance of green among the non-neutral outcomes. */
abstract class NcModel(val name: String, val kind: String) { abstract fun p(x: DoubleArray): Double; open fun learn(x: DoubleArray, up: Boolean) {} ; open val samples: Int get() = -1 }

class NcLogit(name: String, kind: String, val idx: IntArray, val mean: DoubleArray, val sd: DoubleArray, val w: DoubleArray, val b: Double) : NcModel(name, kind) {
    override fun p(x: DoubleArray): Double { var z = b; for (j in idx.indices) z += w[j] * (x[idx[j]] - mean[j]) / sd[j]; return ncSigmoid(z) } }

/** Complete binary trees of depth [depth], heap order. Boosting: sigmoid of the sum of the leaves; forest: mean of the leaves. */
class NcTrees(name: String, kind: String, val depth: Int, val feat: IntArray, val thr: DoubleArray, val leaf: DoubleArray, val boost: Boolean, val base: Double) : NcModel(name, kind) {
    private val inner = (1 shl depth) - 1; private val leaves = 1 shl depth; val trees = feat.size / inner
    override fun p(x: DoubleArray): Double { var s = 0.0
        for (t in 0 until trees) { var n = 0; val o = t * inner; for (d in 0 until depth) { val f = feat[o + n]; n = 2 * n + 1 + (if (f >= 0 && x[f] > thr[o + n]) 1 else 0) }; s += leaf[t * leaves + n - inner] }
        return if (boost) ncSigmoid(base + s) else s / trees } }

/** A count table over a discrete key; learns on the device too. [prior] pseudo-counts pull thin cells to one half. */
class NcTable(name: String, kind: String, val which: Int, val up: IntArray, val dn: IntArray, val prior: Double = 40.0) : NcModel(name, kind) {
    override fun p(x: DoubleArray): Double { val k = key(which, x); return (up[k] + prior / 2) / (up[k] + dn[k] + prior) }
    override fun learn(x: DoubleArray, up: Boolean) { val k = key(which, x); if (up) this.up[k]++ else dn[k]++ }
    override val samples get() = up.sum() + dn.sum()
    companion object {
        private fun bin(v: Double, vararg e: Double): Int { var b = 0; while (b < e.size && v > e[b]) b++; return b }
        private fun tri(v: Double) = if (v > NcFeatures.NEUTRAL) 2 else if (v < -NcFeatures.NEUTRAL) 0 else 1
        val sizes = intArrayOf(27, 35, 35, 36, NcFeatures.patterns.size)
        /** 0 Markov (colours of the last three candles), 1 momentum, 2 mean reversion, 3 volatility regime, 4 candle pattern. */
        fun key(which: Int, x: DoubleArray): Int = when (which) {
            0 -> tri(x[0]) * 9 + tri(x[1]) * 3 + tri(x[2])
            1 -> bin(x[3], -3.0, -1.5, -0.5, 0.5, 1.5, 3.0) * 5 + bin(x[0], -1.0, -0.3, 0.3, 1.0)
            2 -> bin(x[11], -3.0, -1.5, -0.5, 0.5, 1.5, 3.0) * 5 + bin(x[12], -0.6, -0.2, 0.2, 0.6)
            3 -> bin(x[17], -0.3, 0.0, 0.3) * 9 + tri(x[0]) * 3 + bin(x[6], 0.7, 1.4)
            else -> NcFeatures.pattern(x) }
    }
}

/** Naive Bayes over binned features: the log-odds of each feature's bin are added. Learns on the device too. */
class NcBayes(name: String, val idx: IntArray, val edges: DoubleArray, val up: IntArray, val dn: IntArray) : NcModel(name, "Bayes") {
    private val nb = edges.size + 1
    private fun bin(v: Double): Int { var b = 0; while (b < edges.size && v > edges[b]) b++; return b }
    override fun p(x: DoubleArray): Double { var z = 0.0; var tu = 1.0; var td = 1.0; for (j in 0 until nb) { tu += up[j]; td += dn[j] }
        for (j in idx.indices) { val k = j * nb + bin(x[idx[j]] ); z += ln((up[k] + 5.0) / (tu + 5.0 * nb)) - ln((dn[k] + 5.0) / (td + 5.0 * nb)) }
        return ncSigmoid((z / sqrt(idx.size.toDouble())).coerceIn(-3.0, 3.0)) }          // features are correlated: the sum is damped, the fusion calibrates the rest
    override fun learn(x: DoubleArray, up: Boolean) { for (j in idx.indices) { val k = j * nb + bin(x[idx[j]]); if (up) this.up[k]++ else dn[k]++ } }
    override val samples get() = (0 until nb).sumOf { up[it] + dn[it] }
}

/** Sizes of the next candle in ATR by volatility cell: [n, |body| q20 q50 q80, range q20 q50 q80]. */
class NcMagnitude(val cells: Array<DoubleArray>) { fun row(x: DoubleArray) = cells[key(x)]
    companion object { const val CELLS = 12; fun key(x: DoubleArray): Int { val a = if (x[17] > 0.3) 3 else if (x[17] > 0) 2 else if (x[17] > -0.3) 1 else 0; val b = if (x[6] > 1.4) 2 else if (x[6] > 0.7) 1 else 0; return a * 3 + b } } }

/** Everything trained for one asset. */
class NcPack(val symbol: String, val version: String, val models: List<NcModel>, val neutral: NcLogit, val stackW: DoubleArray, val stackB: Double, val calA: Double, val calB: Double,
             val dynamic: Boolean, val disagree: Double, val magnitude: NcMagnitude, val trained: Boolean,
             /** Distance of the fused chance from one half that separates LOW / MODERATE / HIGH confidence (median and 85th percentile of the fusion period). */
             val confMid: Double = 0.01, val confHigh: Double = 0.03,
             /** Distance that marks VERY HIGH confidence (95th percentile of the fusion period); infinite = the pack has no such band. */
             val confTop: Double = Double.POSITIVE_INFINITY) {
    /** Text form, one record per line; the lab writes it and [parse] reads it back. */
    fun text(): String = buildString {
        fun da(a: DoubleArray) = a.joinToString(",") { if (it == it.toLong().toDouble() && abs(it) < 1e9) it.toLong().toString() else String.format(java.util.Locale.US, "%.6g", it) }
        fun ia(a: IntArray) = a.joinToString(",")
        append("H|$symbol|$version|$stackB|$calA|$calB|$dynamic|$disagree|$confMid|$confHigh|$confTop\n"); append("S|${da(stackW)}\n")
        for (m in models + neutral) when (m) {
            is NcLogit -> append("L|${m.name}|${m.kind}|${m.b}|${ia(m.idx)}|${da(m.mean)}|${da(m.sd)}|${da(m.w)}\n")
            is NcTrees -> append("T|${m.name}|${m.kind}|${m.depth}|${m.boost}|${m.base}|${ia(m.feat)}|${da(m.thr)}|${da(m.leaf)}\n")
            is NcTable -> append("C|${m.name}|${m.kind}|${m.which}|${ia(m.up)}|${ia(m.dn)}\n")
            is NcBayes -> append("B|${m.name}|${ia(m.idx)}|${da(m.edges)}|${ia(m.up)}|${ia(m.dn)}\n") }
        append("M|${magnitude.cells.joinToString(";") { da(it) }}\n") }
    companion object {
        private fun da(s: String) = if (s.isEmpty()) DoubleArray(0) else s.split(',').map { it.toDouble() }.toDoubleArray()
        private fun ia(s: String) = if (s.isEmpty()) IntArray(0) else s.split(',').map { it.toInt() }.toIntArray()
        fun parse(text: String): NcPack { val ms = ArrayList<NcModel>(); var h = listOf<String>(); var sw = DoubleArray(0); var mag = NcMagnitude(Array(NcMagnitude.CELLS) { DoubleArray(7) })
            for (ln in text.lineSequence()) { val p = ln.split('|'); when (p[0]) {
                "H" -> h = p; "S" -> sw = da(p[1])
                "L" -> ms += NcLogit(p[1], p[2], ia(p[4]), da(p[5]), da(p[6]), da(p[7]), p[3].toDouble())
                "T" -> ms += NcTrees(p[1], p[2], p[3].toInt(), ia(p[6]), da(p[7]), da(p[8]), p[4].toBoolean(), p[5].toDouble())
                "C" -> ms += NcTable(p[1], p[2], p[3].toInt(), ia(p[4]), ia(p[5]))
                "B" -> ms += NcBayes(p[1], ia(p[2]), da(p[3]), ia(p[4]), ia(p[5]))
                "M" -> mag = NcMagnitude(p[1].split(';').map { da(it) }.toTypedArray()) } }
            val neutral = ms.removeAt(ms.size - 1) as NcLogit
            return NcPack(h[1], h[2], ms, neutral, sw, h[3].toDouble(), h[4].toDouble(), h[5].toDouble(), h[6].toBoolean(), h[7].toDouble(), mag, true, h[8].toDouble(), h[9].toDouble(), h.getOrNull(10)?.toDoubleOrNull() ?: Double.POSITIVE_INFINITY) }
        /** One "T|" record of [text] back into its trees. */
        fun parseTrees(line: String): NcTrees { val p = line.trim().split('|'); return NcTrees(p[1], p[2], p[3].toInt(), ia(p[6]), da(p[7]), da(p[8]), p[4].toBoolean(), p[5].toDouble()) }
        /** Untrained pack for an asset with no lab: only the count models, empty, which learn from the candles the device receives. */
        fun blank(symbol: String): NcPack { val tabs = listOf("Markov", "Momentum", "Reversão à média", "Regime de volatilidade", "Sequência de velas")
            val ms = ArrayList<NcModel>(); for (k in tabs.indices) ms += NcTable(tabs[k], tabs[k], k, IntArray(NcTable.sizes[k]), IntArray(NcTable.sizes[k]))
            ms += NcBayes("Bayes", BAYES_IDX, BAYES_EDGES, IntArray(BAYES_IDX.size * (BAYES_EDGES.size + 1)), IntArray(BAYES_IDX.size * (BAYES_EDGES.size + 1)))
            return NcPack(symbol, "sem laboratório", ms, NcLogit("Neutra", "Neutra", IntArray(0), DoubleArray(0), DoubleArray(0), DoubleArray(0), ncLogit(0.12)), DoubleArray(ms.size) { 1.0 / ms.size }, 0.0, 1.0, 0.0, true, 0.06, NcMagnitude(Array(NcMagnitude.CELLS) { DoubleArray(7) }), false) }
        val BAYES_IDX = intArrayOf(0, 3, 5, 9, 11, 12, 15, 16, 18); val BAYES_EDGES = doubleArrayOf(-0.6, -0.15, 0.15, 0.6)
    }
}

enum class NcStage(val label: String) { EARLY("PREVISÃO ANTECIPADA"), LIVE("PREVISÃO AO VIVO"), FINAL("PREVISÃO FINAL") }
class NcVote(val name: String, val kind: String, val p: Double, val weight: Double, val recentLoss: Double, val recentN: Int)

/** One forecast of the candle that opens at [target]. Shares add to 1. A forecast, never a confirmation. */
class NcForecast(val symbol: String, val target: Long, val made: Long, val stage: NcStage, val up: Double, val down: Double, val neutral: Double,
                 val call: Int, val confidence: String, val uncertain: Boolean, val spread: Double, val agree: Int, val votes: List<NcVote>,
                 /** Expected size of the next candle in price: body (20% to 80% of similar past cases) and full range; NaN = not measured. */
                 val bodyLow: Double, val bodyHigh: Double, val rangeLow: Double, val rangeHigh: Double, val expected: Double,
                 val momentum: String, val volatility: String, val structure: String, val pattern: String, val x: DoubleArray, val trained: Boolean, val note: String) {
    val callLabel get() = if (call > 0) "COMPRA" else if (call < 0) "VENDA" else "NEUTRA" }

/** A frozen forecast with what the candle did. */
class NcSettled(val f: NcForecast, val outcome: Int, val open: Double, val close: Double) { val hit get() = f.call == outcome }

/**
 * Live engine of one asset: forecasts on every update, freezes the last forecast made before a candle opened, settles it when
 * that candle closes, keeps each model's recent log loss for the dynamic weights and teaches the count models.
 */
class NextCandle(val pack: NcPack, private val recent: Int = 300) {
    private val loss = Array(pack.models.size) { ArrayDeque<Double>() }; private var pending: NcForecast? = null; private var frozen: NcForecast? = null; private var lastClosed = Long.MIN_VALUE
    val history = ArrayDeque<NcSettled>(); var settledCount = 0; private set
    private fun recentLoss(m: Int) = if (loss[m].isEmpty()) Double.NaN else loss[m].sum() / loss[m].size
    /** Dynamic factor of model [m]: above 1 when its recent log loss beats a coin (ln 2), below when it is worse; 1 until it has 50 outcomes. */
    fun factor(m: Int): Double { if (!pack.dynamic || loss[m].size < 50) return 1.0; return (1 + 4 * (LN2 - recentLoss(m))).coerceIn(0.5, 1.5) }

    /** Fused chance of green among non-neutral outcomes from the models' chances [ps], and the spread between them. */
    fun fuse(ps: DoubleArray): Pair<Double, Double> { var z = pack.stackB; var m = 0.0; for (k in ps.indices) { z += pack.stackW[k] * factor(k) * ncLogit(ps[k]); m += ps[k] }; m /= ps.size
        var v = 0.0; for (p in ps) v += (p - m) * (p - m); return ncSigmoid(pack.calA * z + pack.calB) to sqrt(v / ps.size) }

    fun forecast(c: List<Candle>, i: Int, elapsed: Double, target: Long, now: Long, stage: NcStage): NcForecast? {
        val x = NcFeatures.of(c, i, elapsed) ?: return null; val a = NcFeatures.atr(c, i)
        val ps = DoubleArray(pack.models.size) { pack.models[it].p(x) }; val (p, sd) = fuse(ps)
        val pn = if (pack.trained) pack.neutral.p(x) else ncSigmoid(pack.neutral.b); val up = (1 - pn) * p; val dn = (1 - pn) * (1 - p)
        val uncertain = sd > pack.disagree; val edge = abs(p - 0.5)
        val call = if (pn >= max(up, dn)) 0 else if (edge < MIN_EDGE) 0 else if (p > 0.5) 1 else -1
        val conf = if (!pack.trained && pack.models.minOf { it.samples } < MIN_LEARN) "CALIBRANDO" else if (edge >= pack.confTop) "MUITO ALTA" else if (edge >= pack.confHigh) "ALTA" else if (edge >= pack.confMid) "MODERADA" else "BAIXA"
        val side = if (p >= 0.5) 1 else -1; val agree = ps.count { (it - 0.5) * side > 0 }; val mg = pack.magnitude.row(x); val has = mg[0] >= 200
        val votes = pack.models.mapIndexed { k, m -> NcVote(m.name, m.kind, ps[k], pack.stackW[k] * factor(k), recentLoss(k), loss[k].size) }
        return NcForecast(pack.symbol, target, now, stage, up, dn, pn, call, conf, uncertain, sd, agree, votes,
            if (has) mg[1] * a else Double.NaN, if (has) mg[3] * a else Double.NaN, if (has) mg[4] * a else Double.NaN, if (has) mg[6] * a else Double.NaN, if (has) (2 * p - 1) * (1 - pn) * mg[2] * a else Double.NaN,
            if (x[3] > 1.0) "POSITIVO" else if (x[3] < -1.0) "NEGATIVO" else "NEUTRO", if (x[17] > 0.3) "ELEVADA" else if (x[17] < -0.3) "BAIXA" else "NORMAL",
            if (abs(x[11]) > 2.5) "ESTICADA" else if (x[3] * x[0] > 0 && abs(x[3]) > 1.0) "CONTINUIDADE" else if (x[3] * x[0] < 0 && abs(x[0]) > 0.5) "CONTRA O MOVIMENTO" else "LATERAL",
            NcFeatures.patterns[NcFeatures.pattern(x)], x, pack.trained, if (pack.trained) "" else "Sem laboratório para ${pack.symbol}: só os modelos de contagem, aprendendo com as velas recebidas (${pack.models.minOf { it.samples }} velas).")
    }

    /**
     * Feed of the app: [c] = the candles, the last one forming unless [closed]; [now] = the device clock synchronised with the feed.
     * Returns the forecast of the candle that opens next, and settles the frozen forecast of every candle that closed.
     */
    fun update(c: List<Candle>, closed: Boolean, now: Long): NcForecast? {
        val n = c.size; if (n < NcFeatures.WINDOW + 2) return null
        val lastDone = if (closed) n - 1 else n - 2
        if (c[lastDone].openTime > lastClosed) {
            // the candle that just closed: settle the forecast frozen before it opened, then teach the models with it
            if (lastClosed != Long.MIN_VALUE && c[lastDone].openTime - lastClosed == 60_000L) settle(c, lastDone) else frozen = null
            lastClosed = c[lastDone].openTime; frozen = pending?.takeIf { it.target == lastClosed + 60_000L }; pending = null }
        val i = n - 1; val target = if (closed) c[i].openTime + 60_000L else c[i].openTime + 60_000L
        val el = if (closed) 1.0 else ((now - c[i].openTime) / 60_000.0).coerceIn(0.02, 1.0)
        val stage = if (closed || el >= 55.0 / 60) NcStage.FINAL else if (el >= 0.5) NcStage.LIVE else NcStage.EARLY
        val f = forecast(c, i, el, target, now, stage); if (f != null) pending = f
        return f
    }
    private fun settle(c: List<Candle>, i: Int) {
        val k = c[i]; val a = NcFeatures.atr(c, i - 1); val y = NcFeatures.label(k, a); val fz = frozen
        if (fz != null && fz.target == k.openTime) { history.addFirst(NcSettled(fz, y, k.open, k.close)); while (history.size > 500) history.removeLast(); settledCount++
            if (y != 0) for (m in fz.votes.indices) { val p = fz.votes[m].p.coerceIn(0.02, 0.98); loss[m].addLast(-ln(if (y > 0) p else 1 - p)); while (loss[m].size > recent) loss[m].removeFirst() } }
        // a trained pack stays exactly as the lab tested it; only an asset without a lab learns on the device
        if (y != 0 && !pack.trained) { val x = NcFeatures.of(c, i - 1) ?: return; for (m in pack.models) m.learn(x, y > 0) }
    }
    /** Records the outcome of a non-neutral candle against the models' chances [ps] (the lab replays the test period through this). */
    fun observe(ps: DoubleArray, up: Boolean) { for (m in ps.indices) { val p = ps[m].coerceIn(0.02, 0.98); loss[m].addLast(-ln(if (up) p else 1 - p)); while (loss[m].size > recent) loss[m].removeFirst() } }
    /** Warm start: teach the count models and the recent losses from the history the feed delivered, in order, with no look-ahead. */
    fun warm(c: List<Candle>) { for (i in NcFeatures.WINDOW until c.size - 1) { val x = NcFeatures.of(c, i - 1) ?: continue; val y = NcFeatures.label(c[i], NcFeatures.atr(c, i - 1)); if (y == 0) continue
            observe(DoubleArray(pack.models.size) { pack.models[it].p(x) }, y > 0)
            if (!pack.trained) for (m in pack.models) m.learn(x, y > 0) } }
    companion object { val LN2 = ln(2.0); const val MIN_EDGE = 0.0; const val MIN_LEARN = 300 }
}
