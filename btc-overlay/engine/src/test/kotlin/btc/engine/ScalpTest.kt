package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScalpTest {
    private val cfg = EngineConfig(); private val loose = ScalpConfig(Sensitivity.AGRESSIVO, trailAtr = 0.75)
    private fun run(cs: List<Candle>, sc: ScalpConfig = loose): Pair<List<ScalpTrade>, List<ScalpEngine.Step>> {
        val f = Features(Series(cs), Indicators.all()); val times = LongArray(cs.size) { cs[it].openTime }
        var st = ScalpStateData(); val tr = ArrayList<ScalpTrade>(); val steps = ArrayList<ScalpEngine.Step>()
        for (i in LiveEngine.WARMUP until cs.size) { val s = ScalpEngine.step(st, f, i, times, cfg, sc, Instrument.BTCUSDT); st = s.state; s.closed?.let { tr += it }; steps += s }
        return tr to steps
    }

    @Test fun signalsComeFromTheEngineAndNeverContradictTheState() {
        val (_, steps) = run(Fixtures.withFlow(Fixtures.upThenCrash()))
        assertTrue(steps.any { it.signal!!.state == ScalpState.COMPRA }); assertTrue(steps.any { it.opened })
        for (s in steps) { val g = s.signal!!
            if (g.state == ScalpState.COMPRA) assertEquals(1, g.pos!!.dir) else if (g.state == ScalpState.VENDA) assertEquals(-1, g.pos!!.dir) else assertNull(g.pos)
            assertFalse(g.exit && g.state != ScalpState.AGUARDAR, "SAIA is only shown after the scalp ended")
            assertTrue(g.strength in 0..100); assertEquals(g.pros.size, g.favor); assertTrue(g.reason.isNotEmpty())
            assertTrue(g.pros.none { it in g.cons }, "an indicator cannot confirm and disagree at once") }
    }

    @Test fun aScalpEndsWhenThePriceGivesBackTheTrailAndTheExitAlertIsTemporary() {
        val (trades, steps) = run(Fixtures.withFlow(Fixtures.upThenCrash()))
        val t = trades.first { it.dir > 0 && "devolveu" in it.reason }
        assertTrue(t.bars in 1..30); assertEquals((t.exit - t.entry) - Instrument.BTCUSDT.defaultCost, t.pnlNet, 1e-9)
        val k = steps.indexOfFirst { it.closed === t }; assertTrue(steps[k].signal!!.exit); assertTrue("devolveu" in steps[k].signal!!.exitWhy)
        val later = steps.drop(k + 1).takeWhile { it.signal!!.state == ScalpState.AGUARDAR }
        assertTrue(later.size <= loose.exitHoldBars || later.drop(loose.exitHoldBars).none { it.signal!!.exit }, "the alert must not stay forever")
        assertTrue(trades.all { it.bars <= loose.maxBars })
    }

    @Test fun trailOutcomeMatchesTheStateMachineAndNeverLooksPastTheExit() {
        val cs = Fixtures.fromCloses(List(80) { 100.0 + it } + listOf(178.0, 170.0, 300.0)); val f = Features(Series(cs), Indicators.all())
        val i = 70; val a = f.atr[i]
        val (bars, px) = ScalpEngine.trailOutcome(f, i, 1, 8.5 / a, 30)          // best close 179, exit at the first close 8.5 below it
        assertEquals(11, bars); assertEquals(170.0, px)
        assertEquals(30, ScalpEngine.trailOutcome(Features(Series(Fixtures.trend(200, 5.0)), Indicators.all()), 100, 1, 1.0, 30).first)
    }

    @Test fun noLookAhead() {
        val cs = Fixtures.withFlow(Fixtures.wave(420)); val cut = cs.subList(0, 360)
        fun at(list: List<Candle>): ScalpSignal { val f = Features(Series(list), Indicators.all()); val times = LongArray(list.size) { list[it].openTime }
            var st = ScalpStateData(); var g: ScalpSignal? = null
            for (i in LiveEngine.WARMUP until 360) { val s = ScalpEngine.step(st, f, i, times, cfg, loose, Instrument.BTCUSDT); st = s.state; g = s.signal }
            return g!! }
        val a = at(cs); val b = at(cut)
        assertEquals(b.state, a.state); assertEquals(b.strength, a.strength); assertEquals(b.pros, a.pros); assertEquals(b.pos, a.pos)
    }

    @Test fun durationComesOnlyFromHistoryAndShrinksWithAge() {
        val h = IntArray(DurationModel.MAX).also { it[0] = 100; it[1] = 200; it[2] = 300; it[5] = 300; it[9] = 100 }
        assertEquals(2, DurationModel.remaining(h, 0, 0.25)); assertEquals(6, DurationModel.remaining(h, 0, 0.75)); assertEquals(1, DurationModel.remaining(h, 0, 0.10)); assertEquals(6, DurationModel.remaining(h, 0, 0.90))
        assertEquals(3, DurationModel.remaining(h, 3, 0.5), "after 3 candles only the longer histories count")
        assertEquals(0, DurationModel.remaining(IntArray(DurationModel.MAX), 0, 0.5))
        val cs = Fixtures.trend(200, 5.0); val f = Features(Series(cs), Indicators.all())
        assertNull(DurationModel.estimate(Instrument.XAUUSD, DurationModel.bucket(f, 150, cfg), 0, 0, f, 150, cfg), "no history for gold = no estimate")
        assertTrue(DurationModel.bucket(f, 150, cfg) in 0..11)
        assertEquals("2–6 candles", DurationEstimate(2, 6, 1, 30, Level.BAIXO, "", 500).likely); assertEquals("1–30+ candles", DurationEstimate(2, 6, 1, 30, Level.BAIXO, "", 500).expected)
    }

    @Test fun deskCommitsOnClosedCandlesPreviewsTheOpenOneAndBlocksBadData() {
        val cs = Fixtures.withFlow(Fixtures.upThenCrash()); val desk = ScalpDesk(Instrument.BTCUSDT, cfg, loose)
        assertTrue("coletando" in desk.update(cs.take(50), true).signal.blocked); assertEquals(Quality.INVALID, desk.update(cs.take(50), true).signal.quality)
        val u = desk.update(cs.take(200), true); val before = desk.state
        assertNotNull(u.panel); assertEquals(15, u.panel!!.opinions.size)
        val forming = cs[200].copy(close = cs[200].close - 400, low = cs[200].low - 400)
        desk.update(cs.take(200) + forming, false); assertEquals(before, desk.state, "an open candle never changes the committed state")
        val stale = desk.update(cs.take(201), true, stale = true)
        assertTrue("atrasados" in stale.signal.blocked); assertEquals(ScalpState.AGUARDAR, stale.signal.state); assertEquals(before, desk.state)
        var trades = 0; for (k in 201..cs.size) trades += desk.update(cs.take(k), true).trades.size
        assertTrue(trades > 0)
        val twice = desk.update(cs, true); assertTrue(twice.trades.isEmpty(), "the same closed candle is never committed twice")
    }

    @Test fun eachInstrumentHasItsOwnDeskAndGoldUsesOnlyPriceIndicators() {
        val gold = Fixtures.fromCloses(List(200) { 2400.0 + it * 0.3 }).map { it.copy(volume = Double.NaN) }
        val g = ScalpDesk(Instrument.XAUUSD).update(gold, true, spread = 0.2); val b = ScalpDesk(Instrument.BTCUSDT).update(Fixtures.withFlow(Fixtures.trend(200, 6.0)), true)
        assertEquals("XAUUSD", g.signal.symbol); assertEquals("BTCUSDT", b.signal.symbol)
        assertNull(g.signal.confidence, "gold was never backtested: no calibrated confidence"); assertNull(g.signal.duration)
        assertFalse(g.panel!!.opinions[12].available, "the BTC specialist does not analyse gold"); assertFalse(b.panel!!.opinions[13].available)
        assertFalse(g.panel!!.opinions[2].available, "no volume from the broker: the volume specialist says so")
        assertTrue(g.signal.dataQuality < b.signal.dataQuality)
    }
}

