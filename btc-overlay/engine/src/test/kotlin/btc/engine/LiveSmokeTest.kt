package btc.engine

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Manual check against the real exchange (skipped unless LIVE_SMOKE=1): connects the real feed,
 * waits for live klines and order-book snapshots, and runs the engine on them.
 * `LIVE_SMOKE=1 ./gradlew :engine:test --tests 'btc.engine.LiveSmokeTest' -i`
 */
class LiveSmokeTest {
    @Test fun real_feed_delivers_klines_book_and_engine_output() {
        if (System.getenv("LIVE_SMOKE") != "1") return
        val engine = LiveEngine(EngineConfig()); var last: Output? = null; var updates = 0; var ms = 0.0
        val feed = BinanceFeed("BTCUSDT", { c, closed ->
            val t = System.nanoTime(); last = engine.updateDetailed(c, closed, false, System.currentTimeMillis()).display; ms += (System.nanoTime() - t) / 1e6; updates++
        }, { println("SMOKE status ${it.state} latency=${it.latencyMs} ${it.note}") })
        feed.start()
        try {
            Thread.sleep((System.getenv("LIVE_SMOKE_SECONDS")?.toLong() ?: 25) * 1000)
            val o = last; val src = feed.sources()
            println("SMOKE updates=$updates avgEngineMs=${"%.2f".format(ms / maxOf(1, updates))} sources=$src")
            assertTrue(o != null, "no engine output from the live feed")
            val v = o!!.consensus
            println("SMOKE price=${o.price} display=${o.display} buy=${v.buy} sell=${v.sell} neutral=${v.neutral} unavailable=${v.unavailable} weighted=${"%.2f".format(o.weightedBuy)}/${"%.2f".format(o.weightedSell)} quality=${v.quality} regime=${o.regime} phase=${o.phase}")
            o.rows!!.filter { it.isNew && (it.group == Group.LIVRO || it.group == Group.FLUXO || it.group == Group.DERIVATIVOS) }
                .forEach { println("SMOKE ${it.group.label} | ${it.name} | value=${it.value} vote=${it.vote} available=${it.available}") }
            assertTrue(src.book, "order book stream did not deliver")
            assertTrue(o.rows!!.first { it.name == "Desequilíbrio L1" }.available && o.rows!!.first { it.name == "Taker Buy Ratio" }.available)
        } finally { feed.stop() }
    }
}
