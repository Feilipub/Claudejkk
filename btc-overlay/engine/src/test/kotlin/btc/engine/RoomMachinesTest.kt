package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each of the ten analytical machines on candles built by hand, so every expected number can be worked out on paper. */
class RoomMachinesTest {
    private val n = RoomCtx.WINDOW
    private val cost = 6.4
    /** 00:00 UTC of a day, so the clock of a candle is its index. */
    private val day = 1_779_926_400_000L
    private val p0 = 60_020.0
    private fun bar(i: Int, o: Double, h: Double, l: Double, c: Double, v: Double = 10.0, taker: Double = Double.NaN) = Candle(day + i * 60_000L, o, h, l, c, v, 100.0, taker)
    /** A dead-flat market: every candle opens and closes at [p] and ranges 5 above and below, so ATR(14) = 10 and there is no pivot at all. */
    private fun flat(p: Double = p0, half: (Int) -> Double = { 5.0 }) = MutableList(n) { bar(it, p, p + half(it), p - half(it), p) }
    /** Candles from closes: each opens at the previous close; the wick on the side the candle travels to is 2, the other 1, so a turning candle is a strict pivot. */
    private fun fromCloses(cl: List<Double>) = cl.mapIndexed { i, c -> val o = if (i == 0) c - 10 else cl[i - 1]; bar(i, o, maxOf(o, c) + (if (c > o) 2 else 1), minOf(o, c) - (if (c < o) 2 else 1), c) }
    /** Four candles up 10 each, two down 10 each, repeated: rising swing highs and rising swing lows. Ends on the third candle of an up leg. */
    private fun stairs() = fromCloses(List(n) { val t = it + 1; 60_000.0 + 20 * (t / 6) + listOf(10, 20, 30, 40, 30, 20)[t % 6] })
    private fun mirror(cs: List<Candle>, k: Double = 120_000.0) = cs.map { it.copy(open = k - it.open, high = k - it.low, low = k - it.high, close = k - it.close) }
    private fun read(cs: List<Candle>, c: Double = cost, t: MachineTables? = null) = assertNotNull(Machines.read(cs, c, t))
    private fun tables(hour: (Int) -> Double = { 0.04 }, mem: (Int) -> Triple<Int, Int, Int> = { Triple(0, 0, 0) }) =
        MachineTables(doubleArrayOf(0.01, 0.03), cost, DoubleArray(24) { hour(it) }, IntArray(24) { 1000 }, IntArray(9) { mem(it).first }, IntArray(9) { mem(it).second }, IntArray(9) { mem(it).third })

    @Test fun ten_machines_with_names_and_no_reading_before_the_warm_up() {
        assertEquals(10, Machines.COUNT); assertEquals(10, Machines.NAMES.size); assertEquals(10, Machines.NAMES.toSet().size); assertEquals(10, Machines.WHAT.size)
        assertNull(Machines.read(flat().take(n - 1), cost)); assertNull(Machines.read(emptyList(), cost))
        // no range at all: no ATR, no reading
        assertNull(Machines.read(List(n) { bar(it, p0, p0, p0, p0) }, cost))
        val v = read(stairs()); assertEquals(Machines.NAMES, v.all.map { it.name }); assertEquals((0 until 10).toList(), v.all.map { it.index })
        for (m in v.all) { assertTrue(m.quality in 0.0..1.0, m.name); assertTrue(m.dir in -1..1); assertTrue(m.summary.isNotBlank() && '\n' !in m.summary); if (!m.directional) assertEquals(0, m.dir); assertTrue(m.hint in listOf("▲", "▼", "•")) }
        assertEquals(Machines.DIRECTIONAL.toList(), v.all.filter { it.directional }.map { it.index })
        // same candles, same reading; and only the last 140 candles are read
        assertEquals(v.all.map { it.summary }, read(stairs()).all.map { it.summary })
        val long = fromCloses(List(n + 60) { val t = it + 1; 60_000.0 + 20 * (t / 6) + listOf(10, 20, 30, 40, 30, 20)[t % 6] })
        assertEquals(read(long.takeLast(n)).all.map { it.summary }, read(long).all.map { it.summary })
    }

