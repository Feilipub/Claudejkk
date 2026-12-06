package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BinaryEngineTest {
    private val end = 1_780_272_000_000L + 600_000L
    /** One bar per second for the [n] seconds before [end]; "volume" 1 when the price changed, "buy" 1 when it rose, as the lab builds them. */
    private fun secs(n: Int = 400, price: (Int) -> Double): List<Sec> { var prev = price(0)
        return List(n) { i -> val c = price(i); Sec(end - (n - i) * 1000L, c, if (c != prev) 1.0 else 0.0, if (c > prev) 1.0 else 0.0).also { prev = c } } }
    private val rev = BinRule(BinFamily.REV, 30); private val anti = BinRule(BinFamily.ANTIFLOW, 30)

    @Test fun reversalGoesAgainstTheLastMove() {
        val up = BinaryEngine.signal(secs { 1.1 + it * 0.00001 }, end, rev, anti, 0.5, 1.0)
        assertEquals(-1, up.dir); assertEquals("ABAIXO", up.command); assertTrue(up.agree); assertEquals(2, up.reasons.size)
        assertEquals(1, BinaryEngine.signal(secs { 1.1 - it * 0.00001 }, end, rev, anti, 0.5, 1.0).dir)
    }
    @Test fun continuationFollowsTheLastMove() { assertEquals(1, BinaryEngine.signal(secs { 1.1 + it * 0.00001 }, end, BinRule(BinFamily.MOM, 30), BinRule(BinFamily.FLOW, 30), 0.5, 1.0).dir) }
    @Test fun secondsAfterTheMinuteAreNeverRead() {
        val base = secs { 1.1 + it * 0.00001 }; val future = List(60) { Sec(end + it * 1000L, 0.5, 1.0, 0.0) }
        val a = BinaryEngine.signal(base, end, rev, anti, 0.5, 1.0); val b = BinaryEngine.signal(base + future, end, rev, anti, 0.5, 1.0)
        assertEquals(a.dir, b.dir); assertEquals(a.cell, b.cell); assertEquals(a.price, b.price); assertEquals(a.strength, b.strength)
    }
    @Test fun noDataMeansNoSignal() {
        val s = BinaryEngine.signal(secs(100) { 1.1 + it * 0.00001 }, end, rev, anti, 0.5, 1.0); assertEquals(0, s.dir); assertEquals(-1, s.cell); assertTrue(s.note.startsWith("dados insuficientes"))
    }
    @Test fun aFlatMarketHasNoSide() { val s = BinaryEngine.signal(secs { 1.1 }, end, rev, anti, 0.5, 1.0); assertEquals(0, s.dir); assertEquals("SEM SINAL", s.command) }
    @Test fun aFewMissingSecondsRepeatTheLastPrice() {
        val all = secs { 1.1 + it * 0.00001 }; val holes = all.filterIndexed { i, _ -> i % 20 != 7 }
        assertEquals(BinaryEngine.signal(all, end, rev, anti, 0.5, 1.0).dir, BinaryEngine.signal(holes, end, rev, anti, 0.5, 1.0).dir)
    }
    @Test fun outcomeAndBreakEven() {
        assertEquals(BinOutcome.WIN, BinaryEngine.outcome(1, 1.0, 1.1)); assertEquals(BinOutcome.LOSS, BinaryEngine.outcome(-1, 1.0, 1.1)); assertEquals(BinOutcome.TIE, BinaryEngine.outcome(1, 1.0, 1.0)); assertEquals(BinOutcome.UNKNOWN, BinaryEngine.outcome(1, 1.0, Double.NaN))
        assertEquals(0.5405, BinaryEngine.breakEven(0.85), 0.0001); assertTrue(BinaryEngine.expectancy(0.51, 0.85) < 0); assertTrue(BinaryEngine.expectancy(0.56, 0.85) > 0)
    }
    @Test fun strengthThirdsAndAgreementMakeSixCells() {
        assertEquals(0, BinaryEngine.cell(0.1, true, 0.5, 1.0)); assertEquals(1, BinaryEngine.cell(0.1, false, 0.5, 1.0)); assertEquals(2, BinaryEngine.cell(0.7, true, 0.5, 1.0)); assertEquals(5, BinaryEngine.cell(3.0, false, 0.5, 1.0))
    }
    @Test fun aPriceStillInTheWindowTakesTheSideOfALongerWindow() {
        // rose until 100 seconds before the close, then stood still: the 30-second window has nothing, the 2-minute one has a rise to go against
        val s = BinaryEngine.signal(secs { 1.1 + minOf(it, 300) * 0.00001 }, end, rev, anti, 0.5, 1.0)
        assertEquals(-1, s.dir); assertTrue(s.note.contains("janela")); assertEquals(1, s.cell)
    }
    @Test fun theCurrencyMarketIsClosedFromFridayNightToSundayNight() {
        val sat = 1_780_704_000_000L                                   // 2026-06-06 00:00 UTC, a Saturday
        assertTrue(!BinaryEngine.fxOpen(sat + 12 * 3_600_000L)); assertTrue(BinaryEngine.fxOpen(sat - 3 * 3_600_000L)); assertTrue(!BinaryEngine.fxOpen(sat - 1 * 3_600_000L))
        assertTrue(!BinaryEngine.fxOpen(sat + 45 * 3_600_000L)); assertTrue(BinaryEngine.fxOpen(sat + 46 * 3_600_000L)); assertTrue(BinaryEngine.fxOpen(sat + 72 * 3_600_000L))
    }
    @Test fun ruleCodesRoundTrip() { for (r in BinaryEngine.RULES) assertEquals(r, BinRule.of(r.code)) }
    @Test fun theLabNeverClaimsAnAssetPaysWithoutMargin() {
        // the generated verdicts must stay honest: an asset whose test hit is below break-even at 85% says so
        for ((name, st) in BinaryStats.pairs) if (st.all[3] < BinaryEngine.breakEven(0.85)) assertTrue(st.verdict.contains("NÃO paga"), name)
    }
}
