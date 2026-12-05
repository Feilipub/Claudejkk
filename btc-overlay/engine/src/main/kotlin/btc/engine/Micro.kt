package btc.engine

import java.util.TreeMap

/**
 * Builds the per-minute [Micro] aggregates from real exchange messages: spot order-book
 * snapshots (5 levels), futures open interest, liquidation orders, mark/index price and the
 * perpetual's 1-minute close. A field stays NaN for a minute in which its source delivered
 * nothing, so the indicators that need it report "indisponível" instead of a guess.
 */
class MicroAggregator(private val keep: Int = 500) {
    private class Acc {
        var n = 0; var l1 = 0.0; var depth = 0.0; var micro = 0.0; var ofi = 0.0; var ofiAbs = 0.0; var spread = 0.0
        var oi = Double.NaN; var liqBuy = 0.0; var liqSell = 0.0; var futLive = false; var premium = Double.NaN; var perp = Double.NaN
    }
    private val minutes = TreeMap<Long, Acc>()
    private var pbP = Double.NaN; private var pbQ = 0.0; private var paP = Double.NaN; private var paQ = 0.0
    /** Local receive time of the last message of each source (0 = never). */
    @Volatile var lastDepthAt = 0L; private set
    @Volatile var lastFuturesAt = 0L; private set
    @Volatile var lastOiAt = 0L; private set

    private fun acc(t: Long): Acc {
        val m = t - t % 60_000
        return minutes.getOrPut(m) { Acc() }.also { while (minutes.size > keep) minutes.pollFirstEntry() }
    }

    /** One order-book snapshot: prices/quantities best-first. [t] = exchange-synchronised time, [now] = local clock. */
    @Synchronized fun onDepth(t: Long, bidP: DoubleArray, bidQ: DoubleArray, askP: DoubleArray, askQ: DoubleArray, now: Long = t) {
        if (bidP.isEmpty() || askP.isEmpty()) return
        val bp = bidP[0]; val bq = bidQ[0]; val ap = askP[0]; val aq = askQ[0]
        if (bp <= 0 || ap <= bp || bq + aq <= 0) return
        val a = acc(t); a.n++
        a.l1 += (bq - aq) / (bq + aq)
        val sb = bidQ.sum(); val sa = askQ.sum(); a.depth += (sb - sa) / (sb + sa)
        val mid = (bp + ap) / 2; val microPrice = (bp * aq + ap * bq) / (bq + aq)
        a.micro += (microPrice - mid) / (ap - bp)
        a.spread += (ap - bp) / mid * 1e4
        if (!pbP.isNaN()) {
            // order-flow imbalance of the best quotes (Cont, Kukanov & Stoikov)
            var e = 0.0
            if (bp >= pbP) e += bq; if (bp <= pbP) e -= pbQ
            if (ap <= paP) e -= aq; if (ap >= paP) e += paQ
            a.ofi += e; a.ofiAbs += kotlin.math.abs(e)
        }
        pbP = bp; pbQ = bq; paP = ap; paQ = aq; lastDepthAt = now
    }

    /** Call when the book stream reconnects, so the flow imbalance does not span the gap. */
    @Synchronized fun resetBook() { pbP = Double.NaN; paP = Double.NaN }

    @Synchronized fun onOpenInterest(t: Long, oi: Double, now: Long = t) { if (oi > 0) { acc(t).oi = oi; lastOiAt = now } }

    /** A liquidation order: [buy] = executed as BUY (a short was liquidated). */
    @Synchronized fun onLiquidation(t: Long, buy: Boolean, qty: Double) { val a = acc(t); if (buy) a.liqBuy += qty else a.liqSell += qty }

    /** Mark / index price update (arrives every second): also proves the futures stream is alive for this minute. */
    @Synchronized fun onMark(t: Long, mark: Double, index: Double, now: Long = t) {
        val a = acc(t); a.futLive = true; if (index > 0) a.premium = (mark - index) / index; lastFuturesAt = now
    }

    @Synchronized fun onPerpClose(openTime: Long, close: Double) { acc(openTime).perp = close }

    @Synchronized fun micro(openTime: Long): Micro? {
        val a = minutes[openTime] ?: return null
        val n = a.n; val has = n > 0
        return Micro(
            bookL1 = if (has) a.l1 / n else Double.NaN, bookDepth = if (has) a.depth / n else Double.NaN,
            microDev = if (has) a.micro / n else Double.NaN, ofi = if (has && n > 1) (if (a.ofiAbs > 0) a.ofi / a.ofiAbs else 0.0) else Double.NaN,
            spreadBps = if (has) a.spread / n else Double.NaN, openInterest = a.oi,
            liqBuy = if (a.futLive) a.liqBuy else Double.NaN, liqSell = if (a.futLive) a.liqSell else Double.NaN, premium = a.premium,
        )
    }

    @Synchronized fun perp(openTime: Long): Double = minutes[openTime]?.perp ?: Double.NaN

    /** Copies of [candles] with the aggregates of their minute attached. */
    @Synchronized fun attach(candles: List<Candle>): List<Candle> = candles.map { c ->
        val m = micro(c.openTime); val p = perp(c.openTime)
        if (m == null && p.isNaN()) c else c.copy(perpClose = p, micro = m)
    }
}
