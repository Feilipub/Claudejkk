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
        """{"e":"kline","E":${start + min * 60_000L + 1000},"s":"BTCUSDT","k":{"t":${start + min * 60_000L},"o":"$close","c":"$close","h":"${close + 1}","l":"${close - 1}","v":"1","x":$final}}"""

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
                    path.startsWith("/ws/") -> {
                        val n = wsConnections.incrementAndGet()
                        MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                webSocket.send(klineMsg(200, 100.5, false))
                                webSocket.send(klineMsg(200, 101.0, true))
                                if (dropFirst && n == 1) webSocket.close(1001, "server going away")
                                else if (!silentAfter) webSocket.send(klineMsg(201, 102.0, false))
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
