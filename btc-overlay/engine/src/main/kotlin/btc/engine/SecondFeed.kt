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
 */
class SecondFeed(
    private val symbol: String,
    private val onSecond: (Sec) -> Unit,
    private val onPrice: (price: Double, exchangeTime: Long) -> Unit = { _, _ -> },
    private val restHosts: List<String> = listOf("https://data-api.binance.vision", "https://api.binance.com", "https://api1.binance.com"),
    private val wsHosts: List<String> = listOf("wss://data-stream.binance.vision", "wss://stream.binance.com:9443"),
    private val clock: () -> Long = System::currentTimeMillis,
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

    fun start() { if (running) return; running = true; exec.execute { connect() }
        exec.scheduleWithFixedDelay({ runCatching { if (running && connected && clock() - lastMessageAt > STALE_MS) { note = "sem dados há ${(clock() - lastMessageAt) / 1000} s: reconectando"; drop() } } }, 2, 2, TimeUnit.SECONDS) }
    fun stop() { running = false; generation++; runCatching { ws?.cancel() }; exec.shutdownNow(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }

    private fun get(path: String): String? { for (h in restHosts) { val r = runCatching { rest.newCall(Request.Builder().url(h + path).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } }.getOrNull(); if (r != null) return r }; return null }
    private fun backfill(): Boolean {
        get("/api/v3/time")?.let { Regex("\"serverTime\":(\\d+)").find(it)?.groupValues?.get(1)?.toLongOrNull() }?.let { clockOffset = it - clock(); synced = true }
        val body = get("/api/v3/klines?symbol=$symbol&interval=1s&limit=$BACKFILL") ?: return false; val t = now()
        for ((c, close) in BinanceParse.klines(body)) if (close < t) onSecond(Sec(c.openTime, c.close, c.volume, if (c.takerBuy.isNaN()) 0.0 else c.takerBuy))
        return true
    }
    private fun drop() { connected = false; generation++; runCatching { ws?.cancel() }; retry() }
    private fun retry() { if (!running) return; reconnects++; val d = backoff.next(); runCatching { exec.schedule({ connect() }, d, TimeUnit.MILLISECONDS) } }
    private fun connect() {
        if (!running) return; val gen = ++generation
        if (!backfill()) { note = "sem resposta da Binance (REST)"; retry(); return }
        val host = wsHosts[wsIndex++ % wsHosts.size]; note = "abrindo o fluxo ao vivo"
        ws = client.newWebSocket(Request.Builder().url("$host/ws/${symbol.lowercase()}@kline_1s").build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { if (gen != generation) return; connected = true; lastMessageAt = clock(); note = "ao vivo" }
            override fun onMessage(webSocket: WebSocket, text: String) { if (gen != generation) return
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
