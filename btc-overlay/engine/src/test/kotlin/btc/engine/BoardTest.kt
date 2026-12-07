package btc.engine

import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The board of 100 specialists: that the hundred exist and compute, that the forecast is frozen and settled by the rules, and that the shipped packs load. */
class BoardTest {
    private fun candles(n: Int, seed: Long = 3, t0: Long = 1_700_000_040_000L): List<Candle> { val r = java.util.Random(seed); var px = 50_000.0
        return List(n) { i -> val o = px; px += 12 * sin(i / 7.0) + r.nextGaussian() * 25; val hi = maxOf(o, px) + r.nextInt(15); val lo = minOf(o, px) - r.nextInt(15); val v = 5.0 + r.nextInt(20)
            Candle(t0 + i * 60_000L, o, hi, lo, px, v, 500.0, v * (0.5 + 0.2 * r.nextGaussian()).coerceIn(0.05, 0.95)) } }
    /** A pack whose every specialist says [p] whatever it reads, with equal weights: the fusion is then known in advance. */
    private fun pack(expiry: Int, p: Double, w: Double = 0.05) = HorizonPack(expiry, List(Board.N) { k -> val c = Board.specs[k].cats; if (c > 0) SpecTable(DoubleArray(0), Array(3) { DoubleArray(c) { p } }, IntArray(c) { 1000 }) else SpecTable(doubleArrayOf(0.0), Array(3) { DoubleArray(2) { p } }, IntArray(2) { 1000 }) },
        List(5) { NcLogit("m$it", "t", IntArray(0), DoubleArray(0), DoubleArray(0), DoubleArray(0), 0.3) }, DoubleArray(Board.N) { w }, 0.0, 1.0, 0.0, false, Array(4) { DoubleArray(25) { w } }, DoubleArray(4), 0.01, 0.03, 0.06)

    @Test fun `there are exactly 100 specialists, 25 per department, each with its own name, code and written method`() {
        assertEquals(100, Board.specs.size); for (d in 0..3) assertEquals(25, Board.specs.count { it.dept == d })
        assertEquals(100, Board.specs.map { it.name }.toSet().size); assertEquals(100, Board.specs.map { it.code }.toSet().size)
        assertTrue(Board.specs.all { it.method.length > 20 && it.vars.isNotEmpty() }); assertEquals(100, Board.specs.map { it.method }.toSet().size)
        assertEquals(5, Board.specs.count { it.kind == 1 }); assertEquals(3, Board.specs.count { it.kind == 2 }); assertEquals((0..4).toList(), Board.specs.filter { it.kind == 1 }.map { Board.slot(it.id) })
    }

    @Test fun `every measured specialist computes on candles, gives evidence somewhere and can also say it has none`() {
        val c = candles(4000); val seen = IntArray(Board.N); val nan = IntArray(Board.N); val distinct = Array(Board.N) { HashSet<Double>() }
        for (i in Cx.L until c.size) { val r = Board.read(Cx(c, i)); for (k in r.indices) { if (r[k].isNaN()) nan[k]++ else { seen[k]++; assertTrue(abs(r[k]) < 1e6, Board.specs[k].name); if (distinct[k].size < 5) distinct[k] += r[k] } } }
        for (s in Board.specs) if (s.kind == 0) { assertTrue(seen[s.id] > 0, "${s.code} ${s.name} never had evidence"); if (s.cats > 0) assertTrue(distinct[s.id].all { it >= 0 && it < s.cats && it == Math.rint(it) }, s.name) }
            else assertEquals(0, seen[s.id], "trained and derived specialists are filled by the pack, not by the candles")
        // conditional specialists really abstain: a breakout cannot be present on every candle
        assertTrue(nan[Board.specs.first { it.name == "Rompimentos" }.id] > 1000); assertTrue(nan[Board.specs.first { it.name == "Doji" }.id] > 1000)
        // and the readings are not copies of one another: no two measured specialists agree on every candle of a sample
        val smp = (Cx.L until c.size step 7).map { Board.read(Cx(c, it)) }
        for (a in 0 until Board.N) for (b in a + 1 until Board.N) { if (Board.specs[a].kind != 0 || Board.specs[b].kind != 0) continue; assertFalse(smp.all { it[a] == it[b] || (it[a].isNaN() && it[b].isNaN()) }, "${Board.specs[a].name} = ${Board.specs[b].name}") }
    }

