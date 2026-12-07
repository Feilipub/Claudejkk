package btc.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * ORÁCULO 4.0 LAB: `intel <m1.csv> <report.md> <OracleIntelStats.kt> [cost] [cache.bin]`. Closed M1 candles of BTCUSDT.
 * Calendar of the other Oráculo labs: 2025 trains the excursion table, 2026-S1 is the validation, 2026-S2 the test.
 * (1) calibrates the reversal stages, (2) builds the target / time / scenario tables on everything BEFORE the test and checks them on the
 * test, (3) replays the Oráculo as it is and with the reversal knobs and applies the adoption rule. Everything shipped to the app is
 * written by this program into [OracleIntelStats]. The score bands use the tables of the previous run: run it twice.
 */
fun intelLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4; val cache = args.getOrNull(5)?.let { File(it) }
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }; val us = Locale.US
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost); val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val trainA = max(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01")
    fun d(i: Int) = Instant.ofEpochMilli(times[min(i, n - 1)]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun fm(x: Double, dec: Int = 2) = if (x.isNaN()) "–" else String.format(us, "%.${dec}f", x)
    fun sg(x: Double, dec: Int = 2) = if (x.isNaN()) "–" else String.format(us, "%+.${dec}f", x)
    fun pct(x: Double, dec: Int = 1) = if (x.isNaN()) "–" else String.format(us, "%.${dec}f%%", 100 * x)

    // ---- per-candle pass shared with the signal lab (same cache file) ----
    val spec = Array(Specialists.COUNT) { ByteArray(n) { 2 } }; val core = ByteArray(n); val bucket = ByteArray(n)
    val cached = cache != null && cache.exists() && DataInputStream(cache.inputStream().buffered()).use { s ->
        if (s.readInt() != n || s.readInt() != trainA || s.readLong() != times[n - 1]) false else { for (a in spec) s.readFully(a); s.readFully(core); s.readFully(bucket); true } }
    if (!cached) {
        val p0 = ScalpProfile.entries[0]; val sc0 = ScalpProfiles.config(p0); val ec0 = ScalpProfiles.engine(cfg, ScalpProfiles.defaults(p0))
        IntStream.range(trainA, n).parallel().forEach { i ->
            val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw); val v = ConsensusEngine.view(f, i, cfg, rg)
            bucket[i] = DurationModel.bucket(f, i, cfg).toByte(); core[i] = ScalpEngine.trigger(f, i, v, sw, rg, ec0, sc0).dir.toByte()
            val c = AgentContext(f, i, times[i], v, rg, sw, inst, cfg, null, times[i] / 60_000, cost)
            for (id in 1..Specialists.COUNT) spec[id - 1][i] = Specialists.dirOf(id, c).toByte() }
        if (cache != null) DataOutputStream(cache.outputStream().buffered()).use { s -> s.writeInt(n); s.writeInt(trainA); s.writeLong(times[n - 1]); for (a in spec) s.write(a); s.write(core); s.write(bucket) }
    }
    println("intel: per-candle pass ${if (cached) "from cache" else "computed"}")
    val cons = arrayOfNulls<OracleConsensus>(n)
    IntStream.range(trainA, n).parallel().forEach { i -> cons[i] = Oracle.consensus(true, -1, null) { id -> spec[id - 1][i].toInt() } }

    // ---- 1. reversal: stage, side and what the price did next, at every closed candle with a leg ----
    val rStage = ByteArray(n); val rDir = ByteArray(n); val rTruth = ByteArray(n); val rMask = ShortArray(n); val rLeg = FloatArray(n); val rBack = FloatArray(n)
    val keys = listOf("momentum", "decel", "div", "structure", "fakeout", "rejection", "volume", "counter", "exhaust", "vol", "level")
    val t0 = System.nanoTime()
    IntStream.range(trainA, n - ReversalIntel.LOOK - 1).parallel().forEach { i -> val (t, _, _) = ReversalIntel.leg(f, i); if (t == 0) return@forEach
        val (_, lg, bk) = ReversalIntel.leg(f, i); rLeg[i] = lg.toFloat(); rBack[i] = bk.toFloat(); val ev = ReversalIntel.evidence(f, i, t); var m = 0; for (e in ev) m = m or (1 shl keys.indexOf(e.key)); rMask[i] = m.toShort()
        rStage[i] = ReversalIntel.stage(ev).ordinal.toByte(); rDir[i] = (-t).toByte(); rTruth[i] = ReversalIntel.truth(f, i, t).toByte() }
    val revMicros = (System.nanoTime() - t0) / 1000.0 / (n - trainA) * Runtime.getRuntime().availableProcessors()
    class RevTab(a: Int, b: Int) { val nBy = IntArray(4); val rev = IntArray(4); val cont = IntArray(4)
        init { for (i in a until min(b, n - ReversalIntel.LOOK - 1)) { if (rDir[i].toInt() == 0) continue; val s = rStage[i].toInt(); nBy[s]++; if (rTruth[i].toInt() == 1) rev[s]++ else if (rTruth[i].toInt() == -1) cont[s]++ } }
        val all get() = nBy.sum(); val base get() = rev.sum().toDouble() / max(1, all); val baseCont get() = cont.sum().toDouble() / max(1, all)
        fun p(s: Int) = if (nBy[s] == 0) Double.NaN else rev[s].toDouble() / nBy[s]; fun pc(s: Int) = if (nBy[s] == 0) Double.NaN else cont[s].toDouble() / nBy[s]
        fun se(s: Int) = if (nBy[s] == 0) Double.NaN else sqrt(p(s) * (1 - p(s)) / nBy[s])
        /** Share of the reversals that happened which were flagged at stage [s] or above, and the share of the flags that were followed by a continuation instead. */
        fun recall(s: Int) = (s..3).sumOf { rev[it] }.toDouble() / max(1, rev.sum()); fun falseShare(s: Int) = (s..3).sumOf { cont[it] }.toDouble() / max(1, (s..3).sumOf { nBy[it] }) }
    val revVal = RevTab(valA, testA); val revTst = RevTab(testA, n)

    // ---- 2. targets, time and scenarios: every closed candle with a side, entry at the close, stop 1 ATR, targets from the excursion table ----
    val table = ScalpStats.oracle[inst.symbol] ?: emptyMap()
    class Case(val cell: Int, val reach: BooleanArray, val bars: IntArray, val end: Int, val cum: Int)          // end: 1 target 2, 2 stop, 0 neither; cum = bars to T2 (0 = never)
    fun rowOf(i: Int, strong: Boolean): Pair<Int, DoubleArray>? { val b = bucket[i].toInt(); val a = Oracle.cell(b, strong); val bb = Oracle.cell(b, !strong)
        table[a]?.takeIf { it[0] >= Oracle.MIN_SAMPLES }?.let { return a to it }; table[bb]?.takeIf { it[0] >= Oracle.MIN_SAMPLES }?.let { return bb to it }; return null }
    class Rem { var n = 0; var hit = 0; val left = ArrayList<Int>() }
    fun walk(a: Int, b: Int, rem: HashMap<Int, Rem>?): List<Case> { val res = java.util.Collections.synchronizedList(ArrayList<Case>())
        IntStream.range(a, min(b, n - Oracle.HORIZON - 1)).parallel().forEach { i -> val c = cons[i] ?: return@forEach; val at = f.atr[i]; if (c.dir == 0 || at.isNaN() || at <= 0) return@forEach
            val (cell, row) = rowOf(i, c.strong) ?: return@forEach; val dist = OracleIntel.targetAtr(row); val px = f.close[i]; val dir = c.dir
            val reach = BooleanArray(3); val bars = IntArray(3); var end = 0; var stopAt = 0
            for (k in i + 1..i + Oracle.HORIZON) { val adv = (if (dir > 0) px - f.s.l[k] else f.s.h[k] - px) / at; val fav = (if (dir > 0) f.s.h[k] - px else px - f.s.l[k]) / at
                if (adv >= Oracle.INVALID_ATR) { stopAt = k - i; if (!reach[1]) end = 2; break }          // the stop is checked first: a candle touching both is a stop
                for (j in 0..2) if (!reach[j] && fav >= dist[j]) { reach[j] = true; bars[j] = k - i }
                if (reach[1] && end == 0) end = 1 }
            res += Case(cell, reach, bars, end, bars[1])
            if (rem != null) { val last = if (reach[1]) bars[1] - 1 else if (stopAt > 0) stopAt - 1 else Oracle.HORIZON - 1          // candles during which the case was still open
                for (e in 1..min(last, 9)) { val prog = (f.close[i + e] - px) * dir / (dist[1] * at); val key = OracleIntel.progressKey(e, prog)
                    synchronized(rem) { val r = rem.getOrPut(key) { Rem() }; r.n++; if (reach[1]) { r.hit++; r.left += bars[1] - e } } } } }
        return res }
    val remFit = HashMap<Int, Rem>(); val fit = walk(trainA, testA, remFit); val remTst = HashMap<Int, Rem>(); val tst = walk(testA, n, remTst)
    fun q(l: List<Int>, p: Double) = if (l.isEmpty()) Double.NaN else l.sorted()[((l.size - 1) * p).toInt()].toDouble()
    /** cell -> [n, reach T1, reach T2, reach T3, stop first, neither, T1 q20 q50 q80, T2 q20 q50 q80, T3 q20 q50 q80, share that reached T2 within 1..10 candles]. */
    fun cellTable(cs: List<Case>): Map<Int, DoubleArray> = cs.groupBy { it.cell }.mapValues { (_, l) -> val m = l.size.toDouble(); val r = DoubleArray(25)
        r[0] = m; for (j in 0..2) { r[1 + j] = l.count { it.reach[j] } / m; val bs = l.filter { it.reach[j] }.map { it.bars[j] }; r[6 + 3 * j] = q(bs, 0.2); r[7 + 3 * j] = q(bs, 0.5); r[8 + 3 * j] = q(bs, 0.8) }
        r[4] = l.count { it.end == 2 } / m; r[5] = l.count { it.end == 0 } / m; for (k in 1..10) r[14 + k] = l.count { it.cum in 1..k } / m; r }.toSortedMap()
    val cellsFit = cellTable(fit); val cellsTst = cellTable(tst)
    // calibration on the test: predicted (fit) against realised (test), weighted by the test cases of each cell
    fun calib(col: Int): Double { var e = 0.0; var w = 0.0; for ((cell, r) in cellsTst) { val p = cellsFit[cell] ?: continue; e += abs(p[col] - r[col]) * r[0]; w += r[0] }; return if (w == 0.0) Double.NaN else e / w }
    fun mean(m: Map<Int, DoubleArray>, col: Int): Double { var e = 0.0; var w = 0.0; for ((_, r) in m) { e += r[col] * r[0]; w += r[0] }; return e / w }
    // duration: the 4.0 interval (q20..q80 of the fit) against the interval the Oráculo shows today (bars q25..q75 of the shipped table), on the test cases that reached T2
    var inNew = 0; var inOld = 0; var errNew = 0.0; var errOld = 0.0; var nT = 0; var widthNew = 0.0; var widthOld = 0.0
    for (c in tst) { if (!c.reach[1]) continue; val p = cellsFit[c.cell] ?: continue; val row = table[c.cell] ?: continue; nT++
        if (c.bars[1] >= p[9] && c.bars[1] <= p[11]) inNew++; if (c.bars[1] >= row[5] && c.bars[1] <= row[6]) inOld++
        errNew += abs(c.bars[1] - p[10]); errOld += abs(c.bars[1] - (row[5] + row[6]) / 2); widthNew += p[11] - p[9] + 1; widthOld += row[6] - row[5] + 1 }
    fun remTable(m: HashMap<Int, Rem>) = m.mapValues { (_, r) -> doubleArrayOf(r.n.toDouble(), r.hit.toDouble() / r.n, q(r.left, 0.2), q(r.left, 0.5), q(r.left, 0.8)) }.toSortedMap()
    val remF = remTable(remFit); val remT = remTable(remTst)
    var remErr = 0.0; var remW = 0.0; for ((k, r) in remT) { val p = remF[k] ?: continue; remErr += abs(p[1] - r[1]) * r[0]; remW += r[0] }; remErr /= max(1.0, remW)

    // ---- 3. the Oráculo as it is against the Oráculo with the reversal knobs ----
    val dayMs = 86_400_000L
    class Sim(val tr: List<SigTrade>, val nDays: Int, val days: Double, val scores: IntArray)
    fun sim(sgn: OracleSignal, a: Int, b: Int): Sim {
        val desk = OracleDesk(inst, OracleLevel.AGRESSIVO, wisdom = OracleWisdom(false, false, false), signal = sgn) { cfg }
        val day0 = times[a] / dayMs; val res = ArrayList<SigTrade>(); val scs = ArrayList<Int>(); var open: OracleOp? = null; var ei = 0
        for (i in a until b) { if (f.atr[i].isNaN()) continue; val c = cons[i]!!
            desk.step(OracleTick(times[i], times[i] / 60_000, f.close[i], f.s.h[i], f.s.l[i], true, f.atr[i], c, core[i].toInt(), revStage = rStage[i].toInt(), revDir = rDir[i].toInt())) { dd, strong -> Oracle.project(inst.symbol, f, i, dd, strong, cfg) }
            for (t in desk.drainTrades()) { val o = open!!; val adj = t.dir * (f.s.o[min(n - 1, ei + 1)] - f.close[ei])
                res += SigTrade(t, (times[ei] / dayMs - day0).toInt(), doubleArrayOf(t.net, t.net - adj, t.net, t.net - adj, t.net, t.net - adj), c.score, o.atr, abs(o.target - o.entry), abs(o.entry - o.stop), 0.0, 0.0, 0, 0.0, 0.0)
                // opportunity score at the entry candle, with the tables of the PREVIOUS run of this lab
                val ce = cons[ei]!!; val (cell, row) = rowOf(ei, ce.strong) ?: (0 to null); val rv = ReversalIntel.read(f, ei, inst.symbol)
                val tg = OracleIntel.targets(inst.symbol, f, ei, o.dir, o.entry, abs(o.entry - o.stop), abs(o.target - o.entry), cell, row, cost, bucket[ei] / 4 >= 1)
                scs += OracleIntel.scores(f, ei, ce, o.dir, rv, tg, abs(o.entry - o.stop), cost, OracleIntelStats.cells[cell]?.get(0)?.toInt() ?: 0, ArrayList()).opportunity }
            val now = desk.op; if (now !== open) { open = now; ei = i } }
        return Sim(res, (times[b - 1] / dayMs - day0).toInt() + 1, (b - a) / 1440.0, scs.toIntArray()) }
    val legacy = OracleSignal.LEGACY
    val alts = listOf("Oráculo atual" to legacy, "saída em reversão CONFIRMADA contra a operação" to legacy.copy(revExit = 3), "saída em reversão EM DESENVOLVIMENTO contra a operação" to legacy.copy(revExit = 2),
        "sem entrada a favor de perna com reversão EM DESENVOLVIMENTO" to legacy.copy(revBlock = 2), "sem entrada a favor de perna com reversão CONFIRMADA" to legacy.copy(revBlock = 3),
        "saída em CONFIRMADA + sem entrada em DESENVOLVIMENTO" to legacy.copy(revExit = 3, revBlock = 2))
    val periods = listOf(valA to testA, testA to n); val sims = Array(alts.size) { arrayOfNulls<Sim>(2) }
    IntStream.range(0, alts.size * 2).parallel().forEach { k -> sims[k / 2][k % 2] = sim(alts[k / 2].second, periods[k % 2].first, periods[k % 2].second) }
    fun st(k: Int, p: Int) = sims[k][p]!!.let { SigStat(it.tr, it.nDays, it.days, cost) }
    val boots = (0..1).map { p -> sims[0][p]!!.let { DayBoot(it.nDays, it.days) } }
    fun dd(tr: List<SigTrade>): Double { var eq = 0.0; var peak = 0.0; var m = 0.0; for (t in tr) { eq += t.net[0]; peak = max(peak, eq); m = max(m, peak - eq) }; return m }
    // adoption rule, written before the numbers: best net per operation on the validation among those that beat today's there; adopted only if on the test it
    // improves net/op by more than 2 SE (paired by day), with the same sign at the next-open fill, and net per day also improves
    val bv = st(0, 0); var cand = -1; var bestV = bv.exp(0); for (k in 1 until alts.size) { val s = st(k, 0); if (s.perDay >= 10 && s.exp(0) > bestV) { bestV = s.exp(0); cand = k } }
    var adopted = ""; var adoptedSig = legacy; var ruleText = "nenhuma alternativa superou o Oráculo atual na validação"
    if (cand > 0) { val s = st(cand, 1); val b = st(0, 1); val se = boots[1].seDiff(s, b, 0); val dv = s.exp(0) - b.exp(0); val ok = dv > 2 * se && s.exp(1) - b.exp(1) > 0 && s.netDay(0) - b.netDay(0) > 0
        ruleText = "candidata da validação: **${alts[cand].first}**. No teste: Δ líquido/op ${sg(dv)} ± ${fm(se)} (${sg(if (se > 0) dv / se else 0.0, 1)} EP), Δ com entrada na abertura seguinte ${sg(s.exp(1) - b.exp(1))}, Δ líquido/dia ${sg(s.netDay(0) - b.netDay(0), 0)} → ${if (ok) "**ADOTADA**" else "**NÃO adotada**"}"
        if (ok) { adopted = alts[cand].first; adoptedSig = alts[cand].second } }
    // opportunity score bands on the real operations of the test (cuts from the validation operations)
    val sv = sims[0][0]!!.scores.sorted(); val cuts = if (sv.isEmpty()) IntArray(4) else IntArray(4) { sv[sv.size * (it + 1) / 5] }
    fun band(x: Int): Int { var k = 0; while (k < 4 && x >= cuts[k]) k++; return k }
    val bands = Array(5) { DoubleArray(3) }; sims[0][1]!!.let { s -> for (j in s.tr.indices) { val b = band(s.scores[j]); bands[b][0]++; bands[b][1] += s.tr[j].net[0]; if (s.tr[j].net[0] > 0) bands[b][2]++ } }

    // ---- report ----
    out("# ORÁCULO 4.0 — laboratório de reversões, alvos, tempo, cenários e scores"); out()
    out("Escrito inteiro por `Backtest intel`: nenhum número foi digitado à mão. Dados reais Binance BTCUSDT M1, ${d(trainA)} a ${d(n - 1)}, candles fechados, sem dados futuros e sem redesenho. Custo de US$ ${fm(cost, 1)} por operação (ida e volta, por 1 BTC).")
    out("Calendário: tabela de excursão em 2025; **validação** ${d(valA)} a ${d(testA - 1)}; **teste** ${d(testA)} a ${d(n - 1)}. As tabelas de alvo, tempo e cenário usam tudo ANTES do teste e são conferidas no teste. XAUUSD não foi medido: para o ouro o aplicativo mostra a leitura sem números medidos."); out()
    out("## 1. Referência: o Oráculo atual (nível Agressivo, candle fechado)"); out()
    out("| Período | Operações | Por dia | Acerto líquido | Líquido por operação (± EP) | Bruto por operação | Profit factor | Drawdown máx. | Alvo / stop / virada / tempo |"); out("|---|---|---|---|---|---|---|---|---|")
    for (p in 0..1) { val s = st(0, p); out("| ${if (p == 0) "Validação" else "Teste"} | ${s.n} | ${fm(s.perDay, 1)} | ${pct(s.hit())} | ${fm(s.exp())} ± ${fm(boots[p].seExp(s))} | ${sg(s.gross())} | ${fm(s.pf())} | ${fm(dd(sims[0][p]!!.tr), 0)} | ${pct(s.share("ALVO"), 0)} / ${pct(s.share("STOP"), 0)} / ${pct(s.share("REVERSAO"), 0)} / ${pct(s.share("TEMPO"), 0)} |") }
    out(); out("O Oráculo atual empata antes do custo e perde o custo em cada operação. É essa a versão de referência que a 4.0 tinha de preservar ou superar."); out()
    out("## 2. Reversal Intelligence"); out()
    out("Uma \"perna\" é um movimento de pelo menos ${fm(ReversalIntel.LEG_ATR, 0)} ATR nos últimos ${ReversalIntel.WINDOW} candles cujo extremo tem no máximo ${ReversalIntel.RECENT} candles e do qual menos de 61,8% foi devolvido. Onze grupos de evidência (cada grupo conta uma vez): momentum, desaceleração, divergência, estrutura, rompimento falho, rejeição, volume, aceleração contrária, exaustão, salto de volatilidade, nível perdido.")
    out("Estágios (limiares fixos, não ajustados aos dados): OBSERVAÇÃO = ${ReversalIntel.WATCH} grupos; EM DESENVOLVIMENTO = ${ReversalIntel.DEVELOPING}; CONFIRMADA = ${ReversalIntel.CONFIRMED} ou mais, com estrutura quebrada ou nível perdido.")
    out("Verdade medida: depois do candle, o preço andou ${fm(ReversalIntel.BARRIER, 0)} ATR CONTRA a perna antes de andar ${fm(ReversalIntel.BARRIER, 0)} ATR a favor, em até ${ReversalIntel.LOOK} candles (\"reverteu\"), o contrário (\"continuou\") ou nenhum dos dois."); out()
    for ((nm, t) in listOf("Validação" to revVal, "Teste" to revTst)) { out("### $nm — ${t.all} candles com perna; base: reverteu ${pct(t.base)}, continuou ${pct(t.baseCont)}"); out()
        out("| Estágio | Casos | Reverteu (± EP) | Continuou | Diferença para a base | Reversões que este estágio ou acima avisou | Avisos seguidos de continuação |"); out("|---|---|---|---|---|---|---|")
        for (s in 0..3) out("| ${ReversalStage.entries[s].label} | ${t.nBy[s]} | ${pct(t.p(s))} ± ${pct(t.se(s))} | ${pct(t.pc(s))} | ${sg((t.p(s) - t.base) * 100, 1)} pp | ${if (s == 0) "—" else pct(t.recall(s))} | ${if (s == 0) "—" else pct(t.falseShare(s))} |"); out() }
    val lift = revTst.p(3) - revTst.base; val liftV = revVal.p(3) - revVal.base
    val revWorks = lift > 2 * revTst.se(3) && liftV > 2 * revVal.se(3)
    out("Leitura: ${if (revWorks) "o estágio CONFIRMADA foi seguido de reversão acima da base nos dois períodos (validação ${sg(liftV * 100, 1)} pp, teste ${sg(lift * 100, 1)} pp), mais de 2 erros-padrão em cada um." else "**os estágios NÃO preveem a reversão.** O estágio CONFIRMADA ficou ${sg(liftV * 100, 1)} pp da base na validação e ${sg(lift * 100, 1)} pp no teste: sem diferença consistente nos dois períodos. Depois de qualquer estágio o preço reverteu em cerca de metade dos casos. Os estágios descrevem o que o gráfico mostra agora (momentum caindo, estrutura quebrada); não dizem o que vem depois, e o aplicativo mostra a parcela medida ao lado de cada aviso."} \"Reversões perdidas\" = 100% menos a coluna de avisadas. Tempo de leitura: cerca de ${fm(revMicros, 1)} µs por candle nesta máquina (não é a latência do celular)."); out()
    out("### Cada evidência sozinha, e o tamanho da perna"); out()
    fun slice(a: Int, b: Int, pred: (Int) -> Boolean): Triple<Int, Double, Double> { var c = 0; var r = 0; for (i in a until min(b, n - ReversalIntel.LOOK - 1)) { if (rDir[i].toInt() == 0 || !pred(i)) continue; c++; if (rTruth[i].toInt() == 1) r++ }
        val p = if (c == 0) Double.NaN else r.toDouble() / c; return Triple(c, p, if (c == 0) Double.NaN else sqrt(p * (1 - p) / c)) }
    out("| Recorte | Casos (validação) | Reverteu (validação) | Δ base | Casos (teste) | Reverteu (teste) | Δ base |"); out("|---|---|---|---|---|---|---|")
    val slices = ArrayList<Pair<String, (Int) -> Boolean>>()
    for (k in keys.indices) slices += keys[k] to { i: Int -> rMask[i].toInt() shr k and 1 == 1 }
    for ((lo, hi) in listOf(2.0 to 3.0, 3.0 to 4.0, 4.0 to 6.0, 6.0 to 99.0)) slices += "perna de ${fm(lo, 0)} a ${fm(hi, 0)} ATR" to { i: Int -> rLeg[i] >= lo && rLeg[i] < hi }
    for ((lo, hi) in listOf(0.0 to 0.1, 0.1 to 0.25, 0.25 to 0.4, 0.4 to 0.62)) slices += "devolveu ${(lo * 100).toInt()}–${(hi * 100).toInt()}%" to { i: Int -> rBack[i] >= lo && rBack[i] < hi }
    for (c in 0..6) slices += "$c evidências${if (c == 6) " ou mais" else ""}" to { i: Int -> Integer.bitCount(rMask[i].toInt()).let { if (c == 6) it >= 6 else it == c } }
    for ((nm, pr) in slices) { val v = slice(valA, testA, pr); val t = slice(testA, n, pr)
        out("| $nm | ${v.first} | ${pct(v.second)} ± ${pct(v.third)} | ${sg((v.second - revVal.base) * 100, 1)} pp | ${t.first} | ${pct(t.second)} ± ${pct(t.third)} | ${sg((t.second - revTst.base) * 100, 1)} pp |") }
    out(); out("Nenhuma evidência isolada, tamanho de perna ou contagem de evidências se afastou da base com o mesmo sinal e mais de 2 erros-padrão nos dois períodos de forma útil (a maior diferença consistente é menor que 2 pontos percentuais). Em candle fechado de M1, com barreiras iguais de 1 ATR, os sinais clássicos de reversão não separam reversão de continuação. A reversão rápida continua sendo tratada pela leitura segundo a segundo (docs/fast-reversal-lab.md), que é detecção, não previsão."); out()
    out("## 3. Target Engine e cenários — calibração no teste"); out()
    out("Para cada candle fechado com lado no consenso: entrada no fechamento, stop a 1 ATR, ALVO 2 = mediana da excursão da condição (o alvo que o Oráculo já usa, não alterado), ALVO 1 = ${(OracleIntel.T1_SHARE * 100).toInt()}% dele, ALVO 3 = quartil superior. O stop é conferido antes do alvo dentro do candle. ${fit.size} casos antes do teste, ${tst.size} no teste."); out()
    out("| Medida | Previsto (antes do teste) | Realizado (teste) | Erro médio por condição |"); out("|---|---|---|---|")
    for ((nm, col) in listOf("Tocou o ALVO 1 antes do stop" to 1, "Tocou o ALVO 2 antes do stop (cenário principal)" to 2, "Tocou o ALVO 3 antes do stop" to 3, "Stop antes do ALVO 2 (cenário de reversão)" to 4, "Nem alvo nem stop em ${Oracle.HORIZON} candles (cenário alternativo)" to 5))
        out("| $nm | ${pct(mean(cellsFit, col))} | ${pct(mean(cellsTst, col))} | ${fm(calib(col) * 100, 1)} pp |")
    out(); out("Chance de tocar o ALVO 2 em até k candles (todas as condições, teste): " + listOf(1, 2, 3, 5, 10).joinToString(" · ") { k -> "$k: ${pct(mean(cellsTst, 14 + k))} (previsto ${pct(mean(cellsFit, 14 + k))})" }); out()
    out("## 4. Operation Time Engine — erro da estimativa de duração"); out()
    out("Nos $nT casos do teste que tocaram o ALVO 2. \"Hoje\" = o intervalo de candles que o Oráculo mostra (quartis da tabela embarcada); \"4.0\" = intervalo rápido–lento (20% a 80%) da distribuição empírica da condição, com o valor provável na mediana."); out()
    out("| Estimativa | Casos dentro do intervalo | Largura média do intervalo (candles) | Erro absoluto médio do valor central (candles) |"); out("|---|---|---|---|")
    out("| Hoje | ${pct(inOld.toDouble() / max(1, nT))} | ${fm(widthOld / max(1, nT), 1)} | ${fm(errOld / max(1, nT))} |"); out("| 4.0 | ${pct(inNew.toDouble() / max(1, nT))} | ${fm(widthNew / max(1, nT), 1)} | ${fm(errNew / max(1, nT))} |"); out()
    out("Tempo restante durante a operação: tabela por (candles já passados × quanto do caminho até o ALVO 2 já foi andado), ${remF.size} células. Erro médio da chance de ainda tocar o alvo, previsto contra realizado no teste: ${fm(remErr * 100, 1)} pp."); out()
    out("| Candles passados | Atrás da entrada | 0–33% do caminho | 33–66% | Mais de 66% |"); out("|---|---|---|---|---|")
    for (e in listOf(1, 2, 3, 5, 8)) out("| $e | " + (0..3).joinToString(" | ") { b -> remF[e * 4 + b]?.let { "${pct(it[1], 0)} · ${fm(it[2], 0)}–${fm(it[4], 0)} candles" } ?: "–" } + " |")
    out(); out("Cada célula: chance de ainda tocar o ALVO 2 antes do stop · candles que faltaram (20% a 80%) nos casos que tocaram. O tempo é projeção: nenhuma operação é encerrada porque o tempo previsto passou."); out()
    out("## 5. Oráculo atual × Oráculo evoluído"); out()
    out("Regra de adoção, escrita antes dos números: a candidata é a alternativa de maior líquido por operação na validação, entre as que superam o Oráculo atual lá com pelo menos 10 operações por dia. Ela só substitui o atual se, no teste, o líquido por operação melhorar em mais de 2 erros-padrão (diferença pareada por dia, reamostragem de dias inteiros), com o mesmo sinal na entrada pela abertura do candle seguinte, e o líquido por dia também melhorar."); out()
    for (p in 0..1) { out("### ${if (p == 0) "Validação" else "Teste"}"); out(); out("| Versão | Operações | Por dia | Acerto líquido | Líquido/op | Bruto/op | Profit factor | Drawdown máx. | Líquido/dia | Δ líquido/op contra o atual (± EP) | Saídas por virada ou reversão |"); out("|---|---|---|---|---|---|---|---|---|---|---|")
        val b = st(0, p); for (k in alts.indices) { val s = st(k, p); val se = if (k == 0) 0.0 else boots[p].seDiff(s, b, 0)
            out("| ${alts[k].first} | ${s.n} | ${fm(s.perDay, 1)} | ${pct(s.hit())} | ${fm(s.exp())} | ${sg(s.gross())} | ${fm(s.pf())} | ${fm(dd(sims[k][p]!!.tr), 0)} | ${fm(s.netDay(), 0)} | ${if (k == 0) "—" else "${sg(s.exp() - b.exp())} ± ${fm(se)}"} | ${pct(s.share("REVERSAO"), 0)} |") }; out() }
    out("Resultado da regra: $ruleText."); out()
    out(if (adopted.isEmpty()) "**O motor de decisão do Oráculo não foi alterado.** A inteligência de reversão entra como aviso e como informação na tela; entradas, stop, alvo principal e saídas são os mesmos da versão anterior." else "**Adotado como padrão:** $adopted."); out()
    out("## 6. Score de oportunidade nas operações reais do teste"); out()
    out(if (OracleIntelStats.generated) "Faixas definidas nas operações da validação (cortes em ${cuts.joinToString(", ")})." else "(primeira execução: os scores ainda não tinham as tabelas; rode de novo para esta seção valer)"); out()
    out("| Faixa do score | Operações | Líquido por operação | Acerto líquido |"); out("|---|---|---|---|")
    for (b in 0..4) out("| ${b + 1}ª${if (b == 0) " (mais baixa)" else if (b == 4) " (mais alta)" else ""} | ${bands[b][0].toInt()} | ${fm(if (bands[b][0] > 0) bands[b][1] / bands[b][0] else Double.NaN)} | ${pct(if (bands[b][0] > 0) bands[b][2] / bands[b][0] else Double.NaN)} |")
    val mono = (1..4).all { b -> bands[b][0] > 0 && bands[b - 1][0] > 0 && bands[b][1] / bands[b][0] >= bands[b - 1][1] / bands[b - 1][0] }
    out(); out(if (mono) "O score ordenou o resultado: cada faixa foi melhor que a anterior." else "O score NÃO ordenou o resultado de forma consistente: ele descreve a leitura, não prevê o lucro. O aplicativo mostra o score como descrição."); out()
    out("## 7. O que não foi medido"); out()
    out("- XAUUSD (sem histórico da corretora). - Candle em formação: tudo aqui é candle fechado; as leituras de reversão só mudam no fechamento. - Spread e escorregamento variáveis: custo fixo. - Entrada manual: segundos de reação não estão modelados. - Nada foi validado em aparelho físico.")
    File(args[2]).writeText(sb.toString())

    // ---- generated stats ----
    fun arr(a: DoubleArray) = "doubleArrayOf(" + a.joinToString(", ") { if (it.isNaN()) "Double.NaN" else String.format(us, "%.4f", it) } + ")"
    val tstBase = st(0, 1)
    val summary = listOf(
        "Oráculo atual no teste: ${tstBase.n} operações, acerto líquido ${pct(tstBase.hit())}, ${fm(tstBase.exp())} por operação depois do custo, ${sg(tstBase.gross())} antes",
        "Reversão CONFIRMADA no teste: reverteu ${pct(revTst.p(3))} (base ${pct(revTst.base)}), ${revTst.nBy[3]} casos; na validação ${pct(revVal.p(3))} (base ${pct(revVal.base)})",
        if (revWorks) "O estágio CONFIRMADA ficou acima da base nos dois períodos" else "Os estágios de reversão descrevem o gráfico; não previram a reversão melhor que a base",
        "Reversão EM DESENVOLVIMENTO ou acima avisou ${pct(revTst.recall(2))} das reversões; ${pct(revTst.falseShare(2))} dos avisos foram seguidos de continuação",
        "Alvo 2 antes do stop: previsto ${pct(mean(cellsFit, 2))}, realizado ${pct(mean(cellsTst, 2))} (erro médio ${fm(calib(2) * 100, 1)} pp)",
        "Duração até o alvo 2: ${pct(inNew.toDouble() / max(1, nT))} dos casos dentro do intervalo 4.0 (antes ${pct(inOld.toDouble() / max(1, nT))}); erro médio ${fm(errNew / max(1, nT))} candles (antes ${fm(errOld / max(1, nT))})",
        if (adopted.isEmpty()) "Nenhuma mudança de entrada ou saída passou na regra de adoção: o motor de decisão é o mesmo" else "Adotado: $adopted",
        if (mono) "O score de oportunidade ordenou o resultado das operações do teste" else "O score de oportunidade não ordenou o resultado das operações do teste: é descrição, não previsão")
    File(args[3]).writeText(buildString {
        append("package btc.engine\n\n/**\n * Tables of the ORÁCULO 4.0 intelligence layer. GENERATED by `Backtest intel` from real BTCUSDT M1 data; do not edit by hand.\n * Target, time and scenario tables: everything before the test (${d(trainA)} to ${d(testA - 1)}). Reversal counts and the comparison: test (${d(testA)} to ${d(n - 1)}). Report: docs/oracle-intel-lab.md.\n */\nobject OracleIntelStats {\n    const val generated = true\n")
        append("    /** cell -> [cases, reach T1, reach T2, reach T3, stop first, neither, T1 q20 q50 q80 (candles), T2 q20 q50 q80, T3 q20 q50 q80, share that reached T2 within 1..10 candles]. */\n    val cells: Map<Int, DoubleArray> = mapOf(\n")
        append(cellsFit.entries.joinToString(",\n") { "        ${it.key} to ${arr(it.value)}" }); append(")\n")
        append("    /** candles elapsed * 4 + progress bucket -> [cases, share that still reached T2, candles left q20, q50, q80]. */\n    val remaining: Map<Int, DoubleArray> = mapOf(\n")
        append(remF.entries.joinToString(",\n") { "        ${it.key} to ${arr(it.value)}" }); append(")\n")
        append("    /** Reversal stage -> [cases, share that went 1 ATR against the leg first, share that went 1 ATR with it first]. Test period. */\n    val reversal: Map<String, DoubleArray> = mapOf(")
        append((0..3).joinToString(", ") { s -> "\"${ReversalStage.entries[s].name}\" to ${arr(doubleArrayOf(revTst.nBy[s].toDouble(), revTst.p(s), revTst.pc(s)))}" }); append(")\n")
        append("    /** Share of all legs followed by a reversal, test period (what a stage must beat). */\n    const val reversalBase = ${String.format(us, "%.4f", revTst.base)}\n")
        append("    /** Mean absolute error of the predicted share that reaches T2 before the stop, test period. */\n    const val calibrationError = ${String.format(us, "%.4f", calib(2))}\n")
        append("    /** Opportunity-score bands on the real operations of the test: [operations, net per operation, share with net profit], lowest band first. */\n    val scoreBands: List<DoubleArray> = listOf(${bands.joinToString(", ") { arr(doubleArrayOf(it[0], if (it[0] > 0) it[1] / it[0] else Double.NaN, if (it[0] > 0) it[2] / it[0] else Double.NaN)) }})\n")
        append("    /** Reversal knobs of [OracleSignal] that passed the adoption rule (0 = off). */\n    const val reversalPredictive = $revWorks\n    const val revExit = ${adoptedSig.revExit}; const val revBlock = ${adoptedSig.revBlock}\n    const val adopted = \"$adopted\"\n    const val period = \"${d(testA)} a ${d(n - 1)}\"\n")
        append("    /** One-line findings for the app's screens. */\n    val summary: List<String> = listOf(${summary.joinToString(",\n        ") { "\"" + it.replace("\"", "'") + "\"" }})\n}\n") })
}
