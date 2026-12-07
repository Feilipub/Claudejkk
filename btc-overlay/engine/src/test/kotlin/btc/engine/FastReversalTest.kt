package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FastReversalTest {
    private val t0 = 1_780_272_000_000L
    private val model = RevModel(RevRule(120, 10, 5.0, false), "", "", 100, 6.0, mapOf(60 to doubleArrayOf(0.59, 7.0)), doubleArrayOf(3.0, 30.0), "")
    /** Small alternating noise, a steady rise from second 200 to 320, then a fall of [drop] per second. */
    private fun price(i: Int, drop: Double) = 60_000.0 + (if (i % 2 == 0) 0.5 else -0.5) + (if (i > 200) (minOf(i, 320) - 200) * 1.0 else 0.0) - (if (i > 320) (i - 320) * drop else 0.0)
    private fun run(drop: Double, to: Int = 340, w: ReversalWatch = ReversalWatch(model)): List<RevAlert> { val out = ArrayList<RevAlert>(); for (i in 0 until to) w.onSecond(Sec(t0 + i * 1000L, price(i, drop), 1.0, 0.5))?.let { out += it }; return out }

    @Test fun aSharpGiveBackAfterARunAlertsOnceOnTheReversalSide() { val a = run(12.0); assertEquals(1, a.size); assertEquals(-1, a[0].dir); assertTrue(a[0].move > 15); assertTrue(a[0].run > 50); assertTrue(a[0].time <= t0 + 335_000) }
    @Test fun aSlowDriftBackDoesNotAlert() { assertTrue(run(0.3).isEmpty()) }
    @Test fun aSharpMoveWithoutAPreviousRunIsNotAReversal() { val w = ReversalWatch(model); var n = 0
        for (i in 0 until 400) if (w.onSecond(Sec(t0 + i * 1000L, 60_000.0 + (if (i % 2 == 0) 0.5 else -0.5) - (if (i > 380) (i - 380) * 12.0 else 0.0), 1.0, 0.5)) != null) n++; assertEquals(0, n) }
    @Test fun theSameSideIsNotRepeatedInsideTheCooldown() { assertEquals(1, run(12.0, 360).size) }
    @Test fun withoutAMeasuredRuleThereIsNoAlert() { assertTrue(run(12.0, 340, ReversalWatch(null)).isEmpty()) }
    @Test fun tooFewSecondsNeverAlert() { val w = ReversalWatch(model); for (i in 250 until 340) assertNull(w.onSecond(Sec(t0 + i * 1000L, price(i, 12.0), 1.0, 0.5))) }
    @Test fun theFlowFilterAsksForAggressionOnTheReversalSide() { val c = DoubleArray(340) { price(it, 12.0) }; val cv = DoubleArray(340) { it + 1.0 }; val buys = DoubleArray(340) { (it + 1) * 0.9 }; val sells = DoubleArray(340) { (it + 1) * 0.1 }
        val r = RevRule(120, 10, 5.0, true); assertEquals(0, FastReversal.check(c, cv, buys, 333, r)); assertEquals(-1, FastReversal.check(c, cv, sells, 333, r)) }
    @Test fun theGeneratedRuleIsOneOfTheGridAndItsVerdictDoesNotPromise() { val m = FastReversalStats.model ?: return; assertNotNull(RevRule.of(m.rule.code)); assertTrue(m.n > 0)
        val a = m.after.getValue(60); if (a[1] <= 0) assertTrue(m.verdict.contains("NÃO continuou")) ; assertTrue(m.verdict.contains("antes do fechamento")) }
}
