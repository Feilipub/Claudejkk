package btc.engine

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.sqrt

/** Aggregate metrics for a list of simulated trades. */
data class Metrics(
    val trades: Int, val perDay: Double, val winRate: Double, val expectancy: Double, val profitFactor: Double,
    val maxDrawdown: Double, val net: Double, val falseSignals: Int, val avgBars: Double, val exits: Int, val reversalAlerts: Int,
) {
    companion object {
        fun of(t: List<Trade>, days: Double, reversalAlerts: Int = 0): Metrics {
            var eq = 0.0; var peak = 0.0; var dd = 0.0
            for (x in t) { eq += x.pnlNet; peak = maxOf(peak, eq); dd = maxOf(dd, peak - eq) }
            val gw = t.filter { it.pnlNet > 0 }.sumOf { it.pnlNet }; val gl = -t.filter { it.pnlNet <= 0 }.sumOf { it.pnlNet }
            return Metrics(t.size, t.size / days, if (t.isEmpty()) 0.0 else t.count { it.win } * 100.0 / t.size,
                if (t.isEmpty()) 0.0 else t.sumOf { it.pnlNet } / t.size, if (gl == 0.0) Double.NaN else gw / gl,
                dd, t.sumOf { it.pnlNet }, t.count { it.falseSignal }, if (t.isEmpty()) 0.0 else t.sumOf { it.bars }.toDouble() / t.size,
                t.count { it.reason == "saída" }, reversalAlerts)
        }
        const val HEADER = "| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |"
        const val SEP = "|---|---|---|---|---|---|---|---|---|---|---|"
    }
    fun row(name: String) = String.format("| %s | %d | %.1f | %.1f%% | %.2f | %.2f | %.0f | %.0f | %d | %.1f | %d |",
        name, trades, perDay, winRate, expectancy, profitFactor, maxDrawdown, net, falseSignals, avgBars, exits)
}

/** Runs the shared [Decider] over bars [from, to) and returns closed trades (open trade closed at the end). */
fun simulate(f: Features, times: LongArray, from: Int, to: Int, c: EngineConfig): Pair<List<Trade>, Int> {
    var st = EngineStateData(); val trades = ArrayList<Trade>(); var revAlerts = 0; var prevRev = false
    for (i in from until to) {
        val s = Decider.step(st, f, i, times, c); st = s.state; s.closed?.let { trades += it }
        if (s.out.reversalFired && !prevRev) revAlerts++; prevRev = s.out.reversalFired
    }
    st.pos?.let { p ->
        val px = f.close[to - 1]
        trades += Trade(p.dir, p.entryTime, times[to - 1], p.entryPrice, px, p.pnl(px, c.costUsd),
            ((times[to - 1] / 60_000) - p.entryIndex).toInt(), p.grade, p.regime, "fim do período", p.mfe(), p.mae())
    }
    return trades to revAlerts
}

/** v1 rule (equal-weight consensus, always in a trade) for comparison. */
fun simulateV1(f: Features, times: LongArray, from: Int, to: Int, th: Double, cost: Double): List<Trade> {
    var dir = 0; var entry = 0.0; var entryBar = 0L; var et = 0L; val out = ArrayList<Trade>()
    for (i in from until to) {
        val t = f.tally(i); val want = if (t.buyPct >= th) 1 else if (t.sellPct >= th) -1 else 0
        if (want != 0 && want != dir) {
            val px = f.close[i]; val bar = times[i] / 60_000
            if (dir != 0) out += Trade(dir, et, times[i], entry, px, (px - entry) * dir - cost, (bar - entryBar).toInt(), Grade.C, Regime.LATERAL, "inversão", 0.0, 0.0)
            dir = want; entry = px; entryBar = bar; et = times[i]
        }
    }
    return out
}

private fun pct(x: DoubleArray, from: Int, to: Int, q: Double): Double {
    val v = (from until to).map { x[it] }.filter { !it.isNaN() }.sorted(); return v[((v.size - 1) * q).toInt()]
}

