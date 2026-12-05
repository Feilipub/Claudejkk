package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The display arithmetic of an Oráculo operation and the configurable signal knobs; synthetic ticks, one rule at a time. */
class OracleSignalTest {
    private val cfg = EngineConfig(); private val t0 = 1_800_000_000_000L; private val legacy = OracleSignal.LEGACY
    private fun cons(score: Double) = OracleConsensus(score, if (score >= Oracle.DIR) 1 else if (score <= -Oracle.DIR) -1 else 0, 80, emptyMap(), emptyList(), 30, 0)
    /** A closed M1 candle [k] minutes after the start, ATR 50. */
    private fun bar(k: Int, price: Double, c: OracleConsensus, hi: Double = price, lo: Double = price) = OracleTick(t0 + k * 60_000L, t0 / 60_000 + k, price, hi, lo, true, 50.0, c, 0)
    private fun proj(d: Int, px: Double) = Projection(d, px, px + d * 60.0, px + d * 20.0, px + d * 90.0, px - d * 50.0, 0.1, 2, 5, 0.5, Level.MODERADO, 1000, false, "teste")
    private fun desk(sg: OracleSignal = legacy, inst: Instrument = Instrument.BTCUSDT) = OracleDesk(inst, OracleLevel.AGRESSIVO, { 0L }, signal = sg) { cfg }
    private fun OracleDesk.at(k: Int, price: Double, score: Double, hi: Double = price, lo: Double = price) = step(bar(k, price, cons(score), hi, lo)) { dd, _ -> proj(dd, price) }

    @Test fun rewardToRiskAndBreakEvenAreplainArithmetic() {
        assertEquals(1.2, Oracle.rr(60.0, 50.0), 1e-12); assertTrue(Oracle.rr(60.0, 0.0).isNaN())
        // a win pays 60 - 6.4, a loss takes 50 + 6.4: p * 53.6 = (1 - p) * 56.4
        val p = Oracle.breakEven(60.0, 50.0, 6.4); assertEquals(56.4 / 110.0, p, 1e-12); assertEquals(0.0, p * (60.0 - 6.4) - (1 - p) * (50.0 + 6.4), 1e-9)
        assertEquals(0.5, Oracle.breakEven(40.0, 40.0, 0.0), 1e-12, "without cost and with equal distances, half is enough")
        assertTrue(Oracle.breakEven(60.0, 50.0, 12.0) > p, "a higher cost asks for more hits")
        assertTrue(Oracle.breakEven(5.0, 50.0, 6.4) > 1.0, "a target inside the cost can never break even")
        assertTrue(Oracle.breakEven(0.0, 50.0, 6.4).isNaN() && Oracle.breakEven(60.0, 0.0, 6.4).isNaN())
    }

    @Test fun theOperationCarriesItsOwnArithmeticAndTheCostInUse() {
        val d = desk(); assertEquals(Instrument.BTCUSDT.defaultCost, d.cost, 0.0, "the cost defaults to the instrument's")
        d.at(1, 100_000.0, 0.4); val o = assertNotNull(d.op)
        assertEquals(1.2, o.rr, 1e-9); assertEquals(6.4, o.cost, 0.0); assertEquals(56.4 / 110.0, o.breakEven, 1e-9); assertTrue(!o.targetBelowCost)
        assertEquals(MeasuredHit.of("BTCUSDT", OracleLevel.AGRESSIVO), o.measuredHit)
        assertTrue(o.copy(target = o.entry + 6.0).targetBelowCost && o.copy(target = o.entry + 6.0).breakEven > 1.0)
        val p = proj(-1, 100_000.0); assertEquals(1.2, p.rr, 1e-9); assertEquals(56.4 / 110.0, p.breakEven(6.4), 1e-9); assertTrue(p.targetBelowCost(60.0) && !p.targetBelowCost(6.4))
    }

    @Test fun aSetCostChangesTheGatesTheResultAndTheFieldsAndNothingElse() {
        val a = desk(); val b = desk(); b.cost = 10.0
        a.at(1, 100_000.0, 0.4); b.at(1, 100_000.0, 0.4)
        assertEquals(a.op!!.target, b.op!!.target, 0.0); assertEquals(a.op!!.stop, b.op!!.stop, 0.0); assertEquals(10.0, b.op!!.cost, 0.0); assertTrue(b.op!!.breakEven > a.op!!.breakEven)
        a.at(2, 100_070.0, 0.4, hi = 100_070.0); b.at(2, 100_070.0, 0.4, hi = 100_070.0)
        assertEquals(60.0 - 6.4, a.drainTrades().single().net, 1e-9); assertEquals(60.0 - 10.0, b.drainTrades().single().net, 1e-9)
        val c = desk(); c.cost = 25.0; val m = c.at(1, 100_000.0, 0.4).single()
        assertNull(c.op); assertTrue("não paga o custo" in m.text, "a 60 target is below three times a cost of 25")
    }

