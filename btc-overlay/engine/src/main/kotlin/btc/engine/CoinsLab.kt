package btc.engine

import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream

/**
 * COINS LAB: `coins <folder with SYMBOL-interval.csv> <report.md> <CoinStats.kt>`. Measures what the Criptomoedas screen
 * shows for every coin: the team's side on M1 (scalp) and the swing plan on H1, H4 and D1. No parameter is chosen
 * here, so the whole sample is a plain measurement. Results are in percent of the price.
 */
fun coinsLab(args: Array<String>) {
    val dir = File(args[1]); val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun d(t: Long) = Instant.ofEpochMilli(t).toString().take(10)
    val stats = java.util.TreeMap<String, DoubleArray>()
    out("# Laboratório das criptomoedas — scalp M1 e swing H1, H4 e D1")
    out(); out("Candles reais da Binance (API pública). Mede exatamente o que a tela Criptomoedas mostra: o lado da equipe de 150 traders (maioria simples) e o plano de swing (stop a 2 ATR, alvo no primeiro nível real a pelo menos 2 ATR, ou 3 ATR). Nenhum parâmetro foi escolhido nestes dados. Resultado em % do preço. O custo de ${"%.2f".format(Locale.US, COST_PCT)}% (ida e volta) é uma SUPOSIÇÃO de taxa de corretora à vista; o custo real depende da sua corretora.")
    class Tr(val pct: Double, val why: String, val dir: Int = 0, val at: Int = 0, val bars: Int = 0)
    val d1 = ArrayList<String>()
    fun row(name: String, t: List<Tr>, cost: Double) = if (t.isEmpty()) "| $name | 0 | – | – | – | – | – | – |" else String.format(Locale.US, "| %s | %d | %.1f%% | %+.3f%% | %+.3f%% | %.0f%% | %.0f%% | %.2f |", name, t.size, 100.0 * t.count { it.pct - cost > 0 } / t.size, t.sumOf { it.pct } / t.size, t.sumOf { it.pct } / t.size - cost,
        100.0 * t.count { it.why == "ALVO" } / t.size, 100.0 * t.count { it.why == "STOP" } / t.size, t.filter { it.pct - cost < 0 }.sumOf { it.pct - cost }.let { gl -> if (gl == 0.0) 0.0 else t.filter { it.pct - cost > 0 }.sumOf { it.pct - cost } / -gl })
    val head = "| Operações | No lucro (líquido) | Média bruta | Média líquida | Saiu no alvo | Saiu no stop | Profit factor |\n|---|---|---|---|---|---|---|---|"
    for ((iv, label) in listOf("1m" to "Scalp M1", "1h" to "Swing H1", "4h" to "Swing H4", "1d" to "Swing D1")) {
        out(); out("## $label"); out()
        if (iv == "1m") out("Entrada quando o lado da equipe muda; saída depois de 1, 2 ou 5 candles. O BTCUSDT em M1 está no laboratório das salas (`rooms-lab.md`), com mais de um ano de dados.")
        else out("Entrada no fechamento do candle em que o lado da equipe muda; saída no stop (verificado primeiro), no alvo, quando a equipe vira para o outro lado, ou depois de $MAX_HOLD candles.")
        out(); out("| Moeda · período " + head.replace("\n|", "\n|---|"))
        for ((sym, _) in Crypto.coins) {
            val file = File(dir, "$sym-$iv.csv"); if (!file.exists()) { if (!(sym == "BTCUSDT" && iv == "1m")) out("| $sym | sem dados | | | | | | |"); continue }
            val cs = loadCsv(file.path); val n = cs.size; if (n < RoomCtx.WINDOW + 50) continue
            val side = IntArray(n); val stop = DoubleArray(n) { Double.NaN }; val target = DoubleArray(n) { Double.NaN }
            IntStream.range(RoomCtx.WINDOW - 1, n).parallel().forEach { i ->
                val v = Rooms.evaluate(cs.subList(i - RoomCtx.WINDOW + 1, i + 1), cs[i].openTime, emptyMap()) ?: return@forEach
                val team = v.team(); side[i] = team.dir; Crypto.swing(v, team)?.let { stop[i] = it.stop; target[i] = it.target } }
            val span = "$sym · ${d(cs.first().openTime)} a ${d(cs.last().openTime)}"
            if (iv == "1m") {
                for (k in intArrayOf(1, 2, 5)) { val t = ArrayList<Tr>(); var prev = 0
                    for (i in RoomCtx.WINDOW until n - k) { val s = side[i]; if (s != 0 && s != prev) t += Tr((cs[i + k].close - cs[i].close) * s / cs[i].close * 100, "TEMPO"); if (s != 0) prev = s }
                    out(row("$span · $k min", t, COST_PCT)); if (k == 2 && t.isNotEmpty()) stats["$sym/1m"] = doubleArrayOf(t.size.toDouble(), t.count { it.pct - COST_PCT > 0 }.toDouble() / t.size, t.sumOf { it.pct } / t.size, t.sumOf { it.pct } / t.size - COST_PCT) }
            } else {
                val t = ArrayList<Tr>(); var prev = 0; var i = RoomCtx.WINDOW
                while (i < n - 1) { val s = side[i]
                    if (s == 0 || s == prev || stop[i].isNaN()) { if (s != 0) prev = s; i++; continue }
                    prev = s; val e = cs[i].close; var exit = Double.NaN; var why = "TEMPO"; var j = i + 1
                    while (j < n) { val c = cs[j]
                        if ((if (s > 0) c.low <= stop[i] else c.high >= stop[i])) { exit = stop[i]; why = "STOP"; break }
                        if ((if (s > 0) c.high >= target[i] else c.low <= target[i])) { exit = target[i]; why = "ALVO"; break }
                        if (side[j] == -s) { exit = c.close; why = "VIRADA"; break }
                        if (j - i >= MAX_HOLD) { exit = c.close; break }
                        j++ }
                    if (exit.isNaN()) break
                    t += Tr((exit - e) * s / e * 100, why, s, i, j - i); if (why == "VIRADA") prev = 0; i = j }
                if (iv == "1d" && t.size >= 20) { fun avg(x: List<Tr>) = if (x.isEmpty()) Double.NaN else x.sumOf { it.pct } / x.size - COST_PCT
                    val lg = t.filter { it.dir > 0 }; val sh = t.filter { it.dir < 0 }; val mid = (RoomCtx.WINDOW + n) / 2; val hold = t.sumOf { it.bars }.toDouble() / t.size
                    val daily = (RoomCtx.WINDOW until n - 1).sumOf { (cs[it + 1].close - cs[it].close) / cs[it].close * 100 } / (n - 1 - RoomCtx.WINDOW)
                    val top = t.sortedByDescending { it.pct }.take(maxOf(1, t.size / 20)).sumOf { it.pct }; val all = t.sumOf { it.pct }
                    d1 += String.format(Locale.US, "| %s | %d | %+.2f%% | %d | %+.2f%% | %+.2f%% | %+.2f%% | %.1f | %+.2f%% | %.0f%% |", sym, lg.size, avg(lg), sh.size, avg(sh), avg(t.filter { it.at < mid }), avg(t.filter { it.at >= mid }), hold, daily * hold, if (all > 0) 100 * top / all else Double.NaN) }
                out(row(span, t, COST_PCT)); if (t.isNotEmpty()) stats["$sym/$iv"] = doubleArrayOf(t.size.toDouble(), t.count { it.pct - COST_PCT > 0 }.toDouble() / t.size, t.sumOf { it.pct } / t.size, t.sumOf { it.pct } / t.size - COST_PCT, t.count { it.why == "ALVO" }.toDouble() / t.size, t.count { it.why == "STOP" }.toDouble() / t.size)
            }
        }
    }
    out(); out("## O D1 positivo é real?")
    out(); out("Quatro testes simples, líquidos do custo: (1) compra e venda separadas; (2) primeira e segunda metade do período; (3) quanto renderia simplesmente ficar comprado pelo mesmo número de dias (a alta do mercado, sem sinal nenhum); (4) quanto do ganho total veio das 5% melhores operações.")
    out(); out("| Moeda | Compras | Média compra | Vendas | Média venda | 1ª metade | 2ª metade | Dias médios | Só ficar comprado | Ganho vindo das 5% melhores |"); out("|---|---|---|---|---|---|---|---|---|---|"); d1.forEach { out(it) }
    out(); out("Leitura: o D1 positivo NÃO é vantagem do sinal. Em quase todas as moedas as compras renderam menos do que simplesmente ficar comprado pelos mesmos dias; as vendas ficam perto de zero ou negativas; na segunda metade do período o resultado some ou vira perda em cinco das oito moedas; e as 5% melhores operações respondem por mais do que o ganho inteiro (o resto, somado, perde). O que apareceu foi a alta do mercado, não acerto da equipe.")
    out(); out("## Como ler")
    out(); out("\"Média bruta\" é o que o sinal entregou antes de qualquer custo: se ela for menor que o custo da sua corretora, o sinal perde. Poucas operações (menos de ~100) não provam nada: o D1 tem poucas e o resultado delas é ruído. Nada aqui é previsão.")
    out(); out("O D1 saiu positivo nas oito moedas, com acerto baixo (20% a 34%). A seção \"O D1 positivo é real?\" mostra que esse ganho veio da alta do mercado e de poucas operações grandes, não do sinal.")
    File(args[2]).writeText(sb.toString())
    File(args[3]).writeText("package btc.engine\n\n/** Measurement of the Criptomoedas screen. GENERATED by `Backtest coins` from real candles; do not edit by hand. */\nobject CoinStats {\n    const val costPct = $COST_PCT\n" +
        "    /** \"SYMBOL/interval\" -> [operations, share with net profit, mean gross %, mean net % after [costPct], share that left at the target, share that left at the stop]. M1 = holding 2 candles. */\n    val table: Map<String, DoubleArray> = mapOf(" +
        stats.entries.joinToString(", ") { String.format(Locale.US, "\"%s\" to doubleArrayOf(%.1f, %.4f, %.4f, %.4f, %.4f, %.4f)", it.key, it.value[0], it.value[1], it.value[2], it.value[3], it.value.getOrElse(4) { 0.0 }, it.value.getOrElse(5) { 0.0 }) } + ")\n}\n")
}
private const val COST_PCT = 0.20
private const val MAX_HOLD = Crypto.MAX_HOLD
