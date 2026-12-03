package btc.engine

/** One OHLCV bar. [openTime] is epoch milliseconds of the bar start. */
data class Candle(
    val openTime: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
)

/** Column-oriented view of a candle list, so indicator math runs on primitive arrays. */
class Series(candles: List<Candle>) {
    val size = candles.size
    val o = DoubleArray(size) { candles[it].open }
    val h = DoubleArray(size) { candles[it].high }
    val l = DoubleArray(size) { candles[it].low }
    val c = DoubleArray(size) { candles[it].close }
    val v = DoubleArray(size) { candles[it].volume }
    val typical = DoubleArray(size) { (h[it] + l[it] + c[it]) / 3.0 }
    val median = DoubleArray(size) { (h[it] + l[it]) / 2.0 }
}
