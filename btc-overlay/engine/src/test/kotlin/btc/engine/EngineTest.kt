package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EngineTest {
    private fun bars(closes: List<Double>) = closes.mapIndexed { i, c ->
        Candle(i * 60_000L, if (i == 0) c else closes[i - 1], maxOf(c, if (i == 0) c else closes[i - 1]) + 1, minOf(c, if (i == 0) c else closes[i - 1]) - 1, c, 10.0)
    }

    @Test fun smma_matches_mt5_recursion() {
        val out = Ta.smma(doubleArrayOf(10.0, 13.0, 16.0), 3)
        assertEquals(11.0, out[1], 1e-9)            // 10 + (13-10)/3
        assertEquals(12.666666666, out[2], 1e-6)    // 11 + (16-11)/3
    }

    @Test fun steady_uptrend_reaches_buy_consensus() {
        val c = Consensus(0.80)
        val candles = bars(List(300) { 50_000.0 + it * 5 })
        val t = c.tally(c.lastVotes(candles))
        assertTrue(t.buyPct >= 0.80, "buy share was ${t.buyPct}")
        assertEquals(Signal.COMPRA, c.update(t))
    }

    @Test fun steady_downtrend_reaches_sell_consensus() {
        val c = Consensus(0.80)
        val t = c.tally(c.lastVotes(bars(List(300) { 60_000.0 - it * 5 })))
        assertEquals(Signal.VENDA, c.update(t))
    }

    @Test fun position_is_held_until_opposite_consensus() {
        val c = Consensus(0.80)
        c.update(Tally(buy = 9, sell = 1, total = 10))
        assertEquals(Signal.COMPRA, c.update(Tally(buy = 3, sell = 7, total = 10)))   // 70% sell: hold
        assertEquals(Signal.VENDA, c.update(Tally(buy = 2, sell = 8, total = 10)))    // 80% sell: flip
    }

    @Test fun every_indicator_returns_full_length_series() {
        val s = Series(bars(List(200) { 50_000.0 + (it % 17) * 3.0 }))
        for (ind in Indicators.all()) assertEquals(200, ind.votes(s).size, ind.name)
    }
}