    @Test fun `a reading uses only candles up to the one it is made on`() {
        val c = candles(600); val a = Board.read(Cx(c, 400)); val b = Board.read(Cx(c.subList(0, 401), 400))
        for (k in a.indices) assertTrue(a[k] == b[k] || (a[k].isNaN() && b[k].isNaN()), Board.specs[k].name)
    }

    @Test fun `a pack survives text and back, and the fusion is the weighted sum of the specialists' log-odds`() {
        val p = HorizonPack.parse(pack(2, 0.55).text()); assertEquals(2, p.expiry); assertEquals(Board.N, p.tables.size); assertEquals(5, p.models.size)
        val c = candles(400); val f = BoardEngine("X", listOf(p), null).forecast(c, 399, 1.0, c[399].openTime + 60_000, 0, NcStage.FINAL, 0, 0.83)!!
        // the measured specialists speak through their tables (0.55 here); the five trained models speak with their own chance, unbinned
        val pm = (ncSigmoid(0.3).toFloat().toDouble() - 0.5).toFloat().toDouble() + 0.5; val models = Board.specs.count { it.kind == 1 }; assertEquals(5, models)
        assertTrue(f.reports.filter { it.spec.kind == 1 }.all { abs(it.p - pm) < 1e-12 })
        val z = (f.active - models) * 0.05 * ncLogit(0.55) + models * 0.05 * ncLogit(pm); assertEquals(ncSigmoid(z), f.up, 1e-9); assertEquals(f.active, f.reports.count { it.side > 0 }); assertTrue(f.active in 60..100)
        assertEquals(100, f.agreement); assertTrue(f.reports.filter { it.side == 0 }.all { it.reading.isNaN() })
    }

    @Test fun `it always concludes a side and grades it, and the payout only marks whether it pays`() {
        val c = candles(400); fun call(p: Double, payout: Double) = BoardEngine("X", listOf(pack(1, p, 0.01)), null).forecast(c, 399, 1.0, 0, 0, NcStage.FINAL, 0, payout)!!
        // a weak edge is still a conclusion: green, graded FRACA, marked as not paying the payout
        val weak = call(0.52, 0.83); assertTrue(weak.up > 0.5 && weak.up < 1 / 1.83 + BoardEngine.MARGIN); assertEquals(1, weak.side); assertEquals("COMPRA", weak.callLabel); assertEquals("VERDE", weak.candleLabel)
        assertEquals(0, weak.call); assertFalse(weak.pays); assertEquals(BoardForecast.STRENGTH[weak.level], weak.strength)
        val strong = call(0.60, 0.83); assertTrue(strong.up > 1 / 1.83 + BoardEngine.MARGIN); assertEquals(1, strong.side); assertEquals(1, strong.call); assertTrue(strong.pays); assertTrue(strong.level >= weak.level)
        val sell = call(0.40, 0.83); assertEquals(-1, sell.side); assertEquals(-1, sell.call); assertEquals("VENDA", sell.callLabel); assertEquals("VERMELHA", sell.candleLabel)
        val weakSell = call(0.48, 0.83); assertEquals(-1, weakSell.side); assertEquals("VENDA", weakSell.callLabel); assertEquals(0, weakSell.call)
        // the same forecast keeps its side and stops paying when the payout falls
        val f = call(0.55, 0.95); val g = call(0.55, 0.70); assertTrue(f.up == g.up); assertTrue(f.call == 1 && g.call == 0, "${f.up}"); assertEquals(f.side, g.side)
        // specialists and departments in favour are counted against the concluded side
        assertTrue(strong.inFavour in 0..strong.active); assertTrue(strong.deptsInFavour in 0..4)
    }

    @Test fun `the forecast in force when the candle opens is frozen and settled against that open at each expiry`() {
        val c = candles(420); val eng = BoardEngine("X", listOf(pack(1, 0.6), pack(3, 0.6)), null); val now = { i: Int, s: Int -> c[i].openTime + s * 1000L }
        for (i in 300 until 410) { eng.update(c.subList(0, i + 1), false, now(i, 20), 0.83); eng.update(c.subList(0, i + 1), false, now(i, 58), 0.83) }
        val s1 = eng.history[0].first(); val s3 = eng.history[1].first()
        // the last candle closed is 408 (409 is forming): the 1-minute forecast for 408 and the 3-minute one for 406 are the newest settled
        assertEquals(c[408].openTime, s1.f.target); assertEquals(c[408].open, s1.open); assertEquals(c[408].close, s1.close); assertEquals(NcStage.FINAL, s1.f.stage); assertEquals(now(407, 58), s1.f.made)
        assertEquals(c[406].openTime, s3.f.target); assertEquals(c[406].open, s3.open); assertEquals(c[408].close, s3.close); assertEquals(if (c[408].close > c[406].open) 1 else -1, s3.outcome)
        assertEquals(eng.settled[0] - 2, eng.settled[1]); assertTrue(eng.memory.sumOf { it.n } > 0); assertTrue(eng.memory.all { it.hits <= it.n })
    }

