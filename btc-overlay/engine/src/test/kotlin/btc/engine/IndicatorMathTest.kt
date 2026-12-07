package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Formula checks of the 3.0 indicators against hand-computed values. */
class IndicatorMathTest {
    private val byName = Indicators.all().associateBy { it.name }
    private fun calc(name: String, cs: List<Candle>) = byName.getValue(name).calc(Series(cs))
    private fun bar(i: Int, o: Double, h: Double, l: Double, c: Double, v: Double = 10.0, trades: Double = 100.0, taker: Double = 5.0, perp: Double = Double.NaN, m: Micro? = null) =
        Candle(Fixtures.T0 + i * 60_000L, o, h, l, c, v, trades, taker, perp, m)

    @Test fun cmo_is_plus_100_when_every_close_rises_and_minus_100_when_every_close_falls() {
        val up = Fixtures.trend(30, 5.0); val down = Fixtures.trend(30, -5.0)
        assertEquals(100.0, calc("CMO(5)", up).value.last(), 1e-9); assertEquals(1, calc("CMO(5)", up).vote.last())
        assertEquals(-100.0, calc("CMO(5)", down).value.last(), 1e-9); assertEquals(-1, calc("CMO(5)", down).vote.last())
    }

    @Test fun fractal_efficiency_is_one_on_a_straight_line() {
        assertEquals(1.0, calc("Eficiência Fractal(5)", Fixtures.trend(30, 5.0)).value.last(), 1e-9)
        assertEquals(-1.0, calc("Eficiência Fractal(5)", Fixtures.trend(30, -5.0)).value.last(), 1e-9)
    }

    @Test fun candle_anatomy_ratios() {
        val cs = List(10) { bar(it, 100.0, 110.0, 90.0, 108.0) }      // body 8 of range 20, close near the high
        assertEquals(0.4, calc("Corpo/Range", cs).value.last(), 1e-9)
        assertEquals(0, calc("Corpo/Range", cs).vote.last(), "body below 60% of the range does not vote")
        // lower wick 10, upper wick 2 -> (10 - 2) / 20
        assertEquals(0.4, calc("Desequilíbrio de Pavios", cs).value.last(), 1e-9); assertEquals(1, calc("Desequilíbrio de Pavios", cs).vote.last())
        // CLV = ((108-90) - (110-108)) / 20 = 0.8
        assertEquals(0.8, calc("CLV(3)", cs).value.last(), 1e-9)
        assertEquals(10.0, calc("Pressão Consecutiva", cs).value.last(), 1e-9)
        assertEquals(0, calc("Pressão Consecutiva", cs).vote.last(), "5+ candles in a row = exhaustion risk, no vote")
        assertEquals(1, calc("Pressão Consecutiva", cs).vote[2])
    }

    @Test fun volume_and_flow_indicators() {
        val cs = List(20) { bar(it, 100.0, 102.0, 99.0, 101.0, v = 10.0, trades = 100.0, taker = 5.0) } +
            bar(20, 101.0, 106.0, 100.5, 105.5, v = 40.0, trades = 400.0, taker = 32.0)
        assertEquals(4.0, calc("Volume Relativo(5)", cs).value.last(), 1e-9); assertEquals(1, calc("Volume Relativo(5)", cs).vote.last())
        assertEquals(3.0, calc("Volume ROC(3)", cs).value.last(), 1e-9)
        assertEquals(4.0, calc("Intensidade de Negócios", cs).value.last(), 1e-9); assertEquals(1, calc("Intensidade de Negócios", cs).vote.last())
        // delta = 2*32 - 40 = 24 -> 0.6 of the volume
        assertEquals(0.6, calc("Delta de Volume", cs).value.last(), 1e-9); assertEquals(1, calc("Delta de Volume", cs).vote.last())
        assertEquals(0.0, calc("Delta de Volume", cs).value[5], 1e-9); assertEquals(0, calc("Delta de Volume", cs).vote[5])
        // sell pressure over 3 bars: sells 5+5+8 = 18, buys 5+5+32 = 42
        assertEquals(18.0 / 42.0, calc("Pressão Taker Venda", cs).value.last(), 1e-9); assertEquals(1, calc("Pressão Taker Venda", cs).vote.last())
        assertTrue(calc("Taker Buy Ratio", cs).value.last() > 0.55)
    }

