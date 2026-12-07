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
 * side is called and when. Every table (context cuts, trader × context record, evidence weights, machine weights, idea
 * horizon, conviction offsets, room lead, holding times, and the counts Relógio and Memória de contexto show) is fitted
 * on the selection period; the test period is only measured. Three variants are compared: the plain rooms, the minds
 * without the analytical machines, and the minds that consult them ([Machines]).
 */
fun mindsLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = RoomStats.cost; val n = candles.size; val w = RoomCtx.WINDOW
    val nt = SuperRooms.TRADERS; val nf = SuperRooms.FAMILIES; val nc = RoomContext.COUNT; val nv = SuperRooms.VARIANTS; val nm = Machines.DIRECTIONAL.size
    val c = DoubleArray(n) { candles[it].close }; val times = LongArray(n) { candles[it].openTime }
    fun f(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(Locale.US, "%.${d}f", x)
    fun pm(x: Double, d: Int = 2) = if (x.isNaN()) "–" else (if (x >= 0) "+" else "") + f(x, d)
    fun day(i: Int) = java.time.Instant.ofEpochMilli(times[i]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s) }
    val t00 = System.currentTimeMillis(); fun log(s: String) { System.err.println("[${(System.currentTimeMillis() - t00) / 1000}s] $s") }

    // ---- one pass over the data: the 150 plain votes, the plain rooms' side, and what every mind perceives ----
    val votes = ByteArray(n * nt); val percs = arrayOfNulls<Perception>(n); val sigA = IntArray(n); val dirsA = ByteArray(n); val keysA = ByteArray(n) { -1 }; val atrs = DoubleArray(n) { Double.NaN }
    IntStream.range(w - 1, n).parallel().forEach { i ->
        val x = RoomCtx(candles.subList(i - w + 1, i + 1)); val v = Rooms.evaluate(x, times[i], emptyMap()) ?: return@forEach
        dirsA[i] = v.dir.toByte(); keysA[i] = v.key.toByte(); atrs[i] = v.atr; percs[i] = Perception.of(x); sigA[i] = Machines.read(x, times[i], cost)?.signal ?: 0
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
    class Base(val cuts: DoubleArray, val trendEr: Double, val ctx: ByteArray, val pn: IntArray, val pmean: DoubleArray)
    fun baseOf(a0: Int, b: Int): Base { val a = max(a0, w)
        val ps = (a until b).mapNotNull { percs[it]?.atrPct }.sorted(); val es = (a until b).mapNotNull { percs[it]?.efficiency }.sorted()
        val cuts = doubleArrayOf(ps[ps.size / 3], ps[ps.size * 2 / 3]); val trendEr = es[es.size / 2]
        val ctx = ByteArray(n) { i -> percs[i]?.let { RoomContext.index(it.atrPct, it.efficiency, cuts, trendEr).toByte() } ?: 0 }
        val pn = IntArray(nt * nc); val ps1 = DoubleArray(nt * nc)          // each trader writes only its own cells, so the parallel loop needs no lock
        IntStream.range(0, nt).parallel().forEach { k -> for (i in a + 1 until b - TraderMemory.HOLD_BARS) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == RoomCtx.ABSTAIN || d == votes[(i - 1) * nt + k].toInt()) continue
            val q = k * nc + ctx[i]; pn[q]++; ps1[q] += (c[i + TraderMemory.HOLD_BARS] - c[i]) * d } }
        return Base(cuts, trendEr, ctx, pn, DoubleArray(nt * nc) { if (pn[it] == 0) 0.0 else ps1[it] / pn[it] }) }
    /**
     * Weights of one room: over the calls of its plain rules, mean move in ATR over [h] candles when a piece of evidence agreed with the call minus when it disagreed.
     * The six pieces of [Perception] are scaled so the largest is [MindsModel.W_MAX]; the six directional machines take the same scale, limited to ±[MindsModel.W_MAX].
     */
    class Wt(val w: DoubleArray, val wm: DoubleArray, val delta: DoubleArray, val nFor: IntArray, val nAgainst: IntArray)
    fun weightsOf(a0: Int, b: Int, h: Int, room: Int): Wt { val all = 6 + nm; val np = IntArray(all); val nn = IntArray(all); val sp = DoubleArray(all); val sm = DoubleArray(all)
        for (k in room * Rooms.SIZE until (room + 1) * Rooms.SIZE) for (i in max(a0, w) + 1 until b - h) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == RoomCtx.ABSTAIN || d == votes[(i - 1) * nt + k].toInt()) continue
            val p = percs[i] ?: continue; val g = cap((c[i + h] - c[i]) * d / p.atr); val q = sigA[i]
            for (j in 0 until all) { val e = d * (if (j < 6) p.codes[j].toInt() else Machines.code(q, j - 6)); if (e > 0) { np[j]++; sp[j] += g } else if (e < 0) { nn[j]++; sm[j] += g } } }
        val delta = DoubleArray(all) { if (np[it] < MindsModel.MIN_CASES || nn[it] < MindsModel.MIN_CASES) 0.0 else sp[it] / np[it] - sm[it] / nn[it] }; val top = (0 until 6).maxOf { abs(delta[it]) }
        return Wt(DoubleArray(6) { if (top <= 0.0) 0.0 else MindsModel.W_MAX * delta[it] / top }, DoubleArray(nm) { if (top <= 0.0) 0.0 else (MindsModel.W_MAX * delta[6 + it] / top).coerceIn(-MindsModel.W_MAX, MindsModel.W_MAX) }, delta, np, nn) }

    // ---- the minds over a range of bars: the same state machine the app steps, one instance per style so the styles run in parallel ----
    val catN = 8
    class Pass(val counts: ByteArray?, val states: ByteArray?, val ideaN: IntArray, val ideaSum: DoubleArray, val occ: LongArray, /** Entries vetoed (ideas invalidated, for Estrutura) per machine from occFrom on. */ val vetoes: LongArray)
    /** Steps every mind from [a] to [b]. Ideas ending in [sa, sb) are counted; with [keep] the per-room votes of every bar are kept; occupancy is counted from [occFrom]. */
    fun pass(m: MindsModel, a: Int, b: Int, sa: Int, sb: Int, keep: Boolean, occFrom: Int = Int.MAX_VALUE, keepStates: Boolean = false): Pass {
        val ideaN = IntArray(nt); val ideaSum = DoubleArray(nt); val occ = LongArray(3 * catN); val counts = if (keep) ByteArray(n * 6) else null; val states = if (keepStates) ByteArray(n * nt) else null
        val fb = if (keep) Array(nf) { ByteArray(n) } else null; val fs = if (keep) Array(nf) { ByteArray(n) } else null; val focc = Array(nf) { LongArray(catN) }; val fveto = Array(nf) { LongArray(Machines.COUNT) }; val vetoes = LongArray(Machines.COUNT)
        IntStream.range(0, nf).parallel().forEach { g -> val tm = TraderMinds(m); val k0 = g * nv
            for (i in max(a, w - 1) until b) { val p = percs[i] ?: continue; val s = tm.stepRange(p, sigA[i], votes, i * nt, k0, k0 + nv, times[i])
                for (k in k0 until k0 + nv) { val res = s.result[k]; if (!res.isNaN() && i >= sa && i < sb) { ideaN[k]++; ideaSum[k] += cap(res) }
                    val fl = s.flag[k].toInt(); val st = s.state[k].toInt()
                    if (keep) { val v = TraderMinds.vote(s, k); if (v > 0) fb!![g][i]++ else if (v < 0) fs!![g][i]++ }
                    if (states != null) states[i * nt + k] = (st or (fl shl 4)).toByte()
                    if (i >= occFrom && s.veto[k] > 0) fveto[g][s.veto[k] - 1]++
                    if (i >= occFrom && fl != MindArrays.ABSENT) focc[g][if (fl == MindArrays.CONTEXT) 6 else if (fl == MindArrays.NO_DATA) 7 else st]++ } } }
        for (g in 0 until nf) { val r = g / SuperRooms.ROOM_FAMILIES; for (q in 0 until catN) occ[r * catN + q] += focc[g][q]; for (q in 0 until Machines.COUNT) vetoes[q] += fveto[g][q]
            if (counts != null) for (i in max(a, w - 1) until b) { counts[i * 6 + r * 2] = (counts[i * 6 + r * 2] + fb!![g][i]).toByte(); counts[i * 6 + r * 2 + 1] = (counts[i * 6 + r * 2 + 1] + fs!![g][i]).toByte() } }
        return Pass(counts, states, ideaN, ideaSum, occ, vetoes) }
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

    /** One fitted set of minds run over a range: its model (with the lead and holding times chosen for it), per-room vote counts and the desk's choice. */
    class Side(val model: MindsModel, val counts: ByteArray, val pass: Pass, val lead: Lead)
    class Fit(val m: Side, val q: Side, val base: Base, val hIdeas: Array<IntArray>, val hMean: Array<DoubleArray>, val oIdeas: Array<IntArray>, val oMean: Array<DoubleArray>, val wts: List<Wt>)
    /**
     * Fits everything on [a, b) and then runs the fitted minds from [a] to [end], twice: without the machines (m) and consulting them (q).
     * Horizons and conviction offsets are fitted once, without the machines, and shared, so the two differ only by the machine terms; each chooses its own room lead and holding times.
     */
    fun fit(a: Int, b: Int, end: Int, occFrom: Int = Int.MAX_VALUE, keepStates: Boolean = false): Fit { val bs = baseOf(a, b)
        val wts = hGrid.map { h -> (0 until 3).map { weightsOf(a, b, h, it) } }
        fun model(hi: IntArray, off: DoubleArray) = MindsModel(bs.cuts, bs.trendEr, cost, IntArray(3) { hGrid[hi[it]] }, DoubleArray(18) { wts[hi[it / 6]][it / 6].w[it % 6] }, off, 3, bs.pn, bs.pmean,
            DoubleArray(18) { wts[hi[it / 6]][it / 6].wm[it % 6] }, emptyMap())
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
        fun side(m0: MindsModel): Side { val p = pass(m0, a, end, a, b, true, occFrom, keepStates); val ld = leadOf(p.counts!!, a, b); return Side(m0.with(lead = ld.lead, plans = ld.plans), p.counts, p, ld) }
        val m0 = model(hi, off)
        return Fit(side(m0), side(m0.with(machineEvidence = true, machineVetoes = true)), bs, hIdeas, hMean, oIdeas, oMean, (0 until 3).map { wts[hi[it]][it] }) }

    // ================= selection period: fit; test period: measure =================
    val runA = Run(dirsA, keysA); val plansA = plansOf(runA, 0, split)
    val main = fit(0, split, n, split, true); log("main fit done: H=${main.m.model.horizon.toList()} lead M=${main.m.lead.lead} M+10=${main.q.lead.lead}")
    class Variant(val name: String, val what: String, val run: Run, val plans: Map<Int, RoomPlan>, val lead: Int) {
        val selTrades = desk(run, 0, split, plans); val trades = desk(run, split, n, plans) }
    fun ablation(name: String, what: String, m: MindsModel): Variant { val p = pass(m, 0, n, 0, 0, true); val ld = leadOf(p.counts!!, 0, split); return Variant(name, what, ld.run, ld.plans, ld.lead) }
    val vA = Variant("A", "salas atuais (150 regras, um voto por trader)", runA, plansA, Rooms.MIN_LEAD)
    val vM = Variant("M", "mentes sem as máquinas (tese, convicção, gatilho, invalidação e pausa)", main.m.lead.run, main.m.lead.plans, main.m.lead.lead)
    val vQ = Variant("M+10", "mentes que consultam as dez máquinas (evidência na convicção e vetos)", main.q.lead.run, main.q.lead.plans, main.q.lead.lead)
    val variants = listOf(vA, vM, vQ,
        ablation("M+e", "só a evidência das máquinas na convicção, sem vetos (só ablação)", main.q.model.with(machineVetoes = false)),
        ablation("M+v", "só os vetos e a invalidação das máquinas, sem evidência (só ablação)", main.q.model.with(machineEvidence = false)),
        ablation("M/30", "uma mente por família, sem máquinas (30 votantes em vez de 150; só ablação)", main.m.model.with(onePerFamily = true)))
    log("ablations done")

    // ---- the counts Relógio and Memória de contexto show: selection period only ----
    val hourSum = DoubleArray(24); val hourN = IntArray(24); val memN = IntArray(MachineTables.CELLS); val memUp = IntArray(MachineTables.CELLS); val memDown = IntArray(MachineTables.CELLS)
    for (i in w - 1 until split) { val hr = ((times[i] / 3_600_000) % 24).toInt(); hourSum[hr] += (candles[i].high - candles[i].low) / c[i] * 100; hourN[hr]++ }
    val cuts = main.base.cuts; fun bucket(x: Double) = if (x >= cuts[1]) 2 else if (x >= cuts[0]) 1 else 0
    for (i in w - 1 until split - MachineTables.MEM_BARS) { val p = percs[i] ?: continue; val q = MachineTables.cell(bucket(p.atrPct), Machines.state(sigA[i])); val d = c[i + MachineTables.MEM_BARS] - c[i]
        memN[q]++; if (d > cost) memUp[q]++ else if (d < -cost) memDown[q]++ }
    val tables = MachineTables(cuts, cost, DoubleArray(24) { if (hourN[it] == 0) 0.0 else hourSum[it] / hourN[it] }, hourN, memN, memUp, memDown)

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
    /** One variant on the test period, with its paired differences to the plain rooms ([baseD]) and to the minds without machines ([refD]). */
    class Row(val v: Variant, g: (RoomTrade) -> Double, baseD: Daily?, refD: Daily?) { val st = St(v.trades, tstDays, g); val d = Daily(v.trades, g)
        val seExp = se { ratio(it, d.net, d.cnt) }; val seDay = se { dot(it, d.net) / nDays }; val sePerDay = se { dot(it, d.cnt) / nDays }; val seWin = se { ratio(it, d.win, d.cnt) * 100 }
        val seDiff = if (baseD == null) Double.NaN else se { ratio(it, d.net, d.cnt) - ratio(it, baseD.net, baseD.cnt) }
        val seRef = if (refD == null) Double.NaN else se { ratio(it, d.net, d.cnt) - ratio(it, refD.net, refD.cnt) }
        val dayDiff = if (baseD == null) Double.NaN else (d.net.sum() - baseD.net.sum()) / nDays
        val seDayDiff = if (baseD == null) Double.NaN else se { m -> var s = 0.0; for (q in 0 until nDays) s += m[q] * (d.net[q] - baseD.net[q]); s / nDays } }
    fun rowsOf(g: (RoomTrade) -> Double): List<Row> { val bd = Daily(vA.trades, g); val md = Daily(vM.trades, g); return variants.map { Row(it, g, if (it === vA) null else bd, if (it === vA || it === vM) null else md) } }
    val rows = rowsOf(::exact); val rowsClose = rowsOf(::atClose)
    val rA = rows[0]; val rM = rows[1]; val rQ = rows[2]
    log("bootstrap done")

    // ---- walk-forward: five consecutive segments, fit on k, measure on k+1 ----
    val seg = IntArray(6) { w + ((n - w).toLong() * it / 5).toInt() }
    class Fold(val a: Int, val b: Int, val e: Int, val sa: St, val sm: St, val sq: St, val m: MindsModel, val q: MindsModel)
    val folds = (0 until 4).map { k -> val fa = seg[k]; val fb = seg[k + 1]; val fc = seg[k + 2]; val d2 = (fc - fb) / 1440.0; val ft = fit(fa, fb, fc)
        Fold(fa, fb, fc, St(desk(runA, fb, fc, plansOf(runA, fa, fb)), d2, ::exact), St(desk(ft.m.lead.run, fb, fc, ft.m.lead.plans), d2, ::exact), St(desk(ft.q.lead.run, fb, fc, ft.q.lead.plans), d2, ::exact), ft.m.model, ft.q.model) }
    log("walk-forward done")

    // ---- the two decision rules, written before any number is read (report, section 1) ----
    // (a) the machines stay inside the conviction unless they are worse than the minds without them by more than 1 standard error of the paired difference
    val diffQ = rQ.st.exp - rM.st.exp; val adopt = rQ.st.cnt > 0 && !diffQ.isNaN() && !rQ.seRef.isNaN() && diffQ >= -rQ.seRef
    val prod = if (adopt) main.q else main.m; val vP = if (adopt) vQ else vM; val rP = if (adopt) rQ else rM; val rPClose = rowsClose[if (adopt) 2 else 1]
    val diffQClose = rowsClose[2].st.exp - rowsClose[1].st.exp
    val foldsQ = folds.count { !it.sq.exp.isNaN() && it.sq.exp >= it.sm.exp }
    // (b) the alerts: the product minds against the plain rooms
    val diff = rP.st.exp - rA.st.exp; val foldWins = folds.count { val x = if (adopt) it.sq else it.sm; !x.exp.isNaN() && x.exp > it.sa.exp }
    val clear = !diff.isNaN() && !rP.seDiff.isNaN() && diff > 2 * rP.seDiff; val foldsOk = foldWins >= 3; val tradesOk = rP.st.cnt > 0 && rP.st.perDay <= rA.st.perDay
    val ruleMet = clear && foldsOk && tradesOk
    /**
     * This test period has now been measured three times (report, section 13): the first run, a second after two corrections, and this one after the
     * intuition was removed and the machines were added. A switch cannot be turned on by a run on data already looked at, so it is written false whatever the rule gives.
     * Change this only for a run on a test period nobody has seen.
     */
    val testRuns = 3; val drive = false

    // ---- replay check: does the start-up replay of the app land on the state of the continuous run measured here ----
    val model = prod.model.with(tables = tables); val samples = 300; var sameState = 0L; var seen = 0L; var sameDir = 0; var sameRooms = 0; var checked = 0
    for (j in 0 until samples) { val i = split + TraderMinds.CANDLES + ((n - split - TraderMinds.CANDLES - 1).toLong() * j / samples).toInt()
        val v = TraderMinds(model).replay(candles.subList(i - TraderMinds.CANDLES + 1, i + 1)) ?: continue; checked++
        for (k in 0 until nt) { seen++; val code = prod.pass.states!![i * nt + k].toInt(); val st = code and 15; val fl = code shr 4
            if (v.state(k).ordinal == st && (v.available(k) == (fl == MindArrays.OK && st <= TraderMinds.IN_IDEA))) sameState++ }
        if (v.dir == vP.run.dirs[i].toInt()) sameDir++
        if ((0 until 3).all { r -> v.rooms[r].buy == prod.counts[i * 6 + r * 2].toInt() && v.rooms[r].sell == prod.counts[i * 6 + r * 2 + 1].toInt() }) sameRooms++ }

    // ---- benchmark: consecutive closed candles of the test period, one evaluation at a time ----
    val runs = 20_000; val warmup = 3000
    /** [prep] is not timed (what the app already has in hand); [body] is. */
    fun <T> bench(prep: (Int) -> T, body: (T, Int) -> Int): Pair<Double, Double> { val ns = LongArray(runs); var sink = 0
        for (j in 0 until warmup + runs) { val i = split + 1000 + j; val x = prep(i); val t = System.nanoTime(); sink += body(x, i); if (j >= warmup) ns[j - warmup] = System.nanoTime() - t }
        if (sink == Int.MIN_VALUE) println(sink); ns.sort(); return ns.average() / 1000 to ns[(runs * 0.99).toInt()] / 1000.0 }
    fun win(i: Int) = candles.subList(i - w + 1, i + 1)
    val bToday = bench({ it }) { _, i -> SuperRooms.evaluate(candles.subList(i - SuperRooms.CANDLES + 1, i + 1), times[i])?.dir ?: 0 }
    val tm1 = TraderMinds(model); val bStep = bench({ it }) { _, i -> tm1.step(win(i))?.dir ?: 0 }
    val tm2 = TraderMinds(model); val bText = bench({ it }) { _, i -> val v = tm2.step(win(i)); var s = v?.dir ?: 0; if (v != null) for (k in 0 until nt) s += v.thought(k).length + v.action(k).length + v.consulted(k).size; s }
    val tm3 = TraderMinds(model); val bShared = bench({ SuperRooms.scan(candles.subList(it - SuperRooms.CANDLES + 1, it + 1), times[it]) }) { sc, i -> if (sc == null) 0 else tm3.step(sc, times[i])?.dir ?: 0 }
    // the machines alone, on a window the rooms have already turned into arrays (the ATR is theirs); nothing else of the context is warm
    val bMach = bench({ RoomCtx(win(it)).also { x -> x.atr } }) { x, i -> Machines.read(x, times[i], cost, tables)?.signal ?: 0 }
    val bMachText = bench({ RoomCtx(win(it)).also { x -> x.atr } }) { x, i -> Machines.read(x, times[i], cost, tables)?.all?.sumOf { it.summary.length } ?: 0 }
    val bReplay = run { val t = System.nanoTime(); var s = 0; val k = 50; for (j in 0 until k) { val i = split + 5000 + j * 97; s += TraderMinds(model).replay(candles.subList(i - TraderMinds.CANDLES + 1, i + 1))?.dir ?: 0 }; if (s == Int.MIN_VALUE) println(s); (System.nanoTime() - t) / 1e6 / k }
    val budget = 40.0
    log("benchmark done")

    // ================= report =================
    val tried = hGrid.size * 3 + oGrid.size * nf + leads.size
    out("# Laboratório das mentes dos traders e das máquinas analíticas"); out()
    out("Dados reais Binance BTCUSDT M1, ${day(w)} a ${day(n - 1)} ($n candles). Custo por operação: US$ ${f(cost)} por 1 BTC (ida e volta). Período de escolha (tudo que é ajustado sai daqui): ${day(w)} a ${day(split - 1)}. Período de teste, nunca usado em nenhum ajuste: ${day(split)} a ${day(n - 1)}. **Este período de teste já foi medido $testRuns vezes (seção 13); não é mais uma medição intocada.**")
    out("Mesma mesa de alertas do laboratório das salas (`RoomsDesk`), mesmas saídas já escolhidas lá (`RoomStats`: alvo ${RoomStats.targetAtr} ATR, stop ${RoomStats.stopAtr} ATR, " + (if (RoomStats.flipExit) "fecha na virada" else "não fecha na virada") + ", " + (if (RoomStats.rearm) "reentra no mesmo lado" else "não reentra no mesmo lado") + "). Só muda quem diz o lado: as salas atuais (A), as mentes sem máquinas (M) ou as mentes que consultam as máquinas (M+10). O tempo de cada combinação de salas é escolhido para cada variante pelo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).")
    out(); out("Uma \"mente\" é uma máquina de estados determinística sobre a regra fixa do trader: tese, convicção, gatilho, invalidação e pausa. Uma \"máquina analítica\" é um instrumento de medição com nome: uma conta fixa sobre os mesmos candles de M1. **Nenhuma das duas é inteligência artificial**: não há sorteio, modelo de linguagem nem aprendizado no aparelho. Nenhum trader tem noção de tamanho de posição e nada aqui envia ordem.")
    out(); out("**A intuição foi retirada.** O termo de intuição das mentes (I = histórico do trader no contexto + memória de padrões) não serviu: na rodada anterior, as mentes sem ele não foram piores que as mentes com ele (seção 13, com os números). Ele saiu da fórmula da convicção, das tabelas, do ajuste, dos pensamentos e das telas. A convicção agora é K = ${f(MindsModel.K_NEUTRAL)} + lado × Σ w·evidência (+ o termo das máquinas, quando adotado).")
    out(); out("**XAUUSD: não medido.** Não há histórico de XAUUSD neste laboratório; nenhum número deste relatório vale para ele. No ouro as máquinas calculam sobre os candles dele, mas Relógio e Memória de contexto dizem \"não medido\" e nada das máquinas entra na convicção. Somente M1 foi medido.")

    out(); out("## 1. Regras de decisão (escritas antes dos números)"); out()
    out("**Regra das máquinas (dentro das mentes).** As mentes são informação na tela nos dois casos. Os termos das máquinas (evidência na convicção, vetos de entrada e invalidação) ficam dentro da convicção se, no período de teste, a expectativa líquida por operação de M+10 não for pior que a de M por mais de 1 erro-padrão da diferença pareada (bootstrap em blocos de dia UTC). Se for pior por mais que isso, as máquinas ficam só como leituras na tela e não entram na convicção (`MindStats.machinesInConviction = false`). Esta regra não diz que as máquinas melhoram o acerto: diz só se elas atrapalham de forma mensurável.")
    out(); out("**Regra dos alertas.** As mentes do produto (M+10 se a regra acima valer, senão M) só poderiam dirigir os alertas se, no teste, valessem juntas: (1) expectativa líquida por operação acima da das salas atuais por mais de 2 erros-padrão da diferença pareada; (2) expectativa maior que a das salas em pelo menos 3 dos 4 trechos do walk-forward; (3) operações por dia não acima das das salas. **Mesmo que valham, `MindStats.mindsDriveAlerts = false` nesta rodada**: o período de teste já foi olhado mais de uma vez, e uma chave não é ligada por uma rodada em dados já vistos. As mentes ficam como informação.")
    out(); out("Nenhuma das regras diz que alguma variante paga o custo; isso está na seção 4.")

    out(); out("## 2. O que foi ajustado no período de escolha"); out()
    out("Alternativas experimentadas, todas julgadas só no período de escolha: $tried (${hGrid.size} horizontes × 3 salas; ${oGrid.size} deslocamentos de convicção × $nf estilos; ${leads.size} vantagens mínimas de sala). Horizontes e deslocamentos são ajustados uma vez, sem as máquinas, e valem para M e para M+10: as duas variantes só diferem pelos termos das máquinas. Cada variante (e cada ablação) escolhe a própria vantagem mínima e os próprios tempos na escolha (${leads.size} alternativas cada). Os pesos da evidência, os pesos das máquinas, o histórico por contexto e os cortes de contexto saem de fórmula fechada (1 alternativa cada). Constantes fixadas sem busca: limiares da percepção (`Perception`) e das máquinas (`Machines`), as máquinas que cada estilo consulta (seção 3), θ base ${f(MindsModel.THETA_BASE)} + ${f(MindsModel.THETA_STEP)} por variante, paciência ${MindsModel.PATIENCE.joinToString("/")} candles × (1 + v/2), pausa H × (1 + v) com teto de ${MindsModel.COOL_MAX}, peso máximo ${f(MindsModel.W_MAX)}.")
    out(); out("Contexto: cortes de volatilidade ${f(main.base.cuts[0], 5)}% e ${f(main.base.cuts[1], 5)}% (tercis), eficiência direcional a partir de ${f(main.base.trendEr, 4)} (mediana). Células trader × contexto com histórico ruim (o trader não vota nelas): ${main.m.model.badCells} de ${nt * nc}.")
    out(); out("### Horizonte da ideia (H) por sala"); out()
    out("Critério: resultado médio das ideias, em ATR, antes do custo, com deslocamento 0 e sem máquinas. Mínimo de ${MindsModel.MIN_CASES} ideias. Em todas as médias em ATR deste relatório cada movimento é limitado a ±${f(capAtr, 0)} ATR antes de entrar na média (em minutos mortos o ATR vale centavos e um movimento comum vale cem deles)."); out()
    out("| Sala | " + hGrid.joinToString(" | ") { "H=$it: ideias | H=$it: média (ATR)" } + " | Escolhido |"); out("|---|" + hGrid.joinToString("") { "---|---|" } + "---|")
    for (r in 0 until 3) out("| ${Rooms.names[r]} | " + hGrid.indices.joinToString(" | ") { "${main.hIdeas[it][r]} | ${f(main.hMean[it][r], 4)}" } + " | ${main.m.model.horizon[r]} |")
    out(); out("### Pesos da evidência (w) por sala"); out()
    out("Medidos nas chamadas das regras da sala: movimento médio em ATR no horizonte da sala quando a evidência concordava com a chamada menos quando discordava (Δ). w = ${f(MindsModel.W_MAX)} × Δ / maior |Δ| das seis evidências da sala; 0 quando um dos lados tem menos de ${MindsModel.MIN_CASES} casos. Peso negativo = naquela sala a evidência valeu ao contrário."); out()
    out("| Sala | Evidência | Casos a favor | Casos contra | Δ (ATR) | w |"); out("|---|---|---|---|---|---|")
    for (r in 0 until 3) for (j in 0 until 6) out("| ${Rooms.names[r]} | ${Perception.EVIDENCE[j]} | ${main.wts[r].nFor[j]} | ${main.wts[r].nAgainst[j]} | ${f(main.wts[r].delta[j], 4)} | ${f(main.wts[r].w[j], 3)} |")
    out(); out("### Deslocamento de convicção por estilo"); out()
    out("θ do trader = ${f(MindsModel.THETA_BASE)} + ${f(MindsModel.THETA_STEP)} × variante + deslocamento do estilo. Critério: resultado médio das ideias do estilo em ATR, sem máquinas; mínimo de ${MindsModel.MIN_CASES} ideias, senão 0."); out()
    out("| Sala | Estilo | " + oGrid.joinToString(" | ") { "${pm(it)}: ideias | média" } + " | Escolhido |"); out("|---|---|" + oGrid.joinToString("") { "---|---|" } + "---|")
    for (g in 0 until nf) out("| ${Rooms.names[g / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[g * nv].style} | " + oGrid.indices.joinToString(" | ") { "${main.oIdeas[it][g]} | ${f(main.oMean[it][g], 4)}" } + " | ${pm(main.m.model.thetaOffset[g])} |")
    out(); out("### Vantagem mínima de sala"); out()
    out("Uma sala de mentes toma lado quando um lado lidera por L mentes em ideia e tem pelo menos o dobro do outro. Critério: maior expectativa da mesa na escolha entre as que operam pelo menos ${f(minPerDay, 0)} vez por dia."); out()
    out("| L | M: operações por dia | M: expectativa | M+10: operações por dia | M+10: expectativa |"); out("|---|---|---|---|---|")
    for (j in leads.indices) out("| ${leads[j]} | ${f(main.m.lead.sel[j].perDay, 1)} | ${f(main.m.lead.sel[j].exp)}${if (leads[j] == main.m.lead.lead) " (escolhida)" else ""} | ${f(main.q.lead.sel[j].perDay, 1)} | ${f(main.q.lead.sel[j].exp)}${if (leads[j] == main.q.lead.lead) " (escolhida)" else ""} |")

    out(); out("## 3. As dez máquinas analíticas"); out()
    out("Dez instrumentos de medição, calculados de uma vez (`Machines.read`) sobre os mesmos ${RoomCtx.WINDOW} candles de M1 que as salas leem. Não são inteligência artificial e não preveem nada: cada um devolve números com nome, um lado sugerido (▲, ▼ ou nenhum), uma qualidade de 0 a 1 definida pela própria conta e uma frase montada dos próprios números. Só Relógio e Memória de contexto mostram contagens medidas (seção 8); as outras oito leem apenas abertura, máxima, mínima, fechamento e volume. O campo de agressão compradora da máquina Volume vem do próprio candle da Binance (`takerBuy`); quando o candle não traz esse campo ela diz \"sem dado\" e nada é inferido."); out()
    out("| # | Máquina | O que mede | Tem lado? | No teste: candles com lado |"); out("|---|---|---|---|---|")
    var tN = 0; val dirN = IntArray(nm); var noRoomN = 0; var blockN = 0; var deadN = 0; var exhN = 0
    for (i in split until n) { if (percs[i] == null) continue; tN++; val q = sigA[i]; for (m in 0 until nm) if (Machines.code(q, m) != 0) dirN[m]++
        if (q and Machines.F_NO_ROOM != 0) noRoomN++; if (q and (Machines.F_BLOCK_UP or Machines.F_BLOCK_DOWN) != 0) blockN++; if (q and Machines.F_DEAD != 0) deadN++; if (Machines.exhaustion(q) != 0) exhN++ }
    for (m in 0 until Machines.COUNT) { val dm = Machines.DIRECTIONAL.indexOf(m); out("| ${m + 1} | ${Machines.NAMES[m]} | ${Machines.WHAT[m]} | ${if (dm >= 0) "sim" else "não"} | ${if (dm >= 0) f(dirN[dm] * 100.0 / tN, 1) + "%" else "–"} |") }
    out(); out("Condições de veto no teste ($tN candles): Custo \"sem espaço\" (alvo de ${f(Machines.TARGET_ATR, 0)} ATR não paga o custo) em ${f(noRoomN * 100.0 / tN, 2)}% dos candles; nível a menos de ${f(Machines.BLOCK_ATR, 1)} ATR de um dos lados em ${f(blockN * 100.0 / tN, 1)}%; volatilidade parada (ATR entre os ${f(Machines.DEAD_PCT * 100, 0)}% menores da janela) em ${f(deadN * 100.0 / tN, 1)}%; clímax esgotado em ${f(exhN * 100.0 / tN, 2)}%.")
    out(); out("### Como as mentes usam as máquinas"); out()
    out("Cada estilo consulta só as máquinas da lista abaixo (fixada à mão pelo que a regra do estilo olha; nada aqui é ajustado). Em M+10, para um trader com tese:"); out()
    out("- **evidência:** cada máquina consultada que tem lado soma peso × lado da máquina × lado da tese à convicção (pesos na tabela seguinte);")
    out("- **veto de entrada:** com convicção e gatilho, o trader não entra se uma máquina consultada disser: Custo \"sem espaço\"; Níveis com nível a menos de ${f(Machines.BLOCK_ATR, 1)} ATR à frente da entrada; Volatilidade parada; ou (fora da sala Reversão) Impulso com clímax já esgotado no lado da entrada. Ele continua pronto e a paciência segue correndo;")
    out("- **invalidação:** quem consulta Estrutura sai da ideia se o candle fechar além de um pivô confirmado contra ela;")
    out("- Relógio, Memória de contexto, Volatilidade e Custo não têm lado: nunca somam evidência. Memória de contexto é só leitura, de propósito: é uma contagem do passado, e a memória de padrões que entrava na convicção foi justamente o que se retirou.")
    out(); out("| Sala | Estilo | Máquinas consultadas |"); out("|---|---|---|")
    for (g in 0 until nf) out("| ${Rooms.names[g / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[g * nv].style} | ${Machines.consults(g).joinToString(", ") { Machines.NAMES[it] }} |")
    out(); out("### Pesos das máquinas por sala"); out()
    out("Mesma medida dos pesos da evidência (Δ nas chamadas das regras da sala, período de escolha), na mesma escala: peso = ${f(MindsModel.W_MAX)} × Δ / maior |Δ| das seis evidências da sala, limitado a ±${f(MindsModel.W_MAX)}."); out()
    out("| Sala | Máquina | Casos a favor | Casos contra | Δ (ATR) | Peso |"); out("|---|---|---|---|---|---|")
    for (r in 0 until 3) for (j in 0 until nm) out("| ${Rooms.names[r]} | ${Machines.NAMES[Machines.DIRECTIONAL[j]]} | ${main.wts[r].nFor[6 + j]} | ${main.wts[r].nAgainst[6 + j]} | ${f(main.wts[r].delta[6 + j], 4)} | ${f(main.wts[r].wm[j], 3)} |")

    out(); out("## 4. Resultado no período de teste (stop exato no nível)"); out()
    out("US$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC ($reps reamostragens de $nDays dias inteiros com reposição; gerador de semente fixa $seed, usado só nesta estatística do laboratório). As diferenças são pareadas: as duas séries são reamostradas nos mesmos dias."); out()
    out("| Variante | O que é | L | Operações | Por dia | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia | Diferença para M por operação |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|")
    fun line(r: Row, all: List<Row>) = "| ${r.v.name} | ${r.v.what} | ${r.v.lead} | ${r.st.cnt} | ${f(r.st.perDay, 1)} ± ${f(r.sePerDay, 1)} | ${f(r.st.exp)} ± ${f(r.seExp)} | ${f(r.st.gross)} ± ${f(r.seExp)} | ${f(r.st.win, 1)}% ± ${f(r.seWin, 1)} | ${f(r.st.perDayNet, 0)} ± ${f(r.seDay, 0)} | " +
        (if (r.v === vA) "– | – | " else "${pm(r.st.exp - all[0].st.exp)} ± ${f(r.seDiff)} | ${pm(r.dayDiff, 0)} ± ${f(r.seDayDiff, 0)} | ") + (if (r.seRef.isNaN()) "– |" else "${pm(r.st.exp - all[1].st.exp)} ± ${f(r.seRef)} |")
    for (r in rows) out(line(r, rows))
    out(); out("Na escolha, a mesma mesa: " + variants.joinToString("; ") { v -> val s = St(v.selTrades, selDays, ::exact); "${v.name} ${f(s.exp)} por operação, ${f(s.perDay, 1)} por dia" } + ".")
    val paying = rows.filter { it.st.exp > 0 }
    out(); out(if (paying.isEmpty()) "**Nenhuma variante paga o custo no teste: todas têm expectativa líquida negativa.** Uma diferença a favor das mentes ou das máquinas, quando existe, é perder menos por operação, não ganhar." else "Variantes com expectativa líquida acima de zero no teste: ${paying.joinToString(", ") { it.v.name }}. Leia com o erro-padrão ao lado: um número positivo dentro de 2 erros-padrão de zero não está demonstrado.")
    out("O líquido por dia mistura duas coisas: quanto se perde por operação e quantas operações se faz. Uma variante que opera menos perde menos por dia mesmo sem acertar mais; por isso as regras de decisão usam a expectativa por operação.")

    out(); out("## 5. Stop no fechamento do candle"); out()
    out("Mesmos alertas, com todo stop preenchido no fechamento do candle que o tocou (melhor ou pior), como no laboratório das salas. Não é um limite: a saída real pode ser pior."); out()
    out("| Variante | Operações | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia | Diferença para M por operação |"); out("|---|---|---|---|---|---|---|---|---|")
    for (r in rowsClose) out("| ${r.v.name} | ${r.st.cnt} | ${f(r.st.exp)} ± ${f(r.seExp)} | ${f(r.st.gross)} ± ${f(r.seExp)} | ${f(r.st.win, 1)}% ± ${f(r.seWin, 1)} | ${f(r.st.perDayNet, 0)} ± ${f(r.seDay, 0)} | " + (if (r.v === vA) "– | – | " else "${pm(r.st.exp - rowsClose[0].st.exp)} ± ${f(r.seDiff)} | ${pm(r.dayDiff, 0)} ± ${f(r.seDayDiff, 0)} | ") + (if (r.seRef.isNaN()) "– |" else "${pm(r.st.exp - rowsClose[1].st.exp)} ± ${f(r.seRef)} |"))
    val diffClose = rPClose.st.exp - rowsClose[0].st.exp; val clearClose = !diffClose.isNaN() && diffClose > 2 * rPClose.seDiff
    out(); out("Neste cenário a diferença das mentes do produto (${vP.name}) para A é ${pm(diffClose)} ± ${f(rPClose.seDiff)} por operação: " + (if (clearClose) "passa de 2 erros-padrão." else "não passa de 2 erros-padrão.") + " M+10 − M é ${pm(diffQClose)} ± ${f(rowsClose[2].seRef)}. As decisões usam o stop exato (seção 4), que é o que a mesa registra; este cenário é informado ao lado.")

    out(); out("## 6. Walk-forward"); out()
    out("O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha tudo (cortes de contexto, histórico, pesos da evidência e das máquinas, horizontes, deslocamentos, vantagem mínima e tempos) é ajustado no trecho k e medido no trecho k+1, com as mentes começando do zero no início do trecho k."); out()
    out("| Ajuste | Medição | A: por dia | A: líquido | M: por dia | M: líquido | M: bruto | M+10: por dia | M+10: líquido | M+10: bruto | M − A | M+10 − A | M+10 − M | H por sala | L (M / M+10) |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for (fo in folds) out("| ${day(fo.a)} a ${day(fo.b - 1)} | ${day(fo.b)} a ${day(fo.e - 1)} | ${f(fo.sa.perDay, 1)} | ${f(fo.sa.exp)} | ${f(fo.sm.perDay, 1)} | ${f(fo.sm.exp)} | ${f(fo.sm.gross)} | ${f(fo.sq.perDay, 1)} | ${f(fo.sq.exp)} | ${f(fo.sq.gross)} | ${pm(fo.sm.exp - fo.sa.exp)} | ${pm(fo.sq.exp - fo.sa.exp)} | ${pm(fo.sq.exp - fo.sm.exp)} | ${fo.m.horizon.joinToString("/")} | ${fo.m.lead} / ${fo.q.lead} |")
    out(); out("M teve expectativa maior que as salas atuais em ${folds.count { it.sm.exp > it.sa.exp }} de ${folds.size} trechos e M+10 em ${folds.count { it.sq.exp > it.sa.exp }}; M+10 não foi pior que M em $foldsQ de ${folds.size}. Acima de zero depois do custo: M em ${folds.count { it.sm.exp > 0 }} de ${folds.size}, M+10 em ${folds.count { it.sq.exp > 0 }}. Erro-padrão por trecho não calculado: só a contagem.")

    out(); out("## 7. Ocupação dos estados e vetos no teste"); out()
    out("Parcela do tempo (trader × candle) em cada estado, por sala, nas mentes do produto (${vP.name}). \"Contexto ruim\" e \"sem dados\" são contados à parte do estado: o trader não vota nesses candles."); out()
    out("| Sala | observando | armando | pronto | na ideia | invalidado | parado | contexto ruim (não vota) | sem dados (não vota) |"); out("|---|---|---|---|---|---|---|---|---|")
    for (r in 0 until 3) { val tot = (0 until catN).sumOf { prod.pass.occ[r * catN + it] }.toDouble(); out("| ${Rooms.names[r]} | " + (0 until catN).joinToString(" | ") { f(prod.pass.occ[r * catN + it] * 100.0 / tot, 2) + "%" } + " |") }
    val qv = main.q.pass.vetoes
    out(); out("Em M+10, no teste, entradas vetadas (trader × candle com convicção e gatilho, e a entrada recusada): " + listOf(Machines.CUSTO, Machines.NIVEIS, Machines.VOLATILIDADE, Machines.IMPULSO).joinToString("; ") { "${Machines.NAMES[it]} ${qv[it]}" } + ". Ideias encerradas pela máquina Estrutura (rompimento de pivô contra): ${qv[Machines.ESTRUTURA]}.")
    val sCnt = IntArray(3); var cpN = 0; var bqHeld = 0; var bqTrap = 0; var pN = 0
    for (i in split until n) { val p = percs[i] ?: continue; pN++; sCnt[p.structure + 1]++; if (p.compression) cpN++; if (p.breakQuality > 0) bqHeld++ else if (p.breakQuality < 0) bqTrap++ }
    out(); out("Percepção no teste ($pN candles): estrutura de alta em ${f(sCnt[2] * 100.0 / pN, 1)}%, de baixa em ${f(sCnt[0] * 100.0 / pN, 1)}%, indefinida em ${f(sCnt[1] * 100.0 / pN, 1)}%; compressão em ${f(cpN * 100.0 / pN, 2)}%; rompimento sustentado em ${f(bqHeld * 100.0 / pN, 1)}% e armadilha em ${f(bqTrap * 100.0 / pN, 1)}% dos candles.")

    out(); out("## 8. Contagens medidas que as máquinas mostram"); out()
    out("Só do período de escolha. São contagens do passado, mostradas com o número de casos; não são chance nem previsão, e nenhuma delas entra na convicção."); out()
    out("### Relógio: faixa média de um candle de M1 por hora UTC"); out()
    out("| Hora UTC | Candles | Faixa média (máxima − mínima, % do preço) | Contra a média das 24 horas |"); out("|---|---|---|---|")
    for (hr in 0 until 24) out("| ${hr}h | ${hourN[hr]} | ${f(tables.hourRange[hr], 4)}% | ${f(tables.hourRange[hr] / tables.hourMean)}× |")
    out(); out("### Memória de contexto: o que veio ${MachineTables.MEM_BARS} candles depois"); out()
    out("Contexto = faixa de volatilidade (tercis do ATR em % do preço) × estado da estrutura (máquina Estrutura). \"Acima\" = o fechamento ${MachineTables.MEM_BARS} candles depois estava mais de US$ ${f(cost)} (o custo) acima do fechamento do candle; \"abaixo\", o espelho. Abaixo de ${MachineTables.MIN_CASES} casos a máquina diz \"amostra pequena\". Janelas sobrepostas: os casos não são independentes."); out()
    out("| Volatilidade | Estrutura | Casos | Acima do custo | Abaixo do custo | Dentro do custo |"); out("|---|---|---|---|---|---|")
    for (b in 0 until 3) for (s in -1..1) { val q = MachineTables.cell(b, s); val k = max(1, memN[q]).toDouble()
        out("| ${listOf("baixa", "média", "alta")[b]} | ${if (s > 0) "de alta" else if (s < 0) "de baixa" else "mista"} | ${memN[q]} | ${f(memUp[q] * 100 / k, 1)}% | ${f(memDown[q] * 100 / k, 1)}% | ${f((memN[q] - memUp[q] - memDown[q]) * 100 / k, 1)}% |") }

    out(); out("## 9. Estado ao ligar o aplicativo"); out()
    out("O laboratório mede as mentes como uma sequência contínua desde o início do período. O aplicativo, ao ligar, reconstrói o estado repassando os últimos ${TraderMinds.REPLAY_BARS} candles fechados (`TraderMinds.replay`, N = ${TraderMinds.REPLAY_BARS}, o mesmo valor usado aqui) e depois segue candle a candle como o laboratório. Conferência em $checked pontos espalhados pelo teste, nas mentes do produto (${vP.name}), comparando o estado reconstruído com o da sequência contínua:"); out()
    out("| Estados de trader iguais | Contagem de votos das três salas igual | Lado geral igual |"); out("|---|---|---|")
    out("| ${f(sameState * 100.0 / max(1L, seen), 2)}% | ${f(sameRooms * 100.0 / max(1, checked), 1)}% | ${f(sameDir * 100.0 / max(1, checked), 1)}% |")
    out(); out(if (sameState == seen && sameRooms == checked) "Nos pontos conferidos a reconstrução chegou ao mesmo estado da sequência contínua. É uma amostra, não uma prova: uma tese já usada ou uma sequência de perdas de antes da janela pode, em princípio, fazer os primeiros candles depois de ligar diferirem do que foi medido aqui."
        else "Onde difere, a causa é memória mais longa que N: uma sequência de perdas ou uma tese já usada de antes da janela. Depois de ligar, os primeiros candles podem portanto diferir do que foi medido aqui nessa proporção.")

    out(); out("## 10. Tempo de avaliação"); out()
    out("$runs avaliações em candles fechados consecutivos do teste, uma por vez, depois de $warmup de aquecimento. Medido nesta máquina de laboratório (JVM, ${Runtime.getRuntime().availableProcessors()} núcleos), não no celular: no aparelho o tempo não está medido."); out()
    out("| O que | Média (µs) | p99 (µs) |"); out("|---|---|---|")
    out("| Hoje: Super Salas (`SuperRooms.evaluate`) | ${f(bToday.first, 0)} | ${f(bToday.second, 0)} |")
    out("| As dez máquinas sozinhas (`Machines.read` sobre a janela já montada) | ${f(bMach.first, 1)} | ${f(bMach.second, 1)} |")
    out("| As dez máquinas + as dez frases | ${f(bMachText.first, 1)} | ${f(bMachText.second, 1)} |")
    out("| Mentes sozinhas (`TraderMinds.step(candles)`: 150 votos, percepção, dez máquinas, 150 mentes, leitura) | ${f(bStep.first, 0)} | ${f(bStep.second, 0)} |")
    out("| Mentes sobre a leitura já feita pelas Super Salas (`TraderMinds.step(scan, time)`, com as dez máquinas) | ${f(bShared.first, 0)} | ${f(bShared.second, 0)} |")
    out("| Mentes sozinhas + os 150 pensamentos, ações e consultas | ${f(bText.first, 0)} | ${f(bText.second, 0)} |")
    out(); out("Acréscimo das dez máquinas por candle fechado: ${f(bMach.first, 1)} µs em média (meta: no máximo ${f(budget, 0)} µs) — " + (if (bMach.first <= budget) "dentro da meta." else "**fora da meta.**") + " Reconstrução ao ligar (`replay` de ${TraderMinds.REPLAY_BARS} candles): ${f(bReplay, 1)} ms em média.")

    out(); out("## 11. Decisão"); out()
    out("### Máquinas dentro da convicção"); out()
    out("| Condição | Medido | Vale? |"); out("|---|---|---|")
    out("| M+10 não é pior que M por mais de 1 erro-padrão (stop exato) | M+10 − M = ${pm(diffQ)} contra −1 × ${f(rQ.seRef)} | ${if (adopt) "sim" else "não"} |")
    out(); out(if (adopt) "**Os termos das máquinas ficam dentro da convicção: `machinesInConviction = true`.** Isso quer dizer só que, no teste, as mentes com as máquinas não foram mensuravelmente piores que sem elas (${pm(diffQ)} ± ${f(rQ.seRef)} por operação, ${f(diffQ / rQ.seRef, 1)} erros-padrão). Com o stop no fechamento do candle a diferença é ${pm(diffQClose)} ± ${f(rowsClose[2].seRef)} (${f(diffQClose / rowsClose[2].seRef, 1)} erros-padrão); no walk-forward M+10 não foi pior que M em $foldsQ de ${folds.size} trechos. Uma diferença desse tamanho, na ${testRuns}ª medição do mesmo teste e com as listas de consulta e os vetos escolhidos à mão, não demonstra que as máquinas ajudam. **Não é uma afirmação de que as máquinas deixam o aplicativo mais certeiro: nada aqui paga o custo.**"
        else "**As máquinas ficam só como leituras na tela e não entram na convicção: `machinesInConviction = false`.** No teste as mentes com as máquinas foram piores que sem elas por mais de 1 erro-padrão (${pm(diffQ)} ± ${f(rQ.seRef)} por operação). As dez leituras e a linha \"Consultou\" de cada trader continuam na tela, marcadas como leitura.")
    out(); out("### Alertas"); out()
    out("Mentes do produto: ${vP.name}."); out()
    out("| Condição | Medido | Vale? |"); out("|---|---|---|")
    out("| ${vP.name} − A por operação > 2 erros-padrão | ${pm(diff)} contra 2 × ${f(rP.seDiff)} = ${f(2 * rP.seDiff)} | ${if (clear) "sim" else "não"} |")
    out("| ${vP.name} melhor que A em 3 de 4 trechos | $foldWins de ${folds.size} | ${if (foldsOk) "sim" else "não"} |")
    out("| Operações por dia de ${vP.name} não passam das de A | ${f(rP.st.perDay, 1)} contra ${f(rA.st.perDay, 1)} | ${if (tradesOk) "sim" else "não"} |")
    out(); out("**`mindsDriveAlerts = false`: as mentes ficam só como informação na tela e os alertas continuam vindo das salas como hoje.** " + (if (ruleMet) "As três condições valeram nesta rodada, mas esta é a ${testRuns}ª medição no mesmo período de teste (seção 13): não é uma medição intocada e não liga a chave. Para ligar é preciso confirmar em dados que ninguém viu (novos meses de candles), sem mudar nada." else "As três condições não valeram juntas nesta rodada; e mesmo que valessem, esta é a ${testRuns}ª medição no mesmo período de teste (seção 13)."))
    out(); out("Dois motivos a mais para a cautela, medidos nesta rodada: com o stop preenchido no fechamento do candle a diferença para as salas é ${pm(diffClose)} ± ${f(rPClose.seDiff)} (seção 5); e a expectativa líquida das mentes continua " + (if (rP.st.exp < 0) "negativa (${f(rP.st.exp)} por operação): perdem menos que as salas, não ganham." else "em ${f(rP.st.exp)} por operação, dentro do que o erro-padrão permite dizer."))
    out(); out("O que este relatório não mede: o candle em formação (`peek`), o aparelho, XAUUSD, um custo diferente de US$ ${f(cost)} (no aplicativo a máquina Custo usa o custo informado pelo usuário, e o veto \"sem espaço\" muda com ele) e qualquer execução real (derrapagem além do cenário da seção 5). Nada aqui é promessa de acerto ou de lucro.")
    out(); out("## 12. O que foi simplificado em relação ao desenho"); out()
    for (s in listOf(
        "Níveis para a qualidade do rompimento (percepção): só o extremo de ${Perception.BREAK_BARS} candles (rompimento nos últimos ${Perception.BREAK_LOOK} candles, ou furo e volta no próprio candle); os pivôs e números redondos entram na distância e nos toques, não no rompimento.",
        "Terço do fechamento no candle: cortes fixos em 1/3 e 2/3, não tercis medidos.",
        "Fatos do candle (corpo, pavios, inside/outside, NR7, engolfo) são calculados e mostrados, mas a convicção usa só as seis evidências do desenho (estrutura, pullback, fechamento, rompimento, nível, esforço × resultado) e, quando adotadas, as máquinas consultadas.",
        "Pesos w e pesos das máquinas: medidos nas chamadas das regras (não nas entradas das mentes) e normalizados para a maior das seis evidências valer ${f(MindsModel.W_MAX)}.",
        "Histórico do trader no contexto: média antes do custo das chamadas do trader (segurando ${TraderMemory.HOLD_BARS} candles); serve só para marcar os contextos em que ele não vota.",
        "Ideia perdida = terminou com o preço contra a entrada (antes do custo) ou foi invalidada. Com o custo quase toda ideia de poucos candles perde e todos ficariam parados sempre.",
        "Queda de convicção: abaixo de θ o trader volta de pronto para armando; abaixo de ${f(MindsModel.K_NEUTRAL)} larga a tese. Uma tese largada, vencida ou já operada só volta quando muda (novo pivô confirmado ou a regra dispara de novo).",
        "O gatilho exige que o trader já estivesse pronto no candle anterior; tese, convicção e entrada nunca acontecem no mesmo candle.",
        "Invalidação: um único nível, o mais próximo entre o pivô atrás da entrada e 1 ATR contra; em M+10, também o rompimento de pivô marcado pela máquina Estrutura.",
        "Sequência de perdas esquecida depois de ${TraderMinds.FORGET_BARS} candles sem nova perda, para o estado depender de um passado limitado.",
        "Contagem ponderada: cada voto pesa a convicção do trader na entrada; o lado da sala usa a contagem simples.",
        "Sala Tendência: a regra é o viés, mas o viés fica de pé pela paciência do trader mesmo se a regra se calar (como a tese da Reversão); sem isso os estilos cuja regra vale um candle só nunca chegariam ao gatilho.",
        "Médias em ATR (ideias, pesos) com cada movimento limitado a ±${f(capAtr, 0)} ATR.",
        "Máquinas: pivôs com ${Machines.PIVOT_SPAN} candles de cada lado (confirmados ${Machines.PIVOT_SPAN} candles depois), no máximo ${Machines.PIVOTS} de cada tipo na janela de ${RoomCtx.WINDOW} candles; um pivô acima do preço é resistência e abaixo é suporte; números redondos no mesmo passo das salas. Percentil do ATR contra a própria janela, não contra o histórico inteiro. As sessões do Relógio são nomes por hora UTC (00–06 Ásia, 07–12 Europa, 13–20 América, 21–23 fim do dia), uma convenção.",
        "M e M+10 dividem horizontes e deslocamentos (ajustados sem máquinas); só a vantagem mínima e os tempos são escolhidos por variante.",
        "Erro-padrão do walk-forward não calculado: só a contagem de trechos, como pedem as regras.",
    )) out("- $s")
    out(); out("## 13. Histórico: rodadas anteriores no mesmo teste e a retirada da intuição"); out()
    out("O período de teste já foi medido $testRuns vezes. Os números das rodadas anteriores ficam aqui como registro; não são desta rodada."); out()
    out("- **Primeira rodada** (a única intocada), teste: A −4.10 por operação (237.8 por dia); M −3.97 ± 0.35 (95.4 por dia); M − A = +0.13 ± 0.37; walk-forward 4 de 4; `mindsDriveAlerts = false`.")
    out("- **Segunda rodada**, depois de corrigir dois defeitos vistos nas tabelas da escolha (médias em ATR sem limite, corrigidas com o limite de ±${f(capAtr, 0)} ATR; e a tese da sala Tendência que sumia no candle seguinte, corrigida com o viés que fica de pé pela paciência). Teste, stop exato: A −4.10; M com intuição −2.91 ± 0.34 (86.7 por dia), M − A = +1.20 ± 0.38; walk-forward 3 de 4. Com o stop no fechamento: M − A = +0.17 ± 0.42. A regra dos alertas valeu, mas numa rodada repetida: `mindsDriveAlerts = false`.")
    out("- **Ablação da intuição, na segunda rodada** (stop exato, diferença para A por operação): mentes com a intuição inteira +1.20 ± 0.38 (líquido −2.91); sem intuição +1.41 ± 0.43 (líquido −2.69); só a parte a (histórico do trader no contexto) +1.25 ± 0.41 (líquido −2.86); só a parte b (memória de padrões) +0.97 ± 0.45 (líquido −3.13). Com o stop no fechamento: com intuição +0.17 ± 0.42, sem intuição +0.17 ± 0.48. Sem a intuição o resultado foi pelo menos tão bom: **ela não ajudou e foi retirada por isso.**")
    out("- **Esta rodada** (terceira): intuição retirada do código, dez máquinas analíticas acrescentadas. M desta rodada é a mente sem intuição, com horizontes e deslocamentos reajustados sem ela na escolha; M+10 soma as máquinas. Resultado: A ${f(rA.st.exp)}; M ${f(rM.st.exp)} ± ${f(rM.seExp)} (M − A = ${pm(rM.st.exp - rA.st.exp)} ± ${f(rM.seDiff)}); M+10 ${f(rQ.st.exp)} ± ${f(rQ.seExp)} (M+10 − A = ${pm(rQ.st.exp - rA.st.exp)} ± ${f(rQ.seDiff)}; M+10 − M = ${pm(diffQ)} ± ${f(rQ.seRef)}).")
    out("- O laboratório desta rodada foi executado duas vezes. Entre uma execução e outra mudaram só uma tolerância numérica de empate no percentil da máquina Volatilidade e frases deste relatório; nenhuma escolha, lista ou limiar foi refeito. Primeira execução, teste: M −2.72 ± 0.37; M+10 −2.08 ± 0.42; M+10 − M = +0.64 ± 0.32.")
    out(); out("Cada mudança depois de ver um teste gasta esse teste. Por isso a chave gravada é `mindsDriveAlerts = false`, e o arquivo gerado guarda à parte `ruleMetOnThisRun = $ruleMet` e `testRuns = $testRuns`.")
    File(args[2]).writeText(sb.toString())

    // ================= generated file =================
    val tst = table(vP.run, split, n); val plans = java.util.TreeMap<Int, RoomPlan>()
    for ((k, p) in vP.plans) { val t = tst[k][hs.indexOf(p.minutes)]; if (t.cnt > 0) plans[k] = RoomPlan(p.minutes, t.cnt, t.wr, t.exp) }
    val g = StringBuilder("package btc.engine\n\n/** Calibration of the trader minds and of the analytical machines. GENERATED by `Backtest minds` from real BTCUSDT M1 data (${day(w)} to ${day(n - 1)}); do not edit by hand. Everything fitted comes from the selection period (${day(w)} to ${day(split - 1)}). XAUUSD was not measured. */\nobject MindStats {\n")
    g.append("    /** Written false: the test period has been measured [testRuns] times (docs/minds-lab.md, section 13), and a switch is not turned on by a run on data already looked at. The minds are information only. */\n    const val mindsDriveAlerts = $drive\n")
    g.append("    /** What the alerts rule gave on this run alone (the minds beat the plain rooms per trade by more than 2 day-clustered standard errors, won at least 3 of 4 walk-forward folds and did not trade more often). It does not switch [mindsDriveAlerts] on. */\n    const val ruleMetOnThisRun = $ruleMet; const val testRuns = $testRuns\n")
    g.append("    /** The lab's decision on the analytical machines inside the minds: true = their evidence, vetoes and invalidation stay in the conviction, because on the test period the minds with them were not worse than without them by more than 1 standard error; false = the machines are readings on the screen only. Not a claim that they help. */\n    const val machinesInConviction = $adopt\n")
    g.append("    const val cost = ${f(cost)}; const val selFrom = \"${day(w)}\"; const val selTo = \"${day(split - 1)}\"; const val testFrom = \"${day(split)}\"; const val testTo = \"${day(n - 1)}\"\n")
    g.append("    /** Test period, USD per trade at 1 BTC after cost: plain rooms, the product minds (with the machines when [machinesInConviction]), their paired difference and its standard error (block bootstrap by UTC day); the minds before cost; trades per day of both; share of the minds' trades in profit after cost; the same difference with every stop filled at the candle's close. */\n")
    g.append("    const val baseTestNet = ${f(rA.st.exp)}; const val mindsTestNet = ${f(rP.st.exp)}; const val testDiff = ${f(diff)}; const val testDiffSe = ${f(rP.seDiff)}; const val mindsTestGross = ${f(rP.st.gross)}; const val baseTestPerDay = ${f(rA.st.perDay, 1)}; const val mindsTestPerDay = ${f(rP.st.perDay, 1)}; const val mindsTestWin = ${f(rP.st.win / 100, 4)}; const val testDiffClose = ${f(diffClose)}; const val testDiffCloseSe = ${f(rPClose.seDiff)}\n")
    g.append("    /** Does the minds' expectancy end above zero after cost on the test period; walk-forward folds (of [walkForwardFolds]) where the minds had a higher expectancy than the plain rooms. */\n    const val paysCost = ${rP.st.exp > 0}; const val walkForwardFolds = ${folds.size}; const val walkForwardBetter = $foldWins\n")
    g.append("    /** Test period, the minds without the machines and the minds consulting them: net and gross per trade, trades per day; their paired difference (with − without) and its standard error, with the exact stop and with the stop at the candle's close; folds where the minds with the machines were not worse. */\n")
    g.append("    const val plainTestNet = ${f(rM.st.exp)}; const val plainTestGross = ${f(rM.st.gross)}; const val plainTestPerDay = ${f(rM.st.perDay, 1)}; const val machinesTestNet = ${f(rQ.st.exp)}; const val machinesTestGross = ${f(rQ.st.gross)}; const val machinesTestPerDay = ${f(rQ.st.perDay, 1)}\n")
    g.append("    const val machinesDiff = ${f(diffQ)}; const val machinesDiffSe = ${f(rQ.seRef)}; const val machinesDiffClose = ${f(diffQClose)}; const val machinesDiffCloseSe = ${f(rowsClose[2].seRef)}; const val machinesFoldsNotWorse = $foldsQ\n")
    g.append("    /** Evaluation time on the lab machine, microseconds: [TraderMinds.step] alone (mean, p99) and [Machines.read] alone (mean, p99). Not measured on a phone. Share of trader states a start-up replay reproduced. */\n    const val benchMeanMicros = ${f(bStep.first, 0)}; const val benchP99Micros = ${f(bStep.second, 0)}; const val machinesMeanMicros = ${f(bMach.first, 1)}; const val machinesP99Micros = ${f(bMach.second, 1)}; const val replayAgreement = ${f(sameState.toDouble() / max(1L, seen), 4)}\n")
    g.append("    /** Context cuts, as in the Super Salas: ATR(14) as % of price (terciles) and the efficiency ratio from which the market counts as directional (median). */\n    val volCuts = doubleArrayOf(${f(model.volCuts[0], 5)}, ${f(model.volCuts[1], 5)}); const val trendEr = ${f(model.trendEr, 4)}\n")
    g.append("    /** Candles an idea lives, per room. */\n    val horizon = intArrayOf(${model.horizon.joinToString(", ")})\n")
    g.append("    /** Evidence weights, room × (structure, pullback, close location, break quality, level distance, effort/result). */\n    val weights = doubleArrayOf(${model.weights.joinToString(", ") { f(it, 4) }})\n")
    g.append("    /** Machine weights, room × (Estrutura, Níveis, Impulso, Rejeição, Compressão, Volume). Used only while [machinesInConviction]. */\n    val machineWeights = doubleArrayOf(${model.machineWeights.joinToString(", ") { f(it, 4) }})\n")
    g.append("    /** Added to the conviction threshold of each of the 30 styles. */\n    val thetaOffset = doubleArrayOf(${model.thetaOffset.joinToString(", ") { f(it, 2) }})\n")
    g.append("    /** Minds in an idea one side of a room must lead by. */\n    const val lead = ${model.lead}\n")
    g.append("    /** [Rooms.key] -> holding time chosen on the selection period for the minds, with its out-of-sample cases, net hit rate and expectancy (USD per 1 BTC after cost). */\n")
    g.append("    val plans: Map<Int, RoomPlan> = mapOf(" + plans.entries.joinToString(", ") { e -> e.key.toString() + " to RoomPlan(" + e.value.minutes + ", " + e.value.n + ", " + f(e.value.win, 4) + ", " + f(e.value.exp) + ")" } + ")\n")
    g.append("    /** Relógio: per UTC hour, mean (high − low) / close × 100 of an M1 candle and its number of candles. Selection period only. */\n    val hourRange = doubleArrayOf(${tables.hourRange.joinToString(", ") { f(it, 5) }}); val hourCandles = intArrayOf(${hourN.joinToString(", ")})\n")
    g.append("    /** Memória de contexto: per volatility bucket × structure state (3 × 3), cases and those whose close ${MachineTables.MEM_BARS} candles later was more than [cost] above / below. Selection period only. */\n    val memCases = intArrayOf(${memN.joinToString(", ")}); val memUp = intArrayOf(${memUp.joinToString(", ")}); val memDown = intArrayOf(${memDown.joinToString(", ")})\n")
    g.append("    /** Trader × context (150 × 6): `calls,mean result before cost in USD` per cell, ';' between cells, empty = no calls. Selection period only. */\n    const val prior = \"" + MindsModel.save(model.priorN, model.priorMean) + "\"\n}\n")
    File(args[3]).writeText(g.toString())
    println(sb.substring(sb.indexOf("## 4.")))
}
