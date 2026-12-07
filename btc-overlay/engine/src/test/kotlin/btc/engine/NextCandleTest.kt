package btc.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** NEXT CANDLE: features without look-ahead, models that parse back to themselves, shares that add to one, forecasts frozen before the candle they predict. */
class NextCandleTest {
    private val cs = Fixtures.withFlow(Fixtures.wave(400)); private val pack get() = NextCandleBtc.pack

    @Test fun featuresUseOnlyTheWindowAndNothingAfterTheCandle() {
        assertNull(NcFeatures.of(cs, NcFeatures.WINDOW - 2)); val full = assertNotNull(NcFeatures.of(cs, 300)); assertEquals(NcFeatures.N, full.size)
        val cut = assertNotNull(NcFeatures.of(cs.subList(300 - NcFeatures.WINDOW + 1, 301), NcFeatures.WINDOW - 1))
        for (k in full.indices) assertEquals(full[k], cut[k], 1e-9, NcFeatures.names[k])
        val changed = cs.toMutableList(); changed[301] = changed[301].copy(close = changed[301].close + 500, high = changed[301].high + 500)
        assertTrue(full.contentEquals(NcFeatures.of(changed, 300)!!), "the next candle does not enter the features of this one")
    }

    @Test fun theLabelIsNeutralUnderATenthOfTheAtr() {
        val k = cs[300]; fun c(body: Double) = k.copy(open = 100.0, close = 100.0 + body, high = 101.0 + abs(body), low = 99.0 - abs(body))
        assertEquals(0, NcFeatures.label(c(0.9), 10.0)); assertEquals(1, NcFeatures.label(c(1.1), 10.0)); assertEquals(-1, NcFeatures.label(c(-1.1), 10.0))
    }

    @Test fun theShippedPackIsTrainedAndSurvivesItsOwnTextForm() {
        val p = pack; assertTrue(p.trained && p.models.size == 9 && p.stackW.size == 9 && p.symbol == "BTCUSDT")
        assertEquals(listOf("Regressão logística", "Gradient Boosting", "Random Forest", "Markov", "Momentum", "Reversão à média", "Regime de volatilidade", "Sequência de velas", "Bayes"), p.models.map { it.name })
        val again = NcPack.parse(p.text()); val x = NcFeatures.of(cs, 320)!!
        for (m in p.models.indices) { val a = p.models[m].p(x); assertTrue(a in 0.0..1.0); assertEquals(a, again.models[m].p(x), 1e-4, p.models[m].name) }
        assertEquals(p.neutral.p(x), again.neutral.p(x), 1e-4)
    }

    @Test fun sharesAddToOneAndTheCallIsTheLargestShare() {
        val nc = NextCandle(pack)
        for (i in 100 until 399 step 13) { val f = assertNotNull(nc.forecast(cs, i, 1.0, cs[i].openTime + 60_000, 0, NcStage.FINAL))
            assertEquals(1.0, f.up + f.down + f.neutral, 1e-9); assertTrue(f.up >= 0 && f.down >= 0 && f.neutral >= 0 && f.agree in 0..9 && f.votes.size == 9)
            val top = maxOf(f.up, f.down, f.neutral); assertEquals(top, if (f.call > 0) f.up else if (f.call < 0) f.down else f.neutral, 1e-12)
            assertTrue(f.confidence in listOf("BAIXA", "MODERADA", "ALTA")); if (!f.bodyLow.isNaN()) assertTrue(f.bodyLow <= f.bodyHigh && f.rangeLow <= f.rangeHigh) }
    }

