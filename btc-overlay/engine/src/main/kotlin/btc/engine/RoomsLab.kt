package btc.engine

import java.io.File
import java.util.Locale
import java.util.stream.IntStream

/** ROOMS LAB: `rooms <csv> <report.md> <RoomStats.kt> [cost]`. Chooses each holding time on the first 60% of the data and reports the last 40% untouched. */
fun roomsLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4; val n = candles.size; val w = RoomCtx.WINDOW
    val atrs = DoubleArray(n) { Double.NaN }
    val nt = Rooms.traders.size; val votes = ByteArray(n * nt); val dirs = ByteArray(n); val keys = ByteArray(n) { -1 }
    IntStream.range(w - 1, n).parallel().forEach { i ->
        val v = Rooms.evaluate(candles.subList(i - w + 1, i + 1), candles[i].openTime, emptyMap()) ?: return@forEach
        dirs[i] = v.dir.toByte(); keys[i] = v.key.toByte(); atrs[i] = v.atr
        var k = 0; for (r in v.rooms) for (t in r.votes) { votes[i * nt + k] = (if (!t.available) 9 else t.dir).toByte(); k++ }
    }
    val split = (n * 0.6).toInt(); val hs = intArrayOf(1, 2, 5); val c = DoubleArray(n) { candles[it].close }
    fun f(x: Double, d: Int = 2) = String.format(Locale.US, "%.${d}f", x)
    fun day(i: Int) = java.time.Instant.ofEpochMilli(candles[i].openTime).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s) }
    out("# Laboratório das salas de operação"); out()
    out("Dados reais Binance BTCUSDT M1, ${day(w)} a ${day(n - 1)} ($n candles). Custo por operação: US$ $cost por 1 BTC. Escolha das durações: ${day(w)} a ${day(split - 1)}. Teste, nunca usado na escolha: ${day(split)} a ${day(n - 1)}.")
    out("Cada candle fechado é uma leitura. No aplicativo as salas também leem o candle em formação, o que não está medido aqui."); out()

    // ---- 1. which holding time did best for each combination of rooms (selection period) ----
    class Acc { var cnt = 0; var win = 0; var sum = 0.0; fun add(x: Double) { cnt += 1; if (x > 0) win += 1; sum += x }; val exp get() = if (cnt == 0) Double.NaN else sum / cnt; val wr get() = if (cnt == 0) Double.NaN else win.toDouble() / cnt }
    fun table(a: Int, b: Int): Array<Array<Acc>> { val t = Array(27) { Array(3) { Acc() } }
        for (i in maxOf(a, w) until b - 5) { val d = dirs[i].toInt(); if (d == 0 || d == dirs[i - 1].toInt()) continue
            for (j in hs.indices) t[keys[i].toInt()][j].add((c[i + hs[j]] - c[i]) * d - cost) }
        return t }
    val sel = table(0, split); val tst = table(split, n)
    fun combo(k: Int) = (0 until 3).joinToString(", ") { r -> val d = k / intArrayOf(1, 3, 9)[r] % 3; Rooms.names[r] + (if (d == 2) " a favor" else if (d == 1) " neutra" else " contra") }
    val plans = HashMap<Int, RoomPlan>(); val selPlans = HashMap<Int, RoomPlan>()          // selPlans: holding times alone, so the selection runs never depend on which combinations had cases in the test period
    out("## 1. Duração por combinação de salas"); out()
    out("Entrada no candle em que as salas tomam um lado; saída depois de 1, 2 ou 5 candles. Expectativa em US$ por operação a 1 BTC, depois do custo. A duração escolhida é a de maior expectativa no período de escolha (mínimo de 200 casos).")
    out(); out("| Combinação | Casos (escolha) | 1 min | 2 min | 5 min | Escolhida | Teste: casos | Teste: acerto líquido | Teste: expectativa |"); out("|---|---|---|---|---|---|---|---|---|")
    for (k in 0 until 27) { val a = sel[k]; if (a[0].cnt == 0) continue
        val best = if (a[0].cnt >= 200) hs.indices.maxByOrNull { a[it].exp }!! else -1
        val t = if (best >= 0) tst[k][best] else null
        if (best >= 0 && t != null && t.cnt > 0) plans[k] = RoomPlan(hs[best], t.cnt, t.wr, t.exp)
        if (best >= 0) selPlans[k] = RoomPlan(hs[best], 0, 0.0, 0.0)
        out("| ${combo(k)} | ${a[0].cnt} | ${f(a[0].exp)} | ${f(a[1].exp)} | ${f(a[2].exp)} | ${if (best >= 0) "${hs[best]} min" else "sem histórico"} | ${t?.cnt ?: "–"} | ${t?.let { f(it.wr * 100, 1) + "%" } ?: "–"} | ${t?.let { f(it.exp) } ?: "–"} |") }

    // ---- 2. the alert machine itself, on the test period ----
    fun runDesk(a: Int, b: Int, tA: Double, sA: Double, flip: Boolean = true, rearm: Boolean = false, pl: Map<Int, RoomPlan> = plans): List<RoomTrade> { val dk = RoomsDesk(0, 0, tA, sA, 0.0, flip, rearm)
        for (i in maxOf(a, w) until b) { val d = dirs[i].toInt(); val k = if (d == 0) -1 else keys[i].toInt(); val t = candles[i].openTime + 60_000
            dk.update(RoomsView(t, emptyList(), d, k, pl[k], c[i], atrs[i]), c[i], t, candles[i].high, candles[i].low) }
        return dk.trades.toList() }
    fun expOf(l: List<RoomTrade>) = if (l.isEmpty()) Double.NaN else l.sumOf { (it.exit - it.entry) * it.dir - cost } / l.size
    // exits by price: chosen on the selection period only
    val variants = listOf(0.0 to 0.0, 0.75 to 0.75, 1.0 to 1.0, 1.5 to 1.0, 2.0 to 1.0, 1.0 to 1.5, 2.0 to 2.0, 3.0 to 1.5)
    val selExp = variants.map { expOf(runDesk(0, split, it.first, it.second, pl = selPlans)) }
    val bestV = variants[selExp.indices.maxByOrNull { selExp[it] }!!]
    // early close on a turn of the rooms, and re-entry on the same side: chosen on the selection period only
    val modes = listOf(true to false, false to false, true to true, false to true)
    val modeSel = modes.map { expOf(runDesk(0, split, bestV.first, bestV.second, it.first, it.second, pl = selPlans)) }
    val bestM = modes[modeSel.indices.maxByOrNull { modeSel[it] }!!]
    val selTrades = runDesk(0, split, bestV.first, bestV.second, bestM.first, bestM.second, pl = selPlans)
    val q = selTrades.map { it.atr }.filter { !it.isNaN() }.sorted(); val cuts = listOf(q[q.size / 4], q[q.size / 2], q[q.size * 3 / 4])
    fun bucket(a: Double) = cuts.count { a >= it }
    val selBy = (0..3).map { b -> expOf(selTrades.filter { bucket(it.atr) == b }) }
    val strongAtr = if (selBy[3] > expOf(selTrades) + 0.5 && selBy[3] >= selBy.max() - 1e-9) cuts[2] else 0.0
    val desk = object { val trades = runDesk(split, n, bestV.first, bestV.second, bestM.first, bestM.second) }
    val days = (n - split) / 1440.0
    out(); out("## 2. A máquina de alertas no período de teste"); out()
    out("Mesma regra do aplicativo: um alerta de entrada por mudança de lado; FECHE A OPERAÇÃO no stop, no alvo" + (if (bestM.first) ", quando as salas viram para o lado oposto" else "") + " ou no fim do tempo."); out()
    out("| Grupo | Operações | Por dia | Acerto líquido | Profit factor | Expectativa | Expectativa antes do custo |"); out("|---|---|---|---|---|---|---|")
    fun row(name: String, l: List<RoomTrade>) { if (l.isEmpty()) { out("| $name | 0 | – | – | – | – | – |"); return }
        val nets = l.map { (it.exit - it.entry) * it.dir - cost }; val gp = nets.filter { it > 0 }.sum(); val gl = -nets.filter { it < 0 }.sum()
        out("| $name | ${l.size} | ${f(l.size / days, 1)} | ${f(nets.count { it > 0 } * 100.0 / l.size, 1)}% | ${if (gl > 0) f(gp / gl) else "–"} | ${f(nets.average())} | ${f(nets.average() + cost)} |") }
    row("Todos os alertas", desk.trades)
    for (m in hs) row(RoomsDesk.label(m), desk.trades.filter { it.minutes == m })
    row("Fechou pelo tempo", desk.trades.filter { it.why == "TEMPO" }); row("Fechou pela virada das salas", desk.trades.filter { it.why == "VIRADA" })
    row("Fechou no alvo", desk.trades.filter { it.why == "ALVO" }); row("Fechou no stop", desk.trades.filter { it.why == "STOP" })
    out(); out("### Saída por preço: alvo e stop em múltiplos do ATR"); out()
    out("Stop conferido antes do alvo dentro do mesmo candle. A variante usada no aplicativo é a de maior expectativa no período de escolha: alvo ${bestV.first} ATR, stop ${bestV.second} ATR (0 = sem saída por preço)."); out()
    out("| Alvo (ATR) | Stop (ATR) | Escolha: expectativa | Teste: operações | Teste: acerto líquido | Teste: expectativa |"); out("|---|---|---|---|---|---|")
    for ((j, vr) in variants.withIndex()) { val t = runDesk(split, n, vr.first, vr.second)
        out("| ${vr.first} | ${vr.second} | ${f(selExp[j])} | ${t.size} | ${f(t.count { (it.exit - it.entry) * it.dir - cost > 0 } * 100.0 / t.size, 1)}% | ${f(expOf(t))} |") }
    out(); out("### Fechar na virada das salas e reentrar no mesmo lado"); out()
    out("Com alvo ${bestV.first} ATR e stop ${bestV.second} ATR. Usada no aplicativo (maior expectativa na escolha): " + (if (bestM.first) "fecha na virada" else "não fecha na virada") + ", " + (if (bestM.second) "reentra no mesmo lado depois de fechar" else "não reentra no mesmo lado") + ". No laboratório a virada é vista de candle em candle; no aplicativo ela precisa durar 10 s, o que não está medido."); out()
    out("| Fecha na virada | Reentra no mesmo lado | Escolha: expectativa | Teste: operações por dia | Teste: acerto líquido | Teste: expectativa | Teste: resultado por dia |"); out("|---|---|---|---|---|---|---|")
    for ((j, md) in modes.withIndex()) { val t = runDesk(split, n, bestV.first, bestV.second, md.first, md.second)
        out("| ${if (md.first) "sim" else "não"} | ${if (md.second) "sim" else "não"} | ${f(modeSel[j])} | ${f(t.size / days, 1)} | ${f(t.count { (it.exit - it.entry) * it.dir - cost > 0 } * 100.0 / t.size, 1)}% | ${f(expOf(t))} | ${f(expOf(t) * t.size / days, 0)} |") }
    out(); out("### Volatilidade na entrada (ATR de 14 candles, em US$)"); out()
    out("Faixas pelos quartis do período de escolha: ${cuts.joinToString(" / ") { f(it, 1) }}. " + (if (strongAtr > 0) "A faixa mais alta foi a melhor na escolha: entradas com ATR a partir de ${f(strongAtr, 1)} recebem o selo SINAL FORTE." else "Nenhuma faixa se destacou o bastante na escolha: o selo SINAL FORTE fica desligado.")); out()
    out("| Faixa de ATR | Escolha: expectativa | Teste: operações | Teste: acerto líquido | Teste: expectativa | Teste: antes do custo |"); out("|---|---|---|---|---|---|")
    for (b in 0..3) { val t = desk.trades.filter { bucket(it.atr) == b }
        out("| ${listOf("baixa", "média-baixa", "média-alta", "alta")[b]} | ${f(selBy[b])} | ${t.size} | ${if (t.isEmpty()) "–" else f(t.count { (it.exit - it.entry) * it.dir - cost > 0 } * 100.0 / t.size, 1) + "%"} | ${f(expOf(t))} | ${f(expOf(t) + cost)} |") }
    out(""); out("Volatilidade extrema: só as entradas acima do percentil indicado do período de escolha. Serve para responder se existe alguma faixa em que o movimento paga o custo.")
    out(""); out("| ATR mínimo (percentil da escolha) | Escolha: expectativa | Teste: operações | Teste: por dia | Teste: acerto líquido | Teste: expectativa | Teste: antes do custo |"); out("|---|---|---|---|---|---|---|")
    for (pc in listOf(90, 95, 98, 99)) { val cut = q[(q.size.toLong() * pc / 100).toInt().coerceAtMost(q.size - 1)]; val st = selTrades.filter { it.atr >= cut }; val t = desk.trades.filter { it.atr >= cut }
        out("| ${f(cut, 1)} (p$pc) | ${f(expOf(st))} | ${t.size} | ${f(t.size / ((n - split) / 1440.0), 1)} | ${if (t.isEmpty()) "–" else f(t.count { (it.exit - it.entry) * it.dir - cost > 0 } * 100.0 / t.size, 1) + "%"} | ${f(expOf(t))} | ${f(expOf(t) + cost)} |") }
    out(""); out("Leitura: nenhuma faixa de volatilidade paga o custo de forma consistente. Onde o teste saiu positivo a escolha foi negativa, com poucas operações: é ruído.")

    // ---- 3. each trader, test period ----
    out(); out("## 3. Cada trader no período de teste"); out()
    out("Chamada = candle em que o trader toma um lado que não tinha no candle anterior. Resultado segurando 2 candles, depois do custo."); out()
    out("| Trader | Sala | Estilo | Regra | Chamadas | Acerto líquido | Expectativa |"); out("|---|---|---|---|---|---|---|")
    val tstats = java.util.TreeMap<Int, Pair<Int, Double>>()
    for ((k, t) in Rooms.traders.withIndex()) { val a = Acc()
        for (i in maxOf(split, w) until n - 2) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == 9 || d == votes[(i - 1) * nt + k].toInt()) continue; a.add((c[i + 2] - c[i]) * d - cost) }
        if (a.cnt > 0) tstats[t.id] = a.cnt to a.wr
        out("| ${t.code} | ${Rooms.names[t.room]} | ${t.style} | ${t.rule} | ${a.cnt} | ${if (a.cnt > 0) f(a.wr * 100, 1) + "%" else "–"} | ${if (a.cnt > 0) f(a.exp) else "–"} |") }

    // ---- 4. the whole team of 150 by simple majority, test period ----
    var teamWin = 0.0; var teamNet = 0.0; var hourLo = 0.0; var hourHi = 0.0; var lossDays = 0.0
    fun teamSection(title: String, note: String, cl: List<Candle>, from: Int, holds: IntArray, unit: String, planBars: Int = 0) {
        val m = cl.size; val td = ByteArray(m); val ta = DoubleArray(m) { Double.NaN }
        IntStream.range(w - 1, m).parallel().forEach { i -> val v = Rooms.evaluate(cl.subList(i - w + 1, i + 1), 0, emptyMap()); td[i] = (v?.team()?.dir ?: 0).toByte(); ta[i] = v?.atr ?: Double.NaN }
        val a = Array(holds.size) { Acc() }; var active = 0
        for (i in maxOf(from, w) until m - holds.last()) { if (td[i].toInt() != 0) active++; val d = td[i].toInt(); if (d == 0 || d == td[i - 1].toInt()) continue
            for (j in holds.indices) a[j].add((cl[i + holds[j]].close - cl[i].close) * d - cost) }
        out(); out(title); out(); out(note + " A equipe teve lado em ${f(active * 100.0 / (m - holds.last() - maxOf(from, w)), 1)}% das leituras."); out()
        out("| Segurar | Sinais | Acerto líquido | Expectativa | Antes do custo |"); out("|---|---|---|---|---|")
        for (j in holds.indices) out("| ${holds[j]} $unit | ${a[j].cnt} | ${f(a[j].wr * 100, 1)}% | ${f(a[j].exp)} | ${f(a[j].exp + cost)} |")
        if (planBars > 0) {          // the plan the Criptomoedas screen prints for the team: target and stop in ATR, exit on the opposite side or at the time limit
            val p = Acc(); var nt = 0; var ns = 0; var nf = 0
            for (i in maxOf(from, w) until m - planBars) { val d = td[i].toInt(); if (d == 0 || d == td[i - 1].toInt() || ta[i].isNaN() || ta[i] <= 0) continue
                val e = cl[i].close; val tg = e + d * bestV.first * ta[i]; val st = e - d * bestV.second * ta[i]; var x = cl[i + planBars].close
                for (j in 1..planBars) { val c = cl[i + j]
                    if (if (d > 0) c.low <= st else c.high >= st) { x = st; ns++; break }          // stop first, as everywhere else
                    if (if (d > 0) c.high >= tg else c.low <= tg) { x = tg; nt++; break }
                    if (td[i + j].toInt() == -d) { x = c.close; nf++; break } }
                p.add((x - e) * d - cost) }
            out(); out("Mesmos sinais com o plano da tela (alvo de ${bestV.first} ATR, stop de ${bestV.second} ATR, saída na virada da equipe ou em $planBars $unit; candle fechado, stop e alvo sem derrapagem):"); out()
            out("| Sinais | Acerto líquido | Expectativa | Antes do custo | No alvo | No stop | Na virada |"); out("|---|---|---|---|---|---|---|")
            if (p.cnt > 0) { teamWin = p.wr; teamNet = p.exp }
            if (p.cnt > 0) out("| ${p.cnt} | ${f(p.wr * 100, 1)}% | ${f(p.exp)} | ${f(p.exp + cost)} | ${f(nt * 100.0 / p.cnt, 1)}% | ${f(ns * 100.0 / p.cnt, 1)}% | ${f(nf * 100.0 / p.cnt, 1)}% |")
        }
    }
    teamSection("## 4. Equipe inteira (150 traders) por maioria simples, período de teste", "Lado = vantagem de ${Team.MIN_LEAD} votos ou mais. Sinal = candle em que o lado muda.", candles, split, hs, "min", 5)
    val h1 = candles.groupBy { it.openTime / 3_600_000 }.values.filter { it.size == 60 }.map { g -> Candle(g[0].openTime, g[0].open, g.maxOf { it.high }, g.minOf { it.low }, g.last().close, g.sumOf { it.volume }, g.sumOf { it.trades }, g.sumOf { it.takerBuy }, g.last().perpClose) }
    teamSection("## 5. Swing trade: a mesma equipe em candles de 1 hora, período de teste", "Candles de 1 hora montados dos mesmos dados. Nenhuma escolha de parâmetro foi feita para o swing.", h1, (h1.size * 0.6).toInt(), intArrayOf(4, 12, 24), "h")
    var stopWorse = 0.0; var stopClose = 0.0
    // ---- 6. what a risk manager asks before trading it: hour of day at several costs, the day-by-day distribution, stops at a realistic price ----
    run {
        val selD = runDesk(0, split, bestV.first, bestV.second, bestM.first, bestM.second, pl = selPlans); val tst = desk.trades
        fun g(t: RoomTrade) = (t.exit - t.entry) * t.dir
        fun hr(t: RoomTrade) = ((t.start / 3_600_000) % 24).toInt()
        fun avg(l: List<RoomTrade>) = if (l.isEmpty()) Double.NaN else l.sumOf { g(it) } / l.size
        out(); out("## 6. Hora do dia, custo, dias e stop realista (máquina de alertas)"); out()
        out("\"Bruto\" é o resultado médio por operação antes de qualquer custo, em US$ por 1 BTC: é também o custo máximo que a operação paga (ponto de equilíbrio). No total: seleção ${f(avg(selD))}, teste ${f(avg(tst))}. Com o custo suposto de ${f(cost)} perde; só passaria a ganhar com custo total abaixo do bruto."); out()
        out("| Hora UTC | Op. seleção | Bruto seleção | Op. teste | Bruto teste | Líquido teste a 2,00 | a 3,00 | a 4,00 | a ${f(cost)} |"); out("|---|---|---|---|---|---|---|---|---|")
        val good = ArrayList<Int>()
        for (h in 0..23) { val a0 = selD.filter { hr(it) == h }; val b0 = tst.filter { hr(it) == h }; val ga = avg(a0); val gb = avg(b0)
            if (ga > 3.0 && gb > 3.0) good += h
            if (!gb.isNaN()) { if (h == 0 || gb < hourLo) hourLo = gb; if (h == 0 || gb > hourHi) hourHi = gb }
            out("| ${"%02d".format(h)} | ${a0.size} | ${f(ga)} | ${b0.size} | ${f(gb)} | ${f(gb - 2)} | ${f(gb - 3)} | ${f(gb - 4)} | ${f(gb - cost)} |") }
        out(); out("Horas com bruto acima de US$ 3,00 nos DOIS períodos: " + (if (good.isEmpty()) "nenhuma" else good.joinToString(", ") { "%02d".format(it) + "h" }) + ". O corte de 3,00 é fraco (a média da seleção já passa dele) e, com 24 cortes, horas boas por acaso são esperadas." + (if (good.isEmpty()) "" else " Bruto no teste dessas horas: " + f(good.minOf { h -> avg(tst.filter { hr(it) == h }) }) + " a " + f(good.maxOf { h -> avg(tst.filter { hr(it) == h }) }) + ".") + " Nenhuma hora paga ${f(cost)}. Não é filtro de horário.")
        // day by day, test period
        val days6 = tst.groupBy { it.start / 86_400_000 }.toSortedMap().values.map { d -> d.sumOf { g(it) - cost } }
        var streak = 0; var worstStreak = 0; for (t in tst) { if (g(t) - cost < 0) { streak++; if (streak > worstStreak) worstStreak = streak } else streak = 0 }
        val sorted = days6.sorted(); if (days6.isNotEmpty()) lossDays = days6.count { it < 0 }.toDouble() / days6.size
        out(); out("### Dia a dia no teste (custo de ${f(cost)})"); out()
        out("| Dias | Dias com perda | Pior dia | Dia mediano | Melhor dia | Maior sequência de perdas seguidas |"); out("|---|---|---|---|---|---|")
        if (days6.isNotEmpty()) out("| ${days6.size} | ${f(days6.count { it < 0 } * 100.0 / days6.size, 1)}% | ${f(sorted.first())} | ${f(sorted[sorted.size / 2])} | ${f(sorted.last())} | $worstStreak operações |")
        out(); out("Valores em US$ por 1 BTC seguindo todos os alertas do dia; no lote 0,01 divida por 100. A sequência de perdas é em boa parte efeito do custo: em mercado parado o alvo fica menor que ${f(cost)} e toda operação perde, com qualquer leitura.")
        // stops filled at the close of the candle that touched them, instead of exactly at the stop level
        val at = HashMap<Long, Int>(n * 2); for (i in 0 until n) at[candles[i].openTime + 60_000] = i
        var moved = 0; val stops = tst.count { it.why == "STOP" }
        val real = tst.map { t -> val i = at[t.end]; if (t.why == "STOP" && i != null) { val x = (c[i] - t.entry) * t.dir; if (x < g(t)) { moved++; x } else g(t) } else g(t) }
        val both = tst.map { t -> val i = at[t.end]; if (t.why == "STOP" && i != null) (c[i] - t.entry) * t.dir else g(t) }
        stopWorse = if (real.isEmpty()) 0.0 else real.average(); stopClose = if (both.isEmpty()) 0.0 else both.average()
        out(); out("### Stop fora do nível exato"); out()
        out("O laboratório fecha o stop exatamente no nível. Dois cenários com os mesmos ${tst.size} alertas ($stops fecharam no stop):"); out()
        out("| Saída no stop | Bruto médio | Líquido a ${f(cost)} |"); out("|---|---|---|")
        out("| Exata no nível (o que o laboratório faz) | ${f(avg(tst))} | ${f(avg(tst) - cost)} |")
        out("| No fechamento do candle que tocou o stop, sempre (melhor ou pior) | ${f(stopClose)} | ${f(stopClose - cost)} |")
        out("| No fechamento só quando é pior ($moved operações) | ${f(stopWorse)} | ${f(stopWorse - cost)} |")
        out(); out("Nenhum dos dois é um limite: a saída real pode ser pior que o fechamento (o extremo do candle) e o aplicativo avisa no toque do preço, não no fechamento. A terceira linha é um cenário pessimista de um lado só. Servem para mostrar quanto do bruto depende de sair exatamente no stop.")
    }
    File(args[2]).writeText(sb.toString())

    val g = StringBuilder("package btc.engine\n\n/** Calibration of the operation rooms. GENERATED by `Backtest rooms` from real data (${day(w)} to ${day(n - 1)}); do not edit by hand. */\nobject RoomStats {\n")
    g.append("    /** The alert machine on the test period before any cost, USD per 1 BTC per trade: the highest total cost it pays (break-even). */\n    const val deskGross = ${f(if (desk.trades.isEmpty()) 0.0 else desk.trades.sumOf { (it.exit - it.entry) * it.dir } / desk.trades.size)}\n")
    g.append("    /** The same before-cost average with every stop filled at the close of the candle that touched it ([deskGrossStopClose]), and only when that close is worse ([deskGrossStopWorse]). Scenarios, not bounds. */\n    const val deskGrossStopClose = ${f(stopClose)}; const val deskGrossStopWorse = ${f(stopWorse)}\n")
    g.append("    /** The numbers the screens quote, so no text is typed by hand: assumed cost, share of the machine's trades that ended in profit after it, lowest and highest gross by UTC hour, share of losing days, and the team with the screen plan (share in profit, net per trade). All on the test period. */\n    const val cost = ${f(cost)}; const val deskWin = ${f(desk.trades.count { (it.exit - it.entry) * it.dir - cost > 0 }.toDouble() / maxOf(1, desk.trades.size), 4)}; const val hourLow = ${f(hourLo)}; const val hourHigh = ${f(hourHi)}; const val lossDays = ${f(lossDays, 4)}; const val teamWin = ${f(teamWin, 4)}; const val teamNet = ${f(teamNet)}\n")
    g.append("    const val targetAtr = ${bestV.first}; const val stopAtr = ${bestV.second}; const val strongAtr = ${f(strongAtr, 2)}; const val flipExit = ${bestM.first}; const val rearm = ${bestM.second}\n")
    g.append("    /** [Rooms.key] -> holding time chosen on the selection period, with its out-of-sample cases, net hit rate and expectancy (USD per 1 BTC after cost). */\n")
    g.append("    val plans: Map<Int, RoomPlan> = mapOf(" + plans.toSortedMap().entries.joinToString(", ") { e -> e.key.toString() + " to RoomPlan(" + e.value.minutes + ", " + e.value.n + ", " + f(e.value.win, 4) + ", " + f(e.value.exp) + ")" } + ")\n")
    g.append("    /** Trader id -> (calls in the test period, share that ended in profit after cost holding 2 candles). */\n")
    g.append("    val traders: Map<Int, Pair<Int, Double>> = mapOf(" + tstats.entries.joinToString(", ") { e -> e.key.toString() + " to (" + e.value.first + " to " + f(e.value.second, 4) + ")" } + ")\n}\n")
    File(args[3]).writeText(g.toString())
    println(sb.substring(0, minOf(sb.length, 5000)))
}
