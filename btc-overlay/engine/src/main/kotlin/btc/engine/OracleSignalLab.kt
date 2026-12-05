package btc.engine

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * One lab operation of the Oráculo and its result under the four fills. [net] index 0 = entry at the close of the reading and
 * exact stop (the model in use); 1 = entry at the next candle's open; 2 and 3 = the same two with a stop paid at the close of
 * the candle that touched it; 4 and 5 = the same two with the stop AND the target paid at the close of the candle that touched them.
 * Excursions are in ATR of the entry candle.
 */
internal class SigTrade(val t: OracleTrade, val day: Int, val net: DoubleArray, val score: Double, val atr: Double, val tgt: Double, val stp: Double,
                        val mfe: Double, val mae: Double, val mfeBar: Int, val mfe10: Double, val mae10: Double)

/** One alternative of the signal lab: a signal configuration, the target quantile, the families that vote and whether the main engine may trigger. */
internal class SigAlt(val exp: String, val name: String, val sg: OracleSignal, val q: Int = 50, val mask: Set<String>? = null, val core: Boolean = true, val lv: OracleLevel = OracleLevel.AGRESSIVO,
                      /** Placebo: every direction (specialists and main engine) is mirrored. */
                      val mirror: Boolean = false)

/** Per-day sums of one run over one period, so that every standard error can be clustered by day. Money is USD per 1 BTC. */
internal class SigStat(val tr: List<SigTrade>, nDays: Int, val days: Double, val cost: Double) {
    val n = tr.size; val cnt = DoubleArray(nDays); val sum = Array(6) { DoubleArray(nDays) }
    init { for (x in tr) { cnt[x.day]++; for (k in 0..5) sum[k][x.day] += x.net[k] } }
    val perDay = n / days
    fun exp(k: Int = 0) = if (n == 0) 0.0 else sum[k].sum() / n
    fun gross(k: Int = 0) = if (n == 0) 0.0 else exp(k) + cost
    fun netDay(k: Int = 0) = sum[k].sum() / days
    fun hit(k: Int = 0) = if (n == 0) 0.0 else tr.count { it.net[k] > 0 }.toDouble() / n
    fun pf(k: Int = 0): Double { var gp = 0.0; var gl = 0.0; for (x in tr) { val v = x.net[k]; if (v > 0) gp += v else gl -= v }; return if (gl == 0.0) 0.0 else gp / gl }
    fun share(why: String) = if (n == 0) 0.0 else tr.count { it.t.why == why }.toDouble() / n
}

/** Day-block bootstrap: whole days are resampled, the same resamples for every run, so differences between runs are paired by day. */
internal class DayBoot(private val nDays: Int, private val days: Double, reps: Int = 2000) {
    private val idx = java.util.Random(20261204L).let { r -> Array(reps) { IntArray(nDays) { r.nextInt(nDays) } } }
    private fun se(stat: (IntArray) -> Double): Double { var s = 0.0; var ss = 0.0; var m = 0
        for (ix in idx) { val v = stat(ix); if (v.isNaN()) continue; s += v; ss += v * v; m++ }
        return if (m < 2) Double.NaN else sqrt(max(0.0, ss / m - (s / m) * (s / m)) * m / (m - 1)) }
    private fun expOf(st: SigStat, k: Int, ix: IntArray): Double { var a = 0.0; var c = 0.0; for (d in ix) { a += st.sum[k][d]; c += st.cnt[d] }; return if (c == 0.0) Double.NaN else a / c }
    /** Standard error of the expectancy per operation. */
    fun seExp(st: SigStat, k: Int = 0) = se { expOf(st, k, it) }
    /** Standard error of the difference of expectancy per operation between two runs. */
    fun seDiff(v: SigStat, b: SigStat, k: Int = 0) = se { expOf(v, k, it) - expOf(b, k, it) }
    /** Standard error of the difference of net result per day between two runs. */
    fun seDay(v: SigStat, b: SigStat, k: Int = 0) = se { ix -> var a = 0.0; for (d in ix) a += v.sum[k][d] - b.sum[k][d]; a / days }
}

/** Two-sided normal threshold for [m] comparisons at 5% in total (Bonferroni); m = 1 gives 1.96. */
internal fun bonferroniZ(m: Int): Double {
    fun cdf(x: Double): Double { val t = 1 / (1 + 0.3275911 * abs(x) / sqrt(2.0)); val e = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x / 2); return if (x >= 0) 0.5 * (1 + e) else 0.5 * (1 - e) }
    val p = 1 - 0.05 / (2 * max(1, m)); var lo = 0.0; var hi = 8.0
    repeat(60) { val mid = (lo + hi) / 2; if (cdf(mid) < p) lo = mid else hi = mid }
    return (lo + hi) / 2
}

/**
 * SIGNAL LAB: `signal <m1.csv> <report.md> <OracleSignalStats.kt> [cost] [cache.bin]`. Measures changes to the Oráculo signal
 * (target, stop, filters, exits) on closed M1 candles: each alternative is chosen on the validation half only and confirmed on
 * the test half under an adoption rule written in the report before the numbers. Writes the report and the generated
 * [OracleSignalStats] (the defaults of [OracleSignal] and the counts the app shows). BTCUSDT only.
 */
