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

/** Which real-time sources are delivering right now (drives the "indisponível" marks on the panel). */
data class SourceStatus(val book: Boolean, val futures: Boolean, val openInterest: Boolean)

/**
 * Binance 1-minute feed: REST history + server-clock sync, then one combined WebSocket with the
 * spot kline (price, volume, trades, taker flow) and the 5-level order book. A second, optional
 * connection reads the USDT-M futures market (mark/index price, liquidations, perpetual kline)
 * and polls open interest. Exponential-backoff reconnects across mirror hosts, stale-data
 * watchdog, latency from the exchange event time, REST resync when a minute is missing.
 * If the futures or book source is down, its indicators become unavailable; nothing is estimated.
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
    /** Futures REST / WebSocket hosts; empty lists disable the futures sources. */
    private val futRestHosts: List<String> = listOf("https://fapi.binance.com"),
    private val futWsHosts: List<String> = listOf("wss://fstream.binance.com/market"),
    private val oiPollMs: Long = 10_000,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS).build()
    // REST calls have their own time limits: a hung response must not block the watchdog, the reconnect or the flush
    private val rest = client.newBuilder().readTimeout(5, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()
    private val exec: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private val flushPending = java.util.concurrent.atomic.AtomicBoolean(false)
    val book = CandleBook()
    val micro = MicroAggregator()
    @Volatile private var futWs: WebSocket? = null
    private val futBackoff = Backoff(2_000, 60_000)
    private var futGeneration = 0
    @Volatile private var ws: WebSocket? = null
    @Volatile private var running = false
    @Volatile private var lastMsgAt = 0L
    @Volatile private var clockOffset = 0L
    @Volatile private var latency: Long? = null
    /** Exchange event time of the latest kline, converted to this device's clock (0 = none yet), and when it arrived. */
    @Volatile var lastEventAt = 0L; private set
    val lastReceivedAt get() = lastMsgAt
    /** This device's clock corrected to the exchange's (the offset is measured at every REST sync). */
    fun now(): Long = clock() + clockOffset
    /** Exchange event -> app delay of the latest kline in ms (-1 = unknown). */
    val feedLatency get() = latency ?: -1L
    /** Trades received on the live stream since the start (0 = the trade stream is not delivering). */
    @Volatile var tradeEvents = 0L; private set
    @Volatile private var lastTradePublish = 0L
    @Volatile private var state = ConnStatus.State.CONECTANDO
    @Volatile var reconnects = 0; private set
    private var wsIndex = 0
    private var watchdog: ScheduledFuture<*>? = null
    private var generation = 0

    fun start() {
        running = true
        exec.execute { try { syncHistory() } catch (_: Exception) { }; connect() }          // a bad REST answer must not stop the feed from ever connecting
        watchdog = exec.scheduleWithFixedDelay(::checkStale, 1, 1, TimeUnit.SECONDS)
        if (futWsHosts.isNotEmpty()) exec.execute { syncPerpHistory(); connectFutures() }
        if (futRestHosts.isNotEmpty()) exec.scheduleWithFixedDelay(::pollOpenInterest, 0, oiPollMs, TimeUnit.MILLISECONDS)
    }

    /** Sources that delivered within the last few seconds. */
    fun sources(): SourceStatus {
        val now = clock()
        return SourceStatus(now - micro.lastDepthAt < staleMs, now - micro.lastFuturesAt < staleMs, now - micro.lastOiAt < 3 * oiPollMs)
    }

    fun stop() {
        running = false; ws?.cancel(); futWs?.cancel(); watchdog?.cancel(false)
        exec.shutdownNow(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }

    /** True if no message arrived within [staleMs]: decisions must not be made on this data. */
    fun isStale(): Boolean = lastMsgAt == 0L || clock() - lastMsgAt > staleMs

    private fun status(s: ConnStatus.State, note: String = "") { state = s; onStatus(ConnStatus(s, latency, reconnects, note)) }

    private fun get(path: String, hosts: List<String> = restHosts): String? {
        for (host in hosts) {
            try {
                rest.newCall(Request.Builder().url(host + path).build()).execute().use { r ->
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

    @Synchronized private fun connect() {
        if (!running) return
        val gen = ++generation; ws?.cancel()          // never leave an earlier socket streaming behind the new one
        status(if (reconnects == 0) ConnStatus.State.CONECTANDO else ConnStatus.State.RECONECTANDO)
        val sym = symbol.lowercase(); micro.resetBook()
        val url = "${wsHosts[wsIndex % wsHosts.size]}/stream?streams=$sym@kline_1m/$sym@depth5/$sym@aggTrade"
        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { if (gen == generation) handle(text) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { if (gen == generation) scheduleReconnect("falha: ${t.javaClass.simpleName}") }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { if (gen == generation) scheduleReconnect("fechada ($code)") }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
        })
    }

    @Synchronized private fun scheduleReconnect(why: String) {
        if (!running) return
        generation++                      // invalidate callbacks of the dead socket
        ws?.cancel(); reconnects++; wsIndex++
        val delay = backoff.next()
        status(ConnStatus.State.RECONECTANDO, "$why · nova tentativa em ${delay / 1000}s")
        try { exec.schedule({ if (book.size == 0) syncHistory(); connect() }, delay, TimeUnit.MILLISECONDS) } catch (_: Exception) { }
    }

    // ---- futures: mark/index, liquidations, perpetual kline, open interest ----
    private fun syncPerpHistory() {
        val json = get("/fapi/v1/klines?symbol=$symbol&interval=1m&limit=400", futRestHosts) ?: return
        BinanceParse.klines(json).forEach { micro.onPerpClose(it.first.openTime, it.first.close) }
    }

    private fun pollOpenInterest() {
        if (!running) return
        try { val oi = get("/fapi/v1/openInterest?symbol=$symbol", futRestHosts)?.let { BinanceParse.openInterest(it) } ?: return
            micro.onOpenInterest(clock() + clockOffset, oi.first, clock()) } catch (_: Exception) { }          // an exception would cancel this periodic poll for good
    }

    private fun connectFutures() {
        if (!running) return
        val gen = ++futGeneration; val sym = symbol.lowercase()
        val url = "${futWsHosts[gen % futWsHosts.size]}/stream?streams=$sym@markPrice@1s/$sym@forceOrder/$sym@kline_1m"
        fun retry() {
            if (!running || gen != futGeneration) return
            futGeneration++; futWs?.cancel()
            try { exec.schedule({ syncPerpHistory(); connectFutures() }, futBackoff.next(), TimeUnit.MILLISECONDS) } catch (_: Exception) { }
        }
        futWs = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { if (gen == futGeneration) handleFutures(text) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry()
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry()
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
        })
    }

    private fun handleFutures(text: String) {
        val stream = BinanceParse.stream(text); val now = clock()
        when {
            stream.contains("@markPrice") -> BinanceParse.markPrice(text)?.let { futBackoff.reset(); micro.onMark(it.eventTime, it.mark, it.index, now) }
            stream.contains("@forceOrder") -> BinanceParse.forceOrder(text)?.let { micro.onLiquidation(it.eventTime, it.buy, it.qty) }
            stream.contains("@kline") -> BinanceParse.kline(text)?.let { micro.onPerpClose(it.candle.openTime, it.candle.close) }
        }
    }

    private fun handle(text: String) {
        if (BinanceParse.stream(text).contains("@depth")) {
            BinanceParse.depth(text)?.let { micro.onDepth(clock() + clockOffset, it.bidP, it.bidQ, it.askP, it.askQ, clock()) }
            return
        }
        if (BinanceParse.stream(text).contains("@aggTrade")) {
            // 5.4: every trade moves the forming candle at once instead of waiting for the next kline push (about 2 s)
            val t = BinanceParse.trade(text) ?: return
            val now = clock(); lastMsgAt = now; tradeEvents++
            if (t.eventTime > 0) { latency = (now + clockOffset - t.eventTime).coerceAtLeast(0); lastEventAt = t.eventTime - clockOffset }
            if (book.onTrade(t.tradeTime, t.price)) {
                if (now - lastTradePublish >= TRADE_PUBLISH_MS) { lastTradePublish = now; publish() }
                // a price change inside the throttle window is analysed when the window ends, instead of waiting for the next trade or kline
                else if (flushPending.compareAndSet(false, true)) try { exec.schedule({ flushPending.set(false); if (running) { lastTradePublish = clock(); publish() } }, (TRADE_PUBLISH_MS - (now - lastTradePublish)).coerceAtLeast(1), TimeUnit.MILLISECONDS) } catch (_: Exception) { flushPending.set(false) }
            }
            return
        }
        val k = BinanceParse.kline(text) ?: return
        lastMsgAt = clock(); backoff.reset()
        if (k.eventTime > 0) { latency = (clock() + clockOffset - k.eventTime).coerceAtLeast(0); lastEventAt = k.eventTime - clockOffset }
        if (state != ConnStatus.State.AO_VIVO) status(ConnStatus.State.AO_VIVO)
        when (book.onKline(k.candle, k.final)) {
            CandleBook.Event.IGNORED -> return
            CandleBook.Event.GAP -> exec.execute { syncHistory(); publish() }
            else -> publish()
        }
    }

    @Synchronized private fun publish() {          // the socket thread and the trailing flush both publish: one at a time, in order
        val (snap, fin) = book.snapshotFinal()
        if (snap.size >= MIN_BARS) onUpdate(micro.attach(snap), fin)
    }

    private fun checkStale() {
        if (!running || lastMsgAt == 0L) return
        val silent = clock() - lastMsgAt
        if (silent > staleMs && state == ConnStatus.State.AO_VIVO) status(ConnStatus.State.ATRASADO, "sem dados há ${silent / 1000}s")
        if (silent > 3 * staleMs && state == ConnStatus.State.ATRASADO) scheduleReconnect("sem dados")
    }

    companion object { const val MIN_BARS = 120
        /** At most one analysis per this interval is triggered by trades; kline events always publish. */
        const val TRADE_PUBLISH_MS = 150L }
}