    @Test fun estrutura_reads_rising_pivots_and_the_close_beyond_the_last_high() {
        val cs = stairs(); val s = read(cs).structure
        // the last top closed at 60,480 (index 134) with a high 2 above; the low after it is index 136, two candles down; the last candle closes at 60,490
        assertTrue(s.available); assertEquals(1, s.state); assertEquals(60_482.0, s.lastHigh); assertEquals(60_458.0, s.lastLow)
        assertEquals(1, s.breakDir); assertEquals(0, s.breakAge); assertEquals(60_482.0, s.breakLevel); assertEquals(1, s.dir); assertEquals(1.0, s.quality); assertEquals("▲", s.hint)
        assertTrue(s.legAtr > 0 && s.summary.startsWith("topos e fundos ascendentes · último rompimento: para cima de 60.482, neste candle"))
        // one candle earlier the close (60,480) is still under that high: the last break is the one of the leg before, five candles back
        val e = read(listOf(cs[0].copy(openTime = cs[0].openTime - 60_000)) + cs.dropLast(1)).structure
        assertEquals(1, e.state); assertEquals(1, e.breakDir); assertEquals(5, e.breakAge); assertEquals(60_462.0, e.breakLevel)
        // the mirror image falls
        val d = read(mirror(cs)).structure; assertEquals(-1, d.state); assertEquals(-1, d.breakDir); assertEquals(0, d.breakAge); assertEquals(-1, d.dir); assertEquals("▼", d.hint)
        // no pivot in a flat market: the machine says so instead of guessing
        val f = read(flat()).structure; assertFalse(f.available); assertEquals(0, f.dir); assertEquals("•", f.hint); assertEquals("sem pivôs confirmados na janela", f.summary)
    }

    @Test fun niveis_finds_the_nearest_pivot_and_round_number_with_touches_and_age() {
        val cs = flat(); cs[100] = bar(100, p0, 60_040.0, p0 - 5, p0); cs[120] = bar(120, p0, 60_039.0, p0 - 5, p0)
        val l = read(cs).levels
        // two swing highs above; the nearer one (60,039) is 19 candles old and both came within 0.15 ATR of it
        assertEquals(60_039.0, l.above.price); assertFalse(l.above.round); assertEquals(19, l.above.age); assertEquals(2, l.above.touches); assertEquals(1.9, l.above.distAtr, 1e-9)
        // below, nothing but the round number 60,000 (step 500 at this price), never touched: the lows stop at 60,015
        assertEquals(60_000.0, l.below.price); assertTrue(l.below.round); assertEquals(-1, l.below.age); assertEquals(0, l.below.touches); assertEquals(2.0, l.below.distAtr, 1e-9)
        assertEquals(0, l.dir); assertSame(l.above, l.nearest); assertEquals(2.0 / 3, l.quality, 1e-9)
        assertEquals("resistência 60.039 (pivô de 19 candles, 2 toques) a 1,9 ATR · suporte 60.000 (número redondo, 0 toques) a 2,0 ATR", l.summary)
        // sitting 0.3 ATR above the round number: a support underfoot, touched by every candle
        val near = read(flat(60_003.0)).levels; assertEquals(1, near.dir); assertEquals(0.3, near.below.distAtr, 1e-9); assertEquals(n, near.below.touches); assertEquals(1.0, near.quality); assertEquals(60_500.0, near.above.price)
        // 0.1 ATR under the round number 60,500: a resistance overhead
        assertEquals(-1, read(flat(60_499.0)).levels.dir)
    }

    private fun assertSame(a: Any, b: Any) = assertTrue(a === b)

