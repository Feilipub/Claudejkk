package btc.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Oráculo 4.0 layer: reversal stages, targets, time, scenarios and scores never change a decision unless a lab-approved knob is on. */
class OracleIntelTest {
    private val cfg = EngineConfig(); private val t0 = 1_800_000_000_000L; private val legacy = OracleSignal.LEGACY
    private val inds = Indicators.all()
    private fun ev(vararg keys: String) = keys.map { RevEvidence(it, it, "fato", it == "structure" || it == "level") }
    private fun cons(score: Double) = OracleConsensus(score, if (score >= Oracle.DIR) 1 else if (score <= -Oracle.DIR) -1 else 0, 80, emptyMap(), emptyList(), 30, 0)
    private fun bar(k: Int, price: Double, c: OracleConsensus, stage: Int = 0, rdir: Int = 0, hi: Double = price, lo: Double = price) =
        OracleTick(t0 + k * 60_000L, t0 / 60_000 + k, price, hi, lo, true, 50.0, c, 0, revStage = stage, revDir = rdir)
    private fun proj(d: Int, px: Double) = Projection(d, px, px + d * 60.0, px + d * 20.0, px + d * 90.0, px - d * 50.0, 0.1, 2, 5, 0.5, Level.MODERADO, 1000, false, "teste")
    private fun desk(sg: OracleSignal) = OracleDesk(Instrument.BTCUSDT, OracleLevel.AGRESSIVO, { 0L }, signal = sg) { cfg }
    private fun OracleDesk.at(k: Int, price: Double, score: Double, stage: Int = 0, rdir: Int = 0) = step(bar(k, price, cons(score), stage, rdir)) { dd, _ -> proj(dd, price) }

    @Test fun stagesNeedMoreThanOneEvidenceAndConfirmationNeedsAStructuralOne() {
        assertEquals(ReversalStage.NONE, ReversalIntel.stage(emptyList())); assertEquals(ReversalStage.NONE, ReversalIntel.stage(ev("momentum")), "one oscillation is not a reversal")
        assertEquals(ReversalStage.WATCH, ReversalIntel.stage(ev("momentum", "decel"))); assertEquals(ReversalStage.DEVELOPING, ReversalIntel.stage(ev("momentum", "decel", "div")))
        assertEquals(ReversalStage.DEVELOPING, ReversalIntel.stage(ev("momentum", "decel", "div", "volume", "exhaust")), "five signs without a broken structure or lost level stay in development")
        assertEquals(ReversalStage.CONFIRMED, ReversalIntel.stage(ev("momentum", "decel", "div", "structure")))
    }

    @Test fun aFlatMarketHasNoLegAndNoReading() {
        val f = Features(Series(Fixtures.fromCloses(List(200) { Fixtures.BASE + (it % 4 - 2) * 0.5 })), inds)
        assertEquals(0, ReversalIntel.leg(f, 199).first); assertNull(ReversalIntel.read(f, 199, "BTCUSDT"))
    }

    @Test fun aRunThatTurnsIsQuestionedOnTheSideOfTheRun() {
        val cs = Fixtures.upThenCrash(); val f = Features(Series(cs), inds); var seen = 0
        for (i in 240 until 262) { val r = ReversalIntel.read(f, i, "BTCUSDT") ?: continue; seen++
            assertTrue(r.legAtr >= ReversalIntel.LEG_ATR && r.retrace in 0.0..0.618 && r.dir == -r.trend && r.score in 0..100)
            assertEquals(r.evidence.size, r.evidence.map { it.key }.distinct().size, "each group counts once") }
        assertTrue(seen > 0, "the run up is a leg")
    }

    @Test fun theReadingOfAClosedCandleNeverChangesWithLaterCandles() {
        val all = Fixtures.withFlow(Fixtures.wave(320)); val full = Features(Series(all), inds)
        for (i in 200 until 300 step 7) { val cut = Features(Series(all.subList(0, i + 1)), inds)
            val a = ReversalIntel.read(full, i, "BTCUSDT"); val b = ReversalIntel.read(cut, i, "BTCUSDT")
            assertEquals(a?.stage, b?.stage, "candle $i"); assertEquals(a?.trend, b?.trend); assertEquals(a?.evidence?.map { it.key }, b?.evidence?.map { it.key }) }
    }

