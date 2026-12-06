package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BinaryDeskTest {
    private val t0 = 1_780_272_000_000L
    private val st = BinPairStats(BinRule(BinFamily.REV, 30), BinRule(BinFamily.ANTIFLOW, 30), 0.5, 1.0, "teste", "escolha", List(6) { doubleArrayOf(100.0, 0.51, 100.0, 0.51, 3.0) }, doubleArrayOf(600.0, 0.51, 600.0, 0.51, 18.0), emptyMap(), emptyMap(), "")
    /** Price rising one tick per second until second [turn], then falling. */
    private fun price(i: Int, turn: Int = Int.MAX_VALUE) = if (i <= turn) 1.1 + i * 0.0001 else 1.1 + turn * 0.0001 - (i - turn) * 0.0001
    private fun feed(d: BinaryDesk, from: Int, to: Int, turn: Int = Int.MAX_VALUE) { for (i in from until to) d.onSecond(Sec(t0 + i * 1000L, price(i, turn), 1.0, if (i <= turn) 1.0 else 0.0)) }

    @Test fun oneSignalPerMinuteAndNoneTwice() {
        val d = BinaryDesk(st, 2); feed(d, 0, 360); var v = d.tick(t0 + 360_000 + 100)
        assertNotNull(d.fresh); assertEquals(-1, v.signal!!.dir); assertEquals(1, v.records.size); assertEquals(t0 + 360_000, v.records[0].time)
        v = d.tick(t0 + 360_000 + 400); assertNull(d.fresh); assertEquals(1, v.records.size)
        feed(d, 360, 420); v = d.tick(t0 + 420_000 + 50); assertNotNull(d.fresh); assertEquals(2, v.records.size)
    }
    @Test fun settlesThirtySecondsAfterTheEntryWithThePricesOfThoseSeconds() {
        val d = BinaryDesk(st, 2); feed(d, 0, 360); d.tick(t0 + 360_000 + 100)          // signal ABAIXO (reversal of a rise)
        feed(d, 360, 380); var v = d.tick(t0 + 380_000); assertNull(v.records[0].outcome); assertNotNull(v.active)
        feed(d, 380, 393); v = d.tick(t0 + 393_000); val r = v.records[0]
        assertEquals(BinOutcome.LOSS, r.outcome); assertEquals(price(361), r.entry, 1e-9); assertEquals(price(391), r.exit, 1e-9); assertEquals(1, v.live.losses); assertNotNull(d.settled)
    }
    @Test fun aWinIsCountedWhenThePriceTurns() {
        val d = BinaryDesk(st, 2); feed(d, 0, 400, 359); d.tick(t0 + 360_000 + 100); val v = d.tick(t0 + 400_000)
        assertEquals(BinOutcome.WIN, v.records[0].outcome); assertEquals(1, v.live.wins); assertEquals(1.0, v.live.hit)
    }
    @Test fun theUserEntryIsSettledFromTheTap() {
        val d = BinaryDesk(st, 2); feed(d, 0, 365, 359); d.tick(t0 + 360_000 + 100); assertTrue(d.userEntered(t0 + 365_000)); assertTrue(!d.userEntered(t0 + 366_000))
        feed(d, 365, 400, 359); val v = d.tick(t0 + 400_000); assertEquals(BinOutcome.WIN, v.records[0].userOutcome); assertEquals(1, v.liveUser.wins)
    }
    @Test fun startingInTheMiddleOfAMinuteWaitsForTheNextClose() {
        val d = BinaryDesk(st, 2); feed(d, 0, 380); val v = d.tick(t0 + 380_000); assertNull(d.fresh); assertEquals(0, v.records.size); assertEquals(t0 + 420_000, v.nextAt)
    }
    @Test fun withoutMeasuredRuleThereIsNoSignal() { val d = BinaryDesk(null, 2); feed(d, 0, 360); val v = d.tick(t0 + 360_100); assertNull(v.signal); assertTrue(!v.ready); assertTrue(v.note.isNotEmpty()) }
    @Test fun aSignalWithoutPriceAfterwardsIsNeverCountedAsHitOrMiss() {
        val d = BinaryDesk(st, 2); feed(d, 0, 360); d.tick(t0 + 360_100); val v = d.tick(t0 + 360_000 + 60_000)
        assertEquals(BinOutcome.UNKNOWN, v.records[0].outcome); assertEquals(0, v.live.n)
    }
    @Test fun noSignalWhileTheCurrencyMarketIsClosed() {
        val sat = 1_780_704_000_000L + 12 * 3_600_000L; val d = BinaryDesk(st, 2, fxHours = true)
        for (i in 0 until 360) d.onSecond(Sec(sat + i * 1000L, 1.1 + i * 0.0001, 1.0, 1.0)); val v = d.tick(sat + 360_100)
        assertNull(d.fresh); assertTrue(v.marketClosed); assertEquals(0, v.records.size)
    }
    @Test fun historySurvivesSaveAndRestore() {
        val d = BinaryDesk(st, 2); feed(d, 0, 400, 359); d.tick(t0 + 360_100); d.userEntered(t0 + 362_000); d.tick(t0 + 400_000)
        val e = BinaryDesk(st, 2); e.restore(d.save()); val v = e.view(t0 + 400_000)
        assertEquals(1, v.records.size); assertEquals(BinOutcome.WIN, v.records[0].outcome); assertEquals(1, v.live.wins); assertEquals(t0 + 362_000, v.records[0].userAt)
    }
}
