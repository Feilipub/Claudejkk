package btc.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** A mean (or a share) whose standard error is clustered by day: per-day counts and sums, ratio-estimator linearisation. */
internal class DayAcc(private val nDays: Int) {
    val cnt = DoubleArray(nDays); val sum = DoubleArray(nDays)
    fun add(day: Int, v: Double) { cnt[day]++; sum[day] += v }
    val n get() = cnt.sum()
    val mean get() = n.let { if (it == 0.0) Double.NaN else sum.sum() / it }
    val se: Double get() { val nn = n; if (nn == 0.0 || nDays < 2) return Double.NaN; val m = sum.sum() / nn; var s = 0.0; for (d in 0 until nDays) { val e = sum[d] - m * cnt[d]; s += e * e }; return sqrt(s * nDays / (nDays - 1)) / nn }
}

/** One lab run of the Oráculo over one period: its operations, the candle each one entered at and what the council read at that decision. */
internal class CouncilRun(val tr: List<SigTrade>, val ei: IntArray, val cv: List<CouncilView?>, val nDays: Int, val days: Double, val vetoed: Int)

/**
 * COUNCIL LAB: `oraclecouncil <m1.csv> <report.md> <OracleCouncilStats.kt> [cost] [cache.bin]`. Builds the prophets' tables on the
 * selection period, checks each one on the test period, and measures whether a veto by the council helps the Oráculo (Agressivo
 * level, closed candles, the fills and the guard of the signal lab) under an adoption rule written in the report before the
 * numbers. Writes the report and the generated [OracleCouncilStats]. BTCUSDT only.
 */
