package btc.engine

import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.Random
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * NEXT CANDLE LAB: `nextcandle <m1.csv> <SYMBOL> <ObjectName> <stats.kt> <report.md> [cost] [1s.csv]`.
 * Trains every model of [NcPack] for one asset on real closed M1 candles, fits the fusion on a later period and tests on a period
 * none of them saw. 60 candles are purged between periods (the features look 64 candles back). Three walk-forward folds; the pack of
 * the last fold is the one shipped. Writes the pack and every statistic the app shows into a generated Kotlin object.
 */
internal class NcData(val c: List<Candle>) { val n = c.size; val x = arrayOfNulls<DoubleArray>(n); val y = ByteArray(n) { 9 }; val atr = DoubleArray(n)
    init { IntStream.range(NcFeatures.WINDOW, n - 1).parallel().forEach { i -> if (c[i + 1].openTime - c[i].openTime != 60_000L) return@forEach; val f = NcFeatures.of(c, i) ?: return@forEach
        x[i] = f; atr[i] = NcFeatures.atr(c, i); y[i] = NcFeatures.label(c[i + 1], atr[i]).toByte() } }
    fun rows(a: Int, b: Int, dirOnly: Boolean) = (a until b).filter { x[it] != null && (!dirOnly || y[it].toInt() != 0) }.toIntArray() }

internal object NcTrain {
    val TREES = System.getProperty("nc.trees")?.toInt() ?: 300
    fun logit(name: String, kind: String, d: NcData, rows: IntArray, idx: IntArray, target: (Int) -> Boolean, feat: (Int) -> DoubleArray = { d.x[it]!! }, std: Boolean = true, iters: Int = 150, l2: Double = 1e-4): NcLogit {
        val k = idx.size; val mean = DoubleArray(k); val sd = DoubleArray(k) { 1.0 }; val m = rows.size.toDouble()
        if (std) { for (r in rows) { val f = feat(r); for (j in 0 until k) mean[j] += f[idx[j]] }; for (j in 0 until k) mean[j] /= m
            for (r in rows) { val f = feat(r); for (j in 0 until k) { val v = f[idx[j]] - mean[j]; sd[j] += v * v } }; for (j in 0 until k) sd[j] = sqrt((sd[j] - 1) / m).let { if (it > 1e-9) it else 1.0 } }
        val w = DoubleArray(k); var b = 0.0; val chunks = 64; val lr = 0.5
        repeat(iters) { val gs = Array(chunks) { DoubleArray(k + 1) }
            IntStream.range(0, chunks).parallel().forEach { ch -> val g = gs[ch]; var r = ch; while (r < rows.size) { val f = feat(rows[r]); var z = b; for (j in 0 until k) z += w[j] * (f[idx[j]] - mean[j]) / sd[j]
                val e = ncSigmoid(z) - (if (target(rows[r])) 1.0 else 0.0); for (j in 0 until k) g[j] += e * (f[idx[j]] - mean[j]) / sd[j]; g[k] += e; r += chunks } }
            for (j in 0 until k) { var s = 0.0; for (g in gs) s += g[j]; w[j] -= lr * (s / m + l2 * w[j]) }; var s = 0.0; for (g in gs) s += g[k]; b -= lr * s / m }
        return NcLogit(name, kind, idx, mean, sd, w, b) }

    /** Histogram trees. [g], [h] per row: boosting passes the gradients; the forest passes g = -y, h = 1 so a leaf is the mean. */
    class Bins(d: NcData, rows: IntArray, rnd: Random) { val nb = 32; val edges = Array(NcFeatures.N) { DoubleArray(nb - 1) }; val bin = Array(NcFeatures.N) { ByteArray(d.n) }
        init { val smp = IntArray(min(60_000, rows.size)) { rows[rnd.nextInt(rows.size)] }
            IntStream.range(0, NcFeatures.N).parallel().forEach { f -> val v = DoubleArray(smp.size) { d.x[smp[it]]!![f] }; v.sort(); for (q in 0 until nb - 1) edges[f][q] = v[(v.size - 1) * (q + 1) / nb]
                for (r in 0 until d.n) { val xr = d.x[r] ?: continue; var lo = 0; var hi = nb - 1; val t = xr[f]; while (lo < hi) { val mid = (lo + hi) / 2; if (t > edges[f][mid]) lo = mid + 1 else hi = mid }; bin[f][r] = lo.toByte() } } } }
    fun tree(bins: Bins, rows: IntArray, g: DoubleArray, h: DoubleArray, depth: Int, feats: IntArray, lambda: Double, minH: Double, scale: Double, feat: IntArray, thr: DoubleArray, leaf: DoubleArray, off: Int, leafOff: Int, node: IntArray) {
        val inner = (1 shl depth) - 1; for (r in rows) node[r] = 0; for (q in 0 until inner) { feat[off + q] = -1; thr[off + q] = 0.0 }
        for (lv in 0 until depth) { val first = (1 shl lv) - 1; val cnt = 1 shl lv; val nb = bins.nb
            val best = Array(feats.size) { DoubleArray(cnt * 2) }          // per feature: gain, bin for each node of the level
            IntStream.range(0, feats.size).parallel().forEach { fi -> val f = feats[fi]; val G = DoubleArray(cnt * nb); val H = DoubleArray(cnt * nb); val bf = bins.bin[f]
                for (r in rows) { val q = node[r] - first; if (q < 0) continue; val k = q * nb + bf[r]; G[k] += g[r]; H[k] += h[r] }
                for (q in 0 until cnt) { var tg = 0.0; var th = 0.0; for (b in 0 until nb) { tg += G[q * nb + b]; th += H[q * nb + b] }; var gl = 0.0; var hl = 0.0; var bg = 0.0; var bb = -1
                    for (b in 0 until nb - 1) { gl += G[q * nb + b]; hl += H[q * nb + b]; val hr = th - hl; if (hl < minH || hr < minH) continue
                        val gain = gl * gl / (hl + lambda) + (tg - gl) * (tg - gl) / (hr + lambda) - tg * tg / (th + lambda); if (gain > bg) { bg = gain; bb = b } }
                    best[fi][q * 2] = bg; best[fi][q * 2 + 1] = bb.toDouble() } }
            for (q in 0 until cnt) { var bf = -1; var bg = 1e-9; for (fi in feats.indices) if (best[fi][q * 2] > bg) { bg = best[fi][q * 2]; bf = fi }
                if (bf >= 0) { feat[off + first + q] = feats[bf]; thr[off + first + q] = bins.edges[feats[bf]][best[bf][q * 2 + 1].toInt()] } }
            for (r in rows) { val q = node[r]; if (q < first) continue; val f = feat[off + q]; node[r] = 2 * q + 1 + (if (f >= 0 && bins.bin[f][r] > binOf(bins, f, thr[off + q])) 1 else 0) } }
        val nl = 1 shl depth; val G = DoubleArray(nl); val H = DoubleArray(nl); for (r in rows) { val q = node[r] - inner; G[q] += g[r]; H[q] += h[r] }
        for (q in 0 until nl) leaf[leafOff + q] = -G[q] / (H[q] + lambda) * scale }
    private fun binOf(b: Bins, f: Int, t: Double): Int { val e = b.edges[f]; for (q in e.indices) if (e[q] == t) return q; return e.size }

