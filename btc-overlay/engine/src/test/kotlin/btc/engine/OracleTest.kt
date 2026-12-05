package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OracleTest {
    private val cfg = EngineConfig()
    private val up = Fixtures.withFlow(Fixtures.trend(300, 8.0))
    private fun live(cs: List<Candle>, inst: Instrument = Instrument.BTCUSDT) = ScalpDesk(inst, cfg, ScalpProfiles.config(ScalpProfile.AGRESSIVO, ScalpProfiles.defaults(ScalpProfile.AGRESSIVO))).update(cs, true)

    @Test fun aFamilyIsOneVoiceAndMissingDataDoesNotVote() {
        val momentum = Oracle.families.getValue("Momentum").toSet(); val flow = Oracle.families.getValue("Fluxo").toSet(); val liq = Oracle.families.getValue("Liquidez").toSet(); val vol = Oracle.families.getValue("Volume").toSet()
        // five momentum readings buy, three independent families sell, the rest has no data: the crowd of correlated readings must not win
        val c = Oracle.consensus { id -> if (id in momentum) 1 else if (id in flow || id in liq || id in vol) -1 else 2 }
        assertEquals(-1, c.dir); assertTrue(c.score < 0); assertEquals(1.0, c.families.getValue("Momentum"), 1e-9); assertEquals(4, c.families.size)
        assertEquals(listOf("Momentum"), c.divergence); assertTrue(c.missing > 0)
        assertEquals(0, Oracle.consensus { 2 }.dir); assertEquals(0, Oracle.consensus { 0 }.dir); assertEquals(1, Oracle.consensus { 1 }.dir); assertEquals(100, Oracle.consensus { 1 }.agree)
        for (id in 1..Specialists.COUNT) assertTrue(Oracle.weight(id) in 0.6..1.4, "weight of $id is limited")
        assertTrue(Oracle.families.values.flatten().let { it.size == it.toSet().size }, "no specialist counts in two families")
        assertTrue(Specialists.RISK !in Oracle.families.values.flatten())
    }

    @Test fun outcomeUsesHighsAndLowsAndStopsAtTheInvalidation() {
        val f = Features(Series(Fixtures.trend(200, 5.0)), Indicators.all()); val i = 150; val a = f.atr[i]
        val (mfe, hit, dead) = Oracle.outcome(f, i, 1, 2.0 / a * 5)          // 10 points up = 2 candles of the steady rise
        assertTrue(mfe > 0); assertTrue(hit in 1..3); assertTrue(!dead)
        val against = Oracle.outcome(f, i, -1, 1.0); assertTrue(against.first < 1.0); assertEquals(0, against.second); assertTrue(against.third)
    }

    @Test fun projectionComesOnlyFromMeasuredHistory() {
        val f = Features(Series(up), Indicators.all()); val i = up.size - 1; var why = ""
        assertNull(Oracle.project("XAUUSD", f, i, 1, false, cfg) { why = it }); assertTrue("XAUUSD" in why)
        assertNull(Oracle.project("BTCUSDT", f, i, 0, false, cfg))
        val p = assertNotNull(Oracle.project("BTCUSDT", f, i, 1, false, cfg)); val s = assertNotNull(Oracle.project("BTCUSDT", f, i, -1, false, cfg))
        assertTrue(p.target > p.price && p.invalidation < p.price && p.zoneLow <= p.target && p.target <= p.zoneHigh)
        assertTrue(s.target < s.price && s.invalidation > s.price); assertEquals(p.price - p.invalidation, Oracle.INVALID_ATR * f.atr[i], 1e-6)
        assertTrue(p.probability in 0.0..1.0 && p.samples >= Oracle.MIN_SAMPLES && p.barsLow in 1..p.barsHigh && p.barsHigh <= Oracle.HORIZON)
    }

    // ---- 5.3 rapid decision engine: synthetic ticks, so every rule is checked on its own ----
    private val t0 = 1_800_000_000_000L
    private fun cons(score: Double, fast: Double = 0.0, fastN: Int = 0, div: List<String> = emptyList()) = OracleConsensus(score, if (score >= Oracle.DIR) 1 else if (score <= -Oracle.DIR) -1 else 0, 80, emptyMap(), div, 30, 0, fast, fastN)
    private fun tick(sec: Int, price: Double, c: OracleConsensus, closed: Boolean = false, block: String = "", hi: Double = price, lo: Double = price, core: Int = 0, rev: Boolean = false) =
        OracleTick(t0 + sec * 1000L, (t0 + sec * 1000L - (if (closed) 1 else 0)) / 60_000, price, hi, lo, closed, 50.0, c, core, block, rev, if (closed) 60 else sec % 60, t0 + sec * 1000L - 300, t0 + sec * 1000L - 100)
    private fun proj(d: Int, px: Double) = Projection(d, px, px + d * 60.0, px + d * 20.0, px + d * 90.0, px - d * 50.0, 0.1, 2, 5, 0.5, Level.MODERADO, 1000, false, "teste")
    private fun desk(lv: OracleLevel) = OracleDesk(Instrument.BTCUSDT, lv, { 123L }) { cfg }

    @Test fun entryIsARealCommandWithTargetStopAndLatencyTrail() {
        val d = desk(OracleLevel.AGRESSIVO); val buy = cons(0.4)
        assertTrue(d.step(tick(5, 100_000.0, buy)) { dd, _ -> proj(dd, 100_000.0) }.isEmpty(), "inside the candle the reading must hold first")
        assertTrue(d.step(tick(15, 100_010.0, buy)) { dd, _ -> proj(dd, 100_010.0) }.isEmpty())
        val m = d.step(tick(26, 100_020.0, buy)) { dd, _ -> proj(dd, 100_020.0) }.single()
        assertEquals(OracleCommand.COMPRA, m.command); assertTrue("COMPRA VALIDADA" in m.text && "Entre no scalp" in m.text && "Stop técnico" in m.text)
        val o = assertNotNull(d.op); assertEquals(100_080.0, o.target, 1e-6); assertEquals(99_970.0, o.stop, 1e-6); assertEquals(26, o.second); assertTrue(o.projected)
        assertTrue(m.eventMs > 0 && m.receivedMs > m.eventMs && m.computedMs == 123L); assertEquals(-1L, m.totalLatency); m.emittedMs = m.eventMs + 450; assertEquals(450L, m.totalLatency)
        assertTrue(d.step(tick(30, 100_030.0, buy)) { _, _ -> null }.isEmpty(), "no second entry while the operation is open")
    }

    @Test fun levelsChangeRealSensitivityNotSize() {
        fun enters(lv: OracleLevel, c: OracleConsensus, secs: Int): Boolean { val d = desk(lv); var got = false
            for (s in 0..secs step 2) if (d.step(tick(s, 100_000.0, c)) { dd, _ -> proj(dd, 100_000.0) }.any { it.command == OracleCommand.COMPRA }) got = true; return got }
        val weak = cons(0.15)
        assertTrue(!enters(OracleLevel.AGRESSIVO, weak, 50) && !enters(OracleLevel.MUITO, weak, 50) && enters(OracleLevel.ULTRA, weak, 50))
        val fast = cons(0.05, 0.45, 2)
        assertTrue(!enters(OracleLevel.AGRESSIVO, fast, 50) && enters(OracleLevel.MUITO, fast, 50), "the fast reading alone opens the more aggressive levels")
        assertTrue(!enters(OracleLevel.REFERENCIA, cons(0.4), 50), "the 5.2 reference never acts inside the candle")
        assertTrue(enters(OracleLevel.MUITO, cons(0.4), 12) && !enters(OracleLevel.AGRESSIVO, cons(0.4), 12), "a more aggressive level waits less")
        assertTrue(OracleLevel.entries.zipWithNext().drop(1).all { (a, b) -> b.dirScore < a.dirScore && b.holdSeconds < a.holdSeconds })
    }

    @Test fun validationBlocksAndWarnsInsteadOfEntering() {
        val d = desk(OracleLevel.ULTRA); val buy = cons(0.6)
        d.step(tick(0, 100_000.0, buy, block = "Risk Manager vetou")) { dd, _ -> proj(dd, 100_000.0) }
        val w = d.step(tick(4, 100_000.0, buy, block = "Risk Manager vetou")) { dd, _ -> proj(dd, 100_000.0) }.single()
        assertEquals(OracleCommand.ATENCAO, w.command); assertTrue("bloqueada" in w.text); assertNull(d.op)
        assertTrue(d.step(tick(6, 100_000.0, buy, block = "Risk Manager vetou")) { dd, _ -> proj(dd, 100_000.0) }.isEmpty(), "the same block is said once")
        assertEquals(OracleCommand.COMPRA, d.step(tick(8, 100_000.0, buy)) { dd, _ -> proj(dd, 100_000.0) }.single().command, "the entry comes as soon as the block lifts")
        // a target that does not pay the cost is refused
        val d2 = desk(OracleLevel.ULTRA); d2.step(tick(0, 100_000.0, buy)) { _, _ -> null }
        val tiny = d2.step(tick(4, 100_000.0, buy)) { dd, _ -> proj(dd, 100_000.0).copy(target = 100_000.0 + dd * 5.0) }.single()
        assertEquals(OracleCommand.ATENCAO, tiny.command); assertTrue("não paga o custo" in tiny.text)
    }

    @Test fun exitsAtStopTargetReversalAndTimeAndRecordsTheResult() {
        fun open(): OracleDesk { val d = desk(OracleLevel.ULTRA); d.step(tick(0, 100_000.0, cons(0.6))) { dd, _ -> proj(dd, 100_000.0) }; d.step(tick(4, 100_000.0, cons(0.6))) { dd, _ -> proj(dd, 100_000.0) }; assertNotNull(d.op); return d }
        var d = open()
        var m = d.step(tick(10, 99_990.0, cons(0.6), hi = 100_070.0, lo = 99_940.0)) { _, _ -> null }.first()       // both touched: the stop counts
        assertEquals(OracleCommand.SAIA, m.command); assertEquals(OracleState.INVALIDADA, m.state); assertNull(d.op)
        var tr = d.drainTrades().single(); assertEquals("STOP", tr.why); assertEquals(-50.0 - Instrument.BTCUSDT.defaultCost, tr.net, 1e-6)
        d = open(); m = d.step(tick(10, 100_065.0, cons(0.6), hi = 100_061.0)) { _, _ -> null }.first()
        assertEquals(OracleState.ALVO, m.state); assertEquals(OracleCommand.SAIA, m.command); tr = d.drainTrades().single(); assertEquals("ALVO", tr.why); assertEquals(60.0 - Instrument.BTCUSDT.defaultCost, tr.net, 1e-6)
        d = open(); d.step(tick(20, 100_010.0, cons(-0.6))) { dd, _ -> proj(dd, 100_010.0) }
        val ms = d.step(tick(24, 100_010.0, cons(-0.6))) { dd, _ -> proj(dd, 100_010.0) }
        assertEquals(listOf(OracleCommand.SAIA, OracleCommand.VENDA), ms.map { it.command }, "a confirmed opposite reading closes and may open the other side")
        assertEquals("REVERSAO", d.drainTrades().single().why); assertEquals(-1, d.op!!.dir)
        d = open(); var last: List<OracleMessage> = emptyList()
        for (k in 1..Oracle.HORIZON + 1) last = d.step(tick(60 * k, 100_005.0, cons(0.3), closed = true)) { _, _ -> null }
        assertEquals(OracleCommand.SAIA, last.first().command); assertEquals("TEMPO", d.drainTrades().single().why)
    }

    @Test fun attentionIsNotAnEntryAndIsSaidOncePerCause() {
        val d = desk(OracleLevel.ULTRA); d.step(tick(0, 100_000.0, cons(0.6))) { dd, _ -> proj(dd, 100_000.0) }; d.step(tick(4, 100_000.0, cons(0.6))) { dd, _ -> proj(dd, 100_000.0) }
        val w = d.step(tick(60, 100_005.0, cons(0.1), closed = true)) { _, _ -> null }.single()
        assertEquals(OracleCommand.ATENCAO, w.command); assertTrue("perdendo força" in w.text); assertNotNull(d.op, "a warning never closes the operation")
        assertTrue(d.step(tick(120, 100_005.0, cons(0.1), closed = true)) { _, _ -> null }.isEmpty())
        val r = d.step(tick(125, 100_005.0, cons(0.1), rev = true)) { _, _ -> null }.single(); assertEquals(OracleCommand.ATENCAO, r.command); assertTrue("reversão" in r.text)
        val n = d.step(tick(130, 100_050.0, cons(0.3))) { _, _ -> null }.single(); assertEquals(OracleCommand.NENHUM, n.command); assertEquals(OracleState.PROXIMO, n.state)
    }

    @Test fun anEntryNeedsAFreshReadingAndTheSameSideWaitsAfterAStop() {
        val d = desk(OracleLevel.AGRESSIVO); val buy = cons(0.5)
        assertEquals(OracleCommand.COMPRA, d.step(tick(60, 100_000.0, buy, closed = true)) { dd, _ -> proj(dd, 100_000.0) }.single().command)
        assertEquals(OracleCommand.SAIA, d.step(tick(120, 99_900.0, buy, closed = true, lo = 99_900.0)) { dd, _ -> proj(dd, 99_900.0) }.single().command)
        for (k in 3..8) assertTrue(d.step(tick(60 * k, 99_900.0, buy, closed = true)) { dd, _ -> proj(dd, 99_900.0) }.isEmpty(), "a standing reading is not a new entry")
        d.step(tick(540, 99_900.0, cons(0.0), closed = true)) { _, _ -> null }
        assertEquals(OracleCommand.COMPRA, d.step(tick(600, 99_900.0, buy, closed = true)) { dd, _ -> proj(dd, 99_900.0) }.single().command, "the reading went away and came back")
    }

    @Test fun activeOnlyStopsSilentDetectorsFromDilutingAFamily() {
        val mom = Oracle.families.getValue("Momentum")
        fun dirs(id: Int) = if (id == mom[0] || id == mom[1]) 1 else 0
        val plain = Oracle.consensus(false, -1, { 1.0 }, ::dirs); val active = Oracle.consensus(true, -1, { 1.0 }, ::dirs)
        assertEquals(2.0 / mom.size, plain.families.getValue("Momentum"), 1e-9); assertEquals(1.0, active.families.getValue("Momentum"), 1e-9)
        assertTrue(active.score > plain.score && active.fast > plain.fast && active.fastN == 1)
        val one = Oracle.consensus(true, -1, { 1.0 }) { if (it == mom[0]) 1 else 0 }; assertEquals(1.0 / mom.size, one.families.getValue("Momentum"), 1e-9, "a single voice is still diluted")
    }

    @Test fun liveUpdateKeepsInstrumentsApartAndReportsMissingData() {
        val u = live(up); val btc = desk(OracleLevel.ULTRA); val gold = OracleDesk(Instrument.XAUUSD, OracleLevel.ULTRA) { cfg }; val t = u.signal.time
        val (v, m) = btc.update(u.signal, u.panel, u.features, OracleInput(true, t + 60_000, t + 59_000, t + 59_200, feedLatencyMs = 200))
        val (g, gm) = gold.update(u.signal.copy(symbol = "XAUUSD"), u.panel, u.features, OracleInput(true, t + 60_000))
        assertTrue(m.all { it.symbol == "BTCUSDT" && it.text.startsWith("BTC:") } && gm.all { it.symbol == "XAUUSD" && "XAUUSD" in it.text })
        assertTrue(g.history.none { it.symbol == "BTCUSDT" } && v.history.none { it.symbol == "XAUUSD" }); assertNotNull(v.consensus); assertEquals(OracleLevel.ULTRA, v.level)
        g.op?.let { assertTrue(!it.projected, "gold has no measured history: the target is technical, not a projection"); assertTrue(g.projection == null && g.unavailable.isNotEmpty()) }
        v.op?.let { assertEquals(v.command, if (it.dir > 0) OracleCommand.COMPRA else OracleCommand.VENDA); assertEquals(v.commandMessage, m.last { c -> c.command != OracleCommand.NENHUM }) }
        val late = desk(OracleLevel.ULTRA).update(u.signal, u.panel, u.features, OracleInput(true, t + 60_000, feedLatencyMs = 4000))
        assertNull(late.first.op); assertTrue("atraso" in late.first.blocked)
        val blind = btc.update(u.signal.copy(blocked = "dados atrasados"), null, null, OracleInput(false, t + 61_000))
        assertNull(blind.first.projection); assertTrue("indisponível" in blind.first.unavailable)
        if (v.op != null) assertEquals(OracleCommand.ATENCAO, blind.second.single().command, "an open operation without data is flagged, never silently kept")
    }

    @Test fun specialistMemoryJudgesCallsAgainstTheRealPriceAndSurvivesARestart() {
        val p = Specialists.panel(RF.ctx(up), null); val mem = SpecialistMemory(6.4); val caller = p.opinions.first { it.available && it.dir != 0 && it.id != Specialists.RISK }
        mem.onClosed(p, 100_000.0, 1000, 1); assertEquals(0, mem.calls(caller.id))
        mem.onClosed(p, 100_000.0 + caller.dir * 50.0, 1000L + SpecialistMemory.LOOK, 1)
        assertEquals(1, mem.calls(caller.id)); assertEquals(1, mem.hits(caller.id)); assertEquals(1, mem.calls(caller.id, 1)); assertEquals(0, mem.calls(caller.id, 0))
        val copy = SpecialistMemory(6.4); copy.restore(mem.serialize()); assertEquals(mem.hits(caller.id), copy.hits(caller.id)); copy.restore("lixo"); assertEquals(0, copy.calls(caller.id))
    }

    @Test fun theFifteenNewSpecialistsExistAndExplainThemselves() {
        assertEquals(50, Specialists.COUNT); assertEquals(50, Specialists.titles.size); assertEquals(Specialists.titles.size, Specialists.titles.toSet().size)
        for (id in 26..40) assertTrue(Specialists.about.getValue(id).contains("Invalida") || id == 40)
        val p = Specialists.panel(RF.ctx(up), null); assertEquals(50, p.opinions.size)
        assertTrue(p.opinions.filter { it.id in 26..40 }.all { it.title == Specialists.titles[it.id - 1] && (it.available || it.reading.isNotEmpty()) })
        // gold has no volume or flow: the specialists that need them say so instead of voting
        val goldCtx = RF.ctx(Fixtures.trend(300, 8.0), Instrument.XAUUSD)
        assertTrue(Specialists.dirOf(34, goldCtx) == 2, "Buyers vs Sellers needs flow data")
    }

    @Test fun theTenIndependentSpecialistsExistExplainThemselvesAndNeverEstimateMissingData() {
        assertEquals(41..50, (Specialists.SCALPERS.last - 9)..Specialists.SCALPERS.last)
        for (id in 41..50) { assertTrue(Specialists.titles[id - 1].isNotBlank()); assertTrue("Invalida" in Specialists.about.getValue(id), "about of $id") }
        val all = Oracle.families.values.flatten(); for (id in 41..50) assertEquals(1, all.count { it == id }, "$id is in exactly one family")
        assertTrue(Oracle.fastFamilies.all { it in Oracle.families.keys })
        val p = Specialists.panel(RF.ctx(up), null)
        assertTrue(p.opinions.filter { it.id in 41..50 }.let { ops -> ops.size == 10 && ops.all { it.available && it.title == Specialists.titles[it.id - 1] && it.reading.isNotEmpty() && it.advice != null } })
        // gold has no trades, flow or volume feed: those specialists say so instead of voting; the price-only ones still work
        val gold = RF.ctx(Fixtures.trend(300, 8.0), Instrument.XAUUSD)
        for (id in listOf(43, 44, 47)) assertEquals(2, Specialists.dirOf(id, gold), "${Specialists.titles[id - 1]} needs volume / flow")
        for (id in listOf(41, 42, 45, 46, 48, 49, 50)) assertTrue(Specialists.dirOf(id, gold) != 2, "${Specialists.titles[id - 1]} only needs price")
        // BTC candles that came without flow fields: unavailable as well, never estimated from the candle colour
        val noFlow = RF.ctx(Fixtures.trend(300, 8.0)); assertEquals(2, Specialists.dirOf(43, noFlow)); assertEquals(2, Specialists.dirOf(44, noFlow)); assertTrue(Specialists.dirOf(47, noFlow) != 2)
    }

    /** 60 quiet candles around [BASE] (range 9 each), then the given (open, close, high, low) candles. */
    private fun built(vararg tail: List<Double>): List<Candle> {
        val base = List(60) { val o = if (it % 2 == 0) Fixtures.BASE else Fixtures.BASE + 5; val c = if (it % 2 == 0) Fixtures.BASE + 5 else Fixtures.BASE; Candle(Fixtures.T0 + it * 60_000L, o, Fixtures.BASE + 7, Fixtures.BASE - 2, c, 10.0) }
        return base + tail.mapIndexed { k, (o, c, h, l) -> Candle(Fixtures.T0 + (60 + k) * 60_000L, o, h, l, c, 10.0) }
    }
    private fun bar(o: Double, c: Double) = listOf(o, c, maxOf(o, c) + 1, minOf(o, c) - 1)

    @Test fun engulfingAfterARunCallsTheReversalSide() {
        val b = Fixtures.BASE
        val down = listOf(bar(b, b - 10), bar(b - 10, b - 20), bar(b - 20, b - 30))
        assertEquals(1, Specialists.dirOf(46, RF.ctx(built(*down.toTypedArray(), bar(b - 30, b - 15)))), "bullish engulfing after three falling candles")
        assertEquals(0, Specialists.dirOf(46, RF.ctx(built(*down.toTypedArray(), bar(b - 30, b - 24)))), "a small bounce does not engulf")
        assertEquals(0, Specialists.dirOf(46, RF.ctx(built(bar(b, b + 3), bar(b + 3, b - 7), bar(b - 7, b + 8)))), "no run before it: no call")
        val upRun = listOf(bar(b, b + 10), bar(b + 10, b + 20), bar(b + 20, b + 30))
        assertEquals(-1, Specialists.dirOf(46, RF.ctx(built(*upRun.toTypedArray(), bar(b + 30, b + 15)))), "bearish engulfing after three rising candles")
    }

    @Test fun narrowestOfSevenBrokenWithExpansionCallsTheBreakoutSide() {
        val b = Fixtures.BASE; val narrow = listOf(b, b + 1, b + 2, b - 1)            // range 3 against 9 of the six before it
        assertEquals(1, Specialists.dirOf(45, RF.ctx(built(narrow, listOf(b + 1, b + 20, b + 21, b)))))
        assertEquals(-1, Specialists.dirOf(45, RF.ctx(built(narrow, listOf(b + 1, b - 18, b + 2, b - 19)))))
        assertEquals(0, Specialists.dirOf(45, RF.ctx(built(narrow, listOf(b + 1, b + 3, b + 3.5, b)))), "beyond the high but without range expansion")
        assertEquals(0, Specialists.dirOf(45, RF.ctx(built(narrow))), "the narrow candle itself is not a breakout")
        assertEquals(0, Specialists.dirOf(45, RF.ctx(built(listOf(b, b + 5, b + 7, b - 2), listOf(b + 5, b + 25, b + 26, b + 4)))), "no compression before the wide candle")
    }

    @Test fun efficiencyRatioFollowsACleanTrendAndRunLengthNeedsShrinkingBodies() {
        assertEquals(1, Specialists.dirOf(50, RF.ctx(Fixtures.trend(300, 8.0)))); assertEquals(-1, Specialists.dirOf(50, RF.ctx(Fixtures.trend(300, -8.0, 90_000.0))))
        assertEquals(0, Specialists.dirOf(50, RF.ctx(built())), "alternating candles: efficiency near zero, no call")
        assertEquals(0, Specialists.dirOf(49, RF.ctx(Fixtures.trend(300, 8.0))), "a long run with full bodies is not exhausted")
        val b = Fixtures.BASE; val run = (0 until 5).map { bar(b + it * 10, b + it * 10 + 10) }
        assertEquals(-1, Specialists.dirOf(49, RF.ctx(built(*run.toTypedArray(), bar(b + 50, b + 52)))), "six rising candles, the last with a fifth of the body")
    }
}
