package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The panel's fast exit on hand-built price sequences. Times are in ms; one tick per second unless said otherwise. */
class PanelExitTest {
    private val give = FastExitConfig(exit = true, warn = true, mfeAtr = 1.0, backShare = 0.5)
    private fun buy(c: FastExitConfig, entry: Double = 100.0, atr: Double = 10.0) = FastExit(c, 1, entry, atr, entryBar = 0)
    /** Feeds [prices] one second apart inside candle 1 and returns what each tick produced. */
    private fun feed(t: FastExit, prices: List<Double>, from: Long = 0) = prices.mapIndexed { k, p -> t.tick(from + k * 1000L, 1, p) }

    @Test fun givebackWarnsFirstThenFiresOnceWithNumbersFromPricesSeen() {
        val t = buy(give); val ev = feed(t, listOf(105.0, 112.0, 110.0, 107.0, 105.9, 100.0, 90.0))
        assertNull(ev[0]); assertNull(ev[1]); assertNull(ev[2], "2 of 12 given back is below the warning share")
        val w = ev[3]!!; assertFalse(w.hard); assertEquals("Operação devolvendo: 42% do melhor ponto (112,00)", w.text)
        val h = ev[4]!!; assertTrue(h.hard); assertEquals(FastExitRule.DEVOLUCAO, h.rule); assertEquals(112.0, h.peak); assertEquals(6.1, h.back, 1e-9)
        assertEquals("Saída rápida: devolveu 51% do melhor ponto (112,00)", h.text)
        assertTrue(t.fired); assertNull(ev[5]); assertNull(ev[6], "the hard exit fires once per operation")
    }

    @Test fun givebackNeedsTheFavourableMoveFirstAndWorksForASell() {
        assertTrue(feed(buy(give), listOf(104.0, 99.0, 95.0, 80.0)).all { it == null }, "never 1 ATR in favour: the giveback is not armed")
        val s = FastExit(give, -1, 100.0, 10.0, 0); val ev = listOf(88.0, 92.0, 94.5).mapIndexed { k, p -> s.tick(k * 1000L, 1, p) }
        assertNull(ev[0]); assertFalse(ev[1]!!.hard); assertTrue(ev[2]!!.hard); assertEquals(88.0, ev[2]!!.peak)
        val k = FastExit(FastExitConfig(exit = true, mfeAtr = 1.0, backAtr = 0.5), 1, 100.0, 10.0, 0)
        assertNull(k.tick(0, 1, 120.0)); assertFalse(k.tick(1000, 1, 116.5)!!.hard); assertTrue(k.tick(2000, 1, 115.0)!!.hard, "the ATR form: 0.5 ATR behind the best point")
    }

    @Test fun adverseSpeedLooksOnlyAtTheLastSeconds() {
        val c = FastExitConfig(exit = true, speedAtr = 1.0, speedSeconds = 60)
        val t = buy(c); assertNull(t.tick(0, 1, 100.0)); assertNull(t.tick(10_000, 1, 101.0))
        val h = t.tick(20_000, 1, 90.5)!!; assertTrue(h.hard); assertEquals(FastExitRule.VELOCIDADE, h.rule); assertEquals("Saída rápida: caiu 10,5 em 10 s contra a operação", h.text)
        // the same fall spread over two minutes is not speed: the old price has left the window
        val slow = buy(c); assertNull(slow.tick(0, 1, 101.0)); assertNull(slow.tick(120_000, 3, 90.5)); assertFalse(slow.fired)
    }

    @Test fun theScreenshotCaseARejectionWickInsideTheSameCandle() {
        // bought at 50,753.10; the forming candle trades up to 50,844 and is back at 50,771 within the minute
        val t = FastExit(FastExitConfig(exit = true, wickAtr = 1.0), 1, 50_753.10, 40.0, entryBar = 10)
        assertNull(t.tick(0, 14, 50_800.0, hi = 50_800.0, lo = 50_790.0)); assertNull(t.tick(5_000, 14, 50_844.0, hi = 50_844.0, lo = 50_790.0))
        val w = t.tick(8_000, 14, 50_815.0, hi = 50_844.0, lo = 50_790.0)!!; assertFalse(w.hard, "29 behind the new high: warning tier (0.6 of 40)")
        val h = t.tick(12_000, 14, 50_771.0, hi = 50_844.0, lo = 50_771.0)!!
        assertTrue(h.hard); assertEquals(FastExitRule.PAVIO, h.rule); assertEquals("Saída rápida: pavio de 73,0 após nova máxima (50.844)", h.text)
        assertTrue(h.text.length <= 60, "two lines of the small panel")
        // a high the tracker was only told about (trades between two updates) counts as well
        val gap = FastExit(FastExitConfig(exit = true, wickAtr = 1.0), 1, 50_753.10, 40.0, 10)
        assertTrue(gap.tick(0, 14, 50_771.0, hi = 50_844.0, lo = 50_771.0)!!.hard)
        // the same pullback in a candle that made no new best point is not a rejection wick
        val old = FastExit(FastExitConfig(exit = true, wickAtr = 1.0), 1, 50_753.10, 40.0, 10, best = 50_900.0)
        assertNull(old.tick(0, 14, 50_771.0, hi = 50_844.0, lo = 50_771.0))
    }