    @Test fun theForecastIsFrozenBeforeTheCandleOpensAndSettledWhenItCloses() {
        val nc = NextCandle(pack); val t0 = cs[0].openTime
        // candle 200 forming: early, live and final forecasts all aim at candle 201
        val part = cs.subList(0, 201); val a = nc.update(part, false, cs[200].openTime + 10_000)!!; val b = nc.update(part, false, cs[200].openTime + 40_000)!!; val c = nc.update(part, false, cs[200].openTime + 58_000)!!
        assertEquals(listOf(NcStage.EARLY, NcStage.LIVE, NcStage.FINAL), listOf(a.stage, b.stage, c.stage)); assertTrue(listOf(a, b, c).all { it.target == cs[201].openTime })
        assertTrue(nc.history.isEmpty())
        nc.update(cs.subList(0, 202), false, cs[201].openTime + 5_000)          // 201 opened: the forecast made at second 58 is the frozen one
        nc.update(cs.subList(0, 203), false, cs[202].openTime + 5_000)          // 201 closed: settled
        val s = nc.history.single(); assertEquals(cs[201].openTime, s.f.target); assertEquals(c.up, s.f.up, 0.0); assertEquals(NcStage.FINAL, s.f.stage)
        assertEquals(NcFeatures.label(cs[201], NcFeatures.atr(cs, 200)), s.outcome); assertEquals(cs[201].open, s.open, 0.0); assertTrue(t0 < s.f.made && s.f.made < s.f.target)
    }

    @Test fun aGapInTheCandlesDropsTheFrozenForecastInsteadOfSettlingItOnTheWrongCandle() {
        val nc = NextCandle(pack); nc.update(cs.subList(0, 201), false, cs[200].openTime + 58_000); nc.update(cs.subList(0, 202), false, cs[201].openTime + 5_000)
        val gap = cs.subList(0, 202) + cs.subList(205, 208); nc.update(gap, false, cs[207].openTime + 5_000); assertTrue(nc.history.isEmpty())
    }

    @Test fun anAssetWithoutALabLearnsOnTheDeviceAndSaysSo() {
        val blank = NcPack.blank("XAUUSD"); assertTrue(!blank.trained && blank.models.all { it.samples == 0 }); val nc = NextCandle(blank)
        val f0 = nc.forecast(cs, 200, 1.0, 0, 0, NcStage.FINAL)!!; assertEquals("CALIBRANDO", f0.confidence); assertTrue("Sem laboratório" in f0.note); assertTrue(f0.bodyLow.isNaN())
        assertEquals(0.5, f0.up / (f0.up + f0.down), 1e-9, "no evidence yet: one half")
        nc.warm(cs); assertTrue(blank.models.all { it.samples > 100 }); assertTrue(pack.models.filterIsInstance<NcTable>().all { it.samples > 1000 })
        val before = pack.models.map { it.samples }; NextCandle(pack).warm(cs); assertEquals(before, pack.models.map { it.samples }, "a trained pack stays as the lab tested it")
    }

    @Test fun dynamicWeightsReactToRecentLossAndStayBounded() {
        val nc = NextCandle(pack); val n = pack.models.size; assertEquals(1.0, nc.factor(0), 0.0)
        repeat(100) { nc.observe(DoubleArray(n) { k -> if (k == 0) 0.8 else 0.2 }, true) }
        if (pack.dynamic) { assertTrue(nc.factor(0) > 1.0 && nc.factor(1) < 1.0); assertTrue((0 until n).all { nc.factor(it) in 0.5..1.5 }) } else assertEquals(1.0, nc.factor(0), 0.0)
    }

    @Test fun theLabStatisticsAreInternallyConsistent() {
        val cm = NextCandleBtc.confusion; assertEquals(3, cm.size); assertTrue(cm.sumOf { it.sum() } > 50_000)
        assertTrue(NextCandleBtc.dirAcc in 0.4..0.7 && NextCandleBtc.dirSe > 0 && NextCandleBtc.lines.isNotEmpty() && NextCandleBtc.byModel.size == 9)
        assertEquals(NextCandleBtc.useful, NextCandleBtc.dirAcc - NextCandleBtc.bench > 2 * NextCandleBtc.dirSe && NextCandleBtc.useful, "useful only with more than 2 standard errors over the best benchmark")
        for (r in NextCandleBtc.calibration) assertTrue(r[0] in 0.0..1.0 && r[1] in 0.0..1.0)
    }
}

