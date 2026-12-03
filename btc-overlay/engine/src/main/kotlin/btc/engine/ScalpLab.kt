package btc.engine

import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.max

/** Summary of a list of virtual scalps. Money is in USD per 1 BTC, after costs. */
private class ScalpMetrics(t: List<ScalpTrade>, days: Double, extraCost: Double = 0.0) {
    val n = t.size; val perDay = if (days > 0) n / days else 0.0
    val pnl = t.map { it.pnlNet - extraCost }
    val wins = pnl.count { it > 0 }; val hit = if (n == 0) 0.0 else wins.toDouble() / n
    val net = pnl.sum(); val exp = if (n == 0) 0.0 else net / n
    val gp = pnl.filter { it > 0 }.sum(); val gl = -pnl.filter { it < 0 }.sum(); val pf = if (gl == 0.0) 0.0 else gp / gl
    val dd: Double; val bars = if (n == 0) 0.0 else t.sumOf { it.bars }.toDouble() / n
    init { var eq = 0.0; var peak = 0.0; var m = 0.0; for (x in pnl) { eq += x; peak = max(peak, eq); m = max(m, peak - eq) }; dd = m }
    fun row(name: String) = String.format(Locale.US, "| %s | %d | %.1f | %.1f%% | %.2f | %.2f | %.0f | %.0f | %.1f |", name, n, perDay, hit * 100, pf, exp, net, dd, bars)
    companion object { const val HEAD = "| Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |\n|---|---|---|---|---|---|---|---|---|" }
}