    @Test fun volatilidade_places_the_atr_in_its_own_window() {
        // 120 candles ranging 20, then 20 ranging 10: the ATR is the lowest of the window and shrinking
        val quiet = read(flat { if (it < 120) 10.0 else 5.0 }).volatility
        assertEquals(10.0, quiet.atr, 1e-9); assertEquals(125, quiet.readings); assertEquals(6.0 / 125, quiet.percentile, 1e-9); assertTrue(quiet.dead)
        assertEquals(10.0 / (400.0 / 30), quiet.ratio, 1e-9); assertEquals(-1, quiet.regime); assertEquals(1.0, quiet.rangeAtr, 1e-9); assertEquals("parada", quiet.brief); assertEquals(0, quiet.dir); assertFalse(quiet.directional)
        assertEquals(10.0 / 60_020 * 100, quiet.atrPct, 1e-12); assertTrue("percentil 5 de 125 leituras" in quiet.summary && "em contração" in quiet.summary)
        // 135 candles ranging 10, then 5 ranging 40: the highest reading of the window, expanding
        val wild = read(flat { if (it < 135) 5.0 else 20.0 }).volatility
        assertEquals(1.0, wild.percentile); assertFalse(wild.dead); assertEquals(1, wild.regime); assertEquals(40.0 / 15, wild.ratio, 1e-9); assertEquals("em expansão", wild.brief)
        // everything equal: neither
        val same = read(flat()).volatility; assertEquals(0, same.regime); assertEquals(1.0, same.ratio, 1e-9); assertEquals(1.0, same.percentile); assertEquals("normal", same.brief)
    }

    @Test fun custo_counts_how_many_costs_fit_and_says_when_there_is_no_room() {
        val c = read(flat()).cost
        assertTrue(c.available); assertEquals(10.0 / 6.4, c.atrCosts, 1e-9); assertEquals(0.0, c.expectedCosts); assertEquals(480 / 6.4, c.upCosts, 1e-9); assertEquals(20 / 6.4, c.downCosts, 1e-9)
        assertFalse(c.noRoom); assertEquals(1 - 6.4 / 20, c.quality, 1e-9); assertEquals("há espaço", c.brief); assertTrue(c.summary.startsWith("espaço: 1 ATR = 1,6 custos"))
        // a 2 ATR target is 20: a cost of 20 or more leaves no room
        val tight = read(flat(), 20.0).cost; assertTrue(tight.noRoom); assertEquals(0.0, tight.quality); assertEquals("sem espaço", tight.brief); assertTrue(tight.summary.startsWith("sem espaço: um alvo de 2,0 ATR (20,00) não paga o custo de 20,00"))
        assertFalse(read(flat(), 19.9).cost.noRoom)
        // the expected move is the mean 3-candle move of the window: here every candle climbs 10 or falls 10, and three candles net 10 or 30
        assertTrue(read(stairs()).cost.expected in 10.0..30.0)
        val none = read(flat(), 0.0).cost; assertFalse(none.available); assertFalse(none.noRoom); assertEquals("sem custo informado", none.summary)
    }

    @Test fun impulso_measures_speed_bodies_and_an_exhausted_climax() {
        // three candles up 10 each, bodies 10 of a range of 12
        val up = flat(); for (k in 0..2) { val o = p0 + 10 * k; up[n - 3 + k] = bar(n - 3 + k, o, o + 11, o - 1, o + 10) }
        val a = (11 * 10 + 3 * 12) / 14.0; val i = read(up).impulse
        assertEquals(30 / a, i.speed3, 1e-9); assertEquals(30 / a, i.speed5, 1e-9); assertEquals(3, i.run); assertEquals(10.0 / 12, i.bodyShare, 1e-9); assertEquals(10.0 / 12, i.bodyShare3, 1e-9)
        assertEquals(0, i.exhaustion); assertEquals(1, i.dir); assertEquals(10.0 / 12, i.quality, 1e-9); assertTrue("3 fechamentos seguidos de alta" in i.summary && "exaustão" !in i.summary)
        assertEquals(-1, read(mirror(up)).impulse.dir)
        // a climax (body 30, three times the ATR of the flat) and then two candles with bodies of 1: the move stalled, the hint turns against it
        val ex = flat(); ex[n - 3] = bar(n - 3, p0, p0 + 31, p0 - 1, p0 + 30); ex[n - 2] = bar(n - 2, p0 + 30, p0 + 35, p0 + 26, p0 + 31); ex[n - 1] = bar(n - 1, p0 + 31, p0 + 36, p0 + 27, p0 + 32)
        val e = read(ex).impulse; assertEquals(1, e.exhaustion); assertEquals(2, e.climaxAgo); assertEquals(-1, e.dir); assertEquals(0.5, e.quality); assertTrue("exaustão: clímax de alta há 2 candles" in e.summary)
        // the same climax followed by a candle that keeps going is not exhausted
        ex[n - 1] = bar(n - 1, p0 + 31, p0 + 52, p0 + 30, p0 + 51); assertEquals(0, read(ex).impulse.exhaustion)
        val f = read(flat()).impulse; assertEquals(0, f.dir); assertEquals(0.0, f.quality); assertEquals(0.0, f.speed3)
    }

