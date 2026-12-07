package btc.engine

/**
 * Per-minute microstructure and derivatives aggregates. Every field is NaN when the
 * real source did not deliver it for that minute; nothing here is ever estimated.
 */
data class Micro(
    /** Mean level-1 imbalance (bidQty-askQty)/(bidQty+askQty) over the minute, -1..1. */
    val bookL1: Double = Double.NaN,
    /** Mean 5-level depth imbalance over the minute, -1..1. */
    val bookDepth: Double = Double.NaN,
    /** Mean (microprice - mid) / spread over the minute, -0.5..0.5. */
    val microDev: Double = Double.NaN,
    /** Order-flow imbalance of best bid/ask updates over the minute: net flow / total flow, -1..1. */
    val ofi: Double = Double.NaN,
    /** Mean bid-ask spread in basis points. */
    val spreadBps: Double = Double.NaN,
    /** Futures open interest (contracts) at the end of the minute. */
    val openInterest: Double = Double.NaN,
    /** Liquidated quantity executed as BUY (shorts liquidated) / SELL (longs liquidated) in the minute. */
    val liqBuy: Double = Double.NaN,
    val liqSell: Double = Double.NaN,
    /** (mark - index) / index of the perpetual at the end of the minute. */
    val premium: Double = Double.NaN,
)

/** One M1 bar. [openTime] is epoch milliseconds of the bar start. Optional fields are NaN when unknown. */
data class Candle(
    val openTime: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    /** Number of trades in the minute. */
    val trades: Double = Double.NaN,
    /** Taker-buy base volume (aggressive buyers) in the minute. */
    val takerBuy: Double = Double.NaN,
    /** Close of the USDT-M perpetual for the same minute. */
    val perpClose: Double = Double.NaN,
    val micro: Micro? = null,
)

/** Column-oriented view of a candle list, so indicator math runs on primitive arrays. */
class Series(private val candles: List<Candle>) {
    val size = candles.size
    val o = DoubleArray(size) { candles[it].open }
    val h = DoubleArray(size) { candles[it].high }
    val l = DoubleArray(size) { candles[it].low }
    val c = DoubleArray(size) { candles[it].close }
    val v = DoubleArray(size) { candles[it].volume }
    val typical = DoubleArray(size) { (h[it] + l[it] + c[it]) / 3.0 }
    val median = DoubleArray(size) { (h[it] + l[it]) / 2.0 }
    val trades = DoubleArray(size) { candles[it].trades }
    val takerBuy = DoubleArray(size) { candles[it].takerBuy }
    /** Taker buy minus taker sell volume (NaN without flow data). */
    val delta = DoubleArray(size) { 2 * takerBuy[it] - v[it] }
    val perp = DoubleArray(size) { candles[it].perpClose }
    private fun m(f: (Micro) -> Double) = DoubleArray(size) { candles[it].micro?.let(f) ?: Double.NaN }
    val bookL1 = m { it.bookL1 }
    val bookDepth = m { it.bookDepth }
    val microDev = m { it.microDev }
    val ofi = m { it.ofi }
    val spreadBps = m { it.spreadBps }
    val oi = m { it.openInterest }
    val liqBuy = m { it.liqBuy }
    val liqSell = m { it.liqSell }
    val premium = m { it.premium }
}
