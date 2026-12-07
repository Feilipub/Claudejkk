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
 * BOARD LAB: `board <m1.csv> <SYMBOL> <ObjectName> <stats.kt> <report.md> [1s.csv]`.
 * For each expiry (1, 2, 3, 5 candles) and in time order, with 60 candles purged between periods:
 *  A  trains the five models over the candle features;
 *  B  counts what each of the 100 specialists' readings meant (measured specialists also use A; the trained ones only B, where they are out of sample);
 *  C  fits the fusion of the 100, the four department fusions, the calibration and the confidence bands;
 *  D  tests everything exactly as shipped. Nothing in D was seen by any earlier step.
 * The outcome of a forecast made when candle i closes is the close of candle i+expiry against the open of candle i+1; equal = tie.
 */
fun boardLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val symbol = args[2]; val obj = args[3]; val sec = args.getOrNull(6)
    val d = NcData(candles); val n = d.n; val us = Locale.US; val rnd = Random(11); val PURGE = 60; val H = Board.HORIZONS; val N = Board.N
    fun idx(date: String) = candles.indexOfFirst { it.openTime >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    fun day(i: Int) = Instant.ofEpochMilli(candles[min(max(i, 0), n - 1)].openTime).toString().take(10)
    /** Table bins: deciles in the middle and finer cuts in the two tails, where the readings that matter most are. */
    val TAILS = doubleArrayOf(0.005, 0.01, 0.025, 0.05, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 0.95, 0.975, 0.99, 0.995)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun fm(v: Double, k: Int = 2) = if (v.isNaN()) "–" else String.format(us, "%.${k}f", v)
    fun pc(v: Double, k: Int = 1) = if (v.isNaN()) "–" else String.format(us, "%.${k}f%%", 100 * v)
    fun se(p: Double, m: Int) = if (m == 0) Double.NaN else sqrt(p * (1 - p) / m)
    val t00 = System.currentTimeMillis(); fun lap(s: String) = System.err.println("[${(System.currentTimeMillis() - t00) / 1000}s] $s")

    // ---- readings of the measured specialists, once for every candle ----
    val rd = arrayOfNulls<FloatArray>(n); val vr = ByteArray(n); val tdn = ByteArray(n)
    IntStream.range(Cx.L, n - 1).parallel().forEach { i -> if (d.x[i] == null || candles[i].openTime - candles[i - Cx.L + 1].openTime != (Cx.L - 1) * 60_000L) return@forEach
        val cx = Cx(candles, i); if (!(cx.atr > 0)) return@forEach; val r = Board.read(cx); rd[i] = FloatArray(N) { r[it].toFloat() }; vr[i] = cx.volReg.toByte(); tdn[i] = cx.trend.toByte() }
    lap("readings")
    val yh = Array(H) { ByteArray(n) { 9 } }; val big = Array(H) { BooleanArray(n) }
    for (h in 0 until H) { val e = Board.EXPIRY[h]; for (i in 0 until n - e) { if (rd[i] == null || candles[i + e].openTime - candles[i].openTime != e * 60_000L) continue; val mv = candles[i + e].close - candles[i + 1].open
        yh[h][i] = (if (mv > 0) 1 else if (mv < 0) -1 else 0).toByte(); big[h][i] = abs(mv) >= 0.1 * d.atr[i] * sqrt(e.toDouble()) } }
    val iA = idx(System.getProperty("board.a") ?: "2026-01-01"); val iB = idx(System.getProperty("board.b") ?: "2026-04-01"); val iC = idx(System.getProperty("board.c") ?: "2026-07-01"); val first = (0 until n).first { rd[it] != null }
    fun rows(a: Int, b: Int, h: Int, ties: Boolean = false, f: (Int) -> Boolean = { true }) = (max(a, 0) until min(b, n)).filter { val y = yh[h][it].toInt(); y != 9 && (ties || y != 0) && f(it) }.toIntArray()
    fun rv(i: Int, k: Int, tp: Array<FloatArray?>): Double { val s = Board.specs[k]; if (s.kind == 0) return rd[i]!![k].toDouble(); val t = tp[i] ?: return Double.NaN
        return (if (s.kind == 1) t[Board.slot(k)].toDouble() - 0.5 else Board.derived(Board.slot(k), DoubleArray(t.size) { t[it].toDouble() })).toFloat().toDouble() }
    fun reading(i: Int, tp: Array<FloatArray?>) = DoubleArray(N) { rv(i, it, tp) }

    /** Weights and bias of a fit made on standardised inputs, expressed on the raw inputs. */
    fun raw(m: NcLogit): Pair<DoubleArray, Double> { val w = DoubleArray(m.w.size) { m.w[it] / m.sd[it] }; var b = m.b; for (j in w.indices) b -= w[j] * m.mean[j]; return w to b }
    /** Platt scaling by Newton's method: a, b that minimise the log loss of sigmoid(a z + b). */
    fun platt(z: DoubleArray, y: BooleanArray): Pair<Double, Double> { var a = 1.0; var b = 0.0
        repeat(50) { var ga = 0.0; var gb = 0.0; var haa = 1e-9; var hab = 0.0; var hbb = 1e-9; for (q in z.indices) { val p = ncSigmoid(a * z[q] + b); val e = p - (if (y[q]) 1.0 else 0.0); val w = p * (1 - p); ga += e * z[q]; gb += e; haa += w * z[q] * z[q]; hab += w * z[q]; hbb += w }
            val det = haa * hbb - hab * hab; if (abs(det) < 1e-12) return a to b; val da = (ga * hbb - gb * hab) / det; val db = (gb * haa - ga * hab) / det; a -= da; b -= db; if (abs(da) + abs(db) < 1e-10) return a to b }
        return a to b }
    /**
     * Ridge logistic regression by Newton's method on standardised inputs; returns weights and bias on the raw inputs. Exact where
     * gradient descent stalls or diverges on a hundred correlated inputs. [fitRows] is fitted; mean and deviation come from it too.
     */
    fun ridge(fitRows: IntArray, k: Int, feat: (Int) -> DoubleArray, y: (Int) -> Boolean, l2: Double, pen: DoubleArray? = null): Pair<DoubleArray, Double> { val m = fitRows.size.toDouble(); val mean = DoubleArray(k); val sd = DoubleArray(k)
        for (r in fitRows) { val f = feat(r); for (j in 0 until k) mean[j] += f[j] }; for (j in 0 until k) mean[j] /= m
        for (r in fitRows) { val f = feat(r); for (j in 0 until k) { val v = f[j] - mean[j]; sd[j] += v * v } }; for (j in 0 until k) sd[j] = sqrt(sd[j] / m).let { if (it > 1e-9) it else 1.0 }
        val w = DoubleArray(k + 1); val chunks = 32; val q = k + 1
        repeat(12) { val hs = Array(chunks) { DoubleArray(q * q) }; val gs = Array(chunks) { DoubleArray(q) }
            IntStream.range(0, chunks).parallel().forEach { ch -> val hm = hs[ch]; val g = gs[ch]; val x = DoubleArray(q); x[k] = 1.0; var r = ch
                while (r < fitRows.size) { val f = feat(fitRows[r]); var z = w[k]; for (j in 0 until k) { x[j] = (f[j] - mean[j]) / sd[j]; z += w[j] * x[j] }; val p = ncSigmoid(z); val e = p - (if (y(fitRows[r])) 1.0 else 0.0); val c = max(p * (1 - p), 1e-6)
                    for (a in 0 until q) { g[a] += e * x[a]; val ca = c * x[a]; val o = a * q; for (b in a until q) hm[o + b] += ca * x[b] }; r += chunks } }
            val hm = Array(q) { DoubleArray(q + 1) }; for (a in 0 until q) { for (b in a until q) { var v = 0.0; for (ch in 0 until chunks) v += hs[ch][a * q + b]; hm[a][b] = v / m; hm[b][a] = v / m }; var g = 0.0; for (ch in 0 until chunks) g += gs[ch][a]
                val la = if (a < k) l2 * (pen?.get(a) ?: 1.0) else 0.0; hm[a][q] = g / m + la * w[a]; hm[a][a] += if (a < k) la else 1e-9 }
            // Gaussian elimination with partial pivoting: solve H d = g
            for (c in 0 until q) { var pv = c; for (r2 in c + 1 until q) if (abs(hm[r2][c]) > abs(hm[pv][c])) pv = r2; val t = hm[c]; hm[c] = hm[pv]; hm[pv] = t; val dg = hm[c][c]; if (abs(dg) < 1e-14) continue
                for (r2 in c + 1 until q) { val fct = hm[r2][c] / dg; if (fct == 0.0) continue; for (b in c..q) hm[r2][b] -= fct * hm[c][b] } }
            val dlt = DoubleArray(q); for (c in q - 1 downTo 0) { var v = hm[c][q]; for (b in c + 1 until q) v -= hm[c][b] * dlt[b]; dlt[c] = if (abs(hm[c][c]) < 1e-14) 0.0 else v / hm[c][c] }
            var step = 0.0; for (a in 0 until q) { w[a] -= dlt[a]; step += abs(dlt[a]) }; if (step < 1e-9) return@repeat }
        val rw = DoubleArray(k) { w[it] / sd[it] }; var b = w[k]; for (j in 0 until k) b -= rw[j] * mean[j]; return rw to b }
    /** The ridge strength is chosen in time order: fit on the first two thirds of [rws], keep the strength with the lowest log loss on the last third, refit on all of it. */
    fun ridgeCv(rws: IntArray, k: Int, feat: (Int) -> DoubleArray, y: (Int) -> Boolean, pen: DoubleArray? = null): Triple<DoubleArray, Double, Double> { val cut = rws.size * 2 / 3; val a = rws.copyOfRange(0, cut - PURGE); val v = rws.copyOfRange(cut, rws.size); var best = 1e-2; var bl = Double.MAX_VALUE
        for (l2 in doubleArrayOf(1e-4, 1e-3, 1e-2, 3e-2, 1e-1, 3e-1, 1.0, 3.0, 10.0, 30.0, 100.0)) { val (w, b) = ridge(a, k, feat, y, l2, pen); var ll = 0.0; for (r in v) { val f = feat(r); var z = b; for (j in 0 until k) z += w[j] * f[j]; val p = ncSigmoid(z); ll -= ln((if (y(r)) p else 1 - p).coerceIn(1e-6, 1.0)) }; ll /= v.size
            if (ll < bl - 1e-7) { bl = ll; best = l2 } }
        val (w, b) = ridge(rws, k, feat, y, best, pen); return Triple(w, b, best) }
    class Fit(val hp: HorizonPack, val tp: Array<FloatArray?>, val ens: NcLogit, val bestSpec: Int, val llStat: Double, val llDyn: Double, val ridge: Double)
    fun fit(h: Int): Fit { val up: (Int) -> Boolean = { yh[h][it] > 0 }
        val tr = rows(first, iA - PURGE, h) { big[h][it] }; val bins = NcTrain.Bins(d, tr, rnd); val nb = NcPack.BAYES_IDX.size * (NcPack.BAYES_EDGES.size + 1)
        val ms0 = listOf<NcModel>(NcTrain.logit("Regressão logística", "Linear", d, tr, IntArray(NcFeatures.N) { it }, up),
            NcBayes("Modelo bayesiano", NcPack.BAYES_IDX, NcPack.BAYES_EDGES, IntArray(nb), IntArray(nb)).also { b -> for (r in tr) b.learn(d.x[r]!!, up(r)) },
            NcTrain.forest(d, tr, bins, rnd, trees = 40, depth = 6, up = up), NcTrain.boosting(d, tr, bins, rnd, trees = 200, up = up),
            NcTrain.boosting(d, tr, bins, rnd, trees = 120, depth = 5, lr = 0.03, lambda = 60.0, minH = 250.0, up = up))
        // the models go through text and back at once, so everything fitted on top of them sees exactly what the app will parse
        val ms = HorizonPack.parse(HorizonPack(Board.EXPIRY[h], emptyList(), ms0, DoubleArray(N), 0.0, 1.0, 0.0, false, Array(4) { DoubleArray(25) }, DoubleArray(4), 0.0, 0.0, 0.0).text()).models
        lap("h$h models (${tr.size} rows)")
        val tp = arrayOfNulls<FloatArray>(n); IntStream.range(iA, n).parallel().forEach { i -> val x = d.x[i] ?: return@forEach; if (rd[i] == null) return@forEach; tp[i] = FloatArray(ms.size) { ms[it].p(x).toFloat() } }
        // B: what each reading has meant
        val t0 = rows(first, iB - PURGE, h); val t1 = rows(iA, iB - PURGE, h); val tables = arrayOfNulls<SpecTable>(N)
        IntStream.range(0, N).parallel().forEach { k -> val s = Board.specs[k]; val rs = if (s.kind == 0) t0 else t1; val vals = DoubleArray(rs.size) { rv(rs[it], k, tp) }
            val edges = if (s.cats > 0) DoubleArray(0) else { val v = vals.filter { !it.isNaN() }.sorted(); if (v.size < 300) DoubleArray(0) else TAILS.map { v[((v.size - 1) * it).toInt()] }.distinct().toDoubleArray() }
            val t = SpecTable(edges, Array(3) { DoubleArray(if (s.cats > 0) s.cats else edges.size + 1) }, IntArray(if (s.cats > 0) s.cats else edges.size + 1)); val u = Array(3) { IntArray(t.n.size) }; val c = Array(3) { IntArray(t.n.size) }
            for (q in rs.indices) { val v = vals[q]; if (v.isNaN()) continue; val b = t.bin(v); val g = vr[rs[q]].toInt(); c[g][b]++; if (up(rs[q])) u[g][b]++ }
            for (b in t.n.indices) { val cu = u[0][b] + u[1][b] + u[2][b]; t.n[b] = c[0][b] + c[1][b] + c[2][b]; val pa = (cu + 10.0) / (t.n[b] + 20.0); for (g in 0..2) t.p[g][b] = (u[g][b] + 100 * pa) / (c[g][b] + 100.0) }
            tables[k] = t }
        val tb = tables.map { it!! }; val blank = HorizonPack(Board.EXPIRY[h], tb, ms, DoubleArray(N), 0.0, 1.0, 0.0, false, Array(4) { DoubleArray(25) }, DoubleArray(4), 0.0, 0.0, 0.0)
        // C: fusion
        val cR = rows(iB, iC - PURGE, h); val ps = arrayOfNulls<DoubleArray>(n); val lg = arrayOfNulls<DoubleArray>(n)
        IntStream.range(0, cR.size).parallel().forEach { val i = cR[it]; val p = blank.probs(reading(i, tp), vr[i].toInt()); ps[i] = p; lg[i] = DoubleArray(N) { k -> if (p[k].isNaN()) 0.0 else ncLogit(p[k]) } }
        // the trained models are barely shrunk and the other specialists are: the fusion starts from the models and each of the rest has to earn its weight
        val pen = DoubleArray(N) { if (Board.specs[it].kind == 1) 0.02 else 1.0 }
        val (stW, stB, stL2) = ridgeCv(cR, N, { lg[it]!! }, up, pen)
        val dw = Array(4) { dd -> ridgeCv(cR, 25, { r -> lg[r]!!.copyOfRange(dd * 25, dd * 25 + 25) }, up, pen.copyOfRange(dd * 25, dd * 25 + 25)) }
        val fused = HorizonPack(Board.EXPIRY[h], tb, ms, stW, stB, 1.0, 0.0, false, Array(4) { dw[it].first }, DoubleArray(4) { dw[it].second }, 0.0, 0.0, 0.0)
        val dzz = arrayOfNulls<DoubleArray>(n); for (i in cR) dzz[i] = DoubleArray(4) { fused.deptZ(ps[i]!!, it) }
        val ens = ridgeCv(cR, 4, { dzz[it]!! }, up).let { NcLogit("", "", IntArray(4) { q -> q }, DoubleArray(4), DoubleArray(4) { 1.0 }, it.first, it.second) }
        // recent-performance factor: kept only for the 1-minute expiry and only if it lowered the log loss on C
        var llS = 0.0; var llD = 0.0; val zs = DoubleArray(n); val zd = DoubleArray(n)
        run { val eng = BoardEngine(symbol, listOf(HorizonPack(Board.EXPIRY[h], tb, ms, stW, stB, 1.0, 0.0, true, fused.deptW, fused.deptB, 0.0, 0.0, 0.0)), null)
            for (i in cR) { val p = ps[i]!!; zs[i] = fused.z(p); zd[i] = fused.z(p, DoubleArray(N) { eng.weightFactor(it, 0) }); val y = up(i); llS -= ln((if (y) ncSigmoid(zs[i]) else 1 - ncSigmoid(zs[i])).coerceIn(1e-6, 1.0)); llD -= ln((if (y) ncSigmoid(zd[i]) else 1 - ncSigmoid(zd[i])).coerceIn(1e-6, 1.0)); eng.observe(p, y) } }
        llS /= cR.size; llD /= cR.size; val dyn = h == 0 && llD < llS - 1e-5; val zz = if (dyn) zd else zs
        val (calA, calB) = platt(DoubleArray(cR.size) { zz[cR[it]] }, BooleanArray(cR.size) { up(cR[it]) })
        val eg = cR.map { abs(ncSigmoid(calA * zz[it] + calB) - 0.5) }.sorted(); fun q(p: Double) = eg[((eg.size - 1) * p).toInt()]
        // best single specialist, chosen on C
        var best = 0; var bestA = 0.0; for (k in 0 until N) { var c = 0; var hh = 0; for (i in cR) { val p = ps[i]!![k]; if (p.isNaN() || p == 0.5) continue; c++; if ((p > 0.5) == up(i)) hh++ }; if (c >= cR.size / 5 && hh.toDouble() / c > bestA) { bestA = hh.toDouble() / c; best = k } }
        lap("h$h fusion (${cR.size} rows, dyn=$dyn, ridge=$stL2)")
        return Fit(HorizonPack(Board.EXPIRY[h], tb, ms, stW, stB, calA, calB, dyn, fused.deptW, fused.deptB, q(0.50), q(0.85), q(0.95), q(0.99)), tp, ens, best, llS, llD, stL2) }
    val fits = List(H) { fit(it) }; val packs = fits.map { it.hp }
    // the packs go through text and back, so the test runs on exactly what the app will parse
    val shipped = packs.map { HorizonPack.parse(it.text()) }

    // ---- D: test ----
    val NEED83 = 1 / 1.83 + 0.01; val thrT = DoubleArray(41) { 0.50 + 0.005 * it }
    class Res(val h: Int) { val up = DoubleArray(n) { Double.NaN }; val rawStat = DoubleArray(n) { Double.NaN }; val dz = arrayOfNulls<DoubleArray>(n); val specN = IntArray(N); val specHit = IntArray(N); val regN = Array(3) { IntArray(N) }; val regHit = Array(3) { IntArray(N) }; var rows = IntArray(0) }
    val res = List(H) { h -> val r = Res(h); val hp = shipped[h]; val tp = fits[h].tp; val eng = BoardEngine(symbol, listOf(hp), null)
        if (hp.dynamic) for (i in rows(iB, iC - PURGE, h)) eng.observe(hp.probs(reading(i, tp), vr[i].toInt()), yh[h][i] > 0)
        r.rows = rows(iC, n, h, ties = true)
        for (i in r.rows) { val ps = hp.probs(reading(i, tp), vr[i].toInt()); val z = hp.z(ps, if (hp.dynamic) DoubleArray(N) { eng.weightFactor(it, 0) } else null); r.up[i] = hp.calibrated(z); r.rawStat[i] = ncSigmoid(hp.z(ps)); r.dz[i] = DoubleArray(4) { hp.deptZ(ps, it) }
            val y = yh[h][i].toInt(); if (y == 0) continue; for (k in 0 until N) { val p = ps[k]; if (p.isNaN() || p == 0.5) continue; val hit = (p > 0.5) == (y > 0); r.specN[k]++; if (hit) r.specHit[k]++; val g = vr[i].toInt(); r.regN[g][k]++; if (hit) r.regHit[g][k]++ }
            if (hp.dynamic) eng.observe(ps, y > 0) }
        lap("h$h test (${r.rows.size} rows)"); r }

    // engine check: the app's code path against the lab's arithmetic
    var chkMax = 0.0; var chkN = 0; var chkBig = 0
    run { val eng = BoardEngine(symbol, shipped, null); val smp = res[0].rows.filterIndexed { q, _ -> q % 97 == 0 }
        val diffs = smp.parallelStream().mapToDouble { i -> var m = 0.0; for (h in 0 until H) { if (res[h].rawStat[i].isNaN()) continue; val f = eng.forecast(candles, i, 1.0, candles[i].openTime + 60_000L, 0L, NcStage.FINAL, h, 0.83) ?: continue; m = max(m, abs(f.raw - res[h].rawStat[i])) }; m }.toArray()
        chkN = diffs.size; chkMax = diffs.maxOrNull() ?: 0.0; chkBig = diffs.count { it > 0.002 } }
    val check = "$chkN velas do teste recalculadas pelo motor do aplicativo: maior diferença ${fm(chkMax * 100, 3)} pp; ${chkBig} acima de 0,2 pp"
    lap("engine check")

    // ---- 1-second data: entry delay and forecast stage ----
    val delays = intArrayOf(0, 1, 2, 3, 5, 10, 15, 30); val snaps = intArrayOf(15, 40, 57)
    val delay = Array(H) { Array(delays.size) { IntArray(3) } }; val stage = Array(H) { Array(3) { IntArray(4) } }; var secDays = 0.0
    if (sec != null && File(sec).exists()) { val at = HashMap<Long, Int>(); for (i in iC until n) at[candles[i].openTime] = i
        val so = arrayOfNulls<Array<DoubleArray>>(n); val cnt = IntArray(n)
        File(sec).useLines { ls -> for (ln in ls.drop(1)) { val p = ln.split(','); val t = p[0].toLong(); val mn = t / 60_000 * 60_000; val s = ((t - mn) / 1000).toInt(); val i = at[mn] ?: continue
            val a = so[i] ?: Array(6) { DoubleArray(60) }.also { so[i] = it }; a[0][s] = p[1].toDouble(); a[1][s] = p[2].toDouble(); a[2][s] = p[3].toDouble(); a[3][s] = p[4].toDouble(); a[4][s] = p[5].toDouble(); a[5][s] = p[7].toDouble(); cnt[i]++ } }
        secDays = (iC until n).count { cnt[it] == 60 } / 1440.0
        for (h in 0 until H) { val e = Board.EXPIRY[h]; for (i in res[h].rows) { val u = res[h].up[i]; if (i + e >= n || cnt[i + 1] != 60 || max(u, 1 - u) < NEED83) continue; val side = if (u >= 0.5) 1 else -1
            for (q in delays.indices) { val px = so[i + 1]!![0][delays[q]]; val mv = candles[i + e].close - px; delay[h][q][0]++; if (mv == 0.0) delay[h][q][2]++ else if ((mv > 0) == (side > 0)) delay[h][q][1]++ } } }
        val eng = BoardEngine(symbol, shipped, null); val lock = Any()
        IntStream.range(iC + Cx.L + 10, n - 6).parallel().forEach { i -> if (cnt[i] != 60 || rd[i] == null) return@forEach; val a = so[i]!!
            for (s in snaps.indices) { val m = snaps[s]; var hi = a[1][0]; var lo = a[2][0]; var v = 0.0; var tb = 0.0; for (q in 0 until m) { hi = max(hi, a[1][q]); lo = min(lo, a[2][q]); v += a[4][q]; tb += a[5][q] }
                val lst = candles.subList(i - Cx.L - 5, i) + Candle(candles[i].openTime, a[0][0], hi, lo, a[3][m - 1], v, Double.NaN, tb)
                for (h in 0 until H) { val y = yh[h][i].toInt(); if (y == 9 || y == 0) continue; val f = eng.forecast(lst, lst.size - 1, m / 60.0, 0L, 0L, NcStage.LIVE, h, 0.83) ?: continue
                    synchronized(lock) { val g = stage[h][s]; g[0]++; if ((f.up >= 0.5) == (y > 0)) g[1]++; if (max(f.up, f.down) >= NEED83) { g[2]++; if ((f.up >= 0.5) == (y > 0)) g[3]++ } } } } }
        lap("1-second sections") }

    // ---- report ----
    out("# ORÁCULO BINARY INTELLIGENCE — laboratório dos 100 especialistas — $symbol"); out()
    out("Gerado por `Backtest board` a partir de velas M1 reais e fechadas. Tudo abaixo vem do período de teste, que nenhum modelo, tabela ou peso viu. Desempenho passado não garante resultado futuro.")
    out(); out("| Etapa | Período | Para quê |"); out("|---|---|---|")
    out("| A | ${day(first)} a ${day(iA - 1)} | treino dos cinco modelos |"); out("| B | ${day(iA)} a ${day(iB - 1)} | tabela de cada especialista (os medidos nas velas usam A e B) |"); out("| C | ${day(iB)} a ${day(iC - 1)} | pesos da fusão, departamentos, calibração e faixas de força |"); out("| D | ${day(iC)} a ${day(n - 1)} | **teste** |")
    out(); out("Entre as etapas, 60 velas são descartadas. Resultado de uma previsão feita no fechamento da vela *i*: fechamento da vela *i + expiração* contra a abertura da vela *i + 1*. Igual = empate (devolvido).")
    out(); out("Conferência do motor: $check."); out()
    val hzCode = ArrayList<String>()
    for (h in 0 until H) { val r = res[h]; val hp = shipped[h]; val e = Board.EXPIRY[h]; val all = r.rows; val nt = all.filter { yh[h][it].toInt() != 0 }; val ties = all.size - nt.size; val m = nt.size
        fun y(i: Int) = yh[h][i] > 0
        val hits = nt.count { (r.up[it] >= 0.5) == y(it) }; val acc = hits.toDouble() / m; val base = nt.count { y(it) }.toDouble() / m; val maj = max(base, 1 - base)
        var pc0 = 0; var ph = 0; for (i in nt) { val b = candles[i].close - candles[i].open; if (b == 0.0) continue; pc0++; if ((b > 0) == y(i)) ph++ }; val pers = ph.toDouble() / max(1, pc0)
        fun ll(p: (Int) -> Double) = -nt.sumOf { i -> ln((if (y(i)) p(i) else 1 - p(i)).coerceIn(1e-6, 1.0)) } / m
        fun ac(p: (Int) -> Double) = nt.count { (p(it) >= 0.5) == y(it) }.toDouble() / m
        val brier = nt.sumOf { i -> (r.up[i] - (if (y(i)) 1.0 else 0.0)).let { it * it } } / m; val brierRef = base * (1 - base); val logloss = ll { r.up[it] }; val llRef = -(base * ln(base) + (1 - base) * ln(1 - base))
        val srt = nt.sortedBy { r.up[it] }; val calib = (0 until 10).map { q -> val l = srt.subList(m * q / 10, m * (q + 1) / 10); doubleArrayOf(l.sumOf { r.up[it] } / l.size, l.count { y(it) }.toDouble() / l.size, l.size.toDouble()) }; val ece = calib.sumOf { it[2] / m * abs(it[0] - it[1]) }
        val thr = thrT.map { t -> var c = 0; var w = 0; var tie = 0; for (i in all) { val u = r.up[i]; if (max(u, 1 - u) < t) continue; c++; val yy = yh[h][i].toInt(); if (yy == 0) tie++ else if ((u >= 0.5) == (yy > 0)) w++ }; doubleArrayOf(t, c.toDouble(), w.toDouble(), tie.toDouble()) }
        val bands = (0..4).map { b -> var c = 0; var w = 0; for (i in nt) { val eg = abs(r.up[i] - 0.5); val bb = if (eg >= hp.confMax) 4 else if (eg >= hp.confTop) 3 else if (eg >= hp.confHigh) 2 else if (eg >= hp.confMid) 1 else 0; if (bb != b) continue; c++; if ((r.up[i] >= 0.5) == y(i)) w++ }; doubleArrayOf(c.toDouble(), w.toDouble()) }
        fun cell(sel: (Int) -> Boolean): DoubleArray { var c = 0; var hh = 0; var k = 0; var w = 0; for (i in nt) { if (!sel(i)) continue; c++; val ok = (r.up[i] >= 0.5) == y(i); if (ok) hh++; if (max(r.up[i], 1 - r.up[i]) >= NEED83) { k++; if (ok) w++ } }; return doubleArrayOf(c.toDouble(), hh.toDouble(), k.toDouble(), w.toDouble()) }
        val byHour = (0 until 6).map { b -> cell { ((candles[it].openTime / 3_600_000) % 24 / 4).toInt() == b } }
        val vn = listOf("volatilidade baixa", "volatilidade normal", "volatilidade alta"); val tn = listOf("tendência de baixa", "sem tendência", "tendência de alta")
        val byReg = (0 until 9).map { q -> "${tn[q / 3]} · ${vn[q % 3]}" to cell { tdn[it] + 1 == q / 3 && vr[it].toInt() == q % 3 } }
        val tp = fits[h].tp; val bench = ArrayList<Pair<String, DoubleArray>>()
        bench += "Aleatório" to doubleArrayOf(0.5, ln(2.0), 1.0); bench += "Classe majoritária" to doubleArrayOf(maj, llRef, 1.0); bench += "Persistência (repetir a última vela)" to doubleArrayOf(pers, Double.NaN, pc0.toDouble() / m)
        val bs = fits[h].bestSpec; bench += "Melhor especialista sozinho (${Board.specs[bs].name})" to doubleArrayOf(r.specHit[bs].toDouble() / max(1, r.specN[bs]), Double.NaN, r.specN[bs].toDouble() / m)
        for (q in Board.TRAINED.indices) bench += "Modelo: ${Board.TRAINED[q]}" to doubleArrayOf(ac { tp[it]!![q].toDouble() }, ll { tp[it]!![q].toDouble() }, 1.0)
        for (dd in 0..3) bench += "Departamento: ${Board.DEPT[dd]}" to doubleArrayOf(ac { ncSigmoid(r.dz[it]!![dd]) }, ll { ncSigmoid(r.dz[it]!![dd]) }, 1.0)
        val en = fits[h].ens; fun pe(i: Int) = ncSigmoid(en.b + (0..3).sumOf { en.w[it] * r.dz[i]!![it] })
        bench += "Ensemble dos 4 departamentos" to doubleArrayOf(ac { pe(it) }, ll { pe(it) }, 1.0)
        bench += "Fusão dos 100 (calibrada)" to doubleArrayOf(acc, logloss, 1.0)
        val days = (candles[all.last()].openTime - candles[all.first()].openTime) / 86_400_000.0

        out("## Expiração de $e minuto${if (e > 1) "s" else ""}"); out()
        out("Velas previstas: ${all.size} ($ties empates). Fusão dos 100: **${pc(acc)} ± ${pc(se(acc, m))}** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: ${fits[h].ridge}. Peso por desempenho recente: ${if (hp.dynamic) "ligado (reduziu o log loss em C: ${fm(fits[h].llDyn, 5)} contra ${fm(fits[h].llStat, 5)})" else "desligado (não reduziu o log loss em C${if (h > 0) " — só é avaliado na expiração de 1 minuto" else ""})"}.")
        out(); out("| Referência | Acerto da direção | Log loss | Cobertura |"); out("|---|---|---|---|"); for ((nm, v) in bench) out("| $nm | ${pc(v[0])} | ${fm(v[1], 4)} | ${pc(v[2], 0)} |")
        out(); out("Brier ${fm(brier, 4)} (referência ${fm(brierRef, 4)}) · erro de calibração ${fm(ece * 100, 2)} pp."); out()
        out("| Chance prevista de verde | Verde de fato | Velas |"); out("|---|---|---|"); for (c in calib) out("| ${pc(c[0])} | ${pc(c[1])} | ${c[2].toInt()} |")
        out(); out("**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)"); out()
        out("| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |"); out("|---|---|---|---|---|---|---|---|")
        for (t in thr) { if ((t[0] * 1000).toInt() % 10 != 0 && t[0] > 0.56) continue; val c = t[1] - t[3]; if (c < 30) continue; val w = t[2] / c; fun ev(p: Double) = String.format(us, "%+.3f", w * p - (1 - w))
        out("| ${pc(t[0])} | ${t[1].toInt()} | ${fm(t[1] / days, 1)} | ${pc(w)} ± ${pc(se(w, c.toInt()))} | ${ev(0.80)} | ${ev(0.83)} | ${ev(0.87)} | ${ev(0.90)} |") }
        out(); out("**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)"); out()
        out("| Força | Velas | Por dia | Acerto (± EP) |"); out("|---|---|---|---|"); BoardForecast.STRENGTH.forEachIndexed { b, nm -> out("| $nm | ${bands[b][0].toInt()} | ${fm(bands[b][0] / days, 1)} | ${pc(bands[b][1] / max(1.0, bands[b][0]))} ± ${pc(se(bands[b][1] / max(1.0, bands[b][0]), bands[b][0].toInt()))} |") }
        // the same cut for each trained model alone: its own most convinced candles, thresholds from C
        val cRows = rows(iB, iC - PURGE, h); fun top(p: (Int) -> Double): List<DoubleArray> { val eg = cRows.map { abs(p(it) - 0.5) }.sorted(); return listOf(0.85, 0.95, 0.99).map { qq -> val t = eg[((eg.size - 1) * qq).toInt()]; var c = 0; var w = 0; for (i in nt) { if (abs(p(i) - 0.5) < t) continue; c++; if ((p(i) >= 0.5) == y(i)) w++ }; doubleArrayOf(c.toDouble(), w.toDouble()) } }
        out(); out("**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)"); out(); out("| Previsor | 15% mais convictos | 5% | 1% |"); out("|---|---|---|---|")
        fun rowTop(nm: String, t: List<DoubleArray>) = out("| $nm | " + t.joinToString(" | ") { "${pc(it[1] / max(1.0, it[0]))} ± ${pc(se(it[1] / max(1.0, it[0]), it[0].toInt()))} (${fm(it[0] / days, 0)}/dia)" } + " |")
        for (q in Board.TRAINED.indices) rowTop("Modelo: ${Board.TRAINED[q]}", top { tp[it]!![q].toDouble() })
        run { val f = listOf(bands[2][0] + bands[3][0] + bands[4][0] to bands[2][1] + bands[3][1] + bands[4][1], bands[3][0] + bands[4][0] to bands[3][1] + bands[4][1], bands[4][0] to bands[4][1]).map { doubleArrayOf(it.first, it.second) }; rowTop("Fusão dos 100", f) }
        out(); out("| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |"); out("|---|---|---|---|---|"); byHour.forEachIndexed { b, v -> out("| ${b * 4}h–${b * 4 + 4}h | ${v[0].toInt()} | ${pc(v[1] / max(1.0, v[0]))} | ${v[2].toInt()} | ${pc(v[3] / max(1.0, v[2]))} |") }
        out(); out("| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |"); out("|---|---|---|---|---|"); for ((nm, v) in byReg) out("| $nm | ${v[0].toInt()} | ${pc(v[1] / max(1.0, v[0]))} | ${v[2].toInt()} | ${pc(v[3] / max(1.0, v[2]))} |")
        // confusion of the 83% rule
        val cf = Array(2) { IntArray(3) }; for (i in nt) { val u = r.up[i]; val c = if (max(u, 1 - u) < NEED83) 1 else if (u >= 0.5) 2 else 0; cf[if (y(i)) 1 else 0][c]++ }
        val pB = cf[1][2].toDouble() / max(1, cf[0][2] + cf[1][2]); val pS = cf[0][0].toDouble() / max(1, cf[0][0] + cf[1][0]); val rB = cf[1][2].toDouble() / max(1, cf[1].sum()); val rS = cf[0][0].toDouble() / max(1, cf[0].sum())
        fun f1(p: Double, rr: Double) = if (p + rr == 0.0) 0.0 else 2 * p * rr / (p + rr)
        out(); out("Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha ${cf[0].joinToString(" / ")}; verde ${cf[1].joinToString(" / ")}. Precision COMPRA ${pc(pB)}, VENDA ${pc(pS)}; recall COMPRA ${pc(rB)}, VENDA ${pc(rS)}; F1 COMPRA ${fm(f1(pB, rB), 3)}, VENDA ${fm(f1(pS, rS), 3)}; balanced accuracy das entradas ${pc((pB + pS) / 2)}.")
        if (secDays > 0) { out(); out("**Atraso da entrada** (dados de 1 segundo, ${fm(secDays, 0)} dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)"); out(); out("| Segundos depois da abertura | Entradas | Acerto (± EP) |"); out("|---|---|---|")
            delays.forEachIndexed { q, s -> val g = delay[h][q]; val c = g[0] - g[2]; out("| $s | ${g[0]} | ${pc(g[1].toDouble() / max(1, c))} ± ${pc(se(g[1].toDouble() / max(1, c), c))} |") }
            out(); out("**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)"); out(); out("| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |"); out("|---|---|---|---|---|")
            snaps.forEachIndexed { s, m2 -> val g = stage[h][s]; out("| $m2 | ${g[0]} | ${pc(g[1].toDouble() / max(1, g[0]))} | ${g[2]} | ${pc(g[3].toDouble() / max(1, g[2]))} ± ${pc(se(g[3].toDouble() / max(1, g[2]), g[2]))} |") } }
        out()
        fun da(a: DoubleArray, k: Int = 5) = "doubleArrayOf(${a.joinToString(", ") { if (it.isNaN()) "Double.NaN" else if (it == Math.rint(it) && abs(it) < 1e9) "${it.toLong()}.0" else fm(it, k) }})"
        fun q(s: String) = "\"" + s.replace("\"", "'") + "\""
        hzCode += "BoardHz($e, $m, $ties, $hits, ${fm(maj, 5)}, ${fm(pers, 5)}, ${fm(brier, 5)}, ${fm(brierRef, 5)}, ${fm(logloss, 5)}, ${fm(llRef, 5)}, ${fm(ece, 5)}, ${fm(days, 2)},\n            listOf(${thr.joinToString(", ") { da(it, 3) }}),\n            listOf(${bands.joinToString(", ") { da(it) }}),\n            listOf(${calib.joinToString(", ") { da(it) }}),\n            listOf(${bench.joinToString(", ") { q(it.first) + " to " + da(it.second) }}),\n            listOf(${byHour.joinToString(", ") { da(it) }}),\n            listOf(${byReg.joinToString(", ") { q(it.first) + " to " + da(it.second) }}),\n" +
            "            intArrayOf(${r.specN.joinToString(",")}), intArrayOf(${r.specHit.joinToString(",")}),\n            listOf(${if (secDays > 0) delays.indices.joinToString(", ") { da(doubleArrayOf(delays[it].toDouble(), delay[h][it][0].toDouble(), delay[h][it][1].toDouble(), delay[h][it][2].toDouble())) } else ""}),\n            listOf(${if (secDays > 0) snaps.indices.joinToString(", ") { da(doubleArrayOf(snaps[it].toDouble()) + stage[h][it].map { v -> v.toDouble() }) } else ""}))" }

    out("## Os 100 especialistas no teste (expiração de 1 minuto)"); out()
    out("Opina = parcela das velas em que o especialista teve evidência. Acerto = lado da tabela dele contra a vela seguinte, só quando opinou. Peso = coeficiente na fusão (ajustado em conjunto: especialistas parecidos dividem o peso; negativo = a fusão usa a leitura para descontar outro especialista parecido).")
    out(); out("| Código | Especialista | Tipo | Opina | Acerto (± EP) | Peso |"); out("|---|---|---|---|---|---|")
    val r0 = res[0]; val m0 = r0.rows.count { yh[0][it].toInt() != 0 }
    for (k in 0 until N) { val s = Board.specs[k]; val c = r0.specN[k]; val a = r0.specHit[k].toDouble() / max(1, c); out("| ${s.code} | ${s.name} | ${listOf("medido nas velas", "modelo treinado", "derivado dos modelos")[s.kind]} | ${pc(c.toDouble() / m0, 0)} | ${if (c == 0) "sem amostra" else pc(a) + " ± " + pc(se(a, c))} | ${fm(shipped[0].w[k], 3)} |") }
    val silent = (0 until N).count { r0.specN[it] == 0 }; out(); out("Especialistas que não opinaram nenhuma vez no teste: $silent. Especialistas com acerto acima de 50% por mais de 2 erros-padrão: ${(0 until N).count { val c = r0.specN[it]; c > 0 && r0.specHit[it].toDouble() / c - 2 * se(r0.specHit[it].toDouble() / c, c) > 0.5 }}.")
    out(); out("## O que não foi medido"); out(); out("- A cotação da corretora: as velas são da Binance (${if (symbol == "XAUUSD") "PAXG/USDT, referência do ouro, não é o XAUUSD da corretora" else symbol}). A vela da corretora pode abrir e fechar em outro preço.\n- Ativos OTC: não existem neste laboratório e não são simulados.\n- Latência do aparelho e da rede, e o atraso do toque humano além do que a tabela de atraso mostra.\n- Payout variável ao longo do dia: o aplicativo usa o payout que você informa.\n- Nada foi validado em aparelho físico.")
    File(args[5]).writeText(sb.toString())

    File(args[4]).writeText(buildString {
        append("package btc.engine\n\n/** Board of 100 specialists of $symbol: packs for the 1, 2, 3 and 5 minute expiries and their out-of-sample results. GENERATED by `Backtest board` from real M1 candles; do not edit by hand. Report: docs/board-lab-${symbol.lowercase()}.md. */\nobject $obj : BoardLabStats {\n")
        append("    override val symbol = \"$symbol\"; override val train = \"${day(first)} a ${day(iA - 1)}\"; override val tables = \"${day(iA)} a ${day(iB - 1)}\"; override val fusion = \"${day(iB)} a ${day(iC - 1)}\"; override val test = \"${day(iC)} a ${day(n - 1)}\"\n    override val check = \"$check\"\n")
        append("    override val hz: List<BoardHz> by lazy { listOf(\n        ${hzCode.joinToString(",\n        ")}) }\n")
        append("    override val regN: List<IntArray> by lazy { listOf(${r0.regN.joinToString(", ") { "intArrayOf(${it.joinToString(",")})" }}) }\n    override val regHit: List<IntArray> by lazy { listOf(${r0.regHit.joinToString(", ") { "intArrayOf(${it.joinToString(",")})" }}) }\n")
        for (h in 0 until H) packs[h].text().chunked(20_000).forEachIndexed { k, c -> append("    private const val p${h}_$k = \"\"\"$c\"\"\"\n") }
        append("    override val packs: List<HorizonPack> by lazy { listOf(${(0 until H).joinToString(", ") { h -> "HorizonPack.parse(" + packs[h].text().chunked(20_000).indices.joinToString(" + ") { "p${h}_$it" } + ")" }}) }\n}\n") })
    lap("done")
}
