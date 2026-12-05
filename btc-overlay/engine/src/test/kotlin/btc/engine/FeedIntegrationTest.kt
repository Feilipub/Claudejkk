package btc.engine

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Runs the real BinanceFeed against a local server: history, live updates, drop + reconnect, stale. */
class FeedIntegrationTest {
    private val server = MockWebServer()
    private val wsConnections = AtomicInteger()
    private val start = Fixtures.T0

    private fun klineMsg(min: Int, close: Double, final: Boolean) =
        """{"e":"kline","E":${start + min * 60_000L + 1000},"s":"BTCUSDT","k":{"t":${start + min * 60_000L},"o":"$close","c":"$close","h":"${close + 1}","l":"${close - 1}","v":"1","n":7,"x":$final,"q":"100","V":"0.75","Q":"75","B":"0"}}"""

    private fun wrap(stream: String, data: String) = """{"stream":"$stream","data":$data}"""
    private val depthMsg = """{"lastUpdateId":1,"bids":[["100.00","3.0"],["99.00","1.0"]],"asks":[["101.00","1.0"],["102.00","1.0"]]}"""
    private val futConnections = AtomicInteger()

    private fun history(n: Int) = (0 until n).joinToString(",", "[", "]") {
        val t = start + it * 60_000L; """[$t,"100.0","101.0","99.0","100.0","1.0",${t + 59_999},"0",1,"0","0","0"]"""
    }

