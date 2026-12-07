package btc.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Binance 1-second feed for one symbol: the last [BACKFILL] seconds by REST, then the `kline_1s` WebSocket. The exchange clock is read once per
 * connection so that "now" means the exchange's now. Reconnects with exponential backoff across mirror hosts and refills the hole by REST.
 * [onSecond] receives every closed second (possibly more than once: the consumer keeps one per open time); [onPrice] the last traded price.
 *
 * With [mid] = true the feed reads the best bid and ask instead (`bookTicker`) and builds the seconds itself from their middle: a thinly traded
 * pair's last trade jumps between bid and ask, which looks like a reversal that no other quote of the same asset has. The exchange keeps no
 * history of the book, so the first connection is seeded with the last minutes of last-trade prices, shifted to end at the current middle;
 * every second after that is the middle itself. A second's "volume" is 1 when
 * the middle changed from the second before and its "buy" part 1 when it rose, the same definition the binary lab uses for currency pairs.
 */
class SecondFeed(
    private val symbol: String,
    private val onSecond: (Sec) -> Unit,
    private val onPrice: (price: Double, exchangeTime: Long) -> Unit = { _, _ -> },
    private val restHosts: List<String> = listOf("https://data-api.binance.vision", "https://api.binance.com", "https://api1.binance.com"),
    private val wsHosts: List<String> = listOf("wss://data-stream.binance.vision", "wss://stream.binance.com:9443"),
    private val clock: () -> Long = System::currentTimeMillis,
    private val mid: Boolean = false,
    /** Closed seconds asked from REST before the stream starts (kline mode), up to 2000. */
    private val backfillSec: Int = BACKFILL,
) {
    private val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).pingInterval(15, TimeUnit.SECONDS).build()
    private val rest = client.newBuilder().readTimeout(5, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()
    private val exec = Executors.newSingleThreadScheduledExecutor()
    private val backoff = Backoff()
    @Volatile private var ws: WebSocket? = null
    @Volatile private var running = false
    private var generation = 0; private var wsIndex = 0
    /** Exchange time minus this device's time, in ms. */
    @Volatile var clockOffset = 0L; private set
    @Volatile var synced = false; private set
    @Volatile var connected = false; private set
    @Volatile var reconnects = 0; private set
    /** ms between the exchange event and its arrival here (-1 unknown). */
    @Volatile var latencyMs = -1L; private set
    @Volatile var lastMessageAt = 0L; private set
    @Volatile var note = "conectando"; private set
    /** The exchange's current time as far as this device knows. */
    fun now() = clock() + clockOffset

    /** Mid mode: the last minutes by last trade, used once to start with a history instead of an empty window. */
    @Volatile private var seed: List<Sec>? = null; private var seeded = false
    @Volatile private var lastMid = Double.NaN; private var prevMid = Double.NaN; private var lastEmitted = 0L
    /** Spread of the book in price units (NaN in trade mode or before the first quote). */
    @Volatile var spread = Double.NaN; private set
    private val bidRe = Regex("\"b\":\"([0-9.]+)\""); private val askRe = Regex("\"a\":\"([0-9.]+)\"")

    fun start() { if (running) return; running = true; exec.execute { connect() }
        // a quiet book is normal, so in mid mode silence is not staleness: a dead connection is found by the WebSocket ping
        if (!mid) exec.scheduleWithFixedDelay({ runCatching { if (running && connected && clock() - lastMessageAt > STALE_MS) { note = "sem dados há ${(clock() - lastMessageAt) / 1000} s: reconectando"; drop() } } }, 2, 2, TimeUnit.SECONDS)
        else exec.scheduleAtFixedRate({ runCatching { emitSeconds() } }, 200, 200, TimeUnit.MILLISECONDS) }
    /** Mid mode: closes every second that ended since the last call with the middle price in force at its end. Nothing is emitted while disconnected. */
    private fun emitSeconds() { val m = lastMid; if (!running || !connected || m.isNaN()) { lastEmitted = 0L; return }
        val open = now() / 1000 * 1000 - 1000
        if (lastEmitted == 0L) { lastEmitted = open - 1000; prevMid = m
            // first quote of the first connection: hand over the seed, moved so that its last price is the middle now (a last trade sits on the bid or the ask)
            seed?.let { sd -> seed = null; if (sd.isNotEmpty()) { val shift = m - sd.last().c; var p = sd.first().c + shift
                for (s in sd) if (s.t <= lastEmitted) { val c = s.c + shift; onSecond(Sec(s.t, c, if (c != p) 1.0 else 0.0, if (c > p) 1.0 else 0.0)); p = c } } } }
        while (lastEmitted < open) { lastEmitted += 1000; onSecond(Sec(lastEmitted, m, if (m != prevMid) 1.0 else 0.0, if (m > prevMid) 1.0 else 0.0)); prevMid = m } }
    fun stop() { running = false; generation++; runCatching { ws?.cancel() }; exec.shutdownNow(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }

    private fun get(path: String): String? { for (h in restHosts) { val r = runCatching { rest.newCall(Request.Builder().url(h + path).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } }.getOrNull(); if (r != null) return r }; return null }
    private fun backfill(): Boolean {
        val time = get("/api/v3/time")?.let { Regex("\"serverTime\":(\\d+)").find(it)?.groupValues?.get(1)?.toLongOrNull() }?.also { clockOffset = it - clock(); synced = true }
        if (mid) { if (!seeded) { val body = get("/api/v3/klines?symbol=$symbol&interval=1s&limit=$BACKFILL"); if (body != null) { seeded = true; seed = BinanceParse.klines(body).map { Sec(it.first.openTime, it.first.close, 0.0, 0.0) } } }
            return time != null || synced }
        val body = get("/api/v3/klines?symbol=$symbol&interval=1s&limit=${backfillSec.coerceIn(1, 1000)}") ?: return false; val t = now(); val newest = BinanceParse.klines(body)
        // Binance answers at most 1000 bars a request: a longer history takes one older page, delivered first
        val older = if (backfillSec > 1000 && newest.isNotEmpty()) get("/api/v3/klines?symbol=$symbol&interval=1s&limit=${(backfillSec - 1000).coerceAtMost(1000)}&endTime=${newest.first().first.openTime - 1}")?.let { BinanceParse.klines(it) } ?: emptyList() else emptyList()
        for ((c, close) in older + newest) if (close < t) onSecond(Sec(c.openTime, c.close, c.volume, if (c.takerBuy.isNaN()) 0.0 else c.takerBuy))
        return true
    }
    private fun drop() { connected = false; generation++; runCatching { ws?.cancel() }; retry() }
    private fun retry() { if (!running) return; reconnects++; val d = backoff.next(); runCatching { exec.schedule({ connect() }, d, TimeUnit.MILLISECONDS) } }
    private fun connect() {
        if (!running) return; val gen = ++generation
        if (!backfill()) { note = "sem resposta da Binance (REST)"; retry(); return }
        val host = wsHosts[wsIndex++ % wsHosts.size]; note = "abrindo o fluxo ao vivo"
        ws = client.newWebSocket(Request.Builder().url("$host/ws/${symbol.lowercase()}@" + (if (mid) "bookTicker" else "kline_1s")).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { if (gen != generation) return; lastMid = Double.NaN; connected = true; lastMessageAt = clock(); note = "ao vivo" }
            override fun onMessage(webSocket: WebSocket, text: String) { if (gen != generation) return
                if (mid) { val b = bidRe.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return; val a = askRe.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return
                    if (!(b > 0) || a < b) return; lastMessageAt = clock(); backoff.reset(); lastMid = (a + b) / 2; spread = a - b; onPrice(lastMid, now()); return }
                val k = BinanceParse.kline(text) ?: return; lastMessageAt = clock(); backoff.reset()
                if (k.eventTime > 0) latencyMs = (now() - k.eventTime).coerceAtLeast(0)
                val c = k.candle; onPrice(c.close, if (k.eventTime > 0) k.eventTime else now())
                if (k.final) onSecond(Sec(c.openTime, c.close, c.volume, if (c.takerBuy.isNaN()) 0.0 else c.takerBuy)) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { if (gen != generation) return; connected = false; note = "fluxo fechado: reconectando"; exec.execute { retry() } }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { if (gen != generation) return; connected = false; note = "falha no fluxo: " + (t.message ?: t.javaClass.simpleName); runCatching { exec.execute { retry() } } }
        })
    }
    companion object { const val BACKFILL = 600; const val STALE_MS = 8_000L }
}