    @Test fun rejeicao_reads_pin_bars_failed_breaks_and_sweeps() {
        // the last candle dips 30 under the price, through the 20-candle low (60,015) and the round 60,000, and closes back at 60,021
        val cs = flat(); cs[n - 1] = bar(n - 1, p0, p0 + 3, 59_990.0, p0 + 1)
        val r = read(cs).rejection
        assertEquals(1, r.pin); assertEquals(1, r.failedBreak); assertEquals(60_015.0, r.failedLevel); assertEquals(1, r.sweep); assertEquals(30.0 / 33, r.lowerWick, 1e-9); assertEquals(2.0 / 33, r.upperWick, 1e-9)
        assertEquals(1, r.dir); assertEquals(1.0, r.quality); assertTrue(r.summary.startsWith("rompimento falho de 60.015: negociou abaixo e fechou de volta · pin bar com pavio inferior de 91% da faixa · varredura da mínima do candle anterior"))
        val m = read(mirror(cs)).rejection; assertEquals(-1, m.dir); assertEquals(-1, m.failedBreak); assertEquals(-1, m.pin); assertEquals(-1, m.sweep); assertEquals(120_000 - 60_015.0, m.failedLevel)
        // a close that stays beyond the level is a break, not a rejection
        cs[n - 1] = bar(n - 1, p0, p0 + 1, 59_990.0, 59_992.0); val b = read(cs).rejection; assertEquals(0, b.failedBreak); assertEquals(0, b.pin); assertEquals(0, b.sweep); assertEquals(0, b.dir); assertEquals(0.0, b.quality)
        // only the previous candle's low taken and recovered, with an ordinary body: a sweep and nothing else
        cs[n - 1] = bar(n - 1, p0, p0 + 5, p0 - 6, p0 + 4); cs[n - 2] = bar(n - 2, p0, p0 + 5, p0 - 4, p0); for (k in 3..22) cs[n - k] = bar(n - k, p0, p0 + 5, p0 - 8, p0)
        val s = read(cs).rejection; assertEquals(1, s.sweep); assertEquals(0, s.failedBreak); assertEquals(0, s.pin); assertEquals(1, s.dir); assertEquals("varredura da mínima do candle anterior", s.summary)
        assertTrue(read(flat()).rejection.summary.startsWith("sem rejeição neste candle"))
    }

