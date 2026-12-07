package btc.engine

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.sqrt

/** Aggregate metrics for a list of simulated trades. */
data class Metrics(
    val trades: Int, val perDay: Double, val winRate: Double, val expectancy: Double, val profitFactor: Double,
    val maxDrawdown: Double, val net: Double, val falseSignals: Int, val avgBars: Double, val exits: Int,
    val late: Int, val early: Int,
) {
    companion object {
        /** [early] = trades closed by the exit engine after which price still ran 1 ATR in favour within 10 bars. */
        fun of(t: List<Trade>, days: Double, early: Int = 0): Metrics {
            var eq = 0.0; var peak = 0.0; var dd = 0.0
            for (x in t) { eq += x.pnlNet; peak = maxOf(peak, eq); dd = maxOf(dd, peak - eq) }
            val gw = t.filter { it.pnlNet > 0 }.sumOf { it.pnlNet }; val gl = -t.filter { it.pnlNet <= 0 }.sumOf { it.pnlNet }
            return Metrics(t.size, t.size / days, if (t.isEmpty()) 0.0 else t.count { it.win } * 100.0 / t.size,
                if (t.isEmpty()) 0.0 else t.sumOf { it.pnlNet } / t.size, if (gl == 0.0) Double.NaN else gw / gl,
                dd, t.sumOf { it.pnlNet }, t.count { it.falseSignal }, if (t.isEmpty()) 0.0 else t.sumOf { it.bars }.toDouble() / t.size,
                t.count { it.reason == "saída" }, t.count { it.late }, early)
        }
        const val HEADER = "| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |"
        const val SEP = "|---|---|---|---|---|---|---|---|---|---|---|---|---|"
    }
    val pf get() = if (profitFactor.isNaN()) 0.0 else profitFactor
    fun row(name: String) = String.format("| %s | %d | %.1f | %.1f%% | %.2f | %.2f | %.0f | %.0f | %d | %d | %d | %d | %.1f |",
        name, trades, perDay, winRate, expectancy, profitFactor, maxDrawdown, net, falseSignals, late, exits, early, avgBars)
}

/** One continuous simulation over [from, to): closed trades plus the bars where each alert fired. */
class SimResult(val trades: List<Trade>, val exitAlerts: LongArray, val attention: LongArray, val reversal: LongArray)

/** Runs the shared [Decider] over bars [from, to) (an open trade is closed at the end). */
fun simulate(f: Features, times: LongArray, from: Int, to: Int, c: EngineConfig): SimResult {
    var st = EngineStateData(); val trades = ArrayList<Trade>()
    val ex = ArrayList<Long>(); val at = ArrayList<Long>(); val rv = ArrayList<Long>(); var prevAtt = false
    for (i in from until to) {
        val s = Decider.step(st, f, i, times, c); st = s.state; s.closed?.let { trades += it }
        if (s.out.exitFired) ex += times[i]
        if (s.out.attention && !prevAtt) at += times[i]; prevAtt = s.out.attention
        if (s.out.reversalFired) rv += times[i]
    }
    st.pos?.let { p ->
        val px = f.close[to - 1]
        trades += Trade(p.dir, p.entryTime, times[to - 1], p.entryPrice, px, p.pnl(px, c.costUsd),
            ((times[to - 1] / 60_000) - p.entryIndex).toInt(), p.grade, p.regime, "fim do período", p.mfe(), p.mae(), p.late)
    }
    return SimResult(trades, ex.toLongArray(), at.toLongArray(), rv.toLongArray())
}

private fun pct(x: DoubleArray, from: Int, to: Int, q: Double): Double {
    val v = (from until to).map { x[it] }.filter { !it.isNaN() }.sorted(); return v[((v.size - 1) * q).toInt()]
}

fun loadCsv(path: String): List<Candle> = File(path).bufferedReader().lineSequence().drop(1).map { line ->
    val p = line.split(',')
    fun d(k: Int) = p.getOrNull(k)?.takeIf { it.isNotEmpty() }?.toDouble() ?: Double.NaN
    Candle(p[0].toLong(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), d(6), d(7), d(8))
}.toList()

