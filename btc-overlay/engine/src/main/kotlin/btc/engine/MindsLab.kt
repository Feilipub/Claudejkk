package btc.engine

import java.io.File
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * MINDS LAB: `minds <csv> <report.md> <MindStats.kt>`. Same data, same 60/40 split, same cost, same desk and the same
 * exits of [RoomStats] as the rooms lab, so the only thing that changes between the plain rooms and the minds is which
 * side is called and when. Every table (context cuts, prior, pattern memory, evidence weights, idea horizon, conviction
 * offsets, room lead, holding times) is fitted on the selection period; the test period is only measured, once.
 */
fun mindsLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = RoomStats.cost; val n = candles.size; val w = RoomCtx.WINDOW
    val nt = SuperRooms.TRADERS; val nf = SuperRooms.FAMILIES; val nc = RoomContext.COUNT; val nv = SuperRooms.VARIANTS; val sigs = MindsModel.SIGS
    val c = DoubleArray(n) { candles[it].close }; val times = LongArray(n) { candles[it].openTime }
    fun f(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(Locale.US, "%.${d}f", x)
    fun pm(x: Double, d: Int = 2) = if (x.isNaN()) "–" else (if (x >= 0) "+" else "") + f(x, d)
    fun day(i: Int) = java.time.Instant.ofEpochMilli(times[i]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s) }
    val t00 = System.currentTimeMillis(); fun log(s: String) { System.err.println("[${(System.currentTimeMillis() - t00) / 1000}s] $s") }

    // ---- one pass over the data: the 150 plain votes, the plain rooms' side, and what every mind perceives ----
    val votes = ByteArray(n * nt); val percs = arrayOfNulls<Perception>(n); val dirsA = ByteArray(n); val keysA = ByteArray(n) { -1 }; val atrs = DoubleArray(n) { Double.NaN }
    IntStream.range(w - 1, n).parallel().forEach { i ->
        val x = RoomCtx(candles.subList(i - w + 1, i + 1)); val v = Rooms.evaluate(x, times[i], emptyMap()) ?: return@forEach
        dirsA[i] = v.dir.toByte(); keysA[i] = v.key.toByte(); atrs[i] = v.atr; percs[i] = Perception.of(x)
        var k = 0; for (r in v.rooms) for (t in r.votes) { votes[i * nt + k] = (if (!t.available) RoomCtx.ABSTAIN else t.dir).toByte(); k++ }
    }
    log("scan done"); val split = (n * 0.6).toInt()

    // ---- the desk and its statistics, as in the rooms and Super Salas labs ----
    class Run(val dirs: ByteArray, val keys: ByteArray)
    val hs = intArrayOf(1, 2, 5)
    class Acc { var cnt = 0; var win = 0; var sum = 0.0; fun add(x: Double) { cnt += 1; if (x > 0) win += 1; sum += x }; val exp get() = if (cnt == 0) Double.NaN else sum / cnt; val wr get() = if (cnt == 0) Double.NaN else win.toDouble() / cnt }
    fun table(r: Run, a: Int, b: Int): Array<Array<Acc>> { val t = Array(27) { Array(3) { Acc() } }
        for (i in max(a, w) until b - 5) { val d = r.dirs[i].toInt(); if (d == 0 || d == r.dirs[i - 1].toInt()) continue
            for (j in hs.indices) t[r.keys[i].toInt()][j].add((c[i + hs[j]] - c[i]) * d - cost) }
        return t }
    fun plansOf(r: Run, a: Int, b: Int): Map<Int, RoomPlan> { val t = table(r, a, b); val m = HashMap<Int, RoomPlan>()
        for (k in 0 until 27) if (t[k][0].cnt >= 200) m[k] = RoomPlan(hs[hs.indices.maxByOrNull { t[k][it].exp }!!], 0, 0.0, 0.0)
        return m }
    fun desk(r: Run, a: Int, b: Int, pl: Map<Int, RoomPlan>): List<RoomTrade> { val dk = RoomsDesk(0, 0, RoomStats.targetAtr, RoomStats.stopAtr, 0.0, RoomStats.flipExit, RoomStats.rearm)
        for (i in max(a, w) until b) { val d = r.dirs[i].toInt(); val k = if (d == 0) -1 else r.keys[i].toInt(); val t = times[i] + 60_000
            dk.update(RoomsView(t, emptyList(), d, k, pl[k], c[i], atrs[i]), c[i], t, candles[i].high, candles[i].low) }
        return dk.trades.toList() }
    /** Result before cost with the stop filled exactly at its level (what the desk records). */
    fun exact(t: RoomTrade) = (t.exit - t.entry) * t.dir
    /** The same with every stop filled at the close of the candle that touched it, better or worse. */
    fun atClose(t: RoomTrade): Double { if (t.why != "STOP") return exact(t); val i = java.util.Arrays.binarySearch(times, t.end - 60_000); return if (i < 0) exact(t) else (c[i] - t.entry) * t.dir }
    class St(l: List<RoomTrade>, days: Double, g: (RoomTrade) -> Double) { val cnt = l.size; val perDay = cnt / days
        private val nets = l.map { g(it) - cost }
        val exp = if (cnt == 0) Double.NaN else nets.average(); val gross = exp + cost; val win = if (cnt == 0) Double.NaN else nets.count { it > 0 } * 100.0 / cnt
        val perDayNet = if (cnt == 0) 0.0 else exp * perDay }

    // ---- fitting, always on a stated range of bars ----
    val hGrid = intArrayOf(2, 3, 5); val oGrid = doubleArrayOf(-0.05, 0.0, 0.05, 0.10); val leads = intArrayOf(1, 2, 3, 4, 6); val minPerDay = 1.0; val hDefault = 3
    /** A move measured in ATR is limited to this size before it enters any average: in dead minutes the ATR is a few cents and one ordinary move is worth a hundred of them. */
    val capAtr = 3.0; fun cap(x: Double) = x.coerceIn(-capAtr, capAtr)
    class Base(val cuts: DoubleArray, val trendEr: Double, val ctx: ByteArray, val pn: IntArray, val pmean: DoubleArray, val pa: DoubleArray)
    fun baseOf(a0: Int, b: Int): Base { val a = max(a0, w)
        val ps = (a until b).mapNotNull { percs[it]?.atrPct }.sorted(); val es = (a until b).mapNotNull { percs[it]?.efficiency }.sorted()
        val cuts = doubleArrayOf(ps[ps.size / 3], ps[ps.size * 2 / 3]); val trendEr = es[es.size / 2]
        val ctx = ByteArray(n) { i -> percs[i]?.let { RoomContext.index(it.atrPct, it.efficiency, cuts, trendEr).toByte() } ?: 0 }
        val pn = IntArray(nt * nc); val ps1 = DoubleArray(nt * nc); val ps2 = DoubleArray(nt * nc)          // each trader writes only its own cells, so the parallel loop needs no lock
        IntStream.range(0, nt).parallel().forEach { k -> for (i in a + 1 until b - TraderMemory.HOLD_BARS) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == RoomCtx.ABSTAIN || d == votes[(i - 1) * nt + k].toInt()) continue
            val g = (c[i + TraderMemory.HOLD_BARS] - c[i]) * d; val q = k * nc + ctx[i]; pn[q]++; ps1[q] += g; ps2[q] += g * g } }
        return Base(cuts, trendEr, ctx, pn, DoubleArray(nt * nc) { if (pn[it] == 0) 0.0 else ps1[it] / pn[it] }, DoubleArray(nt * nc) { MindsModel.shrunk(pn[it], ps1[it], ps2[it]) }) }
    class Pat(val n: IntArray, val mean: DoubleArray, val b: DoubleArray)
    fun patternOf(bs: Base, a0: Int, b: Int, h: Int): Pat { val pn = IntArray(sigs); val s1 = DoubleArray(sigs); val s2 = DoubleArray(sigs)
        for (i in max(a0, w) until b - h) { val p = percs[i] ?: continue; val q = p.baseSig * nc + bs.ctx[i]; val g = cap((c[i + h] - c[i]) / p.atr); pn[q]++; s1[q] += g; s2[q] += g * g }
        return Pat(pn, DoubleArray(sigs) { if (pn[it] == 0) 0.0 else s1[it] / pn[it] }, DoubleArray(sigs) { MindsModel.shrunk(pn[it], s1[it], s2[it]) }) }
    /** Evidence weights of one room: over the calls of its plain rules, mean move in ATR over [h] candles when a piece of evidence agreed with the call minus when it disagreed, scaled so the largest is [MindsModel.W_MAX]. */
    class Wt(val w: DoubleArray, val delta: DoubleArray, val nFor: IntArray, val nAgainst: IntArray)
    fun weightsOf(a0: Int, b: Int, h: Int, room: Int): Wt { val np = IntArray(6); val nm = IntArray(6); val sp = DoubleArray(6); val sm = DoubleArray(6)
        for (k in room * Rooms.SIZE until (room + 1) * Rooms.SIZE) for (i in max(a0, w) + 1 until b - h) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == RoomCtx.ABSTAIN || d == votes[(i - 1) * nt + k].toInt()) continue
            val p = percs[i] ?: continue; val g = cap((c[i + h] - c[i]) * d / p.atr)
            for (j in 0 until 6) { val e = d * p.codes[j]; if (e > 0) { np[j]++; sp[j] += g } else if (e < 0) { nm[j]++; sm[j] += g } } }
        val delta = DoubleArray(6) { if (np[it] < MindsModel.MIN_CASES || nm[it] < MindsModel.MIN_CASES) 0.0 else sp[it] / np[it] - sm[it] / nm[it] }; val top = delta.maxOf { abs(it) }
        return Wt(DoubleArray(6) { if (top <= 0.0) 0.0 else MindsModel.W_MAX * delta[it] / top }, delta, np, nm) }

    // ---- the minds over a range of bars: the same state machine the app steps, one instance per style so the styles run in parallel ----
    val catN = 8
    class Pass(val counts: ByteArray?, val states: ByteArray?, val ideaN: IntArray, val ideaSum: DoubleArray, val occ: LongArray)
    /** Steps every mind from [a] to [b]. Ideas ending in [sa, sb) are counted; with [keep] the per-room votes of every bar are kept; occupancy is counted from [occFrom]. */
    fun pass(m: MindsModel, a: Int, b: Int, sa: Int, sb: Int, keep: Boolean, occFrom: Int = Int.MAX_VALUE, keepStates: Boolean = false): Pass {
        val ideaN = IntArray(nt); val ideaSum = DoubleArray(nt); val occ = LongArray(3 * catN); val counts = if (keep) ByteArray(n * 6) else null; val states = if (keepStates) ByteArray(n * nt) else null
        val fb = if (keep) Array(nf) { ByteArray(n) } else null; val fs = if (keep) Array(nf) { ByteArray(n) } else null; val focc = Array(nf) { LongArray(catN) }
        IntStream.range(0, nf).parallel().forEach { g -> val tm = TraderMinds(m); val k0 = g * nv
            for (i in max(a, w - 1) until b) { val p = percs[i] ?: continue; val s = tm.stepRange(p, votes, i * nt, k0, k0 + nv, times[i])
                for (k in k0 until k0 + nv) { val res = s.result[k]; if (!res.isNaN() && i >= sa && i < sb) { ideaN[k]++; ideaSum[k] += cap(res) }
                    val fl = s.flag[k].toInt(); val st = s.state[k].toInt()
                    if (keep) { val v = TraderMinds.vote(s, k); if (v > 0) fb!![g][i]++ else if (v < 0) fs!![g][i]++ }
                    if (states != null) states[i * nt + k] = (st or (fl shl 4)).toByte()
                    if (i >= occFrom && fl != MindArrays.ABSENT) focc[g][if (fl == MindArrays.CONTEXT) 6 else if (fl == MindArrays.NO_DATA) 7 else st]++ } } }
        for (g in 0 until nf) { val r = g / SuperRooms.ROOM_FAMILIES; for (q in 0 until catN) occ[r * catN + q] += focc[g][q]
            if (counts != null) for (i in max(a, w - 1) until b) { counts[i * 6 + r * 2] = (counts[i * 6 + r * 2] + fb!![g][i]).toByte(); counts[i * 6 + r * 2 + 1] = (counts[i * 6 + r * 2 + 1] + fs!![g][i]).toByte() } }
        return Pass(counts, states, ideaN, ideaSum, occ) }
    fun runOf(counts: ByteArray, lead: Int): Run { val dirs = ByteArray(n); val keys = ByteArray(n) { -1 }
        for (i in 0 until n) { val d0 = TraderMinds.roomDir(counts[i * 6].toInt(), counts[i * 6 + 1].toInt(), lead); val d1 = TraderMinds.roomDir(counts[i * 6 + 2].toInt(), counts[i * 6 + 3].toInt(), lead); val d2 = TraderMinds.roomDir(counts[i * 6 + 4].toInt(), counts[i * 6 + 5].toInt(), lead)
            val d = RoomCtx.sgn((d0 + d1 + d2).toDouble()); dirs[i] = d.toByte(); if (d != 0) keys[i] = ((d0 * d + 1) + (d1 * d + 1) * 3 + (d2 * d + 1) * 9).toByte() }
        return Run(dirs, keys) }
    class Lead(val lead: Int, val run: Run, val plans: Map<Int, RoomPlan>, val sel: List<St>)
    /** The room lead with the best expectancy on [a, b) among those that trade at least [minPerDay] times a day there; the one that trades most when none does. */
    fun leadOf(counts: ByteArray, a: Int, b: Int): Lead { val days = (b - max(a, w)) / 1440.0
        val runs = leads.map { runOf(counts, it) }; val pls = runs.map { plansOf(it, a, b) }; val sts = runs.indices.map { St(desk(runs[it], a, b, pls[it]), days, ::exact) }
        val ok = sts.indices.filter { sts[it].perDay >= minPerDay }; val best = if (ok.isEmpty()) sts.indices.maxByOrNull { sts[it].cnt }!! else ok.maxByOrNull { sts[it].exp }!!
        return Lead(leads[best], runs[best], pls[best], sts) }

    class Fit(val model: MindsModel, val base: Base, val counts: ByteArray, val pass: Pass, val lead: Lead, val hIdeas: Array<IntArray>, val hMean: Array<DoubleArray>, val oIdeas: Array<IntArray>, val oMean: Array<DoubleArray>, val wts: List<Wt>, val pats: List<Pat>)
    /** Fits everything on [a, b) and then runs the fitted minds from [a] to [end]. */
    fun fit(a: Int, b: Int, end: Int, occFrom: Int = Int.MAX_VALUE, keepStates: Boolean = false): Fit { val bs = baseOf(a, b)
        val pats = hGrid.map { patternOf(bs, a, b, it) }; val wts = hGrid.map { h -> (0 until 3).map { weightsOf(a, b, h, it) } }
        fun model(hi: IntArray, off: DoubleArray, lead: Int = 3, plans: Map<Int, RoomPlan> = emptyMap()) = MindsModel(bs.cuts, bs.trendEr, cost, IntArray(3) { hGrid[hi[it]] }, DoubleArray(18) { wts[hi[it / 6]][it / 6].w[it % 6] }, off, lead, bs.pn, bs.pmean, bs.pa,
            IntArray(3 * sigs) { pats[hi[it / sigs]].n[it % sigs] }, DoubleArray(3 * sigs) { pats[hi[it / sigs]].mean[it % sigs] }, DoubleArray(3 * sigs) { pats[hi[it / sigs]].b[it % sigs] }, plans)
        // idea horizon per room: the one whose ideas moved most in their favour, in ATR, on the fitting range
        val hIdeas = Array(hGrid.size) { IntArray(3) }; val hMean = Array(hGrid.size) { DoubleArray(3) { Double.NaN } }
        for (j in hGrid.indices) { val p = pass(model(IntArray(3) { j }, DoubleArray(nf)), a, b, a, b, false)
            for (r in 0 until 3) { var cn = 0; var s = 0.0; for (k in r * Rooms.SIZE until (r + 1) * Rooms.SIZE) { cn += p.ideaN[k]; s += p.ideaSum[k] }; hIdeas[j][r] = cn; if (cn > 0) hMean[j][r] = s / cn } }
        val hi = IntArray(3) { r -> hGrid.indices.filter { hIdeas[it][r] >= MindsModel.MIN_CASES }.maxByOrNull { hMean[it][r] } ?: hGrid.indexOf(hDefault) }
        // conviction offset per style: same criterion, with the horizons just chosen
        val oIdeas = Array(oGrid.size) { IntArray(nf) }; val oMean = Array(oGrid.size) { DoubleArray(nf) { Double.NaN } }
        for (j in oGrid.indices) { val p = pass(model(hi, DoubleArray(nf) { oGrid[j] }), a, b, a, b, false)
            for (g in 0 until nf) { var cn = 0; var s = 0.0; for (k in g * nv until (g + 1) * nv) { cn += p.ideaN[k]; s += p.ideaSum[k] }; oIdeas[j][g] = cn; if (cn > 0) oMean[j][g] = s / cn } }
        val off = DoubleArray(nf) { g -> oGrid.indices.filter { oIdeas[it][g] >= MindsModel.MIN_CASES }.maxByOrNull { oMean[it][g] }?.let { oGrid[it] } ?: 0.0 }
        val m0 = model(hi, off); val p = pass(m0, a, end, a, b, true, occFrom, keepStates); val ld = leadOf(p.counts!!, a, b)
        return Fit(model(hi, off, ld.lead, ld.plans), bs, p.counts, p, ld, hIdeas, hMean, oIdeas, oMean, (0 until 3).map { wts[hi[it]][it] }, (0 until 3).map { pats[hi[it]] }) }

    // ================= selection period: fit; test period: measure =================
    val runA = Run(dirsA, keysA); val plansA = plansOf(runA, 0, split)
    val main = fit(0, split, n, split, true); log("main fit done: H=${main.model.horizon.toList()} lead=${main.lead.lead}")
    class Variant(val name: String, val what: String, val run: Run, val plans: Map<Int, RoomPlan>, val lead: Int) {
        val selTrades = desk(run, 0, split, plans); val trades = desk(run, split, n, plans) }
    fun ablation(name: String, what: String, m: MindsModel): Variant { val p = pass(m, 0, n, 0, 0, true); val ld = leadOf(p.counts!!, 0, split); return Variant(name, what, ld.run, ld.plans, ld.lead) }
    val vA = Variant("A", "salas atuais (150 regras, um voto por trader)", runA, plansA, Rooms.MIN_LEAD)
    val vM = Variant("M", "mentes (150 traders com tese, convicção, gatilho, invalidação e pausa)", main.lead.run, main.lead.plans, main.lead.lead)
    val variants = listOf(vA, vM,
        ablation("M−I", "mentes sem intuição (I = 0)", main.model.with(useA = false, useB = false)),
        ablation("M·a", "mentes só com a parte a da intuição (histórico do trader no contexto)", main.model.with(useB = false)),
        ablation("M·b", "mentes só com a parte b da intuição (memória de padrões)", main.model.with(useA = false)),
        ablation("M/30", "uma mente por família (30 votantes em vez de 150; só ablação)", main.model.with(onePerFamily = true)))
    log("ablations done")

    // ---- block bootstrap by UTC day ----
    val day0 = times[split] / 86_400_000; val nDays = (times[n - 1] / 86_400_000 - day0 + 1).toInt(); val reps = 2000; val seed = 20261204L
    val rng = java.util.SplittableRandom(seed); val mult = Array(reps) { val m = IntArray(nDays); repeat(nDays) { m[rng.nextInt(nDays)]++ }; m }
    class Daily(l: List<RoomTrade>, g: (RoomTrade) -> Double) { val cnt = DoubleArray(nDays); val net = DoubleArray(nDays); val win = DoubleArray(nDays)
        init { for (t in l) { val d = (t.start / 86_400_000 - day0).toInt().coerceIn(0, nDays - 1); val x = g(t) - cost; cnt[d] += 1.0; net[d] += x; if (x > 0) win[d] += 1.0 } } }
    fun dot(m: IntArray, x: DoubleArray): Double { var s = 0.0; for (d in 0 until nDays) s += m[d] * x[d]; return s }
    /** Standard error of a statistic of the days: its standard deviation over [reps] resamples of whole UTC days with replacement. */
    fun se(stat: (IntArray) -> Double): Double { val xs = mult.map(stat).filter { !it.isNaN() }; if (xs.size < 2) return Double.NaN; val mu = xs.average(); return sqrt(xs.sumOf { (it - mu) * (it - mu) } / (xs.size - 1)) }
    fun ratio(m: IntArray, a: DoubleArray, b: DoubleArray): Double { val den = dot(m, b); return if (den <= 0.0) Double.NaN else dot(m, a) / den }
    val tstDays = (n - split) / 1440.0; val selDays = (split - w) / 1440.0
    class Row(val v: Variant, g: (RoomTrade) -> Double, baseD: Daily?) { val st = St(v.trades, tstDays, g); val d = Daily(v.trades, g)
        val seExp = se { ratio(it, d.net, d.cnt) }; val seDay = se { dot(it, d.net) / nDays }; val sePerDay = se { dot(it, d.cnt) / nDays }; val seWin = se { ratio(it, d.win, d.cnt) * 100 }
        val seDiff = if (baseD == null) Double.NaN else se { ratio(it, d.net, d.cnt) - ratio(it, baseD.net, baseD.cnt) }
        val dayDiff = if (baseD == null) Double.NaN else (d.net.sum() - baseD.net.sum()) / nDays
        val seDayDiff = if (baseD == null) Double.NaN else se { m -> var s = 0.0; for (q in 0 until nDays) s += m[q] * (d.net[q] - baseD.net[q]); s / nDays } }
    val baseExact = Daily(vA.trades, ::exact); val baseClose = Daily(vA.trades, ::atClose)
    val rows = variants.map { Row(it, ::exact, if (it === vA) null else baseExact) }; val rowsClose = variants.map { Row(it, ::atClose, if (it === vA) null else baseClose) }
    val rA = rows[0]; val rM = rows[1]; val diff = rM.st.exp - rA.st.exp
    log("bootstrap done")

    // ---- walk-forward: five consecutive segments, fit on k, measure on k+1 ----
    val seg = IntArray(6) { w + ((n - w).toLong() * it / 5).toInt() }
    class Fold(val a: Int, val b: Int, val e: Int, val sa: St, val sm: St, val model: MindsModel)
    val folds = (0 until 4).map { k -> val fa = seg[k]; val fb = seg[k + 1]; val fc = seg[k + 2]; val d2 = (fc - fb) / 1440.0; val ft = fit(fa, fb, fc)
        Fold(fa, fb, fc, St(desk(runA, fb, fc, plansOf(runA, fa, fb)), d2, ::exact), St(desk(ft.lead.run, fb, fc, ft.lead.plans), d2, ::exact), ft.model) }
    val foldWins = folds.count { !it.sm.exp.isNaN() && it.sm.exp > it.sa.exp }
    log("walk-forward done")

    // ---- the decision rule, written before any number is read ----
    val clear = !diff.isNaN() && !rM.seDiff.isNaN() && diff > 2 * rM.seDiff; val foldsOk = foldWins >= 3; val tradesOk = rM.st.cnt > 0 && rM.st.perDay <= rA.st.perDay
    val ruleMet = clear && foldsOk && tradesOk
    /**
     * False since the second run: two defects were corrected after the test numbers of the first run had been seen (report, section 12),
     * so this run is not the single untouched measurement the rule asks for and cannot switch the alerts over by itself.
     * Set it back to true only for a run on a test period nobody has looked at.
     */
    val pristine = false
    val drive = ruleMet && pristine

    // ---- replay check: does the start-up replay of the app land on the state of the continuous run measured here ----
    val model = main.model; val samples = 300; var sameState = 0L; var seen = 0L; var sameDir = 0; var sameRooms = 0; var checked = 0
    for (j in 0 until samples) { val i = split + TraderMinds.CANDLES + ((n - split - TraderMinds.CANDLES - 1).toLong() * j / samples).toInt()
        val v = TraderMinds(model).replay(candles.subList(i - TraderMinds.CANDLES + 1, i + 1)) ?: continue; checked++
        for (k in 0 until nt) { seen++; val code = main.pass.states!![i * nt + k].toInt(); val st = code and 15; val fl = code shr 4
            if (v.state(k).ordinal == st && (v.available(k) == (fl == MindArrays.OK && st <= TraderMinds.IN_IDEA))) sameState++ }
        if (v.dir == vM.run.dirs[i].toInt()) sameDir++
        if ((0 until 3).all { r -> v.rooms[r].buy == main.counts[i * 6 + r * 2].toInt() && v.rooms[r].sell == main.counts[i * 6 + r * 2 + 1].toInt() }) sameRooms++ }

    // ---- benchmark: consecutive closed candles of the test period, one evaluation at a time ----
    val runs = 20_000; val warmup = 3000
    fun bench(body: (Int) -> Int): Pair<Double, Double> { val ns = LongArray(runs); var sink = 0
        for (j in 0 until warmup + runs) { val i = split + 1000 + j; val t = System.nanoTime(); sink += body(i); if (j >= warmup) ns[j - warmup] = System.nanoTime() - t }
        if (sink == Int.MIN_VALUE) println(sink); ns.sort(); return ns.average() / 1000 to ns[(runs * 0.99).toInt()] / 1000.0 }
    val bToday = bench { i -> SuperRooms.evaluate(candles.subList(i - SuperRooms.CANDLES + 1, i + 1), times[i])?.dir ?: 0 }
    val tm1 = TraderMinds(model); val bStep = bench { i -> tm1.step(candles.subList(i - w + 1, i + 1))?.dir ?: 0 }
    val tm2 = TraderMinds(model); val bText = bench { i -> val v = tm2.step(candles.subList(i - w + 1, i + 1)); var s = v?.dir ?: 0; if (v != null) for (k in 0 until nt) s += v.thought(k).length + v.action(k).length; s }
    val tm3 = TraderMinds(model); val scans = arrayOfNulls<SuperRooms.Scan>(1)
    val bShared = run { val ns = LongArray(runs); var sink = 0
        for (j in 0 until warmup + runs) { val i = split + 1000 + j; scans[0] = SuperRooms.scan(candles.subList(i - SuperRooms.CANDLES + 1, i + 1), times[i]); val sc = scans[0] ?: continue
            val t = System.nanoTime(); sink += tm3.step(sc, times[i])?.dir ?: 0; if (j >= warmup) ns[j - warmup] = System.nanoTime() - t }
        if (sink == Int.MIN_VALUE) println(sink); ns.sort(); ns.average() / 1000 to ns[(runs * 0.99).toInt()] / 1000.0 }
    val bReplay = run { val t = System.nanoTime(); var s = 0; val k = 50; for (j in 0 until k) { val i = split + 5000 + j * 97; s += TraderMinds(model).replay(candles.subList(i - TraderMinds.CANDLES + 1, i + 1))?.dir ?: 0 }; if (s == Int.MIN_VALUE) println(s); (System.nanoTime() - t) / 1e6 / k }
    log("benchmark done")

    // ================= report =================
    val tried = hGrid.size * 3 + oGrid.size * nf + leads.size
    out("# Laboratório das mentes dos traders"); out()
    out("Dados reais Binance BTCUSDT M1, ${day(w)} a ${day(n - 1)} ($n candles). Custo por operação: US$ ${f(cost)} por 1 BTC (ida e volta). Período de escolha (tudo que é ajustado sai daqui): ${day(w)} a ${day(split - 1)}. Período de teste, nunca usado em nenhum ajuste e medido uma única vez: ${day(split)} a ${day(n - 1)}.")
    out("Mesma mesa de alertas do laboratório das salas (`RoomsDesk`), mesmas saídas já escolhidas lá (`RoomStats`: alvo ${RoomStats.targetAtr} ATR, stop ${RoomStats.stopAtr} ATR, " + (if (RoomStats.flipExit) "fecha na virada" else "não fecha na virada") + ", " + (if (RoomStats.rearm) "reentra no mesmo lado" else "não reentra no mesmo lado") + "). Só muda quem diz o lado: as salas atuais (A) ou as mentes (M). O tempo de cada combinação de salas é escolhido para cada variante pelo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).")
    out(); out("Uma \"mente\" é uma máquina de estados determinística sobre a regra fixa do trader: tese, convicção, gatilho, invalidação e pausa. Não há sorteio, modelo de linguagem nem aprendizado no aparelho. A \"intuição\" é uma contagem com média tirada das tabelas deste arquivo, sempre com o número de casos. Nenhum trader tem noção de tamanho de posição e nada aqui envia ordem.")
    out(); out("**XAUUSD: não medido.** Não há histórico de XAUUSD neste laboratório; nenhum número deste relatório vale para ele. Somente M1 foi medido.")

    out(); out("## 1. Regra de decisão (fixada antes da medição)"); out()
    out("As mentes só passam a dirigir os alertas se, no período de teste, as três condições valerem juntas:"); out()
    out("1. a expectativa líquida por operação das mentes supera a das salas atuais por mais de 2 erros-padrão da diferença (erro-padrão por bootstrap em blocos de dia UTC, pareado);")
    out("2. as mentes têm expectativa maior que as salas atuais em pelo menos 3 dos 4 trechos do walk-forward;")
    out("3. as operações por dia das mentes não passam das operações por dia das salas atuais.")
    out(); out("Em qualquer outro caso `MindStats.mindsDriveAlerts = false` e as mentes ficam como informação na tela. A regra compara as mentes com as salas atuais; ela não diz que alguma das duas paga o custo — isso está na seção 3.")

    out(); out("## 2. O que foi ajustado no período de escolha"); out()
    out("Alternativas experimentadas, todas julgadas só no período de escolha: $tried (${hGrid.size} horizontes × 3 salas; ${oGrid.size} deslocamentos de convicção × $nf estilos; ${leads.size} vantagens mínimas de sala). Os pesos da evidência, a memória de padrões, o histórico por contexto e os cortes de contexto saem de fórmula fechada (1 alternativa cada). Cada ablação da seção 3 escolhe a própria vantagem mínima e os próprios tempos na escolha (${leads.size} alternativas cada). Constantes fixadas sem busca: limiares da percepção (`Perception`), θ base ${f(MindsModel.THETA_BASE)} + ${f(MindsModel.THETA_STEP)} por variante, paciência ${MindsModel.PATIENCE.joinToString("/")} candles × (1 + v/2), pausa H × (1 + v) com teto de ${MindsModel.COOL_MAX}, ganho da intuição ${f(MindsModel.I_GAIN)} por desvio, tetos ±${f(MindsModel.I_PART_MAX)} por parte e ±${f(MindsModel.I_MAX)} no total, peso máximo ${f(MindsModel.W_MAX)}.")
    out(); out("Contexto: cortes de volatilidade ${f(main.base.cuts[0], 5)}% e ${f(main.base.cuts[1], 5)}% (tercis), eficiência direcional a partir de ${f(main.base.trendEr, 4)} (mediana). Células trader × contexto com histórico ruim (o trader não vota nelas): ${main.model.badCells} de ${nt * nc}.")
    out(); out("### Horizonte da ideia (H) por sala"); out()
    out("Critério: resultado médio das ideias, em ATR, antes do custo, com deslocamento 0. Mínimo de ${MindsModel.MIN_CASES} ideias. Em todas as médias em ATR deste relatório cada movimento é limitado a ±${f(capAtr, 0)} ATR antes de entrar na média (em minutos mortos o ATR vale centavos e um movimento comum vale cem deles)."); out()
    out("| Sala | " + hGrid.joinToString(" | ") { "H=$it: ideias | H=$it: média (ATR)" } + " | Escolhido |"); out("|---|" + hGrid.joinToString("") { "---|---|" } + "---|")
    for (r in 0 until 3) out("| ${Rooms.names[r]} | " + hGrid.indices.joinToString(" | ") { "${main.hIdeas[it][r]} | ${f(main.hMean[it][r], 4)}" } + " | ${main.model.horizon[r]} |")
    out(); out("### Pesos da evidência (w) por sala"); out()
    out("Medidos nas chamadas das regras da sala: movimento médio em ATR no horizonte da sala quando a evidência concordava com a chamada menos quando discordava (Δ). w = ${f(MindsModel.W_MAX)} × Δ / maior |Δ| da sala; 0 quando um dos lados tem menos de ${MindsModel.MIN_CASES} casos. Peso negativo = naquela sala a evidência valeu ao contrário."); out()
    out("| Sala | Evidência | Casos a favor | Casos contra | Δ (ATR) | w |"); out("|---|---|---|---|---|---|")
    for (r in 0 until 3) for (j in 0 until 6) out("| ${Rooms.names[r]} | ${Perception.EVIDENCE[j]} | ${main.wts[r].nFor[j]} | ${main.wts[r].nAgainst[j]} | ${f(main.wts[r].delta[j], 4)} | ${f(main.wts[r].w[j], 3)} |")
    out(); out("### Deslocamento de convicção por estilo"); out()
    out("θ do trader = ${f(MindsModel.THETA_BASE)} + ${f(MindsModel.THETA_STEP)} × variante + deslocamento do estilo. Critério: resultado médio das ideias do estilo em ATR; mínimo de ${MindsModel.MIN_CASES} ideias, senão 0."); out()
    out("| Sala | Estilo | " + oGrid.joinToString(" | ") { "${pm(it)}: ideias | média" } + " | Escolhido |"); out("|---|---|" + oGrid.joinToString("") { "---|---|" } + "---|")
    for (g in 0 until nf) out("| ${Rooms.names[g / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[g * nv].style} | " + oGrid.indices.joinToString(" | ") { "${main.oIdeas[it][g]} | ${f(main.oMean[it][g], 4)}" } + " | ${pm(main.model.thetaOffset[g])} |")
    out(); out("### Vantagem mínima de sala"); out()
    out("Uma sala de mentes toma lado quando um lado lidera por L mentes em ideia e tem pelo menos o dobro do outro. Critério: maior expectativa da mesa na escolha entre as que operam pelo menos ${f(minPerDay, 0)} vez por dia."); out()
    out("| L | Escolha: operações por dia | Escolha: expectativa |"); out("|---|---|---|")
    for (j in leads.indices) out("| ${leads[j]}${if (leads[j] == main.lead.lead) " (escolhida)" else ""} | ${f(main.lead.sel[j].perDay, 1)} | ${f(main.lead.sel[j].exp)} |")

    out(); out("## 3. Resultado no período de teste (stop exato no nível)"); out()
    out("US$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC ($reps reamostragens de $nDays dias inteiros com reposição; gerador de semente fixa $seed, usado só nesta estatística do laboratório). \"Diferença para A\" é pareada: as duas séries são reamostradas nos mesmos dias."); out()
    out("| Variante | O que é | L | Operações | Por dia | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
    fun line(r: Row) = "| ${r.v.name} | ${r.v.what} | ${r.v.lead} | ${r.st.cnt} | ${f(r.st.perDay, 1)} ± ${f(r.sePerDay, 1)} | ${f(r.st.exp)} ± ${f(r.seExp)} | ${f(r.st.gross)} ± ${f(r.seExp)} | ${f(r.st.win, 1)}% ± ${f(r.seWin, 1)} | ${f(r.st.perDayNet, 0)} ± ${f(r.seDay, 0)} | " +
        (if (r.v === vA) "– | – |" else "${pm(r.st.exp - rA.st.exp)} ± ${f(r.seDiff)} | ${pm(r.dayDiff, 0)} ± ${f(r.seDayDiff, 0)} |")
    for (r in rows) out(line(r))
    out(); out("Na escolha, a mesma mesa: " + variants.joinToString("; ") { v -> val s = St(v.selTrades, selDays, ::exact); "${v.name} ${f(s.exp)} por operação, ${f(s.perDay, 1)} por dia" } + ".")
    val paying = rows.filter { it.st.exp > 0 }
    out(); out(if (paying.isEmpty()) "**Nenhuma variante paga o custo no teste: todas têm expectativa líquida negativa.** Uma diferença a favor das mentes, quando existe, é perder menos por operação, não ganhar." else "Variantes com expectativa líquida acima de zero no teste: ${paying.joinToString(", ") { it.v.name }}. Leia com o erro-padrão ao lado: um número positivo dentro de 2 erros-padrão de zero não está demonstrado.")
    out("O líquido por dia mistura duas coisas: quanto se perde por operação e quantas operações se faz. Uma variante que opera menos perde menos por dia mesmo sem acertar mais; por isso a regra de decisão usa a expectativa por operação.")

    out(); out("## 4. Stop no fechamento do candle"); out()
    out("Mesmos alertas, com todo stop preenchido no fechamento do candle que o tocou (melhor ou pior), como no laboratório das salas. Não é um limite: a saída real pode ser pior."); out()
    out("| Variante | Operações | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia |"); out("|---|---|---|---|---|---|---|---|")
    for (r in rowsClose) out("| ${r.v.name} | ${r.st.cnt} | ${f(r.st.exp)} ± ${f(r.seExp)} | ${f(r.st.gross)} ± ${f(r.seExp)} | ${f(r.st.win, 1)}% ± ${f(r.seWin, 1)} | ${f(r.st.perDayNet, 0)} ± ${f(r.seDay, 0)} | " + (if (r.v === vA) "– | – |" else "${pm(r.st.exp - rowsClose[0].st.exp)} ± ${f(r.seDiff)} | ${pm(r.dayDiff, 0)} ± ${f(r.seDayDiff, 0)} |"))
    val diffClose = rowsClose[1].st.exp - rowsClose[0].st.exp; val clearClose = !diffClose.isNaN() && diffClose > 2 * rowsClose[1].seDiff
    out(); out("Neste cenário a diferença M − A é ${pm(diffClose)} ± ${f(rowsClose[1].seDiff)} por operação: " + (if (clearClose) "passa de 2 erros-padrão." else "não passa de 2 erros-padrão.") + " A decisão usa o stop exato (seção 3), que é o que a mesa registra; este cenário é informado ao lado.")

    out(); out("## 5. Walk-forward"); out()
    out("O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha tudo (cortes de contexto, histórico, memória de padrões, pesos, horizontes, deslocamentos, vantagem mínima e tempos) é ajustado no trecho k e medido no trecho k+1, com as mentes começando do zero no início do trecho k."); out()
    out("| Ajuste | Medição | A: operações | A: por dia | A: líquido | M: operações | M: por dia | M: líquido | M: bruto | M − A | H por sala | L |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for (fo in folds) out("| ${day(fo.a)} a ${day(fo.b - 1)} | ${day(fo.b)} a ${day(fo.e - 1)} | ${fo.sa.cnt} | ${f(fo.sa.perDay, 1)} | ${f(fo.sa.exp)} | ${fo.sm.cnt} | ${f(fo.sm.perDay, 1)} | ${f(fo.sm.exp)} | ${f(fo.sm.gross)} | ${pm(fo.sm.exp - fo.sa.exp)} | ${fo.model.horizon.joinToString("/")} | ${fo.model.lead} |")
    out(); out("As mentes tiveram expectativa maior que as salas atuais em $foldWins de ${folds.size} trechos; ficaram acima de zero depois do custo em ${folds.count { it.sm.exp > 0 }} de ${folds.size}.")

    out(); out("## 6. Ocupação dos estados no teste"); out()
    out("Parcela do tempo (trader × candle) em cada estado, por sala. \"Contexto ruim\" e \"sem dados\" são contados à parte do estado: o trader não vota nesses candles."); out()
    out("| Sala | observando | armando | pronto | na ideia | invalidado | parado | contexto ruim (não vota) | sem dados (não vota) |"); out("|---|---|---|---|---|---|---|---|---|")
    for (r in 0 until 3) { val tot = (0 until catN).sumOf { main.pass.occ[r * catN + it] }.toDouble(); out("| ${Rooms.names[r]} | " + (0 until catN).joinToString(" | ") { f(main.pass.occ[r * catN + it] * 100.0 / tot, 2) + "%" } + " |") }
    val sCnt = IntArray(3); var cpN = 0; var bqHeld = 0; var bqTrap = 0; var pN = 0
    for (i in split until n) { val p = percs[i] ?: continue; pN++; sCnt[p.structure + 1]++; if (p.compression) cpN++; if (p.breakQuality > 0) bqHeld++ else if (p.breakQuality < 0) bqTrap++ }
    out(); out("Percepção no teste ($pN candles): estrutura de alta em ${f(sCnt[2] * 100.0 / pN, 1)}%, de baixa em ${f(sCnt[0] * 100.0 / pN, 1)}%, indefinida em ${f(sCnt[1] * 100.0 / pN, 1)}%; compressão em ${f(cpN * 100.0 / pN, 2)}%; rompimento sustentado em ${f(bqHeld * 100.0 / pN, 1)}% e armadilha em ${f(bqTrap * 100.0 / pN, 1)}% dos candles.")

    out(); out("## 7. Memória de padrões"); out()
    out("Assinatura = estrutura (3) × terço do fechamento no candle (3) × compressão (2) × nível perto/longe (2) × contexto (6) = $sigs células por sala. Valor = movimento médio em ATR no horizonte da sala, todos os candles da escolha. Janelas sobrepostas: o desvio usado para encolher a média é otimista, por isso o termo b é limitado a ±${f(MindsModel.I_PART_MAX)} e vale 0 abaixo de ${MindsModel.MIN_CASES} casos."); out()
    out("| Sala | H | Células com casos | Células com ${MindsModel.MIN_CASES}+ casos | Menor | Mediana | Maior | Média mínima (ATR) | Média máxima (ATR) | Células com \\|b\\| ≥ 0.02 |"); out("|---|---|---|---|---|---|---|---|---|---|")
    for (r in 0 until 3) { val p = main.pats[r]; val used = p.n.filter { it > 0 }.sorted(); val ok = p.n.indices.filter { p.n[it] >= MindsModel.MIN_CASES }
        out("| ${Rooms.names[r]} | ${main.model.horizon[r]} | ${used.size} | ${ok.size} | ${used.firstOrNull() ?: 0} | ${if (used.isEmpty()) 0 else used[used.size / 2]} | ${used.lastOrNull() ?: 0} | ${f(ok.minOfOrNull { p.mean[it] } ?: Double.NaN, 4)} | ${f(ok.maxOfOrNull { p.mean[it] } ?: Double.NaN, 4)} | ${ok.count { abs(p.b[it]) >= 0.02 }} |") }
    val aN = main.base.pn.count { it >= MindsModel.MIN_CASES }
    out(); out("Parte a (histórico do trader no contexto): $aN de ${nt * nc} células com ${MindsModel.MIN_CASES}+ chamadas; termo a entre ${f(main.base.pa.min(), 3)} e ${f(main.base.pa.max(), 3)}.")

    out(); out("## 8. Estado ao ligar o aplicativo"); out()
    out("O laboratório mede as mentes como uma sequência contínua desde o início do período. O aplicativo, ao ligar, reconstrói o estado repassando os últimos ${TraderMinds.REPLAY_BARS} candles fechados (`TraderMinds.replay`, N = ${TraderMinds.REPLAY_BARS}, o mesmo valor usado aqui) e depois segue candle a candle como o laboratório. Conferência em $checked pontos espalhados pelo teste, comparando o estado reconstruído com o da sequência contínua:"); out()
    out("| Estados de trader iguais | Contagem de votos das três salas igual | Lado geral igual |"); out("|---|---|---|")
    out("| ${f(sameState * 100.0 / max(1L, seen), 2)}% | ${f(sameRooms * 100.0 / max(1, checked), 1)}% | ${f(sameDir * 100.0 / max(1, checked), 1)}% |")
    out(); out(if (sameState == seen && sameRooms == checked) "Nos pontos conferidos a reconstrução chegou ao mesmo estado da sequência contínua. É uma amostra, não uma prova: uma tese já usada ou uma sequência de perdas de antes da janela pode, em princípio, fazer os primeiros candles depois de ligar diferirem do que foi medido aqui."
        else "Onde difere, a causa é memória mais longa que N: uma sequência de perdas ou uma tese já usada de antes da janela. Depois de ligar, os primeiros candles podem portanto diferir do que foi medido aqui nessa proporção.")

    out(); out("## 9. Tempo de avaliação"); out()
    out("$runs avaliações em candles fechados consecutivos do teste, uma por vez, depois de $warmup de aquecimento. Medido nesta máquina de laboratório (JVM, ${Runtime.getRuntime().availableProcessors()} núcleos), não no celular: no aparelho o tempo não está medido."); out()
    out("| O que | Média (µs) | p99 (µs) |"); out("|---|---|---|")
    out("| Hoje: Super Salas (`SuperRooms.evaluate`) | ${f(bToday.first, 0)} | ${f(bToday.second, 0)} |")
    out("| Mentes sozinhas (`TraderMinds.step(candles)`: 150 votos, percepção, 150 máquinas, leitura) | ${f(bStep.first, 0)} | ${f(bStep.second, 0)} |")
    out("| Mentes sobre a leitura já feita pelas Super Salas (`TraderMinds.step(scan, time)`) | ${f(bShared.first, 0)} | ${f(bShared.second, 0)} |")
    out("| Mentes sozinhas + os 150 pensamentos e ações | ${f(bText.first, 0)} | ${f(bText.second, 0)} |")
    out(); out("Acréscimo médio sobre hoje: +${f(bStep.first, 0)} µs chamando as mentes à parte, +${f(bShared.first, 0)} µs reaproveitando a leitura das Super Salas (meta: no máximo +30 µs). Reconstrução ao ligar (`replay` de ${TraderMinds.REPLAY_BARS} candles): ${f(bReplay, 1)} ms em média.")

    out(); out("## 10. Decisão"); out()
    out("| Condição | Medido | Vale? |"); out("|---|---|---|")
    out("| M − A por operação > 2 erros-padrão | ${pm(diff)} contra 2 × ${f(rM.seDiff)} = ${f(2 * rM.seDiff)} | ${if (clear) "sim" else "não"} |")
    out("| M melhor que A em 3 de 4 trechos | $foldWins de ${folds.size} | ${if (foldsOk) "sim" else "não"} |")
    out("| Operações por dia de M não passam das de A | ${f(rM.st.perDay, 1)} contra ${f(rA.st.perDay, 1)} | ${if (tradesOk) "sim" else "não"} |")
    out()
    if (ruleMet && !pristine) { out("**As três condições valeram nesta rodada, mas `mindsDriveAlerts = false`: as mentes ficam só como informação na tela e os alertas continuam vindo das salas como hoje.** Motivo: esta é a segunda rodada, feita depois de corrigir dois defeitos com os números do teste da primeira já vistos (seção 12). Na primeira rodada, a única intocada, a condição 1 não valeu (+0.13 ± 0.37). Uma chave que passa de `false` para `true` numa rodada repetida não é aceita sozinha; para ligar é preciso confirmar em dados que ninguém viu (novos meses de candles), sem mudar nada.")
        out(); out("Outros dois motivos para a cautela, medidos nesta rodada: com o stop preenchido no fechamento do candle a vantagem some (${pm(diffClose)} ± ${f(rowsClose[1].seDiff)}, seção 4), ou seja, ela depende de sair exatamente no nível do stop; e a expectativa líquida das mentes continua negativa (${f(rM.st.exp)} por operação): perdem menos que as salas, não ganham.") }
    else if (drive) { out("**As três condições valeram: `mindsDriveAlerts = true`.** As mentes passam a dizer o lado dos alertas.")
        if (rM.st.exp <= 0) out("**Atenção: mesmo assim a expectativa líquida das mentes no teste é negativa (${f(rM.st.exp)} por operação).** A regra mede se as mentes são melhores que as salas atuais, não se pagam o custo. Elas perdem menos; não ganham.") }
    else out("**As condições não valeram juntas: `mindsDriveAlerts = false`. As mentes são só informação na tela; os alertas continuam vindo das salas como hoje.**" + (if (diff < 0) " No teste as mentes foram piores que as salas atuais por operação (${pm(diff)})." else if (!clear) " A diferença por operação a favor das mentes (${pm(diff)}) não passa de 2 erros-padrão: não dá para separar do acaso." else ""))
    out(); out("O que este relatório não mede: o candle em formação (`peek`), o aparelho, XAUUSD, e qualquer execução real (derrapagem além do cenário da seção 4). Nada aqui é promessa de acerto ou de lucro.")
    out(); out("## 11. O que foi simplificado em relação ao desenho"); out()
    for (s in listOf(
        "Níveis para a qualidade do rompimento: só o extremo de ${Perception.BREAK_BARS} candles (rompimento nos últimos ${Perception.BREAK_LOOK} candles, ou furo e volta no próprio candle); os pivôs e números redondos entram na distância e nos toques, não no rompimento.",
        "Terço do fechamento no candle: cortes fixos em 1/3 e 2/3, não tercis medidos.",
        "Fatos do candle (corpo, pavios, inside/outside, NR7, engolfo) são calculados e mostrados, mas a convicção usa só as seis evidências do desenho (estrutura, pullback, fechamento, rompimento, nível, esforço × resultado).",
        "Pesos w: medidos nas chamadas das regras (não nas entradas das mentes) e normalizados para o maior valer ${f(MindsModel.W_MAX)}.",
        "Parte a da intuição: z da média antes do custo das chamadas do trader no contexto (segurando ${TraderMemory.HOLD_BARS} candles), encolhido por n / (n + ${MindsModel.MIN_CASES}); recalculada aqui com a mesma definição do histórico das Super Salas.",
        "Ideia perdida = terminou com o preço contra a entrada (antes do custo) ou foi invalidada. Com o custo quase toda ideia de poucos candles perde e todos ficariam parados sempre.",
        "Queda de convicção: abaixo de θ o trader volta de pronto para armando; abaixo de ${f(MindsModel.K_NEUTRAL)} larga a tese. Uma tese largada, vencida ou já operada só volta quando muda (novo pivô confirmado ou a regra dispara de novo).",
        "O gatilho exige que o trader já estivesse pronto no candle anterior; tese, convicção e entrada nunca acontecem no mesmo candle.",
        "Invalidação: um único nível, o mais próximo entre o pivô atrás da entrada e 1 ATR contra.",
        "Sequência de perdas esquecida depois de ${TraderMinds.FORGET_BARS} candles sem nova perda, para o estado depender de um passado limitado.",
        "Contagem ponderada: cada voto pesa a convicção do trader na entrada; o lado da sala usa a contagem simples.",
        "Sala Tendência: a regra é o viés, mas o viés fica de pé pela paciência do trader mesmo se a regra se calar (como a tese da Reversão); sem isso os estilos cuja regra vale um candle só nunca chegariam ao gatilho.",
        "Médias em ATR (ideias, pesos, memória de padrões) com cada movimento limitado a ±${f(capAtr, 0)} ATR. O palpite citado pelo trader é essa média limitada.",
        "Erro-padrão do walk-forward não calculado: só a contagem de trechos, como pede a regra.",
    )) out("- $s")
    out(); out("## 12. Correções feitas depois de ver números do teste"); out()
    out("Este laboratório foi rodado duas vezes. A primeira rodada mostrou, nas tabelas do período de ESCOLHA (seção 2), dois defeitos do código; os dois foram corrigidos e o laboratório foi rodado de novo, uma vez. Os números do teste da primeira rodada já tinham sido vistos, por isso ficam registrados aqui:"); out()
    out("- Primeira rodada, teste: A −4.10 por operação (237.8 por dia); M −3.97 ± 0.35 (95.4 por dia); M − A = +0.13 ± 0.37; walk-forward 4 de 4; `mindsDriveAlerts = false`.")
    out("- Defeito 1: médias em ATR sem limite. Em minutos com ATR de centavos um movimento comum valia mais de 100 ATR e dominava as médias usadas para escolher horizonte e deslocamento (apareciam \"médias\" de 11 e de 331 ATR por ideia) e as da memória de padrões. Correção: limite de ±${f(capAtr, 0)} ATR por movimento, valor fixado sem busca.")
    out("- Defeito 2: na sala Tendência a tese sumia no candle seguinte quando a regra do trader vale um candle só. O estilo \"Continuação a favor\" teve 0 ideias em toda a escolha e \"Pullback na média\" teve 30: dez traders nunca agiam. Correção: o viés fica de pé pela paciência do trader.")
    out(); out("As correções foram motivadas pelas tabelas da escolha, não pelo resultado do teste, e nenhuma outra escolha foi refeita. Mesmo assim esta segunda rodada não é uma medição intocada. Nesta rodada a regra da seção 1 " + (if (ruleMet) "valeu" else "não valeu") + " (M − A = ${pm(diff)} ± ${f(rM.seDiff)}; walk-forward $foldWins de ${folds.size}); na primeira não valeu. Por isso a chave gravada é `mindsDriveAlerts = $drive` e o arquivo gerado guarda à parte `ruleMetOnCorrectedRun = $ruleMet`.")
    File(args[2]).writeText(sb.toString())

    // ================= generated file =================
    val tst = table(vM.run, split, n); val plans = java.util.TreeMap<Int, RoomPlan>()
    for ((k, p) in vM.plans) { val t = tst[k][hs.indexOf(p.minutes)]; if (t.cnt > 0) plans[k] = RoomPlan(p.minutes, t.cnt, t.wr, t.exp) }
    val g = StringBuilder("package btc.engine\n\n/** Calibration of the trader minds. GENERATED by `Backtest minds` from real BTCUSDT M1 data (${day(w)} to ${day(n - 1)}); do not edit by hand. Everything fitted comes from the selection period (${day(w)} to ${day(split - 1)}). XAUUSD was not measured. */\nobject MindStats {\n")
    g.append("    /** The lab's decision: true only if on the test period the minds beat the plain rooms per trade by more than 2 day-clustered standard errors, won at least 3 of 4 walk-forward folds and did not trade more often. False = the minds are information only. */\n    const val mindsDriveAlerts = $drive\n")
    g.append("    /** What the same rule gave on this run alone. This run followed two corrections made after the first run's test numbers had been seen (docs/minds-lab.md, section 12), so by itself it does not switch [mindsDriveAlerts] on; the first run gave false. */\n    const val ruleMetOnCorrectedRun = $ruleMet; const val firstRunTestDiff = 0.13; const val firstRunTestDiffSe = 0.37\n")
    g.append("    const val cost = ${f(cost)}; const val selFrom = \"${day(w)}\"; const val selTo = \"${day(split - 1)}\"; const val testFrom = \"${day(split)}\"; const val testTo = \"${day(n - 1)}\"\n")
    g.append("    /** Test period, USD per trade at 1 BTC after cost: plain rooms, minds, their paired difference and its standard error (block bootstrap by UTC day); minds before cost; trades per day of both; share of the minds' trades in profit after cost. */\n")
    g.append("    const val baseTestNet = ${f(rA.st.exp)}; const val mindsTestNet = ${f(rM.st.exp)}; const val testDiff = ${f(diff)}; const val testDiffSe = ${f(rM.seDiff)}; const val mindsTestGross = ${f(rM.st.gross)}; const val baseTestPerDay = ${f(rA.st.perDay, 1)}; const val mindsTestPerDay = ${f(rM.st.perDay, 1)}; const val mindsTestWin = ${f(rM.st.win / 100, 4)}\n")
    g.append("    /** Does the minds' expectancy end above zero after cost on the test period; walk-forward folds (of [walkForwardFolds]) where the minds had a higher expectancy than the plain rooms. */\n    const val paysCost = ${rM.st.exp > 0}; const val walkForwardFolds = ${folds.size}; const val walkForwardBetter = $foldWins\n")
    g.append("    /** Evaluation time on the lab machine, microseconds, [TraderMinds.step] alone: mean and p99. Not measured on a phone. Share of trader states a start-up replay reproduced. */\n    const val benchMeanMicros = ${f(bStep.first, 0)}; const val benchP99Micros = ${f(bStep.second, 0)}; const val replayAgreement = ${f(sameState.toDouble() / max(1L, seen), 4)}\n")
    g.append("    /** Context cuts, as in the Super Salas: ATR(14) as % of price (terciles) and the efficiency ratio from which the market counts as directional (median). */\n    val volCuts = doubleArrayOf(${f(model.volCuts[0], 5)}, ${f(model.volCuts[1], 5)}); const val trendEr = ${f(model.trendEr, 4)}\n")
    g.append("    /** Candles an idea lives, per room. */\n    val horizon = intArrayOf(${model.horizon.joinToString(", ")})\n")
    g.append("    /** Evidence weights, room × (structure, pullback, close location, break quality, level distance, effort/result). */\n    val weights = doubleArrayOf(${model.weights.joinToString(", ") { f(it, 4) }})\n")
    g.append("    /** Added to the conviction threshold of each of the 30 styles. */\n    val thetaOffset = doubleArrayOf(${model.thetaOffset.joinToString(", ") { f(it, 2) }})\n")
    g.append("    /** Minds in an idea one side of a room must lead by. */\n    const val lead = ${model.lead}\n")
    g.append("    /** [Rooms.key] -> holding time chosen on the selection period for the minds, with its out-of-sample cases, net hit rate and expectancy (USD per 1 BTC after cost). */\n")
    g.append("    val plans: Map<Int, RoomPlan> = mapOf(" + plans.entries.joinToString(", ") { e -> e.key.toString() + " to RoomPlan(" + e.value.minutes + ", " + e.value.n + ", " + f(e.value.win, 4) + ", " + f(e.value.exp) + ")" } + ")\n")
    g.append("    /** Trader × context (150 × 6): `calls,mean result before cost in USD,intuition term a` per cell, ';' between cells, empty = no calls. Selection period only. */\n    const val prior = \"" + MindsModel.save(model.priorN, model.priorMean, model.priorA) + "\"\n")
    g.append("    /** Room × pattern signature (3 × ${sigs}): `cases,mean move in ATR over the room's horizon,intuition term b`. Selection period only. */\n    const val pattern = \"" + MindsModel.save(model.patternN, model.patternMean, model.patternB) + "\"\n}\n")
    File(args[3]).writeText(g.toString())
    println(sb.substring(sb.indexOf("## 3.")))
}