    @Test fun compressao_measures_the_box_and_the_side_that_breaks_it() {
        // a flat market is one long box of 10 (1 ATR): the search stops at its limit, and every candle is inside the one before
        val c = read(flat()).compression
        assertTrue(c.squeezed); assertEquals(Machines.BOX_MAX, c.squeezeBars); assertEquals(p0 + 5, c.boxHigh); assertEquals(p0 - 5, c.boxLow); assertEquals(0, c.breakDir); assertEquals(0, c.dir); assertEquals(Machines.INSIDE_MAX, c.insideBars); assertEquals(1.0, c.quality)
        assertTrue(c.summary.startsWith("compressão de 40 candles entre 60.015 e 60.025 · preço ainda dentro"))
        // the last candle closes 12 up, above the box
        val up = flat(); up[n - 1] = bar(n - 1, p0, p0 + 13, p0 - 1, p0 + 12); val b = read(up).compression
        assertEquals(1, b.breakDir); assertEquals(1, b.dir); assertEquals(0, b.insideBars); assertTrue("rompida para cima neste candle" in b.summary); assertEquals(-1, read(mirror(up)).compression.dir)
        // a climb of 15 a candle that stops: with 7 flat candles the box holds the 6 before the last plus the last climbing one; with 4 it is too short to count
        fun stalled(tail: Int) = List(n) { val c = 60_000.0 + 15 * minOf(it, n - 1 - tail); if (it in 1..n - 1 - tail) bar(it, c - 15, c + 1, c - 16, c) else bar(it, c, c + 5, c - 5, c) }
        val seven = read(stalled(7)).compression; assertEquals(7, seven.squeezeBars); assertTrue(seven.squeezed); assertEquals(7 / 20.0, seven.quality, 1e-9)
        val four = read(stalled(4)).compression; assertEquals(4, four.squeezeBars); assertFalse(four.squeezed); assertEquals(0, four.dir)
        // a steady climb never fits six candles in 2 ATR
        val s = read(stalled(0)).compression; assertEquals(2, s.squeezeBars); assertFalse(s.squeezed); assertEquals(0, s.dir); assertEquals(0.0, s.quality); assertTrue(s.summary.startsWith("sem compressão"))
        // narrow candles are counted against the 30-candle mean range
        val nar = flat { if (it >= n - 4) 2.0 else 10.0 }; assertEquals(4, read(nar).compression.narrowBars)
    }

    @Test fun volume_compares_with_the_median_and_never_invents_flow() {
        // three times the median volume with a body of 8 (0.8 ATR): effort with result
        val cs = flat(); cs[n - 1] = bar(n - 1, p0, p0 + 9, p0 - 1, p0 + 8, 30.0)
        val v = read(cs).volume
        assertTrue(v.available); assertEquals(10.0, v.median); assertEquals(3.0, v.ratio); assertEquals(0.8, v.bodyAtr, 1e-9); assertEquals(3.0 / 0.8, v.effort, 1e-9); assertFalse(v.absorption); assertEquals(1, v.dir); assertEquals(1.0, v.quality)
        assertTrue(v.takerShare.isNaN()); assertTrue(v.summary.endsWith("agressão: sem dado")); assertEquals("▲", v.brief)
        // the same volume with no progress at all: an absorption candidate, and no side
        cs[n - 1] = bar(n - 1, p0, p0 + 5, p0 - 5, p0, 30.0); val a = read(cs).volume; assertTrue(a.absorption); assertEquals(0, a.dir); assertEquals("absorção?", a.brief); assertTrue(a.effort.isInfinite()); assertTrue("candidato a absorção" in a.summary)
        // the feed's own taker-buy volume, when the candle carries it
        cs[n - 1] = bar(n - 1, p0, p0 + 5, p0 - 5, p0, 30.0, taker = 21.0); assertEquals(0.7, read(cs).volume.takerShare, 1e-9); assertTrue(read(cs).volume.summary.endsWith("agressão compradora 70%"))
        // ordinary volume: no side
        assertEquals(0, read(flat()).volume.dir); assertEquals(1.0, read(flat()).volume.ratio)
        // an instrument whose candles carry no volume
        val none = read(flat().map { it.copy(volume = 0.0) }).volume; assertFalse(none.available); assertEquals(0, none.dir); assertEquals(0.0, none.quality); assertEquals("sem volume nos candles deste instrumento", none.summary)
    }