class SpecialistsTest {
    @Test fun fifteenSpecialistsReportOnlyWhatTheDataSupports() {
        val p = Specialists.panel(RF.ctx(Fixtures.withFlow(Fixtures.trend(300, 8.0))), null)
        assertEquals(Specialists.titles, p.opinions.map { it.title }); assertEquals((1..15).toList(), p.opinions.map { it.id })
        assertEquals(1, p.opinions[0].dir, "a clean uptrend: the trend specialist buys"); assertTrue(p.opinions[0].pros.isNotEmpty()); assertTrue(p.opinions[0].invalidation.isNotEmpty())
        assertEquals(15, p.buyers.size + p.sellers.size + p.neutral.size + p.missing.size)
        for (o in p.opinions) { assertTrue(o.intensity in 0..100); if (!o.available) { assertTrue(o.reading.isNotEmpty(), "${o.title} must say why it has no data"); assertNull(o.confidence) } }
        assertEquals(1, p.overall); assertTrue(p.divergences.all { "vê venda" in it })
        val noFlow = Specialists.panel(RF.ctx(Fixtures.trend(300, 8.0)), null)
        assertFalse(noFlow.opinions[8].available, "without trade-flow data the flow specialist is unavailable, never guessed")
    }

    @Test fun riskSpecialistNeverTakesASideAndFlagsBlocks() {
        val p = Specialists.panel(RF.ctx(Fixtures.withFlow(Fixtures.trend(300, 8.0)), spread = 500.0), null)
        val r = p.opinions[14]; assertEquals(0, r.dir); assertTrue(r.veto); assertTrue("NÃO OPERAR" in r.reading); assertTrue("não operar" in p.why)
    }