    fun boosting(d: NcData, rows: IntArray, bins: Bins, rnd: Random, trees: Int = TREES, depth: Int = 4, lr: Double = 0.05, lambda: Double = 10.0, minH: Double = 75.0, up: (Int) -> Boolean = { d.y[it] > 0 }): NcTrees { val inner = (1 shl depth) - 1; val nl = 1 shl depth
        val feat = IntArray(trees * inner); val thr = DoubleArray(trees * inner); val leaf = DoubleArray(trees * nl); val z = DoubleArray(d.n); val g = DoubleArray(d.n); val h = DoubleArray(d.n); val node = IntArray(d.n)
        val base = rows.count { up(it) }.toDouble() / rows.size; val b0 = ln(base / (1 - base)); val all = IntArray(NcFeatures.N) { it }
        for (t in 0 until trees) { for (r in rows) { val p = ncSigmoid(b0 + z[r]); g[r] = p - (if (up(r)) 1.0 else 0.0); h[r] = max(p * (1 - p), 1e-6) }
            val sub = rows.filter { rnd.nextBoolean() }.toIntArray(); tree(bins, sub, g, h, depth, all, lambda, minH, lr, feat, thr, leaf, t * inner, t * nl, node)
            val one = NcTrees("", "", depth, feat.copyOfRange(t * inner, (t + 1) * inner), thr.copyOfRange(t * inner, (t + 1) * inner), leaf.copyOfRange(t * nl, (t + 1) * nl), false, 0.0)
            IntStream.range(0, rows.size).parallel().forEach { z[rows[it]] += one.p(d.x[rows[it]]!!) } }
        return NcTrees("Gradient Boosting", "Árvores em sequência", depth, feat, thr, leaf, true, b0) }
    fun forest(d: NcData, rows: IntArray, bins: Bins, rnd: Random, trees: Int = 80, depth: Int = 7, up: (Int) -> Boolean = { d.y[it] > 0 }): NcTrees { val inner = (1 shl depth) - 1; val nl = 1 shl depth
        val feat = IntArray(trees * inner); val thr = DoubleArray(trees * inner); val leaf = DoubleArray(trees * nl); val g = DoubleArray(d.n); val h = DoubleArray(d.n); val node = IntArray(d.n)
        for (t in 0 until trees) { java.util.Arrays.fill(g, 0.0); java.util.Arrays.fill(h, 0.0); val pick = HashSet<Int>()
            repeat(min(200_000, rows.size)) { val r = rows[rnd.nextInt(rows.size)]; g[r] -= if (up(r)) 1.0 else 0.0; h[r] += 1.0; pick += r }
            val fs = (0 until NcFeatures.N).shuffled(rnd).take(16).toIntArray(); tree(bins, pick.toIntArray(), g, h, depth, fs, 20.0, 400.0, 1.0, feat, thr, leaf, t * inner, t * nl, node)
            for (q in 0 until nl) if (leaf[t * nl + q] == 0.0) leaf[t * nl + q] = 0.5 }          // an empty leaf says one half
        return NcTrees("Random Forest", "Floresta de árvores", depth, feat, thr, leaf, false, 0.0) }
}

private class NcFold(val pack: NcPack, val ps: Array<DoubleArray?>, val pn: DoubleArray, val stP: DoubleArray, val q99: Double)