/**
 * Walk-forward backtest. Usage: backtest <csv openTime,open,high,low,close,volume> <report.md> [cost]
 * Train (calibrate regime thresholds) -> Validation (choose threshold/grade/exit) -> Test (report once).
 */
fun main(args: Array<String>) {
    val t0 = System.currentTimeMillis()
    val candles = File(args[0]).bufferedReader().lineSequence().drop(1).map { line ->
        val p = line.split(','); Candle(p[0].toLong(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble())
    }.toList()
    val cost = args.getOrNull(2)?.toDouble() ?: 6.4
    val times = LongArray(candles.size) { candles[it].openTime }
    val inds = Indicators.all()
    val f = Features(Series(candles), inds)
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) times.size else it }
    val trainA = maxOf(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01"); val end = times.size
    fun days(a: Int, b: Int) = (b - a) / 1440.0
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, times.size - 1)]).toString().take(10)
    val sb = StringBuilder()
    fun out(s: String = "") { sb.appendLine(s); println(s) }

    out("# BTC Sinal 2.0 — Relatório de backtest")
    out()
    out("Gerado por `engine/src/main/kotlin/btc/engine/Backtest.kt` com velas reais de 1 minuto BTCUSDT (Binance spot).")
    out("Custo por operação (ida e volta): US$ ${"%.2f".format(cost)} por 1 BTC. Decisão no fechamento da vela, preço de execução = fechamento dessa vela.")
    out("Sem dados futuros: topos/fundos só são usados 3 velas depois de formados; todo indicador no índice i usa apenas velas 0..i.")
    out()
    out("| Período | De | Até | Velas | Uso |")
    out("|---|---|---|---|---|")
    out("| Treino | ${d(trainA)} | ${d(valA - 1)} | ${valA - trainA} | calibrar limites de regime e auditar indicadores |")
    out("| Validação | ${d(valA)} | ${d(testA - 1)} | ${testA - valA} | escolher consenso, nota mínima e saída; calibrar a confiança por nota |")
    out("| Teste | ${d(testA)} | ${d(end - 1)} | ${end - testA} | medido uma única vez com a configuração escolhida |")
    out()

    // ---------- 1. indicator audit (train) ----------
    out("## 1. Auditoria dos indicadores (treino)")
    out()
    val step = maxOf(1, (valA - trainA) / 200_000)
    val sample = (trainA until valA - 1 step step).toList()
    val hit = inds.indices.map { k ->
        var ok = 0; var n = 0
        for (i in sample) { val v = f.votes[k][i]; if (v == 0) continue; val r = f.close[i + 1] - f.close[i]; if (r == 0.0) continue; n++; if ((r > 0) == (v > 0)) ok++ }
        if (n == 0) 0.0 else ok * 100.0 / n
    }
    out("Acerto de cada indicador sozinho prevendo a direção da vela seguinte (50% = acaso):")
    out()
    out("| Indicador | Grupo | Acerto vela seguinte |")
    out("|---|---|---|")
    inds.forEachIndexed { k, ind -> out("| ${ind.name} | ${ind.group.label} | ${"%.1f".format(hit[k])}% |") }
    out()
    val corr = ArrayList<Triple<String, String, Double>>()
    for (a in inds.indices) for (b in a + 1 until inds.size) {
        var sa = 0.0; var sb2 = 0.0; var sab = 0.0; var saa = 0.0; var sbb = 0.0; val n = sample.size
        for (i in sample) { val x = f.votes[a][i].toDouble(); val y = f.votes[b][i].toDouble(); sa += x; sb2 += y; sab += x * y; saa += x * x; sbb += y * y }
        val cv = sab / n - sa / n * sb2 / n; val va = saa / n - (sa / n) * (sa / n); val vb = sbb / n - (sb2 / n) * (sb2 / n)
        val r = if (va <= 0 || vb <= 0) 0.0 else cv / sqrt(va * vb)
        if (abs(r) >= 0.80) corr += Triple(inds[a].name, inds[b].name, r)
    }
    out("Pares com correlação de voto ≥ 0,80 (votam praticamente igual; por isso o consenso ponderado usa a média do grupo):")
    out()
    out("| Indicador A | Indicador B | Correlação |")
    out("|---|---|---|")
    corr.sortedByDescending { abs(it.third) }.forEach { out("| ${it.first} | ${it.second} | ${"%.2f".format(it.third)} |") }
    out()

    // ---------- 2. regime calibration (train) ----------
    val adxLow = pct(f.adx, trainA, valA, 0.35); val adxStrong = pct(f.adx, trainA, valA, 0.75)
    val slopeAbs = DoubleArray(f.n) { abs(f.slope[it]) }; val slopeStrong = pct(slopeAbs, trainA, valA, 0.75)
    val base = EngineConfig(adxLow = adxLow, adxStrong = adxStrong, slopeStrong = slopeStrong, costUsd = cost)
    out("## 2. Calibração do regime (treino)")
    out()
    out("ADX lateral < ${"%.1f".format(adxLow)} (percentil 35) · ADX tendência forte ≥ ${"%.1f".format(adxStrong)} (percentil 75) · inclinação forte da EMA50 ≥ ${"%.2f".format(slopeStrong)} ATR/10 velas (percentil 75).")
    out()

    // ---------- 3. validation grid ----------
    out("## 3. Validação: grade de parâmetros")
    out()
    val ths = listOf(0.55, 0.60, 0.65, 0.70, 0.75, 0.80, 0.85, 0.90, 0.95)
    data class Run(val name: String, val cfg: EngineConfig, val m: Metrics)
    val runs = ArrayList<Run>()
    for (th in ths) for (g in Grade.entries.reversed()) for (ex in listOf(true, false)) {
        val cfg = base.copy(threshold = th, minGrade = g, exitEnabled = ex)
        val (tr, rv) = simulate(f, times, valA, testA, cfg)
        runs += Run("consenso ${(th * 100).toInt()}% · nota ≥ ${g.label} · saída ${if (ex) "ligada" else "desligada"}", cfg, Metrics.of(tr, days(valA, testA), rv))
    }
    out(Metrics.HEADER); out(Metrics.SEP)
    runs.sortedByDescending { it.m.net }.forEach { out(it.m.row(it.name)) }
    out()
    val eligible = runs.filter { it.m.trades >= 100 }
    // Profit factor (gross win / gross loss) does not reward trading more, unlike total or per-trade figures.
    val chosen = (eligible.ifEmpty { runs }).maxBy { if (it.m.profitFactor.isNaN()) 0.0 else it.m.profitFactor }
    out("**Escolhida na validação** (maior profit factor com pelo menos 100 operações): ${chosen.name}.")
    out()
    out("Expectativa antes do custo (bruta) da escolhida: US$ ${"%.2f".format(chosen.m.expectancy + cost)} por operação, contra custo de US$ ${"%.2f".format(cost)}.")
    out()

    // grade calibration on validation using the chosen threshold, all grades allowed
    val calCfg = chosen.cfg.copy(minGrade = Grade.C)
    val calTrades = simulate(f, times, valA, testA, calCfg).first
    val gradeWin = Grade.entries.associateWith { g -> calTrades.filter { it.grade == g }.let { l -> if (l.size < 30) Double.NaN else l.count { it.win } * 1.0 / l.size } }
    out("Confiança calibrada (acerto real por nota na validação, consenso ${(chosen.cfg.threshold * 100).toInt()}%):")
    out()
    out("| Nota | Operações | Acerto | Expectativa (US$) |")
    out("|---|---|---|---|")
    for (g in Grade.entries) { val l = calTrades.filter { it.grade == g }; out("| ${g.label} | ${l.size} | ${if (l.isEmpty()) "—" else "%.1f%%".format(l.count { it.win } * 100.0 / l.size)} | ${if (l.isEmpty()) "—" else "%.2f".format(l.sumOf { it.pnlNet } / l.size)} |") }
    out()

    // ---------- 4. test ----------
    out("## 4. Teste (fora da amostra, medido uma vez)")
    out()
    val testCfg = chosen.cfg
    val (testTrades, testRev) = simulate(f, times, testA, end, testCfg)
    val mTest = Metrics.of(testTrades, days(testA, end), testRev)
    out(Metrics.HEADER); out(Metrics.SEP)
    out(mTest.row("**Escolhida:** ${chosen.name}"))
    for (th in ths) {
        val c2 = testCfg.copy(threshold = th); val (tr, rv) = simulate(f, times, testA, end, c2)
        out(Metrics.of(tr, days(testA, end), rv).row("mesma config, consenso ${(th * 100).toInt()}%"))
    }
    simulate(f, times, testA, end, testCfg.copy(exitEnabled = !testCfg.exitEnabled)).let { (tr, rv) ->
        out(Metrics.of(tr, days(testA, end), rv).row("mesma config, saída ${if (!testCfg.exitEnabled) "ligada" else "desligada"}"))
    }
    out(Metrics.of(simulateV1(f, times, testA, end, 0.80, cost), days(testA, end)).row("v1 (36 votos iguais, 80%, sempre posicionado)"))
    out()
    var exitAlerts = 0; run { var st = EngineStateData(); for (i in testA until end) { val r = Decider.step(st, f, i, times, testCfg); st = r.state; if (r.out.exitFired) exitAlerts++ } }
    out("Alertas no teste com a configuração escolhida: SAIA DA OPERAÇÃO $exitAlerts · POSSÍVEL REVERSÃO $testRev.")
    out()
    out("### Por regime de mercado na entrada (teste, configuração escolhida)")
    out(); out(Metrics.HEADER.replace("Config", "Regime")); out(Metrics.SEP)
    for (r in Regime.entries) { val l = testTrades.filter { it.regime == r }; if (l.isNotEmpty()) out(Metrics.of(l, days(testA, end)).row(r.label)) }
    out()
    out("### Por horário de entrada, UTC (teste, configuração escolhida)")
    out(); out(Metrics.HEADER.replace("Config", "Hora UTC")); out(Metrics.SEP)
    for (h in 0 until 24) {
        val l = testTrades.filter { Instant.ofEpochMilli(it.entryTime).atZone(ZoneOffset.UTC).hour == h }
        if (l.isNotEmpty()) out(Metrics.of(l, days(testA, end)).row("%02d h".format(h)))
    }
    out()
    out("### Por nota na entrada (teste)")
    out(); out(Metrics.HEADER.replace("Config", "Nota")); out(Metrics.SEP)
    for (g in Grade.entries) { val l = testTrades.filter { it.grade == g }; if (l.isNotEmpty()) out(Metrics.of(l, days(testA, end)).row(g.label)) }
    out()
    out("## 5. Valores de produção")
    out()
    out("```")
    out("threshold=${testCfg.threshold} minGrade=${testCfg.minGrade} exitEnabled=${testCfg.exitEnabled}")
    out("adxLow=${"%.2f".format(adxLow)} adxStrong=${"%.2f".format(adxStrong)} slopeStrong=${"%.3f".format(slopeStrong)}")
    out("gradeWinRate=" + gradeWin.entries.joinToString { "${it.key}=${if (it.value.isNaN()) "n/a" else "%.3f".format(it.value)}" })
    out("```")
    out()
    out("Tempo de execução: ${(System.currentTimeMillis() - t0) / 1000}s.")
    File(args[1]).apply { parentFile?.mkdirs() }.writeText(sb.toString())
}
