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

    out("# BTC Signal 5.1 — Laboratório de scalping: três perfis")
    out(); out("Dados reais Binance BTCUSDT M1, ${d(trainA)} a ${d(n - 1)} (${n - trainA} candles). Custo por operação: US$ $cost por 1 BTC (spread da corretora).")
    out("Tudo aqui é simulação sobre preços históricos: nenhuma ordem real foi enviada. Entrada e saída no fechamento do candle M1; nenhum dado futuro entra no sinal.")
    out("Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto, então não participam deste teste. XAUUSD não foi testado: não há histórico da corretora.")
    out("Os parâmetros dos perfis foram definidos antes de rodar o teste e não foram ajustados para melhorar o resultado. Treino, validação e teste aparecem lado a lado.")

    // ---- 1. the three profiles ----
    val profiles = ScalpProfile.entries.map { it to ScalpProfiles.config(it) }
    val engines = ScalpProfile.entries.associateWith { ScalpProfiles.engine(cfg, ScalpProfiles.defaults(it)) }
    fun sim(p: ScalpProfile, sc: ScalpConfig, from: Int, to: Int): List<ScalpTrade> {
        var st = ScalpStateData(); val tr = ArrayList<ScalpTrade>(); val ec = engines.getValue(p)
        for (i in from until to) { val s = ScalpEngine.step(st, f, i, times, ec, sc, inst, detail = false); st = s.state; s.closed?.let { tr += it } }
        return tr
    }
    val res = arrayOfNulls<List<ScalpTrade>>(profiles.size)
    IntStream.range(0, profiles.size).parallel().forEach { res[it] = sim(profiles[it].first, profiles[it].second, trainA, n) }
    fun part(t: List<ScalpTrade>, a: Int, b: Int) = t.filter { it.entryTime >= times[a] && (b >= n || it.entryTime < times[b]) }
    out(); out("## 1. Os três perfis")
    out(); out("| Perfil | Gatilhos | Nota mínima | Consenso | Saída (recuo) | Máx. candles | Intravela ao vivo |"); out("|---|---|---|---|---|---|---|")
    for ((p, sc) in profiles) out(String.format(Locale.US, "| %s | %s | %s | %.0f%% | %.2f ATR | %d | %s |", p.label, sc.setups.sortedBy { it.ordinal }.joinToString(", ") { it.label }, sc.minGrade!!.label, sc.threshold!! * 100, sc.trailAtr, sc.maxBars, if (sc.intrabar) "sim, após ${sc.confirmSeconds} s" else "não"))
    out(); out("A confirmação intravela do perfil ultra agressivo não pode ser medida aqui: o histórico público é de candles de 1 minuto, sem os negócios dentro do candle. Os números abaixo valem para entrada e saída no fechamento do candle. Ao vivo, com a intravela ligada, o perfil ultra entra e sai antes do fechamento — esse comportamento não foi validado.")
    out(); out("## 2. Resultado por perfil"); out(); out("| Perfil · período " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (k in profiles.indices) for ((nm, a, b) in periods) out(ScalpMetrics(part(res[k]!!, a, b), days(a, b)).row("${profiles[k].first.label} · $nm"))
    out(); out("### Por tipo de gatilho (validação e teste)"); out(); out("| Perfil · gatilho · período " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (k in profiles.indices) for (su in profiles[k].second.setups.sortedBy { it.ordinal }) for ((nm, a, b) in periods.drop(1)) out(ScalpMetrics(part(res[k]!!, a, b).filter { it.setup == su }, days(a, b)).row("${profiles[k].first.label} · ${su.label} · $nm"))
    out(); out("### Teste fora da amostra com custo maior (slippage e latência)")
    out(); out("A latência é aproximada por custo extra: cada dólar a mais representa entrar e sair um pouco pior do que o fechamento do candle.")
    out(); out("| Perfil · custo total " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (k in profiles.indices) for (x in listOf(0.0, 2.0, 4.0)) out(ScalpMetrics(part(res[k]!!, testA, n), days(testA, n), x).row("${profiles[k].first.label} · US$ ${cost + x}"))
    out(); out("### Resultado antes do custo (teste)")
    out(); out("Mostra se o gatilho tem alguma vantagem bruta; o custo de US$ $cost foi somado de volta.")
    out(); out("| Perfil " + ScalpMetrics.HEAD.replace("\n|", "\n|---|"))
    for (k in profiles.indices) out(ScalpMetrics(part(res[k]!!, testA, n), days(testA, n), -cost).row(profiles[k].first.label))
    val chosen = profiles[0].second

    // ---- 2. per-candle pass: triggers, families, specialists ----
    val trigP = Array(3) { ByteArray(n) }; val gradeP = Array(3) { ByteArray(n) }; val bucket = ByteArray(n)
    val fam = Array(Group.entries.size) { FloatArray(n) { Float.NaN } }; val spec = Array(Specialists.COUNT) { ByteArray(n) { 2 } }
    IntStream.range(trainA, n).parallel().forEach { i ->
        val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw); val v = ConsensusEngine.view(f, i, cfg, rg)
        bucket[i] = DurationModel.bucket(f, i, cfg).toByte()
        for (k in profiles.indices) { val ec = engines.getValue(profiles[k].first); val vv = if (k == 0) v else ConsensusEngine.view(f, i, ec, rg)
            val t = ScalpEngine.trigger(f, i, vv, sw, rg, ec, profiles[k].second); trigP[k][i] = t.dir.toByte(); gradeP[k][i] = t.grade.ordinal.toByte() }
        for (g in Group.entries) fam[g.ordinal][i] = v.groupMean(g).toFloat()
        val c = AgentContext(f, i, times[i], v, rg, sw, inst, cfg, null, times[i] / 60_000, cost)
        for (id in 1..Specialists.COUNT) spec[id - 1][i] = Specialists.dirOf(id, c).toByte()
    }
    /** (calls, share that ended in profit after cost, mean result) of directional calls [dirAt] over [a, b), each followed with the trailing rule. */
    fun calls(a: Int, b: Int, sc: ScalpConfig = chosen, dirAt: (Int) -> Int): Triple<Int, Double, Double> {
        var c = 0; var w = 0; var s = 0.0
        for (i in a until b - 31) { val dd = dirAt(i); if (dd == 0 || dd == 2 || f.atr[i].isNaN() || f.atr[i] <= 0) continue
            val (_, px) = ScalpEngine.trailOutcome(f, i, dd, sc.trailAtr, sc.maxBars); val p = (px - f.close[i]) * dd - cost; c++; if (p > 0) w++; s += p }
        return Triple(c, if (c == 0) 0.0 else w.toDouble() / c, if (c == 0) 0.0 else s / c)
    }
    fun line(nm: String, x: Triple<Int, Double, Double>, y: Triple<Int, Double, Double>) = String.format(Locale.US, "| %s | %d | %.1f%% | %.2f | %d | %.1f%% | %.2f |", nm, x.first, x.second * 100, x.third, y.first, y.second * 100, y.third)
    val head2 = "Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |\n|---|---|---|---|---|---|---|"

    out(); out("## 3. Cada família de indicadores sozinha")
    out(); out("Chamada = a média dos votos da família passa de 0,5 para um lado. Cada chamada é seguida com a mesma regra de saída (recuo de ${chosen.trailAtr} ATR, máximo ${chosen.maxBars} candles).")
    out(); out("| Família | $head2")
    for (g in Group.entries) { fun dirAt(i: Int) = fam[g.ordinal][i].let { if (it.isNaN()) 0 else if (it >= 0.5f) 1 else if (it <= -0.5f) -1 else 0 }
        out(line(g.label, calls(valA, testA, chosen, ::dirAt), calls(testA, n, chosen, ::dirAt))) }

    out(); out("## 4. Qualidade do sinal e confiança calibrada, por perfil")
    out(); out("Cada gatilho do perfil, por nota, seguido com a regra de saída do próprio perfil. A confiança mostrada no aplicativo é o acerto líquido da validação.")
    out(); out("| Perfil · qualidade | $head2")
    val qual = HashMap<String, HashMap<Quality, Pair<Int, Double>>>()
    for (k in profiles.indices) for (q in Grade.entries) { fun dirAt(i: Int) = if (trigP[k][i].toInt() != 0 && gradeP[k][i].toInt() == q.ordinal) trigP[k][i].toInt() else 0
        val v = calls(valA, testA, profiles[k].second, ::dirAt); if (v.first == 0) continue
        out(line("${profiles[k].first.label} · ${q.label}", v, calls(testA, n, profiles[k].second, ::dirAt))); if (v.first >= 100) qual.getOrPut("BTCUSDT/" + profiles[k].first.name) { HashMap() }[Quality.of(q)] = v.first to v.second }

    out(); out("## 5. Especialistas")
    out(); out("Chamada = o especialista toma um lado no candle. Mesma regra de saída. O livro de ofertas não tem histórico, então o especialista de liquidez foi medido só pelas varreduras.")
    out(); out("| # | Especialista | $head2")
    val specStat = HashMap<Int, Pair<Int, Double>>(); val specDur = HashMap<Int, IntArray>()
    for (id in (1..Specialists.COUNT).filter { it != Specialists.RISK }) { fun dirAt(i: Int) = spec[id - 1][i].toInt()
        val v = calls(valA, testA, chosen, ::dirAt); out("| $id " + line(Specialists.titles[id - 1], v, calls(testA, n, chosen, ::dirAt))); if (v.first >= 100) specStat[id] = v.first to v.second
        val h = IntArray(DurationModel.MAX); for (i in trainA until testA - 31) { val dd = dirAt(i); if (dd == 0 || dd == 2 || f.atr[i].isNaN() || f.atr[i] <= 0) continue; h[ScalpEngine.trailOutcome(f, i, dd, chosen.trailAtr, chosen.maxBars).first - 1]++ }
        if (h.sum() >= DurationModel.MIN_SAMPLES) specDur[id] = h }

    // ---- 3. duration model, one per profile ----
    out(); out("## 6. Duração das operações em candles, por perfil")
    out(); out("Duração = candles até a regra de saída do perfil encerrar o movimento. Histórico de treino + validação, por condição de mercado no candle do sinal.")
    val histAll = HashMap<String, HashMap<Int, IntArray>>(); val loseAll = HashMap<String, HashMap<Int, IntArray>>(); val adverseAll = HashMap<String, Double>()
    for (k in profiles.indices) { val sc = profiles[k].second; val key = "BTCUSDT/" + profiles[k].first.name; val trig = trigP[k]
        val hist = HashMap<Int, IntArray>(); val lose = HashMap<Int, IntArray>(); var allN = 0; var allLose = 0
        for (i in trainA until testA - 31) { val dd = trig[i].toInt(); if (dd == 0) continue
            val (kk, px) = ScalpEngine.trailOutcome(f, i, dd, sc.trailAtr, sc.maxBars); val b = bucket[i].toInt()
            hist.getOrPut(b) { IntArray(DurationModel.MAX) }[kk - 1]++; val l = lose.getOrPut(b) { IntArray(2) }; l[0]++; allN++
            if ((px - f.close[i]) * dd - cost <= 0) { l[1]++; allLose++ } }
        histAll[key] = hist; loseAll[key] = lose; adverseAll[key] = allLose.toDouble() / max(1, allN)
        out(); out("### ${profiles[k].first.label} (recuo ${String.format(Locale.US, "%.2f", sc.trailAtr)} ATR, máximo ${sc.maxBars} candles)")
        out(); out("| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |"); out("|---|---|---|---|---|")
        for (b in hist.keys.sorted()) { val h = hist[b]!!; val l = lose[b]!!
            out(String.format(Locale.US, "| %s | %d | %d–%d | %d–%d | %.1f%% |", DurationModel.describe(b), l[0], DurationModel.remaining(h, 0, 0.25), DurationModel.remaining(h, 0, 0.75), DurationModel.remaining(h, 0, 0.10), DurationModel.remaining(h, 0, 0.90), 100.0 * l[1] / l[0])) }
        var tn = 0; var in50 = 0; var in80 = 0
        for (i in testA until n - 31) { val dd = trig[i].toInt(); if (dd == 0) continue; val h = hist[bucket[i].toInt()] ?: continue
            val kk = ScalpEngine.trailOutcome(f, i, dd, sc.trailAtr, sc.maxBars).first; tn++
            if (kk >= DurationModel.remaining(h, 0, 0.25) && kk <= DurationModel.remaining(h, 0, 0.75)) in50++
            if (kk >= DurationModel.remaining(h, 0, 0.10) && kk <= DurationModel.remaining(h, 0, 0.90)) in80++ }
        out(); out(String.format(Locale.US, "Conferência no teste (%d sinais): %.1f%% das durações reais caíram na faixa \"mais provável\" e %.1f%% no \"intervalo esperado\".", tn, 100.0 * in50 / max(1, tn), 100.0 * in80 / max(1, tn))) }

    // ---- 4. speed ----
    val m = 3000; val stepMicros = profiles.map { (p, sc) -> var st = ScalpStateData(); val t0 = System.nanoTime()
        for (i in n - m until n) st = ScalpEngine.step(st, f, i, times, engines.getValue(p), sc, inst, detail = true).state
        p.label + " " + (System.nanoTime() - t0) / 1000 / m + " µs" }.joinToString(", ")
    val win = candles.subList(n - 500, n); val t1 = System.nanoTime(); repeat(20) { Features(Series(win), Indicators.all(), keepValues = true) }
    val featMs = (System.nanoTime() - t1) / 1e6 / 20
    out(); out("## 7. Velocidade")
    out(); out(String.format(Locale.US, "Neste computador de teste: recalcular os indicadores sobre a janela de 500 candles leva %.1f ms e a decisão completa do motor, por perfil: %s. No celular os tempos são maiores; o painel mostra a latência medida em cada análise.", featMs, stepMicros))
    File(args[2]).writeText(sb.toString())

    // ---- generated calibration tables ----
    fun ia(h: IntArray) = "intArrayOf(" + h.joinToString(",") + ")"
    val g = StringBuilder("package btc.engine\n\n/** Calibration tables of the scalping engine. GENERATED by `Backtest scalp` from real data (${d(trainA)} to ${d(testA)}); do not edit by hand. */\nobject ScalpStats {\n")
    g.append("    /** \"SYMBOL/PROFILE\" -> quality -> (validation signals, share that ended in profit after cost). */\n    val quality: Map<String, Map<Quality, Pair<Int, Double>>> = mapOf(" + qual.keys.sorted().joinToString(",\n        ") { key -> "\"$key\" to mapOf(" + qual[key]!!.entries.sortedBy { it.key }.joinToString(", ") { String.format(Locale.US, "Quality.%s to (%d to %.3f)", it.key.name, it.value.first, it.value.second) } + ")" } + ")\n")
    g.append("    /** \"SYMBOL/PROFILE\" -> market-condition bucket -> histogram of durations (index 0 = 1 candle). */\n    val duration: Map<String, Map<Int, IntArray>> = mapOf(\n" + histAll.keys.sorted().joinToString(",\n") { key -> "        \"$key\" to mapOf(\n" + histAll[key]!!.keys.sorted().joinToString(",\n") { "            $it to ${ia(histAll[key]!![it]!!)}" } + ")" } + ")\n")
    g.append("    /** \"SYMBOL/PROFILE\" -> bucket -> share of signals that ended at a loss. */\n    val adverse: Map<String, Map<Int, Double>> = mapOf(" + loseAll.keys.sorted().joinToString(",\n        ") { key -> "\"$key\" to mapOf(" + loseAll[key]!!.keys.sorted().joinToString(", ") { String.format(Locale.US, "%d to %.3f", it, loseAll[key]!![it]!![1].toDouble() / loseAll[key]!![it]!![0]) } + ")" } + ")\n")
    g.append("    val adverseAll: Map<String, Double> = mapOf(" + adverseAll.keys.sorted().joinToString(", ") { String.format(Locale.US, "\"%s\" to %.3f", it, adverseAll[it]) } + ")\n")
    g.append("    /** specialist id -> (validation calls, share right after cost). BTCUSDT only. */\n    val specialist: Map<Int, Pair<Int, Double>> = mapOf(" + specStat.keys.sorted().joinToString(", ") { String.format(Locale.US, "%d to (%d to %.3f)", it, specStat[it]!!.first, specStat[it]!!.second) } + ")\n")
    g.append("    val specialistDuration: Map<Int, IntArray> = mapOf(\n" + specDur.keys.sorted().joinToString(",\n") { "        $it to ${ia(specDur[it]!!)}" } + ")\n}\n")
    File(args[3]).writeText(g.toString())
}
