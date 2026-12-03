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
}