    @Test fun latePricesAreNeverJudged() {
        val t = buy(give); assertNull(t.tick(0, 1, 112.0))
        assertNull(t.tick(10_000, 1, 90.0, priceAt = 5_000), "a price received 5 s ago cannot close the operation"); assertFalse(t.fired)
        assertNull(t.tick(-1, 1, 90.0), "time never runs backwards")
        assertTrue(t.tick(11_000, 1, 104.0)!!.hard, "a fresh price is judged normally")
    }

    @Test fun warningOnlyModeNeverClosesAndOffMeansNothing() {
        val t = buy(give.copy(exit = false)); val ev = feed(t, listOf(112.0, 107.0, 101.0, 100.0))
        assertTrue(ev.drop(1).all { it != null && !it.hard }); assertFalse(t.fired)
        assertTrue(feed(buy(give.copy(exit = false, warn = false)), listOf(112.0, 100.0)).all { it == null })
        assertFalse(FastExitConfig(exit = true).active, "no threshold, no rule")
    }

    private val cfg = EngineConfig(); private val inst = Instrument.BTCUSDT
    private val wide = ScalpConfig(Sensitivity.AGRESSIVO, trailAtr = 6.0, maxBars = 200)
    private val wick = FastExitConfig(exit = true, warn = true, wickAtr = 1.0)

    /** A desk holding a buy that is at least one candle old; returns it with the number of closed candles fed. */
    private fun deskInBuy(sc: ScalpConfig, cs: List<Candle>): Pair<ScalpDesk, Int> {
        val desk = ScalpDesk(inst, cfg, sc); var k = ScalpDesk.MIN_CANDLES
        while (k < 240) { desk.update(cs.take(k), true); val p = desk.state.pos; if (p != null && p.dir > 0 && cs[k - 1].openTime / 60_000 > p.entryBar) break; k++ }
        assertTrue(desk.state.pos?.dir == 1, "the fixture must open a buy"); return desk to k
    }
    /** The next candle while still open: a new high 5 ATR up, price back near the open. */
    private fun rejected(cs: List<Candle>, k: Int, atr: Double) = cs[k].let { it.copy(high = it.open + 5 * atr, close = it.open + 0.5 * atr, low = it.open - 2) }

    @Test fun deskClosesInsideTheCandleRaisesTheExitAndDoesNotReenterTheSameSide() {
        val cs = Fixtures.withFlow(Fixtures.trend(260, 6.0)); val (desk, k) = deskInBuy(wide.copy(fastExit = wick), cs); val p = desk.state.pos!!
        val forming = rejected(cs, k, p.atr0); val bar = forming.openTime / 60_000
        val quiet = desk.update(cs.take(k) + cs[k].copy(high = cs[k].open + 0.2 * p.atr0, close = cs[k].open + 0.1 * p.atr0), false, nowMs = forming.openTime + 5_000)
        assertTrue(quiet.trades.isEmpty()); assertNotNull(desk.state.pos); assertEquals("", quiet.signal.fastWarn)
        val u = desk.update(cs.take(k) + forming, false, nowMs = forming.openTime + 20_000)
        val t = u.trades.single(); assertTrue(t.reason.startsWith("Saída rápida: pavio de")); assertEquals(forming.close, t.exit); assertEquals((forming.close - p.entry) - inst.defaultCost, t.pnlNet, 1e-9)
        assertNull(desk.state.pos); assertTrue(u.signal.exit); assertNull(u.signal.pos); assertEquals(t.reason, u.signal.exitWhy); assertEquals(ScalpState.AGUARDAR, u.signal.state)
        assertEquals(1, desk.state.blockDir); assertEquals(bar + wick.blockBars, desk.state.blockUntil)
        assertTrue(desk.update(cs.take(k) + forming, false, nowMs = forming.openTime + 21_000).trades.isEmpty(), "one exit per operation")
        // the trend goes on (the same evidence): the buy side stays shut for the blocked candles
        for (j in k + 1..k + 1 + wick.blockBars) { val up = desk.update(cs.take(j), true); assertFalse(up.opened && desk.state.pos?.dir == 1, "no same-side re-entry at candle ${j - k}"); assertEquals(0, maxOf(0, up.signal.early)) }
        // the exit alert is the panel's ordinary SAIA DA OPERAÇÃO
        val al = AlertEngine(); al.update(AlertSnapshot("BTCUSDT", 0, ScalpState.COMPRA)); val fired = al.update(AlertSnapshot("BTCUSDT", 1, ScalpState.AGUARDAR, exit = true, detail = t.reason))
        assertEquals(AlertType.SAIDA, fired.single().type); assertTrue(t.reason in fired.single().text)
    }