fun nextCandleLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val symbol = args[2]; val obj = args[3]; val cost = args.getOrNull(6)?.toDouble() ?: 6.4; val sec = args.getOrNull(7)
    val d = NcData(candles); val n = d.n; val us = Locale.US; val rnd = Random(7)
    fun idx(date: String) = candles.indexOfFirst { it.openTime >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    fun day(i: Int) = Instant.ofEpochMilli(candles[min(i, n - 1)].openTime).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun fm(v: Double, k: Int = 2) = if (v.isNaN()) "–" else String.format(us, "%.${k}f", v)
    fun pc(v: Double, k: Int = 1) = if (v.isNaN()) "–" else String.format(us, "%.${k}f%%", 100 * v)
    fun sg(v: Double, k: Int = 2) = if (v.isNaN()) "–" else String.format(us, "%+.${k}f", v)
    val PURGE = 60

    fun fit(trA: Int, trB: Int, stA: Int, stB: Int): NcFold {
        val tr = d.rows(trA, trB - PURGE, true); val trAll = d.rows(trA, trB - PURGE, false); val bins = NcTrain.Bins(d, tr, rnd); val ms = ArrayList<NcModel>()
        ms += NcTrain.logit("Regressão logística", "Linear", d, tr, IntArray(NcFeatures.N) { it }, { d.y[it] > 0 })
        ms += NcTrain.boosting(d, tr, bins, rnd); ms += NcTrain.forest(d, tr, bins, rnd)
        val tabs = listOf("Markov" to "Transições das 3 últimas velas", "Momentum" to "Continuação do movimento", "Reversão à média" to "Distância da média e RSI", "Regime de volatilidade" to "Volatilidade × última vela", "Sequência de velas" to "Padrões de candle")
        for (k in tabs.indices) { val t = NcTable(tabs[k].first, tabs[k].second, k, IntArray(NcTable.sizes[k]), IntArray(NcTable.sizes[k])); for (r in tr) t.learn(d.x[r]!!, d.y[r] > 0); ms += t }
        val nbys = NcPack.BAYES_IDX.size * (NcPack.BAYES_EDGES.size + 1); val by = NcBayes("Bayes", NcPack.BAYES_IDX, NcPack.BAYES_EDGES, IntArray(nbys), IntArray(nbys)); for (r in tr) by.learn(d.x[r]!!, d.y[r] > 0); ms += by
        val neutral = NcTrain.logit("Neutra", "Neutra", d, trAll, intArrayOf(6, 17, 14, 21, 28, 22, 23, 24), { d.y[it].toInt() == 0 })
        val ps = arrayOfNulls<DoubleArray>(n); val pn = DoubleArray(n)
        IntStream.range(stA, n).parallel().forEach { i -> val x = d.x[i] ?: return@forEach; ps[i] = DoubleArray(ms.size) { ms[it].p(x) }; pn[i] = neutral.p(x) }
        // fusion: logistic regression over the models' log-odds, fit on the stacking period (after the training period)
        val st = d.rows(stA, stB - PURGE, true); val lg = arrayOfNulls<DoubleArray>(n); for (r in st) lg[r] = DoubleArray(ms.size) { ncLogit(ps[r]!![it]) }
        val stack = NcTrain.logit("", "", d, st, IntArray(ms.size) { it }, { d.y[it] > 0 }, { lg[it]!! }, std = false, iters = 400, l2 = 1e-3)
        val mag = Array(NcMagnitude.CELLS) { ArrayList<Int>() }; for (r in trAll) mag[NcMagnitude.key(d.x[r]!!)] += r
        fun qq(v: List<Double>, p: Double) = v[((v.size - 1) * p).toInt()]
        val cells: Array<DoubleArray> = Array(NcMagnitude.CELLS) { k -> val l = mag[k]
            if (l.size < 50) DoubleArray(7) else { val bd = l.map { abs(candles[it + 1].close - candles[it + 1].open) / d.atr[it] }.sorted(); val g = l.map { (candles[it + 1].high - candles[it + 1].low) / d.atr[it] }.sorted()
                doubleArrayOf(l.size.toDouble(), qq(bd, 0.2), qq(bd, 0.5), qq(bd, 0.8), qq(g, 0.2), qq(g, 0.5), qq(g, 0.8)) } }
        // static or dynamic weights: the lower log loss on the stacking period, replayed in order
        fun replay(dyn: Boolean, a: Int, b: Int): Triple<Double, DoubleArray, DoubleArray> { val nc = NextCandle(NcPack(symbol, "", ms, neutral, stack.w, stack.b, 1.0, 0.0, dyn, 1.0, NcMagnitude(cells), true)); var ll = 0.0; var m = 0; val p = DoubleArray(n) { Double.NaN }; val sd = DoubleArray(n)
            for (i in a until b) { val q = ps[i] ?: continue; val (f, s) = nc.fuse(q); p[i] = f; sd[i] = s; if (d.y[i].toInt() != 0) { ll -= ln((if (d.y[i] > 0) f else 1 - f).coerceIn(1e-6, 1.0)); m++; nc.observe(q, d.y[i] > 0) } }; return Triple(ll / m, p, sd) }
        val s0 = replay(false, stA, stB - PURGE); val s1 = replay(true, stA, stB - PURGE); val dyn = s1.first < s0.first; val best = if (dyn) s1 else s0; val sds = st.map { best.third[it] }.sorted()
        // Platt calibration of the fused log-odds on the same period, and the confidence bands from the calibrated distance to one half
        val zz = arrayOfNulls<DoubleArray>(n); for (r in st) zz[r] = doubleArrayOf(ncLogit(best.second[r]))
        val cal = NcTrain.logit("", "", d, st, intArrayOf(0), { d.y[it] > 0 }, { zz[it]!! }, std = false, iters = 400, l2 = 0.0)
        val eg = st.map { abs(ncSigmoid(cal.w[0] * zz[it]!![0] + cal.b) - 0.5) }.sorted()
        return NcFold(NcPack(symbol, "treino ${day(trA)} a ${day(trB - 1)}, fusão ${day(stA)} a ${day(stB - 1)}", ms, neutral, stack.w, stack.b, cal.w[0], cal.b, dyn, sds[(sds.size * 0.8).toInt()], NcMagnitude(cells), true, eg[eg.size / 2], eg[(eg.size * 0.85).toInt()], eg[(eg.size * 0.95).toInt()]), ps, pn,
            DoubleArray(n) { if (best.second[it].isNaN()) Double.NaN else ncSigmoid(cal.w[0] * ncLogit(best.second[it]) + cal.b) }, eg[(eg.size * 0.99).toInt()])
    }

    class Eval(val f: NcFold, a: Int, b: Int) { val nc = NextCandle(f.pack); val idx = ArrayList<Int>(); val up = ArrayList<Double>(); val dn = ArrayList<Double>(); val ne = ArrayList<Double>(); val call = ArrayList<Int>(); val pd = ArrayList<Double>(); val unc = ArrayList<Boolean>()
        init { for (i in a until b) { val q = f.ps[i] ?: continue; val (p, sdv) = nc.fuse(q); val pn = f.pn[i]; val u = (1 - pn) * p; val dw = (1 - pn) * (1 - p)
            idx += i; up += u; dn += dw; ne += pn; pd += p; unc += sdv > f.pack.disagree; call += if (pn >= max(u, dw)) 0 else if (abs(p - 0.5) < NextCandle.MIN_EDGE) 0 else if (p > 0.5) 1 else -1
            if (d.y[i].toInt() != 0) nc.observe(q, d.y[i] > 0) } }
        val m get() = idx.size; fun y(k: Int) = d.y[idx[k]].toInt()
        val conf = Array(3) { IntArray(3) }; init { for (k in 0 until m) conf[y(k) + 1][call[k] + 1]++ }          // [real][previsto], order venda, neutra, compra
        val acc get() = (0..2).sumOf { conf[it][it] }.toDouble() / m
        fun recall(c: Int) = conf[c][c].toDouble() / max(1, conf[c].sum()); fun precision(c: Int) = conf[c][c].toDouble() / max(1, (0..2).sumOf { conf[it][c] })
        fun f1(c: Int) = (precision(c) + recall(c)).let { if (it == 0.0) 0.0 else 2 * precision(c) * recall(c) / it }
        val balanced get() = (0..2).sumOf { recall(it) } / 3
        val brier get() = (0 until m).sumOf { k -> val yy = y(k); (up[k] - (if (yy > 0) 1 else 0)).let { it * it } + (dn[k] - (if (yy < 0) 1 else 0)).let { it * it } + (ne[k] - (if (yy == 0) 1 else 0)).let { it * it } } / m
        val logloss get() = -(0 until m).sumOf { k -> ln((when (y(k)) { 1 -> up[k]; -1 -> dn[k]; else -> ne[k] }).coerceIn(1e-6, 1.0)) } / m
        /** Directional: among the forecasts with a side whose candle was not neutral. */
        fun dir(pred: (Int) -> Boolean = { true }): Pair<Int, Double> { var c = 0; var h = 0; for (k in 0 until m) { if (call[k] == 0 || y(k) == 0 || !pred(k)) continue; c++; if (call[k] == y(k)) h++ }; return c to (if (c == 0) Double.NaN else h.toDouble() / c) }
        /** Mean signed body of the predicted candle following the call, in price, before cost. */
        fun gross(): Pair<Int, Double> { var c = 0; var s = 0.0; for (k in 0 until m) { if (call[k] == 0) continue; c++; s += call[k] * (candles[idx[k] + 1].close - candles[idx[k] + 1].open) }; return c to s / max(1, c) }
    }
    fun se(p: Double, c: Int) = if (c == 0) Double.NaN else sqrt(p * (1 - p) / c)

    val folds = listOf(listOf("2025-01-01", "2025-07-01", "2025-10-01", "2026-01-01"), listOf("2025-01-01", "2026-01-01", "2026-04-01", "2026-07-01"), listOf("2025-01-01", "2026-01-01", "2026-07-01", "2099-01-01"))
    out("# NEXT CANDLE PREDICTION — laboratório ($symbol)"); out()
    out("Escrito inteiro por `Backtest nextcandle`. Candles M1 reais de ${day(0)} a ${day(n - 1)} (${n} velas). Alvo: a vela seguinte fecha acima da abertura (COMPRA), abaixo (VENDA) ou com corpo menor que ${(NcFeatures.NEUTRAL * 100).toInt()}% do ATR (NEUTRA). As variáveis usam só as ${NcFeatures.WINDOW} velas até a vela atual; ${PURGE} velas são descartadas entre os períodos. Nenhum dado futuro entra em treino, fusão ou previsão."); out()
    out("## 1. Validação walk-forward"); out(); out("| Dobra | Treino | Fusão | Teste | Previsões com lado | Acerto da direção (± EP) | Log loss | Log loss da frequência | Pesos |"); out("|---|---|---|---|---|---|---|---|---|")
    var last: Eval? = null; var lastTest = 0
    for ((k, fd) in folds.withIndex()) { val a = max(NcFeatures.WINDOW, idx(fd[0])); val b = idx(fd[1]); val c = idx(fd[2]); val e = min(n - 1, idx(fd[3])); if (e - c < 5000) continue
        val f = fit(a, b, b, c); val ev = Eval(f, c, e); val (dc, da) = ev.dir(); val fr = DoubleArray(3); for (q in 0 until ev.m) fr[ev.y(q) + 1] += 1.0 / ev.m
        out("| ${k + 1} | ${day(a)} a ${day(b - 1)} | ${day(b)} a ${day(c - 1)} | ${day(c)} a ${day(e - 1)} | $dc | ${pc(da)} ± ${pc(se(da, dc))} | ${fm(ev.logloss, 4)} | ${fm(-fr.sumOf { if (it > 0) it * ln(it) else 0.0 }, 4)} | ${if (f.pack.dynamic) "dinâmicos" else "fixos"} |")
        last = ev; lastTest = c }
    val ev = last!!; val pack = ev.f.pack; out(); out("A última dobra é a que vai para o aplicativo. Tudo abaixo é o período de teste dela (${day(lastTest)} a ${day(n - 1)}), que nenhum modelo nem a fusão viram.")
    out()
    // ---- benchmarks ----
    val m = ev.m; val fr = DoubleArray(3); for (q in 0 until m) fr[ev.y(q) + 1] += 1.0 / m; val maj = fr.max(); val freqAcc = fr.sumOf { it * it }
    var perC = 0; var perH = 0; var per3 = 0; for (q in 0 until m) { val i = ev.idx[q]; val prev = NcFeatures.label(candles[i], d.atr[i]); if (prev == ev.y(q)) per3++; if (prev != 0 && ev.y(q) != 0) { perC++; if (prev == ev.y(q)) perH++ } }
    val perDir = perH.toDouble() / max(1, perC); val (dc, da) = ev.dir(); val dse = se(da, dc); val llFreq = -fr.sumOf { if (it > 0) it * ln(it) else 0.0 }; val brFreq = fr.sumOf { it * (1 - it) }
    val bestBench = max(0.5, max(perDir, 1 - perDir)); val useful = da - bestBench > 2 * dse && ev.logloss < llFreq
    out("## 2. Resultado no teste"); out(); out("| Medida | Motor | Referência simples |"); out("|---|---|---|")
    out("| Acerto das 3 classes (accuracy) | ${pc(ev.acc)} | classe majoritária ${pc(maj)} · sorteio pela frequência ${pc(freqAcc)} · repetir a vela anterior ${pc(per3.toDouble() / m)} |")
    out("| Balanced accuracy | ${pc(ev.balanced)} | 33,3% (sempre a mesma classe) |")
    out("| Acerto da direção (previsões com lado, vela não neutra) | ${pc(da)} ± ${pc(dse)} em $dc | moeda 50% · repetir a vela anterior ${pc(perDir)} · inverter a vela anterior ${pc(1 - perDir)} |")
    out("| Brier (3 classes) | ${fm(ev.brier, 4)} | frequência histórica ${fm(brFreq, 4)} |"); out("| Log loss (3 classes) | ${fm(ev.logloss, 4)} | frequência histórica ${fm(llFreq, 4)} |")
    out(); out("Frequência real das classes no teste: VENDA ${pc(fr[0])}, NEUTRA ${pc(fr[1])}, COMPRA ${pc(fr[2])}."); out()
    val names = listOf("VENDA", "NEUTRA", "COMPRA")
    out("| Classe | Precision | Recall | F1 |"); out("|---|---|---|---|"); for (c in listOf(2, 0, 1)) out("| ${names[c]} | ${pc(ev.precision(c))} | ${pc(ev.recall(c))} | ${fm(ev.f1(c), 3)} |"); out()
    out("Matriz de confusão (linhas = o que a vela fez, colunas = o que foi previsto):"); out(); out("| Real \\ Previsto | VENDA | NEUTRA | COMPRA |"); out("|---|---|---|---|"); for (c in 0..2) out("| ${names[c]} | ${ev.conf[c][0]} | ${ev.conf[c][1]} | ${ev.conf[c][2]} |"); out()
    val (gc, gg) = ev.gross()
    out("**Veredito:** ${if (useful) "a direção prevista acertou ${sg((da - bestBench) * 100, 1)} pontos percentuais acima da melhor referência simples, mais de 2 erros-padrão, e o log loss ficou abaixo do da frequência histórica: há vantagem estatística fora da amostra." else "a previsão NÃO demonstrou vantagem estatística fora da amostra sobre as referências simples (diferença de ${sg((da - bestBench) * 100, 1)} pp para a melhor delas, erro-padrão ${fm(dse * 100, 1)} pp; log loss ${fm(ev.logloss, 4)} contra ${fm(llFreq, 4)})."} Seguir cada previsão com lado rendeu em média ${sg(gg)} por vela antes do custo ($gc previsões); o custo de uma operação é ${fm(cost)}. ${if (gg > cost) "" else "**A vantagem, quando existe, é menor que o custo: a previsão não é um sinal de entrada.**"}"); out()
    // ---- calibration ----
    out("## 3. Calibração da chance de COMPRA (entre velas não neutras)"); out(); out("| Chance prevista | Previsões | Chance média prevista | COMPRA realizada |"); out("|---|---|---|---|")
    val cal = ArrayList<DoubleArray>(); val edges = doubleArrayOf(0.0, 0.42, 0.45, 0.47, 0.49, 0.51, 0.53, 0.55, 0.58, 1.01)
    for (b in 0 until edges.size - 1) { var c = 0; var sp = 0.0; var h = 0; for (q in 0 until m) { if (ev.y(q) == 0 || ev.pd[q] < edges[b] || ev.pd[q] >= edges[b + 1]) continue; c++; sp += ev.pd[q]; if (ev.y(q) > 0) h++ }
        if (c > 0) { cal += doubleArrayOf(sp / c, h.toDouble() / c, c.toDouble()); out("| ${pc(edges[b], 0)} a ${pc(min(1.0, edges[b + 1]), 0)} | $c | ${pc(sp / c)} | ${pc(h.toDouble() / c)} |") } }
    val calErr = cal.sumOf { abs(it[0] - it[1]) * it[2] } / cal.sumOf { it[2] }; out(); out("Erro médio de calibração: ${fm(calErr * 100, 2)} pp."); out()
    // ---- slices ----
    val lines = ArrayList<Pair<String, String>>()
    fun slice(title: String, labels: List<String>, key: (Int) -> Int): List<String> { out("### $title"); out(); out("| Recorte | Previsões com lado | Acerto da direção (± EP) |"); out("|---|---|---|"); val res = ArrayList<String>()
        for (b in labels.indices) { val (c, a) = ev.dir { key(it) == b }; out("| ${labels[b]} | $c | ${pc(a)} ± ${pc(se(a, c))} |"); res += "${labels[b]}: ${pc(a)} ± ${pc(se(a, c))} ($c)" }; out(); return res }
    out("## 4. Por confiança, regime, horário e modelo"); out()
    val byConf = slice("Confiança (faixas definidas no período de fusão: mediana, 85º e 95º percentil da distância de 50%)", listOf("BAIXA", "MODERADA", "ALTA", "MUITO ALTA")) { k -> abs(ev.pd[k] - 0.5).let { if (it >= pack.confTop) 3 else if (it >= pack.confHigh) 2 else if (it >= pack.confMid) 1 else 0 } }
    val byDiv = slice("Divergência entre modelos", listOf("modelos próximos", "modelos divergem (acima do 80º percentil)")) { k -> if (ev.unc[k]) 1 else 0 }
    val divHurts = ev.dir { ev.unc[it] }.second < ev.dir { !ev.unc[it] }.second
    out(if (divHurts) "Quando os modelos divergem o acerto cai: o aplicativo mostra INCERTEZA ELEVADA." else "Medido: quando os modelos divergem o acerto NÃO cai (os modelos de árvore se afastam das tabelas justamente quando têm mais informação). Por isso a divergência é mostrada como indicador à parte e não rebaixa a confiança."); out()
    val byReg = slice("Regime de volatilidade", listOf("baixa", "normal-baixa", "normal-alta", "elevada")) { k -> d.x[ev.idx[k]]!![17].let { if (it > 0.3) 3 else if (it > 0) 2 else if (it > -0.3) 1 else 0 } }
    val byHour = slice("Horário (UTC)", listOf("00–04h", "04–08h", "08–12h", "12–16h", "16–20h", "20–24h")) { k -> ((candles[ev.idx[k]].openTime / 3_600_000) % 24 / 4).toInt() }
    out("### Cada modelo sozinho"); out(); out("| Modelo | Tipo | Acerto da direção | Log loss (moeda = 0,6931) | Peso na fusão |"); out("|---|---|---|---|---|"); val byModel = ArrayList<String>()
    for (k in pack.models.indices) { var c = 0; var h = 0; var ll = 0.0; for (q in 0 until m) { if (ev.y(q) == 0) continue; val p = ev.f.ps[ev.idx[q]]!![k]; c++; if ((p > 0.5) == (ev.y(q) > 0)) h++; ll -= ln((if (ev.y(q) > 0) p else 1 - p).coerceIn(1e-6, 1.0)) }
        out("| ${pack.models[k].name} | ${pack.models[k].kind} | ${pc(h.toDouble() / c)} | ${fm(ll / c, 4)} | ${sg(pack.stackW[k])} |"); byModel += "${pack.models[k].name}: ${pc(h.toDouble() / c)} · log loss ${fm(ll / c, 4)} · peso ${sg(pack.stackW[k])}" }
    out(); out("XGBoost não foi usado: o Gradient Boosting acima é a implementação própria, do mesmo tipo (árvores em sequência sobre o gradiente), que roda no celular sem biblioteca nativa. Pesos da fusão: regressão logística sobre os log-odds dos modelos, ajustada no período de fusão; ${if (pack.dynamic) "o fator dinâmico (log loss das últimas 300 velas de cada modelo) reduziu o log loss no período de fusão e está ligado" else "o fator dinâmico não reduziu o log loss no período de fusão e ficou desligado"}. INCERTEZA ELEVADA = desvio entre os modelos acima de ${fm(pack.disagree, 3)} (80º percentil do período de fusão)."); out()
    // ---- magnitude ----
    var inB = 0; var inR = 0; var mc = 0; for (q in 0 until m) { val i = ev.idx[q]; val row = pack.magnitude.row(d.x[i]!!); if (row[0] < 200) continue; mc++; val b = abs(candles[i + 1].close - candles[i + 1].open) / d.atr[i]; val g = (candles[i + 1].high - candles[i + 1].low) / d.atr[i]; if (b >= row[1] && b <= row[3]) inB++; if (g >= row[4] && g <= row[6]) inR++ }
    out("## 5. Amplitude"); out(); out("Faixa de 20% a 80% do corpo e da amplitude da vela seguinte, por regime de volatilidade × amplitude da vela atual (tabela do treino). No teste, o corpo caiu dentro da faixa em ${pc(inB.toDouble() / max(1, mc))} das velas e a amplitude em ${pc(inR.toDouble() / max(1, mc))} (o esperado para uma faixa de 20% a 80% é 60%)."); out()
    // ---- horizons, from 1-second data ----
    val horizon = ArrayList<String>()
    if (sec != null && File(sec).exists()) { out("## 6. Momento da previsão (dados de 1 segundo)"); out()
        val at = HashMap<Long, Int>(); for (i in 0 until n) at[candles[i].openTime] = i
        val snaps = intArrayOf(15, 40, 57); val cnt = IntArray(4); val hit = IntArray(4); var cur = -1L; var o = 0.0; var h = 0.0; var l = 0.0; var v = 0.0; var tb = 0.0; var tr = 0.0; var k = 0
        fun probe(s: Int, part: Candle?, i: Int) { val yy = d.y[i].toInt(); if (yy == 0) return; val x = if (part == null) d.x[i] else NcFeatures.of(candles.subList(i - NcFeatures.WINDOW, i) + part, NcFeatures.WINDOW, (snaps[s] + 1) / 60.0); x ?: return
            val p = NextCandle(pack).fuse(DoubleArray(pack.models.size) { pack.models[it].p(x) }).first; if (abs(p - 0.5) < NextCandle.MIN_EDGE) return; cnt[s]++; if ((p > 0.5) == (yy > 0)) hit[s]++ }
        File(sec).useLines { ls -> for (ln in ls.drop(1)) { val p = ln.split(','); val t = p[0].toLong(); val mn = t / 60_000 * 60_000; val s = ((t - mn) / 1000).toInt()
            if (mn != cur) { cur = mn; o = p[1].toDouble(); h = o; l = o; v = 0.0; tb = 0.0; tr = 0.0 }
            h = max(h, p[2].toDouble()); l = min(l, p[3].toDouble()); v += p[5].toDouble(); tr += p[6].toDouble(); tb += p[7].toDouble()
            val i = at[mn] ?: continue; if (i < lastTest || i >= n - 1 || d.x[i] == null) continue
            k = snaps.indexOf(s); if (k >= 0) probe(k, Candle(mn, o, h, l, p[4].toDouble(), v, tr, tb), i); if (s == 59) probe(3, null, i) } }
        out("| Momento | Segundo da vela atual | Previsões com lado | Acerto da direção (± EP) |"); out("|---|---|---|---|")
        val nm = listOf("ANTECIPADA" to "15", "AO VIVO" to "40", "FINAL" to "57", "vela fechada (referência)" to "60")
        for (s in 0..3) { val a = hit[s].toDouble() / max(1, cnt[s]); out("| ${nm[s].first} | ${nm[s].second} | ${cnt[s]} | ${pc(a)} ± ${pc(se(a, cnt[s]))} |"); horizon += "${nm[s].first} (${nm[s].second}s): ${pc(a)} ± ${pc(se(a, cnt[s]))} (${cnt[s]})" }
        out(); out("A vela em formação entra nos modelos como se fechasse naquele segundo, com volume e negócios escalados para o minuto inteiro. Fusão com pesos fixos nesta medida."); out() }
    // ---- does any slice pay the cost? chosen on the fusion period, judged on the test ----
    out("## 8. Onde seguir a previsão pagaria o custo"); out()
    out("Entrada na abertura da vela prevista, saída no fechamento dela (1 vela) ou das seguintes (2, 3 velas). Recortes por confiança e volatilidade. Um recorte só é **selecionado** pelo período de fusão (bruto médio acima do custo de ${fm(cost)} com mais de 2 erros-padrão); o teste diz se a seleção se sustenta. Com 2 e 3 velas as operações se sobrepõem, então o erro-padrão é otimista."); out()
    out("| Confiança | Volatilidade | Velas | Fusão: n | Fusão: bruto | Teste: n | Teste: acerto | Teste: bruto ± EP | Líquido no teste | Selecionado | Confirmou |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
    val payLines = ArrayList<String>(); val edgeCells = ArrayList<DoubleArray>(); val stA = idx(folds.last()[1]); val stB = idx(folds.last()[2]) - PURGE
    class Agg { var c = 0; var s = 0.0; var s2 = 0.0; var h = 0; fun add(v: Double) { c++; s += v; s2 += v * v; if (v > 0) h++ }; val mean get() = if (c == 0) Double.NaN else s / c; val se get() = if (c < 2) Double.NaN else sqrt(max(0.0, s2 / c - mean * mean) / c) }
    val tiers = listOf("MODERADA ou mais" to pack.confMid, "ALTA ou mais" to pack.confHigh, "MUITO ALTA" to pack.confTop, "1% mais forte" to ev.f.q99)
    for ((tn, tv) in tiers) for (rg in 0..1) for (hold in 1..3) { val fu = Agg(); val te = Agg()
        fun one(i: Int, p: Double, pn: Double, g: Agg) { if (p.isNaN() || abs(p - 0.5) < tv || i + hold >= n) return; val x = d.x[i] ?: return; if (rg == 1 && x[17] <= 0.3) return
            if (pn >= (1 - pn) * max(p, 1 - p)) return; if (candles[i + hold].openTime - candles[i].openTime != hold * 60_000L) return
            g.add((if (p > 0.5) 1 else -1) * (candles[i + hold].close - candles[i + 1].open)) }
        for (i in stA until stB) one(i, ev.f.stP[i], ev.f.pn[i], fu); for (q in 0 until m) one(ev.idx[q], ev.pd[q], ev.ne[q], te)
        val sel = fu.c >= 300 && fu.mean - cost > 2 * fu.se; val ok = sel && te.c >= 100 && te.mean - cost > 0
        out("| $tn | ${if (rg == 1) "elevada" else "todas"} | $hold | ${fu.c} | ${sg(fu.mean)} | ${te.c} | ${pc(te.h.toDouble() / max(1, te.c))} | ${sg(te.mean)} ± ${fm(te.se)} | ${sg(te.mean - cost)} | ${if (sel) "sim" else "não"} | ${if (!sel) "–" else if (ok) "sim" else "não"} |")
        if (hold == 1 && rg == 0) payLines += "$tn: bruto ${sg(te.mean)} por vela, líquido ${sg(te.mean - cost)} (${te.c} previsões, acerto ${pc(te.h.toDouble() / max(1, te.c))})"
        if (ok) edgeCells += doubleArrayOf(tv, rg.toDouble(), hold.toDouble(), te.mean - cost, te.c.toDouble()) }
    out(); out(if (edgeCells.isEmpty()) "**Nenhum recorte selecionado na fusão pagou o custo no teste.** A previsão informa o lado mais provável, mas não paga uma operação por si só." else "**${edgeCells.size} recorte(s) selecionados na fusão continuaram acima do custo no teste.**"); out()
    // ---- a trade that rides the forecast: in on a strong call, out when the forecast stops agreeing ----
    out("## 9. Operação guiada pela previsão"); out()
    out("Entra na abertura da vela seguinte a uma previsão forte; a cada vela fechada, continua enquanto a nova previsão mantém o lado (regra A) ou enquanto não aparece previsão contrária de confiança MODERADA ou mais (regra B); sai no fechamento, no máximo em 30 velas. Uma operação por vez, um custo de ${fm(cost)} por operação. \"ATR mínimo\" = só entra quando a amplitude média das últimas 14 velas é pelo menos esse valor (5, 8 e 12 vezes o custo)."); out()
    out("| Entrada | ATR mínimo | Saída | Fusão: n | Fusão: líquido | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido |"); out("|---|---|---|---|---|---|---|---|---|---|")
    val rideLines = ArrayList<String>(); var rideBest: DoubleArray? = null; var rideDef: DoubleArray? = null; var rideDefFu = -Double.MAX_VALUE
    for ((tn, tv) in tiers.drop(1)) for (ak in listOf(0.0, 5.0, 8.0, 12.0)) for (rule in 0..1) { val res = Array(2) { Agg() }; val bars = IntArray(2); val wins = IntArray(2)
        fun run(which: Int, from: Int, to: Int, pAt: (Int) -> Double) { var i = from
            while (i < to - 32) { val p = pAt(i); if (p.isNaN() || abs(p - 0.5) < tv || d.x[i] == null || d.atr[i] < ak * cost) { i++; continue }; val sd = if (p > 0.5) 1 else -1; val entry = candles[i + 1].open; var j = i + 1
                while (j < i + 30) { if (candles[j + 1].openTime - candles[j].openTime != 60_000L) break; val q = pAt(j); if (q.isNaN()) break; val qs = if (q > 0.5) 1 else -1
                    if (rule == 0 && qs != sd) break; if (rule == 1 && qs != sd && abs(q - 0.5) >= pack.confMid) break; j++ }
                val g = sd * (candles[j].close - entry); res[which].add(g - cost); bars[which] += j - i; if (g - cost > 0) wins[which]++; i = j } }
        val pTest = DoubleArray(n) { Double.NaN }; for (q in 0 until m) pTest[ev.idx[q]] = ev.pd[q]
        run(0, stA, stB) { ev.f.stP[it] }; run(1, lastTest, n - 1) { pTest[it] }
        val te = res[1]; val fu = res[0]
        out("| $tn | ${if (ak == 0.0) "–" else fm(ak * cost, 0)} | ${if (rule == 0) "A" else "B"} | ${fu.c} | ${sg(fu.mean)} | ${te.c} | ${fm(bars[1].toDouble() / max(1, te.c), 1)} | ${pc(wins[1].toDouble() / max(1, te.c))} | ${sg(te.mean + cost)} ± ${fm(te.se)} | ${sg(te.mean)} |")
        if (ak == 0.0) rideLines += "$tn, regra ${if (rule == 0) "A" else "B"}: líquido ${sg(te.mean)} por operação (${te.c} operações, ${fm(bars[1].toDouble() / max(1, te.c), 1)} velas, ganhou ${pc(wins[1].toDouble() / max(1, te.c))})"
        if (ak == 0.0 && tv <= pack.confTop && fu.c >= 300 && fu.mean > rideDefFu) { rideDefFu = fu.mean; rideDef = doubleArrayOf(tv, rule.toDouble(), 0.0, te.mean, te.c.toDouble(), bars[1].toDouble() / max(1, te.c), wins[1].toDouble() / max(1, te.c)) }
        if (fu.c >= 300 && fu.mean > 2 * fu.se && te.c >= 100 && te.mean > 2 * te.se && (rideBest == null || te.mean * te.c > rideBest!![3] * rideBest!![4])) rideBest = doubleArrayOf(tv, rule.toDouble(), ak * cost, te.mean, te.c.toDouble(), bars[1].toDouble() / te.c, wins[1].toDouble() / te.c) }
    out(); out(if (rideBest == null) "**Nenhuma regra ficou acima do custo na fusão e no teste ao mesmo tempo.**" else "**Uma regra ficou acima do custo, com mais de 2 erros-padrão, na fusão e no teste.**"); out()
    // ---- triple barrier: a model trained on what a trade with a stop and a target would have done ----
    out("## 10. Operação com stop e alvo (rótulo de tripla barreira)"); out()
    out("Método de rotulagem por tripla barreira com filtro de confiança (meta-labeling), reimplementado aqui: para cada vela, simula-se uma operação aberta na vela seguinte com alvo e stop a `b` × ATR e limite de `H` velas; um Gradient Boosting aprende, no período de treino, qual barreira é tocada primeiro. Na mesma vela, stop e alvo juntos contam como stop. A confiança mínima é escolhida no período de fusão; o teste julga. Uma operação por vez."); out()
    out("| b × ATR | H | Confiança mínima | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Selecionado | Confirmou |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
    val ppBy = HashMap<Int, DoubleArray>(); val egBy = HashMap<Int, List<Double>>(); val mdBy = HashMap<Int, NcTrees>()
    val tbLines = ArrayList<String>(); var tbBest: DoubleArray? = null; var tbModel: NcTrees? = null; var tbDef: DoubleArray? = null; var tbDefModel: NcTrees? = null; var tbDefFu = -Double.MAX_VALUE
    run { val trA = max(NcFeatures.WINDOW, idx(folds.last()[0])); val trB = idx(folds.last()[1])
        for ((bm, hz) in listOf(1.5 to 15, 2.5 to 30, 4.0 to 60)) {
            val pl = DoubleArray(n) { Double.NaN }; val ps = DoubleArray(n) { Double.NaN }; val hl = IntArray(n); val hs = IntArray(n); val lab = ByteArray(n) { 9 }
            IntStream.range(NcFeatures.WINDOW, n - hz - 1).parallel().forEach { i -> if (d.x[i] == null) return@forEach; if (candles[i + hz].openTime - candles[i].openTime != hz * 60_000L) return@forEach
                val e = candles[i + 1].open; val w = bm * d.atr[i]; var rl = Double.NaN; var rs = Double.NaN; var first = 0
                for (j in i + 1..i + hz) { val k = candles[j]
                    if (rl.isNaN()) { if (k.low <= e - w) { rl = -w; hl[i] = j - i } else if (k.high >= e + w) { rl = w; hl[i] = j - i } }
                    if (rs.isNaN()) { if (k.high >= e + w) { rs = -w; hs[i] = j - i } else if (k.low <= e - w) { rs = w; hs[i] = j - i } }
                    if (first == 0) { val upHit = k.high >= e + w; val dnHit = k.low <= e - w; if (upHit && !dnHit) first = 1 else if (dnHit && !upHit) first = -1 else if (upHit && dnHit) first = if (k.close >= k.open) 1 else -1 }
                    if (!rl.isNaN() && !rs.isNaN()) break }
                val last = candles[i + hz].close; if (rl.isNaN()) { rl = last - e; hl[i] = hz }; if (rs.isNaN()) { rs = e - last; hs[i] = hz }
                pl[i] = rl; ps[i] = rs; lab[i] = (if (first != 0) first else if (last > e) 1 else -1).toByte() }
            val tr = (trA until trB - PURGE - hz).filter { lab[it].toInt() != 9 }.toIntArray(); val bins = NcTrain.Bins(d, tr, rnd)
            val model = NcTrain.boosting(d, tr, bins, rnd, up = { lab[it] > 0 }); val pp = DoubleArray(n) { Double.NaN }
            IntStream.range(stA, n).parallel().forEach { i -> val x = d.x[i]; if (x != null && lab[i].toInt() != 9) pp[i] = model.p(x) }
            val eg = (stA until stB - hz).filter { !pp[it].isNaN() }.map { abs(pp[it] - 0.5) }.sorted()
            ppBy[hz] = pp; egBy[hz] = eg; mdBy[hz] = model
            for (qt in listOf(0.80, 0.90, 0.95, 0.98)) { val thr = eg[(eg.size * qt).toInt()]
                fun sim(a: Int, b: Int): Triple<Agg, Int, Int> { val g = Agg(); var i = a; var bars = 0; var w = 0
                    while (i < b) { val p = pp[i]; if (p.isNaN() || abs(p - 0.5) < thr) { i++; continue }; val long = p > 0.5; val r = if (long) pl[i] else ps[i]; val hb = if (long) hl[i] else hs[i]; g.add(r - cost); bars += hb; if (r - cost > 0) w++; i += max(1, hb) }; return Triple(g, bars, w) }
                val (fu, _, _) = sim(stA, stB - hz); val (te, tb, tw) = sim(lastTest, n - hz - 1)
                val sel = fu.c >= 200 && fu.mean > 2 * fu.se; val ok = sel && te.c >= 100 && te.mean > 0
                out("| ${fm(bm, 1)} | $hz | ${pc(0.5 + thr)} (${(qt * 100).toInt()}º percentil) | ${fu.c} | ${sg(fu.mean)} ± ${fm(fu.se)} | ${te.c} | ${pc(tw.toDouble() / max(1, te.c))} | ${sg(te.mean + cost)} ± ${fm(te.se)} | ${sg(te.mean)} | ${if (sel) "sim" else "não"} | ${if (!sel) "–" else if (ok) "sim" else "não"} |")
                val row = doubleArrayOf(bm, hz.toDouble(), thr, te.mean, te.c.toDouble(), tb.toDouble() / max(1, te.c), tw.toDouble() / max(1, te.c))
                tbLines += "alvo e stop ${fm(bm, 1)}×ATR, até $hz velas, confiança ${pc(0.5 + thr)}: líquido ${sg(te.mean)} por operação (${te.c} operações, ganhou ${pc(tw.toDouble() / max(1, te.c))})"
                if (fu.c >= 200 && fu.mean > tbDefFu) { tbDefFu = fu.mean; tbDef = row; tbDefModel = model }
                if (ok && (tbBest == null || te.mean * te.c > tbBest!![3] * tbBest!![4])) { tbBest = row; tbModel = model } } } }
    out(); out(if (tbBest == null) "**Nenhuma configuração ficou acima do custo na fusão e no teste ao mesmo tempo.**" else "**Uma configuração ficou acima do custo na fusão (mais de 2 erros-padrão) e continuou acima do custo no teste.**"); out()
    // ---- both models must agree: the next-candle forecast times the entry, the longer model confirms the side ----
    out("## 11. Entrada com os dois modelos de acordo"); out()
    out("Entra como na seção 9 (previsão da próxima vela ALTA ou mais), mas só quando o modelo de tripla barreira aponta o mesmo lado com confiança acima do percentil indicado do período de fusão. Sai quando a previsão da próxima vela vira (A) ou só quando os dois modelos viram (AB), no máximo em 30 velas (A) ou H velas (AB)."); out()
    out("| Modelo longo (H) | Percentil | Saída | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Confirmou |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
    val duoLines = ArrayList<String>(); var duoBest: DoubleArray? = null; var duoDef: DoubleArray? = null; var duoDefFu = -Double.MAX_VALUE
    run { val pTest = DoubleArray(n) { Double.NaN }; for (q in 0 until m) pTest[ev.idx[q]] = ev.pd[q]
        for (hz in listOf(30, 60)) { val pp = ppBy[hz] ?: continue; val eg = egBy[hz]!!
            for (qt in listOf(0.0, 0.5, 0.8)) for (ex in 0..1) { val thr = if (qt == 0.0) 0.0 else eg[(eg.size * qt).toInt()]; val res = Array(2) { Agg() }; val bars = IntArray(2); val wins = IntArray(2); val cap = if (ex == 0) 30 else hz
                fun run2(which: Int, from: Int, to: Int, pAt: (Int) -> Double) { var i = from
                    while (i < to - cap - 2) { val p = pAt(i); val b = pp[i]; if (p.isNaN() || b.isNaN() || abs(p - 0.5) < pack.confHigh || d.x[i] == null) { i++; continue }; val sd = if (p > 0.5) 1 else -1
                        if ((b - 0.5) * sd <= 0 || abs(b - 0.5) < thr) { i++; continue }; val entry = candles[i + 1].open; var j = i + 1
                        while (j < i + cap) { if (candles[j + 1].openTime - candles[j].openTime != 60_000L) break; val q = pAt(j); if (q.isNaN()) break; val flipA = (q - 0.5) * sd < 0; val bj = pp[j]; val flipB = bj.isNaN() || (bj - 0.5) * sd < 0
                            if (ex == 0 && flipA) break; if (ex == 1 && flipA && flipB) break; j++ }
                        val g = sd * (candles[j].close - entry); res[which].add(g - cost); bars[which] += j - i; if (g - cost > 0) wins[which]++; i = j } }
                run2(0, stA, stB - hz) { ev.f.stP[it] }; run2(1, lastTest, n - hz - 1) { pTest[it] }; val fu = res[0]; val te = res[1]
                val ok = fu.c >= 200 && fu.mean > 2 * fu.se && te.c >= 100 && te.mean > 0
                out("| $hz | ${if (qt == 0.0) "mesmo lado" else "${(qt * 100).toInt()}º"} | ${if (ex == 0) "A" else "AB"} | ${fu.c} | ${sg(fu.mean)} ± ${fm(fu.se)} | ${te.c} | ${fm(bars[1].toDouble() / max(1, te.c), 1)} | ${pc(wins[1].toDouble() / max(1, te.c))} | ${sg(te.mean + cost)} ± ${fm(te.se)} | ${sg(te.mean)} | ${if (ok) "sim" else "não"} |")
                val row = doubleArrayOf(hz.toDouble(), thr, ex.toDouble(), te.mean, te.c.toDouble(), bars[1].toDouble() / max(1, te.c), wins[1].toDouble() / max(1, te.c))
                duoLines += "modelo de $hz velas ${if (qt == 0.0) "no mesmo lado" else "acima do ${(qt * 100).toInt()}º percentil"}, saída ${if (ex == 0) "A" else "AB"}: líquido ${sg(te.mean)} por operação (${te.c} operações, ${fm(bars[1].toDouble() / max(1, te.c), 1)} velas, ganhou ${pc(wins[1].toDouble() / max(1, te.c))})"
                if (fu.c >= 200 && fu.mean > duoDefFu) { duoDefFu = fu.mean; duoDef = row }
                if (ok && (duoBest == null || te.mean * te.c > duoBest!![3] * duoBest!![4])) duoBest = row } } }
    out(); out(if (duoBest == null) "**Nenhuma combinação ficou acima do custo na fusão e no teste ao mesmo tempo.**" else "**Uma combinação ficou acima do custo na fusão (mais de 2 erros-padrão) e no teste.**"); out()
    out("Leitura: as seções 8 a 11 testaram ${tiers.size * 6 + (tiers.size - 1) * 8 + 12 + 12} configurações no mesmo período de teste. Uma configuração positiva entre tantas pode ser acaso: vale o conjunto (o resultado melhora de forma ordenada quando a exigência aumenta), não uma linha isolada."); out()
    rideDef?.let { if (rideBest == null) out("Regra que o aplicativo usa mesmo assim (a de melhor líquido no período de fusão, sem filtro de ATR): líquido ${sg(it[3])} por operação no teste, ${it[4].toInt()} operações, ${fm(it[5], 1)} velas em média. Ela não paga o custo de ${fm(cost)}; pagaria com custo abaixo de ${fm(it[3] + cost)}."); out() }
    out("## 7. O que não foi medido"); out(); out("- Latência do aparelho e da rede entre a previsão final e a abertura da vela. - Custo variável (spread e escorregamento reais). - Qualquer ativo além de $symbol: cada ativo tem o seu pacote. - Nada foi validado em aparelho físico.")
    File(args[5]).writeText(sb.toString())

    // ---- generated object ----
    lines += "Período de teste" to "${day(lastTest)} a ${day(n - 1)}"; lines += "Velas previstas" to m.toString(); lines += "Accuracy (3 classes)" to pc(ev.acc); lines += "Classe majoritária" to pc(maj); lines += "Repetir a vela anterior" to pc(per3.toDouble() / m)
    lines += "Balanced accuracy" to pc(ev.balanced); lines += "F1 COMPRA / VENDA / NEUTRA" to "${fm(ev.f1(2), 3)} / ${fm(ev.f1(0), 3)} / ${fm(ev.f1(1), 3)}"; lines += "Precision COMPRA / VENDA" to "${pc(ev.precision(2))} / ${pc(ev.precision(0))}"; lines += "Recall COMPRA / VENDA" to "${pc(ev.recall(2))} / ${pc(ev.recall(0))}"
    lines += "Acerto da direção" to "${pc(da)} ± ${pc(dse)} ($dc)"; lines += "Persistência (direção)" to pc(perDir); lines += "Brier · referência" to "${fm(ev.brier, 4)} · ${fm(brFreq, 4)}"; lines += "Log loss · referência" to "${fm(ev.logloss, 4)} · ${fm(llFreq, 4)}"
    lines += "Erro de calibração" to "${fm(calErr * 100, 2)} pp"; lines += "Bruto por previsão seguida" to "${sg(gg)} (custo ${fm(cost)})"; lines += "Faixa de corpo: dentro" to pc(inB.toDouble() / max(1, mc))
    fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "'").replace("$", "") + "\""
    val text = pack.text(); val chunks = text.chunked(20_000)
    File(args[4]).writeText(buildString {
        append("package btc.engine\n\n/** NEXT CANDLE pack and test statistics of $symbol. GENERATED by `Backtest nextcandle` from real M1 candles; do not edit by hand. Report: docs/next-candle-lab-${symbol.lowercase()}.md. */\nobject $obj {\n")
        append("    const val symbol = \"$symbol\"; const val period = \"${day(lastTest)} a ${day(n - 1)}\"\n    /** True only when the direction beat every simple benchmark by more than 2 standard errors AND the log loss beat the class frequencies, out of sample. */\n    const val useful = $useful\n    /** True when the forecasts made while the models disagreed were less accurate than the others (then the app lowers the confidence). */\n    const val divergenceHurts = $divHurts\n")
        append("    const val dirAcc = ${fm(da, 4)}; const val dirSe = ${fm(dse, 4)}; const val dirN = $dc; const val bench = ${fm(bestBench, 4)}; const val grossPerCall = ${fm(gg, 3)}; const val cost = ${fm(cost, 2)}\n")
        append("    /** [real][predicted], order VENDA, NEUTRA, COMPRA. */\n    val confusion = listOf(${ev.conf.joinToString(", ") { "intArrayOf(${it.joinToString(", ")})" }})\n")
        append("    /** Calibration curve: [mean predicted chance of green, realised share, forecasts]. */\n    val calibration = listOf(${cal.joinToString(", ") { "doubleArrayOf(${fm(it[0], 4)}, ${fm(it[1], 4)}, ${it[2].toInt()}.0)" }})\n")
        append("    val lines: List<Pair<String, String>> = listOf(${lines.joinToString(",\n        ") { q(it.first) + " to " + q(it.second) }})\n")
        for ((nm, l) in listOf("byConfidence" to byConf, "byDivergence" to byDiv, "byRegime" to byReg, "byHour" to byHour, "byModel" to byModel, "byHorizon" to horizon, "byPay" to payLines, "byRide" to rideLines, "byBarrier" to tbLines, "byDuo" to duoLines)) append("    val $nm: List<String> = listOf(${l.joinToString(",\n        ") { q(it) }})\n")
        append("    /** Slices chosen on the fusion period that stayed above the cost on the test: [min distance from 50%, 1 = only high volatility, candles held, net per operation, test operations]. Empty = none. */\n    val edgeCells: List<DoubleArray> = listOf(${edgeCells.joinToString(", ") { "doubleArrayOf(${it.joinToString(", ") { v -> fm(v, 5) }})" }})\n")
        val rr = rideBest ?: rideDef ?: doubleArrayOf(pack.confHigh, 0.0, 0.0, Double.NaN, 0.0, Double.NaN, Double.NaN)
        append("    /** True when a forecast-guided operation stayed above the cost, by more than 2 standard errors, on the fusion period and on the test. */\n    const val ridePays = ${rideBest != null}\n")
        append("    /** The forecast-guided operation the app runs: [entry distance from 50%, exit rule (0 = A, 1 = B), minimum ATR, net per operation on the test, test operations, candles held, share won]. When [ridePays] is false it is the rule with the best net on the fusion period, shown with its negative test result. */\n    val rideRule: DoubleArray = doubleArrayOf(${rr.joinToString(", ") { v -> if (v.isNaN()) "Double.NaN" else fm(v, 5) }})\n")
        val tr = tbBest ?: tbDef; val du = duoBest ?: duoDef; val tm = du?.let { mdBy[it[0].toInt()] }
        append("    /** True when the stop-and-target operation (triple-barrier model) stayed above the cost on the fusion period (2 standard errors) and on the test. */\n    const val barrierPays = ${tbBest != null}\n")
        append("    /** [target and stop in ATR, maximum candles, entry distance from 50%, net per operation on the test, test operations, candles held, share won]; empty = not trained. */\n    val barrierRule: DoubleArray = doubleArrayOf(${tr?.joinToString(", ") { v -> fm(v, 5) } ?: ""})\n")
        append("    /** True when the two-model entry stayed above the cost on the fusion period (2 standard errors) and above the cost on the test. */\n    const val duoPays = ${duoBest != null}\n")
        append("    /** The two-model operation the app runs: [candles of the long model = maximum hold when the exit waits for both, its minimum distance from 50%, exit (0 = forecast turns, 1 = both models turn), net per operation on the test, test operations, candles held, share won]; empty = not trained. */\n    val duoRule: DoubleArray = doubleArrayOf(${du?.joinToString(", ") { v -> fm(v, 5) } ?: ""})\n")
        val bt = tm?.let { NcPack("", "", listOf(it), NcLogit("", "", IntArray(0), DoubleArray(0), DoubleArray(0), DoubleArray(0), 0.0), DoubleArray(1), 0.0, 1.0, 0.0, false, 0.0, NcMagnitude(Array(NcMagnitude.CELLS) { DoubleArray(7) }), true).text().lineSequence().first { ln -> ln.startsWith("T|") } } ?: ""
        bt.chunked(20_000).forEachIndexed { k, c -> append("    private const val b$k = \"\"\"$c\"\"\"\n") }
        append("    /** The long model of [duoRule] (triple-barrier label): chance that the price reaches the barrier above before the one below. Null = not trained. */\n    val barrierModel: NcTrees? by lazy { ${if (bt.isEmpty()) "null" else "NcPack.parseTrees(" + bt.chunked(20_000).indices.joinToString(" + ") { "b$it" } + ")"} }\n")
        chunks.forEachIndexed { k, c -> append("    private const val c$k = \"\"\"$c\"\"\"\n") }
        append("    val pack: NcPack by lazy { NcPack.parse(${chunks.indices.joinToString(" + ") { "c$it" }}) }\n}\n") })
}
