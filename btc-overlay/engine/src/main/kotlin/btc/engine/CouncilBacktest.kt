package btc.engine

import java.io.File
import java.time.Instant
import java.util.stream.IntStream
import kotlin.math.max

/**
 * Backtest of the 15-specialist council on real 1-minute data: `council <csv> <report.md> [cost]`.
 * Each specialist is called exactly as in the app (same code, closed candles only). Entries are
 * taken at the close of the decision candle; the technical stop and target are checked against
 * the following candles' high/low (when both are touched in one candle the stop is assumed first).
 */
fun councilBacktest(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(3)?.toDouble() ?: 6.4
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val trainA = max(400, idx("2025-01-01")); val valA = idx("2026-01-01"); val testA = idx("2026-07-01")
    val periods = listOf(Triple("Treino 2025", trainA, valA), Triple("Validação 2026-S1", valA, testA), Triple("Teste 2026-S2", testA, n))
    val all = Agents.specialists(); val voters = all.filter { it.id <= 12 }
    val risk = all.first { it.id == Agents.RISK }; val exitAgent = all.first { it.id == Agents.EXIT }
    val H = PerformanceBook.HORIZON

    // ---- pass 1: every specialist on every closed candle (flat market view) ----
    val stance = Array(12) { ByteArray(n) { 2 } }; val strength = Array(12) { FloatArray(n) }; val veto = BooleanArray(n) { true }
    val regimeAt = ByteArray(n); val sidewaysAt = ByteArray(n); val signalAt = ByteArray(n)
    fun ctx(i: Int, pos: PositionInfo?): AgentContext {
        val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw)
        return AgentContext(f, i, times[i], ConsensusEngine.view(f, i, cfg, rg), rg, sw, inst, cfg, pos, times[i] / 60_000, cost)
    }
    IntStream.range(trainA, n).parallel().forEach { i ->
        val c = ctx(i, null); regimeAt[i] = c.regime.ordinal.toByte(); sidewaysAt[i] = c.sideways.toByte()
        signalAt[i] = EngineSignal.of(f, i, c.view, c.sideways, c.regime, cfg).toByte()
        for (a in voters) { val r = a.analyse(c); stance[a.id - 1][i] = if (r.stance == Stance.INDISPONIVEL) 2 else r.dir.toByte(); strength[a.id - 1][i] = r.strength.toFloat() }
        veto[i] = risk.analyse(c).veto
    }
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun d(i: Int) = Instant.ofEpochMilli(times[minOf(i, n - 1)]).toString().take(10)
    out("# BTC Signal 4.0 — Backtest do conselho de 15 especialistas")
    out(); out("Dados reais Binance BTCUSDT 1m, ${d(trainA)} a ${d(n - 1)} (${n - trainA} velas). Custo por operação: US$ $cost por 1 BTC (spread).")
    out("Decisão só em vela fechada. Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto: nesses dados o especialista 10 fica sempre indisponível e o 11 usa só o basis perpétuo-spot. XAUUSD não foi testado (sem histórico da corretora neste servidor).")

    // ---- per-specialist accuracy ----
    out(); out("## Acerto de cada especialista (chamada direcional avaliada $H velas depois)")
    out(); out("Acerto bruto = o preço andou a favor. Acerto líquido = andou a favor mais do que o custo de US$ $cost. Expectativa em US$ por 1 BTC, já com custo.")
    out(); out("| # | Especialista | Período | Chamadas | % das velas | Acerto bruto | Acerto líquido | Expectativa |"); out("|---|---|---|---|---|---|---|---|")
    val book = PerformanceBook()
    for (a in voters) for ((name, from, to) in periods) {
        var calls = 0; var gross = 0; var net = 0; var sum = 0.0
        for (i in from until to - H) { val s = stance[a.id - 1][i].toInt(); if (s == 0 || s == 2) continue
            val mv = s * (f.close[i + H] - f.close[i]); calls++; if (mv > 0) gross++; if (mv > cost) net++; sum += mv - cost
            book.record(a.id, inst, if (from == trainA) Sample.TREINO else Sample.VALIDACAO, ((times[i] / 3_600_000) % 24).toInt(), VolBucket.of(f.atrPct[i]), mv - cost) }
        out(if (calls == 0) "| ${a.id} | ${a.name} | $name | 0 | 0% | – | – | – |"
            else String.format("| %d | %s | %s | %d | %.1f%% | %.1f%% | %.1f%% | %.2f |", a.id, a.name, name, calls, 100.0 * calls / (to - from), 100.0 * gross / calls, 100.0 * net / calls, sum / calls))
    }
    File(args[2]).resolveSibling("council-performance.txt").writeText(book.serialize())

    // ---- pass 2: trading simulation per council configuration ----
    val dummy = ctx(trainA, null)
    fun simulate(cc: CouncilConfig, from: Int, to: Int, withExit: Boolean): List<Trade> {
        val targetR = cc.targetR
        val council = Council(cc, all); val trades = ArrayList<Trade>(); var i = from
        while (i < to - 1) {
            if (veto[i]) { i++; continue }
            var b = 0; var s = 0
            for (k in 0 until 12) { val v = stance[k][i].toInt(); if (v == 1) b++ else if (v == -1) s++ }
            if (max(b, s) < cc.minAgents) { i++; continue }
            val reports = ArrayList<Report>(14)
            for (k in 0 until 12) { val v = stance[k][i].toInt(); reports += Report(k + 1, when (v) { 1 -> Stance.COMPRA; -1 -> Stance.VENDA; 2 -> Stance.INDISPONIVEL; else -> Stance.NEUTRO }, strength[k][i].toDouble(), emptyList(), emptyList(), times[i]) }
            reports += Report(Agents.RISK, Stance.NEUTRO, 1.0, emptyList(), emptyList(), times[i]); reports += Report(Agents.EXIT, Stance.NEUTRO, 0.0, emptyList(), emptyList(), times[i])
            val dec = council.decide(AgentContext(f, i, times[i], dummy.view, Regime.entries[regimeAt[i].toInt()], sidewaysAt[i].toInt(), inst, cfg, null, times[i] / 60_000, cost, engineSignal = signalAt[i].toInt()), reports)
            if (dec.dir == 0) { i++; continue }
            val dir = dec.dir; val entry = f.close[i]; val dist = cc.stopAtr * f.atr[i]; val stop = entry - dir * dist; val target = entry + dir * targetR * dist
            var pos = PositionInfo(dir, entry, times[i], times[i] / 60_000, Grade.A, Regime.entries[regimeAt[i].toInt()], entry, entry)
            var j = i + 1; var exitPx = Double.NaN; var reason = ""
            while (j < to) {
                val hi = f.s.h[j]; val lo = f.s.l[j]
                if ((if (dir > 0) lo <= stop else hi >= stop)) { exitPx = stop; reason = "stop"; break }
                if ((if (dir > 0) hi >= target else lo <= target)) { exitPx = target; reason = "alvo"; break }
                pos = pos.copy(best = if (dir > 0) max(pos.best, hi) else minOf(pos.best, lo), worst = if (dir > 0) minOf(pos.worst, lo) else max(pos.worst, hi))
                if (withExit && exitAgent.analyse(ctx(j, pos)).stance == Stance.SAIR) { exitPx = f.close[j]; reason = "saída"; break }
                j++
            }
            if (j >= to) { j = to - 1; exitPx = f.close[j]; reason = "fim do período" }
            trades += Trade(dir, times[i], times[j], entry, exitPx, (exitPx - entry) * dir - cost, j - i, Grade.A, pos.regime, reason, pos.mfe(), pos.mae())
            i = j + 1
        }
        return trades
    }
    fun days(a: Int, b: Int) = (b - a) / 1440.0
    class Cfg(val cc: CouncilConfig, val exit: Boolean) { val name get() = "limiar ${(cc.threshold * 100).toInt()}% · mín. ${cc.minAgents} · stop ${cc.stopAtr} ATR · alvo ${cc.targetR}R · ${if (cc.requireEngineSignal) "com" else "sem"} confirmação dos 86 · ${if (exit) "com" else "sem"} saída do Exit Specialist" }
    val grid = ArrayList<Cfg>()
    for (gate in listOf(false, true)) for (th in listOf(0.40, 0.60, 0.75, 0.90)) for (m in listOf(4, 6, 8)) for (st in listOf(1.5, 4.0, 8.0)) for (r in listOf(1.5, 3.0))
        grid += Cfg(CouncilConfig(threshold = th, minAgents = m, stopAtr = st, targetR = r, requireEngineSignal = gate), false)
    for (st in listOf(4.0, 8.0)) for (r in listOf(1.5, 3.0)) grid += Cfg(CouncilConfig(threshold = 0.40, minAgents = 4, stopAtr = st, targetR = r, requireEngineSignal = true), true)
    val res = grid.parallelStream().map { g -> simulate(g.cc, trainA, valA, g.exit).let { Metrics.of(it, days(trainA, valA)) } to simulate(g.cc, valA, testA, g.exit).let { Metrics.of(it, days(valA, testA)) } }.toList()
    out(); out("## Grade de configurações do conselho (escolha feita só com treino e validação)")
    out(); out("| Configuração | Treino: ops | FL | Líquido | Validação: ops | FL | Líquido |"); out("|---|---|---|---|---|---|---|")
    for ((k, g) in grid.withIndex()) out(String.format("| %s | %d | %.2f | %.0f | %d | %.2f | %.0f |", g.name, res[k].first.trades, res[k].first.profitFactor, res[k].first.net, res[k].second.trades, res[k].second.profitFactor, res[k].second.net))
    // choice: at least 100 trades in each period, best worst-case profit factor of the two
    val ok = grid.indices.filter { res[it].first.trades >= 100 && res[it].second.trades >= 100 }
    val best = ok.maxByOrNull { minOf(res[it].first.profitFactor, res[it].second.profitFactor) }
    out(); if (best == null) { out("Nenhuma configuração teve 100 operações nos dois períodos."); File(args[2]).writeText(sb.toString()); return }
    val g = grid[best]
    out("**Escolhida (melhor fator de lucro mínimo entre treino e validação, com ≥ 100 operações em cada): ${g.name}.**")
    out(); out("## Resultado da configuração escolhida"); out()
    out("| Período | Operações | Por dia | Acerto | Fator de lucro | Líquido US$/BTC | Rebaixamento máx. | Duração média (velas) |"); out("|---|---|---|---|---|---|---|---|")
    for ((name, from, to) in periods) {
        val tr = simulate(g.cc, from, to, g.exit); val m = Metrics.of(tr, days(from, to))
        out(String.format("| %s%s | %d | %.1f | %.1f%% | %.2f | %.0f | %.0f | %.1f |", name, if (from == testA) " (fora da amostra)" else "", m.trades, m.trades / days(from, to), m.winRate, m.profitFactor, m.net, m.maxDrawdown, tr.map { it.bars }.average()))
        if (from == testA) { out(); out("Saídas no teste: " + tr.groupingBy { it.reason }.eachCount().entries.joinToString { "${it.key} ${it.value}" } + ".") }
    }
    File(args[2]).writeText(sb.toString())
}