    @Test fun `a gap in the candles discards the frozen forecasts instead of settling them on the wrong candle`() {
        val c = candles(420); val eng = BoardEngine("X", listOf(pack(1, 0.6)), null)
        for (i in 300 until 350) eng.update(c.subList(0, i + 1), false, c[i].openTime + 58_000, 0.83); val before = eng.settled[0]
        val late = c.subList(0, 350) + c.subList(355, 357); eng.update(late, false, late.last().openTime + 58_000, 0.83); assertEquals(before, eng.settled[0])
    }

    @Test fun `the station blocks the recommendation and says why when the data is late, broken or short`() {
        val c = candles(400); fun st() = BoardStation("X", "teste", object : BoardLabStats { override val symbol = "X"; override val train = ""; override val tables = ""; override val fusion = ""; override val test = ""; override val check = ""; override val hz = emptyList<BoardHz>(); override val packs = listOf(pack(1, 0.6)); override val regN = emptyList<IntArray>(); override val regHit = emptyList<IntArray>() }, null)
        val now = c.last().openTime + 30_000
        val ok = st().update(c, false, now, true, false, 100, 0.83); assertNull(ok.block); assertEquals(1, ok.call(0)); assertEquals(1, ok.side(0)); assertEquals(0, ok.strongest); assertEquals(30, ok.secondsLeft)
        val stale = st().update(c, false, now, true, true, 100, 0.83); assertNotNull(stale.block); assertEquals(0, stale.call(0)); assertEquals(0, stale.side(0)); assertEquals(-1, stale.strongest); assertTrue("atrasados" in stale.block!!)
        assertNotNull(st().update(c, false, now, false, false, 100, 0.83).block); assertNotNull(st().update(c.takeLast(50), false, now, true, false, 100, 0.83).block)
        assertTrue("lacuna" in st().update(c.subList(0, 300) + c.subList(302, 400), false, now, true, false, 100, 0.83).block!!); assertTrue("latência" in st().update(c, false, now, true, false, 9_000, 0.83).block!!)
    }

    @Test fun `the specialist memory keeps hits and misses and ranks only with a minimum sample`() {
        val m = SpecMemory(); repeat(20) { m.add(true, 1) }; assertTrue(m.lower.isNaN()); repeat(20) { m.add(it % 2 == 0, 2) }
        assertEquals(40, m.n); assertEquals(30, m.hits); assertTrue(m.lower < 0.75 && m.lower > 0.55); assertEquals(30, m.last.size); assertEquals(20, m.rn[1]); assertEquals(10, m.rh[2])
        val r = SpecMemory(); r.restore(m.n, m.hits, m.rn, m.rh); assertEquals(m.lower, r.lower)
    }

    @Test fun `the shipped boards load four expiries of 100 tables and forecast on candles`() {
        for (lab in listOf<BoardLabStats>(BoardBtc, BoardGold)) { assertEquals(4, lab.packs.size); assertEquals(4, lab.hz.size); assertEquals(listOf(1, 2, 3, 5), lab.packs.map { it.expiry })
            for (p in lab.packs) { assertEquals(Board.N, p.tables.size); assertEquals(5, p.models.size); assertEquals(Board.N, p.w.size); assertTrue(p.confMid < p.confHigh && p.confHigh < p.confTop)
                assertTrue(p.tables.all { t -> t.p.all { r -> r.all { it > 0.2 && it < 0.8 } } }) }
            val c = candles(400); val fs = BoardEngine(lab.symbol, lab.packs, null).update(c, false, c.last().openTime + 57_000, 0.83)
            for (f in fs) { assertNotNull(f); assertTrue(f.up > 0.2 && f.up < 0.8); assertEquals(Board.N, f.reports.size); assertEquals(4, f.depts.size); assertTrue(f.active >= 40); assertEquals(NcStage.FINAL, f.stage) }
            for (z in lab.hz) { assertTrue(z.n > 50_000); assertEquals(Board.N, z.specN.size); assertTrue(z.thr.first()[1] >= z.thr.last()[1]); assertTrue(z.acc > 0.45 && z.acc < 0.65) } }
    }
}
