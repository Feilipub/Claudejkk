package btc.engine

import java.util.stream.IntStream
import kotlin.math.sqrt

/**
 * Measures the rooms' calculated exit: the shipped desk (plans, target, stop, flip, rearm of [RoomStats]) with each combination of
 * exit rules, chosen on the first two thirds of the data and reported on the last third. Closed candles only.
 * args: csv [cost]
 */
fun main(args: Array<String>) { val cs = loadCsv(args[0]); val cost = args.getOrNull(1)?.toDouble() ?: 6.4; val n = cs.size; val w = RoomCtx.WINDOW
    val views = arrayOfNulls<RoomsView>(n)
    IntStream.range(w - 1, n).parallel().forEach { i -> views[i] = Rooms.evaluate(cs.subList(i - w + 1, i + 1), cs[i].openTime)?.let { RoomsView(cs[i].openTime + 60_000, emptyList(), it.dir, it.key, it.plan, cs[i].close, it.atr) } }
    val split = w + (n - w) * 2 / 3
    fun run(a: Int, b: Int, cfg: RoomExitConfig): List<RoomTrade> { val dk = RoomsDesk(0, 0, exitCfg = cfg)
        for (i in a until b) { val v = views[i] ?: continue; dk.update(v, cs[i].close, v.time, cs[i].high, cs[i].low, false, if (cfg.any) cs.subList(i - 40, i + 1) else null) }
        return dk.trades.toList() }
    fun stat(l: List<RoomTrade>): String { val x = l.map { (it.exit - it.entry) * it.dir - cost }; val m = x.average(); val se = sqrt(x.sumOf { (it - m) * (it - m) } / x.size) / sqrt(x.size.toDouble())
        return String.format("%5d ops  líquido/op %+.2f ± %.2f  acerto %.1f%%  duração %.1f min", x.size, m, se, 100.0 * x.count { it > 0 } / x.size, l.map { (it.end - it.start) / 60000.0 }.average()) }
    fun exp(l: List<RoomTrade>) = l.sumOf { (it.exit - it.entry) * it.dir - cost } / l.size
    val grid = ArrayList<RoomExitConfig>()
    for (mo in listOf(false, true)) for (gv in listOf(0.0 to 0.0, 0.6 to 0.3, 1.0 to 0.5, 0.4 to 0.2)) for (cu in listOf(0.0, 0.5, 0.7)) for (bd in listOf(false, true)) for (st in listOf(false, true)) grid += RoomExitConfig(mo, gv.first, gv.second, cu, bd, st)
    println("dados: $n candles; escolha até o candle $split; teste depois. Custo $cost.")
    println("BASE (sem saída calculada)  escolha: " + stat(run(w, split, RoomExitConfig.OFF))); println("BASE (sem saída calculada)  teste:   " + stat(run(split, n, RoomExitConfig.OFF)))
    val singles = listOf("momento" to RoomExitConfig(momentum = true), "devolução 0,6/0,3" to RoomExitConfig(giveArm = 0.6, giveBack = 0.3), "devolução 1,0/0,5" to RoomExitConfig(giveArm = 1.0, giveBack = 0.5), "corte 0,5" to RoomExitConfig(cutShare = 0.5), "corte 0,7" to RoomExitConfig(cutShare = 0.7), "banda" to RoomExitConfig(band = true), "parado" to RoomExitConfig(stall = true))
    for ((nm, c) in singles) println(String.format("%-20s escolha: %s | teste: %s", nm, stat(run(w, split, c)), stat(run(split, n, c))))
    val scored = grid.map { it to exp(run(w, split, it)) }.sortedByDescending { it.second }
    for ((c, e) in scored.take(5)) { val t = run(split, n, c); println(String.format("ESCOLHA %+.2f  %s  -> teste: %s  saídas: %s", e, c.save(), stat(t), t.groupingBy { it.why }.eachCount())) }
}
