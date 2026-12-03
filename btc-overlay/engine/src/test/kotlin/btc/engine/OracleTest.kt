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

    @Test fun theOracleSpeaksOnlyOnChangesAndCancelsABrokenProjection() {
        val u = live(up); val desk = OracleDesk(Instrument.BTCUSDT) { cfg }; val t = u.signal.time
        val (v1, m1) = desk.update(u.signal, u.panel, u.features, true, t)
        val cons = assertNotNull(v1.consensus); assertEquals(cons.dir != 0 || u.signal.pos != null, m1.isNotEmpty(), "a direction is announced once")
        if (m1.isEmpty()) return
        val p = assertNotNull(v1.projection); assertEquals(m1.last(), v1.headline); assertTrue("Invalida em" in m1.last().text); assertEquals(1, v1.targetTrail.size)
        assertTrue(desk.update(u.signal, u.panel, u.features, false, t + 1000).second.isEmpty(), "nothing changed = silence")
        assertTrue(desk.update(u.signal, u.panel, u.features, true, t + 2000).second.isEmpty())
        val broken = u.signal.copy(price = p.invalidation - p.dir * 1.0)
        val (v3, m3) = desk.update(broken, u.panel, u.features, false, t + 3000)
        assertEquals(OracleState.INVALIDADA, m3.single().state); assertNull(v3.projection); assertTrue(v3.history.size >= 2); assertEquals(m3.single(), v3.history.first())
        assertTrue(desk.update(broken, u.panel, u.features, true, t + 4000).second.isEmpty(), "no new projection the same way right after an invalidation")
    }

    @Test fun targetReachedAndInstrumentsAreNeverMixed() {
        val u = live(up); val btc = OracleDesk(Instrument.BTCUSDT) { cfg }; val gold = OracleDesk(Instrument.XAUUSD) { cfg }; val t = u.signal.time
        val (v, m) = btc.update(u.signal, u.panel, u.features, true, t)
        val (g, gm) = gold.update(u.signal.copy(symbol = "XAUUSD"), u.panel, u.features, true, t)
        assertNull(g.projection); assertTrue(g.unavailable.isNotEmpty()); assertTrue(gm.all { it.symbol == "XAUUSD" && "XAUUSD" in it.text }); assertTrue(m.all { it.symbol == "BTCUSDT" && it.text.startsWith("BTC:") })
        assertTrue(g.history.none { it.symbol == "BTCUSDT" }); assertTrue(v.history.none { it.symbol == "XAUUSD" })
        val p = v.projection ?: return
        val hit = btc.update(u.signal.copy(price = p.target + p.dir * 1.0), u.panel, u.features, false, t + 1000).second
        assertTrue(hit.single().text.contains("alcançado"))
        val blocked = btc.update(u.signal, null, null, false, t + 2000).first
        assertEquals(OracleState.ANALISANDO, blocked.state); assertNull(blocked.projection); assertTrue("indisponível" in blocked.unavailable)
    }

    @Test fun theFifteenNewSpecialistsExistAndExplainThemselves() {
        assertEquals(40, Specialists.COUNT); assertEquals(40, Specialists.titles.size); assertEquals(Specialists.titles.size, Specialists.titles.toSet().size)
        for (id in 26..40) assertTrue(Specialists.about.getValue(id).contains("Invalida") || id == 40)
        val p = Specialists.panel(RF.ctx(up), null); assertEquals(40, p.opinions.size)
        assertTrue(p.opinions.filter { it.id in 26..40 }.all { it.title == Specialists.titles[it.id - 1] && (it.available || it.reading.isNotEmpty()) })
        // gold has no volume or flow: the specialists that need them say so instead of voting
        val goldCtx = RF.ctx(Fixtures.trend(300, 8.0), Instrument.XAUUSD)
        assertTrue(Specialists.dirOf(34, goldCtx) == 2, "Buyers vs Sellers needs flow data")
    }
}