    @Test fun targetsKeepTheOraculosOwnTargetAndComeInOrder() {
        val f = Features(Series(Fixtures.trend(300, 15.0)), inds); val i = 299; val entry = f.close[i]
        val cell = OracleIntelStats.cells.keys.first(); val row = ScalpStats.oracle.getValue("BTCUSDT").getValue(cell)
        for (dir in listOf(1, -1)) { val tg = OracleIntel.targets("BTCUSDT", f, i, dir, entry, 50.0, 60.0, cell, row, 6.4, true)
            assertTrue(tg.size in 2..3); assertEquals("ALVO 2", tg[1].name); assertEquals(entry + dir * 60.0, tg[1].price, 1e-9, "target 2 is the Oráculo's target, untouched")
            assertEquals(OracleIntel.T1_SHARE * 60.0, tg[0].dist, 1e-9); assertEquals(Oracle.rr(60.0, 50.0), tg[1].rr, 1e-12)
            for (k in 1 until tg.size) { assertTrue(tg[k].dist > tg[k - 1].dist); assertTrue(tg[k].reach <= tg[k - 1].reach + 1e-9, "a farther target is not reached more often") }
            for (t in tg) { assertTrue(t.reach in 0.0..1.0 && t.basis.isNotEmpty()); assertEquals(100 * t.dist / entry, t.distPct, 1e-12); assertEquals(t.dist > 6.4, t.paysCost)
                t.time?.let { assertTrue(it.fast <= it.likely && it.likely <= it.slow && it.samples >= OracleIntel.MIN_SAMPLES) } }
            assertTrue(tg[1].time!!.within.zipWithNext().all { (a, b) -> b.second >= a.second }, "the share that got there only grows with time") }
        val range = OracleIntel.targets("BTCUSDT", f, i, 1, entry, 50.0, 60.0, cell, row, 6.4, false); assertEquals(2, range.size, "no extended target outside a trend")
        assertTrue(OracleIntel.targets("BTCUSDT", f, i, 0, entry, 50.0, 60.0, cell, row, 6.4, true).isEmpty())
    }

    @Test fun goldAndUnknownConditionsGetLevelsButNoInventedNumbers() {
        val f = Features(Series(Fixtures.trend(300, 15.0)), inds); val i = 299; val cell = OracleIntelStats.cells.keys.first()
        val tg = OracleIntel.targets("XAUUSD", f, i, 1, 4000.0, 2.0, 3.0, cell, null, 0.2, true)
        assertEquals(2, tg.size); assertTrue(tg.all { it.reach.isNaN() && it.time == null }, "not measured for gold: no share and no time")
        var why = ""; assertTrue(OracleIntel.scenarios("XAUUSD", 1, 4000.0, 2.0, tg, 3998.0, cell) { why = it }.isEmpty()); assertTrue("XAUUSD" in why)
        why = ""; assertTrue(OracleIntel.scenarios("BTCUSDT", 0, 100_000.0, 50.0, emptyList(), 0.0, cell) { why = it }.isEmpty()); assertTrue("não há previsão confiável" in why)
        why = ""; assertTrue(OracleIntel.scenarios("BTCUSDT", 1, 100_000.0, 50.0, tg, 99_950.0, -999) { why = it }.isEmpty()); assertTrue(why.isNotEmpty(), "an unseen condition has no forecast")
        assertNull(OracleIntel.remaining("XAUUSD", 3, 0.5).first)
    }

    @Test fun theThreeScenariosAreTheMeasuredOutcomesAndAddUpToOne() {
        val f = Features(Series(Fixtures.trend(300, 15.0)), inds); val i = 299; val cell = OracleIntelStats.cells.keys.first(); val row = ScalpStats.oracle.getValue("BTCUSDT").getValue(cell)
        val tg = OracleIntel.targets("BTCUSDT", f, i, 1, 100_000.0, 50.0, 60.0, cell, row, 6.4, true)
        val sc = OracleIntel.scenarios("BTCUSDT", 1, 100_000.0, 50.0, tg, 99_950.0, cell) { }
        assertEquals(listOf("CENÁRIO PRINCIPAL", "CENÁRIO ALTERNATIVO", "CENÁRIO DE REVERSÃO"), sc.map { it.name }); assertEquals(listOf(1, 0, -1), sc.map { it.dir })
        assertEquals(1.0, sc.sumOf { it.share }, 2e-3); assertEquals(99_950.0, sc[0].invalidation, 0.0); assertTrue(sc.all { it.low <= it.high && it.horizon.isNotEmpty() && it.condition.isNotEmpty() })
    }

    @Test fun remainingTimeShrinksTheChanceWhenTheOperationFallsBehind() {
        val ahead = OracleIntel.remaining("BTCUSDT", 3, 0.8); val behind = OracleIntel.remaining("BTCUSDT", 3, -0.2)
        assertNotNull(ahead.first); assertNotNull(behind.first); assertTrue(ahead.second > behind.second)
        assertEquals(OracleIntel.progressKey(40, 0.5), OracleIntel.progressKey(9, 0.5), "old operations share the last row")
    }

