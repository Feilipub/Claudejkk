package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IntelligenceTest {
    private val inds = Indicators.all()
    private fun run(candles: List<Candle>, c: EngineConfig): List<Decider.Step> {
        val f = Features(Series(candles), inds); val t = LongArray(candles.size) { candles[it].openTime }
        var st = EngineStateData(); val out = ArrayList<Decider.Step>()
        for (i in 60 until candles.size) { val s = Decider.step(st, f, i, t, c); st = s.state; out += s }
        return out
    }

    @Test fun every_indicator_has_a_group_and_groups_cover_all_seven() {
        assertEquals(36, inds.size)
        assertEquals(Group.entries.toSet(), inds.map { it.group }.toSet())
    }

    @Test fun group_weights_sum_to_one() {
        assertEquals(1.0, EngineConfig().groupWeights.values.sum(), 1e-9)
    }

    @Test fun features_never_use_future_bars() {
        val all = Fixtures.wave(700)
        val full = Features(Series(all), inds)
        for (i in listOf(150, 333, 500, 699)) {
            val cut = Features(Series(all.subList(0, i + 1)), inds)
            for (k in inds.indices) assertEquals(full.votes[k][i], cut.votes[k][i], "${inds[k].name} @ $i")
            assertEquals(full.swingHigh[i], cut.swingHigh[i], 1e-9); assertEquals(full.swingLow[i], cut.swingLow[i], 1e-9)
            assertEquals(full.rsiDiv[i], cut.rsiDiv[i]); assertEquals(full.macdDiv[i], cut.macdDiv[i])
            assertEquals(full.fakeout[i], cut.fakeout[i]); assertEquals(full.structure[i], cut.structure[i])
            assertEquals(full.atrPct[i], cut.atrPct[i], 1e-12); assertEquals(full.adx[i], cut.adx[i], 1e-9)
        }
    }

    @Test fun steady_uptrend_opens_a_buy_and_regime_is_bullish() {
        val steps = run(Fixtures.trend(300, 8.0), EngineConfig(minGrade = Grade.C))
        val last = steps.last().out
        assertEquals(1, last.positionDir)
        assertTrue(last.regime == Regime.FORTE_ALTA || last.regime == Regime.ALTA_MODERADA, "regime ${last.regime}")
        assertTrue(last.weightedBuy >= 0.8)
    }

    @Test fun exit_closes_to_flat_and_never_inverts_by_itself() {
        // exit threshold lowered so the fade triggers it before the opposite consensus forms
        val steps = run(Fixtures.upThenChoppyFade(), EngineConfig(exitEnabled = true, minGrade = Grade.C, exitRiskOn = 50, exitRiskRearm = 40))
        val exitIdx = steps.indexOfFirst { it.closed?.reason == "saída" }
        assertTrue(exitIdx >= 0, "expected an exit during the crash")
        val atExit = steps[exitIdx]
        assertEquals(0, atExit.out.positionDir, "exit must leave the position flat, not reversed")
        assertEquals(Display.SAIA, atExit.out.display)
        assertEquals(1, atExit.closed!!.dir)
    }

    @Test fun exit_respects_cooldown_before_any_new_entry() {
        val c = EngineConfig(exitEnabled = true, minGrade = Grade.C, exitCooldownBars = 3, exitRiskOn = 50, exitRiskRearm = 40)
        val steps = run(Fixtures.upThenChoppyFade(), c)
        val exitIdx = steps.indexOfFirst { it.closed?.reason == "saída" }
        for (k in exitIdx + 1..minOf(exitIdx + 2, steps.size - 1)) assertEquals(0, steps[k].out.positionDir)
    }

    @Test fun exit_disabled_keeps_v1_behaviour_of_always_holding() {
        val steps = run(Fixtures.upThenCrash(), EngineConfig(exitEnabled = false, minGrade = Grade.C))
        assertTrue(steps.none { it.closed?.reason == "saída" })
        val firstPos = steps.indexOfFirst { it.out.positionDir != 0 }
        assertTrue(steps.drop(firstPos).all { it.out.positionDir != 0 })
    }

    @Test fun exit_alert_has_hysteresis_and_does_not_repeat_every_bar() {
        val steps = run(Fixtures.upThenCrash(), EngineConfig(exitEnabled = false, minGrade = Grade.C))
        val fired = steps.count { it.out.exitFired }
        val highRisk = steps.count { it.out.risk >= 75 }
        assertTrue(fired <= maxOf(1, highRisk / 2), "fired=$fired highRisk=$highRisk")
    }

    @Test fun exit_risk_rises_when_stop_and_structure_break_against_the_position() {
        val cs = Fixtures.upThenChoppyFade(); val f = Features(Series(cs), inds); val i = cs.size - 1
        val entry = f.close[200]
        val pos = PositionInfo(1, entry, 0, 0, Grade.B, Regime.ALTA_MODERADA, cs.maxOf { it.high }, cs.minOf { it.low })
        val (risk, why) = ExitIntelligence.risk(f, i, pos, f.tally(i), 0.8, Regime.ALTA_MODERADA, 0, EngineConfig())
        assertTrue(risk >= 40, "risk=$risk $why")
        assertTrue(why.isNotEmpty())
        val fresh = Features(Series(Fixtures.trend(300, 8.0)), inds)
        val ok = PositionInfo(1, fresh.close[290], 0, 0, Grade.B, Regime.FORTE_ALTA, fresh.close[299], fresh.close[290])
        assertTrue(ExitIntelligence.risk(fresh, 299, ok, fresh.tally(299), 0.8, Regime.FORTE_ALTA, 0, EngineConfig()).first < 40)
    }

    @Test fun risk_level_bands_match_spec() {
        assertEquals("Normal", ExitIntelligence.level(39)); assertEquals("Atenção", ExitIntelligence.level(40))
        assertEquals("Risco elevado", ExitIntelligence.level(60)); assertEquals("Recomendar saída", ExitIntelligence.level(75))
    }

    @Test fun a_plus_requires_independent_groups_not_just_vote_count() {
        val c = EngineConfig()
        val f = Features(Series(Fixtures.trend(300, 8.0)), inds)
        val r = EntryConfirmation.evaluate(f, 299, 1, 1.0, 0, c)
        if (r.grade == Grade.A_PLUS) assertTrue(r.groups >= 6)
        val down = EntryConfirmation.evaluate(f, 299, -1, 1.0, 0, c)
        assertNotEquals(Grade.A_PLUS, down.grade, "selling into a clean uptrend must not be A+")
    }

    @Test fun sideways_market_raises_threshold() {
        val flat = Fixtures.trendThenRange()
        val f = Features(Series(flat), inds)
        val sc = SidewaysDetector.score(f, flat.size - 1, EngineConfig())
        assertTrue(sc >= 50, "sideways score $sc")
        val steps = run(flat, EngineConfig())
        assertTrue(steps.last().out.effectiveThreshold > EngineConfig().threshold)
        assertEquals(Regime.LATERAL, steps.last().out.regime)
    }

    @Test fun position_metrics_are_simulated_and_include_costs() {
        val p = PositionInfo(1, 100.0, 0, 0, Grade.B, Regime.LATERAL, 110.0, 95.0)
        assertEquals(10.0 - 6.4, p.pnl(110.0, 6.4), 1e-9)
        assertEquals(10.0, p.mfe(), 1e-9); assertEquals(5.0, p.mae(), 1e-9)
        val c = EngineConfig(stopAtr = 1.5, trailAtr = 2.0, trailActivateAtr = 1.0)
        assertEquals(100.0 - 1.5 * 4, p.stop(4.0, c), 1e-9)
        assertEquals(110.0 - 2 * 4, p.trail(4.0, c)!!, 1e-9)
        assertFalse(PositionInfo(1, 100.0, 0, 0, Grade.B, Regime.LATERAL, 101.0, 99.0).trail(4.0, c) != null)
    }

    @Test fun live_engine_matches_backtest_decisions_on_closed_bars() {
        val all = Fixtures.wave(900); val c = EngineConfig(minGrade = Grade.C, threshold = 0.7)
        val f = Features(Series(all), inds); val t = LongArray(all.size) { all[it].openTime }
        var st = EngineStateData(); val bt = HashMap<Long, Int>()
        for (i in 60 until all.size) { val s = Decider.step(st, f, i, t, c); st = s.state; bt[t[i]] = s.out.positionDir }
        val live = LiveEngine(c)
        val window = 400; var mismatches = 0; var checked = 0
        for (i in 700 until all.size) {
            val o = live.update(all.subList(maxOf(0, i + 1 - window), i + 1), lastClosed = true, commitTicks = false).first
            checked++; if (o.positionDir != bt[t[i]]) mismatches++
        }
        // the live window starts its warm-up later than the backtest; allow early divergence only
        assertTrue(mismatches * 10 <= checked, "mismatches=$mismatches of $checked")
    }
}

class PerformanceTest {
    @Test fun live_update_over_400_bars_is_fast() {
        val all = Fixtures.wave(1400); val live = LiveEngine(EngineConfig())
        live.update(all.subList(0, 400), true, false)               // warm-up + JIT
        repeat(200) { live.update(all.subList(400 + it - 399, 401 + it), false, false) }
        val n = 500; val t0 = System.nanoTime()
        for (k in 0 until n) { val e = 900 + k; live.update(all.subList(e - 400, e), k % 60 == 0, false) }
        val ms = (System.nanoTime() - t0) / 1e6 / n
        println("LIVE_UPDATE_MS=%.2f".format(ms))
        kotlin.test.assertTrue(ms < 50.0, "live update took $ms ms")
    }
}
