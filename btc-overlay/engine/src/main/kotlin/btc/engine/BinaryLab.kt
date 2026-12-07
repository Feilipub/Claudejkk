package btc.engine

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

/**
 * Lab for the 30-second binary signals. Reads 1-second BTCUSDT bars (t,o,h,l,c,v,trades,takerBuy), issues one signal at the close of every
 * 1-minute candle with each candidate rule, and checks the price [BinaryEngine.EXPIRY_SEC] seconds after the entry.
 * The rule, the second rule and the strength cuts are chosen on the first half only; the second half is read once.
 * Args: delay seconds used for the choice, stats output, report output, then one NAME=csv per asset (e.g. EURUSD=eur_usd.csv).
 */
fun main(args: Array<String>) {
    val delay = args[0].toInt(); val entries = ArrayList<String>(); val report = StringBuilder("# Sinais para opções binárias de 30 segundos — laboratório\n\n")
    for (a in args.drop(3)) { val (name, csv) = a.split('=', limit = 2); val (entry, rep) = binaryLabPair(name, csv, delay); entries += entry; report.append(rep) }
    File(args[2]).writeText(report.toString()); println(report)
    File(args[1]).writeText("""package btc.engine

/**
 * What `BinaryLabKt` chose and measured for the 30-second binary signals, per asset. GENERATED from real tick data; do not edit by hand.
 * Each asset's rule, second rule and strength cuts come from its selection period; the test numbers are out of sample. Report: docs/binary-lab.md.
 */
object BinaryStats {
    const val generated = true
    const val delaySec = $delay
    val pairs: Map<String, BinPairStats> = mapOf(
${entries.joinToString(",\n")})
}
""")
}

