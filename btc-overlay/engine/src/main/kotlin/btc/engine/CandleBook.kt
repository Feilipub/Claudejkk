package btc.engine

/**
 * Ordered 1-minute candle store fed by kline events. Each event updates the forming candle;
 * a candle is only treated as closed when the exchange marks it final (or when the next
 * minute starts without that mark). Out-of-order and duplicate events are ignored; a missing
 * minute is reported so the caller can resync history over REST.
 */
class CandleBook(private val max: Int = 400) {
    enum class Event { FORMING, CLOSED, NEW_BAR, GAP, IGNORED }

    private val bars = ArrayList<Candle>(max + 1)
    private var lastFinal = false
    /** Count of candles that rolled over without an explicit final event. */
    var unconfirmedCloses = 0; private set

    val size get() = synchronized(bars) { bars.size }
    /** True when the newest stored candle is final (no forming candle yet). */
    val lastIsFinal get() = synchronized(bars) { lastFinal }

    /** Replaces closed history (REST), keeping a newer forming candle if we have one. */
    fun bootstrap(history: List<Candle>, lastHistoryIsFinal: Boolean) = synchronized(bars) {
        val forming = bars.lastOrNull()?.takeIf { !lastFinal && history.isNotEmpty() && it.openTime > history.last().openTime }
        bars.clear(); bars.addAll(history.sortedBy { it.openTime }.distinctBy { it.openTime }.takeLast(max))
        lastFinal = lastHistoryIsFinal
        if (forming != null) { bars += forming; lastFinal = false }
        trim()
    }

    fun onKline(c: Candle, final: Boolean): Event = synchronized(bars) {
        val last = bars.lastOrNull()
        when {
            last == null -> { bars += c; lastFinal = final; if (final) Event.CLOSED else Event.FORMING }
            c.openTime < last.openTime -> Event.IGNORED                      // out of order
            c.openTime == last.openTime -> {
                if (lastFinal) Event.IGNORED                                  // already closed: keep it
                else { bars[bars.size - 1] = c; lastFinal = final; if (final) Event.CLOSED else Event.FORMING }
            }
            else -> {
                val gap = c.openTime - last.openTime > MINUTE
                if (!lastFinal) { unconfirmedCloses++; lastFinal = true }       // previous rolled over: treat as closed
                bars += c; lastFinal = final; trim()
                if (gap) Event.GAP else Event.NEW_BAR
            }
        }
    }

    /**
     * A single trade between two kline events: moves the close (and the extremes) of the forming candle at once.
     * Volume and flow are left to the next kline event, which replaces the candle with the exchange's own totals.
     * @return true when the forming candle changed.
     */
    fun onTrade(time: Long, price: Double): Boolean = synchronized(bars) {
        val last = bars.lastOrNull() ?: return false
        if (price > 0) { if (exHigh.isNaN() || price > exHigh) exHigh = price; if (exLow.isNaN() || price < exLow) exLow = price }
        if (lastFinal || time < last.openTime || time >= last.openTime + MINUTE || price <= 0 || price == last.close) return false
        bars[bars.size - 1] = last.copy(close = price, high = maxOf(last.high, price), low = minOf(last.low, price)); true
    }

    private var exHigh = Double.NaN; private var exLow = Double.NaN
    /** Highest and lowest trade since the last call (null = no trade): a target or stop touched between two screen updates is not lost. */
    fun drainExtremes(): Pair<Double, Double>? = synchronized(bars) { if (exHigh.isNaN()) null else (exHigh to exLow).also { exHigh = Double.NaN; exLow = Double.NaN } }

    fun snapshot(): List<Candle> = synchronized(bars) { ArrayList(bars) }
    /** The candles and whether the last one is final, read together: a close arriving in between cannot mislabel a forming candle as closed. */
    fun snapshotFinal(): Pair<List<Candle>, Boolean> = synchronized(bars) { ArrayList(bars) to lastFinal }

    private fun trim() { while (bars.size > max) bars.removeAt(0) }

    companion object { const val MINUTE = 60_000L }
}

/** Exponential reconnect delay: 1 s, 2 s, 4 s … capped; reset after a healthy message. */
class Backoff(private val baseMs: Long = 1_000, private val maxMs: Long = 30_000) {
    private var attempt = 0
    fun next(): Long { val d = minOf(maxMs, baseMs shl minOf(attempt, 20)); attempt++; return d }
    fun reset() { attempt = 0 }
    val attempts get() = attempt
}

/** Minimal parsers for Binance payloads (no JSON library, works on JVM and Android). */
object BinanceParse {
    data class Kline(val eventTime: Long, val candle: Candle, val final: Boolean)

    private fun field(s: String, key: String, from: Int = 0): String? {
        val k = "\"$key\":"; val i = s.indexOf(k, from); if (i < 0) return null
        var j = i + k.length
        return if (s[j] == '"') { val e = s.indexOf('"', j + 1); s.substring(j + 1, e) }
        else { var e = j; while (e < s.length && s[e] != ',' && s[e] != '}') e++; s.substring(j, e) }
    }