    @Test fun relogio_reads_the_utc_clock_and_only_shows_a_measured_range() {
        // the last candle opens at 02:19 UTC
        val c = read(flat()).clock
        assertEquals(2, c.hour); assertEquals(19, c.minute); assertEquals(40, c.toHour); assertEquals(10, c.toQuarter); assertEquals("Ásia", c.session); assertFalse(c.measured); assertEquals(0.0, c.quality); assertEquals(0, c.dir)
        assertEquals("02:19 UTC · sessão Ásia · 10 min para o quarto de hora, 40 para a hora cheia · faixa por hora: não medido", c.summary); assertEquals("2h UTC", c.brief)
        // 14:44: the candle closes on the quarter hour; the table says this hour ranges twice the others
        val late = flat().map { it.copy(openTime = it.openTime + (14 * 60 + 44 - 139) * 60_000L) }
        val t = read(late, t = tables(hour = { if (it == 14) 0.08 else 0.04 })).clock
        assertEquals(14, t.hour); assertEquals(44, t.minute); assertEquals(0, t.toQuarter); assertEquals(15, t.toHour); assertEquals("América", t.session); assertTrue(t.measured)
        assertEquals(0.08, t.hourRangePct); assertEquals(1000, t.hourCandles); assertEquals(0.08 / ((23 * 0.04 + 0.08) / 24), t.relative, 1e-9); assertEquals(1.0, t.quality)
        assertTrue("fecha no quarto de hora" in t.summary && "faixa média medida nesta hora: 0,080% por candle (1,92× a média das 24 horas; 1.000 candles)" in t.summary)
        assertEquals("fim do dia", read(flat().map { it.copy(openTime = it.openTime + 20 * 3_600_000L) }).clock.session); assertEquals("Europa", read(flat().map { it.copy(openTime = it.openTime + 6 * 3_600_000L) }).clock.session)
        assertEquals(0, read(flat().map { it.copy(openTime = it.openTime + 40 * 60_000L) }).clock.toHour)
    }

    @Test fun memoria_shows_measured_counts_of_the_context_and_admits_a_small_sample() {
        // flat market at 60,020 with ATR 10: 0.0167% of the price, the middle bucket of the test cuts; no pivots, so the structure is mixed: cell 1 × 3 + 1 = 4
        val m = read(flat(), t = tables(mem = { if (it == 4) Triple(1000, 310, 290) else Triple(50, 20, 20) })).memory
        assertTrue(m.available); assertEquals(1, m.volBucket); assertEquals(0, m.state); assertEquals(1000, m.cases); assertEquals(0.31, m.upShare, 1e-12); assertEquals(0.29, m.downShare, 1e-12); assertFalse(m.small)
        assertEquals(0, m.dir); assertFalse(m.directional); assertEquals("•", m.hint); assertEquals(1000.0 / 1200, m.quality, 1e-12); assertEquals("n 1.000", m.brief)
        assertEquals("volatilidade média + estrutura mista: em 1.000 casos do período de escolha, 3 candles depois o preço estava mais de 6,40 acima em 31,0% e mais de 6,40 abaixo em 29,0%", m.summary)
        // rising structure, same bucket: cell 1 × 3 + 2 = 5, with too few cases
        val s = read(stairs(), t = tables(mem = { if (it == 5) Triple(150, 60, 60) else Triple(5000, 1, 1) })).memory
        assertEquals(1, s.volBucket); assertEquals(1, s.state); assertTrue(s.small); assertEquals(0.0, s.quality); assertEquals("amostra pequena", s.brief); assertEquals("volatilidade média + estrutura de alta: amostra pequena (n = 150)", s.summary)
        // an instrument the lab did not measure
        val none = read(flat()).memory; assertFalse(none.available); assertEquals("não medido", none.brief); assertEquals("não medido para este instrumento", none.summary); assertEquals(0.0, none.quality)
    }

    @Test fun the_generated_tables_are_real_counts() {
        val t = assertNotNull(MachineTables.generated)
        assertTrue(t.hourCandles.all { it > 1000 } && t.hourRange.all { it > 0 }); assertTrue(t.memCases.sum() > 100_000); for (k in 0 until MachineTables.CELLS) assertTrue(t.memUp[k] + t.memDown[k] <= t.memCases[k])
        assertEquals(RoomStats.cost, t.cost); val v = read(stairs(), t = t); assertTrue(v.clock.measured && v.memory.available)
    }
}
