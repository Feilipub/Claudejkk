package btc.engine

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sqrt

/**
 * Lab of the fast-reversal alert. Reads 1-second bars (t,o,h,l,c,v,trades,takerBuy), fires every candidate rule second by second and looks at
 * the price 15/30/60/120 s later and at the close of the 1-minute candle in progress. The rule is chosen on the first half only (largest mean
 * move in the reversal's direction 60 s later, among rules with at least 5 alerts a day); the second half is read once. Args: csv, stats out, report out.
 */
fun main(args: Array<String>) {
    val us = Locale.US; val ts = ArrayList<Long>(); val cs = ArrayList<Double>(); val vs = ArrayList<Double>(); val bs = ArrayList<Double>()
    File(args[0]).useLines { ls -> for (l in ls.drop(1)) { val p = l.split(','); if (p.size < 8) continue; ts += p[0].toLong(); cs += p[4].toDouble(); vs += p[5].toDouble(); bs += p[7].toDouble() } }
    val t0 = ts.min(); val total = ((ts.max() - t0) / 1000).toInt() + 1
    val c = DoubleArray(total) { Double.NaN }; val v = DoubleArray(total); val b = DoubleArray(total); val seen = BooleanArray(total)
    for (i in ts.indices) { val k = ((ts[i] - t0) / 1000).toInt(); c[k] = cs[i]; v[k] = vs[i]; b[k] = bs[i]; seen[k] = true }
    for (i in 0 until total) if (c[i].isNaN()) c[i] = if (i > 0) c[i - 1] else cs[0]
    val cv = DoubleArray(total); val cb = DoubleArray(total); var sv = 0.0; var sb = 0.0; for (i in 0 until total) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
    val miss = IntArray(total + 1); for (i in 0 until total) miss[i + 1] = miss[i] + (if (seen[i]) 0 else 1)
    // rolling sigma of the 1-second changes over 300 s
    val sig = DoubleArray(total); run { var s = 0.0; var q = 0.0; val w = Scalp30.NEED
        for (i in 1 until total) { val d = c[i] - c[i - 1]; s += d; q += d * d; if (i > w) { val o = c[i - w] - c[i - w - 1]; s -= o; q -= o * o }; val n = minOf(i, w); val m = s / n; sig[i] = sqrt((q / n - m * m).coerceAtLeast(0.0)) } }
    val horizons = intArrayOf(15, 30, 60, 120); val maxH = 120; val start = FastReversal.NEED; val end = total - maxH - 61; val mid = start + (end - start) / 2
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)
    fun day(e: Int) = fmt.format(Instant.ofEpochMilli(t0 + e * 1000L))
    class Acc { var n = 0; val w = IntArray(4); val l = IntArray(4); val sum = DoubleArray(4); val sq = DoubleArray(4); var close = 0.0; var closeSq = 0.0; var secs = 0.0
        fun hit(h: Int) = if (w[h] + l[h] == 0) Double.NaN else w[h].toDouble() / (w[h] + l[h])
        fun mean(h: Int) = if (n == 0) Double.NaN else sum[h] / n
        fun se(h: Int) = if (n < 2) Double.NaN else sqrt((sq[h] / n - mean(h) * mean(h)).coerceAtLeast(0.0) / n)
        val closeMean get() = if (n == 0) Double.NaN else close / n; val closeSe get() = if (n < 2) Double.NaN else sqrt((closeSq / n - closeMean * closeMean).coerceAtLeast(0.0) / n) }
    fun run(r: RevRule, from: Int, to: Int): Acc { val a = Acc(); var lastUp = -1_000_000; var lastDown = -1_000_000
        for (e in from until to) { if (miss[e + 1] - miss[e - FastReversal.NEED] > 30 || miss[e + maxH + 1] - miss[e + 1] > 6) continue
            val d = FastReversal.check(c, cv, cb, e, r, sig[e]); if (d == 0) continue
            if (d > 0) { if (e - lastUp < FastReversal.COOLDOWN_SEC) continue; lastUp = e } else { if (e - lastDown < FastReversal.COOLDOWN_SEC) continue; lastDown = e }
            a.n++; for (h in horizons.indices) { val g = (c[e + horizons[h]] - c[e]) * d; if (g > 0) a.w[h]++ else if (g < 0) a.l[h]++; a.sum[h] += g; a.sq[h] += g * g }
            // the close of the 1-minute candle in progress: second index k closes at t0 + (k + 1) s
            val tEnd = t0 + (e + 1) * 1000L; val left = ((60_000L - tEnd % 60_000L) % 60_000L / 1000).toInt(); val g = (c[e + left] - c[e]) * d; a.close += g; a.closeSq += g * g; a.secs += left }
        return a }
    val rules = ArrayList<RevRule>(); for (t in intArrayOf(120, 300)) for (w in intArrayOf(5, 10, 15, 20)) for (k in doubleArrayOf(2.0, 3.0, 4.0, 5.0)) for (f in booleanArrayOf(false, true)) rules += RevRule(t, w, k, f)
    val daysSel = (mid - start) / 86400.0; val daysTst = (end - mid) / 86400.0
    val sel = rules.map { it to run(it, start, mid) }
    val ok = sel.filter { it.second.n / daysSel >= 5 }; val best = (ok.ifEmpty { sel }).maxBy { it.second.mean(2).let { m -> if (m.isNaN()) -1e9 else m } }
    val rule = best.first; val tst = run(rule, mid, end)
    fun pc(x: Double) = if (x.isNaN()) "–" else String.format(us, "%.1f%%", x * 100)
    fun f2(x: Double) = if (x.isNaN()) "–" else String.format(us, "%+.2f", x)
    val cont = tst.mean(2) > 2 * tst.se(2)
    val verdict = "Regra escolhida: ${rule.text}. No teste foram ${tst.n} alertas (${String.format(us, "%.1f", tst.n / daysTst)} por dia). 60 s depois do alerta o preço estava mais longe na direção da reversão em ${pc(tst.hit(2))} das vezes, com movimento médio de ${f2(tst.mean(2))} (± ${String.format(us, "%.2f", tst.se(2))}). " +
        (if (cont) "Em média a reversão continuou depois do alerta. " else "Em média a reversão NÃO continuou de forma mensurável depois do alerta: ele avisa que o preço está voltando rápido agora, não prevê o que vem depois. ") +
        "O alerta chega em média ${String.format(us, "%.0f", tst.secs / maxOf(1, tst.n))} s antes do fechamento do candle de 1 minuto; nesse fechamento o preço estava em média ${f2(tst.closeMean)} (± ${String.format(us, "%.2f", tst.closeSe)}) na direção da reversão em relação ao preço do alerta."
    val md = StringBuilder("# Alerta de reversão rápida — laboratório\n\nBTCUSDT, velas de 1 segundo da Binance. Escolha da regra: ${day(start)} a ${day(mid)}. Teste (lido uma vez): ${day(mid)} a ${day(end)}.\n\n")
    md.append("O alerta é **detecção**, não previsão: ele dispara quando o preço já devolveu, em poucos segundos, um múltiplo do movimento normal contra a corrida anterior. A pergunta medida é o que acontece depois, e quanto antes do fechamento do candle ele chega.\n\n")
    md.append("## Regra escolhida\n\n$verdict\n\n| Depois do alerta | Seguiu na direção da reversão | Movimento médio | ± |\n|---|---|---|---|\n")
    for (h in horizons.indices) md.append("| ${horizons[h]} s | ${pc(tst.hit(h))} | ${f2(tst.mean(h))} | ${String.format(us, "%.2f", tst.se(h))} |\n")
    md.append("\nNo período de escolha a mesma regra teve ${best.second.n} alertas, ${pc(best.second.hit(2))} e ${f2(best.second.mean(2))} em 60 s.\n\n## Todas as regras testadas (período de escolha → teste, 60 s depois)\n\n| Corrida | Devolução | Múltiplo | Fluxo | Alertas/dia (escolha) | Média 60 s (escolha) | Alertas (teste) | Seguiu (teste) | Média 60 s (teste) | ± |\n|---|---|---|---|---|---|---|---|---|---|\n")
    for ((r, a) in sel) { val t = run(r, mid, end); md.append("| ${r.trendSec} s | ${r.w} s | ${r.k} | ${if (r.flow) "sim" else "não"} | ${String.format(us, "%.1f", a.n / daysSel)} | ${f2(a.mean(2))} | ${t.n} | ${pc(t.hit(2))} | ${f2(t.mean(2))} | ${String.format(us, "%.2f", t.se(2))} |\n") }
    md.append("\nA tabela inteira do teste está aqui por transparência; a regra do aplicativo foi escolhida só pela coluna de escolha.\n\nLimites: preço e fluxo da Binance, não da corretora; nenhum custo entra nesta conta porque o alerta não é uma entrada; nada foi validado em aparelho.\n")
    File(args[2]).writeText(md.toString())
    val after = horizons.indices.joinToString(", ") { h -> "${horizons[h]} to doubleArrayOf(${String.format(us, "%.5f", tst.hit(h))}, ${String.format(us, "%.4f", tst.mean(h))})" }
    File(args[1]).writeText("package btc.engine\n\n/**\n * The fast-reversal rule `FastReversalLabKt` chose and what it measured on BTCUSDT 1-second data. GENERATED; do not edit by hand.\n * Report: docs/fast-reversal-lab.md.\n */\nobject FastReversalStats {\n    const val generated = true\n    val model: RevModel? = RevModel(RevRule(${rule.trendSec}, ${rule.w}, ${rule.k}, ${rule.flow}), \"${day(mid)} a ${day(end)}\", \"${day(start)} a ${day(mid)}\", ${tst.n}, ${String.format(us, "%.2f", tst.n / daysTst)},\n        mapOf($after), doubleArrayOf(${String.format(us, "%.4f", tst.closeMean)}, ${String.format(us, "%.1f", tst.secs / maxOf(1, tst.n))}),\n        \"${verdict.replace("\"", "'")}\")\n}\n")
    println(verdict)
}
