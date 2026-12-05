package btc.engine

import kotlin.math.sqrt

/**
 * Measures the office as the Contínuo profile uses it: flat and the office has a side on a closed candle -> enter at the next open,
 * stop 1 ATR, target 2 ATR, 30 candles of time, stop checked before target inside a candle, cost charged per operation.
 * Nothing is fitted here: the gang's parameters are a fixed grid and the weights are each capanga's own running score.
 * args: csv [cost]
 */
fun main(args: Array<String>) { val cs = loadCsv(args[0]); val cost = args.getOrNull(1)?.toDouble() ?: 6.4; val n = cs.size; val f = GangFrame(cs); val office = TonyOffice()
    class R { val nets = ArrayList<Double>(); var gross = 0.0 }
    val modes = listOf("escritório ponderado", "maioria simples", "contra o escritório"); val res = modes.map { listOf(R(), R(), R()) }
    val dirs = IntArray(n); val maj = IntArray(n)
    for (i in 100 until n) { val v = office.onClosed(cs.subList(maxOf(0, i + 1 - TonyOffice.WINDOW - 2), i + 1)) ?: continue; dirs[i] = v.dir; maj[i] = if (v.buy > v.sell) 1 else if (v.sell > v.buy) -1 else 0 }
    val third = (n - 1000) / 3
    for ((mi, _) in modes.withIndex()) { var i = 1000
        while (i < n - 32) { val d = when (mi) { 0 -> dirs[i]; 1 -> maj[i]; else -> -dirs[i] }; if (d == 0 || f.atr[i] < 2 * cost) { i++; continue }
            val e = f.o[i + 1]; val a = f.atr[i]; val st = e - d * a; val tg = e + d * 2 * a; var exit = Double.NaN; var j = i + 1
            while (j <= i + 30) { if ((if (d > 0) f.l[j] <= st else f.h[j] >= st)) { exit = st; break }; if ((if (d > 0) f.h[j] >= tg else f.l[j] <= tg)) { exit = tg; break }; j++ }
            if (exit.isNaN()) { j = i + 30; exit = f.c[j] }
            val g = (exit - e) * d; val seg = minOf(2, (i - 1000) / third); res[mi][seg].nets += g - cost; res[mi][seg].gross += g; i = j } }
    val days = (n - 1000) / 1440.0 / 3
    for ((mi, m) in modes.withIndex()) for (s in 0..2) { val r = res[mi][s]; val k = r.nets.size; val mean = r.nets.average(); val sd = sqrt(r.nets.sumOf { (it - mean) * (it - mean) } / k); 
        println(String.format("%-22s terço %d: %5d ops (%.0f/dia)  líquido/op %+.2f ± %.2f  bruto/op %+.2f  acerto %.1f%%", m, s + 1, k, k / days, mean, sd / sqrt(k.toDouble()), r.gross / k, 100.0 * r.nets.count { it > 0 } / k)) }
}