private fun binaryLabPair(name: String, csv: String, delay: Int): Pair<String, String> {
    val us = Locale.US
    val ts = ArrayList<Long>(); val cs = ArrayList<Double>(); val vs = ArrayList<Double>(); val bs = ArrayList<Double>()
    File(csv).useLines { ls -> for (l in ls.drop(1)) { val p = l.split(','); if (p.size < 8) continue; ts += p[0].toLong(); cs += p[4].toDouble(); vs += p[5].toDouble(); bs += p[7].toDouble() } }
    val t0 = ts.min(); val t1 = ts.max(); val n = ((t1 - t0) / 1000).toInt() + 1
    val c = DoubleArray(n) { Double.NaN }; val v = DoubleArray(n); val b = DoubleArray(n); val seen = BooleanArray(n)
    for (i in ts.indices) { val k = ((ts[i] - t0) / 1000).toInt(); c[k] = cs[i]; v[k] = vs[i]; b[k] = bs[i]; seen[k] = true }
    var missing = 0; for (i in 0 until n) if (c[i].isNaN()) { missing++; c[i] = if (i > 0) c[i - 1] else cs[0] }
    val cv = DoubleArray(n); val cb = DoubleArray(n); var sv = 0.0; var sb = 0.0; for (i in 0 until n) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
    val miss = IntArray(n + 1); for (i in 0 until n) miss[i + 1] = miss[i] + (if (seen[i]) 0 else 1)
    // e = index of the last second of a minute; signals need NEED seconds behind and the expiry ahead, and a window without long holes
    val maxDelay = 6; val ends = ArrayList<Int>()
    for (e in BinaryEngine.NEED until n - BinaryEngine.EXPIRY_SEC - maxDelay - 1) if ((t0 + (e + 1) * 1000L) % 60_000L == 0L && miss[e + 1] - miss[e - BinaryEngine.NEED] <= BinaryEngine.MAX_MISSING && miss[e + BinaryEngine.EXPIRY_SEC + maxDelay + 1] - miss[e + 1] <= 3) ends += e
    val half = ends.size / 2; val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)
    fun day(e: Int) = fmt.format(Instant.ofEpochMilli(t0 + e * 1000L))
    val selP = day(ends[0]) + " a " + day(ends[half - 1]); val tstP = day(ends[half]) + " a " + day(ends.last())
    class Tally { var w = 0; var l = 0; var t = 0; val n: Int get() = w + l; val hit: Double get() = if (w + l == 0) Double.NaN else w.toDouble() / (w + l); val se: Double get() = if (w + l == 0) Double.NaN else sqrt(hit * (1 - hit) / (w + l))
        fun add(dir: Int, e: Int, d: Int) { val a = c[e + d]; val x = c[e + d + BinaryEngine.EXPIRY_SEC]; when (BinaryEngine.outcome(dir, a, x)) { BinOutcome.WIN -> w++; BinOutcome.LOSS -> l++; BinOutcome.TIE -> t++; else -> {} } } }
    fun tally(rule: BinRule, d: Int, from: Int, to: Int): Tally { val r = Tally(); for (i in from until to) { val e = ends[i]; val s = BinaryEngine.sign(BinaryEngine.value(c, cv, cb, e, rule)); if (s != 0) r.add(s, e, d) }; return r }
    fun pc(x: Double) = if (x.isNaN()) "–" else String.format(us, "%.2f%%", x * 100)
    val sel = BinaryEngine.RULES.associateWith { tally(it, delay, 0, half) }
    // a rule must speak in at least half of the candles to be chosen; on a market too still for that, the bar drops to a tenth
    val floor = if (sel.values.any { it.n >= half / 2 }) half / 2 else half / 10
    val primary = sel.entries.filter { it.value.n >= floor }.maxBy { it.value.hit }.key
    val secondary = sel.entries.filter { it.key.family.flow != primary.family.flow && it.value.n >= floor / 2 }.maxBy { it.value.hit }.key
    // strength cuts = thirds of the selection period
    val strengths = ArrayList<Double>(); for (i in 0 until half) { val e = ends[i]; val x = BinaryEngine.value(c, cv, cb, e, primary); if (x != 0.0) strengths += BinaryEngine.strength(c, e, primary, x) }
    strengths.sort(); val cut1 = strengths[strengths.size / 3]; val cut2 = strengths[strengths.size * 2 / 3]
    fun cells(from: Int, to: Int, d: Int): Pair<List<Tally>, Tally> { val out = List(6) { Tally() }; val all = Tally()
        for (i in from until to) { val e = ends[i]; val pv = BinaryEngine.value(c, cv, cb, e, primary); val qv = BinaryEngine.value(c, cv, cb, e, secondary); var dir = BinaryEngine.sign(pv)
            val agree = dir != 0 && BinaryEngine.sign(qv) == dir; if (dir == 0) dir = BinaryEngine.sign(qv); if (dir == 0) continue
            val k = BinaryEngine.cell(BinaryEngine.strength(c, e, primary, pv), agree, cut1, cut2); out[k].add(dir, e, d); all.add(dir, e, d) }
        return Pair(out, all) }
    val (cSel, aSel) = cells(0, half, delay); val (cTst, aTst) = cells(half, ends.size, delay)
    val byDelay = (0..maxDelay).associateWith { cells(half, ends.size, it).second }
    val tst = BinaryEngine.RULES.associateWith { tally(it, delay, half, ends.size) }
    val up = Tally(); for (i in half until ends.size) up.add(1, ends[i], delay)
    val names = listOf("fraco", "médio", "forte")
    val pays = listOf(0.80, 0.85, 0.90)
    val best = (0 until 6).filter { cSel[it].n >= 200 }.maxByOrNull { cSel[it].hit }
    val verdict = buildString {
        append("Regra escolhida: ${primary.label}. No período de teste, entrando $delay s depois do sinal, acertou ${pc(aTst.hit)} (± ${pc(aTst.se)}) de ${aTst.n} sinais. ")
        append("Para empatar com payout de 85% é preciso ${pc(BinaryEngine.breakEven(0.85))}. ")
        append(if (aTst.hit - 2 * aTst.se > BinaryEngine.breakEven(0.85)) "O conjunto de todos os sinais ficou acima do empate no teste." else "O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo.")
        if (best != null) append(" Melhor grupo na escolha (${names[best / 2]}, ${if (best % 2 == 0) "confirmado" else "sem confirmação"}): ${pc(cSel[best].hit)} na escolha e ${pc(cTst[best].hit)} (± ${pc(cTst[best].se)}) no teste em ${cTst[best].n} sinais" +
            (if (cTst[best].hit - 2 * cTst[best].se > BinaryEngine.breakEven(0.85)) ", acima do empate." else ", sem margem segura acima do empate."))
    }
    val rep = StringBuilder()
    rep.append("## $name\n\n")
    rep.append("Dados reais de $name em barras de 1 segundo (${day(0)} a ${day(n - 1)}, $n segundos, $missing fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: ${ends.size} sinais.\n")
    rep.append("**Escolha:** $selP. **Teste (fora da amostra):** $tstP, lido uma única vez. Resultado = preço ${BinaryEngine.EXPIRY_SEC} s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.\n")
    rep.append("O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**\n\n")
    rep.append("### 1. Todas as regras, entrada $delay s depois do sinal\n\n| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |\n|---|---|---|---|---|---|\n")
    for ((r, s) in sel.entries.sortedByDescending { it.value.hit }) { val t = tst.getValue(r); rep.append("| ${r.label}${if (r == primary) " **(principal)**" else if (r == secondary) " (segunda)" else ""} | ${pc(s.hit)} | ${s.n} | ${pc(t.hit)} | ${pc(t.se)} | ${t.n} |\n") }
    rep.append("\nForam comparadas ${BinaryEngine.RULES.size} regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: ${pc(up.hit)}.\n\n")
    rep.append("### 2. O sinal enviado: ${primary.label}, confirmado ou não por ${secondary.label}\n\nForça = tamanho da leitura; terços definidos na escolha (cortes ${String.format(us, "%.3f", cut1)} e ${String.format(us, "%.3f", cut2)}).\n\n| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |\n|---|---|---|---|---|---|---|---|\n")
    for (k in 0 until 6) rep.append("| ${names[k / 2]} | ${if (k % 2 == 0) "confirma" else "não confirma"} | ${pc(cSel[k].hit)} | ${cSel[k].n} | ${pc(cTst[k].hit)} | ${pc(cTst[k].se)} | ${cTst[k].n} | ${cTst[k].t} |\n")
    rep.append("| **todos** | | ${pc(aSel.hit)} | ${aSel.n} | ${pc(aTst.hit)} | ${pc(aTst.se)} | ${aTst.n} | ${aTst.t} |\n\n")
    rep.append("### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)\n\n| Atraso | Acerto | ± erro |\n|---|---|---|\n"); for ((d, t) in byDelay) rep.append("| $d s | ${pc(t.hit)} | ${pc(t.se)} |\n")
    rep.append("\n### 4. Quanto é preciso acertar\n\n| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (${pc(aTst.hit)}) |\n|---|---|---|\n")
    for (p in pays) rep.append("| ${(p * 100).toInt()}% | ${pc(BinaryEngine.breakEven(p))} | ${String.format(us, "%+.3f", BinaryEngine.expectancy(aTst.hit, p))} |\n")
    rep.append("\n### Veredito\n\n$verdict\n\nLimites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.\n\n")
    fun arr(t: Tally, u: Tally) = "doubleArrayOf(${t.n}.0, ${String.format(us, "%.5f", t.hit)}, ${u.n}.0, ${String.format(us, "%.5f", u.hit)}, ${u.t}.0)"
    val entry = "        \"$name\" to BinPairStats(BinRule(BinFamily.${primary.family.name}, ${primary.k}), BinRule(BinFamily.${secondary.family.name}, ${secondary.k}), ${String.format(us, "%.6f", cut1)}, ${String.format(us, "%.6f", cut2)}, \"$tstP\", \"$selP\",\n" +
        "            listOf(${(0 until 6).joinToString(", ") { arr(cSel[it], cTst[it]) }}),\n            ${arr(aSel, aTst)},\n" +
        "            mapOf(${byDelay.entries.joinToString(", ") { "${it.key} to doubleArrayOf(${it.value.n}.0, ${String.format(us, "%.5f", it.value.hit)})" }}),\n" +
        "            mapOf(${sel.entries.joinToString(", ") { "\"${it.key.code}\" to doubleArrayOf(${String.format(us, "%.5f", it.value.hit)}, ${String.format(us, "%.5f", tst.getValue(it.key).hit)}, ${tst.getValue(it.key).n}.0)" }}),\n" +
        "            \"${verdict.replace("\"", "'")}\")"
    return Pair(entry, rep.toString())
}
