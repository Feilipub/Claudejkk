package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Scalp30Test {
    private val t0 = 1_780_272_000_000L
    /** A model in which only "Impulso 30 s" weighs and is followed, and "Fluxo 30 s" is faded with a smaller weight. */
    private val model = Scalp30Model(mapOf("MOM30" to S30Stat(1, 3.0, doubleArrayOf(1000.0, 0.53, 1000.0, 0.51)), "FLOW30" to S30Stat(-1, 1.0, doubleArrayOf(1000.0, 0.51, 1000.0, 0.5))), 1.5, 3.5, "teste", "escolha", 6.4, 2,
        List(3) { doubleArrayOf(100.0, 0.5, 0.0, 100.0, 0.5, 0.0) }, doubleArrayOf(300.0, 0.5, 0.0, 300.0, 0.5, 0.0), emptyMap(), 20.0, doubleArrayOf(0.5, 0.0), "")
    private fun price(i: Int, turn: Int = Int.MAX_VALUE) = if (i <= turn) 60_000.0 + i else 60_000.0 + turn - (i - turn)
    private fun feed(d: Scalp30Desk, from: Int, to: Int, turn: Int = Int.MAX_VALUE, buy: Double = 0.5) { for (i in from until to) d.onSecond(Sec(t0 + i * 1000L, price(i, turn), 2.0, 2.0 * buy)) }
    private fun secs(n: Int, buy: Double = 0.5, p: (Int) -> Double) = List(n) { Sec(t0 + it * 1000L, p(it), 2.0, 2.0 * buy) }

    @Test fun everySpecialistHasAUniqueIdAndADocumentedReading() {
        assertTrue(Scalp30.SPECS.size >= 30); assertEquals(Scalp30.SPECS.size, Scalp30.SPECS.map { it.id }.toSet().size); assertEquals(Scalp30.SPECS.size, Scalp30.SPECS.map { it.name }.toSet().size)
        for (s in Scalp30.SPECS) assertTrue(s.text.length > 15 && s.group.isNotEmpty(), s.id)
    }
    @Test fun theCallIsTheWeightedSideNotAHeadCount() {
        // price rising: almost every specialist reads "up", but only two weigh; the followed one (3) beats the faded one (1 on the sell side when buyers dominate)
        val s = Scalp30.signal(secs(400, 0.9) { 60_000.0 + it }, t0 + 360_000, model)
        assertEquals(1, s.dir); assertEquals(2.0, s.score, 1e-9); assertEquals(1, s.tier); assertEquals(1, s.forIt); assertEquals(1, s.against)
        assertEquals(Scalp30.SPECS.size, s.votes.size); assertTrue(s.votes.count { it.weight > 0 } == 2)
        val onlyFade = Scalp30Model(mapOf("FLOW30" to S30Stat(-1, 1.0, DoubleArray(4))), 0.5, 0.9, "", "", 6.4, 2, model.tiers, model.all, emptyMap(), 20.0, doubleArrayOf(0.5, 0.0), "")
        assertEquals(-1, Scalp30.signal(secs(400, 0.9) { 60_000.0 + it }, t0 + 360_000, onlyFade).dir)
    }
    @Test fun withoutAMeasuredEdgeThereIsNoSide() {
        val empty = Scalp30Model(emptyMap(), 1.0, 2.0, "", "", 6.4, 2, model.tiers, model.all, emptyMap(), 20.0, doubleArrayOf(0.5, 0.0), "")
        val s = Scalp30.signal(secs(400) { 60_000.0 + it }, t0 + 360_000, empty); assertEquals(0, s.dir); assertTrue(s.note.contains("nenhum especialista"))
    }
    @Test fun secondsAfterTheCloseAreNeverRead() {
        val base = secs(360) { 60_000.0 + it }; val future = List(60) { Sec(t0 + (360 + it) * 1000L, 1.0, 9.0, 0.0) }
        val a = Scalp30.signal(base, t0 + 360_000, model); val b = Scalp30.signal(base + future, t0 + 360_000, model)
        assertEquals(a.dir, b.dir); assertEquals(a.score, b.score); assertEquals(a.price, b.price); assertEquals(a.votes.map { it.raw }, b.votes.map { it.raw })
    }
    @Test fun tooFewSecondsMeansNoCall() { val s = Scalp30.signal(secs(100) { 60_000.0 + it }, t0 + 100_000, model); assertEquals(0, s.dir); assertTrue(s.note.startsWith("dados insuficientes")) }
    @Test fun oneCallPerMinuteSettledThirtySecondsAfterTheEntry() {
        val d = Scalp30Desk(model, 2); feed(d, 0, 360); var v = d.tick(t0 + 360_100)
        assertNotNull(d.fresh); assertEquals(1, v.signal!!.dir); assertEquals(1, v.records.size); v = d.tick(t0 + 360_500); assertNull(d.fresh); assertEquals(1, v.records.size)
        feed(d, 360, 380); v = d.tick(t0 + 380_000); assertTrue(!v.records[0].done); assertNotNull(v.active)
        feed(d, 380, 393); v = d.tick(t0 + 393_000); val r = v.records[0]
        assertTrue(r.done); assertEquals(price(361), r.entry, 1e-9); assertEquals(price(391), r.exit, 1e-9); assertEquals(30.0, r.gross, 1e-9); assertEquals(1, v.live.wins); assertEquals(30.0, v.live.gross, 1e-9)
        val mom = v.specs.first { it.spec.id == "MOM30" }; assertEquals(1, mom.wins); assertEquals(0, mom.losses)
    }
    @Test fun aLosingCallIsCountedAsALossWithItsMove() {
        val d = Scalp30Desk(model, 2); feed(d, 0, 400, 359); d.tick(t0 + 360_100); val v = d.tick(t0 + 400_000)
        assertEquals(1, v.live.losses); assertTrue(v.live.gross < 0); assertEquals(1, v.specs.first { it.spec.id == "MOM30" }.losses)
    }
    @Test fun theUserEntryIsSettledFromTheTap() {
        val d = Scalp30Desk(model, 2); feed(d, 0, 365); d.tick(t0 + 360_100); assertTrue(d.userEntered(t0 + 365_000)); assertTrue(!d.userEntered(t0 + 366_000))
        feed(d, 365, 400); val v = d.tick(t0 + 400_000); assertEquals(1, v.liveUser.wins); assertEquals(30.0, v.records[0].userGross, 1e-9)
    }
    @Test fun startingInTheMiddleOfAMinuteWaitsForTheNextClose() { val d = Scalp30Desk(model, 2); feed(d, 0, 380); val v = d.tick(t0 + 380_000); assertNull(d.fresh); assertEquals(0, v.records.size) }
    @Test fun aCallWithoutPricesAfterwardsIsNotCounted() { val d = Scalp30Desk(model, 2); feed(d, 0, 360); d.tick(t0 + 360_100); val v = d.tick(t0 + 420_000 + 40_000); assertTrue(v.records.last().done); assertEquals(0, v.live.all) }
    @Test fun historyAndSpecialistCountsSurviveSaveAndRestore() {
        val d = Scalp30Desk(model, 2); feed(d, 0, 400); d.tick(t0 + 360_100); d.tick(t0 + 400_000)
        val e = Scalp30Desk(model, 2); e.restore(d.save()); val v = e.view(t0 + 400_000)
        assertEquals(1, v.records.size); assertEquals(1, v.live.wins); assertEquals(1, v.specs.first { it.spec.id == "MOM30" }.wins)
    }
    @Test fun theGeneratedModelIsCoherentAndItsVerdictHonest() {
        val m = Scalp30Stats.model ?: return
        for ((id, st) in m.specs) { assertTrue(id in Scalp30.BY_ID, id); assertTrue(st.orient == 1 || st.orient == -1); assertTrue(st.weight >= 0.0) }
        assertTrue(m.cut2 >= m.cut1); if (m.all[5] < m.cost) assertTrue(m.verdict.contains("NÃO paga") || m.verdict.contains("Não há vantagem"))
    }
    @Test fun theM5DeskSpeaksOncePerFiveMinuteCandleAndHoldsOneCandle() {
        val m5 = Scalp30Model(model.specs, 1.5, 3.5, "", "", 6.4, 1, model.tiers, model.all, emptyMap(), 80.0, doubleArrayOf(0.5, 0.0), "", 5, 300)
        val d = Scalp30Desk(m5, 2); val t5 = t0 / 300_000 * 300_000; fun s(i: Int) = Sec(t5 + i * 1000L, 60_000.0 + i, 2.0, 1.0)
        for (i in 0 until 1800) d.onSecond(s(i)); var v = d.tick(t5 + 1_800_100); assertNotNull(d.fresh); assertEquals(1, v.signal!!.dir); assertEquals(t5 + 2_100_000, v.nextAt); assertEquals(60_000L, v.enterMs)
        for (i in 1800 until 1870) d.onSecond(s(i)); v = d.tick(t5 + 1_860_100); assertNull(d.fresh); assertEquals(1, v.records.size); assertTrue(!v.records[0].done)
        for (i in 1870 until 2110) d.onSecond(s(i)); v = d.tick(t5 + 2_102_100); assertTrue(v.records.last().done); assertEquals(300.0, v.records.last().gross, 1e-9); assertEquals(2, v.records.size)
    }
    @Test fun theM5ReadingAggregatesSecondsIntoFiveSecondBarsWithoutReadingAhead() {
        val m5 = Scalp30Model(model.specs, 1.5, 3.5, "", "", 6.4, 1, model.tiers, model.all, emptyMap(), 80.0, doubleArrayOf(0.5, 0.0), "", 5, 300); val t5 = t0 / 300_000 * 300_000
        val base = List(1800) { Sec(t5 + it * 1000L, 60_000.0 + it, 2.0, 1.0) }; val future = List(30) { Sec(t5 + (1800 + it) * 1000L, 1.0, 9.0, 0.0) }
        val a = Scalp30.signal(base, t5 + 1_800_000, m5); val b = Scalp30.signal(base + future, t5 + 1_800_000, m5)
        assertEquals(1, a.dir); assertEquals(60_000.0 + 1799, a.price, 1e-9); assertEquals(a.score, b.score); assertEquals(a.price, b.price)
        ScalpM5Stats.model?.let { assertEquals(5, it.unit); assertEquals(300, it.holdSec); assertTrue(it.verdict.contains("NÃO paga")) }
    }
}