    @Test fun scoresAreBoundedAuditedAndSilentWithoutASide() {
        val f = Features(Series(Fixtures.withFlow(Fixtures.wave(320))), inds); val i = 319; val cell = OracleIntelStats.cells.keys.first(); val row = ScalpStats.oracle.getValue("BTCUSDT").getValue(cell)
        val tg = OracleIntel.targets("BTCUSDT", f, i, 1, f.close[i], 50.0, 60.0, cell, row, 6.4, true); val audit = ArrayList<String>()
        val s = OracleIntel.scores(f, i, cons(0.5), 1, ReversalIntel.read(f, i, "BTCUSDT"), tg, 50.0, 6.4, 4000, audit)
        for (x in listOf(s.opportunity, s.direction, s.reversal, s.continuation, s.exhaustion, s.entry, s.reliability, s.targets)) assertTrue(x in 0..100)
        assertEquals(8, audit.size, "one audit line per score"); assertTrue(audit.all { "=" in it })
        val none = OracleIntel.scores(f, i, cons(0.0), 0, null, emptyList(), 50.0, 6.4, 0, ArrayList()); assertEquals(0, none.opportunity); assertEquals(0, none.continuation); assertEquals(0, none.reliability)
    }

    @Test fun theLabAdoptedNothingSoTheDecisionEngineIsTheOneFromBefore() {
        assertTrue(OracleIntelStats.generated); assertEquals(0, legacy.revExit); assertEquals(0, legacy.revBlock)
        if (OracleIntelStats.adopted.isEmpty()) { assertEquals(0, OracleSignal().revExit); assertEquals(0, OracleSignal().revBlock) }
        // with the knobs off, a confirmed reversal against the operation changes nothing in the desk
        val a = desk(legacy); val b = desk(legacy)
        val path = listOf(100_000.0 to 0.4, 100_010.0 to 0.4, 100_020.0 to 0.4, 100_015.0 to 0.4, 100_065.0 to 0.4)
        path.forEachIndexed { k, (p, sc) -> a.at(k + 1, p, sc); b.at(k + 1, p, sc, stage = 3, rdir = -1) }
        assertEquals(a.op?.entry, b.op?.entry); assertEquals(a.drainTrades().map { it.net to it.why }, b.drainTrades().map { it.net to it.why })
    }

    @Test fun theReversalKnobsDoWhatTheirNamesSayWhenTurnedOn() {
        val exit = desk(legacy.copy(revExit = 3)); exit.at(1, 100_000.0, 0.4); assertNotNull(exit.op)
        exit.at(2, 100_010.0, 0.4, stage = 2, rdir = -1); assertNotNull(exit.op, "a developing reversal is below the knob")
        exit.at(3, 100_010.0, 0.4, stage = 3, rdir = 1); assertNotNull(exit.op, "a reversal in favour of the operation is not a reason to leave")
        exit.at(4, 100_010.0, 0.4, stage = 3, rdir = -1); assertNull(exit.op); assertEquals("REVERSAO", exit.drainTrades().single().why)
        val block = desk(legacy.copy(revBlock = 2)); block.at(1, 100_000.0, 0.4, stage = 2, rdir = -1); assertNull(block.op, "no buy into a leg whose reversal is developing")
        block.at(2, 100_000.0, 0.4, stage = 1, rdir = -1); assertNotNull(block.op)
    }

    @Test fun theLiveViewCarriesTheLayerAndTheTimeNeverClosesAnOperation() {
        val cs = Fixtures.withFlow(Fixtures.trend(320, 15.0)); val u = ScalpDesk(Instrument.BTCUSDT, cfg, ScalpProfiles.config(ScalpProfile.AGRESSIVO, ScalpProfiles.defaults(ScalpProfile.AGRESSIVO))).update(cs, true)
        val d = OracleDesk(Instrument.BTCUSDT, OracleLevel.ULTRA) { cfg }; val t = u.signal.time
        val (v, _) = d.update(u.signal, u.panel, u.features, OracleInput(true, t + 60_000, feedLatencyMs = 200)); val x = assertNotNull(v.intel)
        assertTrue(x.audit.size >= 8 && x.facts.isNotEmpty()); assertTrue(x.scenarios.isNotEmpty() || x.noForecast.isNotEmpty(), "either a forecast or the reason there is none")
        if (v.op != null) { assertEquals(SignalStage.CONFIRMED, x.signal); assertEquals(abs(v.op!!.target - v.op!!.entry), x.targets[1].dist, 1e-6) }
        val gold = OracleDesk(Instrument.XAUUSD, OracleLevel.ULTRA) { cfg }.update(u.signal.copy(symbol = "XAUUSD"), u.panel, u.features, OracleInput(true, t + 60_000)).first.intel!!
        assertTrue(gold.scenarios.isEmpty() && gold.targets.all { it.reach.isNaN() } && gold.reversal?.measured == null)
        // an operation far older than any estimate stays open while neither stop, target nor the engine's own exits fire
        val slow = desk(legacy); slow.at(1, 100_000.0, 0.4); val o = assertNotNull(slow.op); for (k in 2..5) slow.at(k, 100_001.0, 0.4); assertEquals(o.entry, slow.op?.entry)
    }
}