    @Test fun theBlockShutsOnlyTheSameSideAndOnlyForItsCandles() {
        val cs = Fixtures.withFlow(Fixtures.trend(260, 6.0)); val f = Features(Series(cs), Indicators.all()); val times = LongArray(cs.size) { cs[it].openTime }
        val i = (LiveEngine.WARMUP until cs.size).first { ScalpEngine.step(ScalpStateData(), f, it, times, cfg, wide, inst, detail = false).opened }; val bar = times[i] / 60_000
        fun opens(st: ScalpStateData) = ScalpEngine.step(st, f, i, times, cfg, wide, inst, detail = false)
        assertEquals(1, opens(ScalpStateData()).trigger)
        assertFalse(opens(ScalpStateData(blockDir = 1, blockUntil = bar)).opened, "same side, same evidence: blocked")
        assertTrue(opens(ScalpStateData(blockDir = 1, blockUntil = bar - 1)).opened, "the block has ended")
        assertTrue(opens(ScalpStateData(blockDir = -1, blockUntil = bar)).opened, "the other side is never blocked")
        assertEquals(0, ScalpEngine.step(ScalpStateData(blockDir = 1, blockUntil = bar), f, i, times, cfg, wide, inst, commit = false).signal!!.early, "nor announced as forming")
    }

    @Test fun deskNeverExitsOnLateDataAndWarningOnlyKeepsTheOperation() {
        val cs = Fixtures.withFlow(Fixtures.trend(260, 6.0)); val (desk, k) = deskInBuy(wide.copy(fastExit = wick), cs); val forming = rejected(cs, k, desk.state.pos!!.atr0); val now = forming.openTime + 20_000
        assertTrue(desk.update(cs.take(k) + forming, false, stale = true, nowMs = now).trades.isEmpty()); assertNotNull(desk.state.pos)
        assertTrue(desk.update(cs.take(k) + forming, false, nowMs = now, priceMs = now - 10_000).trades.isEmpty(), "the last price is 10 s old"); assertNotNull(desk.state.pos)
        assertEquals(1, desk.update(cs.take(k) + forming, false, nowMs = now + 1000, priceMs = now + 900).trades.size)
        val (soft, k2) = deskInBuy(wide.copy(fastExit = wick.copy(exit = false)), cs)
        val u = soft.update(cs.take(k2) + rejected(cs, k2, soft.state.pos!!.atr0), false, nowMs = now)
        assertTrue(u.trades.isEmpty()); assertNotNull(soft.state.pos); assertTrue(u.signal.fastWarn.startsWith("Operação devolvendo: pavio de")); assertFalse(u.signal.exit)
        // switched off (the default): the desk behaves exactly as before
        val (plain, k3) = deskInBuy(wide, cs); val before = plain.state
        val v = plain.update(cs.take(k3) + rejected(cs, k3, before.pos!!.atr0), false, nowMs = now); assertTrue(v.trades.isEmpty()); assertEquals(before, plain.state); assertEquals("", v.signal.fastWarn)
    }

    @Test fun theWarningIsOneAlertOfTheLostStrengthKind() {
        val e = AlertEngine(); fun s(t: Long, w: String) = AlertSnapshot("BTCUSDT", t, ScalpState.COMPRA, warn = w)
        assertTrue(e.update(s(0, "")).isEmpty()); val a = e.update(s(1, "Operação devolvendo: 42% do melhor ponto (112,00)")).single()
        assertEquals(AlertType.PERDEU_FORCA, a.type); assertTrue("devolvendo" in a.text)
        assertTrue(e.update(s(2, "Operação devolvendo: 45% do melhor ponto (112,00)")).isEmpty(), "still the same warning"); assertTrue(e.update(s(3, "")).isEmpty())
    }
}