    @Test fun timelineRecordsOnlyRealChangesWithTheirCause() {
        val t = OpinionTimeline(); val up = Specialists.panel(RF.ctx(Fixtures.withFlow(Fixtures.trend(300, 8.0))), null)
        val down = Specialists.panel(RF.ctx(Fixtures.withFlow(Fixtures.trend(300, -8.0, 90_000.0))), null)
        assertNull(t.add(up)); assertNull(t.add(up), "same opinion: nothing recorded")
        val c = t.add(down)!!; assertEquals(1, c.from); assertEquals(-1, c.to); assertTrue("→" in c.why); assertEquals(1, t.changes.size)
    }
}

class AlertTest {
    private fun s(t: Long, state: ScalpState = ScalpState.AGUARDAR, q: Quality = Quality.A, sym: String = "BTCUSDT", exit: Boolean = false, early: Int = 0, overall: Int = 0, stale: Boolean = false,
                  connected: Boolean = true, dur: String = "", pos: Boolean? = null) = AlertSnapshot(sym, t, state, q, early, exit, connected = connected, stale = stale, overall = overall, duration = dur, brokerPosition = pos)

    @Test fun alertsFireOnChangesOnlyAndAreNotRepeated() {
        val e = AlertEngine(AlertPrefs(enabled = AlertType.entries.toSet()))
        assertTrue(e.update(s(0)).isEmpty(), "the first reading is the baseline")
        assertEquals(listOf(AlertType.COMPRA), e.update(s(1000, ScalpState.COMPRA)).map { it.type })
        repeat(50) { assertTrue(e.update(s(1100L + it, ScalpState.COMPRA)).isEmpty(), "price updates with the same facts stay silent") }
        assertEquals(listOf(AlertType.SAIDA), e.update(s(5000, exit = true)).map { it.type })
        assertTrue(e.update(s(6000, ScalpState.COMPRA)).isEmpty(), "same alert inside the repeat interval")
        e.update(s(7000)); assertEquals(listOf(AlertType.COMPRA), e.update(s(70_000, ScalpState.COMPRA)).map { it.type })
    }

    @Test fun everyKindOfAlertHasItsOwnTrigger() {
        val e = AlertEngine(AlertPrefs(enabled = AlertType.entries.toSet(), repeatMs = 0)); e.update(s(0, pos = false))
        fun types(x: AlertSnapshot) = e.update(x).map { it.type }
        assertEquals(listOf(AlertType.VENDA), types(s(1, ScalpState.VENDA, pos = false)))
        assertEquals(listOf(AlertType.PERDEU_FORCA, AlertType.REVERSAO), types(s(2, ScalpState.VENDA, pos = false).copy(attention = true, reversal = true)))
        assertEquals(listOf(AlertType.POSICAO_ABERTA), types(s(3, ScalpState.VENDA, pos = true).copy(attention = true, reversal = true)))
        assertEquals(listOf(AlertType.DURACAO_MUDOU), types(s(4, ScalpState.VENDA, pos = true, dur = "2–4").copy(attention = true, reversal = true)).let { e.update(s(5, ScalpState.VENDA, pos = true, dur = "1–2").copy(attention = true, reversal = true)).map { it.type } })
        assertEquals(listOf(AlertType.SAIDA, AlertType.POSICAO_ENCERRADA), types(s(6, exit = true, pos = false)))
        assertTrue(types(s(7, early = 1, pos = false)).isEmpty()); assertEquals(listOf(AlertType.INVALIDADO), types(s(8, pos = false)))
        assertEquals(listOf(AlertType.CONEXAO_PERDIDA), types(s(9, connected = false, stale = true, pos = false)))
        assertEquals(listOf(AlertType.DADOS_ATRASADOS), types(s(10, pos = false)).let { e.update(s(11, stale = true, pos = false)).map { it.type } })
        assertEquals(listOf(AlertType.SPREAD_ELEVADO, AlertType.RISCO_EXCESSIVO, AlertType.OPINIAO_MUDOU), types(s(12, overall = -1, pos = false).copy(spreadHigh = true, riskHigh = true)))
    }

    @Test fun preferencesFilterByTypeGradeAndInstrument() {
        val e = AlertEngine(AlertPrefs(enabled = setOf(AlertType.COMPRA), topOnly = true, symbols = setOf("BTCUSDT"), repeatMs = 0))
        e.update(s(0)); e.update(s(0, sym = "XAUUSD"))
        assertTrue(e.update(s(1, ScalpState.COMPRA, Quality.B)).isEmpty(), "B setups are muted when only A+ and A are wanted")
        e.update(s(2)); assertEquals(1, e.update(s(3, ScalpState.COMPRA, Quality.A_PLUS)).size)
        assertTrue(e.update(s(4, ScalpState.VENDA)).isEmpty(), "sell alerts are switched off")
        assertTrue(e.update(s(5, ScalpState.COMPRA, sym = "XAUUSD")).isEmpty(), "gold is switched off")
    }
}
