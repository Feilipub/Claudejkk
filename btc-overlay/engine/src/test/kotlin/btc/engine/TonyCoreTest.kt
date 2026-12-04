package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TonyCoreTest {
    private val cs = TonyMarket.candles
    private val w = 400
    private fun run(core: TonyCore, from: Int = w, to: Int = 1400, clock: LongArray): List<TonyCoreView> { val out = ArrayList<TonyCoreView>()
        for (i in from until to) { clock[0] = cs[i].openTime + 60_000; out += core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L) }
        return out }
    private fun trade(i: Int, net: Double, play: TonyPlaybook = TonyPlaybook.REJEICAO, regime: TonyRegime = TonyRegime.LATERAL, bars: Int = 4, kind: TonyExit = TonyExit.TARGET, profile: TonyProfile = TonyProfile.AGRESSIVO, t: Long = 1_000_000L) =
        TonyTrade(i.toLong(), "BTCUSDT", profile, 1, play, play.entry, regime, t + i * 600_000L, t + i * 600_000L + bars * 60_000L, 100_000.0, 100_030.0, 100_060.0, 100_090.0, 100_060.0, 99_960.0, 99_960.0, 100_000.0 + net + 6.4, kind, "teste", "teste",
            true, Double.NaN, Double.NaN, false, true, 6.4, bars, 40.0, 10.0, 38.0, emptyList())

    @Test fun `the pipeline feeds Tony with the whole specialist network and no provider fails`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); val vs = run(core, to = 700, clock = clock)
        val v = vs.last()
        assertTrue(core.down.isEmpty(), "providers down: ${core.down}")
        assertNotNull(v.tony); assertNotNull(v.rooms); assertNotNull(v.superView); assertNotNull(v.minds); assertNotNull(v.oracle)
        assertTrue(v.tony!!.consensus.available); assertEquals("", v.blocked); assertEquals(TonyCore.CHART, v.candles.size)
    }

    @Test fun `the office has 500 different capangas and reads only the past`() {
        val o = TonyOffice(); assertEquals(500, o.gang.size); assertEquals(500, o.gang.map { Triple(it.family, it.a to it.b, it.mode) }.toSet().size); assertEquals(10, o.gang.map { it.family }.toSet().size)
        val v = o.onClosed(cs.subList(0, 900))!!; assertEquals(500, v.total); assertEquals(cs[899].openTime, v.time); assertTrue(v.buy + v.sell > 0)
        // a vote on candle i must not change when later candles exist
        val a = GangFrame(cs.subList(500, 800)); val b = GangFrame(cs.subList(500, 900)); for (k in o.gang) if (k.family != GangFamily.MEDIAS && k.family != GangFamily.PULLBACK) assertEquals(TonyOffice.vote(k, a, 299), TonyOffice.vote(k, b, 299), k.name)
        assertEquals(v.time, o.onClosed(cs.subList(0, 900))!!.time)
    }

    @Test fun `the continuous profile enters again and again, one operation at a time`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.CONTINUO, clock = { clock[0] }); val vs = run(core, to = 1000, clock = clock)
        val entries = vs.sumOf { v -> v.said.count { it.comm == TonyComm.ENTRADA } }; val flat = vs.count { it.tony?.op == null }
        assertTrue(entries >= 15, "entries=$entries in 600 candles"); assertTrue(flat < vs.size / 3, "flat on $flat of ${vs.size} candles"); assertNotNull(vs.last().office)
    }

    @Test fun `a closed candle delivered twice says nothing the second time`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] })
        var said = 0; var repeats = 0
        for (i in w until 1200) { clock[0] = cs[i].openTime + 60_000; val win = cs.subList(i - w + 1, i + 1); said += core.onCandles(win, true, TonyHealth(), 0L).said.size; repeats += core.onCandles(win, true, TonyHealth(), 0L).said.size }
        assertTrue(said > 0, "Tony never spoke in 800 candles"); assertEquals(0, repeats)
    }

    @Test fun `a pause of the risk centre stops every new entry and nothing else`() {
        val c1 = longArrayOf(0); val free = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { c1[0] }); run(free, clock = c1)
        val c2 = longArrayOf(0); val held = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { c2[0] }); held.risk.cfg = TonyRiskConfig(paused = true); val vs = run(held, clock = c2)
        assertTrue(free.journal.entries("BTCUSDT", null) > 0, "the free run must enter at least once for this test to mean anything")
        assertEquals(0, held.journal.entries("BTCUSDT", null)); assertTrue(held.journal.trades.isEmpty())
        assertFalse(vs.last().risk.ok); assertNotNull(vs.last().tony)
    }

    @Test fun `late data suspends entries and is named`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); run(core, to = 600, clock = clock)
        val before = core.journal.entries("BTCUSDT", null)
        for (i in 600 until 900) { clock[0] = cs[i].openTime + 60_000; val v = core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(connected = true, stale = true), 0L); if (v.tony?.op == null) assertTrue(v.blocked.isNotEmpty()) }
        if (core.tony.op == null) assertEquals(before, core.journal.entries("BTCUSDT", null))
    }

    @Test fun `risk limits read the journal`() {
        val j = TonyJournal(); val r = TonyRisk(TonyRiskConfig(dailyLoss = 50.0, maxOpsSession = 4, maxConsecutiveLosses = 2, maxSpread = 12.0, maxRiskPerOp = 60.0)); val t0 = 1_000_000L; val now = t0 + 10_000_000L
        fun chk(spread: Double = 5.0, stop: Double = 30.0, session: Long = now) = r.check(j, "BTCUSDT", 6.4, now, 0L, session, spread, 1.0, stop, null)
        assertTrue(chk().ok)
        assertFalse(chk(spread = 20.0).ok); assertTrue("SPREAD ELEVADO" in chk(spread = 20.0).alerts); assertFalse(chk(stop = 70.0).ok)
        j.add(trade(1, 20.0)); j.add(trade(2, -10.0)); assertTrue(chk().ok); assertEquals(1, chk().lossStreak)
        j.add(trade(3, -10.0)); assertFalse(chk().ok); assertEquals(2, chk().lossStreak)          // two losses in a row
        j.add(trade(4, 5.0)); assertTrue(chk().ok)
        j.add(trade(5, -80.0)); assertTrue(chk().blocks.any { "perda do dia" in it })
        assertTrue(chk(session = 0L).blocks.any { "sessão" in it })          // five operations since the session began
        assertEquals(-75.0, chk().dayNet, 1e-9)
    }

    @Test fun `abnormal volatility pauses for the configured minutes`() {
        val j = TonyJournal(); val r = TonyRisk(TonyRiskConfig(pauseMinutes = 5))
        val a = r.check(j, "BTCUSDT", 6.4, 1_000_000L, 0L, 0L, 5.0, 3.0, Double.NaN, null); assertFalse(a.ok); assertTrue("VOLATILIDADE ANORMAL" in a.alerts)
        assertFalse(r.check(j, "BTCUSDT", 6.4, 1_000_000L + 4 * 60_000L, 0L, 0L, 5.0, 1.0, Double.NaN, null).ok)
        assertTrue(r.check(j, "BTCUSDT", 6.4, 1_000_000L + 6 * 60_000L, 0L, 0L, 5.0, 1.0, Double.NaN, null).ok)
    }

    @Test fun `memory observes and only flags degradation with enough operations`() {
        val j = TonyJournal(); for (i in 0 until 10) j.add(trade(i, if (i % 2 == 0) 12.0 else -4.0)); for (i in 10 until 20) j.add(trade(i, -9.0, TonyPlaybook.ROMPIMENTO, TonyRegime.EXPANSAO, 1, TonyExit.PROTECTIVE))
        val obs = TonyMemory.observations(j, "BTCUSDT", 6.4)
        assertTrue(obs.any { TonyPlaybook.REJEICAO.label in it && "melhor" in it }); assertTrue(obs.any { TonyPlaybook.ROMPIMENTO.label in it && "falsos sinais" in it })
        assertNull(TonyMemory.degraded(j, "BTCUSDT", TonyProfile.AGRESSIVO, 6.4))          // 20 operations: too few to say
        for (i in 20 until 60) j.add(trade(i, -40.0 - (i % 3)))
        assertNotNull(TonyMemory.degraded(j, "BTCUSDT", TonyProfile.AGRESSIVO, 6.4)); assertNull(TonyMemory.degraded(j, "XAUUSD", TonyProfile.AGRESSIVO, 6.4)); assertNull(TonyMemory.degraded(j, "BTCUSDT", TonyProfile.MODERADO, 6.4))
        assertTrue(TonyMemory.observations(TonyJournal(), "BTCUSDT").isEmpty())
    }

    @Test fun `state survives a restart without a second entry for the same operation`() {
        val c1 = longArrayOf(0); val a = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { c1[0] }); var at = -1
        for (i in w until 1400) { c1[0] = cs[i].openTime + 60_000; a.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); if (a.tony.op != null) { at = i; break } }
        assertTrue(at > 0, "no operation opened"); val id = a.tony.op!!.id; val entries = a.journal.entries("BTCUSDT", null)
        val j = TonyJournal(); assertTrue(j.restore(a.journal.save())); val b = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, journal = j, clock = { c1[0] }); assertTrue(b.restore(a.save()))
        assertEquals(id, b.tony.op?.id)
        c1[0] = cs[at + 1].openTime + 60_000; val v = b.onCandles(cs.subList(at + 1 - w + 1, at + 2), true, TonyHealth(), 0L)
        assertTrue(v.said.none { it.comm == TonyComm.ENTRADA && it.opId == id }); assertTrue(b.journal.entries("BTCUSDT", null) - entries <= 1)
        assertEquals(TonyRiskConfig(dailyLoss = 80.0, maxSpread = 9.0, paused = true), TonyRiskConfig.parse(TonyRiskConfig(dailyLoss = 80.0, maxSpread = 9.0, paused = true).save()))
    }

    @Test fun `gold runs on neutral models with no measured record`() {
        val g = cs.map { it.copy(open = it.open / 40, high = it.high / 40, low = it.low / 40, close = it.close / 40, volume = Double.NaN, takerBuy = Double.NaN, perpClose = Double.NaN) }
        val clock = longArrayOf(0); val core = TonyCore(Instrument.XAUUSD, TonyProfile.MODERADO, clock = { clock[0] }); var v: TonyCoreView? = null
        for (i in w until 600) { clock[0] = g[i].openTime + 60_000; v = core.onCandles(g.subList(i - w + 1, i + 1), true, TonyHealth(), 0L) }
        assertNotNull(v!!.tony); assertNull(v.superView); assertNull(TonyRecord.of("XAUUSD", TonyProfile.MODERADO)); assertTrue("Tony" !in core.down)
        v.tony!!.scanner?.plan?.targets?.forEach { assertNull(it.freq) }
    }
}