    /** Parses a `<symbol>@kline_1m` stream message. Returns null for anything else. */
    fun kline(msg: String): Kline? {
        val k = msg.indexOf("\"k\":{"); if (k < 0) return null
        val body = msg.substring(k)
        val ev = field(msg.substring(0, k), "E")?.toLongOrNull() ?: 0L
        return try {
            Kline(ev, Candle(field(body, "t")!!.toLong(), field(body, "o")!!.toDouble(), field(body, "h")!!.toDouble(),
                field(body, "l")!!.toDouble(), field(body, "c")!!.toDouble(), field(body, "v")!!.toDouble(),
                trades = field(body, "n")?.toDoubleOrNull() ?: Double.NaN, takerBuy = field(body, "V")?.toDoubleOrNull() ?: Double.NaN),
                field(body, "x") == "true")
        } catch (e: Exception) { null }
    }

    data class Trade(val eventTime: Long, val tradeTime: Long, val price: Double)

    /** Parses a `<symbol>@aggTrade` stream message. Returns null for anything else. */
    fun trade(msg: String): Trade? {
        if (!msg.contains("\"e\":\"aggTrade\"")) return null
        return try { Trade(field(msg, "E")!!.toLong(), field(msg, "T")!!.toLong(), field(msg, "p")!!.toDouble()) } catch (e: Exception) { null }
    }

    // [openTime, open, high, low, close, volume, closeTime, quoteVolume, trades, takerBuyBase, ...]
    private val row = Regex("""\[(\d+),"([\d.]+)","([\d.]+)","([\d.]+)","([\d.]+)","([\d.]+)",(\d+)(?:,"([\d.]+)",(\d+),"([\d.]+)")?""")

    /** Parses /api/v3/klines (spot) or /fapi/v1/klines (futures). Returns candles and their close times. */
    fun klines(json: String): List<Pair<Candle, Long>> = row.findAll(json).map { m ->
        val g = m.groupValues
        Candle(g[1].toLong(), g[2].toDouble(), g[3].toDouble(), g[4].toDouble(), g[5].toDouble(), g[6].toDouble(),
            trades = g[9].toDoubleOrNull() ?: Double.NaN, takerBuy = g[10].toDoubleOrNull() ?: Double.NaN) to g[7].toLong()
    }.toList()

    /** Name of the stream in a combined-stream envelope `{"stream":"...","data":{...}}`, or "" for a raw message. */
    fun stream(msg: String): String = if (msg.startsWith("{\"stream\":\"")) msg.substring(11, msg.indexOf('"', 11)) else ""

    class Depth(val bidP: DoubleArray, val bidQ: DoubleArray, val askP: DoubleArray, val askQ: DoubleArray)

    private fun levels(msg: String, key: String): Pair<DoubleArray, DoubleArray>? {
        val k = msg.indexOf("\"$key\":[["); if (k < 0) return null
        val end = msg.indexOf("]]", k); if (end < 0) return null
        val nums = msg.substring(k + key.length + 4, end).split(',').map { it.trim('[', ']', '"').toDoubleOrNull() ?: return null }
        if (nums.size < 2 || nums.size % 2 != 0) return null
        return DoubleArray(nums.size / 2) { nums[2 * it] } to DoubleArray(nums.size / 2) { nums[2 * it + 1] }
    }

    /** Parses a partial book depth message (`<symbol>@depth5`, one snapshot per second, or REST /api/v3/depth). */
    fun depth(msg: String): Depth? {
        val b = levels(msg, "bids") ?: levels(msg, "b") ?: return null
        val a = levels(msg, "asks") ?: levels(msg, "a") ?: return null
        return Depth(b.first, b.second, a.first, a.second)
    }

    data class Mark(val eventTime: Long, val mark: Double, val index: Double)

    /** Parses a futures `<symbol>@markPrice@1s` message ("p" = mark price, "i" = index price). */
    fun markPrice(msg: String): Mark? {
        if (!msg.contains("\"markPriceUpdate\"")) return null
        return try { Mark(field(msg, "E")!!.toLong(), field(msg, "p")!!.toDouble(), field(msg, "i")!!.toDouble()) } catch (e: Exception) { null }
    }

    data class Liquidation(val eventTime: Long, val buy: Boolean, val qty: Double)

    /** Parses a futures `<symbol>@forceOrder` message ("S" = side, "z" = filled quantity, "q" = order quantity). */
    fun forceOrder(msg: String): Liquidation? {
        if (!msg.contains("\"forceOrder\"")) return null
        val o = msg.indexOf("\"o\":{"); if (o < 0) return null
        val body = msg.substring(o)
        return try {
            val qty = field(body, "z")?.toDoubleOrNull()?.takeIf { it > 0 } ?: field(body, "q")!!.toDouble()
            Liquidation(field(msg.substring(0, o), "E")!!.toLong(), field(body, "S") == "BUY", qty)
        } catch (e: Exception) { null }
    }

    /** Parses GET /fapi/v1/openInterest: (open interest in contracts, exchange time). */
    fun openInterest(json: String): Pair<Double, Long>? {
        val oi = field(json, "openInterest")?.toDoubleOrNull() ?: return null
        return oi to (field(json, "time")?.toLongOrNull() ?: 0L)
    }

    fun serverTime(json: String): Long? = field(json, "serverTime")?.toLongOrNull()
}