/** The standalone Oráculo station: data checks, the event scan and the two brains over the same candles. */
class OracleStationTest {
    private val cs = Fixtures.withFlow(Fixtures.trend(330, 12.0))
    private fun now(i: Int, sec: Int = 30) = cs[i].openTime + sec * 1000L

    @Test fun badDataSuspendsTheForecastAndNamesTheProblem() {
        val ok = DataQuality.check(cs, false, now(329), true, false, 200); assertEquals(2, ok.grade)
        assertEquals(0, DataQuality.check(cs, false, now(329), false, false, 200).grade); assertEquals(0, DataQuality.check(cs, false, now(329), true, true, 200).grade)
        val gap = cs.subList(0, 300) + cs.subList(303, 330); val g = DataQuality.check(gap, false, now(329), true, false, 200); assertEquals(0, g.grade); assertTrue(g.problems.any { "lacuna" in it })
        val broken = cs.toMutableList(); broken[325] = broken[325].copy(high = broken[325].low - 1); assertTrue(DataQuality.check(broken, false, now(329), true, false, 200).problems.any { "OHLC" in it })
        assertTrue(DataQuality.check(cs, false, now(329) + 600_000, true, false, 200).problems.any { "sincronia" in it }); assertEquals(1, DataQuality.check(cs, false, now(329), true, false, 4000).grade)
        val st = OracleStation(Instrument.BTCUSDT, "teste", NextCandleBtc.pack); val (v, _) = st.update(gap, false, now(329), true, false, 200)
        assertNull(v.next); assertTrue("suspensa" in v.nextNote); assertEquals("AGUARDAR", v.signal.action); assertEquals(Opportunity.NONE, v.opportunity)
    }

    @Test fun theStationRunsBothBrainsOnEveryUpdateAndKeepsThemApart() {
        val st = OracleStation(Instrument.BTCUSDT, "teste", NextCandleBtc.pack, OracleLevel.ULTRA) { now(329) }; var ops = 0; var forecasts = 0
        for (i in 300..329) for (sec in listOf(10, 40, 58)) { val (v, _) = st.update(cs.subList(0, i + 1), false, now(i, sec), true, false, 150)
            assertEquals(2, v.quality.grade); assertNotNull(v.scalp); val f = assertNotNull(v.next); forecasts++; assertEquals(cs[i].openTime + 60_000, f.target)
            assertTrue(v.events.any { it.name == "Estrutura de curto prazo" } && v.events.all { it.forming }); assertTrue(v.reversalScore in 0..100 && v.reversalBand.isNotEmpty())
            assertTrue(v.signal.action in listOf("ENTRAR NA COMPRA", "ENTRAR NA VENDA", "AGUARDAR", "POSSÍVEL REVERSÃO", "MOMENTUM FORTE", "PROTEGER RESULTADO", "SAIR DA OPERAÇÃO", "OPERAÇÃO INVALIDADA", "MANTER A COMPRA", "MANTER A VENDA"))
            if (v.scalp!!.op != null) { ops++; assertTrue(v.opportunity == Opportunity.ACTIVE || v.opportunity == Opportunity.HIGH); assertTrue(!v.signal.stop.isNaN() && v.signal.targets.isNotEmpty()) } }
        assertEquals(90, forecasts); assertTrue(st.next.settledCount >= 27, "one settled forecast per closed candle")
        assertTrue(st.next.history.all { it.f.stage == NcStage.FINAL }, "what is settled is the last forecast before the open")
    }

    @Test fun reversalBandsFollowTheWrittenLimits() {
        assertEquals("reversão pouco provável", ReversalScore.band(29)); assertEquals("atenção", ReversalScore.band(30)); assertEquals("reversão em desenvolvimento", ReversalScore.band(50))
        assertEquals("forte evidência", ReversalScore.band(70)); assertEquals("evidência muito elevada", ReversalScore.band(85))
    }
}