fun oracleCouncilLab(args: Array<String>) {
    val t0 = System.currentTimeMillis()
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4; val cache = args.getOrNull(5)?.let { File(it) }
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val trainA = max(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01")
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, n - 1)]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun fm(x: Double, dec: Int = 2) = if (x.isNaN()) "—" else String.format(Locale.US, "%.${dec}f", x)
    fun sg(x: Double, dec: Int = 2) = if (x.isNaN()) "—" else String.format(Locale.US, "%+.${dec}f", x)
    fun pct(x: Double, dec: Int = 1) = if (x.isNaN()) "—" else String.format(Locale.US, "%.${dec}f%%", 100 * x)
    fun yes(b: Boolean) = if (b) "sim" else "não"

    // ---- per-candle pass: what every specialist and the main engine said at each closed candle (the signal lab's pass and cache format) ----
    val spec = Array(Specialists.COUNT) { ByteArray(n) { 2 } }; val core = ByteArray(n); val bucket = ByteArray(n)
    val cached = cache != null && cache.exists() && DataInputStream(cache.inputStream().buffered()).use { s ->
        if (s.readInt() != n || s.readInt() != trainA || s.readLong() != times[n - 1]) false else { for (a in spec) s.readFully(a); s.readFully(core); s.readFully(bucket); true } }
    if (!cached) {
        val p0 = ScalpProfile.entries[0]; val sc0 = ScalpProfiles.config(p0); val ec0 = ScalpProfiles.engine(cfg, ScalpProfiles.defaults(p0))
        IntStream.range(trainA, n).parallel().forEach { i ->
            val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw); val v = ConsensusEngine.view(f, i, cfg, rg)
            bucket[i] = DurationModel.bucket(f, i, cfg).toByte(); core[i] = ScalpEngine.trigger(f, i, v, sw, rg, ec0, sc0).dir.toByte()
            val c = AgentContext(f, i, times[i], v, rg, sw, inst, cfg, null, times[i] / 60_000, cost)
            for (id in 1..Specialists.COUNT) spec[id - 1][i] = Specialists.dirOf(id, c).toByte()
        }
        if (cache != null) DataOutputStream(cache.outputStream().buffered()).use { s -> s.writeInt(n); s.writeInt(trainA); s.writeLong(times[n - 1]); for (a in spec) s.write(a); s.write(core); s.write(bucket) }
    }
    println("oraclecouncil: per-candle pass ${if (cached) "from cache" else "computed"} (${(System.currentTimeMillis() - t0) / 1000}s)")

    val level = OracleLevel.AGRESSIVO; val dayMs = 86_400_000L
    val cons = arrayOfNulls<OracleConsensus>(n); val mk = arrayOfNulls<CouncilMarket>(n)
    IntStream.range(valA, n).parallel().forEach { i -> cons[i] = Oracle.consensus(level.activeOnly, -1, null) { id -> spec[id - 1][i].toInt() }; mk[i] = OracleCouncil.market(f, i, true, cfg) }
    val readDir = ByteArray(n); val readKind = ByteArray(n) { -1 }

    /** Placebo input: every direction (specialists and main engine) mirrored. Computed only if a variant passes the written rule. */
    val consMirror by lazy { arrayOfNulls<OracleConsensus>(n).also { m -> IntStream.range(testA, n).parallel().forEach { i -> m[i] = Oracle.consensus(level.activeOnly, -1, null) { id -> spec[id - 1][i].toInt().let { if (it == 2) 2 else -it } } } } }
    fun sim(cn: OracleCouncil?, a: Int, b: Int, record: Boolean = false, mirror: Boolean = false, views: Boolean = false): CouncilRun {
        val desk = OracleDesk(inst, level, wisdom = OracleWisdom(false, false, false), signal = OracleSignal(), council = cn) { cfg }
        val day0 = times[a] / dayMs; val res = ArrayList<SigTrade>(); val eis = ArrayList<Int>(); val cvs = ArrayList<CouncilView?>(); var open: OracleOp? = null; var ei = 0; var ecv: CouncilView? = null; var vetoed = 0; var lastVeto = -9
        for (i in a until b) { if (f.atr[i].isNaN()) continue
            val msgs = desk.step(OracleTick(times[i], times[i] / 60_000, f.close[i], f.s.h[i], f.s.l[i], true, f.atr[i], if (mirror) consMirror[i]!! else cons[i]!!, if (mirror) -core[i].toInt() else core[i].toInt(), market = mk[i])) { dd, strong -> Oracle.project(inst.symbol, f, i, dd, strong, cfg) }
            if (record) { readDir[i] = desk.readDir.toByte(); readKind[i] = OracleCouncil.KINDS.indexOf(desk.readKind).toByte() }
            // a vetoed reading is announced on up to two consecutive candles: it is counted once
            if (msgs.any { it.state == OracleState.BLOQUEADA && "conselho" in it.text }) { if (i - lastVeto > 1) vetoed++; lastVeto = i }
            for (t in desk.drainTrades()) { val o = open!!; val dir = t.dir; val a0 = o.atr
                val adj = dir * (f.s.o[ei + 1] - f.close[ei]); val atClose = if (t.why == "STOP") (f.close[i] - t.entry) * dir - cost else t.net; val bothClose = if (t.why == "ALVO") (f.close[i] - t.entry) * dir - cost else atClose
                res += SigTrade(t, (times[ei] / dayMs - day0).toInt(), doubleArrayOf(t.net, t.net - adj, atClose, atClose - adj, bothClose, bothClose - adj), cons[ei]!!.score, a0, abs(o.target - o.entry), abs(o.entry - o.stop), 0.0, 0.0, 0, 0.0, 0.0)
                eis += ei; if (views) cvs += ecv }
            val now = desk.op; if (now !== open) { open = now; ei = i; ecv = desk.entryCouncil }
        }
        return CouncilRun(res, eis.toIntArray(), cvs, (times[b - 1] / dayMs - day0).toInt() + 1, (b - a) / 1440.0, vetoed)
    }
    fun stat(r: CouncilRun, keep: ((Int) -> Boolean)? = null) = SigStat(if (keep == null) r.tr else r.tr.filterIndexed { k, _ -> keep(k) }, r.nDays, r.days, cost)

    val pName = listOf("Seleção 2026-S1", "Teste 2026-S2 (fora da amostra)"); val pA = intArrayOf(valA, testA); val pB = intArrayOf(testA, n)
    val selText = "${d(valA)} a ${d(testA - 1)}"; val testText = "${d(testA)} a ${d(n - 1)}"

    // ---- stage A: the Oráculo as it is today, no council attached ----
    val plain = arrayOfNulls<CouncilRun>(2); IntStream.range(0, 2).parallel().forEach { p -> plain[p] = sim(null, pA[p], pB[p], true) }
    val boots = (0..1).map { DayBoot(plain[it]!!.nDays, plain[it]!!.days) }
    println("oraclecouncil: baseline done (${(System.currentTimeMillis() - t0) / 1000}s)")

    // ---- the prophets' tables: counted on each period separately, with the same key functions the live council uses ----
    fun dayOf(p: Int, i: Int) = (times[i] / dayMs - times[pA[p]] / dayMs).toInt()
    fun q(l: List<Double>, x: Double) = if (l.isEmpty()) Double.NaN else l[((l.size - 1) * x).toInt()]
    class Cell(nDays: Int) { val main = DayAcc(nDays); val extra = DoubleArray(8); val a = ArrayList<Double>(); val b = ArrayList<Double>() }
    fun cells(p: Int) = HashMap<Int, Cell>().let { m -> { k: Int -> m.getOrPut(k) { Cell(plain[p]!!.nDays) } } to m }
    val alc = (0..1).map { p -> val (get, m) = cells(p)
        for (i in pA[p] until pB[p] - OracleCouncil.REACH_BARS) { val dir = readDir[i].toInt(); val mi = mk[i]; val a0 = f.atr[i]; if (dir == 0 || mi == null || a0.isNaN() || a0 <= 0 || readKind[i] < 0) continue
            val key = OracleCouncil.alcanceKey(mi, OracleCouncil.KINDS[readKind[i].toInt()]); if (key < 0) continue
            val px = f.close[i]; var mfe = 0.0; var mae = 0.0; var first = 0
            for (k in i + 1..i + OracleCouncil.REACH_BARS) { val fav = (if (dir > 0) f.s.h[k] - px else px - f.s.l[k]) / a0; val adv = (if (dir > 0) px - f.s.l[k] else f.s.h[k] - px) / a0
                if (first == 0) { if (adv >= OracleCouncil.REACH_ATR) first = -1 else if (fav >= OracleCouncil.REACH_ATR) first = 1 }
                if (fav > mfe) mfe = fav; if (adv > mae) mae = adv }
            val c = get(key); c.main.add(dayOf(p, i), if (first > 0) 1.0 else 0.0); if (first < 0) c.extra[0]++; c.a += mfe; c.b += mae }
        m }
    val con = (0..1).map { p -> val (get, m) = cells(p)
        for (j in pA[p] until pB[p] - OracleCouncil.CONT_BARS) { val mj = mk[j] ?: continue; val key = OracleCouncil.continuacaoKey(mj.bodyAtr); if (key < 0) continue
            val dir = if (mj.bodyAtr > 0) 1 else -1; val move = (f.close[j + OracleCouncil.CONT_BARS] - f.close[j]) * dir / f.atr[j]; val mid = (f.s.o[j] + f.close[j]) / 2
            val c = get(key); c.main.add(dayOf(p, j), if (move > 0) 1.0 else 0.0); if ((f.close[j + OracleCouncil.CONT_BARS] - mid) * dir <= 0) c.extra[0]++; c.extra[1] += move }
        m }
    val niv = (0..1).map { p -> val (get, m) = cells(p)
        for (j in pA[p] until pB[p] - OracleCouncil.LEVEL_BARS) { val mj = mk[j] ?: continue; val key = mj.levelKey; if (key < 0 || f.atr[j].isNaN() || f.atr[j] <= 0) continue
            val dir = if (key < 2) 1 else -1; val beyond = (f.close[j + OracleCouncil.LEVEL_BARS] - mj.levelPrice) * dir / f.atr[j]
            val c = get(key); c.main.add(dayOf(p, j), if (beyond > 0) 1.0 else 0.0); c.extra[0] += beyond }
        m }
    val hor = (0..1).map { p -> val (get, m) = cells(p); val r = plain[p]!!
        for (k in r.tr.indices) get(OracleCouncil.hourOf(times[r.ei[k]])).main.add(r.tr[k].day, r.tr[k].net[0])
        for (i in pA[p] until pB[p]) { val c = get(OracleCouncil.hourOf(times[i])); c.extra[0] += f.s.h[i] - f.s.l[i]; c.extra[1]++ }
        m }
    val whys = listOf("ALVO", "STOP", "REVERSAO", "TEMPO")
    val des = (0..1).map { p -> val (get, m) = cells(p); val r = plain[p]!!
        for (k in r.tr.indices) { val mi = mk[r.ei[k]] ?: continue; val key = OracleCouncil.desfechoKey(mi, r.tr[k].t.kind); if (key < 0) continue
            val c = get(key); c.main.add(r.tr[k].day, r.tr[k].net[0]); c.extra[whys.indexOf(r.tr[k].t.why)]++ }
        m }
    /** A table row in the generated layout: [n sel, n test, value sel, value test, SE sel, SE test, extras...]. [money] turns the mean net into a gross result. */
    fun rows(t: List<HashMap<Int, Cell>>, money: Boolean, extras: (Cell?, Cell?) -> List<Double>): Map<Int, DoubleArray> = (t[0].keys + t[1].keys).toSortedSet().associateWith { k ->
        val s = t[0][k]; val e = t[1][k]; fun v(c: Cell?) = c?.main?.mean?.let { if (money) it + cost else it } ?: Double.NaN
        (listOf(s?.main?.n ?: 0.0, e?.main?.n ?: 0.0, v(s), v(e), s?.main?.se ?: Double.NaN, e?.main?.se ?: Double.NaN) + extras(s, e)).toDoubleArray() }
    fun sh(c: Cell?, k: Int) = if (c == null || c.main.n == 0.0) Double.NaN else c.extra[k] / c.main.n
    val tAlc = rows(alc, false) { s, e -> val a = s?.a?.sorted() ?: emptyList(); val b = s?.b?.sorted() ?: emptyList()
        listOf(q(a, 0.25), q(a, 0.5), q(a, 0.75), q(b, 0.25), q(b, 0.5), q(b, 0.75), q(e?.a?.sorted() ?: emptyList(), 0.5), q(e?.b?.sorted() ?: emptyList(), 0.5), sh(s, 0), sh(e, 0)) }
    val tCon = rows(con, false) { s, e -> listOf(sh(s, 0), sh(s, 1), sh(e, 0)) }
    val tNiv = rows(niv, false) { s, _ -> listOf(sh(s, 0)) }
    val tHor = rows(hor, true) { s, e -> listOf(s?.main?.mean ?: Double.NaN, e?.main?.mean ?: Double.NaN, s?.let { it.extra[0] / it.extra[1] } ?: Double.NaN, e?.let { it.extra[0] / it.extra[1] } ?: Double.NaN) }
    val tDes = rows(des, true) { s, e -> (0..3).map { sh(s, it) } + listOf(s?.main?.mean ?: Double.NaN, e?.main?.mean ?: Double.NaN) + (0..3).map { sh(e, it) } }
    // entries with a stretched consensus against the rest, both periods
    val strong = (0..1).flatMap { p -> val r = plain[p]!!; listOf(true, false).flatMap { st -> val a = DayAcc(r.nDays); for (x in r.tr) if ((abs(x.score) >= Oracle.STRONG) == st) a.add(x.day, x.net[0]); listOf(a.n, a.mean + cost, a.se) } }.toDoubleArray()
    val tables = CouncilTables(selText, testText, cost, tAlc, tCon, tNiv, tHor, tDes, strong)

    // ---- stage B: the same run with the council attached and no veto: nothing may change, and every entry now carries its reading ----
    val off = OracleCouncil(inst, tables, CouncilVeto.OFF)
    val base = arrayOfNulls<CouncilRun>(2); IntStream.range(0, 2).parallel().forEach { p -> base[p] = sim(off, pA[p], pB[p], views = true) }
    val identical = (0..1).all { p -> val a = plain[p]!!.tr; val b = base[p]!!.tr; a.size == b.size && a.indices.all { a[it].t == b[it].t } }
    check(identical) { "the council changed the Oráculo's operations with every veto off" }

    // ---- the alternatives: written down before any of them is run ----
    class Alt(val id: String, val name: String, val veto: CouncilVeto)
    val ks = listOf(1, 2, 3, 4)
    val v1 = ks.map { Alt("V1", "veto com ≥ $it intérprete${if (it > 1) "s" else ""} contra", CouncilVeto(it, false, false)) }
    val v2 = Alt("V2", "veto quando o Profeta do Desfecho mostra bruto negativo na seleção", CouncilVeto(0, true, false))
    val v3 = Alt("V3", "veto só pelos intérpretes do Custo e da Execução manual", CouncilVeto(0, false, true))
    val single = v1 + v2 + v3
    val runs = HashMap<Pair<Alt, Int>, CouncilRun>(); val jobs = single.flatMap { listOf(it to 0, it to 1) }; val got = arrayOfNulls<CouncilRun>(jobs.size)
    IntStream.range(0, jobs.size).parallel().forEach { k -> val (a, p) = jobs[k]; got[k] = sim(OracleCouncil(inst, tables, a.veto), pA[p], pB[p]) }
    for (k in jobs.indices) runs[jobs[k]] = got[k]!!
    val minPerDay = 10.0; val bS = stat(base[0]!!); val bT = stat(base[1]!!)
    fun st(a: Alt, p: Int) = stat(runs.getValue(a to p))
    // k of V1 is chosen on the selection period only
    val kBest = v1.filter { st(it, 0).perDay >= minPerDay }.maxByOrNull { st(it, 0).exp(0) }?.takeIf { st(it, 0).exp(0) > bS.exp(0) }
    val v4 = kBest?.let { Alt("V4", "V1 (k = ${it.veto.contraK}) e V2 juntos", CouncilVeto(it.veto.contraK, true, false)) }
    if (v4 != null) { val r = arrayOfNulls<CouncilRun>(2); IntStream.range(0, 2).parallel().forEach { p -> r[p] = sim(OracleCouncil(inst, tables, v4.veto), pA[p], pB[p]) }; for (p in 0..1) runs[v4 to p] = r[p]!! }
    val tried = single.size + 1; val zAll = bonferroniZ(tried)
    println("oraclecouncil: ${runs.size + 4} runs done (${(System.currentTimeMillis() - t0) / 1000}s)")

    class Verdict(val two: Boolean, val bonf: Boolean, val sign: Boolean, val gross: Boolean, val day: Boolean, val guard: Boolean) { val rule get() = two && sign && gross && day; val pass get() = rule && guard }
    fun judge(s: SigStat, b: SigStat, boot: DayBoot): Verdict { val d0 = s.exp(0) - b.exp(0); val se0 = boot.seDiff(s, b, 0)
        return Verdict(d0 > 2 * se0, d0 > zAll * se0, (0..3).all { s.exp(it) - b.exp(it) > 0 }, (0..3).all { s.gross(it) - b.gross(it) >= 0 }, s.netDay(0) - b.netDay(0) > 0, (4..5).all { s.exp(it) - b.exp(it) > 2 * boot.seDiff(s, b, it) }) }
    val head = "| Operações | Por dia | Entradas vetadas | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |\n|---|---|---|---|---|---|---|---|---|---|---|---|"
    fun row(name: String, s: SigStat, b: SigStat, boot: DayBoot, vetoed: Int): String { val same = s === b; val dv = s.exp() - b.exp(); val se = if (same) 0.0 else boot.seDiff(s, b); val dd = s.netDay() - b.netDay(); val sd = if (same) 0.0 else boot.seDay(s, b)
        return "| $name | ${s.n} | ${fm(s.perDay, 1)} | $vetoed | ${fm(s.exp())} ± ${fm(boot.seExp(s))} | ${sg(s.gross())} | ${pct(s.hit())} | ${fm(s.netDay(), 0)} | " + (if (same) "— | — | — |" else "${sg(dv)} ± ${fm(se)} | ${sg(if (se > 0) dv / se else 0.0, 1)} | ${sg(dd, 0)} ± ${fm(sd, 0)} |") +
            " ${pct(s.share("ALVO"), 0)} / ${pct(s.share("STOP"), 0)} / ${pct(s.share("REVERSAO"), 0)} / ${pct(s.share("TEMPO"), 0)} |" }
    val fills = listOf("Entrada no fechamento da leitura, stop exato (modelo de hoje)", "Entrada na abertura do candle seguinte, stop exato", "Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou",
        "Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou", "Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou", "Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou")

    // ---- timing of one council reading, on this JVM: inputs built from real candles of the test period, three passes, the last one timed ----
    val sample = ArrayList<CouncilInput>(); run { var i = testA
        while (i < n && sample.size < 60_000) { val c = cons[i]; val a0 = f.atr[i]; if (c != null && !a0.isNaN() && a0 > 0) { val dir = readDir[i].toInt(); val kind = if (readKind[i] >= 0) OracleCouncil.KINDS[readKind[i].toInt()] else ""; val px = f.close[i]
            val p = if (dir != 0) Oracle.project(inst.symbol, f, i, dir, c.strong, cfg) else null
            // half of the sample reads an entry decision, the other half an open operation, so every interpreter and prophet does its work
            if (i % 2 == 0 || dir == 0) sample += CouncilInput(times[i], px, a0, cost, level, c, dir, kind, null, 0, px, if (dir != 0) px else Double.NaN, p?.target ?: Double.NaN, if (dir != 0) px - dir * a0 else Double.NaN, p, market = mk[i])
            else { val o = OracleOp(dir, px - dir * 0.2 * a0, times[i] - 120_000, times[i] / 60_000 - 2, a0, px - dir * 1.2 * a0, px + dir * 0.8 * a0, p != null, p, "", 50, 0.3, 60, level, kind, cost, MeasuredHit.of(inst.symbol, level))
                sample += CouncilInput(times[i], px, a0, cost, level, c, dir, kind, o, 2, o.entry, o.entry, o.target, o.stop, p, entryFamilies = c.families.filter { it.value * dir >= OracleCouncil.FAMILY }.keys.toList(), market = mk[i]) } }
            i += 3 } }
    var sink = 0; var nsPer = 0.0
    repeat(3) { val a = System.nanoTime(); for (x in sample) sink += off.read(x).contra; nsPer = (System.nanoTime() - a).toDouble() / sample.size }
    val usPer = nsPer / 1000.0

    // ================= the report =================
    out("# BTC Signal — Laboratório do conselho do Oráculo (intérpretes e profetas)")
    out(); out("Este arquivo é escrito inteiro pelo laboratório (`Backtest oraclecouncil`): nenhum número aqui foi digitado à mão.")
    out(); out("O conselho são dois grupos que ajudam o Oráculo. Os **intérpretes** traduzem, cada um sobre um assunto, o que o Oráculo já lê para o que quem faz scalp rápido de BTC precisa saber: uma frase curta, os números por trás dela e uma posição (a favor, contra ou neutro) sobre o lado em questão. Os **profetas** são donos, cada um, de UMA tabela contada aqui sobre candles reais, e só repetem o que a tabela contou: uma frequência do passado, com o número de casos e o período. Nada disso é inteligência artificial: são regras fixas e contas, as frases são montadas por regra a partir de números que o motor tem, e nenhum profeta prevê nada.")
    out(); out("Dados reais Binance BTCUSDT M1, ${d(trainA)} a ${d(n - 1)}. Custo de US\$ $cost por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em **candles fechados**, nível ${level.label}, com o sinal padrão do Oráculo (`OracleSignal()`); o stop é conferido antes do alvo. Nenhuma ordem real foi enviada.")
    out(); out("Calendário: **Seleção 2026-S1** ($selText, ${base[0]!!.nDays} dias) para montar as tabelas dos profetas e escolher; **Teste 2026-S2** ($testText, ${base[1]!!.nDays} dias) para conferir. É o mesmo corte \"validação / teste\" dos laboratórios anteriores. A tabela de projeção do Oráculo vem de 2025 e não foi refeita.")
    out(); out("Nada aqui é promessa de acerto ou de lucro. O resultado líquido medido do Oráculo é negativo em todas as linhas desta página.")

    out(); out("## 1. Regra de adoção (escrita antes dos números)")
    out(); out("A pergunta é se o conselho, além de informar, deve poder **vetar** uma entrada do Oráculo. Variantes, definidas antes de rodar:")
    out(); out("- **V0** — hoje: o Oráculo sem conselho.")
    out("- **V1** — veta a entrada quando pelo menos k intérpretes estão contra; k ∈ {${ks.joinToString(", ")}}, escolhido só na seleção (o k de maior líquido por operação entre os que fazem pelo menos ${fm(minPerDay, 0)} operações por dia; se nenhum supera hoje na seleção, V1 não tem candidata).")
    out("- **V2** — veta quando a célula do Profeta do Desfecho para aquela entrada tem resultado bruto negativo na seleção. A regra lê só a coluna da seleção; a coluna de teste da tabela nunca é lida por regra nenhuma. Na seleção esta variante melhora por construção (ela foi desenhada sobre esses mesmos dados): só o teste diz alguma coisa.")
    out("- **V3** — veta só pelos intérpretes do Custo e da Execução manual.")
    out("- **V4** — V1 com o k escolhido e V2 juntos.")
    out(); out("Um veto vira padrão somente se, no período de **teste**, TODAS as condições valem (são as do laboratório do sinal, com os mesmos preenchimentos):")
    out(); out("1. o líquido por operação melhora em mais de 2 erros-padrão (EP) da diferença pareada por dia (bootstrap de dias inteiros, 2000 reamostragens, os mesmos dias para hoje e para a variante);")
    out("2. o sinal da diferença é o mesmo nos quatro preenchimentos (entrada no fechamento da leitura ou na abertura do candle seguinte; stop exato ou pago no fechamento do candle que tocou);")
    out("3. o resultado bruto por operação não piora em nenhum dos quatro;")
    out("4. o líquido por DIA também melhora. \"Só opera menos\" não é melhoria;")
    out("5. guarda: o ganho sobrevive quando alvo E stop são pagos no fechamento do candle que tocou (mais de 2 EP nas duas entradas).")
    out("6. guarda de estabilidade (**acrescentada DEPOIS da primeira execução; dito aqui para não parecer que estava na regra original**). A primeira execução mostrou uma variante passando nas cinco condições acima no teste sem ter mostrado o mesmo ganho na seleção. Os profetas já se marcam \"instável\" quando seleção e teste diferem em mais de 2 EP; o mesmo critério passa a valer para um veto: ele só é adotado se o ganho de líquido por operação também for positivo na seleção e se o ganho da seleção e o do teste não diferirem em mais de 2 EP da diferença. Esta guarda só pode barrar uma adoção, nunca causar uma, e cada decisão mostra o resultado das cinco condições originais sozinhas, para quem discordar dela.")
    out(); out("Diagnóstico que não entra na regra: para toda variante que passa nas quatro primeiras condições, o laboratório repete o teste com TODAS as direções invertidas (compra vira venda). Se o veto \"melhora\" igual com as direções trocadas, o ganho não vem de o conselho reconhecer entradas ruins do Oráculo, e sim da geometria de alvo e stop das entradas que ele deixa passar.")
    out(); out("Comparações múltiplas: são $tried alternativas (${ks.size} valores de k, V2, V3 e V4). Ao lado de \"2 EP\" aparece o limite de Bonferroni para $tried comparações: **${fm(zAll)} EP**. A regra codificada é 2 EP; quem passa de 2 EP mas não do limite de Bonferroni é marcado como tal.")
    out(); out("**Este período de teste já foi usado.** Os laboratórios de scalping, do Oráculo, das salas, das mentes e do sinal já olharam para 2026-S2. As regras dos intérpretes e as chaves das tabelas foram escritas por quem conhecia aqueles relatórios. Por isso mesmo uma aprovação aqui seria evidência mais fraca do que parece, e uma reprovação é o resultado esperado de um filtro que não tem informação.")
    out(); out("Se nada passar, o conselho é **só informação**: `OracleCouncilStats.councilVetoes = false`, e o Oráculo decide exatamente como decidia. Se mais de uma variante passar, fica a de maior Δ em EPs. `CouncilVeto.OFF` sempre restaura o comportamento anterior.")
    out(); out("Observação sobre a condição do bruto: o custo é fixo por operação, então a diferença de bruto por operação é igual à de líquido por operação. Ela está codificada e conferida, mas não acrescenta informação à primeira.")

    out(); out("## 2. O que NÃO foi medido")
    out(); out("- **XAUUSD: não medido.** Não há histórico da corretora. No ouro todos os profetas respondem \"não medido\" e os intérpretes falam só da conta e da leitura do momento, sem nenhum número histórico.")
    out("- **Candle em formação.** O aplicativo lê dentro do candle; aqui só candles fechados. As tabelas dos profetas valem para o fechamento do candle; dentro do candle o conselho usa o último candle FECHADO para o impulso e para o nível.")
    out("- **Atraso da entrada manual.** O Intérprete da Execução manual é uma regra de preço (${fm(OracleCouncil.CHASE_ATR)} ATR além do preço sinalizado), não uma medição: segundos de reação, digitação e execução na corretora não têm histórico. Em candles fechados o preço da decisão quase sempre é o preço do sinal, então V3 mede, na prática, o Intérprete do Custo.")
    out("- **Spread e escorregamento variáveis.** O custo é fixo em US\$ $cost.")
    out("- **Os limites dos intérpretes não foram otimizados.** São regras escritas uma vez (seção 3); o laboratório mede o que elas valeram, não procura os melhores limites.")

    out(); out("## 3. Os intérpretes e as regras deles")
    out(); out("| Intérprete | O que lê | Contra quando | A favor quando |"); out("|---|---|---|---|")
    out("| Estrutura | posição do preço na faixa dos últimos ${OracleCouncil.RANGE} candles, topos e fundos confirmados, distância ao último pivô | compra em ${pct(OracleCouncil.EDGE, 0)} da faixa ou acima (venda em ${pct(1 - OracleCouncil.EDGE, 0)} ou abaixo): \"comprando no topo da faixa\"; ou contra a estrutura de topos e fundos | a favor da estrutura; ou, com estrutura mista, compra até ${pct(1 - OracleCouncil.ROOM, 0)} da faixa (venda de ${pct(OracleCouncil.ROOM, 0)} para cima) |")
    out("| Custo | alvo, stop e custo da mesa: retorno/risco e parcela de alvo antes do stop que empata, `(stop + custo) / (alvo + stop)` | alvo menor que ${fm(Oracle.MIN_REWARD, 0)} custos (\"não paga o custo\") ou empate em ${pct(OracleCouncil.BE_CONTRA, 0)} ou mais | empate em ${pct(OracleCouncil.BE_FAVOR, 0)} ou menos |")
    out("| Tempo | segundo dentro do candle M1, candles da operação contra os candles da projeção, distância da saída por tempo | operação além do limite superior de candles da projeção | operação dentro dessa janela (sem operação é sempre neutro) |")
    out("| Consenso | quantas das 11 famílias apoiam o lado, quem diverge, e o fato medido sobre consenso esticado | alguma família a ≤ −0,4 contra o lado, ou tantas famílias contra quanto a favor; ou consenso ≥ ${fm(Oracle.STRONG, 1)} quando a tabela gerada mostra essas entradas piores por mais de 2 EP | 3 ou mais famílias a favor e nenhuma contra |")
    out("| Volatilidade | ATR em custos, percentil do ATR nos últimos 300 candles, folga do filtro de custo do Oráculo | ATR abaixo de ${fm(OracleCouncil.DEAD, 0)} custos, ou percentil abaixo de 10 | ATR de ${fm(OracleCouncil.LIVE, 0)} custos ou mais e percentil 50 ou mais |")
    out("| Saída | com operação aberta: quantas famílias que apoiavam a entrada ainda apoiam, distância ao stop e ao alvo em ATR, risco de virada | menos da metade das famílias da entrada ainda apoia, ou consenso do outro lado, ou leitura rápida a ≤ −0,25 | tese de pé e consenso em pelo menos metade do da entrada (sem operação é neutro) |")
    out("| Execução manual | distância do preço ao preço sinalizado, em ATR e em custos | \"entrada passou\": mais de ${fm(OracleCouncil.CHASE_ATR)} ATR a favor desde o sinal, ou mais de metade do caminho até o stop contra | \"entrada ainda válida até <preço>\" |")

    out(); out("### O que os intérpretes diziam nas entradas de hoje")
    out(); out("Cada entrada do Oráculo de hoje (V0), com a leitura do conselho no instante da decisão. Bruto e líquido por operação, EP por blocos de dia. Esta tabela é descritiva: ela mostra se a posição de cada intérprete separou entradas melhores de piores.")
    out(); out("| Intérpretes contra na entrada | Seleção: operações | Bruto/op (± EP) | Teste: operações | Bruto/op (± EP) |"); out("|---|---|---|---|---|")
    for (k in 0..4) out("| ${if (k == 4) "4 ou mais" else "$k"} | " + (0..1).joinToString(" | ") { p -> val r = base[p]!!; val s = stat(r) { r.cv[it]?.contra?.let { c -> if (k == 4) c >= 4 else c == k } == true }; if (s.n == 0) "0 | —" else "${s.n} | ${sg(s.gross())} ± ${fm(boots[p].seExp(s))}" } + " |")
    out(); out("| Intérprete | Posição na entrada | Seleção: operações | Bruto/op (± EP) | Teste: operações | Bruto/op (± EP) |"); out("|---|---|---|---|---|---|")
    for (who in Interpreter.entries) for (stc in CouncilStance.entries) { val cellsTxt = (0..1).map { p -> val r = base[p]!!; val s = stat(r) { r.cv[it]?.interpreters?.get(who.ordinal)?.stance == stc }; if (s.n == 0) "0 | —" else "${s.n} | ${sg(s.gross())} ± ${fm(boots[p].seExp(s))}" }
        if (cellsTxt.any { !it.startsWith("0 |") }) out("| ${who.short} | ${stc.label} | ${cellsTxt.joinToString(" | ")} |") }
    out(); out("Na decisão de entrada não há operação aberta, então Tempo e Saída são sempre neutros; eles só tomam posição enquanto a operação é acompanhada.")
    val sN = strong[0]; val rN = strong[3]
    out(); out("Fato citado pelo Intérprete do Consenso (gravado em `OracleCouncilStats.strong`): na seleção, as ${sN.toInt()} entradas com módulo de consenso ≥ ${fm(Oracle.STRONG, 1)} tiveram bruto ${sg(strong[1])} ± ${fm(strong[2])} por operação, contra ${sg(strong[4])} ± ${fm(strong[5])} nas ${rN.toInt()} demais; no teste, ${sg(strong[7])} ± ${fm(strong[8])} (${strong[6].toInt()}) contra ${sg(strong[10])} ± ${fm(strong[11])} (${strong[9].toInt()}). " +
        (if (strong[1] - strong[4] < -2 * sqrt(strong[2] * strong[2] + strong[5] * strong[5])) "Na seleção a diferença passa de 2 EP: o intérprete fica contra entradas com consenso esticado." else "Na seleção a diferença não passa de 2 EP: o intérprete cita o número, mas ele sozinho não o põe contra."))

    out(); out("## 4. Os profetas e como cada tabela se saiu fora da amostra")
    out(); out("Cada tabela é contada na seleção e recontada, igual, no teste. **Instável** = o valor da seleção e o do teste diferem em mais de 2 EP da diferença (EP por blocos de dia, estimador de razão). Um profeta fala só de células com pelo menos ${OracleCouncil.MIN_N} casos na seleção; abaixo disso responde \"amostra pequena\". Com muitas células, cerca de 1 em 20 passa de 2 EP só por acaso: uma célula instável é um aviso, não uma prova.")
    val unstableBy = LinkedHashMap<Prophet, Pair<Int, Int>>()
    fun table(who: Prophet, what: String, t: Map<Int, DoubleArray>, share: Boolean, name: (Int) -> String, extraHead: String = "", extra: (DoubleArray) -> String = { "" }) {
        out(); out("### ${who.label}"); out(); out(what)
        out(); out("| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação |$extraHead"); out("|---|---|---|---|---|---|---|" + "---|".repeat(extraHead.count { it == '|' }))
        var spoke = 0; var uns = 0
        for ((k, r) in t) { val small = r[0] < OracleCouncil.MIN_N; val noTest = r[1] < OracleCouncil.MIN_N; val u = !small && !noTest && OracleCouncil.unstable(r); val se = sqrt(r[4] * r[4] + r[5] * r[5])
            if (!small) { spoke++; if (u) uns++ }
            fun v(x: Double) = if (share) pct(x) else sg(x)
            fun e(x: Double) = if (share) pct(x, 2) else fm(x)
            out("| ${name(k)} | ${r[0].toInt()} | ${v(r[2])} ± ${e(r[4])} | ${r[1].toInt()} | ${v(r[3])} ± ${e(r[5])} | ${if (se > 0 && !r[3].isNaN()) sg((r[3] - r[2]) / se, 1) else "—"} | ${if (small) "amostra pequena: não fala" else if (noTest) "teste com amostra pequena: não conferido" else if (u) "**instável**" else "estável"} |${extra(r)}") }
        unstableBy[who] = uns to spoke
        out(); out(if (spoke == 0) "Nenhuma célula tem amostra suficiente: este profeta não fala." else "Células que falam: $spoke; instáveis: $uns.")
    }
    table(Prophet.ALCANCE, "Depois de uma leitura de lado do Oráculo em candle fechado (toda leitura, tenha virado entrada ou não): nos ${OracleCouncil.REACH_BARS} candles seguintes, parcela em que o preço andou ≥ ${fm(OracleCouncil.REACH_ATR, 1)} ATR a favor ANTES de ≥ ${fm(OracleCouncil.REACH_ATR, 1)} ATR contra (candle que toca os dois conta como contra). Célula: terço do percentil de ATR × quem detectou a leitura.",
        tAlc, true, { "${OracleCouncil.VOL_NAMES[it / 3]}, ${OracleCouncil.KIND_NAMES[it % 3]}" }, " Contra primeiro (seleção) | Excursão a favor q25 / q50 / q75 (ATR, seleção) | Excursão contra q25 / q50 / q75 (ATR, seleção) | Mediana a favor / contra no teste (ATR) |") { r -> " ${pct(r[14])} | ${fm(r[6])} / ${fm(r[7])} / ${fm(r[8])} | ${fm(r[9])} / ${fm(r[10])} / ${fm(r[11])} | ${fm(r[12])} / ${fm(r[13])} |" }
    table(Prophet.CONTINUACAO, "Depois de um candle de impulso (corpo de pelo menos ${fm(OracleCouncil.IMPULSE[0], 1)} ATR): parcela em que o fechamento ${OracleCouncil.CONT_BARS} candles depois estava além do fechamento do impulso, no sentido dele. Célula: tamanho do corpo × sentido.",
        tCon, true, { "impulso de ${if (it % 2 == 1) "alta" else "baixa"}, corpo ${OracleCouncil.IMPULSE_NAMES[it / 2]}" }, " Devolveu metade do corpo ou mais (seleção / teste) | Movimento médio no sentido do impulso (ATR, seleção) |") { r -> " ${pct(r[6])} / ${pct(r[8])} | ${sg(r[7])} |" }
    table(Prophet.NIVEL, "Depois do primeiro candle que negocia além do último topo (ou fundo) confirmado: parcela em que o fechamento ${OracleCouncil.LEVEL_BARS} candles depois continuava além do nível (rompimento sustentado). O complemento é o rompimento que falhou.",
        tNiv, true, { OracleCouncil.LEVEL_NAMES[it] }, " Distância média além do nível (ATR, seleção) |") { r -> " ${sg(r[6])} |" }
    table(Prophet.HORA, "Operações do Oráculo de hoje pela hora UTC da entrada: resultado BRUTO por operação (o líquido é o bruto menos US\$ $cost) e amplitude média do candle de 1 minuto naquela hora.",
        tHor, false, { "${it} h UTC" }, " Líquido/op (seleção / teste) | Amplitude média do candle M1 em US\$ (seleção / teste) |") { r -> " ${sg(r[6])} / ${sg(r[7])} | ${fm(r[8], 1)} / ${fm(r[9], 1)} |" }
    table(Prophet.DESFECHO, "O placar das entradas do Oráculo de hoje por contexto: resultado BRUTO por operação e como terminaram. Célula: tendência × ATR acima ou abaixo da mediana × quem detectou a entrada.",
        tDes, false, { "${OracleCouncil.TREND_NAMES[it / 6]}, volatilidade ${if (it / 3 % 2 == 1) "alta" else "baixa"}, ${OracleCouncil.KIND_NAMES[it % 3]}" }, " Alvo / stop / virada / tempo (seleção) | Alvo / stop / virada / tempo (teste) | Líquido/op (seleção / teste) |") { r ->
        " ${pct(r[6], 0)} / ${pct(r[7], 0)} / ${pct(r[8], 0)} / ${pct(r[9], 0)} | ${pct(r[12], 0)} / ${pct(r[13], 0)} / ${pct(r[14], 0)} / ${pct(r[15], 0)} | ${sg(r[10])} / ${sg(r[11])} |" }
    out(); out("### Resumo dos profetas")
    out(); out("| Profeta | Células que falam | Instáveis fora da amostra |"); out("|---|---|---|")
    for ((w, u) in unstableBy) out("| ${w.label} | ${u.second} | ${u.first} |")
    val negCells = tDes.filter { it.value[0] >= OracleCouncil.MIN_N && it.value[2] < 0 }; val negHeld = negCells.count { it.value[3] < 0 }
    out(); out("Das ${tDes.count { it.value[0] >= OracleCouncil.MIN_N }} células do Desfecho que falam, ${negCells.size} têm bruto negativo na seleção; dessas, $negHeld continuaram negativas no teste. É sobre essas células que V2 veta.")

    // ---- the variants ----
    out(); out("## 5. O conselho vetando entradas: as variantes")
    val order = v1 + listOf(v2, v3) + listOfNotNull(v4)
    for (p in 0..1) { val b = if (p == 0) bS else bT
        out(); out("### ${pName[p]}"); out(); out("| Variante $head"); out(row("**V0 — hoje**", b, b, boots[p], 0))
        for (a in order) out(row("${a.id} — ${a.name}", st(a, p), b, boots[p], runs.getValue(a to p).vetoed)) }
    out(); out(if (kBest == null) "Escolha de k (só na seleção): nenhum k superou hoje na seleção com pelo menos ${fm(minPerDay, 0)} operações por dia. **V1 não tem candidata e V4 não foi rodada.**" else "Escolha de k (só na seleção): **k = ${kBest.veto.contraK}**.")
    out(); out("A tabela do teste mostra todas as linhas para quem quiser conferir; a decisão abaixo usa, em V1, só o k escolhido na seleção.")

    val summary = ArrayList<String>(); val passed = ArrayList<Pair<Alt, Double>>(); val rejected = ArrayList<String>()
    out(); out("### Decisão, variante por variante (período de teste)")
    for ((id, cand) in listOf("V1" to kBest, "V2" to v2, "V3" to v3, "V4" to v4)) {
        out()
        if (cand == null) { out("**$id: sem candidata.** Nada a conferir no teste."); summary += "| $id | sem candidata na seleção | — | — | — | — | — | — | — | não | não |"; rejected += "$id: sem candidata na seleção."; continue }
        val sS = st(cand, 0); val s = st(cand, 1); val v = judge(s, bT, boots[1]); val dv = s.exp() - bT.exp(); val se = boots[1].seDiff(s, bT)
        out("**$id — ${cand.name}.** Na seleção: Δ líquido/op ${sg(sS.exp() - bS.exp())} ± ${fm(boots[0].seDiff(sS, bS))}, operações por dia ${fm(bS.perDay, 1)} → ${fm(sS.perDay, 1)}.")
        out(); out("| Preenchimento | Líquido/op hoje | Líquido/op variante | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |"); out("|---|---|---|---|---|---|---|")
        for (k in 0..5) { val dk = s.exp(k) - bT.exp(k); val sk = boots[1].seDiff(s, bT, k); out("| ${fills[k]} | ${fm(bT.exp(k))} | ${fm(s.exp(k))} | ${sg(dk)} ± ${fm(sk)} | ${sg(if (sk > 0) dk / sk else 0.0, 1)} | ${sg(s.gross(k) - bT.gross(k))} | ${sg(s.netDay(k) - bT.netDay(k), 0)} ± ${fm(boots[1].seDay(s, bT, k), 0)} |") }
        out(); out("- Melhora de mais de 2 EP no líquido por operação: **${yes(v.two)}** (Δ = ${sg(dv)}, EP = ${fm(se)}, ${sg(if (se > 0) dv / se else 0.0, 1)} EP). Passaria no limite de Bonferroni de ${fm(zAll)} EP: ${yes(v.bonf)}.")
        out("- Mesmo sinal (melhora) nos quatro preenchimentos: **${yes(v.sign)}**."); out("- Bruto por operação não piora: **${yes(v.gross)}**.")
        out("- Líquido por dia melhora: **${yes(v.day)}** (${sg(s.netDay() - bT.netDay(), 0)} ± ${fm(boots[1].seDay(s, bT), 0)} por dia; operações por dia: ${fm(bT.perDay, 1)} → ${fm(s.perDay, 1)}). O líquido por dia melhora quando se opera menos uma operação que perde em média o custo; por isso esta condição sozinha não aprova nada.")
        out("- Guarda (alvo e stop pagos no fechamento do candle que tocou), mais de 2 EP nas duas entradas: **${yes(v.guard)}** (Δ = ${sg(s.exp(4) - bT.exp(4))} ± ${fm(boots[1].seDiff(s, bT, 4))}).")
        val dS = sS.exp() - bS.exp(); val seS = boots[0].seDiff(sS, bS); val gap = if (se > 0 || seS > 0) (dv - dS) / sqrt(se * se + seS * seS) else 0.0; val stable = dS > 0 && abs(gap) <= 2
        out("- Guarda de estabilidade (ganho positivo na seleção e a no máximo 2 EP do ganho do teste): **${yes(stable)}** (seleção ${sg(dS)} ± ${fm(seS)}, teste ${sg(dv)} ± ${fm(se)}; diferença de ${sg(gap, 1)} EP).")
        if (v.rule) { val mb = stat(sim(off, testA, n, mirror = true)); val ms = stat(sim(OracleCouncil(inst, tables, cand.veto), testA, n, mirror = true)); val dm = ms.exp() - mb.exp(); val sm = boots[1].seDiff(ms, mb)
            out(); out("Placebo (diagnóstico, não entra na regra): com todas as direções invertidas, o Oráculo mede ${sg(mb.gross())} bruto por operação no teste (${mb.n} operações) e a variante ${sg(ms.gross())} (${ms.n}); a diferença é ${sg(dm)} ± ${fm(sm)} (${sg(if (sm > 0) dm / sm else 0.0, 1)} EP). Com as direções certas a diferença é ${sg(dv)} ± ${fm(se)}. " +
                (if (dm > 2 * sm) "O veto \"melhora\" também o Oráculo de direções trocadas: o ganho não depende do lado que o Oráculo escolheu." else "Com as direções trocadas o veto não mostra o mesmo ganho.")) }
        val ok = v.pass && stable
        out(); out(if (ok) "**Resultado: APROVADA pela regra e pelas guardas" + (if (v.bonf) ".**" else ", mas abaixo do limite de Bonferroni.**") else if (v.pass) "**Resultado: passou nas cinco condições originais, mas foi BARRADA pela guarda de estabilidade.** O padrão não muda. Para ligar à mão: `OracleCouncil(instrumento, veto = CouncilVeto(contraK = ${cand.veto.contraK}, desfecho = ${cand.veto.desfecho}, cost = ${cand.veto.cost}))`." else if (v.rule) "**Resultado: passou nas quatro primeiras condições, mas foi BARRADA pela guarda de preenchimento.**" else "**Resultado: REJEITADA.**")
        summary += "| $id — ${cand.name} | ${fm(s.exp())} | ${sg(s.gross())} | ${fm(s.perDay, 1)} | ${sg(dv)} ± ${fm(se)} | ${sg(if (se > 0) dv / se else 0.0, 1)} | ${sg(s.netDay() - bT.netDay(), 0)} ± ${fm(boots[1].seDay(s, bT), 0)} | ${sg(s.exp(4) - bT.exp(4))} ± ${fm(boots[1].seDiff(s, bT, 4))} | ${sg(dS)} ± ${fm(seS)} | ${yes(v.pass)} | ${yes(ok)} |"
        if (ok) passed += cand to (if (se > 0) dv / se else 0.0) else rejected += "$id (${cand.name}): " + listOfNotNull("passou nas cinco condições originais no teste, mas o ganho não apareceu igual na seleção (guarda de estabilidade)".takeIf { v.pass && !stable }, "o líquido por operação não melhora em mais de 2 EP".takeIf { !v.two }, "o sinal muda entre preenchimentos".takeIf { !v.sign }, "o bruto piora".takeIf { !v.gross }, "o líquido por dia não melhora".takeIf { !v.day }, "barrada pela guarda".takeIf { v.rule && !v.guard }).joinToString("; ") + "."
    }

    val adopted = passed.maxByOrNull { it.second }?.first
    val judged = listOfNotNull(kBest, v2, v3, v4); val lessLoss = judged.count { st(it, 1).netDay() > bT.netDay() }
    out(); out("## 6. Resultado")
    out(); out("Período de teste, entrada no fechamento da leitura, stop exato. Hoje (V0): ${fm(bT.exp())} ± ${fm(boots[1].seExp(bT))} líquido por operação, ${sg(bT.gross())} bruto, ${fm(bT.perDay, 1)} operações por dia, ${fm(bT.netDay(), 0)} por dia.")
    out(); out("| Variante | Líquido/op | Bruto/op | Operações/dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia (± EP) | Δ líquido/op com alvo e stop no fechamento do candle (± EP) | Δ líquido/op na seleção (± EP) | Passou nas cinco condições originais | Adotada |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
    for (l in summary) out(l)
    out()
    if (adopted == null) { out("**Nenhum veto foi adotado. O conselho é SÓ INFORMAÇÃO** (`OracleCouncilStats.councilVetoes = false`): intérpretes e profetas aparecem ao lado do Oráculo, e o Oráculo decide exatamente como decidia. Conferido neste laboratório: com o conselho ligado e todos os vetos desligados, as ${base[0]!!.tr.size + base[1]!!.tr.size} operações dos dois períodos são idênticas, uma a uma, às do Oráculo sem conselho.")
        out(); out("Rejeitadas e por quê:"); out(); for (r in rejected) out("- $r")
        out(); out("Como ler isso. O resultado bruto do Oráculo de hoje é ${sg(bS.gross())} por operação na seleção e ${sg(bT.gross())} no teste, contra um custo de $cost. ${if (lessLoss == judged.size) "Todas as ${judged.size} variantes conferidas" else "$lessLoss das ${judged.size} variantes conferidas"} reduzem a perda por DIA no teste (coluna Δ líquido/dia) fazendo menos operações (${judged.joinToString(", ") { "${it.id}: ${fm(st(it, 1).perDay, 1)} por dia" }}, contra ${fm(bT.perDay, 1)} de hoje): deixar de fazer operações que perdem, em média, o custo é operar menos, não é o conselho acertando, e por isso a regra pede melhora por OPERAÇÃO que se repita nos dois períodos. Nenhuma variante entregou isso. O conselho fica como leitura: ele diz, sem prometer nada, onde a entrada está na faixa, se a conta paga o custo, se a tese da operação continua de pé e o que foi contado em situações parecidas.") }
    else { out("**Adotado como padrão: ${adopted.id} — ${adopted.name}** (`OracleCouncilStats.councilVetoes = true`). `CouncilVeto.OFF` restaura o comportamento anterior. O resultado líquido continua negativo: o veto perde menos, não passa a ganhar; e o período de teste já tinha sido usado por laboratórios anteriores, então esta aprovação é evidência mais fraca do que os números sozinhos sugerem.")
        if (rejected.isNotEmpty()) { out(); out("Rejeitadas e por quê:"); out(); for (r in rejected) out("- $r") } }

    out(); out("## 7. Custo de cálculo")
    out(); out("Uma leitura completa do conselho (7 intérpretes, 5 profetas, a linha de resumo) levou em média **${fm(usPer, 1)} µs** nesta JVM (${sample.size} leituras montadas com candles reais do período de teste, metade em decisão de entrada e metade com operação aberta; terceira passada, depois de duas de aquecimento). O orçamento era de 60 µs: ${if (usPer <= 60) "dentro" else "FORA"} do orçamento. A medição é de uma máquina de laboratório, não de um telefone.")

    out(); out("## 8. Exemplo real de leitura")
    val exR = base[1]!!; val ex = exR.cv.indexOfLast { v -> v != null && v.prophets.count { it.available } >= 3 }.let { if (it < 0) exR.cv.indexOfLast { v -> v != null } else it }
    if (ex >= 0) { val v = exR.cv[ex]!!; val i = exR.ei[ex]
        out(); out("O que o conselho montou na decisão da entrada de ${if (v.side > 0) "compra" else "venda"} do candle de ${Instant.ofEpochMilli(times[i])} (preço ${fm(f.close[i], 1)}). São as frases que o aplicativo recebe, sem edição:")
        out(); out("> ${v.summary}"); out()
        for (x in v.interpreters) out("- **${x.name}** (${x.stance.label}): ${x.text}")
        for (x in v.prophets) out("- **${x.name}**${if (x.available) (if (x.unstable) " (instável)" else "") else " (${x.why})"}: ${x.text}") }

    out(); out("## 9. O que o aplicativo lê")
    out(); out("- `OracleDesk(..., council = OracleCouncil(instrumento))` liga o conselho; sem isso `OracleView.council` é nulo e nada muda.")
    out("- `OracleView.council: CouncilView?` — `side`, `interpreters`, `prophets`, `favor`, `contra`, `neutral`, `summary`, `veto`.")
    out("- `InterpreterNote` — `who` (`Interpreter`), `name`, `stance` (`CouncilStance`: a favor, contra, neutro), `text`, `fields` (os números da frase, por nome).")
    out("- `ProphetNote` — `who` (`Prophet`), `name`, `available`, `why` (\"${OracleCouncil.NOT_MEASURED}\", \"${OracleCouncil.SMALL}\", \"${OracleCouncil.NOT_NOW}\"), `text`, `n`, `period`, `value`, `nTest`, `valueTest`, `testPeriod`, `unstable`, `fields`.")
    out("- `OracleDesk.entryCouncil` — a leitura do conselho na decisão da última entrada chamada.")
    out("- `CouncilVeto` — os vetos em uso; os padrões vêm de `OracleCouncilStats` (este laboratório) e `CouncilVeto.OFF` desliga todos.")

    out(); out("## 10. Como reproduzir")
    out(); out("```\ngradle :engine:run --offline -q --args=\"oraclecouncil <BTCUSDT_M1.csv> docs/oracle-council-lab.md engine/src/main/kotlin/btc/engine/OracleCouncilStats.kt [custo] [cache.bin]\"\n```")
    out(); out("O arquivo de cache (opcional) guarda só a passagem por candle (o que cada especialista disse), no mesmo formato do laboratório do sinal. Sementes fixas: as tabelas e as decisões são as mesmas a cada execução; só o tempo da seção 7 varia com a máquina.")
    File(args[2]).writeText(sb.toString())

    // ---- generated tables and decision ----
    fun num(x: Double) = if (x.isNaN()) "Double.NaN" else String.format(Locale.US, "%.4f", x).trimEnd('0').let { if (it.endsWith('.')) it + "0" else it }
    fun map(name: String, doc: String, t: Map<Int, DoubleArray>) = "    /** $doc */\n    val $name: Map<String, Map<Int, DoubleArray>> = mapOf(\"${inst.symbol}\" to mapOf(\n" + t.entries.joinToString(",\n") { (k, r) -> "        $k to doubleArrayOf(${r.joinToString(", ") { num(it) }})" } + "))\n"
    val av = adopted?.veto ?: CouncilVeto.OFF
    val g = StringBuilder("package btc.engine\n\n/**\n * Tables of the Oráculo's prophets and the lab's decision about the council's vetoes. GENERATED by `Backtest oraclecouncil` from real\n * BTCUSDT M1 data (selection $selText, test $testText, closed candles, level ${level.name}); do not edit by hand.\n * Report: docs/oracle-council-lab.md. Every table row starts with [n selection, n test, value selection, value test, standard error\n * selection, standard error test]; the standard errors are clustered by day. Instruments absent from a map were not measured.\n */\nobject OracleCouncilStats {\n")
    g.append("    /** True only when a veto passed the lab's adoption rule on the test period; false = the council is information only. */\n    const val councilVetoes = ${av.active}\n")
    g.append("    /** Defaults of [CouncilVeto]: what passed the adoption rule, else no veto. */\n    const val vetoContraK = ${av.contraK}; const val vetoDesfecho = ${av.desfecho}; const val vetoCost = ${av.cost}\n")
    g.append("    /** What the adoption rule accepted (empty = nothing passed). */\n    const val adopted = \"${adopted?.let { "${it.id}: ${it.name}" } ?: ""}\"\n")
    g.append("    /** Round-trip cost in USD per 1 BTC used in the measurement. */\n    const val cost = $cost\n")
    g.append("    /** The two periods of every table. */\n    const val selection = \"$selText\"; const val test = \"$testText\"\n")
    g.append("    /** Alternatives tried by the lab and the Bonferroni threshold (in standard errors) printed next to the 2 SE rule. */\n    const val tried = $tried; const val bonferroni = ${fm(zAll)}\n")
    g.append("    /** Entries with |consensus| >= 0.5 against the rest: [n, gross per operation, SE] strong, then rest, on selection; then the same six on test. */\n    val strong: Map<String, DoubleArray> = mapOf(\"${inst.symbol}\" to doubleArrayOf(${strong.joinToString(", ") { num(it) }}))\n")
    g.append(map("alcance", "Key = ATR-percentile tercile * 3 + detector (0 consensus, 1 fast reading, 2 main engine). Value = share of readings where the price went >= ${OracleCouncil.REACH_ATR} ATR in favour before >= ${OracleCouncil.REACH_ATR} ATR against within ${OracleCouncil.REACH_BARS} candles. Extras: favourable excursion q25, q50, q75 and adverse q25, q50, q75 (ATR, selection), favourable and adverse q50 (test), share adverse first (selection, test).", tAlc))
    g.append(map("continuacao", "Key = impulse size class * 2 + (1 = up). Value = share of impulse candles whose close ${OracleCouncil.CONT_BARS} candles later was beyond the impulse close. Extras: share that gave back half the body or more (selection), mean move in the impulse direction (ATR, selection), gave back half (test).", tCon))
    g.append(map("nivel", "Key = 0 swing high broken closing above, 1 touched closing below, 2 swing low broken closing below, 3 touched closing above. Value = share whose close ${OracleCouncil.LEVEL_BARS} candles later was still beyond the level. Extra: mean distance beyond the level (ATR, selection).", tNiv))
    g.append(map("hora", "Key = UTC hour of the entry. Value = gross result per Oráculo operation. Extras: net per operation (selection, test), mean M1 candle range in USD (selection, test).", tHor))
    g.append(map("desfecho", "Key = (trend context * 2 + ATR above its median) * 3 + detector. Value = gross result per Oráculo operation. Extras: share ended at target, stop, flip, time (selection), net per operation (selection, test), share ended at target, stop, flip, time (test).", tDes))
    g.append("}\n")
    File(args[3]).writeText(g.toString())
    println("oraclecouncil: done in ${(System.currentTimeMillis() - t0) / 1000}s (sink $sink)")
}