/** Vote correlation of two indicators over [sample], using only bars where both have data. */
private fun corr(f: Features, a: Int, b: Int, sample: IntArray): Double {
    var sa = 0.0; var sb = 0.0; var sab = 0.0; var saa = 0.0; var sbb = 0.0; var n = 0
    for (i in sample) {
        if (!f.avail[a][i] || !f.avail[b][i]) continue
        val x = f.votes[a][i].toDouble(); val y = f.votes[b][i].toDouble(); sa += x; sb += y; sab += x * y; saa += x * x; sbb += y * y; n++
    }
    if (n < 1000) return 0.0
    val cv = sab / n - sa / n * sb / n; val va = saa / n - (sa / n) * (sa / n); val vb = sbb / n - (sb / n) * (sb / n)
    return if (va <= 0 || vb <= 0) 0.0 else cv / sqrt(va * vb)
}

/**
 * Usage:
 *   calibrate <csv> <Clusters.kt>          writes the correlation clusters measured on the training year
 *   run <csv> <report.md> [cost]           comparative backtest 36 vs 86
 * CSV: datetime(ms),open,high,low,close,volume,trades,takerBuy,perpClose (last three optional).
 */
fun main(args: Array<String>) {
    if (args[0] == "council") { councilBacktest(args); return }
    if (args[0] == "scalp") { scalpLab(args); return }
    if (args[0] == "rapid") { rapidLab(args); return }
    if (args[0] == "panelexit") { panelExitLab(args); return }
    if (args[0] == "rooms") { roomsLab(args); return }
    if (args[0] == "superrooms") { superRoomsLab(args); return }
    if (args[0] == "minds") { mindsLab(args); return }
    if (args[0] == "coins") { coinsLab(args); return }
    if (args[0] == "signal") { signalLab(args); return }
    if (args[0] == "intel") { intelLab(args); return }
    if (args[0] == "nextcandle") { nextCandleLab(args); return }
    if (args[0] == "board") { boardLab(args); return }
    if (args[0] == "oraclecouncil") { oracleCouncilLab(args); return }
    if (args[0] == "tony") { tonyLab(args); return }
    val t0 = System.currentTimeMillis()
    val candles = loadCsv(args[1])
    val times = LongArray(candles.size) { candles[it].openTime }
    val series = Series(candles)
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) times.size else it }
    val trainA = maxOf(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01"); val end = times.size
    val inds = Indicators.all()
    val f86 = Features(series, inds)
    val sampleStep = maxOf(1, (valA - trainA) / 200_000)
    val trainSample = IntArray((valA - 1 - trainA) / sampleStep) { trainA + it * sampleStep }

    if (args[0] == "calibrate") {
        // union-find over same-group pairs with |r| >= 0.80 on the training year
        val parent = IntArray(inds.size) { it }
        fun find(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; parent[x] = r; return r }
        for (a in inds.indices) for (b in a + 1 until inds.size) {
            if (inds[a].group != inds[b].group) continue
            if (abs(corr(f86, a, b, trainSample)) >= 0.80) parent[find(a)] = find(b)
        }
        val groups = inds.indices.groupBy { find(it) }.values.filter { it.size > 1 }
        val sb = StringBuilder()
        sb.appendLine("package btc.engine\n")
        sb.appendLine("/**\n * Correlation clusters: indicators of the same group whose votes correlate at |r| >= 0.80 on the\n * training period count as ONE vote (their mean), so near-duplicates cannot dominate the consensus.\n * GENERATED by `Backtest calibrate` from real data; do not edit by hand.\n */")
        sb.appendLine("object Clusters {\n    val groups: List<List<String>> = listOf(")
        groups.forEach { g -> sb.appendLine("        listOf(" + g.joinToString { "\"${inds[it].name}\"" } + "),") }
        sb.appendLine("    )\n}")
        File(args[2]).writeText(sb.toString())
        println("clusters: ${groups.size}, indicators inside clusters: ${groups.sumOf { it.size }}")
        return
    }

    val cost = args.getOrNull(3)?.toDouble() ?: 6.4
    val f36 = Features(series, Indicators.original())
    fun days(a: Int, b: Int) = (b - a) / 1440.0
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, times.size - 1)]).toString().take(10)
    fun at(t: Long) = ((t - times[0]) / 60_000).toInt()
    val sb = StringBuilder()
    fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun early(f: Features, t: Trade): Boolean {
        if (t.reason != "saída") return false
        val i = at(t.exitTime); val a = f.atr[i]; if (a.isNaN() || a == 0.0) return false
        for (k in 1..10) { if (i + k >= f.n) break; if ((f.close[i + k] - t.exitPrice) * t.dir >= a) return true }
        return false
    }
    fun metrics(f: Features, tr: List<Trade>, a: Int, b: Int): Metrics {
        val l = tr.filter { it.entryTime >= times[a] && (b >= end || it.entryTime < times[b]) }
        return Metrics.of(l, days(a, b), l.count { early(f, it) })
    }
    fun count(x: LongArray, a: Int, b: Int) = x.count { it >= times[a] && (b >= end || it < times[b]) }

    out("# BTC Signal 3.0 — Relatório de backtest comparativo (36 × 86 indicadores)")
    out()
    out("Gerado por `engine/src/main/kotlin/btc/engine/Backtest.kt` com velas reais de 1 minuto do BTCUSDT (Binance spot), incluindo número de negócios e volume taker de cada minuto, e o fechamento do perpétuo BTCUSDT (Binance USDT-M) para o basis.")
    out("Somente M1. Custo por operação (ida e volta): US$ ${"%.2f".format(cost)} por 1 BTC. Decisão no fechamento da vela, execução no fechamento dessa vela.")
    out("Sem dados futuros: todo indicador no índice i usa apenas velas 0..i; topos e fundos só são usados depois de confirmados.")
    out("Os dois lados da comparação passam pelo mesmo motor 3.0, mesmos dados, mesmo custo e mesma regra de escolha de parâmetros; a única diferença é o conjunto de indicadores.")
    out()
    out("| Período | De | Até | Velas | Uso |")
    out("|---|---|---|---|---|")
    out("| Treino | ${d(trainA)} | ${d(valA - 1)} | ${valA - trainA} | calibrar regime, agrupar indicadores correlacionados, auditar indicadores |")
    out("| Validação | ${d(valA)} | ${d(testA - 1)} | ${testA - valA} | escolher consenso, nota mínima, saída; decidir desativações; calibrar confiança |")
    out("| Teste | ${d(testA)} | ${d(end - 1)} | ${end - testA} | medido uma única vez com o que foi escolhido antes |")
    out()

    // ---------- 1. availability ----------
    out("## 1. Disponibilidade dos dados no backtest")
    out()
    val mid = (trainA + end) / 2
    val unavailable = inds.indices.filter { k -> !f86.hasData[k][mid] && !f86.hasData[k][end - 1] }
    out("Dos ${inds.size} indicadores, ${inds.size - unavailable.size} têm histórico real de 1 minuto e entram no backtest. Os ${unavailable.size} abaixo dependem de livro de ofertas, open interest, liquidações ou prêmio mark/index, que não têm histórico público de 1 minuto: **ficam indisponíveis no backtest** (não são simulados) e só funcionam ao vivo no aplicativo, sem validação histórica.")
    out()
    unavailable.forEach { out("- ${inds[it].name} (${inds[it].group.label})") }
    out()

    // ---------- 2. indicator audit ----------
    out("## 2. Auditoria dos indicadores")
    out()
    fun hit(f: Features, k: Int, a: Int, b: Int, ahead: Int): Triple<Double, Double, Int> {
        var ok = 0; var n = 0; var total = 0
        var i = a
        while (i < b - ahead) {
            if (f.avail[k][i]) { total++; val v = f.votes[k][i].toInt(); val r = f.close[i + ahead] - f.close[i]; if (v != 0 && r != 0.0) { n++; if ((r > 0) == (v > 0)) ok++ } }
            i += sampleStep
        }
        return Triple(if (n == 0) Double.NaN else ok * 100.0 / n, if (total == 0) 0.0 else n * 100.0 / total, n)
    }
    out("Acerto de cada indicador sozinho quando vota (50% = acaso) e com que frequência ele vota. Um indicador é marcado como **prejudicial** quando acerta menos de 49% da vela seguinte no treino **e** na validação, votando em pelo menos 1% das velas.")
    out()
    out("| # | Indicador | Grupo | Fonte | Novo | Vota em | Acerto 1 vela (treino) | Acerto 1 vela (validação) | Acerto 5 velas (treino) | Situação |")
    out("|---|---|---|---|---|---|---|---|---|---|")
    val harmful = ArrayList<String>()
    inds.forEachIndexed { k, ind ->
        if (k in unavailable) { out("| ${k + 1} | ${ind.name} | ${ind.group.label} | ${ind.source.label} | sim | — | — | — | — | indisponível no backtest |"); return@forEachIndexed }
        val (h1, part, _) = hit(f86, k, trainA, valA, 1); val (h1v, _, _) = hit(f86, k, valA, testA, 1); val (h5, _, _) = hit(f86, k, trainA, valA, 5)
        val bad = part >= 1.0 && h1 < 49.0 && h1v < 49.0
        if (bad) harmful += ind.name
        out("| ${k + 1} | ${ind.name} | ${ind.group.label} | ${ind.source.label} | ${if (ind.isNew) "sim" else "não"} | ${"%.0f".format(part)}% | ${"%.1f".format(h1)}% | ${"%.1f".format(h1v)}% | ${"%.1f".format(h5)}% | ${if (bad) "**prejudicial**" else "ok"} |")
    }
    out()
    out("Nomes únicos: ${inds.map { it.name }.toSet().size} de ${inds.size}. Novos: ${inds.count { it.isNew }}. Originais: ${inds.count { !it.isNew }}.")
    out()
    out("### Indicadores correlacionados (duplicidade de voto)")
    out()
    out("Indicadores do mesmo grupo com correlação de voto ≥ 0,80 no treino formam um conjunto que conta como **um voto só** (a média deles):")
    out()
    Clusters.groups.forEach { out("- " + it.joinToString(" · ")) }
    if (Clusters.groups.isEmpty()) out("- (nenhum conjunto calibrado)")
    out()

    // ---------- 3. regime calibration (train) ----------
    val adxLow = pct(f86.adx, trainA, valA, 0.35); val adxStrong = pct(f86.adx, trainA, valA, 0.75)
    val slopeAbs = DoubleArray(f86.n) { abs(f86.slope[it]) }; val slopeStrong = pct(slopeAbs, trainA, valA, 0.75)
    val base = EngineConfig(adxLow = adxLow, adxStrong = adxStrong, slopeStrong = slopeStrong, costUsd = cost)
    out("## 3. Calibração do regime (treino)")
    out()
    out("ADX lateral < ${"%.1f".format(adxLow)} (percentil 35) · ADX tendência forte ≥ ${"%.1f".format(adxStrong)} (percentil 75) · inclinação forte da EMA50 ≥ ${"%.2f".format(slopeStrong)} ATR/10 velas (percentil 75).")
    out()

    // ---------- 4. grid: one continuous run per configuration, sliced by period ----------
    val ths = listOf(0.30, 0.35, 0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70, 0.75)
    class Cfg(val name: String, val cfg: EngineConfig)
    val grid = ArrayList<Cfg>()
    for (th in ths) for (ag in listOf(0.65, 0.80)) for (g in Grade.entries.reversed()) for (ex in listOf(true, false))
        grid += Cfg("consenso ponderado ${(th * 100).toInt()}% · concordância ${(ag * 100).toInt()}% · nota ≥ ${g.label} · saída ${if (ex) "ligada" else "desligada"}",
            base.copy(threshold = th, agreeMin = ag, minGrade = g, exitEnabled = ex))
    fun runGrid(f: Features, cfgs: List<EngineConfig>): List<SimResult> {
        val res = arrayOfNulls<SimResult>(cfgs.size)
        IntStream.range(0, cfgs.size).parallel().forEach { res[it] = simulate(f, times, trainA, end, cfgs[it]) }
        return res.map { it!! }
    }
    fun choose(f: Features, res: List<SimResult>, a: Int, b: Int, minTrades: Int): Int {
        val ms = res.map { metrics(f, it.trades, a, b) }
        val ok = ms.indices.filter { ms[it].trades >= minTrades }
        return (ok.ifEmpty { ms.indices.toList() }).maxBy { ms[it].pf }
    }
    val res36 = runGrid(f36, grid.map { it.cfg }); val res86 = runGrid(f86, grid.map { it.cfg })
    val pick36 = choose(f36, res36, valA, testA, 100); val pick86raw = choose(f86, res86, valA, testA, 100)

    out("## 4. Validação: escolha dos parâmetros")
    out()
    out("Regra de escolha (igual para os dois lados): maior profit factor na validação entre as configurações com pelo menos 100 operações. Grade: consenso ponderado ${ths.joinToString("/") { "${(it * 100).toInt()}" }}%, concordância 65/80%, nota mínima A+/A/B/C, saída ligada/desligada (${grid.size} combinações por lado).")
    out()
    for ((label, f, res) in listOf(Triple("36 indicadores", f36, res36), Triple("86 indicadores", f86, res86))) {
        out("### $label — 12 melhores na validação")
        out(); out(Metrics.HEADER); out(Metrics.SEP)
        grid.indices.map { it to metrics(f, res[it].trades, valA, testA) }.filter { it.second.trades >= 100 }.sortedByDescending { it.second.pf }.take(12)
            .forEach { out(it.second.row(grid[it.first].name)) }
        out()
    }
    out("**Escolhida para 36:** ${grid[pick36].name}.")
    out()
    out("**Escolhida para 86 (antes da revisão dos indicadores):** ${grid[pick86raw].name}.")
    out()

    // ---------- 5. harmful indicators / group ablation (train + validation only) ----------
    out("## 5. Indicadores prejudiciais e contribuição dos grupos")
    out()
    val c86 = grid[pick86raw].cfg
    fun both(f: Features, c: EngineConfig): Pair<Metrics, Metrics> { val r = simulate(f, times, trainA, testA, c); return metrics(f, r.trades, trainA, valA) to metrics(f, r.trades, valA, testA) }
    val baseTV = metrics(f86, res86[pick86raw].trades, trainA, valA) to metrics(f86, res86[pick86raw].trades, valA, testA)
    out("Cada grupo foi retirado (peso zero) da configuração escolhida para 86, medindo treino e validação. O teste não é usado aqui.")
    out()
    out("| Variante | Operações (treino) | PF (treino) | Líquido treino (US$) | Operações (validação) | PF (validação) | Líquido validação (US$) |")
    out("|---|---|---|---|---|---|---|")
    fun tv(name: String, m: Pair<Metrics, Metrics>) = out(String.format("| %s | %d | %.2f | %.0f | %d | %.2f | %.0f |", name, m.first.trades, m.first.profitFactor, m.first.net, m.second.trades, m.second.profitFactor, m.second.net))
    tv("86 completos", baseTV)
    val testable = Group.entries.filter { g -> inds.indices.any { inds[it].group == g && it !in unavailable } }
    val abl = arrayOfNulls<Pair<Metrics, Metrics>>(testable.size)
    IntStream.range(0, testable.size).parallel().forEach { abl[it] = both(f86, c86.copy(groupWeights = c86.groupWeights - testable[it])) }
    testable.forEachIndexed { k, g -> tv("sem ${g.label}", abl[k]!!) }
    var disabled: Set<String> = emptySet(); var fProd = f86; var cProd = c86
    if (harmful.isNotEmpty()) {
        val fx = Features(series, inds, excluded = harmful.toSet()); val m = both(fx, c86)
        tv("sem os prejudiciais (${harmful.joinToString()})", m)
        if (m.first.pf > baseTV.first.pf && m.second.pf > baseTV.second.pf) { disabled = harmful.toSet(); fProd = fx }
    }
    out()
    val dropGroups = testable.filterIndexed { k, _ -> abl[k]!!.first.pf > baseTV.first.pf * 1.02 && abl[k]!!.second.pf > baseTV.second.pf * 1.02 }
    out("Regra de decisão: um indicador prejudicial é desativado, e um grupo perde o peso, somente se a retirada melhorar o profit factor no treino **e** na validação (grupos: em mais de 2%).")
    out()
    out("- Indicadores marcados como prejudiciais: ${if (harmful.isEmpty()) "nenhum" else harmful.joinToString()}.")
    out("- Indicadores desativados: ${if (disabled.isEmpty()) "nenhum" else disabled.joinToString()}.")
    out("- Grupos com peso zerado: ${if (dropGroups.isEmpty()) "nenhum" else dropGroups.joinToString { it.label }}.")
    out()
    val baseProd = base.copy(groupWeights = base.groupWeights - dropGroups.toSet(), disabled = disabled)
    val resProd = if (disabled.isEmpty() && dropGroups.isEmpty()) res86 else runGrid(fProd, grid.map { it.cfg.copy(groupWeights = baseProd.groupWeights, disabled = disabled) })
    val pick86 = choose(fProd, resProd, valA, testA, 100)
    cProd = grid[pick86].cfg.copy(groupWeights = baseProd.groupWeights, disabled = disabled)
    out("**Configuração final de 86 (produção):** ${grid[pick86].name}.")
    out()

    // calibrated confidence: real validation win rate of the production configuration, by entry grade
    val calTrades = resProd[pick86].trades.filter { it.entryTime >= times[valA] && it.entryTime < times[testA] }
    val gradeWin = Grade.entries.associateWith { g -> calTrades.filter { it.grade == g }.let { l -> if (l.size < 30) Double.NaN else l.count { it.win } * 1.0 / l.size } }
    out("Confiança calibrada (acerto real na validação das operações da configuração de produção, por nota de entrada; menos de 30 operações = não calibrado):")
    out()
    out("| Nota | Operações | Acerto | Expectativa (US$) |")
    out("|---|---|---|---|")
    for (g in Grade.entries) { val l = calTrades.filter { it.grade == g }; out("| ${g.label} | ${l.size} | ${if (l.isEmpty()) "—" else "%.1f%%".format(l.count { it.win } * 100.0 / l.size)} | ${if (l.isEmpty()) "—" else "%.2f".format(l.sumOf { it.pnlNet } / l.size)} |") }
    out()
    out("A mesma configuração nos três períodos (o treino não participou da escolha dos parâmetros, só da calibração de regime e dos conjuntos):")
    out(); out(Metrics.HEADER.replace("Config", "Período")); out(Metrics.SEP)
    for ((label, f, r) in listOf(Triple("36", f36, res36[pick36]), Triple("86", fProd, resProd[pick86]))) {
        out(metrics(f, r.trades, trainA, valA).row("$label · treino")); out(metrics(f, r.trades, valA, testA).row("$label · validação")); out(metrics(f, r.trades, testA, end).row("$label · teste"))
    }
    out()

    // ---------- 6. test ----------
    out("## 6. Teste fora da amostra: 36 × 86")
    out()
    val t36 = res36[pick36]; val t86 = resProd[pick86]
    val m36 = metrics(f36, t36.trades, testA, end); val m86 = metrics(fProd, t86.trades, testA, end)
    out(Metrics.HEADER); out(Metrics.SEP)
    out(m36.row("**36 indicadores** — ${grid[pick36].name}"))
    out(m86.row("**86 indicadores** — ${grid[pick86].name}"))
    out(metrics(f36, res36[pick86].trades, testA, end).row("36 indicadores com a mesma configuração dos 86"))
    out(metrics(fProd, resProd[pick36].trades, testA, end).row("86 indicadores com a mesma configuração dos 36"))
    out()
    out("Expectativa bruta (antes do custo) por operação no teste: 36 = US$ ${"%.2f".format(m36.expectancy + cost)}; 86 = US$ ${"%.2f".format(m86.expectancy + cost)}; custo = US$ ${"%.2f".format(cost)}.")
    out()
    out("Alertas no teste (86): ATENÇÃO ${count(t86.attention, testA, end)} · SAIA DA OPERAÇÃO ${count(t86.exitAlerts, testA, end)} · POSSÍVEL REVERSÃO ${count(t86.reversal, testA, end)}.")
    out()
    out("### Teste em todos os níveis de consenso (86, demais parâmetros da configuração final)")
    out(); out(Metrics.HEADER); out(Metrics.SEP)
    grid.indices.filter { grid[it].cfg.agreeMin == cProd.agreeMin && grid[it].cfg.minGrade == cProd.minGrade && grid[it].cfg.exitEnabled == cProd.exitEnabled }
        .forEach { out(metrics(fProd, resProd[it].trades, testA, end).row("consenso ponderado ${(grid[it].cfg.threshold * 100).toInt()}%")) }
    out()
    // scalping-frequency view: best validation config among those trading at least 5 times a day
    out("### Frequência de scalping (pelo menos 5 operações por dia na validação)")
    out()
    out("A regra de escolha acima acabou preferindo configurações que operam pouco. Para comparação, a melhor configuração da validação entre as que operam pelo menos 5 vezes por dia, e o resultado dela no teste:")
    out(); out(Metrics.HEADER); out(Metrics.SEP)
    for ((label, f, res) in listOf(Triple("36", f36, res36), Triple("86", fProd, resProd))) {
        val ok = grid.indices.filter { metrics(f, res[it].trades, valA, testA).perDay >= 5.0 }
        if (ok.isEmpty()) continue
        val k = ok.maxBy { metrics(f, res[it].trades, valA, testA).pf }
        out(metrics(f, res[k].trades, valA, testA).row("$label · validação · ${grid[k].name}")); out(metrics(f, res[k].trades, testA, end).row("$label · teste · mesma configuração"))
    }
    out()
    fun breakdown(title: String, col: String, f: Features, tr: List<Trade>, keys: List<Pair<String, (Trade) -> Boolean>>) {
        out("### $title"); out(); out(Metrics.HEADER.replace("Config", col)); out(Metrics.SEP)
        val l0 = tr.filter { it.entryTime >= times[testA] }
        for ((name, p) in keys) { val l = l0.filter(p); if (l.isNotEmpty()) out(Metrics.of(l, days(testA, end), l.count { early(f, it) }).row(name)) }
        out()
    }
    for ((label, f, r) in listOf(Triple("36", f36, t36), Triple("86", fProd, t86))) {
        breakdown("Por condição de mercado na entrada — $label indicadores (teste)", "Regime", f, r.trades, Regime.entries.map { rg -> rg.label to { t: Trade -> t.regime == rg } })
    }
    breakdown("Por nota na entrada — 86 indicadores (teste)", "Nota", fProd, t86.trades, Grade.entries.map { g -> g.label to { t: Trade -> t.grade == g } })
    breakdown("Por horário de entrada, UTC — 86 indicadores (teste)", "Hora UTC", fProd, t86.trades,
        (0 until 24).map { h -> "%02d h".format(h) to { t: Trade -> Instant.ofEpochMilli(t.entryTime).atZone(ZoneOffset.UTC).hour == h } })

    // ---------- 7. walk-forward ----------
    out("## 7. Walk-forward")
    out()
    out("Para cada trimestre, a configuração é escolhida pela mesma regra nos 6 meses anteriores (mínimo de 50 operações) e aplicada no trimestre seguinte, nunca visto na escolha.")
    out()
    out("| Trimestre | Lado | Configuração escolhida nos 6 meses anteriores | Operações | Acerto | Profit factor | Líquido (US$) | Drawdown máx (US$) |")
    out("|---|---|---|---|---|---|---|---|")
    val quarters = listOf("2025-07-01", "2025-10-01", "2026-01-01", "2026-04-01", "2026-07-01", "2026-10-01")
    val wf = mapOf("36" to ArrayList<Trade>(), "86" to ArrayList<Trade>())
    for ((qi, q) in quarters.withIndex()) {
        val a = idx(q); val b = if (qi + 1 < quarters.size) idx(quarters[qi + 1]) else end
        val selA = idx(Instant.parse("${q}T00:00:00Z").atZone(ZoneOffset.UTC).minusMonths(6).toLocalDate().toString())
        for ((label, f, res) in listOf(Triple("36", f36, res36), Triple("86", fProd, resProd))) {
            val k = choose(f, res, maxOf(selA, trainA), a, 50); val m = metrics(f, res[k].trades, a, b)
            wf[label]!! += res[k].trades.filter { it.entryTime >= times[a] && (b >= end || it.entryTime < times[b]) }
            out(String.format("| %s | %s | %s | %d | %.1f%% | %.2f | %.0f | %.0f |", q.take(7), label, grid[k].name, m.trades, m.winRate, m.profitFactor, m.net, m.maxDrawdown))
        }
    }
    out()
    out("Soma do walk-forward (${quarters.first().take(7)} até ${d(end - 1)}):")
    out(); out(Metrics.HEADER); out(Metrics.SEP)
    val wfA = idx(quarters.first())
    out(Metrics.of(wf["36"]!!, days(wfA, end), wf["36"]!!.count { early(f36, it) }).row("36 indicadores"))
    out(Metrics.of(wf["86"]!!, days(wfA, end), wf["86"]!!.count { early(fProd, it) }).row("86 indicadores"))
    out()

    out("## 8. Valores de produção")
    out()
    out("```")
    out("threshold=${cProd.threshold} agreeMin=${cProd.agreeMin} minGrade=${cProd.minGrade} exitEnabled=${cProd.exitEnabled}")
    out("adxLow=${"%.2f".format(adxLow)} adxStrong=${"%.2f".format(adxStrong)} slopeStrong=${"%.3f".format(slopeStrong)}")
    out("disabled=${disabled} zeroWeightGroups=${dropGroups}")
    out("gradeWinRate=" + gradeWin.entries.joinToString { "${it.key}=${if (it.value.isNaN()) "n/a" else "%.3f".format(it.value)}" })
    out("```")
    out()
    out("Tempo de execução: ${(System.currentTimeMillis() - t0) / 1000}s.")
    File(args[2]).apply { parentFile?.mkdirs() }.writeText(sb.toString())
}