    @Test fun theMeasuredCountIsLabelledAndExistsOnlyWhereTheLabMeasured() {
        assertNull(MeasuredHit.of("XAUUSD", OracleLevel.AGRESSIVO), "gold has no history: not measured")
        d@ for (lv in OracleLevel.entries) { val h = MeasuredHit.of("BTCUSDT", lv) ?: continue@d
            assertTrue(h.n > 0 && h.share in 0.0..1.0 && h.target + h.stop <= 1.0 + 1e-9 && h.breakEven > 0); assertTrue("candle fechado" in h.label)
            assertEquals(h.target / (h.target + h.stop), h.share, 2e-3) }
        val gold = desk(inst = Instrument.XAUUSD); gold.cost = 0.2; gold.step(bar(1, 4000.0, cons(0.4))) { _, _ -> null }
        gold.op?.let { assertNull(it.measuredHit) }
    }

    @Test fun defaultsComeFromTheGeneratedFileAndLegacyIsFixed() {
        val s = OracleSignal()
        assertEquals(OracleSignal(OracleSignalStats.stopAtr, OracleSignalStats.targetAtr, OracleSignalStats.minAtrCost, OracleSignalStats.flipExit, OracleSignalStats.flipWait, OracleSignalStats.scoreCap, OracleSignalStats.timeByProjection), s)
        assertEquals(OracleSignal(1.0, 0.0, 0.0, true, 0, 9.0, false), legacy)
        if (OracleSignalStats.adopted.isEmpty()) assertEquals(legacy, s, "nothing passed the adoption rule: no default may differ from the previous behaviour")
    }

    @Test fun targetAndStopAreConfigurable() {
        val d = desk(legacy.copy(stopAtr = 1.5, targetAtr = 2.0)); val m = d.at(1, 100_000.0, 0.4).single(); val o = assertNotNull(d.op)
        assertEquals(99_925.0, o.stop, 1e-9); assertEquals(100_100.0, o.target, 1e-9); assertTrue(!o.projected && "Alvo fixo" in m.text); assertEquals(100.0 / 75.0, o.rr, 1e-9)
        val l = desk(); l.at(1, 100_000.0, 0.4); assertEquals(99_950.0, l.op!!.stop, 1e-9); assertEquals(100_060.0, l.op!!.target, 1e-9); assertTrue(l.op!!.projected)
    }

    @Test fun volatilityFloorAndConsensusCapOnlyBlockWhenSet() {
        val low = desk(legacy.copy(minAtrCost = 8.0)); val m = low.at(1, 100_000.0, 0.4).single()
        assertNull(low.op); assertEquals(OracleCommand.ATENCAO, m.command); assertTrue("volatilidade baixa" in m.text, "an ATR of 50 is below 8 x 6.4")
        assertNotNull(desk(legacy.copy(minAtrCost = 7.0)).also { it.at(1, 100_000.0, 0.4) }.op)
        val cap = desk(legacy.copy(scoreCap = 0.5)); assertTrue("consenso esticado" in cap.at(1, 100_000.0, 0.6).single().text); assertNull(cap.op)
        assertNotNull(desk(legacy.copy(scoreCap = 0.5)).also { it.at(1, 100_000.0, 0.45) }.op); assertNotNull(desk().also { it.at(1, 100_000.0, 0.95) }.op)
    }

    @Test fun aFlipCanCloseWithoutOpeningTheOtherSideOrNotCloseAtAll() {
        val l = desk(); l.at(1, 100_000.0, 0.4); assertEquals(listOf(OracleCommand.SAIA, OracleCommand.VENDA), l.at(2, 100_010.0, -0.4).map { it.command }, "legacy: closes and reverses on the same reading")
        val w = desk(legacy.copy(flipWait = 1)); w.at(1, 100_000.0, 0.4)
        assertEquals(listOf(OracleCommand.SAIA), w.at(2, 100_010.0, -0.4).map { it.command }); assertNull(w.op); assertEquals("REVERSAO", w.drainTrades().single().why)
        assertEquals(OracleCommand.VENDA, w.at(3, 100_010.0, -0.4).single().command, "one candle later the reading is still fresh")
        val w2 = desk(legacy.copy(flipWait = 2)); w2.at(1, 100_000.0, 0.4); w2.at(2, 100_010.0, -0.4)
        for (k in 3..6) assertNull(w2.also { it.at(k, 100_010.0, -0.4) }.op, "after two candles the reading is no longer fresh: only a new one enters")
        val keep = desk(legacy.copy(flipExit = false)); keep.at(1, 100_000.0, 0.4); keep.at(2, 100_010.0, -0.4)
        assertEquals(1, keep.op!!.dir, "no flip exit: the operation waits for target, stop or time"); assertTrue(keep.drainTrades().isEmpty())
    }

    @Test fun timeExitCanFollowTheProjection() {
        fun barsToTimeExit(sg: OracleSignal): Int { val d = desk(sg); d.at(1, 100_000.0, 0.4)
            for (k in 1..20) { d.at(1 + k, 100_005.0, 0.3); val t = d.drainTrades().singleOrNull(); if (t != null) { assertEquals("TEMPO", t.why); return k } }
            return -1 }
        assertEquals(Oracle.HORIZON, barsToTimeExit(legacy)); assertEquals(6, barsToTimeExit(legacy.copy(timeByProjection = true)), "the projection's upper estimate is 5 candles")
    }
}