    @Test fun order_book_indicators_vote_with_real_imbalance_and_are_unavailable_without_it() {
        val m = Micro(bookL1 = 0.5, bookDepth = -0.3, microDev = 0.2, ofi = -1.0, spreadBps = 0.2)
        val cs = List(15) { bar(it, 100.0, 101.0, 99.0, 100.5, m = m) }
        assertEquals(1, calc("Desequilíbrio L1", cs).vote.last()); assertEquals(-1, calc("Desequilíbrio 5 níveis", cs).vote.last())
        assertEquals(1, calc("Microprice", cs).vote.last()); assertEquals(-1, calc("OFI", cs).vote.last())
        val none = List(15) { bar(it, 100.0, 101.0, 99.0, 100.5) }
        for (n in listOf("Desequilíbrio L1", "Desequilíbrio 5 níveis", "Microprice", "OFI", "Spread Z-Score(10)")) {
            assertTrue(calc(n, none).value.last().isNaN(), n); assertEquals(0, calc(n, none).vote.last(), n)
        }
    }

    @Test fun derivatives_indicators() {
        fun m(i: Int, oi: Double, lb: Double = 0.0, ls: Double = 0.0) = Micro(openInterest = oi, liqBuy = lb, liqSell = ls, premium = 0.0001 + i * 1e-6)
        val cs = List(15) { bar(it, 100.0 + it, 101.5 + it, 99.5 + it, 101.0 + it, perp = 101.0 + it + 0.01 * it, m = m(it, 1000.0 + it)) } +
            bar(15, 115.0, 117.0, 114.5, 116.5, perp = 118.0, m = m(15, 1020.0, lb = 9.0, ls = 1.0))
        // OI grew 1014 -> 1020 while price rose
        assertEquals(100 * (1020.0 / 1014.0 - 1), calc("OI ROC(1m)", cs).value.last(), 1e-9); assertEquals(1, calc("OI ROC(1m)", cs).vote.last())
        assertEquals(0.8, calc("Fluxo de Liquidações", cs).value.last(), 1e-9); assertEquals(1, calc("Fluxo de Liquidações", cs).vote.last())
        assertEquals(1, calc("Basis Perp-Spot Z(10)", cs).vote.last(), "perp jumped above spot")
        assertEquals(0.0, calc("Fluxo de Liquidações", cs).value[5], 1e-9, "stream alive, no liquidations = neutral, still available")
        // price up while open interest falls = short covering, the indicator fades the move
        val cover = List(12) { bar(it, 100.0 + it, 101.5 + it, 99.5 + it, 101.0 + it, m = m(it, 1000.0 - it * 2)) }
        assertEquals(-1, calc("Divergência OI/Preço(5)", cover).vote.last())
        val none = List(16) { bar(it, 100.0, 101.0, 99.0, 100.5) }
        for (n in listOf("OI ROC(1m)", "Divergência OI/Preço(5)", "Basis Perp-Spot Z(10)", "Fluxo de Liquidações", "Prêmio Mark/Index Z(10)"))
            assertTrue(calc(n, none).value.last().isNaN(), n)
    }

    @Test fun mean_reversion_votes_against_the_stretch() {
        val closes = List(40) { 100.0 + (it % 2) * 0.2 } + listOf(108.0)
        val cs = Fixtures.fromCloses(closes)
        assertEquals(-1, calc("Z-Score vs EMA3", cs).vote.last()); assertEquals(-1, calc("Desvio da Mediana(5)", cs).vote.last())
        assertTrue(calc("Z-Score vs EMA3", cs).value.last() > 2.0)
    }

    @Test fun structure_indicators_detect_failed_breaks() {
        // flat range, then a bar that pierces the 10-bar high and closes back inside
        val cs = List(20) { bar(it, 100.0, 101.0, 99.0, 100.0 + (it % 2) * 0.5) } + bar(20, 100.5, 104.0, 100.0, 100.4)
        assertEquals(-1, calc("Swing Failure", cs).vote.last())
        // a close above the range followed by a close back below it
        val cs2 = List(20) { bar(it, 100.0, 101.0, 99.0, 100.0 + (it % 2) * 0.5) } + bar(20, 100.5, 103.0, 100.4, 102.5) + bar(21, 102.5, 102.6, 100.0, 100.2)
        assertEquals(-1, calc("Rompimento Falho", cs2).vote.last())
        // displacement: body of 3 after bars with range 2
        val cs3 = List(20) { bar(it, 100.0, 101.0, 99.0, 100.0 + (it % 2) * 0.5) } + bar(20, 100.5, 106.2, 100.4, 106.0, v = 30.0)
        assertEquals(1, calc("Candle de Deslocamento", cs3).vote.last()); assertEquals(1, calc("Qualidade de Rompimento", cs3).vote.last())
    }

    @Test fun volatility_indicators_have_positive_values_and_only_vote_on_their_condition() {
        val cs = Fixtures.wave(200)
        for (n in listOf("ATR(5)", "NATR(5)", "Vol. Histórica(10)", "Parkinson(10)", "Garman-Klass(10)")) {
            val c = calc(n, cs); assertTrue(c.value.last() > 0, n); assertTrue(c.vote.all { it in -1..1 }, n)
            assertTrue(c.vote.count { it == 0 } > 0, "$n must stay neutral when its condition is not met")
        }
    }
}
