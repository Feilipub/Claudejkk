package btc.engine

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lab of the 30-second scalp desk. Reads 1-second bars (t,o,h,l,c,v,trades,takerBuy), makes every specialist speak at the close of every
 * 1-minute candle and checks the price [Scalp30.HOLD_SEC] seconds after the entry. Orientation and weight of each specialist and the
 * score thirds come from the first half only; the second half is read once. Args: csv, entry delay s, round-trip cost, stats out, report out, asset name.
 */
fun main(args: Array<String>) {
    val delay = args[1].toInt(); val cost = args[2].toDouble(); val name = args.getOrElse(5) { "BTCUSDT" }; val us = Locale.US
    val unit = args.getOrElse(6) { "1" }.toInt(); val U = unit * 1000L; val hold = args.getOrElse(7) { "${Scalp30.HOLD_SEC}" }.toInt(); val obj = args.getOrElse(8) { "Scalp30Stats" }
    val ts = ArrayList<Long>(); val cs = ArrayList<Double>(); val vs = ArrayList<Double>(); val bs = ArrayList<Double>()
    File(args[0]).useLines { ls -> for (l in ls.drop(1)) { val p = l.split(','); if (p.size < 8) continue; ts += p[0].toLong(); cs += p[4].toDouble(); vs += p[5].toDouble(); bs += p[7].toDouble() } }
    val t0 = ts.min() / (60 * U) * (60 * U); val total = ((ts.max() - t0) / U).toInt() + 1
    val c = DoubleArray(total) { Double.NaN }; val v = DoubleArray(total); val b = DoubleArray(total); val seen = BooleanArray(total)
    for (i in ts.indices) { val k = ((ts[i] - t0) / U).toInt(); c[k] = cs[i]; v[k] += vs[i]; b[k] += bs[i]; seen[k] = true }
    var missing = 0; for (i in 0 until total) if (c[i].isNaN()) { missing++; c[i] = if (i > 0) c[i - 1] else cs[0] }
    val cv = DoubleArray(total); val cb = DoubleArray(total); var sv = 0.0; var sb = 0.0; for (i in 0 until total) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
    val miss = IntArray(total + 1); for (i in 0 until total) miss[i + 1] = miss[i] + (if (seen[i]) 0 else 1)
    val maxDelay = 6; val ends = ArrayList<Int>()
    for (e in Scalp30.NEED until total - hold - maxDelay - 1) if ((t0 + (e + 1) * U) % (60 * U) == 0L && miss[e + 1] - miss[e - Scalp30.NEED] <= Scalp30.MAX_MISSING && miss[e + hold + maxDelay + 1] - miss[e + 1] <= 3) ends += e
    val half = ends.size / 2; val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)
    fun day(e: Int) = fmt.format(Instant.ofEpochMilli(t0 + e * U))
    val selP = day(ends[0]) + " a " + day(ends[half - 1]); val tstP = day(ends[half]) + " a " + day(ends.last())
    class Tally { var w = 0; var l = 0; var t = 0; var sum = 0.0; var sq = 0.0; val cnt: Int get() = w + l; val all: Int get() = w + l + t
        val hit: Double get() = if (cnt == 0) Double.NaN else w.toDouble() / cnt; val se: Double get() = if (cnt == 0) Double.NaN else sqrt(hit * (1 - hit) / cnt)
        val gross: Double get() = if (all == 0) Double.NaN else sum / all; val gse: Double get() = if (all < 2) Double.NaN else sqrt((sq / all - gross * gross).coerceAtLeast(0.0) / all)
        fun add(dir: Int, e: Int, d: Int) { val g = Scalp30.gross(dir, c[e + d], c[e + d + hold]); if (g > 0) w++ else if (g < 0) l++ else t++; sum += g; sq += g * g } }
    fun pc(x: Double) = if (x.isNaN()) "–" else String.format(us, "%.2f%%", x * 100)
    fun f2(x: Double) = if (x.isNaN()) "–" else String.format(us, "%+.2f", x)
    // 1. every specialist alone, raw sign, on both halves
    val raw = Scalp30.SPECS.associate { s -> s.id to IntArray(ends.size) { i -> Scalp30.sign(s.read(c, cv, cb, ends[i])) } }
    fun alone(id: String, orient: Int, from: Int, to: Int): Tally { val r = Tally(); val a = raw.getValue(id); for (i in from until to) if (a[i] != 0) r.add(a[i] * orient, ends[i], delay); return r }
    val stats = LinkedHashMap<String, S30Stat>(); val rows = ArrayList<String>()
    for (s in Scalp30.SPECS) { val sel0 = alone(s.id, 1, 0, half); val orient = if (!sel0.hit.isNaN() && sel0.hit < 0.5) -1 else 1; val sel = if (orient == 1) sel0 else alone(s.id, -1, 0, half); val tst = alone(s.id, orient, half, ends.size)
        val edge = if (sel.cnt == 0) 0.0 else sel.hit - 0.5; val weight = if (sel.cnt >= 500 && edge > 2 * sel.se) edge * 100 else 0.0
        stats[s.id] = S30Stat(orient, weight, doubleArrayOf(sel.cnt.toDouble(), sel.hit, tst.cnt.toDouble(), tst.hit))
        rows += "| ${s.name} | ${s.group} | ${if (orient > 0) "segue" else "vai contra"} | ${pc(sel.hit)} | ${sel.cnt} | ${if (weight > 0) String.format(us, "%.2f", weight) else "banco"} | ${pc(tst.hit)} | ${pc(tst.se)} | ${f2(tst.gross)} | ${tst.cnt} |" }
    // 2. the desk: weighted score, thirds from the selection
    val score = DoubleArray(ends.size) { i -> var x = 0.0; for (s in Scalp30.SPECS) { val st = stats.getValue(s.id); x += raw.getValue(s.id)[i] * st.orient * st.weight }; x }
    val mags = (0 until half).map { abs(score[it]) }.filter { it > 0 }.sorted(); val cut1 = if (mags.isEmpty()) 0.0 else mags[mags.size / 3]; val cut2 = if (mags.isEmpty()) 0.0 else mags[mags.size * 2 / 3]
    fun desk(from: Int, to: Int, d: Int): Pair<List<Tally>, Tally> { val tiers = List(3) { Tally() }; val all = Tally()
        for (i in from until to) { val dir = Scalp30.sign(score[i]); if (dir == 0) continue; tiers[Scalp30.tier(score[i], cut1, cut2)].add(dir, ends[i], d); all.add(dir, ends[i], d) }; return Pair(tiers, all) }
    val (tSel, aSel) = desk(0, half, delay); val (tTst, aTst) = desk(half, ends.size, delay); val byDelay = (0..maxDelay).associateWith { desk(half, ends.size, it).second }
    // majority of the raw readings, for comparison: what "voting" would have done
    val head = Tally(); for (i in half until ends.size) { var x = 0; for (s in Scalp30.SPECS) x += raw.getValue(s.id)[i]; if (x != 0) head.add(Scalp30.sign(x.toDouble()), ends[i], delay) }
    val up = Tally(); var absMove = 0.0; for (i in half until ends.size) { up.add(1, ends[i], delay); absMove += abs(c[ends[i] + delay + hold] - c[ends[i] + delay]) }; absMove /= (ends.size - half)
    val weighted = stats.values.count { it.weight > 0 }; val names = listOf("fraco", "médio", "forte")
    val need = if (aTst.all == 0) Double.NaN else cost
    val verdict = buildString {
        append("$weighted de ${Scalp30.SPECS.size} especialistas mostraram vantagem no período de escolha e pesam na decisão. ")
        append("No teste, entrando ${delay * unit} s depois do sinal e saindo ${hold * unit} s depois, a mesa acertou ${pc(aTst.hit)} (± ${pc(aTst.se)}) de ${aTst.cnt} sinais e ganhou em média ${f2(aTst.gross)} (± ${String.format(us, "%.2f", aTst.gse)}) por unidade antes do custo. ")
        append("O custo de ida e volta considerado é ${String.format(us, "%.2f", cost)}: depois dele o resultado médio é ${f2(aTst.gross - cost)} por operação. ")
        append(if (aTst.gross - 2 * aTst.gse > cost) "A vantagem cobre o custo com margem." else if (aTst.gross > 2 * aTst.gse) "A direção tem uma vantagem pequena e real, mas ela NÃO paga o custo: operar todo candle perde dinheiro." else if (aTst.hit - 0.5 > 2 * aTst.se) "O acerto fica um pouco acima da metade, mas o ganho médio não se distingue de zero e NÃO paga o custo: operar todo candle perde dinheiro." else "Não há vantagem medida nem antes do custo; a mesa NÃO paga o custo.")
        append(" O preço anda em média ${String.format(us, "%.2f", absMove)} em ${hold * unit} segundos.")
    }
    val rep = StringBuilder("# Scalp de 30 segundos — laboratório da mesa de especialistas\n\n")
    rep.append("Gerado por `Scalp30LabKt` em dados reais de $name da Binance em barras de 1 segundo (${day(0)} a ${day(total - 1)}, $total segundos, $missing faltando). Um sinal no fechamento de cada candle de 1 minuto: ${ends.size} candles.\n")
    rep.append("**Escolha:** $selP. **Teste (fora da amostra):** $tstP, lido uma única vez. Barras de $unit s; um sinal a cada candle de $unit min. Entrada ${delay * unit} s depois do sinal, saída ${hold * unit} s depois da entrada. Custo de ida e volta: ${String.format(us, "%.2f", cost)} por unidade.\n")
    rep.append("Cada leitura usa só segundos já fechados; o resultado vem dos segundos seguintes (sem olhar o futuro, sem redesenho).\n\n")
    rep.append("## 1. Os ${Scalp30.SPECS.size} especialistas, um por um\n\n\"Segue\" ou \"vai contra\" e o peso foram decididos na escolha. Peso = vantagem sobre 50% em pontos percentuais, só quando passa de 2 erros-padrão com 500 leituras ou mais; senão o especialista fica no banco (peso 0).\n\n")
    rep.append("| Especialista | Grupo | Orientação | Acerto (escolha) | Leituras | Peso | Acerto (teste) | ± erro | Movimento a favor (teste) | Leituras |\n|---|---|---|---|---|---|---|---|---|---|\n"); rows.forEach { rep.append(it).append('\n') }
    rep.append("\n## 2. A mesa: soma dos lados com peso\n\n| Força do placar | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | A favor antes do custo | ± erro | Depois do custo | Sinais |\n|---|---|---|---|---|---|---|---|---|\n")
    for (k in 0 until 3) rep.append("| ${names[k]} | ${pc(tSel[k].hit)} | ${tSel[k].cnt} | ${pc(tTst[k].hit)} | ${pc(tTst[k].se)} | ${f2(tTst[k].gross)} | ${String.format(us, "%.2f", tTst[k].gse)} | ${f2(tTst[k].gross - cost)} | ${tTst[k].cnt} |\n")
    rep.append("| **todos** | ${pc(aSel.hit)} | ${aSel.cnt} | ${pc(aTst.hit)} | ${pc(aTst.se)} | ${f2(aTst.gross)} | ${String.format(us, "%.2f", aTst.gse)} | ${f2(aTst.gross - cost)} | ${aTst.cnt} |\n\n")
    rep.append("Comparação no teste: maioria simples dos especialistas (sem peso, sem orientação) ${pc(head.hit)} e ${f2(head.gross)}; comprar sempre ${pc(up.hit)} e ${f2(up.gross)}.\n\n")
    rep.append("## 3. Atraso entre o sinal e a entrada (teste)\n\n| Atraso | Acerto | A favor antes do custo |\n|---|---|---|\n"); for ((d, t) in byDelay) rep.append("| $d s | ${pc(t.hit)} | ${f2(t.gross)} |\n")
    // 4. is there any slice that pays the cost? volatility fifths (cuts from the selection) x strength of the score
    val sg = DoubleArray(ends.size) { Scalp30.sigma(c, ends[it]) }; val sgSel = (0 until half).map { sg[it] }.sorted(); val qc = DoubleArray(4) { sgSel[sgSel.size * (it + 1) / 5] }
    fun q(x: Double): Int { var k = 0; while (k < 4 && x >= qc[k]) k++; return k }
    rep.append("\n## 4. Existe algum recorte que pague o custo? Volatilidade × força\n\nVolatilidade = desvio dos movimentos de $unit s nos ${5 * unit} minutos anteriores, em quintos definidos na escolha. A favor antes do custo (± erro), escolha → teste.\n\n| Volatilidade | Força | Escolha | Sinais | Teste | ± | Depois do custo (teste) | Sinais |\n|---|---|---|---|---|---|---|---|\n")
    for (k in 0 until 5) for (tier in listOf(-1, 2)) { val a = Tally(); val b2 = Tally()
        for (i in ends.indices) { val dir = Scalp30.sign(score[i]); if (dir == 0 || q(sg[i]) != k) continue; if (tier >= 0 && Scalp30.tier(score[i], cut1, cut2) != tier) continue; (if (i < half) a else b2).add(dir, ends[i], delay) }
        rep.append("| ${k + 1}º quinto${if (k == 4) " (mais agitado)" else if (k == 0) " (mais parado)" else ""} | ${if (tier < 0) "todas" else "forte"} | ${f2(a.gross)} | ${a.all} | ${f2(b2.gross)} | ${String.format(us, "%.2f", b2.gse)} | ${f2(b2.gross - cost)} | ${b2.all} |\n") }
    rep.append("\n## Veredito\n\n$verdict\n\nLimites: um único período; preço da Binance, não o da sua corretora; o custo real depende do spread no momento; saída sempre em ${hold * unit} s, sem stop.\n")
    File(args[4]).writeText(rep.toString()); println(rep)
    fun arr(a: Tally, t: Tally) = "doubleArrayOf(${a.cnt}.0, ${String.format(us, "%.5f", a.hit)}, ${String.format(us, "%.4f", a.gross)}, ${t.cnt}.0, ${String.format(us, "%.5f", t.hit)}, ${String.format(us, "%.4f", t.gross)})"
    File(args[3]).writeText("""package btc.engine

/**
 * What `Scalp30LabKt` chose and measured for the 30-second scalp desk on $name. GENERATED from real 1-second data; do not edit by hand.
 * Orientations, weights and score thirds come from the selection period ($selP); the test numbers are from $tstP. Bars of $unit s, one call per $unit-minute candle.
 */
object $obj {
    const val generated = true
    val model: Scalp30Model? = Scalp30Model(
        mapOf(${stats.entries.joinToString(",\n            ") { "\"${it.key}\" to S30Stat(${it.value.orient}, ${String.format(us, "%.4f", it.value.weight)}, doubleArrayOf(${it.value.stat[0].toInt()}.0, ${String.format(us, "%.5f", it.value.stat[1])}, ${it.value.stat[2].toInt()}.0, ${String.format(us, "%.5f", it.value.stat[3])}))" }}),
        ${String.format(us, "%.6f", cut1)}, ${String.format(us, "%.6f", cut2)}, "$tstP", "$selP", ${String.format(us, "%.4f", cost)}, $delay,
        listOf(${(0 until 3).joinToString(", ") { arr(tSel[it], tTst[it]) }}),
        ${arr(aSel, aTst)},
        mapOf(${byDelay.entries.joinToString(", ") { "${it.key} to doubleArrayOf(${String.format(us, "%.5f", it.value.hit)}, ${String.format(us, "%.4f", it.value.gross)})" }}),
        ${String.format(us, "%.4f", absMove)}, doubleArrayOf(${String.format(us, "%.5f", head.hit)}, ${String.format(us, "%.4f", head.gross)}),
        "${verdict.replace("\"", "'")}", $unit, ${hold * unit})
}
""")
}