class GuidedScalpTest {
    private fun candles(n: Int): List<Candle> { val l = ArrayList<Candle>(); var px = 1000.0; for (i in 0 until n) { val o = px; px += if (i % 7 < 4) 2.0 else -1.5; l += Candle(i * 60_000L, o, maxOf(o, px) + 1, minOf(o, px) - 1, px, 10.0, 100.0, 5.0) }; return l }
    private fun fc(up: Double, target: Long) = NcForecast("T", target, 0, NcStage.FINAL, up * 0.9, (1 - up) * 0.9, 0.1, if (up > 0.5) 1 else -1, "ALTA", false, 0.0, 5, emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0, "", "", "", "", DoubleArray(0), true, "")
    private val pack = NextCandleBtc.pack

    @Test fun `enters on a strong forecast and leaves when the forecast turns, paying the cost once`() {
        val c = candles(80); val g = GuidedScalp(pack, GuideRule(0.05, 0, 0.0, 30), 1.0)
        g.onClose(c.subList(0, 70), fc(0.52, c[70].openTime), OracleLevel.AGRESSIVO); assertEquals(0, g.view(0.0).dir)
        g.onClose(c.subList(0, 71), fc(0.60, c[71].openTime), OracleLevel.AGRESSIVO); assertEquals(1, g.event); assertEquals(c[70].close, g.view(0.0).entry)
        g.onClose(c.subList(0, 72), fc(0.51, c[72].openTime), OracleLevel.AGRESSIVO); assertEquals(1, g.view(0.0).dir)
        g.onClose(c.subList(0, 73), fc(0.49, c[73].openTime), OracleLevel.AGRESSIVO); assertEquals(-1, g.event)
        val t = g.drain().single(); assertEquals(c[72].close - c[70].close - 1.0, t.net, 1e-9); assertEquals(2, t.bars); assertEquals("PREVISAO", t.why)
    }
    @Test fun `the same closed candle is read once and a missing forecast closes the operation`() {
        val c = candles(80); val g = GuidedScalp(pack, GuideRule(0.05, 1, 0.0, 30), 0.0)
        g.onClose(c.subList(0, 71), fc(0.30, c[71].openTime), OracleLevel.AGRESSIVO); g.onClose(c.subList(0, 71), fc(0.30, c[71].openTime), OracleLevel.AGRESSIVO)
        assertEquals(-1, g.view(0.0).dir); assertEquals(0, g.view(0.0).bars)
        g.onClose(c.subList(0, 72), fc(0.502, c[72].openTime), OracleLevel.AGRESSIVO); assertEquals(-1, g.view(0.0).dir)          // rule B: a weak opposite forecast does not close
        g.onClose(c.subList(0, 73), null, OracleLevel.AGRESSIVO); assertEquals(0, g.view(0.0).dir); assertEquals("SEM PREVISÃO", g.drain().single().why)
    }
    @Test fun `with a long model the entry needs its agreement and the exit waits for both to turn`() {
        val c = candles(80); val x = NcFeatures.of(c, 70)!!; val leafUp = NcTrees("", "", 1, intArrayOf(-1), doubleArrayOf(0.0), doubleArrayOf(2.0, 2.0), true, 0.0)          // always says up (0.88)
        fun f(up: Double, t: Long) = NcForecast("T", t, 0, NcStage.FINAL, up * 0.9, (1 - up) * 0.9, 0.1, if (up > 0.5) 1 else -1, "ALTA", false, 0.0, 5, emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0, "", "", "", "", x, true, "")
        val g = GuidedScalp(pack, GuideRule(0.05, 2, 0.0, 60, leafUp, 0.2), 0.0)
        g.onClose(c.subList(0, 71), f(0.30, c[71].openTime), OracleLevel.AGRESSIVO); assertEquals(0, g.view(0.0).dir)          // strong sell, long model says up: no entry
        g.onClose(c.subList(0, 72), f(0.70, c[72].openTime), OracleLevel.AGRESSIVO); assertEquals(1, g.view(0.0).dir)
        g.onClose(c.subList(0, 73), f(0.30, c[73].openTime), OracleLevel.AGRESSIVO); assertEquals(1, g.view(0.0).dir)          // forecast turned, long model did not: stays
    }
}
