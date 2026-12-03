package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DataLayerTest {
    private fun c(min: Int, close: Double) = Candle(Fixtures.T0 + min * 60_000L, close, close + 1, close - 1, close, 1.0)

    @Test fun ticks_update_the_forming_candle_instead_of_adding_bars() {
        val b = CandleBook()
        assertEquals(CandleBook.Event.FORMING, b.onKline(c(0, 100.0), false))
        assertEquals(CandleBook.Event.FORMING, b.onKline(c(0, 101.0), false))
        assertEquals(CandleBook.Event.FORMING, b.onKline(c(0, 102.0), false))
        assertEquals(1, b.size); assertEquals(102.0, b.snapshot().last().close)
    }

    @Test fun closed_candle_is_preserved_and_late_updates_ignored() {
        val b = CandleBook()
        b.onKline(c(0, 100.0), false)
        assertEquals(CandleBook.Event.CLOSED, b.onKline(c(0, 105.0), true))
        assertEquals(CandleBook.Event.IGNORED, b.onKline(c(0, 999.0), false))
        assertEquals(105.0, b.snapshot().last().close); assertTrue(b.lastIsFinal)
    }

    @Test fun next_minute_without_final_flag_closes_previous() {
        val b = CandleBook()
        b.onKline(c(0, 100.0), false)
        assertEquals(CandleBook.Event.NEW_BAR, b.onKline(c(1, 101.0), false))
        assertEquals(1, b.unconfirmedCloses); assertEquals(2, b.size); assertFalse(b.lastIsFinal)
    }

    @Test fun out_of_order_event_is_ignored() {
        val b = CandleBook(); b.onKline(c(5, 100.0), false)
        assertEquals(CandleBook.Event.IGNORED, b.onKline(c(4, 1.0), true))
        assertEquals(1, b.size)
    }

    @Test fun missing_minute_is_reported_as_gap() {
        val b = CandleBook(); b.onKline(c(0, 100.0), true)
        assertEquals(CandleBook.Event.GAP, b.onKline(c(3, 101.0), false))
    }

    @Test fun bootstrap_keeps_newer_forming_candle() {
        val b = CandleBook(); b.onKline(c(10, 110.0), false)
        b.bootstrap((0..9).map { c(it, 100.0 + it) }, lastHistoryIsFinal = true)
        assertEquals(11, b.size); assertEquals(110.0, b.snapshot().last().close); assertFalse(b.lastIsFinal)
    }

    @Test fun book_is_capped() {
        val b = CandleBook(max = 50); for (m in 0 until 120) b.onKline(c(m, 100.0), true)
        assertEquals(50, b.size)
    }

    @Test fun backoff_is_exponential_capped_and_resettable() {
        val bo = Backoff(1000, 30_000)
        assertEquals(listOf(1000L, 2000, 4000, 8000, 16000, 30000, 30000), List(7) { bo.next() })
        bo.reset(); assertEquals(1000L, bo.next())
    }

    @Test fun trades_move_the_forming_candle_between_klines_without_touching_volume() {
        val msg = """{"stream":"btcusdt@aggTrade","data":{"e":"aggTrade","E":1796297586015,"s":"BTCUSDT","a":1,"p":"52950.10000000","q":"0.01000000","f":1,"l":1,"T":1796297586001,"m":false,"M":true}}"""
        val t = assertNotNull(BinanceParse.trade(msg)); assertEquals(52950.10, t.price, 1e-9); assertEquals(1796297586001, t.tradeTime); assertEquals(1796297586015, t.eventTime)
        assertNull(BinanceParse.trade("""{"e":"kline","E":1}"""))
        val book = CandleBook(); val open = 1796297580000
        book.onKline(Candle(open, 52900.0, 52920.0, 52890.0, 52910.0, 5.0), false)
        assertTrue(book.onTrade(t.tradeTime, t.price)); val c = book.snapshot().last()
        assertEquals(52950.10, c.close, 1e-9); assertEquals(52950.10, c.high, 1e-9); assertEquals(52890.0, c.low, 1e-9); assertEquals(5.0, c.volume, 1e-9)
        assertTrue(!book.onTrade(t.tradeTime, t.price), "same price = no change"); assertTrue(!book.onTrade(open + 60_000, 53000.0), "a trade of the next minute waits for its kline")
        book.onKline(Candle(open, 52900.0, 52955.0, 52890.0, 52940.0, 6.0), true); assertEquals(52940.0, book.snapshot().last().close, 1e-9, "the kline always wins")
        assertTrue(!book.onTrade(open + 30_000, 52000.0), "a closed candle is never changed by a trade")
    }

    @Test fun parses_kline_stream_message() {
        val msg = """{"e":"kline","E":1780000012345,"s":"BTCUSDT","k":{"t":1779999960000,"T":1780000019999,"s":"BTCUSDT","i":"1m","f":1,"L":2,"o":"53606.03","c":"53539.67","h":"53665.60","l":"53529.87","v":"12.5","n":3,"x":false,"q":"1","V":"1","Q":"1","B":"0"}}"""
        val k = assertNotNull(BinanceParse.kline(msg))
        assertEquals(1780000012345, k.eventTime); assertEquals(1779999960000, k.candle.openTime)
        assertEquals(53606.03, k.candle.open); assertEquals(53665.60, k.candle.high); assertEquals(53529.87, k.candle.low)
        assertEquals(53539.67, k.candle.close); assertEquals(12.5, k.candle.volume); assertFalse(k.final)
        assertNull(BinanceParse.kline("""{"result":null,"id":1}"""))
    }

    @Test fun parses_rest_klines_and_server_time() {
        val json = """[[1779999900000,"1.0","2.0","0.5","1.5","10.0",1779999959999,"0",1,"0","0","0"],[1779999960000,"1.5","2.5","1.0","2.0","11.0",1780000019999,"0",1,"0","0","0"]]"""
        val rows = BinanceParse.klines(json)
        assertEquals(2, rows.size); assertEquals(2.0, rows[1].first.close); assertEquals(1780000019999, rows[1].second)
        assertEquals(123L, BinanceParse.serverTime("""{"serverTime":123}"""))
    }

    // ---- 3.0: real payload formats (spot samples captured from data-stream.binance.vision; futures from the API docs) ----

    @Test fun kline_carries_trades_and_taker_buy_volume() {
        val msg = """{"stream":"btcusdt@kline_1m","data":{"e":"kline","E":1796297586015,"s":"BTCUSDT","k":{"t":1796297580000,"T":1796297639999,"s":"BTCUSDT","i":"1m","f":6950436724,"L":6950438296,"o":"52895.96000000","c":"52912.47000000","h":"52926.09000000","l":"52895.96000000","v":"5.67410000","n":1573,"x":false,"q":"300206.25627870","V":"4.91351000","Q":"259956.75950850","B":"0"}}}"""
        assertEquals("btcusdt@kline_1m", BinanceParse.stream(msg))
        val k = assertNotNull(BinanceParse.kline(msg)).candle
        assertEquals(1573.0, k.trades); assertEquals(4.91351, k.takerBuy, 1e-9); assertEquals(5.6741, k.volume, 1e-9); assertEquals(52912.47, k.close, 1e-9)
        val rest = """[[1796297520000,"52795.11000000","52866.73000000","52795.10000000","52864.94000000","41.23743000",1796297579999,"2178496.67621230",9998,"31.35521000","1656380.91324510","0"]]"""
        val r = BinanceParse.klines(rest).single().first
        assertEquals(9998.0, r.trades); assertEquals(31.35521, r.takerBuy, 1e-9); assertEquals(41.23743, r.volume, 1e-9)
    }

    @Test fun parses_depth5_snapshot() {
        val msg = """{"stream":"btcusdt@depth5","data":{"lastUpdateId":104214512337,"bids":[["52906.51000000","8.00826000"],["52906.50000000","0.00843000"],["52905.72000000","3.40318000"],["52905.65000000","0.01686000"],["52905.49000000","0.00030000"]],"asks":[["52906.52000000","0.12585000"],["52906.81000000","0.00020000"],["52908.60000000","0.00011000"],["52908.80000000","0.00019000"],["52909.20000000","0.00011000"]]}}"""
        assertEquals("btcusdt@depth5", BinanceParse.stream(msg))
        val d = assertNotNull(BinanceParse.depth(msg))
        assertEquals(5, d.bidP.size); assertEquals(5, d.askQ.size)
        assertEquals(52906.51, d.bidP[0], 1e-9); assertEquals(8.00826, d.bidQ[0], 1e-9); assertEquals(52906.52, d.askP[0], 1e-9); assertEquals(0.00011, d.askQ[4], 1e-9)
        assertNull(BinanceParse.depth("""{"result":null,"id":1}"""))
    }

    @Test fun parses_futures_mark_price_liquidation_and_open_interest() {
        val mark = """{"stream":"btcusdt@markPrice@1s","data":{"e":"markPriceUpdate","E":1562305380000,"s":"BTCUSDT","p":"11794.15000000","i":"11784.62659091","P":"11784.25641265","r":"0.00038167","T":1562306400000}}"""
        val m = assertNotNull(BinanceParse.markPrice(mark))
        assertEquals(1562305380000, m.eventTime); assertEquals(11794.15, m.mark, 1e-9); assertEquals(11784.62659091, m.index, 1e-9)
        val liq = """{"stream":"btcusdt@forceOrder","data":{"e":"forceOrder","E":1568014460893,"o":{"s":"BTCUSDT","S":"SELL","o":"LIMIT","f":"IOC","q":"0.014","p":"9910","ap":"9910","X":"FILLED","l":"0.014","z":"0.014","T":1568014460893}}}"""
        val l = assertNotNull(BinanceParse.forceOrder(liq))
        assertEquals(false, l.buy); assertEquals(0.014, l.qty, 1e-12); assertEquals(1568014460893, l.eventTime)
        val oi = assertNotNull(BinanceParse.openInterest("""{"openInterest":"10659.509","symbol":"BTCUSDT","time":1589437530011}"""))
        assertEquals(10659.509, oi.first, 1e-9); assertEquals(1589437530011, oi.second)
        assertNull(BinanceParse.markPrice(liq)); assertNull(BinanceParse.forceOrder(mark)); assertNull(BinanceParse.openInterest("""{"code":-1121,"msg":"Invalid symbol."}"""))
    }

    @Test fun aggregator_builds_minute_values_from_real_messages_and_leaves_missing_sources_nan() {
        val a = MicroAggregator(); val t = Fixtures.T0
        assertNull(a.micro(t))
        // bid 100 x 3, ask 101 x 1 -> L1 = 0.5; depth (3+1)-(1+1) / 6
        a.onDepth(t + 100, doubleArrayOf(100.0, 99.0), doubleArrayOf(3.0, 1.0), doubleArrayOf(101.0, 102.0), doubleArrayOf(1.0, 1.0))
        var m = assertNotNull(a.micro(t))
        assertEquals(0.5, m.bookL1, 1e-9); assertEquals(2.0 / 6.0, m.bookDepth, 1e-9)
        assertEquals(0.25, m.microDev, 1e-9)                      // microprice 100.75, mid 100.5, spread 1
        assertEquals(1.0 / 100.5 * 1e4, m.spreadBps, 1e-6)
        assertTrue(m.ofi.isNaN(), "one snapshot has no flow yet")
        assertTrue(m.openInterest.isNaN() && m.liqBuy.isNaN() && m.premium.isNaN(), "futures not delivered = unavailable")
        // bid size grows 3 -> 5 at the same price: +2 of buy flow; then the ask grows 1 -> 2: -1. Net/total = (2 - 1) / 3
        a.onDepth(t + 200, doubleArrayOf(100.0, 99.0), doubleArrayOf(5.0, 1.0), doubleArrayOf(101.0, 102.0), doubleArrayOf(1.0, 1.0))
        assertEquals(1.0, assertNotNull(a.micro(t)).ofi, 1e-9)
        a.onDepth(t + 300, doubleArrayOf(100.0, 99.0), doubleArrayOf(5.0, 1.0), doubleArrayOf(101.0, 102.0), doubleArrayOf(2.0, 1.0))
        m = assertNotNull(a.micro(t)); assertEquals(1.0 / 3.0, m.ofi, 1e-9)
        a.onMark(t + 1_000, 100.6, 100.5); a.onLiquidation(t + 2_000, buy = true, qty = 0.4); a.onLiquidation(t + 3_000, buy = false, qty = 0.1)
        a.onOpenInterest(t + 4_000, 81_234.5); a.onPerpClose(t, 100.7)
        m = assertNotNull(a.micro(t))
        assertEquals(0.4, m.liqBuy, 1e-12); assertEquals(0.1, m.liqSell, 1e-12); assertEquals(81_234.5, m.openInterest, 1e-9)
        assertEquals(0.1 / 100.5, m.premium, 1e-9); assertEquals(100.7, a.perp(t), 1e-9)
        // next minute: the stream is alive (mark arrived) and nothing was liquidated -> 0, not NaN
        a.onMark(t + 61_000, 100.5, 100.5)
        assertEquals(0.0, assertNotNull(a.micro(t + 60_000)).liqBuy, 1e-12)
        val c = Candle(t, 100.0, 101.0, 99.0, 100.5, 1.0)
        val out = a.attach(listOf(c, c.copy(openTime = t + 600_000)))
        assertNotNull(out[0].micro); assertEquals(100.7, out[0].perpClose, 1e-9); assertNull(out[1].micro)
        a.onDepth(t + 400, doubleArrayOf(101.0), doubleArrayOf(1.0), doubleArrayOf(100.0), doubleArrayOf(1.0))   // crossed book is ignored
        assertEquals((0.5 + 4.0 / 6.0 + 3.0 / 7.0) / 3, assertNotNull(a.micro(t)).bookL1, 1e-9)
    }
}