    private fun setup(dropFirst: Boolean, silentAfter: Boolean = false) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path.startsWith("/api/v3/time") -> MockResponse().setBody("""{"serverTime":${start + 200 * 60_000L}}""")
                    path.startsWith("/api/v3/klines") -> MockResponse().setBody(history(200))
                    path.startsWith("/fapi/v1/klines") -> MockResponse().setBody(history(200))
                    path.startsWith("/fapi/v1/openInterest") -> MockResponse().setBody("""{"openInterest":"81234.5","symbol":"BTCUSDT","time":${start + 200 * 60_000L}}""")
                    path.startsWith("/market/stream?streams=btcusdt@markPrice@1s/btcusdt@forceOrder/btcusdt@kline_1m") -> {
                        futConnections.incrementAndGet()
                        MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                val t = start + 200 * 60_000L + 500
                                webSocket.send(wrap("btcusdt@markPrice@1s", """{"e":"markPriceUpdate","E":$t,"s":"BTCUSDT","p":"100.6","i":"100.5","P":"100.5","r":"0.0001","T":0}"""))
                                webSocket.send(wrap("btcusdt@forceOrder", """{"e":"forceOrder","E":$t,"o":{"s":"BTCUSDT","S":"BUY","o":"LIMIT","f":"IOC","q":"0.4","p":"100","ap":"100","X":"FILLED","l":"0.4","z":"0.4","T":$t}}"""))
                                webSocket.send(wrap("btcusdt@kline_1m", klineMsg(200, 100.9, false)))
                            }
                        })
                    }
                    path.startsWith("/stream?streams=btcusdt@kline_1m/btcusdt@depth5") -> {
                        val n = wsConnections.incrementAndGet()
                        MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                webSocket.send(wrap("btcusdt@depth5", depthMsg))
                                webSocket.send(wrap("btcusdt@kline_1m", klineMsg(200, 100.5, false)))
                                webSocket.send(wrap("btcusdt@kline_1m", klineMsg(200, 101.0, true)))
                                if (dropFirst && n == 1) webSocket.close(1001, "server going away")
                                else if (!silentAfter) webSocket.send(wrap("btcusdt@kline_1m", klineMsg(201, 102.0, false)))
                            }
                        })
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @AfterTest fun tearDown() = server.shutdown()

    @Test fun loads_history_streams_and_reconnects_after_drop() {
        setup(dropFirst = true)
        val base = server.url("/").toString().trimEnd('/')
        val updates = CopyOnWriteArrayList<Pair<Int, Boolean>>()
        val statuses = CopyOnWriteArrayList<ConnStatus>()
        val gotAfterReconnect = CountDownLatch(1)
        val feed = BinanceFeed("BTCUSDT", { c, closed -> updates += c.size to closed; if (wsConnections.get() >= 2 && c.size >= 202) gotAfterReconnect.countDown() },
            { statuses += it }, restHosts = listOf(base), wsHosts = listOf(base.replace("http", "ws")), backoff = Backoff(50, 200))
        feed.start()
        try {
            assertTrue(gotAfterReconnect.await(10, TimeUnit.SECONDS), "no update after reconnect; updates=$updates statuses=$statuses")
            assertTrue(wsConnections.get() >= 2)
            assertTrue(statuses.any { it.state == ConnStatus.State.RECONECTANDO })
            assertTrue(statuses.any { it.state == ConnStatus.State.AO_VIVO })
            assertTrue(updates.any { it.second }, "a final candle was published as closed")
            val book = feed.book.snapshot()
            assertTrue(book.zipWithNext().all { it.second.openTime - it.first.openTime == 60_000L }, "candles contiguous, no duplicates")
            assertTrue(statuses.mapNotNull { it.latencyMs }.isNotEmpty(), "latency measured")
        } finally { feed.stop() }
    }

    @Test fun book_and_futures_sources_reach_the_candles_and_missing_futures_stay_unavailable() {
        setup(dropFirst = false)
        val base = server.url("/").toString().trimEnd('/'); val wsBase = base.replace("http", "ws")
        val got = CountDownLatch(1); val seen = CopyOnWriteArrayList<List<Candle>>()
        val feed = BinanceFeed("BTCUSDT", { c, _ ->
            seen += c; val m = c.firstOrNull { it.openTime == start + 200 * 60_000L }?.micro
            if (m != null && !m.bookL1.isNaN() && !m.premium.isNaN() && !m.openInterest.isNaN() && m.liqBuy > 0) got.countDown()
        }, { }, restHosts = listOf(base), wsHosts = listOf(wsBase), futRestHosts = listOf(base), futWsHosts = listOf("$wsBase/market"), oiPollMs = 100, staleMs = 60_000)
        feed.start()
        try {
            // spot keeps sending so the feed republishes after the futures data arrived
            assertTrue(waitFor(8_000) { feed.micro.micro(start + 200 * 60_000L)?.let { !it.premium.isNaN() && !it.openInterest.isNaN() && !it.bookL1.isNaN() && it.liqBuy == 0.4 } == true },
                "aggregates not built: ${feed.micro.micro(start + 200 * 60_000L)}")
            val m = feed.micro.micro(start + 200 * 60_000L)!!
            assertTrue(kotlin.math.abs(m.bookL1 - 0.5) < 1e-9); assertTrue(kotlin.math.abs(m.openInterest - 81234.5) < 1e-9)
            assertTrue(kotlin.math.abs(feed.micro.perp(start + 200 * 60_000L) - 100.9) < 1e-9, "perpetual close from the futures kline")
            assertTrue(kotlin.math.abs(feed.micro.perp(start + 10 * 60_000L) - 100.0) < 1e-9, "perpetual history from REST")
            val c = seen.last().first { it.openTime == start + 200 * 60_000L }
            assertTrue(c.trades == 7.0 && c.takerBuy == 0.75, "trade count and taker volume come with the kline")
            assertTrue(feed.sources().book && feed.sources().futures && feed.sources().openInterest)
            assertTrue(futConnections.get() >= 1)
        } finally { feed.stop() }
        // futures hosts disabled: derivatives stay NaN, spot and book still work
        val feed2 = BinanceFeed("BTCUSDT", { _, _ -> }, { }, restHosts = listOf(base), wsHosts = listOf(wsBase), futRestHosts = emptyList(), futWsHosts = emptyList())
        feed2.start()
        try {
            assertTrue(waitFor(8_000) { feed2.micro.micro(start + 200 * 60_000L)?.bookL1?.isNaN() == false })
            val m = feed2.micro.micro(start + 200 * 60_000L)!!
            assertTrue(m.openInterest.isNaN() && m.liqBuy.isNaN() && m.premium.isNaN())
            assertTrue(!feed2.sources().futures && !feed2.sources().openInterest)
        } finally { feed2.stop() }
    }

    private fun waitFor(ms: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(25) }
        return cond()
    }

    @Test fun silent_socket_is_flagged_as_stale() {
        setup(dropFirst = false, silentAfter = true)
        val base = server.url("/").toString().trimEnd('/')
        val stale = CountDownLatch(1)
        val feed = BinanceFeed("BTCUSDT", { _, _ -> }, { if (it.state == ConnStatus.State.ATRASADO) stale.countDown() },
            restHosts = listOf(base), wsHosts = listOf(base.replace("http", "ws")), staleMs = 1_000)
        feed.start()
        try {
            assertTrue(stale.await(6, TimeUnit.SECONDS), "stale state not reported")
            assertTrue(feed.isStale())
        } finally { feed.stop() }
    }
}
