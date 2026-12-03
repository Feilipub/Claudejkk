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

    fun snapshot(): List<Candle> = synchronized(bars) { ArrayList(bars) }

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
                field(body, "l")!!.toDouble(), field(body, "c")!!.toDouble(), field(body, "v")!!.toDouble()),
                field(body, "x") == "true")
        } catch (e: Exception) { null }
    }

    private val row = Regex("""\[(\d+),"([\d.]+)","([\d.]+)","([\d.]+)","([\d.]+)","([\d.]+)",(\d+)""")

    /** Parses /api/v3/klines. Returns candles and their close times. */
    fun klines(json: String): List<Pair<Candle, Long>> = row.findAll(json).map { m ->
        val g = m.groupValues
        Candle(g[1].toLong(), g[2].toDouble(), g[3].toDouble(), g[4].toDouble(), g[5].toDouble(), g[6].toDouble()) to g[7].toLong()
    }.toList()

    fun serverTime(json: String): Long? = field(json, "serverTime")?.toLongOrNull()
}