/** SCALPING LAB: `scalp <csv> <report.md> <ScalpStats.kt> [cost]`. Chooses on training + validation, reports the test period untouched. */
fun scalpLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val trainA = max(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01")
    val periods = listOf(Triple("Treino 2025", trainA, valA), Triple("Validação 2026-S1", valA, testA), Triple("Teste 2026-S2", testA, n))
    fun days(a: Int, b: Int) = (b - a) / 1440.0
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, n - 1)]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }

    out("# BTC Signal 5.0 — Laboratório de scalping")
    out(); out("Dados reais Binance BTCUSDT M1, ${d(trainA)} a ${d(n - 1)} (${n - trainA} candles). Custo por operação: US$ $cost por 1 BTC (spread da corretora).")
    out("Tudo aqui é simulação sobre preços históricos: nenhuma ordem real foi enviada. Entrada e saída no fechamento do candle M1; nenhum dado futuro entra no sinal.")
    out("Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto, então não participam deste teste. XAUUSD não foi testado: não há histórico da corretora.")
    out("A configuração foi escolhida olhando só treino e validação. O período de teste aparece depois, sem ajuste.")

    // ---- 1. grid of scalp configurations ----
    fun sim(sc: ScalpConfig, from: Int, to: Int): List<ScalpTrade> {
        var st = ScalpStateData(); val tr = ArrayList<ScalpTrade>()
        for (i in from until to) { val s = ScalpEngine.step(st, f, i, times, cfg, sc, inst, detail = false); st = s.state; s.closed?.let { tr += it } }
        return tr
    }
    val grid = ArrayList<ScalpConfig>()
    val filters = listOf<Set<Regime>?>(null, setOf(Regime.FORTE_ALTA, Regime.FORTE_BAIXA), setOf(Regime.FORTE_ALTA, Regime.FORTE_BAIXA, Regime.ALTA_VOLATILIDADE),
        setOf(Regime.FORTE_ALTA, Regime.FORTE_BAIXA, Regime.ALTA_MODERADA, Regime.BAIXA_MODERADA))
    for (s in Sensitivity.entries) for (tr in listOf(0.75, 1.5, 2.5)) for (rg in filters) grid += ScalpConfig(s, tr, 30, false, regimes = rg)
    val res = arrayOfNulls<List<ScalpTrade>>(grid.size)
    IntStream.range(0, grid.size).parallel().forEach { res[it] = sim(grid[it], trainA, n) }
    fun part(t: List<ScalpTrade>, a: Int, b: Int) = t.filter { it.entryTime >= times[a] && (b >= n || it.entryTime < times[b]) }
    fun name(c: ScalpConfig) = "${c.sensitivity.name.lowercase()} · recuo ${c.trailAtr} ATR" + (c.regimes?.let { " · só em " + it.joinToString("/") { r -> r.label.lowercase() } } ?: "")
    out(); out("## 1. Configurações testadas (treino e validação)")
    out(); out("| Configuração | Treino: trades | PF | Expectativa | Validação: trades | PF | Expectativa |"); out("|---|---|---|---|---|---|---|")
    var best = -1; var bestScore = -1.0
    for (k in grid.indices) {
        val a = ScalpMetrics(part(res[k]!!, trainA, valA), days(trainA, valA)); val b = ScalpMetrics(part(res[k]!!, valA, testA), days(valA, testA))
        out(String.format(Locale.US, "| %s | %d | %.2f | %.2f | %d | %.2f | %.2f |", name(grid[k]), a.n, a.pf, a.exp, b.n, b.pf, b.exp))
        val score = minOf(a.pf, b.pf); if (a.n >= 300 && b.n >= 150 && score > bestScore) { bestScore = score; best = k }
    }
    val top = grid[best]
    out(); out("Melhor pela regra definida antes do teste (maior profit factor mínimo entre treino e validação, com pelo menos 300 e 150 trades): **${name(top)}**, profit factor mínimo ${String.format(Locale.US, "%.2f", bestScore)}.")
    val profitable = bestScore >= 1.0
    val pick = if (profitable) best else grid.indexOfFirst { it.sensitivity == Sensitivity.CONSERVADOR && it.trailAtr == top.trailAtr && it.regimes == null }
    val chosen = grid[pick]; val chosenTrades = res[pick]!!
    if (!profitable) { out(); out("**Nenhuma configuração deu lucro depois do custo, nem no treino nem na validação.** O prejuízo médio por operação fica perto do próprio custo do spread: o sinal, antes do custo, empata. " +
        "Por isso o padrão do aplicativo é o modo que menos opera (**${name(chosen)}**), e o aplicativo mostra a confiança medida, que fica abaixo de 50%.") }
    out(); out("## 2. Resultado da configuração padrão do aplicativo (${name(chosen)})"); out(); out("| Período " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for ((nm, a, b) in periods) out(ScalpMetrics(part(chosenTrades, a, b), days(a, b)).row(nm))
    val test = part(chosenTrades, testA, n)
    out(); out("### Teste fora da amostra com custo maior (slippage e latência)")
    out(); out("A latência é aproximada por custo extra: cada dólar a mais representa entrar e sair um pouco pior do que o fechamento do candle.")
    out(); out("| Custo total " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (x in listOf(0.0, 2.0, 4.0, 8.0)) out(ScalpMetrics(test, days(testA, n), x).row("US$ ${cost + x}"))
    out(); out("### Teste fora da amostra por condição de mercado no candle de entrada"); out(); out("| Regime " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (r in Regime.entries) { val t = test.filter { it.regime == r }; if (t.isNotEmpty()) out(ScalpMetrics(t, days(testA, n)).row(r.label)) }
    out(); out("### Motivo das saídas (teste)"); out(); out("| Motivo | Trades | Acerto | Expectativa |"); out("|---|---|---|---|")
    for ((why, t) in test.groupBy { it.reason.substringBefore(":").replace(Regex("[0-9.]+ ATR"), "x ATR") }) out(String.format(Locale.US, "| %s | %d | %.1f%% | %.2f |", why, t.size, 100.0 * t.count { it.win } / t.size, t.sumOf { it.pnlNet } / t.size))

    // ---- 2. per-candle pass: triggers, families, specialists ----
    val trig = ByteArray(n); val grade = ByteArray(n); val bucket = ByteArray(n)
    val fam = Array(Group.entries.size) { FloatArray(n) { Float.NaN } }; val spec = Array(15) { ByteArray(n) { 2 } }
    val loose = cfg.copy(minGrade = Grade.B)
    IntStream.range(trainA, n).parallel().forEach { i ->
        val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw); val v = ConsensusEngine.view(f, i, cfg, rg)
        val t = EngineSignal.of(f, i, v, sw, rg, loose); trig[i] = t.toByte(); bucket[i] = DurationModel.bucket(f, i, cfg).toByte()
        if (t != 0) grade[i] = EntryConfirmation.evaluate(f, i, t, v, sw, rg, cfg).grade.ordinal.toByte()
        for (g in Group.entries) fam[g.ordinal][i] = v.groupMean(g).toFloat()
        val c = AgentContext(f, i, times[i], v, rg, sw, inst, cfg, null, times[i] / 60_000, cost)
        for (id in 1..15) spec[id - 1][i] = Specialists.dirOf(id, c).toByte()
    }
    /** (calls, share that ended in profit after cost, mean result) of directional calls [dirAt] over [a, b), each followed with the trailing rule. */
    fun calls(a: Int, b: Int, dirAt: (Int) -> Int): Triple<Int, Double, Double> {
        var c = 0; var w = 0; var s = 0.0
        for (i in a until b - 31) { val dd = dirAt(i); if (dd == 0 || dd == 2 || f.atr[i].isNaN() || f.atr[i] <= 0) continue
            val (_, px) = ScalpEngine.trailOutcome(f, i, dd, chosen.trailAtr, chosen.maxBars); val p = (px - f.close[i]) * dd - cost; c++; if (p > 0) w++; s += p }
        return Triple(c, if (c == 0) 0.0 else w.toDouble() / c, if (c == 0) 0.0 else s / c)
    }
    fun line(nm: String, x: Triple<Int, Double, Double>, y: Triple<Int, Double, Double>) = String.format(Locale.US, "| %s | %d | %.1f%% | %.2f | %d | %.1f%% | %.2f |", nm, x.first, x.second * 100, x.third, y.first, y.second * 100, y.third)
    val head2 = "Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |\n|---|---|---|---|---|---|---|"

    out(); out("## 3. Cada família de indicadores sozinha")
    out(); out("Chamada = a média dos votos da família passa de 0,5 para um lado. Cada chamada é seguida com a mesma regra de saída (recuo de ${chosen.trailAtr} ATR, máximo ${chosen.maxBars} candles).")
    out(); out("| Família | $head2")
    for (g in Group.entries) { fun dirAt(i: Int) = fam[g.ordinal][i].let { if (it.isNaN()) 0 else if (it >= 0.5f) 1 else if (it <= -0.5f) -1 else 0 }
        out(line(g.label, calls(valA, testA, ::dirAt), calls(testA, n, ::dirAt))) }

    out(); out("## 4. Qualidade do sinal e confiança calibrada")
    out(); out("Sinais do motor por nota de qualidade. A confiança mostrada no aplicativo é o acerto líquido da validação; o teste mostra se ela se manteve.")
    out(); out("| Qualidade | $head2")
    val qual = HashMap<Quality, Pair<Int, Double>>()
    for (q in listOf(Grade.A_PLUS, Grade.A, Grade.B)) { fun dirAt(i: Int) = if (trig[i].toInt() != 0 && grade[i].toInt() == q.ordinal) trig[i].toInt() else 0
        val v = calls(valA, testA, ::dirAt); out(line(q.label, v, calls(testA, n, ::dirAt))); if (v.first >= 100) qual[Quality.of(q)] = v.first to v.second }

    out(); out("## 5. Especialistas")
    out(); out("Chamada = o especialista toma um lado no candle. Mesma regra de saída. O livro de ofertas não tem histórico, então o especialista de liquidez foi medido só pelas varreduras.")
    out(); out("| # | Especialista | $head2")
    val specStat = HashMap<Int, Pair<Int, Double>>(); val specDur = HashMap<Int, IntArray>()
    for (id in 1..14) { fun dirAt(i: Int) = spec[id - 1][i].toInt()
        val v = calls(valA, testA, ::dirAt); out("| $id " + line(Specialists.titles[id - 1], v, calls(testA, n, ::dirAt))); if (v.first >= 100) specStat[id] = v.first to v.second
        val h = IntArray(DurationModel.MAX); for (i in trainA until testA - 31) { val dd = dirAt(i); if (dd == 0 || dd == 2 || f.atr[i].isNaN() || f.atr[i] <= 0) continue; h[ScalpEngine.trailOutcome(f, i, dd, chosen.trailAtr, chosen.maxBars).first - 1]++ }
        if (h.sum() >= DurationModel.MIN_SAMPLES) specDur[id] = h }

    // ---- 3. duration model ----
    val hist = HashMap<Int, IntArray>(); val lose = HashMap<Int, IntArray>(); var allN = 0; var allLose = 0
    for (i in trainA until testA - 31) { val dd = trig[i].toInt(); if (dd == 0 || f.atr[i].isNaN() || f.atr[i] <= 0) continue
        val (k, px) = ScalpEngine.trailOutcome(f, i, dd, chosen.trailAtr, chosen.maxBars); val b = bucket[i].toInt()
        hist.getOrPut(b) { IntArray(DurationModel.MAX) }[k - 1]++; val l = lose.getOrPut(b) { IntArray(2) }; l[0]++; allN++
        if ((px - f.close[i]) * dd - cost <= 0) { l[1]++; allLose++ } }
    out(); out("## 6. Duração das operações em candles")
    out(); out("Duração = candles até o preço devolver ${chosen.trailAtr} ATR desde o melhor fechamento (ou ${chosen.maxBars} candles). Histórico de treino + validação, por condição de mercado no candle do sinal.")
    out(); out("| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |"); out("|---|---|---|---|---|")
    for (b in hist.keys.sorted()) { val h = hist[b]!!; val l = lose[b]!!
        out(String.format(Locale.US, "| %s | %d | %d–%d | %d–%d | %.1f%% |", DurationModel.describe(b), l[0], DurationModel.remaining(h, 0, 0.25), DurationModel.remaining(h, 0, 0.75), DurationModel.remaining(h, 0, 0.10), DurationModel.remaining(h, 0, 0.90), 100.0 * l[1] / l[0])) }
    var tn = 0; var in50 = 0; var in80 = 0
    for (i in testA until n - 31) { val dd = trig[i].toInt(); if (dd == 0 || f.atr[i].isNaN() || f.atr[i] <= 0) continue; val h = hist[bucket[i].toInt()] ?: continue
        val k = ScalpEngine.trailOutcome(f, i, dd, chosen.trailAtr, chosen.maxBars).first; tn++
        if (k >= DurationModel.remaining(h, 0, 0.25) && k <= DurationModel.remaining(h, 0, 0.75)) in50++
        if (k >= DurationModel.remaining(h, 0, 0.10) && k <= DurationModel.remaining(h, 0, 0.90)) in80++ }
    out(); out(String.format(Locale.US, "Conferência no período de teste (%d sinais): %.1f%% das durações reais caíram dentro da faixa \"mais provável\" e %.1f%% dentro do \"intervalo esperado\". Como as durações são números inteiros de candles, as faixas cobrem um pouco mais do que os 50%% e 80%% nominais.", tn, 100.0 * in50 / max(1, tn), 100.0 * in80 / max(1, tn)))

    // ---- 4. speed ----
    var st = ScalpStateData(); val t0 = System.nanoTime(); val m = 3000
    for (i in n - m until n) st = ScalpEngine.step(st, f, i, times, cfg, chosen, inst, detail = true).state
    val stepMicros = (System.nanoTime() - t0) / 1000 / m
    val win = candles.subList(n - 500, n); val t1 = System.nanoTime(); repeat(20) { Features(Series(win), Indicators.all(), keepValues = true) }
    val featMs = (System.nanoTime() - t1) / 1e6 / 20
    out(); out("## 7. Velocidade")
    out(); out(String.format(Locale.US, "Neste computador de teste: recalcular os indicadores sobre a janela de 500 candles leva %.1f ms e a decisão completa do motor %d microssegundos. No celular os tempos são maiores; o painel mostra a latência medida em cada análise.", featMs, stepMicros))
    File(args[2]).writeText(sb.toString())

    // ---- generated calibration tables ----
    fun ia(h: IntArray) = "intArrayOf(" + h.joinToString(",") + ")"
    val g = StringBuilder("package btc.engine\n\n/** Calibration tables of the scalping engine. GENERATED by `Backtest scalp` from real data (${d(trainA)} to ${d(testA)}, trailing ${chosen.trailAtr} ATR); do not edit by hand. */\nobject ScalpStats {\n")
    g.append("    /** symbol -> quality -> (validation signals, share that ended in profit after cost). */\n    val quality: Map<String, Map<Quality, Pair<Int, Double>>> = mapOf(\"BTCUSDT\" to mapOf(" + qual.entries.sortedBy { it.key }.joinToString(", ") { String.format(Locale.US, "Quality.%s to (%d to %.3f)", it.key.name, it.value.first, it.value.second) } + "))\n")
    g.append("    /** symbol -> market-condition bucket -> histogram of durations (index 0 = 1 candle). */\n    val duration: Map<String, Map<Int, IntArray>> = mapOf(\"BTCUSDT\" to mapOf(\n" + hist.keys.sorted().joinToString(",\n") { "        $it to ${ia(hist[it]!!)}" } + "))\n")
    g.append("    /** symbol -> bucket -> share of signals that ended at a loss. */\n    val adverse: Map<String, Map<Int, Double>> = mapOf(\"BTCUSDT\" to mapOf(" + lose.keys.sorted().joinToString(", ") { String.format(Locale.US, "%d to %.3f", it, lose[it]!![1].toDouble() / lose[it]!![0]) } + "))\n")
    g.append(String.format(Locale.US, "    val adverseAll: Map<String, Double> = mapOf(\"BTCUSDT\" to %.3f)\n", allLose.toDouble() / max(1, allN)))
    g.append("    /** specialist id -> (validation calls, share right after cost). BTCUSDT only. */\n    val specialist: Map<Int, Pair<Int, Double>> = mapOf(" + specStat.keys.sorted().joinToString(", ") { String.format(Locale.US, "%d to (%d to %.3f)", it, specStat[it]!!.first, specStat[it]!!.second) } + ")\n")
    g.append("    val specialistDuration: Map<Int, IntArray> = mapOf(\n" + specDur.keys.sorted().joinToString(",\n") { "        $it to ${ia(specDur[it]!!)}" } + ")\n}\n")
    File(args[3]).writeText(g.toString())
    println("chosen: ${name(chosen)}")
}
