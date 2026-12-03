package btc.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Connection health shown on the panel. */
data class ConnStatus(
    val state: State, val latencyMs: Long?, val reconnects: Int, val note: String = "",
) {
    enum class State { CONECTANDO, AO_VIVO, ATRASADO, RECONECTANDO }
}

/**
 * Binance 1-minute kline feed: REST history + server-clock sync, then the kline WebSocket.
 * Exponential-backoff reconnects across mirror hosts, stale-data watchdog, latency from the
 * exchange event time, and REST resync when a minute is missing.
 */
class BinanceFeed(
    private val symbol: String,
    private val onUpdate: (candles: List<Candle>, lastClosed: Boolean) -> Unit,
    private val onStatus: (ConnStatus) -> Unit,
    private val restHosts: List<String> = listOf("https://api.binance.com", "https://api1.binance.com", "https://data-api.binance.vision"),
    private val wsHosts: List<String> = listOf("wss://stream.binance.com:9443", "wss://data-stream.binance.vision"),
    private val staleMs: Long = 5_000,
    private val backoff: Backoff = Backoff(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS).build()
    private val exec: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    val book = CandleBook()
    @Volatile private var ws: WebSocket? = null
    @Volatile private var running = false
    @Volatile private var lastMsgAt = 0L
    @Volatile private var clockOffset = 0L
    @Volatile private var latency: Long? = null
    @Volatile private var state = ConnStatus.State.CONECTANDO
    @Volatile var reconnects = 0; private set
    private var wsIndex = 0
    private var watchdog: ScheduledFuture<*>? = null
    private var generation = 0

    fun start() {
        running = true
        exec.execute { syncHistory(); connect() }
        watchdog = exec.scheduleWithFixedDelay(::checkStale, 1, 1, TimeUnit.SECONDS)
    }

    fun stop() {
        running = false; ws?.cancel(); watchdog?.cancel(false)
        exec.shutdownNow(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }

    /** True if no message arrived within [staleMs]: decisions must not be made on this data. */
    fun isStale(): Boolean = lastMsgAt == 0L || clock() - lastMsgAt > staleMs

    private fun status(s: ConnStatus.State, note: String = "") { state = s; onStatus(ConnStatus(s, latency, reconnects, note)) }

    private fun get(path: String): String? {
        for (host in restHosts) {
            try {
                client.newCall(Request.Builder().url(host + path).build()).execute().use { r ->
                    if (r.isSuccessful) return r.body!!.string()
                }
            } catch (_: Exception) { }
        }
        return null
    }

    /** REST history; the newest REST candle is final only if its close time has passed. */
    private fun syncHistory() {
        get("/api/v3/time")?.let { BinanceParse.serverTime(it) }?.let { clockOffset = it - clock() }
        val json = get("/api/v3/klines?symbol=$symbol&interval=1m&limit=400") ?: run { status(state, "histórico indisponível"); return }
        val rows = BinanceParse.klines(json); if (rows.isEmpty()) return
        val now = clock() + clockOffset
        val final = rows.last().second < now
        book.bootstrap(rows.map { it.first }, final)
    }

    private fun connect() {
        if (!running) return
        val gen = ++generation
        status(if (reconnects == 0) ConnStatus.State.CONECTANDO else ConnStatus.State.RECONECTANDO)
        val url = "${wsHosts[wsIndex % wsHosts.size]}/ws/${symbol.lowercase()}@kline_1m"
        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { if (gen == generation) handle(text) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { if (gen == generation) scheduleReconnect("falha: ${t.javaClass.simpleName}") }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { if (gen == generation) scheduleReconnect("fechada ($code)") }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
        })
    }

    private fun scheduleReconnect(why: String) {
        if (!running) return
        generation++                      // invalidate callbacks of the dead socket
        ws?.cancel(); reconnects++; wsIndex++
        val delay = backoff.next()
        status(ConnStatus.State.RECONECTANDO, "$why · nova tentativa em ${delay / 1000}s")
        try { exec.schedule({ if (book.size == 0) syncHistory(); connect() }, delay, TimeUnit.MILLISECONDS) } catch (_: Exception) { }
    }

    private fun handle(text: String) {
        val k = BinanceParse.kline(text) ?: return
        lastMsgAt = clock(); backoff.reset()
        if (k.eventTime > 0) latency = (clock() + clockOffset - k.eventTime).coerceAtLeast(0)
        if (state != ConnStatus.State.AO_VIVO) status(ConnStatus.State.AO_VIVO)
        when (book.onKline(k.candle, k.final)) {
            CandleBook.Event.IGNORED -> return
            CandleBook.Event.GAP -> exec.execute { syncHistory(); publish() }
            else -> publish()
        }
    }

    private fun publish() {
        val snap = book.snapshot()
        if (snap.size >= MIN_BARS) onUpdate(snap, book.lastIsFinal)
    }

    private fun checkStale() {
        if (!running || lastMsgAt == 0L) return
        val silent = clock() - lastMsgAt
        if (silent > staleMs && state == ConnStatus.State.AO_VIVO) status(ConnStatus.State.ATRASADO, "sem dados há ${silent / 1000}s")
        if (silent > 3 * staleMs && state == ConnStatus.State.ATRASADO) scheduleReconnect("sem dados")
    }

    companion object { const val MIN_BARS = 120 }
}
