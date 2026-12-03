package btc.engine

import java.io.File

/**
 * Backtest of the consensus overlay on closed 1-minute candles.
 * Usage: backtest <csv: openTime,open,high,low,close,volume> [spreadUsd] [threshold...]
 * A flip at the close of bar i is filled at that close; the spread is paid once per flip.
 */
fun main(args: Array<String>) {
    val candles = File(args[0]).readLines().drop(1).map { line ->
        val f = line.split(','); Candle(f[0].toLong(), f[1].toDouble(), f[2].toDouble(), f[3].toDouble(), f[4].toDouble(), f[5].toDouble())
    }
    val spread = args.getOrNull(1)?.toDouble() ?: 6.4
    val thresholds = if (args.size > 2) args.drop(2).map { it.toDouble() } else listOf(0.6, 0.7, 0.8, 0.9)
    val inds = Indicators.all()
    val t0 = System.nanoTime()
    val m = Consensus.voteMatrix(candles, inds)
    println("Velas: ${candles.size} (${candles.size / 1440} dias)  indicadores: ${inds.size}  calculo: ${(System.nanoTime() - t0) / 1_000_000} ms  spread: $spread USD")
    val warm = 300
    for (th in thresholds) {
        var sig = Signal.NEUTRO; var entry = 0.0; var trades = 0; var wins = 0; var gross = 0.0; var bars = 0L
        var lastFlip = 0
        for (i in warm until candles.size) {
            var b = 0; var s = 0; for (k in inds.indices) { val v = m[k][i]; if (v > 0) b++ else if (v < 0) s++ }
            val nxt = Consensus.next(sig, Tally(b, s, inds.size), th)
            if (nxt != sig) {
                val px = candles[i].close
                if (sig != Signal.NEUTRO) {
                    val pnl = (if (sig == Signal.COMPRA) px - entry else entry - px) - spread
                    trades++; if (pnl > 0) wins++; gross += pnl; bars += i - lastFlip
                }
                sig = nxt; entry = px; lastFlip = i
            }
        }
        val days = (candles.size - warm) / 1440.0
        println(String.format("consenso>=%2.0f%%  operacoes=%6d (%5.1f/dia)  duracao media=%5.1f min  acerto=%5.1f%%  resultado liquido=%10.0f USD por 1 BTC  (lote 0.07: %8.0f USD)",
            th * 100, trades, trades / days, if (trades == 0) 0.0 else bars.toDouble() / trades, if (trades == 0) 0.0 else 100.0 * wins / trades, gross, gross * 0.07))
    }
}