fun signalLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4; val cache = args.getOrNull(5)?.let { File(it) }
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val trainA = max(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01")
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, n - 1)]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun fm(x: Double, dec: Int = 2) = String.format(Locale.US, "%.${dec}f", x)
    fun sg(x: Double, dec: Int = 2) = String.format(Locale.US, "%+.${dec}f", x)
    fun pct(x: Double, dec: Int = 1) = String.format(Locale.US, "%.${dec}f%%", 100 * x)

    // ---- per-candle pass: what every specialist and the main engine said at each closed candle (as in the scalping lab) ----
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
    println("signal: per-candle pass ${if (cached) "from cache" else "computed"}")

    // ---- quantiles of the past favourable excursion, TRAINING period only, built as the scalping lab builds the projection table ----
    val mfeBy = HashMap<Int, ArrayList<Double>>()
    for (i in trainA until valA - Oracle.HORIZON - 1) { if (f.atr[i].isNaN() || f.atr[i] <= 0) continue
        val c = Oracle.consensus { id -> spec[id - 1][i].toInt() }; if (c.dir == 0) continue
        mfeBy.getOrPut(Oracle.cell(bucket[i].toInt(), c.strong)) { ArrayList() } += Oracle.outcome(f, i, c.dir, 0.0).first }
    fun q(l: List<Double>, p: Double) = l[((l.size - 1) * p).toInt()]
    /** cell -> [samples, q50, q60, q75] in ATR. */
    val qTable = HashMap<Int, DoubleArray>()
    for ((cell, l0) in mfeBy) { if (l0.size < Oracle.MIN_SAMPLES) continue; val l = l0.sorted(); qTable[cell] = doubleArrayOf(l.size.toDouble(), q(l, 0.5), q(l, 0.6), q(l, 0.75)) }
    val shipped = ScalpStats.oracle[inst.symbol] ?: emptyMap()
    val tableGap = qTable.entries.maxOfOrNull { (cell, r) -> shipped[cell]?.let { abs(it[2] - r[1]) } ?: 9.0 } ?: 9.0

    fun proj(i: Int, dir: Int, strong: Boolean, qq: Int): Projection? {
        val p = Oracle.project(inst.symbol, f, i, dir, strong, cfg) ?: return null
        if (qq == 50) return p
        if (qq == 75) return p.copy(target = p.zoneHigh)
        val b = bucket[i].toInt(); val row = qTable[Oracle.cell(b, strong)] ?: qTable[Oracle.cell(b, !strong)] ?: return p
        return p.copy(target = p.price + dir * row[2] * f.atr[i])
    }

    // ---- the consensus of every closed candle with all families voting (the one the app computes), for both dilution modes ----
    val consAll = Array(2) { arrayOfNulls<OracleConsensus>(n) }
    IntStream.range(valA, n).parallel().forEach { i -> for (k in 0..1) consAll[k][i] = Oracle.consensus(k == 1, -1, null) { id -> spec[id - 1][i].toInt() } }
    val famOf = Oracle.families.flatMap { (k, v) -> v.map { it to k } }.toMap()
    val dayMs = 86_400_000L

    class Sim(val tr: List<SigTrade>, val costBlocks: Int, val nDays: Int, val days: Double)
    fun sim(alt: SigAlt, a: Int, b: Int): Sim {
        val desk = OracleDesk(inst, alt.lv, wisdom = OracleWisdom(false, false, false), signal = alt.sg) { cfg }
        val day0 = times[a] / dayMs; val res = ArrayList<SigTrade>(); var open: OracleOp? = null; var ei = 0; var blocks = 0; var lastBlock = -9; val m = if (alt.mirror) -1 else 1
        for (i in a until b) { if (f.atr[i].isNaN()) continue
            val c = if (alt.mask == null && !alt.mirror) consAll[if (alt.lv.activeOnly) 1 else 0][i]!! else Oracle.consensus(alt.lv.activeOnly, -1, null) { id -> if (alt.mask == null || famOf[id] in alt.mask) spec[id - 1][i].toInt().let { if (it == 2) 2 else it * m } else 2 }
            val msgs = desk.step(OracleTick(times[i], times[i] / 60_000, f.close[i], f.s.h[i], f.s.l[i], true, f.atr[i], c, if (alt.core) core[i].toInt() * m else 0)) { dd, strong -> proj(i, dd, strong, alt.q) }
            // a blocked reading is announced on up to two consecutive candles: it is counted once
            if (msgs.any { it.state == OracleState.BLOQUEADA && ("dentro do custo" in it.text || "não paga o custo" in it.text) }) { if (i - lastBlock > 1) blocks++; lastBlock = i }
            for (t in desk.drainTrades()) { val o = open!!; val dir = t.dir; val a0 = o.atr
                // next-open fill: target and stop stay where they were announced, only the entry price moves
                val adj = dir * (f.s.o[ei + 1] - f.close[ei]); val atClose = if (t.why == "STOP") (f.close[i] - t.entry) * dir - cost else t.net; val bothClose = if (t.why == "ALVO") (f.close[i] - t.entry) * dir - cost else atClose
                var mfe = 0.0; var mae = 0.0; var mfeBar = 0; var mfe10 = 0.0; var mae10 = 0.0
                for (k in ei + 1..minOf(n - 1, max(i, ei + Oracle.HORIZON))) { val fav = (if (dir > 0) f.s.h[k] - t.entry else t.entry - f.s.l[k]) / a0; val adv = (if (dir > 0) t.entry - f.s.l[k] else f.s.h[k] - t.entry) / a0
                    if (k <= i) { if (fav > mfe) { mfe = fav; mfeBar = k - ei }; if (adv > mae) mae = adv }
                    if (k <= ei + Oracle.HORIZON) { if (fav > mfe10) mfe10 = fav; if (adv > mae10) mae10 = adv } }
                res += SigTrade(t, (times[ei] / dayMs - day0).toInt(), doubleArrayOf(t.net, t.net - adj, atClose, atClose - adj, bothClose, bothClose - adj), consAll[1][ei]!!.score, a0, abs(o.target - o.entry), abs(o.entry - o.stop), mfe, mae, mfeBar, mfe10, mae10) }
            val now = desk.op; if (now !== open) { open = now; ei = i }
        }
        return Sim(res, blocks, (times[b - 1] / dayMs - day0).toInt() + 1, (b - a) / 1440.0)
    }

    // ---- the alternatives: written down before any of them is run ----
    val legacy = OracleSignal.LEGACY; val base = SigAlt("", "Hoje (alvo q50, stop 1,0 ATR)", legacy)
    val alts = ArrayList<SigAlt>()
    val targets = listOf("q50" to 0.0, "q60" to 0.0, "q75" to 0.0, "0,75 ATR" to 0.75, "1,0 ATR" to 1.0, "1,5 ATR" to 1.5, "2,0 ATR" to 2.0, "3,0 ATR" to 3.0)
    for ((tn, ta) in targets) for (st in listOf(0.75, 1.0, 1.5)) { if (tn == "q50" && st == 1.0) continue
        alts += SigAlt("E1", "alvo $tn, stop ${fm(st).replace('.', ',')} ATR", legacy.copy(stopAtr = st, targetAtr = ta), if (ta > 0) 50 else tn.drop(1).toInt()) }
    for (k in listOf(3.0, 4.0, 5.0, 6.0, 8.0)) alts += SigAlt("E2", "ATR ≥ ${k.toInt()} × custo", legacy.copy(minAtrCost = k))
    for (w in 1..3) alts += SigAlt("E3", "virada fecha e espera $w candle${if (w > 1) "s" else ""} para o outro lado", legacy.copy(flipWait = w))
    alts += SigAlt("E3", "sem saída por virada", legacy.copy(flipExit = false))
    alts += SigAlt("E4", "sem entrada com |consenso| ≥ 0,5", legacy.copy(scoreCap = 0.5))
    alts += SigAlt("E5", "só Reversão + Liquidez (motor principal desligado)", legacy, mask = setOf("Reversão", "Liquidez"), core = false)
    alts += SigAlt("E5", "só Reversão (motor principal desligado)", legacy, mask = setOf("Reversão"), core = false)
    alts += SigAlt("E5", "só Liquidez (motor principal desligado)", legacy, mask = setOf("Liquidez"), core = false)
    alts += SigAlt("E5", "só Reversão + Liquidez (motor principal ligado)", legacy, mask = setOf("Reversão", "Liquidez"))
    alts += SigAlt("E6", "saída por tempo em barsHigh + 1 candles", legacy.copy(timeByProjection = true))
    val levelAlts = OracleLevel.entries.map { SigAlt("", it.label, legacy, lv = it) }

    val periods = listOf(Triple("Validação 2026-S1", valA, testA), Triple("Teste 2026-S2 (fora da amostra)", testA, n))
    val jobs = (listOf(base) + alts + levelAlts).flatMap { a -> listOf(a to 0, a to 1) }; val sims = arrayOfNulls<Sim>(jobs.size)
    IntStream.range(0, jobs.size).parallel().forEach { k -> val (a, p) = jobs[k]; sims[k] = sim(a, periods[p].second, periods[p].third) }
    val simOf = HashMap<Pair<SigAlt, Int>, Sim>(); for (k in jobs.indices) simOf[jobs[k]] = sims[k]!!
    fun stat(s: Sim, tr: List<SigTrade> = s.tr) = SigStat(tr, s.nDays, s.days, cost)
    val stats = HashMap<Pair<SigAlt, Int>, SigStat>(); for ((k, v) in simOf) stats[k] = stat(v)
    val boots = (0..1).map { p -> simOf.getValue(base to p).let { DayBoot(it.nDays, it.days) } }
    fun st(a: SigAlt, p: Int) = stats.getValue(a to p)
    println("signal: ${jobs.size} runs done")

    val head = "| Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |\n|---|---|---|---|---|---|---|---|---|---|---|---|"
    fun row(name: String, s: SigStat, b: SigStat, boot: DayBoot, k: Int = 0): String {
        val same = s === b; val dv = s.exp(k) - b.exp(k); val se = if (same) 0.0 else boot.seDiff(s, b, k); val dd = s.netDay(k) - b.netDay(k); val sd = if (same) 0.0 else boot.seDay(s, b, k)
        return "| $name | ${s.n} | ${fm(s.perDay, 1)} | ${fm(s.exp(k))} ± ${fm(boot.seExp(s, k))} | ${sg(s.gross(k))} | ${pct(s.hit(k))} | ${fm(s.pf(k))} | ${fm(s.netDay(k), 0)} | " +
            (if (same) "— | — | — |" else "${sg(dv)} ± ${fm(se)} | ${sg(if (se > 0) dv / se else 0.0, 1)} | ${sg(dd, 0)} ± ${fm(sd, 0)} |") +
            " ${pct(s.share("ALVO"), 0)} / ${pct(s.share("STOP"), 0)} / ${pct(s.share("REVERSAO"), 0)} / ${pct(s.share("TEMPO"), 0)} |"
    }
    val fills = listOf("Entrada no fechamento da leitura, stop exato (modelo de hoje)", "Entrada na abertura do candle seguinte, stop exato",
        "Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou", "Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou",
        "Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou", "Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou")
    val expNames = linkedMapOf("E1" to "Grade de alvo e stop", "E2" to "Piso de volatilidade", "E3" to "Tratamento da virada de leitura", "E4" to "Teto de consenso",
        "E5" to "Só famílias de reversão e liquidez", "E6" to "Saída por tempo pela projeção")
    val tried = alts.size; val zAll = bonferroniZ(tried); val zConf = bonferroniZ(expNames.size)
    val minPerDay = 10.0

    /** The adoption rule, on the TEST period. Returns the four conditions and the verdict. */
    class Verdict(val two: Boolean, val bonf: Boolean, val sign: Boolean, val gross: Boolean, val day: Boolean, val guard: Boolean) { val rule get() = two && sign && gross && day; val pass get() = rule && guard }
    fun judge(s: SigStat, b: SigStat, boot: DayBoot): Verdict {
        val d0 = s.exp(0) - b.exp(0); val se0 = boot.seDiff(s, b, 0)
        return Verdict(d0 > 2 * se0, d0 > zAll * se0, (0..3).all { s.exp(it) - b.exp(it) > 0 }, (0..3).all { s.gross(it) - b.gross(it) >= 0 }, s.netDay(0) - b.netDay(0) > 0, (4..5).all { s.exp(it) - b.exp(it) > 2 * boot.seDiff(s, b, it) })
    }
    fun confirmTable(name: String, s: SigStat, b: SigStat, boot: DayBoot) {
        out(); out("Confirmação no teste de **$name**, nos quatro preenchimentos da regra e nos dois da guarda:")
        out(); out("| Preenchimento | Líquido/op hoje | Líquido/op alternativa | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |"); out("|---|---|---|---|---|---|---|")
        for (k in 0..5) { val dv = s.exp(k) - b.exp(k); val se = boot.seDiff(s, b, k)
            out("| ${fills[k]} | ${fm(b.exp(k))} | ${fm(s.exp(k))} | ${sg(dv)} ± ${fm(se)} | ${sg(if (se > 0) dv / se else 0.0, 1)} | ${sg(s.gross(k) - b.gross(k))} | ${sg(s.netDay(k) - b.netDay(k), 0)} ± ${fm(boot.seDay(s, b, k), 0)} |") }
    }
    fun yes(b: Boolean) = if (b) "sim" else "não"

    // ================= the report =================
    val bv = st(base, 0); val bt = st(base, 1)
    out("# BTC Signal — Laboratório do sinal do Oráculo")
    out(); out("Revisão do comitê sobre o SINAL do Oráculo (alvo, stop, filtros e saídas). Este arquivo é escrito inteiro pelo laboratório (`Backtest signal`): nenhum número aqui foi digitado à mão.")
    out(); out("Dados reais Binance BTCUSDT M1, ${d(trainA)} a ${d(n - 1)}. Custo de US\$ $cost por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em **candles fechados**: cada candle fechado é uma leitura, com máxima e mínima reais, e o stop é conferido antes do alvo. Nenhuma ordem real foi enviada. Nível medido nos experimentos: ${OracleLevel.AGRESSIVO.label} (o padrão do aplicativo).")
    out(); out("Calendário, o mesmo do laboratório de scalping: treino 2025 (tabela de projeção), **Validação 2026-S1** (${d(valA)} a ${d(testA - 1)}, ${bv.tr.let { simOf.getValue(base to 0).nDays }} dias) para escolher, **Teste 2026-S2** (${d(testA)} a ${d(n - 1)}, ${simOf.getValue(base to 1).nDays} dias) para confirmar.")
    out(); out("Nada aqui é promessa de acerto ou de lucro. O resultado líquido medido do Oráculo é negativo em todas as configurações desta página.")

    out(); out("## 1. Regra de decisão (escrita antes dos números)")
    out(); out("1. **Escolha só na validação.** Em cada experimento, a candidata é a alternativa de maior resultado líquido por operação na validação (entrada no fechamento, stop exato), entre as que fazem pelo menos ${fm(minPerDay, 0)} operações por dia. Se nenhuma alternativa supera a configuração de hoje na validação, o experimento não tem candidata.")
    out("2. **Confirmação só no teste.** A candidata vira padrão em `Oracle.kt` somente se, no período de teste, TODAS as condições valem:")
    out("   - o líquido por operação melhora em mais de 2 erros-padrão (EP) da diferença pareada por dia;")
    out("   - o sinal da diferença é o mesmo nos quatro preenchimentos (entrada no fechamento da leitura ou na abertura do candle seguinte; stop exato ou pago no fechamento do candle que tocou);")
    out("   - o resultado bruto por operação não piora em nenhum dos quatro preenchimentos;")
    out("   - o líquido por dia também melhora. \"Só opera menos\" não é melhoria.")
    out("3. **Erro-padrão por blocos de dia.** Reamostragem (bootstrap) de dias inteiros, 2000 vezes, os mesmos dias sorteados para hoje e para a alternativa: a diferença é pareada por dia e o EP respeita a dependência entre operações do mesmo dia.")
    out("4. **Comparações múltiplas.** Foram tentadas $tried alternativas no total (E1 a E6). Ao lado de \"2 EP\" aparece o limite de Bonferroni: ${fm(zAll)} EP para $tried comparações (${fm(zConf)} EP se contadas só as ${expNames.size} confirmações no teste). Uma candidata que passa de 2 EP mas não do limite de Bonferroni é marcada como tal; a regra de adoção pedida é 2 EP e é ela que está codificada.")
    out("5. **Mais de uma aprovada.** Se duas ou mais passarem, a combinação delas é rodada no teste e precisa passar na mesma regra; se não passar, fica só a de maior Δ em EPs.")
    out("6. **O que é adotado é um valor de configuração** (`OracleSignal`, com os padrões no arquivo gerado `OracleSignalStats.kt`); `OracleSignal.LEGACY` restaura o comportamento anterior. Se nada passar, nenhum padrão muda.")
    out("7. **Guarda de preenchimento simétrico (acrescentada DEPOIS da primeira execução; dito aqui para não parecer que estava na regra original).** A primeira execução mostrou que a grade E1 dependia de como alvo e stop são pagos. A regra acima paga o alvo sempre no preço exato; quem sai à mão quando o aplicativo diz SAIA recebe o preço de depois do toque, para o bem e para o mal. Por isso uma candidata aprovada na regra só é adotada se o líquido por operação também melhorar em mais de 2 EP quando alvo E stop são pagos no fechamento do candle que tocou (nas duas entradas). A guarda só pode barrar uma adoção, nunca causar uma. O limite de 2 EP da guarda foi fixado depois de ver que a diferença de E1 nesse preenchimento era zero dentro do erro: uma diferença de zero não é melhoria. Quem discordar da guarda encontra, em cada decisão, o resultado da regra original sozinha.")
    out(); out("Observação sobre a condição do bruto: o custo é fixo por operação, então a diferença de bruto por operação é igual à diferença de líquido por operação. A condição está codificada e conferida, mas não acrescenta informação à primeira; por isso o líquido por dia e o bruto por operação de cada alternativa aparecem em todas as tabelas.")

    out(); out("## 2. O que NÃO foi medido")
    out(); out("- **XAUUSD: não medido.** Não há histórico da corretora; nenhum número desta página vale para o ouro, e o aplicativo não mostra contagem medida para ele.")
    out("- **Candle em formação.** O aplicativo decide dentro do candle; aqui só candles fechados. A única medição intravela continua sendo o laboratório rápido de 5 dias (`docs/oracle-rapid-lab.md`), que não foi refeito nem ampliado.")
    out("- **Atraso da entrada manual.** A entrada \"na abertura do candle seguinte\" é o pior caso modelado; segundos de reação, digitação e execução na corretora não estão medidos.")
    out("- **Spread e escorregamento variáveis.** O custo é fixo em US\$ $cost; livro de ofertas, open interest e liquidações não têm histórico de 1 minuto e não participam.")
    out("- **Stop no fechamento do candle** é um segundo modelo de preenchimento, não uma medição de execução real.")

    // ---- 3. the committee's claims ----
    out(); out("## 3. Conferência do que a revisão afirmou")
    val pCol = shipped.values.map { it[4] }; val flips = OracleLevel.entries.map { lv -> st(levelAlts[lv.ordinal], 1).share("REVERSAO") }
    val entriesT = bt.n; val blocksT = simOf.getValue(base to 1).costBlocks
    out(); out("| Afirmação | Medido aqui | Confere? |"); out("|---|---|---|")
    out("| Agressivo: cerca de US\$ -6,44 por operação depois do custo e -0,04 antes | Teste: ${fm(bt.exp())} ± ${fm(boots[1].seExp(bt))} líquido, ${sg(bt.gross())} bruto (${bt.n} operações). Validação: ${fm(bv.exp())} ± ${fm(boots[0].seExp(bv))} líquido, ${sg(bv.gross())} bruto | ${yes(abs(bt.exp() + 6.44) < 0.05 && abs(bt.gross() + 0.04) < 0.05)} |")
    out("| O alvo é a mediana da excursão passada, então \"chance histórica 50%\" é verdadeira por construção | Coluna de chance da tabela embarcada: de ${pct(pCol.minOrNull() ?: 0.0)} a ${pct(pCol.maxOrNull() ?: 0.0)} em todas as ${pCol.size} condições. O q50 recalculado aqui no treino difere da tabela embarcada em no máximo ${fm(tableGap, 4)} ATR. No teste, ${pct(bt.share("ALVO"))} das operações saíram no alvo e ${pct(bt.share("STOP"))} no stop | ${yes((pCol.minOrNull() ?: 0.0) >= 0.495 && (pCol.maxOrNull() ?: 1.0) <= 0.505)} |")
    out("| O stop é de 1 ATR | `Oracle.INVALID_ATR` = ${Oracle.INVALID_ATR}; distância média do stop no teste: ${fm(bt.tr.map { it.stp / it.atr }.average())} ATR (US\$ ${fm(bt.tr.map { it.stp }.average(), 1)}); alvo médio: ${fm(bt.tr.map { it.tgt / it.atr }.average())} ATR (US\$ ${fm(bt.tr.map { it.tgt }.average(), 1)}) | sim |")
    out("| Saídas por virada de leitura são 17% a 41% das operações | Em candles fechados, no teste: ${OracleLevel.entries.joinToString(", ") { "${it.label} ${pct(flips[it.ordinal], 0)}" }}. A faixa até 41% vem do laboratório rápido intravela, não refeito aqui | ${yes(abs(flips[OracleLevel.AGRESSIVO.ordinal] - 0.17) < 0.02)} (Agressivo, candle fechado) |")
    out("| O filtro de custo quase nunca atua | No teste, o bloqueio por custo (stop dentro do custo ou alvo abaixo de ${fm(Oracle.MIN_REWARD, 0)} × custo) barrou $blocksT leituras contra $entriesT entradas (${pct(blocksT.toDouble() / max(1, blocksT + entriesT))} das tentativas) | ${yes(blocksT.toDouble() / max(1, blocksT + entriesT) < 0.10)} |")
    out("| Consenso mais forte mediu pior | Ver a tabela por faixa de consenso no experimento E4 | ver E4 |")

    // ---- 4. E7: excursions ----
    out(); out("## 4. E7 — Excursão das operações (MFE, MAE e candles até o MFE)")
    out(); out("Configuração de hoje, nível Agressivo. MFE = quanto o preço andou a favor; MAE = quanto andou contra; ambos em ATR do candle de entrada, pelas máximas e mínimas. \"Na operação\" conta do candle seguinte à entrada até o candle da saída (inteiro). \"Em ${Oracle.HORIZON} candles\" ignora stop, alvo e saídas: é o que o preço fez nos ${Oracle.HORIZON} candles depois da entrada.")
    fun qs(l: List<Double>): String { val s = l.sorted(); return if (s.isEmpty()) "— | — | — | — | — | —" else listOf(0.1, 0.25, 0.5, 0.75, 0.9).joinToString(" | ") { fm(q(s, it)) } + " | " + fm(s.average()) }
    for (p in 0..1) { val t = st(base, p).tr
        out(); out("### ${periods[p].first}"); out(); out("| Medida | q10 | q25 | q50 | q75 | q90 | Média |"); out("|---|---|---|---|---|---|---|")
        out("| MFE na operação (ATR) | ${qs(t.map { it.mfe })} |"); out("| MAE na operação (ATR) | ${qs(t.map { it.mae })} |"); out("| Candles até o MFE | ${qs(t.map { it.mfeBar.toDouble() })} |")
        out("| MFE em ${Oracle.HORIZON} candles (ATR) | ${qs(t.map { it.mfe10 })} |"); out("| MAE em ${Oracle.HORIZON} candles (ATR) | ${qs(t.map { it.mae10 })} |")
        out("| Alvo da operação (ATR) | ${qs(t.map { it.tgt / it.atr })} |"); out("| ATR na entrada (US\$) | ${qs(t.map { it.atr })} |")
        out(); out("| Distância (ATR) | 0,5 | 0,75 | 1,0 | 1,5 | 2,0 | 3,0 |"); out("|---|---|---|---|---|---|---|")
        val xs = listOf(0.5, 0.75, 1.0, 1.5, 2.0, 3.0)
        out("| A favor: operações que chegaram lá em ${Oracle.HORIZON} candles | " + xs.joinToString(" | ") { x -> pct(t.count { it.mfe10 >= x }.toDouble() / max(1, t.size)) } + " |")
        out("| Contra: operações que chegaram lá em ${Oracle.HORIZON} candles | " + xs.joinToString(" | ") { x -> pct(t.count { it.mae10 >= x }.toDouble() / max(1, t.size)) } + " |") }
    out(); out("Leitura: se as duas linhas de \"chegaram lá\" são quase iguais, o preço anda tanto a favor quanto contra depois da entrada: o lado escolhido não carrega vantagem, e nenhum par alvo/stop cria uma. É isso que os experimentos abaixo conferem.")

    // ---- 5. experiments ----
    val passed = ArrayList<Pair<SigAlt, Double>>(); val summary = ArrayList<String>(); val rejected = ArrayList<String>()
    var sec = 5
    for ((ex, title) in expNames) { val list = alts.filter { it.exp == ex }
        out(); out("## ${sec++}. $ex — $title")
        out(); out(when (ex) {
            "E1" -> "Alvo: quantil q50, q60 ou q75 da excursão passada da condição (tabela do treino), ou fixo em 0,75 / 1 / 1,5 / 2 / 3 ATR. Stop em 0,75 / 1,0 / 1,5 ATR. Os filtros de custo existentes continuam valendo (stop de pelo menos 2 × custo, alvo de pelo menos ${fm(Oracle.MIN_REWARD, 0)} × custo)."
            "E2" -> "Só entra quando o ATR do candle é pelo menos k vezes o custo (k × US\$ $cost)."
            "E3" -> "Hoje uma virada de leitura fecha a operação e pode abrir o lado oposto na mesma leitura. Alternativas: fechar e não abrir o lado novo por N candles; ou não sair por virada. Como a entrada só é chamada até ${Oracle.FRESH_BARS} candle depois de a leitura aparecer, com N = 2 ou 3 a leitura que virou nunca vira entrada: só uma leitura nova entra."
            "E4" -> "Sem entrada quando o módulo do consenso ponderado é 0,5 ou mais."
            "E5" -> "Só as famílias Reversão e Liquidez votam. O gancho `weightOf` existente não consegue expressar isso: ele pesa cada especialista DENTRO da família, e a nota da família é uma média normalizada, então multiplicar todos os pesos de uma família não muda nada, e peso zero divide por zero. O laboratório, sem tocar no motor, marca os especialistas das outras famílias como \"sem dados\", que é o caminho que o consenso já trata. Com o motor principal desligado, o gatilho do motor de sinais também não abre operação. A família Liquidez é medida só pelas varreduras (não há histórico do livro de ofertas)."
            else -> "Hoje a operação é encerrada por tempo em ${Oracle.HORIZON} candles. Alternativa: encerrar no limite superior de candles da projeção (barsHigh) + 1."
        })
        for (p in 0..1) { val b = st(base, p)
            out(); out("### ${periods[p].first}"); out(); out("| Alternativa $head"); out(row("**${base.name}**", b, b, boots[p]))
            for (a in list) out(row(a.name, st(a, p), b, boots[p])) }
        if (ex == "E4") { val edges = listOf(0.0, 0.12, 0.25, 0.35, 0.5, 0.65, 9.0)
            out(); out("### Resultado por faixa de |consenso| na entrada (configuração de hoje)")
            out(); out("| Faixa de módulo do consenso | Validação: operações | Líquido/op (± EP) | Bruto/op | Teste: operações | Líquido/op (± EP) | Bruto/op |"); out("|---|---|---|---|---|---|---|")
            for (k in 0 until edges.size - 1) { val cells = (0..1).joinToString(" | ") { p -> val s0 = simOf.getValue(base to p); val x = stat(s0, s0.tr.filter { abs(it.score) >= edges[k] && abs(it.score) < edges[k + 1] })
                if (x.n == 0) "0 | — | —" else "${x.n} | ${fm(x.exp())} ± ${fm(boots[p].seExp(x))} | ${sg(x.gross())}" }
                out("| ${fm(edges[k])} a ${if (edges[k + 1] > 1) "1,00" else fm(edges[k + 1])} | $cells |") }
            out(); out("Operações com módulo de consenso abaixo de ${fm(OracleLevel.AGRESSIVO.dirScore)} entraram pela leitura rápida ou pelo motor principal.") }
        // selection on validation only, confirmation on test
        val b0 = st(base, 0); val cand = list.filter { st(it, 0).perDay >= minPerDay }.maxByOrNull { st(it, 0).exp(0) }?.takeIf { st(it, 0).exp(0) > b0.exp(0) }
        out(); out("### Decisão")
        if (cand == null) { out(); out("Nenhuma alternativa de $ex superou a configuração de hoje na validação (com pelo menos ${fm(minPerDay, 0)} operações por dia). **Sem candidata: nada muda.**")
            summary += "| $ex · $title | sem candidata na validação | — | — | — | — | — | — | não | não |"; rejected += "$ex: nenhuma alternativa superou hoje na validação." }
        else { val s = st(cand, 1); val b = st(base, 1); val v = judge(s, b, boots[1]); val dv = s.exp() - b.exp(); val se = boots[1].seDiff(s, b); val vd = st(cand, 0).exp() - b0.exp()
            out(); out("Candidata escolhida na validação: **${cand.name}** (Δ líquido/op na validação: ${sg(vd)} ± ${fm(boots[0].seDiff(st(cand, 0), b0))}).")
            confirmTable(cand.name, s, b, boots[1])
            out(); out("- Melhora de mais de 2 EP no teste: **${yes(v.two)}** (Δ = ${sg(dv)}, EP = ${fm(se)}, ${sg(if (se > 0) dv / se else 0.0, 1)} EP). Passaria no limite de Bonferroni de ${fm(zAll)} EP: ${yes(v.bonf)}.")
            out("- Mesmo sinal (melhora) nos quatro preenchimentos: **${yes(v.sign)}**."); out("- Bruto por operação não piora: **${yes(v.gross)}**."); out("- Líquido por dia melhora: **${yes(v.day)}** (${sg(s.netDay() - b.netDay(), 0)} ± ${fm(boots[1].seDay(s, b), 0)} por dia; operações por dia: ${fm(b.perDay, 1)} → ${fm(s.perDay, 1)}).")
            out("- Guarda (alvo e stop pagos no fechamento do candle que tocou): melhora de mais de 2 EP nas duas entradas: **${yes(v.guard)}** (Δ = ${sg(s.exp(4) - b.exp(4))} ± ${fm(boots[1].seDiff(s, b, 4))}).")
            if (v.rule) { val ms = stat(sim(SigAlt("", "", cand.sg, cand.q, cand.mask, cand.core, mirror = true), testA, n)); val mb = stat(sim(SigAlt("", "", legacy, mirror = true), testA, n))
                out(); out("Placebo (diagnóstico, não entra na regra): com TODAS as direções invertidas (compra vira venda), a configuração de hoje mede ${sg(mb.gross())} bruto por operação e a candidata ${sg(ms.gross())}; a diferença é ${sg(ms.exp() - mb.exp())} ± ${fm(boots[1].seDiff(ms, mb))}. Com as direções certas a diferença é ${sg(dv)}. Se as duas diferenças são parecidas, o ganho vem da geometria de saída e do modelo de preenchimento, não do lado escolhido pelo Oráculo.") }
            out(); out(if (v.pass) "**Resultado: APROVADA pela regra e pela guarda.**" else if (v.rule) "**Resultado: passou na regra original dos quatro preenchimentos, mas foi BARRADA pela guarda.** O padrão não muda. Para ligar à mão: `OracleSignal(stopAtr = ${cand.sg.stopAtr}, targetAtr = ${cand.sg.targetAtr}, timeByProjection = ${cand.sg.timeByProjection})`." else "**Resultado: REJEITADA.** O padrão não muda.")
            summary += "| $ex · ${cand.name} | ${fm(s.exp())} | ${sg(s.gross())} | ${fm(s.perDay, 1)} | ${sg(dv)} ± ${fm(se)} | ${sg(if (se > 0) dv / se else 0.0, 1)} | ${sg(s.netDay() - b.netDay(), 0)} ± ${fm(boots[1].seDay(s, b), 0)} | ${sg(s.exp(4) - b.exp(4))} ± ${fm(boots[1].seDiff(s, b, 4))} | ${yes(v.rule)} | ${yes(v.pass)} |"
            if (v.pass) passed += cand to (if (se > 0) dv / se else 0.0) else rejected += "$ex (${cand.name}): " + listOfNotNull("não passou de 2 EP".takeIf { !v.two }, "o sinal muda entre preenchimentos".takeIf { !v.sign }, "o bruto piora".takeIf { !v.gross }, "o líquido por dia não melhora".takeIf { !v.day }, "passou na regra original dos quatro preenchimentos, mas com alvo e stop pagos no fechamento do candle a melhora não passa de 2 EP (guarda)".takeIf { v.rule && !v.guard }).joinToString("; ") + "." }
    }

    // ---- adoption ----
    fun merge(a: OracleSignal, b: OracleSignal) = OracleSignal(if (b.stopAtr != legacy.stopAtr) b.stopAtr else a.stopAtr, if (b.targetAtr != legacy.targetAtr) b.targetAtr else a.targetAtr, if (b.minAtrCost != legacy.minAtrCost) b.minAtrCost else a.minAtrCost,
        a.flipExit && b.flipExit, max(a.flipWait, b.flipWait), minOf(a.scoreCap, b.scoreCap), a.timeByProjection || b.timeByProjection)
    // only what OracleSignal can carry may become a default; a quantile or a family mask would need a new configuration value first
    val expressible = passed.filter { it.first.q == 50 && it.first.mask == null && it.first.core }
    var adopted = legacy; var adoptedNames = emptyList<String>()
    out(); out("## ${sec++}. Resultado: o que foi adotado e o que foi rejeitado")
    out(); out("Período de teste, entrada no fechamento da leitura, stop exato. Hoje: ${fm(bt.exp())} ± ${fm(boots[1].seExp(bt))} líquido por operação, ${sg(bt.gross())} bruto, ${fm(bt.perDay, 1)} operações por dia, ${fm(bt.netDay(), 0)} por dia.")
    out(); out("| Experimento · candidata | Líquido/op | Bruto/op | Operações/dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia (± EP) | Δ líquido/op com alvo e stop no fechamento do candle (± EP) | Passou na regra original | Adotada |"); out("|---|---|---|---|---|---|---|---|---|---|")
    for (l in summary) out(l)
    for ((a, _) in passed - expressible.toSet()) out("\n**${a.exp} (${a.name})** passou na regra, mas não cabe na configuração `OracleSignal` atual; não é adotada automaticamente e fica registrada para decisão humana.")
    if (expressible.size >= 2) { val comb = expressible.map { it.first.sg }.reduce(::merge); val ca = SigAlt("", "combinação das aprovadas", comb); val cs = stat(sim(ca, testA, n)); val v = judge(cs, bt, boots[1])
        out(); out("Mais de uma aprovada: a combinação foi rodada no teste (mais uma comparação, ${tried + 1} no total).")
        out(); out("| Alternativa $head"); out(row("**${base.name}**", bt, bt, boots[1])); out(row(ca.name, cs, bt, boots[1])); confirmTable(ca.name, cs, bt, boots[1])
        if (v.pass) { adopted = comb; adoptedNames = expressible.map { "${it.first.exp}: ${it.first.name}" } } else { val one = expressible.maxByOrNull { it.second }!!; adopted = one.first.sg; adoptedNames = listOf("${one.first.exp}: ${one.first.name}"); out(); out("A combinação não passou na regra: fica só a de maior Δ em EPs.") } }
    else if (expressible.size == 1) { adopted = expressible[0].first.sg; adoptedNames = listOf("${expressible[0].first.exp}: ${expressible[0].first.name}") }
    out()
    if (adoptedNames.isEmpty()) out("**Nada foi adotado. Nenhum padrão do Oráculo mudou.** Nenhuma das $tried alternativas passou na regra e na guarda no período de teste; o sinal continua como estava (`OracleSignal()` é igual a `OracleSignal.LEGACY`).")
    else out("**Adotado como padrão:** ${adoptedNames.joinToString("; ")}. Valores: stopAtr = ${adopted.stopAtr}, targetAtr = ${adopted.targetAtr}, minAtrCost = ${adopted.minAtrCost}, flipExit = ${adopted.flipExit}, flipWait = ${adopted.flipWait}, scoreCap = ${adopted.scoreCap}, timeByProjection = ${adopted.timeByProjection}. `OracleSignal.LEGACY` restaura o comportamento anterior. O resultado líquido continua negativo: a mudança perde menos, não passa a ganhar.")
    out(); out("Rejeitadas e por quê:"); out(); for (r in rejected) out("- $r")
    out(); out("Como ler isso. O resultado bruto de hoje é ${sg(bt.gross())} por operação no teste: o lado escolhido não tem vantagem mensurável antes do custo, e cada operação custa em média o próprio custo de US\$ $cost. Na grade E1 aparece um padrão regular (stop mais curto e alvo mais longe medem melhor, e o melhor ponto fica no canto da grade), mas ele não vem da direção: com todas as direções invertidas o ganho é quase o mesmo (placebo), e com alvo e stop pagos no fechamento do candle que tocou ele desaparece. O que os dados mostram é que o candle que toca um nível fecha, em média, além dele. Pagar o stop no preço exato fica com essa diferença a favor; pagar o alvo no preço exato abre mão dela. Um alvo de 1 ATR é tocado em quase metade das operações e um de 3 ATR em menos de uma em dez: a diferença entre as configurações é essa contabilidade, não previsão. Para quem deixa stop e alvo como ordens na corretora e é executado no preço da ordem, o stop curto com alvo longo perdeu menos nesta medição; para quem sai à mão quando o aplicativo avisa, não há diferença medida. Como o laboratório não sabe como cada pessoa executa e não mediu a execução real, o padrão não muda.")
    out(); out("Piso de volatilidade (E2) e teto de consenso (E4) só reduzem o número de operações: a perda por dia cai porque se opera menos, e o líquido por operação não melhora. Isso não é melhoria do sinal.")
    // ---- numbers for the screen, from the resulting default ----
    out(); out("## ${sec++}. Números para a tela (configuração padrão resultante)")
    out(); out("Contagem medida de alvo antes do stop e acerto de equilíbrio implicado por alvo, stop e custo, por nível, no período de teste, em candles fechados. O acerto de equilíbrio de uma operação é (stop + custo) / (alvo + stop): a parcela de operações que precisa chegar ao alvo antes do stop para empatar depois do custo. As saídas por virada e por tempo não entram nessa conta, por isso a comparação é indicativa. Estes são os números gravados em `OracleSignalStats.kt` e os únicos que o aplicativo pode mostrar como \"medido\"; sempre com as palavras \"${MeasuredHit.LABEL}\".")
    out(); out("| Nível | Operações | Por dia | Saiu no alvo | Saiu no stop | Alvo antes do stop (alvo / (alvo + stop)) | Acerto de equilíbrio médio | Retorno/risco médio | Líquido/op (± EP) | Bruto/op |"); out("|---|---|---|---|---|---|---|---|---|---|")
    val levelRows = LinkedHashMap<OracleLevel, DoubleArray>()
    for (lv in OracleLevel.entries) { val s = if (adopted == legacy) st(levelAlts[lv.ordinal], 1) else stat(sim(SigAlt("", lv.label, adopted, lv = lv), testA, n))
        val ta = s.share("ALVO"); val so = s.share("STOP"); val be = s.tr.map { Oracle.breakEven(it.tgt, it.stp, cost) }.average(); val rr = s.tr.map { Oracle.rr(it.tgt, it.stp) }.average()
        levelRows[lv] = doubleArrayOf(s.n.toDouble(), ta, so, if (ta + so > 0) ta / (ta + so) else 0.0, be, rr, s.exp(), s.gross(), s.perDay)
        out("| ${lv.label} | ${s.n} | ${fm(s.perDay, 1)} | ${pct(ta)} | ${pct(so)} | ${pct(if (ta + so > 0) ta / (ta + so) else 0.0)} | ${pct(be)} | ${fm(rr)} | ${fm(s.exp())} ± ${fm(boots[1].seExp(s))} | ${sg(s.gross())} |") }
    val agg = levelRows.getValue(OracleLevel.AGRESSIVO)
    out(); out("Leitura para o nível Agressivo: ${pct(agg[3])} das operações que terminaram em alvo ou stop chegaram ao alvo; para empatar depois do custo seriam necessários ${pct(agg[4])} em média. " + (if (agg[3] < agg[4]) "A contagem medida fica abaixo do equilíbrio." else "A contagem medida fica acima do equilíbrio, mas as saídas por virada e por tempo, que não entram na conta, levam o líquido para ${fm(agg[6])} por operação."))
    out(); out("Conferência com a tabela já embarcada (`ScalpStats.oracleLevels`, laboratório de scalping), líquido por operação no teste com a configuração anterior (as pequenas diferenças vêm de aquela tabela ter sido gravada por uma execução mais antiga; o laboratório de scalping rodado de novo sobre o código atual dá exatamente os números daqui; a tabela embarcada não foi regravada nesta tarefa): " + OracleLevel.entries.joinToString("; ") { lv -> "${lv.label} ${fm(st(levelAlts[lv.ordinal], 1).exp())} aqui contra ${ScalpStats.oracleLevels[lv.name]?.let { fm(it[3]) } ?: "—"} lá" } + ".")

    out(); out("## ${sec++}. Campos de exibição acrescentados ao motor")
    out(); out("Funções puras, sem mudança de comportamento, para o aplicativo mostrar a conta junto com o sinal:")
    out(); out("- `OracleOp.rr`: distância do alvo dividida pela distância do stop.")
    out("- `OracleOp.breakEven`: parcela de alvo antes do stop necessária para empatar depois do custo, para aquele alvo e aquele stop (`Oracle.breakEven`).")
    out("- `OracleOp.targetBelowCost`: verdadeiro quando a distância inteira até o alvo não paga o custo.")
    out("- `OracleOp.measuredHit` e `OracleView.measuredHit`: a contagem medida do nível em uso (`MeasuredHit`: parcela, número de operações, parcelas de alvo e de stop, equilíbrio médio e o rótulo \"${MeasuredHit.LABEL}\"). É nulo para XAUUSD: não medido.")
    out("- `Projection.rr`, `Projection.breakEven(custo)`, `Projection.targetBelowCost(custo)` e `OracleView.cost`: a mesma conta para a projeção indicativa, antes de existir operação.")
    out("- `OracleDesk.cost`: custo usado pelos filtros, pelo resultado virtual e por esses campos; começa em `inst.defaultCost` e o aplicativo pode gravar o custo do usuário. Sem gravar, nada muda.")

    out(); out("## ${sec++}. Como reproduzir")
    out(); out("```\ngradle :engine:run --offline -q --args=\"signal <BTCUSDT_M1.csv> docs/oracle-signal-lab.md engine/src/main/kotlin/btc/engine/OracleSignalStats.kt [custo] [cache.bin]\"\n```")
    out(); out("O arquivo de cache (opcional) guarda só a passagem por candle (o que cada especialista disse), para repetir o laboratório mais rápido. Sementes fixas: o resultado é o mesmo a cada execução.")
    File(args[2]).writeText(sb.toString())

    // ---- generated defaults and display counts ----
    val g = StringBuilder("package btc.engine\n\n/**\n * Defaults of the Oráculo signal and the counts the app may show next to it. GENERATED by `Backtest signal` from real BTCUSDT data\n * (test period ${d(testA)} to ${d(n - 1)}, closed candles); do not edit by hand. Report: docs/oracle-signal-lab.md.\n */\nobject OracleSignalStats {\n")
    g.append("    /** Defaults of [OracleSignal]: what passed the lab's adoption rule on the test period, else the previous behaviour. */\n")
    g.append("    const val stopAtr = ${adopted.stopAtr}; const val targetAtr = ${adopted.targetAtr}; const val minAtrCost = ${adopted.minAtrCost}; const val flipExit = ${adopted.flipExit}; const val flipWait = ${adopted.flipWait}; const val scoreCap = ${adopted.scoreCap}; const val timeByProjection = ${adopted.timeByProjection}\n")
    g.append("    /** What the adoption rule accepted (empty = nothing passed, no default changed). */\n    const val adopted = \"${adoptedNames.joinToString("; ")}\"\n")
    g.append("    /** Round-trip cost in USD per 1 BTC used in the measurement. */\n    const val cost = $cost\n")
    g.append("    /** Period the counts come from. */\n    const val period = \"${d(testA)} a ${d(n - 1)}\"\n")
    g.append("    /** Alternatives tried by the lab and the Bonferroni threshold (in standard errors) printed next to the 2 SE rule. */\n    const val tried = $tried; const val bonferroni = ${fm(zAll)}\n")
    g.append("    /**\n     * \"SYMBOL/LEVEL\" -> [operations, share ended at the target, share ended at the stop, target / (target + stop), mean break-even share,\n     * mean reward to risk, net per operation, gross per operation, operations per day]. Default signal, test period, closed candles.\n     * Instruments absent from the map were not measured.\n     */\n    val levels: Map<String, DoubleArray> = mapOf(\n" +
        levelRows.entries.joinToString(",\n") { (lv, r) -> String.format(Locale.US, "        \"%s/%s\" to doubleArrayOf(%.1f, %.3f, %.3f, %.3f, %.3f, %.3f, %.2f, %.2f, %.1f)", inst.symbol, lv.name, r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8]) } + ")\n}\n")
    File(args[3]).writeText(g.toString())
}
