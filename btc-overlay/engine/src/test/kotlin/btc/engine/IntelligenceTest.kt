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

    @Test fun there_are_86_unique_indicators_36_original_plus_50_new_in_ten_groups() {
        assertEquals(86, inds.size)
        assertEquals(86, inds.map { it.name }.toSet().size, "names must be unique")
        assertEquals(36, inds.count { !it.isNew }); assertEquals(50, inds.count { it.isNew })
        assertEquals(Group.entries.toSet(), inds.map { it.group }.toSet())
        assertEquals(10, Group.entries.size)
        for (g in Group.entries) assertEquals(5, inds.count { it.isNew && it.group == g }, "new indicators in ${g.label}")
        assertEquals(inds.take(36).map { it.name }, Indicators.original().map { it.name })
    }

    @Test fun group_weights_cover_every_group_and_effective_weights_sum_to_one() {
        val w = EngineConfig().groupWeights
        assertEquals(Group.entries.toSet(), w.keys)
        assertTrue(w.values.all { it >= 0.0 } && w.values.sum() > 0.5)
        // whatever the configured weights, the effective indicator weights always sum to one
        val cs = Fixtures.withFlow(Fixtures.wave(300)); val f = Features(Series(cs), inds)
        assertEquals(1.0, ConsensusEngine.view(f, cs.size - 1, EngineConfig(), Regime.LATERAL).weights.sum(), 1e-9)
    }

    @Test fun features_never_use_future_bars() {
        val all = Fixtures.withFlow(Fixtures.wave(700))
        val full = Features(Series(all), inds)
        for (i in listOf(150, 333, 500, 699)) {
            val cut = Features(Series(all.subList(0, i + 1)), inds)
            for (k in inds.indices) {
                assertEquals(full.votes[k][i], cut.votes[k][i], "${inds[k].name} @ $i")
                assertEquals(full.avail[k][i], cut.avail[k][i], "${inds[k].name} availability @ $i")
            }
            assertEquals(full.swingHigh[i], cut.swingHigh[i], 1e-9); assertEquals(full.swingLow[i], cut.swingLow[i], 1e-9)
            assertEquals(full.rsiDiv[i], cut.rsiDiv[i]); assertEquals(full.macdDiv[i], cut.macdDiv[i])
            assertEquals(full.fakeout[i], cut.fakeout[i]); assertEquals(full.structure[i], cut.structure[i])
            assertEquals(full.atrPct[i], cut.atrPct[i], 1e-12); assertEquals(full.adx[i], cut.adx[i], 1e-9)
        }
    }

    @Test fun indicators_without_real_data_are_unavailable_and_never_vote() {
        val plain = Fixtures.wave(400)                       // OHLCV only: no flow, book or futures data
        val f = Features(Series(plain), inds); val i = plain.size - 1
        val v = ConsensusEngine.view(f, i, EngineConfig(), Regime.LATERAL)
        // 2 volume-delta + 5 order book + 5 trade flow + 5 derivatives
        assertEquals(17, v.unavailable); assertEquals(69, v.available); assertEquals(86, v.total)
        for (k in inds.indices) if (!f.avail[k][i]) assertEquals(0, f.votes[k][i].toInt(), inds[k].name)
        assertFalse(v.has(Group.LIVRO)); assertFalse(v.has(Group.DERIVATIVOS)); assertFalse(v.has(Group.FLUXO))
        assertTrue(v.groupMean(Group.LIVRO).isNaN())
        assertEquals(1.0, v.weights.sum(), 1e-9, "weights renormalised over the groups that have data")
        assertTrue(v.weightedBuy in 0.0..1.0 && v.weightedSell in 0.0..1.0)
        // with every source present nothing is unavailable
        val full = Features(Series(Fixtures.withFlow(plain)), inds)
        assertEquals(0, ConsensusEngine.view(full, i, EngineConfig(), Regime.LATERAL).unavailable)
        // flow present but the futures / book streams down
        val noMicro = Features(Series(Fixtures.withFlow(plain, micro = false)), inds)
        assertEquals(9, ConsensusEngine.view(noMicro, i, EngineConfig(), Regime.LATERAL).unavailable)
    }

    @Test fun live_only_indicators_can_be_shown_without_counting() {
        assertEquals(9, inds.count { it.liveOnly })
        val cs = Fixtures.withFlow(Fixtures.wave(400)); val i = cs.size - 1
        val f = Features(Series(cs), inds, useLiveOnly = false)
        for (k in inds.indices) if (inds[k].liveOnly) { assertTrue(f.hasData[k][i]); assertFalse(f.avail[k][i]) }
        assertEquals(9, ConsensusEngine.view(f, i, EngineConfig(), Regime.LATERAL).unavailable)
        val ex = Features(Series(cs), inds, excluded = setOf("RSI(7)"))
        assertFalse(ex.avail[ex.idx("RSI(7)")][i])
    }

    @Test fun correlated_indicators_share_one_vote() {
        val cs = Fixtures.withFlow(Fixtures.trend(300, 8.0)); val f = Features(Series(cs), inds); val i = cs.size - 1
        val v = ConsensusEngine.view(f, i, EngineConfig(), Regime.LATERAL)
        val cluster = Clusters.groups.first()
        val inCluster = cluster.map { v.weights[f.idx(it)] }
        val single = inds.indices.first { inds[it].group == inds[f.idx(cluster[0])].group && Clusters.groups.none { g -> inds[it].name in g } }
        assertEquals(v.weights[single], inCluster.sum(), 1e-9, "a cluster weighs the same as one independent indicator of its group")
        assertTrue(Clusters.groups.flatten().all { f.idx(it) >= 0 }, "every clustered name exists")
        assertEquals(Clusters.groups.flatten().size, Clusters.groups.flatten().toSet().size)
    }

    @Test fun quality_is_bounded_and_falls_when_sources_are_missing() {
        val plain = Fixtures.trend(300, 8.0); val i = plain.size - 1; val c = EngineConfig()
        val full = ConsensusEngine.view(Features(Series(Fixtures.withFlow(plain)), inds), i, c, Regime.ALTA_MODERADA)
        val part = ConsensusEngine.view(Features(Series(plain), inds), i, c, Regime.ALTA_MODERADA)
        assertTrue(full.quality in 0..100 && part.quality in 0..100)
        assertTrue(full.quality > part.quality, "full=${full.quality} partial=${part.quality}")
        assertTrue(full.stability in 0.0..1.0)
        assertEquals(1, full.dominant)
    }

    @Test fun steady_uptrend_opens_a_buy_and_regime_is_bullish() {
        val steps = run(Fixtures.trend(300, 8.0), EngineConfig(minGrade = Grade.C))
        val last = steps.last().out
        assertEquals(1, last.positionDir)
        assertTrue(last.regime == Regime.FORTE_ALTA || last.regime == Regime.ALTA_MODERADA, "regime ${last.regime}")
        assertTrue(last.weightedBuy >= EngineConfig().threshold, "weighted ${last.weightedBuy}")
        assertTrue(last.consensus.agreeBuy >= 0.9)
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
        val (risk, why) = ExitIntelligence.risk(f, i, pos, ConsensusEngine.view(f, i, EngineConfig(), Regime.ALTA_MODERADA), 0.6, Regime.ALTA_MODERADA, 0, 100, EngineConfig())
        assertTrue(risk >= 40, "risk=$risk $why")
        assertTrue(why.isNotEmpty())
        val fresh = Features(Series(Fixtures.trend(300, 8.0)), inds)
        val ok = PositionInfo(1, fresh.close[290], 0, 0, Grade.B, Regime.FORTE_ALTA, fresh.close[299], fresh.close[290])
        assertTrue(ExitIntelligence.risk(fresh, 299, ok, ConsensusEngine.view(fresh, 299, EngineConfig(), Regime.FORTE_ALTA), 0.6, Regime.FORTE_ALTA, 0, 1, EngineConfig()).first < 40)
    }

    @Test fun risk_level_bands_match_spec() {
        assertEquals("Normal", ExitIntelligence.level(39)); assertEquals("Atenção", ExitIntelligence.level(40))
        assertEquals("Risco elevado", ExitIntelligence.level(60)); assertEquals("Recomendar saída", ExitIntelligence.level(75))
    }

    @Test fun entry_engine_runs_ten_checks_and_skips_those_without_data() {
        val c = EngineConfig(); val plain = Fixtures.trend(300, 8.0)
        val f = Features(Series(plain), inds)
        val v = ConsensusEngine.view(f, 299, c, Regime.ALTA_MODERADA)
        val r = EntryConfirmation.evaluate(f, 299, 1, v, 0, Regime.ALTA_MODERADA, c)
        assertEquals(10, r.checks.size)
        assertEquals(listOf("Direção", "Momentum", "Volume", "Fluxo de ordens", "Estrutura", "Volatilidade", "Liquidez", "Candle", "Falso rompimento", "Condições de entrada"), r.checks.map { it.name })
        assertEquals(null, r.checks.first { it.name == "Liquidez" }.ok, "no order book data = not assessed, never assumed")
        assertEquals(null, r.checks.first { it.name == "Fluxo de ordens" }.ok)
        assertEquals(r.assessed, r.checks.count { it.ok != null })
        val down = EntryConfirmation.evaluate(f, 299, -1, v, 0, Regime.ALTA_MODERADA, c)
        assertNotEquals(Grade.A_PLUS, down.grade, "selling into a clean uptrend must not be A+")
        assertTrue(down.passed < r.passed)
        // with real flow and book present every check is assessed
        val ff = Features(Series(Fixtures.withFlow(plain)), inds)
        val rf = EntryConfirmation.evaluate(ff, 299, 1, ConsensusEngine.view(ff, 299, c, Regime.ALTA_MODERADA), 0, Regime.ALTA_MODERADA, c)
        assertEquals(10, rf.assessed)
    }

    @Test fun late_and_exhausted_entries_fail_the_entry_conditions_check() {
        // 6 huge candles in a row after a quiet trend: stretched, late and exhausted
        val closes = List(200) { Fixtures.BASE + it * 2.0 } + List(6) { Fixtures.BASE + 400 + (it + 1) * 150.0 }
        val cs = Fixtures.fromCloses(closes); val f = Features(Series(cs), inds); val i = cs.size - 1; val c = EngineConfig()
        val r = EntryConfirmation.evaluate(f, i, 1, ConsensusEngine.view(f, i, c, Regime.ALTA_MODERADA), 0, Regime.ALTA_MODERADA, c)
        assertEquals(false, r.checks.last().ok); assertTrue(r.late)
        assertNotEquals(Grade.A_PLUS, r.grade)
    }

    @Test fun attention_is_the_first_exit_level_and_never_closes_the_position() {
        val steps = run(Fixtures.upThenChoppyFade(), EngineConfig(exitEnabled = true, minGrade = Grade.C, attentionRiskOn = 25, exitRiskOn = 95, exitRiskRearm = 40))
        val att = steps.filter { it.out.attention }
        assertTrue(att.isNotEmpty(), "expected ATENÇÃO during the fade; max risk=${steps.maxOf { it.out.risk }}")
        assertTrue(att.all { it.out.positionDir != 0 && it.closed?.reason != "saída" && it.out.risk in 25..94 })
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
        val all = Fixtures.withFlow(Fixtures.wave(900)); val c = EngineConfig(minGrade = Grade.C, threshold = 0.45)
        val f = Features(Series(all), inds); val t = LongArray(all.size) { all[it].openTime }
        var st = EngineStateData(); val bt = HashMap<Long, Int>()
        for (i in 60 until all.size) { val s = Decider.step(st, f, i, t, c); st = s.state; bt[t[i]] = s.out.positionDir }
        assertTrue(bt.values.toSet().size > 1, "fixture must produce positions")
        val live = LiveEngine(c)
        val window = 400; var mismatches = 0; var checked = 0
        for (i in 700 until all.size) {
            val o = live.update(all.subList(maxOf(0, i + 1 - window), i + 1), lastClosed = true, commitTicks = false).first
            checked++; if (o.positionDir != bt[t[i]]) mismatches++
        }
        // the live window starts its warm-up later than the backtest; allow early divergence only
        assertTrue(mismatches * 10 <= checked, "mismatches=$mismatches of $checked")
    }

    @Test fun forming_candle_only_previews_and_the_close_confirms_or_invalidates() {
        val all = Fixtures.withFlow(Fixtures.wave(900)); val c = EngineConfig(minGrade = Grade.C, threshold = 0.45)
        val live = LiveEngine(c); val window = 400
        var formed = 0; var confirmed = 0; var invalidated = 0
        live.updateDetailed(all.subList(500 - window, 500), lastClosed = true, commitTicks = false)     // warm-up on history
        for (i in 500 until all.size) {
            val w = all.subList(i + 1 - window, i + 1)
            val before = live.state
            // same minute seen first as a forming candle whose close is pushed away, then as it really closed
            val bump = if (i % 2 == 0) 0.0 else if (i % 4 == 1) 260.0 else -260.0
            val forming = w.dropLast(1) + w.last().let { it.copy(close = it.close + bump, high = maxOf(it.high, it.close + bump), low = minOf(it.low, it.close + bump)) }
            val p = live.updateDetailed(forming, lastClosed = false, commitTicks = false, nowMs = w.last().openTime + 30_000).display
            assertTrue(before === live.state, "a forming candle must never change the committed state")
            assertTrue(p.rows!!.size == 86 && p.intraBar != null)
            if (p.signalDir != 0) { formed++; assertEquals(Phase.EM_FORMACAO, p.phase); assertEquals(p.signalDir, p.phaseDir) }
            val o = live.updateDetailed(w, lastClosed = true, commitTicks = false).display
            if (o.entered) { assertEquals(Phase.CONFIRMADO, o.phase); confirmed++ }
            else if (p.signalDir != 0) { assertEquals(Phase.INVALIDADO, o.phase); invalidated++ }
            // a closed bar is final: asking again gives the same answer (no repaint)
            assertEquals(o.positionDir, live.updateDetailed(w, lastClosed = true, commitTicks = false).display.positionDir)
        }
        assertTrue(formed > 0 && confirmed > 0 && invalidated > 0, "formed=$formed confirmed=$confirmed invalidated=$invalidated")
    }
}

