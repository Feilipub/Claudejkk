package btc.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One simulated operation of the lab. [net] is USD per 1 BTC after cost under three fills, all with the entry at the OPEN of the
 * candle after the reading: 0 = stop and target at their exact level; 1 = stop paid at the close of the candle that touched it;
 * 2 = stop and target both paid at that close.
 */
internal open class TonyLabTrade(val ei: Int, val xi: Int, val net: DoubleArray)

/** One of Tony's operations with what the lab needs to judge his targets: the frequency each target carried and whether the price got there before the first stop. */
internal class TonyLabOp(val t: TonyTrade, ei: Int, xi: Int, net: DoubleArray, val said: DoubleArray, val got: BooleanArray, val had: BooleanArray) : TonyLabTrade(ei, xi, net)

/**
 * TONY LAB: `tony <m1.csv> <report.md> <TonyStats.kt> [seconds.csv] [cache.bin]`. Fits Tony's tables and chooses his parameters
 * on the SELECTION period only (first 60% of the candles), then measures both profiles ONCE on the test period against the
 * Oráculo at Agressivo, the plain rooms desk and "Tony básico". Runs the same [TraderTony] the app runs. BTCUSDT only.
 */
fun tonyLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val n = candles.size; val cost = 6.4; val secFile = args.getOrNull(4)?.takeIf { it != "-" }?.let { File(it) }; val cache = args.getOrNull(5)?.let { File(it) }
    val times = LongArray(n) { candles[it].openTime }; val o = DoubleArray(n) { candles[it].open }; val h = DoubleArray(n) { candles[it].high }; val l = DoubleArray(n) { candles[it].low }; val c = DoubleArray(n) { candles[it].close }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val dayMs = 86_400_000L; val w = SuperRooms.CANDLES; val split = (n * 0.6).toInt(); val nr = TonyRegime.entries.size
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s) }
    fun fm(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(Locale.US, "%.${d}f", x)
    fun sg(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(Locale.US, "%+.${d}f", x)
    fun pc(x: Double, d: Int = 1) = if (x.isNaN()) "–" else String.format(Locale.US, "%.${d}f%%", 100 * x)
    fun day(i: Int) = java.time.Instant.ofEpochMilli(times[min(i, n - 1)]).toString().take(10)
    val t00 = System.currentTimeMillis(); fun log(s: String) { System.err.println("[${(System.currentTimeMillis() - t00) / 1000}s] $s") }
    fun idx(t: Long) = java.util.Arrays.binarySearch(times, t)

    // ================= 1. the Oráculo: what its specialists said at every closed candle, and its own operations =================
    val specFrom = 400; val oracleDir = ByteArray(n) { TonySources.ABSENT.toByte() }; val oracleTrades = ArrayList<TonyLabTrade>()
    run {
        val ecfg = EngineConfig(costUsd = cost); val f = Features(Series(candles), Indicators.all())
        val spec = Array(Specialists.COUNT) { ByteArray(n) { 2 } }; val core = ByteArray(n)
        val cached = cache != null && cache.exists() && DataInputStream(cache.inputStream().buffered()).use { s -> if (s.readInt() != n || s.readLong() != times[n - 1]) false else { for (a in spec) s.readFully(a); s.readFully(core); true } }
        if (!cached) {
            val p0 = ScalpProfile.entries[0]; val sc0 = ScalpProfiles.config(p0); val ec0 = ScalpProfiles.engine(ecfg, ScalpProfiles.defaults(p0))
            IntStream.range(specFrom, n).parallel().forEach { i ->
                val sw = SidewaysDetector.score(f, i, ecfg); val rg = RegimeEngine.classify(f, i, ecfg, sw); val v = ConsensusEngine.view(f, i, ecfg, rg)
                core[i] = ScalpEngine.trigger(f, i, v, sw, rg, ec0, sc0).dir.toByte()
                val cx = AgentContext(f, i, times[i], v, rg, sw, inst, ecfg, null, times[i] / 60_000, cost)
                for (id in 1..Specialists.COUNT) spec[id - 1][i] = Specialists.dirOf(id, cx).toByte() }
            if (cache != null) DataOutputStream(cache.outputStream().buffered()).use { s -> s.writeInt(n); s.writeLong(times[n - 1]); for (a in spec) s.write(a); s.write(core) }
        }
        log("oráculo: leitura por candle ${if (cached) "do cache" else "calculada"}")
        val cons = arrayOfNulls<OracleConsensus>(n)
        IntStream.range(specFrom, n).parallel().forEach { i -> val cc = Oracle.consensus(OracleLevel.AGRESSIVO.activeOnly, -1, null) { id -> spec[id - 1][i].toInt() }; cons[i] = cc; oracleDir[i] = cc.dir.toByte() }
        // the Oráculo as shipped (level Agressivo, default signal), stepped over closed candles exactly as its own signal lab does
        val desk = OracleDesk(inst, OracleLevel.AGRESSIVO, wisdom = OracleWisdom(false, false, false)) { ecfg }; var open: OracleOp? = null; var ei = 0
        for (i in specFrom until n - 1) { if (f.atr[i].isNaN()) continue
            desk.step(OracleTick(times[i], times[i] / 60_000, f.close[i], f.s.h[i], f.s.l[i], true, f.atr[i], cons[i]!!, core[i].toInt())) { dd, strong -> Oracle.project(inst.symbol, f, i, dd, strong, ecfg) }
            for (t in desk.drainTrades()) { val adj = t.dir * (o[ei + 1] - c[ei]); val atClose = (c[i] - t.entry) * t.dir - cost
                oracleTrades += TonyLabTrade(ei, i, doubleArrayOf(t.net - adj, (if (t.why == "STOP") atClose else t.net) - adj, (if (t.why == "STOP" || t.why == "ALVO") atClose else t.net) - adj)) }
            val now = desk.op; if (now !== open) { open = now; ei = i } }
        log("oráculo: ${oracleTrades.size} operações")
    }
    System.gc()

    // ================= 2. one pass: the Super Salas and Tony's frame at every closed candle =================
    val frames = arrayOfNulls<TonyFrame>(n); val roomDir = ByteArray(n); val roomKey = ByteArray(n) { -1 }; val roomAtr = DoubleArray(n) { Double.NaN }; val vw = DoubleArray(n)
    run { val s = TonySession(); for (i in 0 until n) { s.add(candles[i]); vw[i] = s.vwap } }
    IntStream.range(w - 1, n).parallel().forEach { i -> val win = candles.subList(i - w + 1, i + 1); val sv = SuperRooms.evaluate(win, times[i]) ?: return@forEach
        roomDir[i] = sv.base.dir.toByte(); roomKey[i] = sv.base.key.toByte(); roomAtr[i] = sv.base.atr
        frames[i] = TonyFrame.build(win, true, TonySources(TonySources.families(sv), true, sv.base.dir, sv.dir, oracleDir[i].toInt()), sv.base, vw[i]) }
    log("quadros prontos")
    // the plain rooms desk, as its own lab runs it, with the plans it ships
    val roomTrades = ArrayList<TonyLabTrade>()
    run { val dk = RoomsDesk(0, 0, RoomStats.targetAtr, RoomStats.stopAtr, 0.0, RoomStats.flipExit, RoomStats.rearm)
        for (i in w - 1 until n - 1) { val d = roomDir[i].toInt(); val k = if (d == 0) -1 else roomKey[i].toInt(); val t = times[i] + 60_000
            dk.update(RoomsView(t, emptyList(), d, k, RoomStats.plans[k], c[i], roomAtr[i]), c[i], t, h[i], l[i]) }
        for (t in dk.trades) { val ei = idx(t.start - 60_000); val xi = idx(t.end - 60_000); if (ei < 0 || xi < 0 || ei + 1 >= n) continue
            val adj = t.dir * (o[ei + 1] - c[ei]); val g = (t.exit - t.entry) * t.dir; val gc = (c[xi] - t.entry) * t.dir
            roomTrades += TonyLabTrade(ei, xi, doubleArrayOf(g - adj - cost, (if (t.why == "STOP") gc else g) - adj - cost, (if (t.why == "STOP" || t.why == "ALVO") gc else g) - adj - cost)) } }
    log("salas: ${roomTrades.size} operações")

    // ================= statistics =================
    class St(val tr: List<TonyLabTrade>, val a: Int, val b: Int) {
        val cnt = tr.size; val days = (b - a) / 1440.0; val perDay = cnt / days; val day0 = times[a] / dayMs; val nDays = (times[b - 1] / dayMs - day0).toInt() + 1
        val dn = DoubleArray(nDays); val ds = Array(3) { DoubleArray(nDays) }
        init { for (x in tr) { val d = (times[x.ei] / dayMs - day0).toInt().coerceIn(0, nDays - 1); dn[d] += 1.0; for (k in 0..2) ds[k][d] += x.net[k] } }
        fun exp(k: Int = 0) = if (cnt == 0) Double.NaN else ds[k].sum() / cnt
        fun gross(k: Int = 0) = exp(k) + cost
        fun netDay(k: Int = 0) = ds[k].sum() / days
        fun hit(k: Int = 0) = if (cnt == 0) Double.NaN else tr.count { it.net[k] > 0 }.toDouble() / cnt
        fun pf(k: Int = 0): Double { var gp = 0.0; var gl = 0.0; for (x in tr) { val v = x.net[k]; if (v > 0) gp += v else gl -= v }; return if (gl == 0.0) Double.NaN else gp / gl }
        fun maxDd(k: Int = 0): Double { var eq = 0.0; var pk = 0.0; var dd = 0.0; for (x in tr) { eq += x.net[k]; pk = max(pk, eq); dd = max(dd, pk - eq) }; return dd }
        val meanBars get() = if (cnt == 0) Double.NaN else tr.sumOf { (it.xi - it.ei).toDouble() } / cnt
    }
    /** Day-block bootstrap over one range: whole UTC days resampled with replacement, the same resamples for every run, so differences are paired by day. */
    class Boot(nDays: Int, val days: Double, reps: Int = 1000) {
        private val ix = java.util.SplittableRandom(20261204L).let { r -> Array(reps) { IntArray(nDays) { r.nextInt(nDays) } } }
        private fun se(stat: (IntArray) -> Double): Double { var s = 0.0; var ss = 0.0; var m = 0; for (x in ix) { val v = stat(x); if (v.isNaN()) continue; s += v; ss += v * v; m++ }; return if (m < 2) Double.NaN else sqrt(max(0.0, ss / m - (s / m) * (s / m)) * m / (m - 1)) }
        private fun e(st: St, k: Int, x: IntArray): Double { var a = 0.0; var q = 0.0; for (d in x) { a += st.ds[k][d]; q += st.dn[d] }; return if (q == 0.0) Double.NaN else a / q }
        fun seExp(st: St, k: Int = 0) = se { e(st, k, it) }
        fun seDiffExp(v: St, b: St, k: Int = 0) = se { e(v, k, it) - e(b, k, it) }
        fun seDiffDay(v: St, b: St, k: Int = 0) = se { x -> var a = 0.0; for (d in x) a += v.ds[k][d] - b.ds[k][d]; a / days }
        fun seDay(v: St, k: Int = 0) = se { x -> var a = 0.0; for (d in x) a += v.ds[k][d]; a / days }
    }
    fun within(l: List<TonyLabTrade>, a: Int, b: Int) = l.filter { it.ei >= a && it.ei < b }

    // ================= Tony over a range of candles: the same engine the app runs =================
    class Run(val tr: List<TonyLabOp>, val analysed: Int, val eligible: Int, val watched: Int, val discarded: Int, val late: Int)
    fun sim(cfg0: TonyConfig, model: TonyModel, a: Int, b: Int): Run {
        val cfg = cfg0.copy(moduleBudgetMicros = 0); val tony = TraderTony(inst, cfg.profile, model, cfg); val res = ArrayList<TonyLabOp>(); var an = 0; var el = 0; var wa = 0; var di = 0; var la = 0
        var said = DoubleArray(3) { Double.NaN }; var curId = 0L
        for (i in max(a, w - 1) until b - 1) { val f = frames[i] ?: continue
            val v = tony.advance(f, times[i] + 60_000, cost = cost)
            for (op in v.ranking) { an++; if (op.eligible) el++ else if (op.status == TonyOppStatus.OBSERVACAO) wa++ else { di++; if (op.late) la++ } }
            val t = v.closed
            if (t != null && t.known) { val ei = idx(t.entryTime - 60_000); val adj = t.dir * (o[ei + 1] - c[ei]); val g = (t.exit - t.entry) * t.dir; val gc = (c[i] - t.entry) * t.dir
                val prices = doubleArrayOf(t.t1, t.t2, t.t3); val had = BooleanArray(3) { !prices[it].isNaN() }; val got = BooleanArray(3)
                for (k in ei + 1..min(n - 1, ei + TonyModel.STUDY_BARS)) { if ((if (t.dir > 0) l[k] - t.stop0 else t.stop0 - h[k]) <= 0) break
                    for (q in 0..2) if (had[q] && (if (t.dir > 0) h[k] - prices[q] else prices[q] - l[k]) >= 0) got[q] = true }
                res += TonyLabOp(t, ei, i, doubleArrayOf(g - adj - cost, (if (t.kind == TonyExit.PROTECTIVE) gc else g) - adj - cost, (if (t.kind == TonyExit.PROTECTIVE || t.kind == TonyExit.TARGET) gc else g) - adj - cost), if (t.id == curId) said else DoubleArray(3) { Double.NaN }, got, had) }
            val op = tony.op; if (op != null && op.id != curId) { curId = op.id; said = DoubleArray(3) { q -> op.targets.firstOrNull { it.index == q + 1 }?.freq ?: Double.NaN } }
        }
        return Run(res, an, el, wa, di, la)
    }

    // ================= fitting, always on a stated range =================
    val cap = 3.0; val weightRef = 0.05; val weightBars = 5; val studyCfg = TonyConfig.base(TonyProfile.AGRESSIVO)
    class Fit(val model: TonyModel, val cfg: Map<TonyProfile, TonyConfig>, val wN: IntArray, val wMean: DoubleArray, val notes: Map<TonyProfile, List<String>>, val tried: Int, val selRuns: Map<TonyProfile, Run>)
    fun modelOf(a0: Int, b: Int, keep: Pair<IntArray, DoubleArray>? = null): TonyModel { val a = max(a0, w)
        // cluster × regime: mean move in ATR over [weightBars] candles after the cluster TAKES a side, in the regime of that candle
        val wn = IntArray(TonyBrain.CLUSTERS * nr); val ws = DoubleArray(TonyBrain.CLUSTERS * nr)
        for (i in a until b - weightBars) { val f = frames[i] ?: continue; val p = frames[i - 1] ?: continue; val rg = f.regime.ordinal; val mv = (c[i + weightBars] - c[i]) / f.atr
            for (k in 0 until TonyBrain.CLUSTERS) { val d = if (k < 30) f.src.fam[k].toInt() else f.src.oracleDir; val pd = if (k < 30) p.src.fam[k].toInt() else p.src.oracleDir
                if (d == 0 || d == TonySources.ABSENT || d == pd) continue; wn[k * nr + rg]++; ws[k * nr + rg] += (mv * d).coerceIn(-cap, cap) } }
        val cw = DoubleArray(wn.size) { if (wn[it] < TonyModel.MIN_CELL) 1.0 else (1 + ws[it] / wn[it] / weightRef).coerceIn(0.0, 2.0) }
        if (keep != null) { System.arraycopy(wn, 0, keep.first, 0, wn.size); for (k in wn.indices) keep.second[k] = if (wn[k] == 0) Double.NaN else ws[k] / wn[k] }
        // playbook × volatility: how far every trigger travelled, in R, before its stop
        class Acc { var m = 0; val reach = IntArray(TonyCell.POINTS); val b1 = ArrayList<Int>(); val b2 = ArrayList<Int>(); val mfe = ArrayList<Double>() }
        val acc = HashMap<String, Acc>()
        for (i in a until b - TonyModel.STUDY_BARS - 1) { val f = frames[i] ?: continue
            for (tr in f.triggers) { val d = tr.dir; val stop = TonyBrain.stopOf(f, tr, studyCfg); val sd = (f.price - stop) * d; if (sd <= 0 || sd > studyCfg.maxStopAtr * f.atr) continue
                var mfe = 0.0; var r1 = 0; var r2 = 0
                for (k in i + 1..i + TonyModel.STUDY_BARS) { if ((if (d > 0) l[k] - stop else stop - h[k]) <= 0) break
                    val fav = (if (d > 0) h[k] - f.price else f.price - l[k]) / sd; if (fav > mfe) mfe = fav; if (r1 == 0 && fav >= 1) r1 = k - i; if (r2 == 0 && fav >= 2) r2 = k - i }
                for (key in arrayOf("${tr.play.name}/${f.volCtx}", "${tr.play.name}/3")) { val x = acc.getOrPut(key) { Acc() }; x.m++; x.mfe += mfe; if (r1 > 0) x.b1 += r1; if (r2 > 0) x.b2 += r2
                    for (q in 0 until TonyCell.POINTS) if (mfe >= (q + 1) * TonyCell.STEP) x.reach[q]++ } } }
        fun med(v: List<Int>) = if (v.isEmpty()) 0.0 else v.sorted()[v.size / 2].toDouble()
        val cells = acc.filter { it.value.m >= TonyModel.MIN_CELL }.mapValues { (_, x) -> val s = x.mfe.sorted(); TonyCell(x.m, DoubleArray(TonyCell.POINTS) { x.reach[it].toDouble() / x.m }, med(x.b1), med(x.b2), s[s.size / 4], s[s.size / 2], s[s.size * 3 / 4]) }
        return TonyModel(cw, cells, true) }

    val minPerDay = mapOf(TonyProfile.MODERADO to 2.0, TonyProfile.AGRESSIVO to 8.0)
    val scores = mapOf(TonyProfile.MODERADO to doubleArrayOf(0.60, 0.67, 0.75), TonyProfile.AGRESSIVO to doubleArrayOf(0.50, 0.60, 0.70))
    val leads = mapOf(TonyProfile.MODERADO to doubleArrayOf(2.0, 3.0, 4.0), TonyProfile.AGRESSIVO to doubleArrayOf(1.0, 1.5, 2.5)); val horizons = intArrayOf(10, 20, 30); val minPlay = 200
    fun pool(jobs: List<TonyConfig>, model: TonyModel, a: Int, b: Int): List<Run> { val r = arrayOfNulls<Run>(jobs.size); IntStream.range(0, jobs.size).parallel().forEach { r[it] = sim(jobs[it], model, a, b) }; return r.map { it!! } }
    fun fit(a: Int, b: Int, keep: Pair<IntArray, DoubleArray>? = null): Fit { val model = modelOf(a, b, keep); val cfgs = HashMap<TonyProfile, TonyConfig>(); val notes = HashMap<TonyProfile, List<String>>(); var tried = 0; val runs = HashMap<TonyProfile, Run>()
        for (pf in TonyProfile.entries) { val base = TonyConfig.base(pf); val note = ArrayList<String>(); val need = minPerDay.getValue(pf)
            // (i) playbooks: each one alone with the design parameters; kept when it has a positive result BEFORE cost on at least [minPlay] operations
            val plays = base.playbooks.toList(); val alone = pool(plays.map { base.copy(playbooks = setOf(it)) }, model, a, b).map { St(it.tr, a, b) }; tried += plays.size
            var on = plays.indices.filter { alone[it].cnt >= minPlay && alone[it].gross() > 0 }.map { plays[it] }.toSet()
            if (on.isEmpty()) on = setOf(plays[plays.indices.maxByOrNull { if (alone[it].cnt >= minPlay) alone[it].gross() else -1e9 + alone[it].cnt }!!])
            note += "| Playbook | Operações | Por dia | Bruto/op | Líquido/op | Habilitado |\n|---|---|---|---|---|---|\n" + plays.indices.joinToString("\n") { "| ${plays[it].label} | ${alone[it].cnt} | ${fm(alone[it].perDay, 1)} | ${sg(alone[it].gross())} | ${fm(alone[it].exp())} | ${if (plays[it] in on) "sim" else "não"} |" }
            // (ii) score × lead × horizon: best net per operation among the combinations that trade at least [need] times a day
            val grid = ArrayList<TonyConfig>(); for (s in scores.getValue(pf)) for (ld in leads.getValue(pf)) for (hz in horizons) grid += base.copy(playbooks = on, minScore = s, minLead = ld, horizon = hz); tried += grid.size
            val gs = pool(grid, model, a, b).map { St(it.tr, a, b) }; val ok = grid.indices.filter { gs[it].perDay >= need }
            val pick = if (ok.isEmpty()) grid.indices.maxByOrNull { gs[it].cnt }!! else ok.maxByOrNull { gs[it].exp() }!!
            var cur = grid[pick]; var curSt = gs[pick]
            note += "| Nota mínima | Vantagem mínima | Horizonte | Operações/dia | Líquido/op | Bruto/op |\n|---|---|---|---|---|---|\n" + grid.indices.joinToString("\n") { "| ${fm(grid[it].minScore)} | ${fm(grid[it].minLead, 1)} | ${grid[it].horizon} | ${fm(gs[it].perDay, 1)} | ${fm(gs[it].exp())} | ${sg(gs[it].gross())} |" + (if (it == pick) " ← escolhida" else "") }
            // (iii) four switches, one at a time, each kept only when it improves the net per operation without dropping under the minimum frequency
            val alts = listOf("stop protegido depois do alvo 1: ${if (cur.protectAtT1) "desligar" else "ligar"}" to cur.copy(protectAtT1 = !cur.protectAtT1), "saída por custo de espera: ${if (cur.costExit) "desligar" else "ligar"}" to cur.copy(costExit = !cur.costExit),
                "confirmação de 1 candle antes da entrada: ${if (cur.confirmBars == 0) "ligar" else "desligar"}" to cur.copy(confirmBars = 1 - cur.confirmBars), "candles de enfraquecimento para sair: ${cur.exitConfirmBars} → ${3 - cur.exitConfirmBars}" to cur.copy(exitConfirmBars = 3 - cur.exitConfirmBars)); tried += alts.size
            val sw = StringBuilder("| Alternativa | Operações/dia | Líquido/op | Adotada |\n|---|---|---|---|\n| (configuração escolhida na grade) | ${fm(curSt.perDay, 1)} | ${fm(curSt.exp())} | — |")
            for ((name, alt) in alts) { val merged = alt.copy(protectAtT1 = if (name.startsWith("stop")) alt.protectAtT1 else cur.protectAtT1, costExit = if (name.startsWith("saída")) alt.costExit else cur.costExit, confirmBars = if (name.startsWith("confirmação")) alt.confirmBars else cur.confirmBars, exitConfirmBars = if (name.startsWith("candles")) alt.exitConfirmBars else cur.exitConfirmBars)
                val st = St(sim(merged, model, a, b).tr, a, b); val take = st.exp() > curSt.exp() && st.perDay >= need
                sw.append("\n| $name | ${fm(st.perDay, 1)} | ${fm(st.exp())} | ${if (take) "sim" else "não"} |"); if (take) { cur = merged; curSt = st } }
            note += sw.toString()
            // (iv) adaptive guards: measured, and switched on only where the selection data shows the need (worse by more than 2 standard errors)
            val run = sim(cur, model, a, b); val tr = run.tr; val after = ArrayList<Double>(); val rest = ArrayList<Double>(); val streak = ArrayList<Double>(); val calm = ArrayList<Double>(); var ls = 0
            for (k in tr.indices) { val x = tr[k]; val p = tr.getOrNull(k - 1)
                (if (p != null && p.net[0] <= 0 && p.t.dir == x.t.dir && x.ei - p.xi < 3) after else rest) += x.net[0]; (if (ls >= 3) streak else calm) += x.net[0]; ls = if (x.net[0] <= 0) ls + 1 else 0 }
            fun worse(x: List<Double>, y: List<Double>): Triple<Double, Double, Boolean> { if (x.size < 30 || y.size < 30) return Triple(Double.NaN, Double.NaN, false); val mx = x.average(); val my = y.average()
                val se = sqrt(x.sumOf { (it - mx) * (it - mx) } / (x.size - 1) / x.size + y.sumOf { (it - my) * (it - my) } / (y.size - 1) / y.size); return Triple(mx - my, se, mx - my < -2 * se) }
            val g1 = worse(after, rest); val g2 = worse(streak, calm); tried += 2
            cur = cur.copy(cooldownBars = if (g1.third) 3 else 0, lossStreakLimit = if (g2.third) 3 else 0)
            note += "| Guarda | Casos | Diferença de líquido/op contra o resto (± EP) | Necessária (pior por mais de 2 EP) |\n|---|---|---|---|\n| Reentrada no mesmo lado até 3 candles depois de uma perda | ${after.size} | ${sg(g1.first)} ± ${fm(g1.second)} | ${if (g1.third) "sim: pausa de 3 candles" else "não: sem pausa"} |\n| Entrada depois de 3 ou mais perdas seguidas | ${streak.size} | ${sg(g2.first)} ± ${fm(g2.second)} | ${if (g2.third) "sim: só entrada confirmada" else "não: sem restrição"} |"
            cfgs[pf] = cur; notes[pf] = note; runs[pf] = if (g1.third || g2.third) sim(cur, model, a, b) else run }
        return Fit(model, cfgs, IntArray(0), DoubleArray(0), notes, tried, runs) }

    // ================= selection: fit; test: measure once =================
    val wN = IntArray(TonyBrain.CLUSTERS * nr); val wMean = DoubleArray(TonyBrain.CLUSTERS * nr)
    val main = fit(w, split, wN to wMean); log("ajuste na escolha feito: ${main.tried} alternativas")
    val model = main.model; val profs = TonyProfile.entries
    val variants = LinkedHashMap<String, TonyConfig>()
    for (pf in profs) variants["Tony ${pf.label}"] = main.cfg.getValue(pf)
    variants["Tony básico"] = TonyConfig.BASIC
    for (pf in profs) { val cf = main.cfg.getValue(pf); variants["${pf.label} sem consenso"] = cf.copy(useConsensus = false); variants["${pf.label} sem precisão de entrada"] = cf.copy(usePrecision = false)
        variants["${pf.label} sem gestão (só alvo, stop e tempo)"] = cf.copy(useManagement = false); variants["${pf.label} com alvo fixo 2 ATR / stop 1 ATR"] = cf.copy(fixedTargets = true) }
    val names = variants.keys.toList(); val testRuns = pool(variants.values.toList(), model, split, n); val selRuns = pool(variants.values.toList(), model, w, split)
    val tst = names.indices.associate { names[it] to St(testRuns[it].tr, split, n) }; val sel = names.indices.associate { names[it] to St(selRuns[it].tr, w, split) }
    val oT = St(within(oracleTrades, split, n), split, n); val rT = St(within(roomTrades, split, n), split, n); val oS = St(within(oracleTrades, w, split), w, split); val rS = St(within(roomTrades, w, split), w, split)
    val boot = Boot(oT.nDays, oT.days); log("teste medido")

    // ---- walk-forward: five consecutive segments, everything fitted on k, measured on k+1 ----
    val seg = IntArray(6) { w + ((n - w).toLong() * it / 5).toInt() }
    class Fold(val a: Int, val b: Int, val e: Int, val st: Map<TonyProfile, St>, val oracle: St, val rooms: St)
    val folds = (0 until 4).map { k -> val ft = fit(seg[k], seg[k + 1]); val rs = pool(profs.map { ft.cfg.getValue(it) }, ft.model, seg[k + 1], seg[k + 2])
        Fold(seg[k], seg[k + 1], seg[k + 2], profs.indices.associate { profs[it] to St(rs[it].tr, seg[k + 1], seg[k + 2]) }, St(within(oracleTrades, seg[k + 1], seg[k + 2]), seg[k + 1], seg[k + 2]), St(within(roomTrades, seg[k + 1], seg[k + 2]), seg[k + 1], seg[k + 2])) }
    log("walk-forward feito")

    // ---- inside the candle: real 1-second data, where it exists ----
    class Intra(val days: Double, val from: Long, val to: Long, val closedOnly: List<DoubleArray>, val intrabar: List<DoubleArray>)
    val intra: Intra? = if (secFile == null || !secFile.exists()) null else run {
        class Sec(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Double, val tb: Double)
        val byMin = java.util.TreeMap<Long, ArrayList<Sec>>()
        secFile.bufferedReader().lineSequence().drop(1).forEach { line -> val p = line.split(','); val t = p[0].toLong(); byMin.getOrPut(t / 60_000 * 60_000) { ArrayList() } += Sec(t, p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[7].toDouble()) }
        val mins = byMin.keys.filter { val j = idx(it); j >= w && j < n - 1 && frames[j] != null && byMin[it]!!.size >= 50 }; val steps = intArrayOf(10, 20, 30, 40, 50)
        class Snap(val f: TonyFrame, val hi: Double, val lo: Double, val now: Long)
        val snaps = arrayOfNulls<Snap>(mins.size * 6)
        IntStream.range(0, mins.size * 6).parallel().forEach { q -> val m = mins[q / 6]; val s = q % 6; val j = idx(m); val secs = byMin.getValue(m); val from = m + (if (s == 0) 0 else steps[s - 1]) * 1000L
            if (s == 5) { val since = secs.filter { it.t >= from }; snaps[q] = Snap(frames[j]!!, since.maxOfOrNull { it.h } ?: c[j], since.minOfOrNull { it.l } ?: c[j], m + 60_000); return@forEach }
            val part = secs.filter { it.t < m + steps[s] * 1000L }; if (part.isEmpty()) return@forEach; val since = part.filter { it.t >= from }
            val forming = Candle(m, part.first().o, part.maxOf { it.h }, part.minOf { it.l }, part.last().c, part.sumOf { it.v }, Double.NaN, part.sumOf { it.tb }, candles[j - 1].perpClose)
            val win = ArrayList<Candle>(w); win.addAll(candles.subList(j - w + 1, j)); win += forming
            val sv = SuperRooms.evaluate(win, m, closed = false) ?: return@forEach
            // the Oráculo's side is the one of the last closed candle: its specialists are not recomputed inside the candle here
            val f = TonyFrame.build(win, false, TonySources(TonySources.families(sv), true, sv.base.dir, sv.dir, oracleDir[j - 1].toInt()), sv.base, vw[j - 1]) ?: return@forEach
            snaps[q] = Snap(f, since.maxOfOrNull { it.h } ?: f.price, since.minOfOrNull { it.l } ?: f.price, m + steps[s] * 1000L) }
        fun go(cfg: TonyConfig): List<DoubleArray> { val tony = TraderTony(inst, cfg.profile, model, cfg.copy(moduleBudgetMicros = 0)); val res = ArrayList<DoubleArray>()
            for (sn in snaps) { sn ?: continue; val v = tony.advance(sn.f, sn.now, cost = cost, hi = sn.hi, lo = sn.lo, peeked = true); val t = v.closed
                if (t != null && t.known) res += doubleArrayOf(t.net, ((t.entryTime % 60_000) / 1000).toDouble(), (t.exitTime - t.entryTime) / 60_000.0) }
            return res }
        val ag = main.cfg.getValue(TonyProfile.AGRESSIVO)
        Intra(mins.size / 1440.0, mins.first(), mins.last(), go(ag.copy(intrabarEntries = false)), go(ag.copy(intrabarEntries = true, allowEarly = true, playbooks = ag.playbooks + TonyPlaybook.ACELERACAO))) }
    log("intravela ${if (intra == null) "sem dados" else "medida"}")

    // ---- speed: consecutive closed candles of the test period, one at a time ----
    val benchN = 20_000; val warm = 3000
    fun pct99(ns: LongArray): Pair<Double, Double> { ns.sort(); return ns.average() / 1000 to ns[(ns.size * 0.99).toInt()] / 1000.0 }
    val bRooms = LongArray(benchN); val bFrame = LongArray(benchN); val bCore = LongArray(benchN); val bPeek = LongArray(benchN); var sink = 0
    run { val tony = TraderTony(inst, TonyProfile.AGRESSIVO, model, main.cfg.getValue(TonyProfile.AGRESSIVO)); val tonyP = TraderTony(inst, TonyProfile.AGRESSIVO, model, main.cfg.getValue(TonyProfile.AGRESSIVO))
        for (j in 0 until warm + benchN) { val i = split + 2000 + j; val win = candles.subList(i - w + 1, i + 1)
            val t0 = System.nanoTime(); val sv = SuperRooms.evaluate(win, times[i]) ?: continue
            val t1 = System.nanoTime(); val f = TonyFrame.build(win, true, TonySources(TonySources.families(sv), true, sv.base.dir, sv.dir, oracleDir[i].toInt()), sv.base, vw[i])
            val t2 = System.nanoTime(); val v = tony.advance(f, times[i] + 60_000, cost = cost); val t3 = System.nanoTime()
            val fp = TonyFrame.build(win, false, f!!.src, sv.base, vw[i]); val vp = tonyP.advance(fp, times[i] + 30_000, cost = cost, hi = c[i], lo = c[i], peeked = true); val t4 = System.nanoTime()
            sink += v.messages.size + vp.messages.size; if (j >= warm) { bRooms[j - warm] = t1 - t0; bFrame[j - warm] = t2 - t1; bCore[j - warm] = t3 - t2; bPeek[j - warm] = t4 - t3 } } }
    if (sink == Int.MIN_VALUE) println(sink)
    val sRooms = pct99(bRooms); val sFrame = pct99(bFrame); val sCore = pct99(bCore); val sPeek = pct99(bPeek); log("velocidade medida")

    // ================= the verdicts, by rules fixed before the numbers =================
    val tM = tst.getValue("Tony Moderado"); val tA = tst.getValue("Tony Agressivo"); val tB = tst.getValue("Tony básico")
    fun pays(s: St) = s.cnt > 0 && s.exp(0) > 2 * boot.seExp(s, 0) && s.exp(1) > 0
    fun beats(s: St, ref: St) = (0..1).all { k -> val se = boot.seDiffDay(s, ref, k); s.netDay(k) - ref.netDay(k) > 2 * se }
    val paysM = pays(tM); val paysA = pays(tA); val paysCost = paysM || paysA
    val intrabarValidated = false

    // ================= report =================
    val cfgM = main.cfg.getValue(TonyProfile.MODERADO); val cfgA = main.cfg.getValue(TonyProfile.AGRESSIVO)
    out("# Trader Tony — laboratório e relatório técnico")
    out(); out("Este arquivo é escrito inteiro pelo laboratório (`Backtest tony`): nenhum número aqui foi digitado à mão. Dados reais Binance BTCUSDT M1, ${day(w)} a ${day(n - 1)} ($n candles). Custo de US\$ ${fm(cost)} por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em candles fechados: Tony recomenda e acompanha preços, nunca envia ordem, e nenhuma ordem real foi enviada.")
    out(); out("**Período de escolha** (tudo que é ajustado sai daqui): ${day(w)} a ${day(split - 1)}. **Período de teste** (medido uma vez por perfil com o que foi escolhido antes): ${day(split)} a ${day(n - 1)}, ${oT.nDays} dias. **Este período de teste já foi usado pelos laboratórios anteriores** (salas, Super Salas, mentes; o do sinal do Oráculo usou o segundo semestre de 2026, que está dentro dele): o desenho de Tony foi feito por quem já conhecia aqueles resultados, então ele não é um período virgem.")
    out(); out("**XAUUSD: não medido.** Não há histórico de XAUUSD aqui. Para o ouro o motor roda com o modelo neutro: pesos iguais, alvos pelos níveis reais seguintes e todas as frequências como \"${TonyTarget.UNAVAILABLE}\". Nenhum número deste relatório vale para ele.")
    out(); out("Nada aqui é promessa de acerto ou de lucro.")

    out(); out("## 1. Veredito")
    out(); out("| | Tony Moderado | Tony Agressivo |"); out("|---|---|---|")
    out("| Líquido por operação no teste (± EP) | ${fm(tM.exp())} ± ${fm(boot.seExp(tM))} | ${fm(tA.exp())} ± ${fm(boot.seExp(tA))} |")
    out("| Com o stop pago no fechamento do candle que tocou | ${fm(tM.exp(1))} | ${fm(tA.exp(1))} |")
    out("| Paga o custo (regra da seção 3) | **${if (paysM) "sim" else "não"}** | **${if (paysA) "sim" else "não"}** |")
    out("| Melhor que o Oráculo Agressivo por dia, nos dois preenchimentos, por mais de 2 EP | ${if (beats(tM, oT)) "sim" else "não"} | ${if (beats(tA, oT)) "sim" else "não"} |")
    out("| Melhor que a mesa das salas por dia, nos dois preenchimentos, por mais de 2 EP | ${if (beats(tM, rT)) "sim" else "não"} | ${if (beats(tA, rT)) "sim" else "não"} |")
    out(); out(if (paysCost) "Pelo menos um perfil ficou acima de zero depois do custo no teste pela regra. Leia com o erro-padrão e com a seção do stop no fechamento: é uma medição do passado, não uma garantia."
        else "**Tony não paga o custo.** Nenhum dos dois perfis termina acima de zero depois do custo no teste pela regra da seção 3; `TonyStats.paysCost = false` e o aplicativo deve mostrar esse aviso ao lado dele. Onde Tony aparece \"melhor\" que as referências por dia, a leitura correta é que ele perde menos, em boa parte porque opera menos; não que ganha. Não há evidência mensurável de que Tony seja mais assertivo: não se pode afirmar isso.")

    out(); out("## 2. Arquitetura")
    out(); out("Tony é um motor de regras determinístico: não há modelo de linguagem, rede aprendida nem sorteio. A cada tick um **quadro** (`TonyFrame`) é calculado UMA vez a partir dos candles reais e lido por todos os módulos; os outros motores do aplicativo entram como **entradas** (`TonyInputs`), nunca recalculados aqui.")
    out(); out("| # | Módulo | Onde | Entrada | Saída mensurável |"); out("|---|---|---|---|---|")
    for (r in listOf(
        "1 | Market Intelligence | `TonyFrame.build` (mercado, estrutura) | candles M1 | ATR, razão de volatilidade, eficiência, inclinações, EMAs, pivôs confirmados, estrutura, extremos de 20, níveis reais (extremos, números redondos, pivôs, VWAP da sessão), corpo e pavios",
        "2 | Market Regime Detector | `TonyFrame.build` (regime) | o quadro | um de nove regimes e o lado dele; ocupação na seção 9",
        "3 | Price Action Intelligence | `TonyFrame.build` (estrutura, padrões) | o quadro | rompimento sustentado, falso rompimento, pullback, rejeição",
        "4 | Momentum & Acceleration | `TonyFrame.build` (momentum) | o quadro | velocidade, aceleração, sequência, distância já andada; estados EARLY, STRONG, EXHAUSTION, REVERSAL",
        "5 | Liquidity & Volume Analyzer | `TonyFrame.build` (volume e liquidez) | volume, agressão e perpétuo do candle, quando existem | volume relativo, parcela compradora de 1 e 5 candles, perpétuo contra spot, VWAP; NaN quando o campo não existe (nunca estimado)",
        "6 | Pattern Recognition | `TonyPlaybook` + `TonyFrame.build` (padrões) | o quadro | seis padrões com definição exata; tabela medida de cada um na seção 5",
        "7 | Opportunity Discovery | `TonyBrain.discover` | gatilhos + consenso | ranking com classe (antecipada, confirmada, em observação, descartada) e nota de dez partes",
        "8 | Entry Precision | `TonyBrain.assess` + `TraderTony.decide` | gatilho, quadro, tabelas | região, referência, stop, invalidação, R, atraso, risco de recuo; proibições; classes EARLY / PRECISION / CONFIRMED",
        "9 | Price Target Prediction | `TonyBrain.targets` | tabela do playbook, níveis, momentum | três alvos com preço, distância, R, frequência medida ou \"${TonyTarget.UNAVAILABLE}\", condição e invalidação; precisão na seção 8",
        "10 | Trade Management | `TraderTony.manage` | operação, quadro, consenso | estado da operação, alvo estendido, reduzido ou restaurado, stop protegido",
        "11 | Exit Intelligence | `TraderTony.priceExit` + `manage` | preços e tese | TARGET, PROTECTIVE, MOMENTUM, INVALIDATION, TIME e COST EXIT; resultado por saída na seção 9",
        "12 | Multi-Specialist Consensus | `TonyBrain.consensus` | 30 famílias das salas depois dos assistentes + Oráculo | grupos e pesos a favor e contra, discordância do Oráculo e das salas",
        "13 | Risk & Execution Quality | `TraderTony.riskBlock`, `TonyGuard`, saúde dos dados | sequência de operações, spread, dados | bloqueio com motivo; pausa e restrição medidas na seção 5",
        "14 | Continuous Scalping Engine | `TraderTony.advance` | tudo acima | uma operação por vez, scanner sempre ligado, próxima entrada avaliada no mesmo tick do fechamento")) out("| $r |")
    out(); out("Explicador de decisão: cada entrada grava no diário (`TonyTrade.trace`) a oportunidade, os dados usados, as fontes consultadas, a evidência a favor e contra, o playbook, a entrada, os alvos, as saídas previstas e depois o resultado. Voz (`TonyVoice`): frases fixas escolhidas por regra; a personalidade não entra em nenhum cálculo.")
    out(); out("### Os seis playbooks (definição exata)"); out()
    for (p in TonyPlaybook.entries) out("- **${p.label}** (${p.entry.label}): ${p.rule}.")
    out(); out("### Os nove regimes (em ordem de prioridade)"); out()
    out("INSTÁVEL (${TonyFrame.WHIPS} ou mais corpos de ${TonyFrame.WHIP_BODY} ATR alternando lado em 6 candles, ou ATR ${TonyFrame.ATR_WILD}× a média de 100) → ROMPIMENTO (fechamento além do extremo de 20 candles nos últimos 3, ainda sustentado, saindo de faixa de até ${TonyFrame.TIGHT_RANGE} ATR) → REVERSÃO (momentum invertido contra inclinação de 30 candles, ou fechamento além do último pivô contra ela) → EXPANSÃO (ATR ≥ ${TonyFrame.ATR_EXPAND}× a média) → COMPRESSÃO (ATR ≤ ${TonyFrame.ATR_COMPRESS}× a média e faixa de 12 candles ≤ ${TonyFrame.NARROW12} ATR) → TENDÊNCIA DE ALTA / DE BAIXA (eficiência de 30 candles ≥ ${TonyFrame.TREND_ER}, inclinação ≥ ${TonyFrame.TREND_SLOPE} ATR por candle, preço do lado da EMA 50) → CONSOLIDAÇÃO (sem tendência, mas a EMA 50 andou ${TonyFrame.DRIFT} ATR em 10 candles) → LATERAL. Constantes fixadas sem busca.")

    out(); out("## 3. Regras de decisão (escritas antes dos números)"); out()
    out("1. **Tudo é escolhido no período de escolha.** Pesos do consenso, tabelas de excursão, playbooks habilitados, nota mínima, vantagem mínima, horizonte da saída por tempo, quatro chaves de saída e as duas guardas adaptativas.")
    out("2. **Playbook habilitado** para um perfil: sozinho, com os parâmetros de desenho do perfil, teve resultado médio ANTES do custo acima de zero em pelo menos $minPlay operações na escolha. Se nenhum passar, fica só o de maior bruto entre os que têm $minPlay operações (ou, se nenhum tiver, o que mais operou), para o operador existir; a tabela da seção 5 mostra quando isso aconteceu.")
    out("3. **Grade** nota mínima × vantagem mínima × horizonte (27 combinações por perfil): vence o maior líquido por operação entre as que fazem pelo menos ${fm(minPerDay.getValue(TonyProfile.MODERADO), 0)} operações por dia (Moderado) ou ${fm(minPerDay.getValue(TonyProfile.AGRESSIVO), 0)} (Agressivo). Se nenhuma atinge a frequência, a que mais opera.")
    out("4. **Chaves** (stop protegido depois do alvo 1, saída por custo de espera, confirmação de 1 candle, candles de enfraquecimento): cada uma é invertida sozinha e fica só se melhorar o líquido por operação sem cair abaixo da frequência mínima.")
    out("5. **Guardas adaptativas**: pausa depois de perda no mesmo lado e restrição depois de 3 perdas seguidas só são ligadas se, na escolha, essas entradas forem piores que as outras por mais de 2 erros-padrão. Caso contrário não há pausa: nenhuma espera artificial entre operações.")
    out("6. **Teste medido uma vez por perfil.** Entrada na ABERTURA do candle seguinte ao da leitura (alvo e stop ficam onde foram anunciados). Três preenchimentos: stop e alvo no preço exato; stop pago no fechamento do candle que tocou; stop E alvo pagos nesse fechamento. O stop é conferido antes do alvo no mesmo candle.")
    out("7. **Paga o custo** = líquido por operação no teste acima de zero por mais de 2 erros-padrão (bootstrap em blocos de dia UTC, 1000 reamostragens) no preço exato E acima de zero com o stop no fechamento. Fora disso `paysCost = false`.")
    out("8. **Melhor que uma referência** = líquido por dia maior por mais de 2 erros-padrão da diferença pareada por dia, nos dois primeiros preenchimentos. Tony não substitui nada: é um operador a mais, e nenhuma estratégia existente muda por causa deste relatório.")
    out("9. **Entrada dentro do candle** só é ligada com validação em pelo menos 30 dias de dados de 1 segundo, melhorando o líquido por operação por mais de 2 erros-padrão. Há 5 dias: fica desligada, e o que foi medido neles está na seção 11.")
    out(); out("**O que foi visto antes desta medição.** Durante o desenvolvimento o laboratório foi rodado uma vez, para conferir que funcionava, sobre os últimos 90 dias do arquivo, que ficam DENTRO do período de teste. Depois disso duas coisas mudaram: os valores da grade de nota mínima (eram 0,55–0,65 e 0,45–0,55; não mudavam nenhum resultado) e a regra de reserva do item 2 (escolhia um playbook sem nenhuma operação). Depois da primeira execução completa só mudou uma regra de fala (quando dizer que a entrada passou), que não entra em nenhuma decisão: os números ficaram idênticos. Nenhuma regra de decisão foi mudada depois de ver o resultado do teste completo.")
    out(); out("Alternativas de parâmetro experimentadas na escolha: **${main.tried}** (por perfil: playbooks sozinhos, 27 da grade, 4 chaves, 2 guardas). Pesos e tabelas saem de fórmula fechada. Constantes de desenho fixadas sem busca: limiares do quadro, do regime e dos padrões, limites de stop, R mínimo, parcela de atraso, partes da nota (média simples).")

    out(); out("## 4. O que NÃO foi medido"); out()
    out("- **XAUUSD**: nada.")
    out("- **Mentes dos traders e fontes extras** (`TonyInputs.minds`, `TonyInputs.evidence`: máquinas das salas, intérpretes do Oráculo): Tony recebe, lista no explicador e respeita vetos, mas o peso delas no consenso é 0 (`mindsWeight`, `evidenceWeight`), porque não foram medidas aqui. Ligar esse peso sem medir seria inventar.")
    out("- **Candle em formação** no histórico longo: só os 5 dias da seção 11.")
    out("- **Atraso da entrada manual** além da abertura do candle seguinte; spread e escorregamento variáveis (o custo é fixo; a linha \"custo + US\$ 2\" é um cenário); livro de ofertas, open interest e liquidações (sem histórico de 1 minuto).")
    out("- **Ordem dentro do candle**: quando o mesmo candle toca o alvo 1 e depois recua até o stop recém-protegido, ou toca o alvo 2 estendido e o alvo 3, a ordem é desconhecida; o motor decide no tick seguinte. Stop inicial e alvo no mesmo candle contam como stop.")
    out("- **Retomada depois de fechar o aplicativo**: testada por testes unitários, não por histórico. As saídas por tese não são refeitas para os candles perdidos; só stop, alvo e tempo.")
    out("- **O aparelho**: os tempos da seção 12 são da JVM do laboratório.")

    out(); out("## 5. O que foi ajustado no período de escolha")
    out(); out("### Pesos do consenso por regime"); out()
    out("Para cada grupo (30 estilos das salas depois dos assistentes, e o Oráculo como UM grupo) e cada regime: movimento médio em ATR nos $weightBars candles depois de o grupo TOMAR um lado, limitado a ±${fm(cap, 0)} ATR. Peso = 1 + média / ${fm(weightRef)} ATR, limitado a 0..2; 1 com menos de ${TonyModel.MIN_CELL} casos. Estilos medidos como quase-cópias de outro pelo laboratório das Super Salas ainda são multiplicados pela parcela `SuperRoomStats.corr`. Peso 0 = naquele regime o lado do grupo não valeu nada (ou valeu ao contrário) e ele não é contado."); out()
    out("| Grupo | " + TonyRegime.entries.joinToString(" | ") { it.label.lowercase() } + " |"); out("|---|" + TonyRegime.entries.joinToString("") { "---|" })
    for (k in 0 until TonyBrain.CLUSTERS) out("| ${if (k < 30) Rooms.names[k / 10] + " · " + Rooms.traders[k * 5].style else "Oráculo (consenso ponderado)"} | " + (0 until nr).joinToString(" | ") { r -> "${fm(model.clusterW[k * nr + r])} (${sg(wMean[k * nr + r], 3)}; ${wN[k * nr + r]})" } + " |")
    out(); out("Cada célula: peso (média em ATR; casos).")
    out(); out("### Tabelas de excursão por playbook (a base dos três alvos)"); out()
    out("Todos os gatilhos de cada playbook na escolha, aceitos ou não: entrada no fechamento do gatilho, stop das regras de entrada, ${TonyModel.STUDY_BARS} candles. \"Chegou a k R\" = parcela que andou k vezes a distância do stop a favor ANTES de tocar o stop. Os alvos saem daqui: alvo próximo onde a parcela cai a ${pc(TonyBrain.TARGET_SHARES[0], 0)}, principal a ${pc(TonyBrain.TARGET_SHARES[1], 0)}, estendido a ${pc(TonyBrain.TARGET_SHARES[2], 0)} (só com momentum forte e sem nível no caminho); um nível real entre metade do caminho e o alvo puxa o alvo para antes dele. Com menos de ${TonyModel.MIN_CELL} casos não há tabela nem frequência."); out()
    out("| Playbook | Volatilidade | Casos | Chegou a 0,5 R | 1 R | 1,5 R | 2 R | 3 R | 4 R | Alvo próximo (R) | Principal (R) | Estendido (R) | Candles até 1 R / 2 R (mediana) |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for (p in TonyPlaybook.entries) for (v in 0..3) { val ce = model.cells["${p.name}/$v"] ?: continue
        out("| ${p.label} | ${if (v == 3) "todas" else listOf("baixa", "média", "alta")[v]} | ${ce.n} | ${pc(ce.reachAt(0.5))} | ${pc(ce.reachAt(1.0))} | ${pc(ce.reachAt(1.5))} | ${pc(ce.reachAt(2.0))} | ${pc(ce.reachAt(3.0))} | ${pc(ce.reachAt(4.0))} | ${fm(ce.rAt(0.5))} | ${fm(ce.rAt(0.33))} | ${fm(ce.rAt(0.2))} | ${fm(ce.bars1, 0)} / ${fm(ce.bars2, 0)} |") }
    out(); out("Num passeio sem vantagem a parcela que chega a k R antes de −1 R é 1 / (1 + k): 50% a 1 R, 33% a 2 R, 20% a 4 R. Compare com as colunas acima: onde os números são esses, o playbook não muda a chance de o preço andar a favor.")
    for (pf in profs) { val nt = main.notes.getValue(pf); val cf = main.cfg.getValue(pf)
        out(); out("### Perfil ${pf.label}"); out(); out("Playbooks sozinhos, parâmetros de desenho:"); out(); out(nt[0]); out(); out("Grade:"); out(); out(nt[1]); out(); out("Chaves:"); out(); out(nt[2]); out(); out("Guardas adaptativas:"); out(); out(nt[3])
        out(); out("**Configuração resultante (${pf.label}):** playbooks ${cf.playbooks.joinToString(", ") { it.label }}; nota mínima ${fm(cf.minScore)}; vantagem mínima ${fm(cf.minLead, 1)} grupos; contradição máxima ${pc(cf.maxContra, 0)}; R mínimo ${fm(cf.minR1, 1)} no alvo próximo e ${fm(cf.minR2, 1)} no principal; alvo próximo de pelo menos ${fm(cf.costMult, 0)} × custo; atraso máximo ${pc(cf.lateShare, 0)} do caminho; stop entre ${fm(cf.minStopAtr, 1)} e ${fm(cf.maxStopAtr, 1)} ATR; horizonte ${cf.horizon} candles; stop protegido depois do alvo 1: ${if (cf.protectAtT1) "sim" else "não"}; saída por custo de espera: ${if (cf.costExit) "sim" else "não"}; confirmação: ${cf.confirmBars} candle(s); enfraquecimento para sair: ${cf.exitConfirmBars} candle(s); pausa depois de perda: ${cf.cooldownBars}; limite de perdas seguidas: ${cf.lossStreakLimit}; entrada antecipada: ${if (cf.allowEarly && TonyPlaybook.ACELERACAO in cf.playbooks) "sim" else "não"}; entrada dentro do candle: não (não validada); opera em regime instável: ${if (cf.allowUnstable) "sim, com nota +0,10" else "não"}.") }

    out(); out("## 6. Resultado no período de teste"); out()
    out("US\$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC. Entrada na abertura do candle seguinte para TODAS as linhas, inclusive as referências (por isso os números do Oráculo e das salas diferem um pouco dos relatórios deles, que entram no fechamento da leitura).")
    fun table(k: Int, period: Int) { val m = if (period == 1) tst else sel; val oo = if (period == 1) oT else oS; val rr = if (period == 1) rT else rS
        out(); out("| Operador | Operações | Por dia | Líquido/op" + (if (period == 1) " (± EP)" else "") + " | Bruto/op | Acerto após custo | Profit factor | Drawdown máx. | Duração média (min) | Líquido/dia" + (if (period == 1) " | Δ líquido/dia contra o Oráculo (± EP) | Δ líquido/dia contra as salas (± EP) |" else " |")); out("|---|---|---|---|---|---|---|---|---|---|" + (if (period == 1) "---|---|" else ""))
        fun row(name: String, s: St) = "| $name | ${s.cnt} | ${fm(s.perDay, 1)} | ${fm(s.exp(k))}" + (if (period == 1) " ± ${fm(boot.seExp(s, k))}" else "") + " | ${sg(s.gross(k))} | ${pc(s.hit(k))} | ${fm(s.pf(k))} | ${fm(s.maxDd(k), 0)} | ${fm(s.meanBars, 1)} | ${fm(s.netDay(k), 0)} |" +
            (if (period == 1) (if (s === oo) " — |" else " ${sg(s.netDay(k) - oo.netDay(k), 0)} ± ${fm(boot.seDiffDay(s, oo, k), 0)} |") + (if (s === rr) " — |" else " ${sg(s.netDay(k) - rr.netDay(k), 0)} ± ${fm(boot.seDiffDay(s, rr, k), 0)} |") else "")
        for (nm in names.take(3)) out(row("**$nm**", m.getValue(nm))); out(row("Oráculo (nível Agressivo)", oo)); out(row("Mesa das salas (`RoomsDesk`)", rr)) }
    out(); out("### 6.1 Stop e alvo no preço exato"); table(0, 1)
    out(); out("### 6.2 Stop pago no fechamento do candle que tocou"); table(1, 1)
    out(); out("### 6.3 Stop E alvo pagos no fechamento do candle que tocou"); table(2, 1)
    out(); out("Diferença pareada por OPERAÇÃO (líquido/op de Tony menos o da referência, ± EP), nos três preenchimentos:"); out()
    out("| Perfil | Contra | Preço exato | Stop no fechamento | Stop e alvo no fechamento |"); out("|---|---|---|---|---|")
    for ((nm, s) in listOf("Moderado" to tM, "Agressivo" to tA)) for ((rn, rf) in listOf("Oráculo" to oT, "salas" to rT, "Tony básico" to tB)) out("| $nm | $rn | " + (0..2).joinToString(" | ") { k -> "${sg(s.exp(k) - rf.exp(k))} ± ${fm(boot.seDiffExp(s, rf, k))}" } + " |")
    out(); out("Cenário de custo maior (custo + US\$ 2 por operação, preço exato): Moderado ${fm(tM.exp() - 2)} por operação, Agressivo ${fm(tA.exp() - 2)}, básico ${fm(tB.exp() - 2)}.")
    out(); out("O líquido por dia mistura quanto se perde por operação com quantas operações se faz: quem opera menos perde menos por dia sem acertar mais. Por isso as duas diferenças aparecem, por dia e por operação.")
    out(); out("### 6.4 Os mesmos operadores no período de ESCOLHA (para ver o quanto do resultado é ajuste)"); table(0, 0)

    out(); out("## 7. Contribuição de cada módulo (contra o Tony básico)"); out()
    out("Tony básico = entrada só quando a convergência aparece para um lado, alvo fixo de 2 ATR, stop de 1 ATR, 30 candles; sem playbooks, sem precisão de entrada, sem gestão. Cada linha desliga UM módulo do perfil. Preço exato; teste e escolha lado a lado. Estas linhas são descritivas: nada foi escolhido por elas."); out()
    out("| Variante | Teste: operações/dia | Teste: líquido/op (± EP) | Teste: bruto/op | Teste: stop no fechamento | Teste: Δ contra o básico (± EP) | Escolha: líquido/op | Escolha: operações/dia |"); out("|---|---|---|---|---|---|---|---|")
    for (nm in names) { val s = tst.getValue(nm); val e = sel.getValue(nm); out("| $nm | ${fm(s.perDay, 1)} | ${fm(s.exp())} ± ${fm(boot.seExp(s))} | ${sg(s.gross())} | ${fm(s.exp(1))} | ${if (s === tB) "—" else "${sg(s.exp() - tB.exp())} ± ${fm(boot.seDiffExp(s, tB))}"} | ${fm(e.exp())} | ${fm(e.perDay, 1)} |") }

    out(); out("## 8. Precisão dos alvos"); out()
    out("Para cada operação do teste: o preço chegou ao alvo antes do stop inicial, em até ${TonyModel.STUDY_BARS} candles, independentemente de como a operação foi gerida? \"Tabela dizia\" é a média da frequência medida na escolha que cada alvo carregava. Se as duas colunas são parecidas, a frequência mostrada ao usuário é honesta; isso não quer dizer que o alvo paga o custo."); out()
    out("| Perfil | Alvo | Operações com esse alvo | Tabela dizia | Aconteceu no teste | Diferença |"); out("|---|---|---|---|---|---|")
    val accuracy = HashMap<String, DoubleArray>()
    for ((nm, k) in listOf("Tony Moderado" to 0, "Tony Agressivo" to 1)) { val tr = testRuns[k].tr; val a6 = DoubleArray(6) { Double.NaN }
        for (q in 0..2) { val has = tr.filter { it.had[q] && !it.said[q].isNaN() }; if (has.isEmpty()) continue; val saidAvg = has.sumOf { it.said[q] } / has.size; val got = has.count { it.got[q] }.toDouble() / has.size; a6[q * 2] = saidAvg; a6[q * 2 + 1] = got
            out("| ${nm.removePrefix("Tony ")} | ${TonyTarget.NAMES[q].lowercase()} | ${has.size} | ${pc(saidAvg)} | ${pc(got)} | ${sg((got - saidAvg) * 100, 1)} p.p. |") }
        accuracy[nm] = a6 }

    out(); out("## 9. Qualidade da entrada, saídas e regimes (teste, preço exato)")
    for ((nm, k) in listOf("Tony Moderado" to 0, "Tony Agressivo" to 1)) { val run = testRuns[k]; val tr = run.tr
        out(); out("### $nm"); out()
        out("Oportunidades analisadas: ${run.analysed}; viraram entrada válida ${run.eligible} (${pc(run.eligible.toDouble() / max(1, run.analysed))}), ficaram em observação ${run.watched}, descartadas ${run.discarded}; **descartadas por atraso (o ponto já tinha passado): ${run.late} (${pc(run.late.toDouble() / max(1, run.analysed))})**. Entradas emitidas: ${tr.size}.")
        if (tr.isEmpty()) continue
        out("Oportunidades falsas (operações que tocaram o stop inicial sem antes chegar ao alvo próximo): ${pc(tr.count { !it.got[0] && it.t.kind == TonyExit.PROTECTIVE }.toDouble() / tr.size)}. Distância média andada a favor: ${fm(tr.sumOf { it.t.mfe / it.t.atr } / tr.size)} ATR (US\$ ${fm(tr.sumOf { it.t.mfe } / tr.size, 1)}); contra: ${fm(tr.sumOf { it.t.mae / it.t.atr } / tr.size)} ATR (US\$ ${fm(tr.sumOf { it.t.mae } / tr.size, 1)}). Stop médio: US\$ ${fm(tr.sumOf { abs(it.t.entry - it.t.stop0) } / tr.size, 1)}; alvo principal médio: US\$ ${fm(tr.sumOf { abs((if (it.t.t2.isNaN()) it.t.t1 else it.t.t2) - it.t.entry) } / tr.size, 1)}.")
        fun group(title: String, key: (TonyLabOp) -> String) { out(); out("| $title | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |"); out("|---|---|---|---|---|---|---|")
            for ((g, lst) in tr.groupBy(key).entries.sortedByDescending { it.value.size }) { val s = St(lst, split, n); out("| $g | ${s.cnt} | ${fm(s.exp())} | ${sg(s.gross())} | ${pc(s.hit())} | ${fm(s.exp(1))} | ${fm(s.meanBars, 1)} |") } }
        group("Playbook") { it.t.play.label }; group("Classe de entrada") { it.t.entryClass.label }; group("Saída") { it.t.kind.label + " — " + it.t.kind.text }; group("Regime na entrada") { it.t.regime.label } }
    val occ = IntArray(nr); val mom = IntArray(TonyMomentum.entries.size); var seen = 0; var trig = 0
    for (i in split until n) { val f = frames[i] ?: continue; seen++; occ[f.regime.ordinal]++; mom[f.momentum.ordinal]++; trig += f.triggers.size }
    out(); out("Ocupação dos regimes no teste ($seen candles): " + TonyRegime.entries.joinToString("; ") { "${it.label.lowercase()} ${pc(occ[it.ordinal].toDouble() / seen)}" } + ". Estados de momentum: " + TonyMomentum.entries.joinToString("; ") { "${it.label} ${pc(mom[it.ordinal].toDouble() / seen)}" } + ". Gatilhos de playbook vistos: $trig (${fm(trig * 1440.0 / seen, 0)} por dia).")

    out(); out("## 10. Walk-forward"); out()
    out("O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha TUDO (pesos, tabelas, playbooks, grade, chaves, guardas) é ajustado no trecho k e medido no trecho k+1. Preço exato, entrada na abertura do candle seguinte."); out()
    out("| Ajuste | Medição | Moderado: op/dia | Moderado: líquido/op | Moderado: bruto/op | Agressivo: op/dia | Agressivo: líquido/op | Agressivo: bruto/op | Oráculo: líquido/op | Salas: líquido/op |"); out("|---|---|---|---|---|---|---|---|---|---|")
    for (fo in folds) { val m = fo.st.getValue(TonyProfile.MODERADO); val a = fo.st.getValue(TonyProfile.AGRESSIVO)
        out("| ${day(fo.a)} a ${day(fo.b - 1)} | ${day(fo.b)} a ${day(fo.e - 1)} | ${fm(m.perDay, 1)} | ${fm(m.exp())} | ${sg(m.gross())} | ${fm(a.perDay, 1)} | ${fm(a.exp())} | ${sg(a.gross())} | ${fm(fo.oracle.exp())} | ${fm(fo.rooms.exp())} |") }
    val wfPos = profs.associateWith { pf -> folds.count { it.st.getValue(pf).exp() > 0 } }
    out(); out("Trechos com líquido por operação acima de zero: Moderado ${wfPos.getValue(TonyProfile.MODERADO)} de ${folds.size}, Agressivo ${wfPos.getValue(TonyProfile.AGRESSIVO)} de ${folds.size}. Erro-padrão por trecho não calculado: a tabela mostra estabilidade, não significância.")

    out(); out("## 11. Entrada dentro do candle (perfil Agressivo)"); out()
    if (intra == null) out("**Não medido**: o arquivo de candles de 1 segundo não foi informado. O caminho `peek` do motor existe (saídas por toque de stop e alvo para os dois perfis; entrada antecipada dentro do candle só com `intrabarEntries`), e fica desligado para entradas.")
    else { fun line(nm: String, x: List<DoubleArray>): String { val m = x.size; if (m == 0) return "| $nm | 0 | – | – | – | – | – |"
            return "| $nm | $m | ${fm(m / intra.days, 1)} | ${fm(x.sumOf { it[0] } / m)} | ${sg(x.sumOf { it[0] } / m + cost)} | ${pc(x.count { it[0] > 0 }.toDouble() / m)} | ${pc(x.count { it[1] > 0.5 }.toDouble() / m)} |" }
        out("Candles reais de 1 segundo, ${java.time.Instant.ofEpochMilli(intra.from).toString().take(16)} a ${java.time.Instant.ofEpochMilli(intra.to).toString().take(16)} UTC (${fm(intra.days, 1)} dias, dentro do período de teste). A cada 10 segundos o candle em formação é remontado, as Super Salas e o quadro de Tony são recalculados sobre ele e `advance` roda como o `peek` do aplicativo; no segundo 60 roda o candle fechado. Nas duas linhas as saídas por stop e alvo são conferidas a cada 10 segundos; a segunda linha também permite a entrada antecipada (Aceleração inicial) dentro do candle, depois de o gatilho se manter por ${cfgA.holdSeconds} segundos. Entrada pelo preço da leitura (sem atraso)."); out()
        out("| Variante | Operações | Por dia | Líquido/op | Bruto/op | Acerto após custo | Entradas antes do fechamento |"); out("|---|---|---|---|---|---|---|")
        out(line("Agressivo, entradas só no fechamento", intra.closedOnly)); out(line("Agressivo, com entrada antecipada dentro do candle", intra.intrabar))
        if (intra.intrabar.none { it[1] > 0.5 }) { out(); out("**Nenhuma entrada aconteceu antes do fechamento do candle nesses dias**: o gatilho de entrada antecipada não se manteve por ${cfgA.holdSeconds} segundos nenhuma vez. A diferença entre as duas linhas vem só de o playbook Aceleração inicial estar habilitado na segunda (no fechamento do candle). A entrada dentro do candle, portanto, não foi exercitada por dados reais nem tem teste unitário próprio; só as saídas por toque dentro do candle têm.") }
        out(); out("O que isto mede: o caminho intravela funcionando sobre dados reais, em 5 dias. O que NÃO mede: significância (5 dias não sustentam um erro-padrão por blocos de dia), o lado do Oráculo dentro do candle (usado o do último candle fechado), leituras mais frequentes que 10 s, e o histórico longo. Pela regra 9 a entrada dentro do candle **não está validada**: `TonyStats.intrabarValidated = false`, `intrabarEntries = false` nos dois perfis. As saídas por toque dentro do candle valem para os dois perfis.") }

    out(); out("## 12. Velocidade"); out()
    out("$benchN candles consecutivos do teste, um por vez, depois de $warm de aquecimento, na JVM do laboratório (${Runtime.getRuntime().availableProcessors()} núcleos, dividida com outros processos); no celular não foi medido. O motor carrega os mesmos tempos por estágio em `TonyView.timing` (recebido, quadro, módulos, total), para o aplicativo mostrar a latência real."); out()
    out("| Estágio | Média (µs) | p99 (µs) |"); out("|---|---|---|")
    out("| Entrada, não é de Tony: Super Salas (`SuperRooms.evaluate`) | ${fm(sRooms.first, 0)} | ${fm(sRooms.second, 0)} |"); out("| Quadro: fontes + `TonyFrame.build` (módulos 1 a 6) | ${fm(sFrame.first, 0)} | ${fm(sFrame.second, 0)} |")
    out("| Núcleo em candle fechado: `advance` (consenso, gestão, saídas, ranking, entrada, voz) | ${fm(sCore.first, 1)} | ${fm(sCore.second, 1)} |"); out("| Candle em formação: quadro + `advance` (`peek`) | ${fm(sPeek.first, 0)} | ${fm(sPeek.second, 0)} |")
    out(); out("Cada módulo roda sob guarda (`TonyGuard`): uma exceção marca o módulo como \"indisponível\" naquele tick e o núcleo decide com o resto; um módulo que estoura o orçamento de ${TonyConfig.base(TonyProfile.MODERADO).moduleBudgetMicros} µs ${TonyGuard.TRIP} vezes seguidas é pulado por ${TonyGuard.SKIP} ticks. No laboratório o orçamento de tempo fica desligado, para o resultado não depender da máquina.")

    out(); out("## 13. Limitações e o que ficou mais fino que a especificação"); out()
    for (s in listOf(
        "A nota de qualidade é a média simples de dez partes mensuráveis; os pesos das partes não foram ajustados e ela não é probabilidade.",
        "\"Probabilidade calibrada\" é sempre a contagem da tabela da seção 5 (todos os gatilhos do playbook na escolha, não só as entradas aceitas), mostrada com o número de casos; a seção 8 confere essa contagem no teste.",
        "Pressão compradora/vendedora: só a agressão (taker) e o perpétuo dos candles. Livro de ofertas e liquidações não entram nas decisões de Tony (não há histórico para medir).",
        "VWAP da sessão: acumulado desde 00:00 UTC com o volume dos candles; ao ligar o aplicativo ele começa dos candles do dia que o aplicativo tiver, então no primeiro dia pode diferir do laboratório. Entra só como nível.",
        "Reconhecimento de padrões: seis padrões de candle e estrutura; não há figuras maiores (ombro-cabeça-ombro, triângulos).",
        "Consenso: o Oráculo entra como UM grupo (o lado do consenso ponderado dele), não especialista por especialista; os 150 traders entram como 30 famílias depois dos assistentes.",
        "Pausa adaptativa: medida com erro-padrão simples (não por blocos de dia) e um único par de limites (3 candles, 3 perdas).",
        "Detecção de mudança de regime: o regime é recalculado a cada candle a partir do zero; não há histerese nem aviso próprio de mudança além do regime novo aparecer.",
        "Saída por tempo: horizonte escolhido na grade da escolha (10, 20 ou 30 candles); Tony básico usa 30 fixos.",
        "Orçamento de tempo por módulo: mede e pula o módulo nos ticks seguintes; não interrompe um módulo no meio (o motor é de uma thread só).",
        "Ablações e quebras por playbook, saída e regime no teste são descritivas e multiplicam olhares sobre o mesmo período: não servem para escolher nada.")) out("- $s")

    out(); out("## 14. Como reproduzir"); out()
    out("```\ngradle :engine:run --offline -q --args=\"tony <BTCUSDT_M1.csv> docs/tony-lab.md engine/src/main/kotlin/btc/engine/TonyStats.kt [segundos.csv ou -] [cache.bin]\"\n```")
    out(); out("O cache (opcional) guarda só a leitura por candle dos especialistas do Oráculo. Sementes fixas: o resultado é o mesmo a cada execução, exceto a seção 12. Tempo desta execução: ${(System.currentTimeMillis() - t00) / 1000} s.")
    File(args[2]).apply { parentFile?.mkdirs() }.writeText(sb.toString())

    // ================= generated file =================
    fun rec(s: St, k: Int, acc: DoubleArray?) = doubleArrayOf(s.cnt.toDouble(), s.perDay, s.exp(), boot.seExp(s), s.gross(), s.hit(), s.pf(), s.maxDd(), s.meanBars, s.netDay(), s.exp(1), s.netDay() - oT.netDay(), boot.seDiffDay(s, oT), s.netDay() - rT.netDay(), boot.seDiffDay(s, rT)) + (acc ?: DoubleArray(6) { Double.NaN })
    fun arr(x: DoubleArray) = "doubleArrayOf(" + x.joinToString(", ") { if (it.isNaN()) "Double.NaN" else String.format(Locale.US, "%.4f", it) } + ")"
    val budget = TonyConfig.base(TonyProfile.MODERADO).moduleBudgetMicros
    val g = StringBuilder("package btc.engine\n\n/**\n * Everything measured about Trader Tony. GENERATED by `Backtest tony` from real BTCUSDT M1 data (${day(w)} to ${day(n - 1)}); do not edit by hand.\n * Everything fitted comes from the selection period (${day(w)} to ${day(split - 1)}); the record is the test period, measured once. XAUUSD was not measured. Report: docs/tony-lab.md.\n */\nobject TonyStats {\n")
    g.append("    const val generated = true\n    const val cost = ${fm(cost)}; const val selFrom = \"${day(w)}\"; const val selTo = \"${day(split - 1)}\"; const val testFrom = \"${day(split)}\"; const val testTo = \"${day(n - 1)}\"\n")
    g.append("    /** Does a profile end above zero after cost on the test period: more than 2 day-block standard errors with exact fills AND above zero with every stop paid at the close of the candle that touched it. False = the app must show the warning beside Tony. */\n")
    g.append("    const val paysCost = $paysCost; const val paysCostModerado = $paysM; const val paysCostAgressivo = $paysA\n")
    g.append("    /** Net per day higher than the reference by more than 2 paired standard errors in both fills. It compares losses when nothing pays the cost. */\n")
    g.append("    const val moderadoBeatsOracle = ${beats(tM, oT)}; const val agressivoBeatsOracle = ${beats(tA, oT)}; const val moderadoBeatsRooms = ${beats(tM, rT)}; const val agressivoBeatsRooms = ${beats(tA, rT)}\n")
    g.append("    /** Entries inside the forming candle: validated only with 30 days of 1-second data; ${if (intra == null) "none was given" else fm(intra.days, 1) + " days were available"}. */\n    const val intrabarValidated = $intrabarValidated\n")
    g.append("    /** Parameter alternatives tried on the selection period. */\n    const val tried = ${main.tried}\n")
    g.append("    /** Lab JVM, microseconds, mean and p99: frame build, core step on a closed candle, frame + core on a forming candle. Not measured on a phone. */\n    val benchMicros = ${arr(doubleArrayOf(sFrame.first, sFrame.second, sCore.first, sCore.second, sPeek.first, sPeek.second))}\n")
    g.append("    /** Cluster × regime weights of the consensus (${TonyBrain.CLUSTERS} × $nr, cluster-major): 30 room styles then the Oráculo. */\n    const val clusterW = \"" + model.clusterW.joinToString(",") { fm(it, 3) } + "\"\n")
    g.append("    /** \"PLAYBOOK/volatility bucket\" (3 = all) -> `cases;share that reached k × 0.25 R before the stop, k = 1..24;median candles to 1 R, to 2 R, quartiles of the excursion in R`. Read with [TonyCell.parse]. */\n    val cells: Map<String, String> = mapOf(\n" +
        model.cells.entries.sortedBy { it.key }.joinToString(",\n") { "        \"${it.key}\" to \"${it.value.save()}\"" } + ")\n")
    g.append("    /** Profile -> its configuration ([TonyConfig.parse]). BASICO is the lab's internal reference, not a profile of the app. */\n    val config: Map<String, String> = mapOf(\n        \"MODERADO\" to \"${cfgM.copy(moduleBudgetMicros = budget).save()}\",\n        \"AGRESSIVO\" to \"${cfgA.copy(moduleBudgetMicros = budget).save()}\",\n        \"BASICO\" to \"${TonyConfig.BASIC.save()}\")\n")
    g.append("    /**\n     * Test period, entry at the next candle's open, USD per 1 BTC: [operations, per day, net per operation, its standard error, gross per operation, share in profit after cost,\n     * profit factor, max drawdown, mean minutes, net per day, net per operation with stops paid at the candle's close, net per day minus the Oráculo's, its standard error,\n     * net per day minus the rooms desk's, its standard error, then for targets 1, 2, 3: frequency the table said, share that happened]. Read with [TonyRecord.of].\n     */\n    val record: Map<String, DoubleArray> = mapOf(\n")
    g.append("        \"MODERADO\" to ${arr(rec(tM, 0, accuracy["Tony Moderado"]))},\n        \"AGRESSIVO\" to ${arr(rec(tA, 1, accuracy["Tony Agressivo"]))},\n        \"BASICO\" to ${arr(rec(tB, 2, null))},\n        \"ORACULO\" to ${arr(rec(oT, 3, null))},\n        \"SALAS\" to ${arr(rec(rT, 4, null))})\n}\n")
    File(args[3]).writeText(g.toString())
    println(sb.substring(sb.indexOf("## 1."), sb.indexOf("## 2.")))
    println(sb.substring(sb.indexOf("## 6."), sb.indexOf("## 7.")))
}