class PerformanceTest {
    @Test fun live_update_over_400_bars_is_fast() {
        val all = Fixtures.withFlow(Fixtures.wave(1400)); val live = LiveEngine(EngineConfig())
        live.update(all.subList(0, 400), true, false)               // warm-up + JIT
        repeat(200) { live.update(all.subList(400 + it - 399, 401 + it), false, false) }
        val n = 500; val t0 = System.nanoTime()
        for (k in 0 until n) { val e = 900 + k; live.update(all.subList(e - 400, e), k % 60 == 0, false) }
        val ms = (System.nanoTime() - t0) / 1e6 / n
        println("LIVE_UPDATE_MS=%.2f".format(ms))
        kotlin.test.assertTrue(ms < 50.0, "live update took $ms ms")
    }

    /** Regression (user report, 2026-12-03): with no position and no exit ever, the panel showed SAIA DA OPERAÇÃO forever. */
    @Test fun freshStateWithRealEpochTimesNeverShowsExitOrReversalWithoutCause() {
        for (cs in listOf(Fixtures.trendThenRange(), Fixtures.withFlow(Fixtures.wave(400)), Fixtures.withFlow(Fixtures.upThenCrash()))) {
            val f = Features(Series(cs), Indicators.all()); val times = LongArray(cs.size) { cs[it].openTime }; var st = EngineStateData()
            var everExit = false
            for (i in LiveEngine.WARMUP until cs.size) {
                val s = Decider.step(st, f, i, times, EngineConfig()); st = s.state
                if (s.out.exitFired) everExit = true
                if (s.out.position == null && !everExit) assertNotEquals(Display.SAIA, s.out.display, "bar $i: SAIA with no position and no exit")
                if (s.out.position == null) assertTrue(s.out.display == Display.AGUARDANDO || s.out.display == Display.SAIA)
                if (s.out.display == Display.REVERSAO) assertTrue(s.out.reversal >= EngineConfig().reversalScoreOn || st.lastReversalAlertBar != Long.MIN_VALUE, "bar $i: REVERSÃO without a reversal score")
                if (s.out.display == Display.SAIA) assertTrue(s.out.position != null, "bar $i: with the advisory exit, SAIA needs an open position")
            }
        }
    }
}
