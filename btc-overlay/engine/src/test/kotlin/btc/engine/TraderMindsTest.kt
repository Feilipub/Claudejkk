package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TraderMindsTest {
    private val cost = 6.4
    private val w = RoomCtx.WINDOW
    /** Wavy market with taker and perpetual data, so no rule abstains for lack of a feed. Deterministic. */
    private fun market(n: Int): List<Candle> { val cl = List(n) { 100_000.0 + 900 * sin(it / 23.0) + 260 * sin(it / 5.0) + 90 * sin(it / 1.7) + it * 1.5 }
        return cl.mapIndexed { i, c -> val o = if (i == 0) c else cl[i - 1]; val v = 8.0 + (i % 11) + (if (i % 17 == 0) 30 else 0)
            Candle(Fixtures.T0 + i * 60_000L, o, maxOf(o, c) + 6 + i % 5, minOf(o, c) - 6 - i % 3, c, v, 100.0, v * (0.5 + 0.2 * sin(i / 3.0)), c + 10 * sin(i / 4.0)) } }
    private val model = MindsModel.neutral(cost, RoomStats.plans, lead = 2)
    /** A model with a measured pattern memory everywhere and one trader (index 3) with a bad record in the only context the neutral cuts produce. */
    private val measured = MindsModel(model.volCuts, model.trendEr, cost, model.horizon, model.weights, model.thetaOffset, 2,
        IntArray(900).also { it[3 * 6] = 300; it[3 * 6 + 1] = 300 }, DoubleArray(900).also { it[3 * 6] = -5.25; it[3 * 6 + 1] = 5.25 }, DoubleArray(900),
        IntArray(3 * MindsModel.SIGS) { 512 }, DoubleArray(3 * MindsModel.SIGS) { 0.0123 }, DoubleArray(3 * MindsModel.SIGS) { 0.02 }, RoomStats.plans)
    private fun fingerprint(v: MindsView) = (0 until 150).joinToString("|") { k -> val m = v.mind(k); "${m.state}:${m.side}:${m.available}:${m.vote}:${m.conviction}:${m.timer}:${m.age}:${m.invalidation}:${m.losses}" } + "#${v.dir}#${v.key}"
    private fun walk(m: MindsModel, cs: List<Candle>, each: (MindsView, Int) -> Unit = { _, _ -> }): TraderMinds { val tm = TraderMinds(m)
        for (e in w..cs.size) { val v = assertNotNull(tm.step(cs.subList(e - w, e))); each(v, e) }
        return tm }

    @Test fun same_candles_give_the_same_states() {
        val cs = market(700); val a = ArrayList<String>(); val b = ArrayList<String>()
        walk(model, cs) { v, _ -> a += fingerprint(v) }; walk(model, cs) { v, _ -> b += fingerprint(v) }
        assertEquals(a, b); assertTrue(a.toSet().size > 100, "the minds must actually move")
    }

    @Test fun every_state_is_visited_and_only_a_mind_in_an_idea_votes() {
        val seen = HashSet<MindState>(); var votes = 0
        walk(model, market(900)) { v, _ -> for (k in 0 until 150) { val m = v.mind(k); seen += m.state
            if (m.state != MindState.IN_IDEA) assertEquals(0, m.vote) else { assertEquals(m.side, m.vote); assertTrue(m.side != 0); votes++ }
            if (m.state == MindState.WATCHING || m.state == MindState.STALKING || m.state == MindState.READY) assertTrue(m.available)
            if (m.state == MindState.READY) assertTrue(m.conviction >= m.theta)
            if (m.state == MindState.STALKING) assertTrue(m.conviction >= MindsModel.K_NEUTRAL && m.conviction < m.theta)
            assertEquals(m.state.action, v.action(k)) }
            for (r in v.rooms) { assertEquals(Rooms.SIZE, r.buy + r.sell + r.neutral + r.noVote); assertEquals(Rooms.SIZE, r.states.sum()); assertEquals(TraderMinds.roomDir(r.buy, r.sell, model.lead), r.dir) } }
        assertEquals(MindState.values().toSet(), seen); assertTrue(votes > 0)
    }

    @Test fun a_cooling_or_invalidated_mind_has_no_vote_and_stays_out_for_its_time() {
        var cooling = 0; val prev = arrayOfNulls<MindRead>(150)
        walk(model, market(900)) { v, _ -> for (k in 0 until 150) { val m = v.mind(k); val p = prev[k]
            if (m.state == MindState.COOLING || m.state == MindState.INVALIDATED) { cooling++; assertFalse(m.available); assertEquals(0, m.vote); assertTrue(m.losses >= 1); assertTrue(m.timer in 1..MindsModel.COOL_MAX) }
            if (m.state == MindState.COOLING && p != null && p.state == MindState.COOLING) assertEquals(p.timer - 1, m.timer)
            if (p != null && p.state == MindState.INVALIDATED) assertEquals(MindState.COOLING, m.state)
            if (m.state == MindState.IN_IDEA && p != null && p.state != MindState.IN_IDEA) { assertEquals(MindState.READY, p.state, "an entry needs a mind that was already ready"); assertEquals(0, m.age)
                assertTrue((m.entry - m.invalidation) * m.side > 0); assertTrue(abs(m.entry - m.invalidation) <= v.perception.atr + 1e-9) }
            prev[k] = m } }
        assertTrue(cooling > 0)
    }

    @Test fun cooling_grows_with_the_variant_doubles_on_a_streak_and_is_capped() {
        assertEquals(3, model.cooling(0, 1)); assertEquals(15, model.cooling(4, 1)); assertEquals(30, model.cooling(4, 2)); assertEquals(6, model.cooling(0, 2)); assertEquals(30, model.cooling(4, 9))
        assertEquals(listOf(2, 3, 4, 5, 6), (0 until 5).map { model.patience(it) }); assertEquals(listOf(4, 6, 8, 10, 12), (50 until 55).map { model.patience(it) }); assertEquals(listOf(8, 12, 16, 20, 24), (100 until 105).map { model.patience(it) })
        assertEquals(0.55, model.theta(0), 1e-12); assertEquals(0.67, model.theta(4), 1e-12)
    }

    @Test fun replay_equals_stepping_the_same_candles() {
        val cs = market(700); val n = 200
        val a = assertNotNull(TraderMinds(model).replay(cs, n))
        val tm = TraderMinds(model); var b: MindsView? = null
        for (e in cs.size - n + 1..cs.size) b = tm.step(cs.subList(e - w, e))
        assertEquals(fingerprint(assertNotNull(b)), fingerprint(a)); assertEquals(n, a.warm); assertFalse(a.warmedUp)
        assertTrue(assertNotNull(TraderMinds(model).replay(cs.takeLast(TraderMinds.CANDLES))).warmedUp)
        assertNull(TraderMinds(model).replay(cs.take(50)))
    }

    @Test fun a_forming_candle_peek_changes_nothing() {
        val cs = market(600); val a = TraderMinds(model); val b = TraderMinds(model); var peeks = 0
        for (e in w until cs.size) { val va = assertNotNull(a.step(cs.subList(e - w, e))); val vb = assertNotNull(b.step(cs.subList(e - w, e)))
            // the next candle while it is still forming: same open, a different close and extreme
            val f = cs[e].let { it.copy(close = it.open + (it.close - it.open) * 0.4 + 35, high = maxOf(it.high, it.open + 60)) }
            val before = fingerprint(va); val pk = assertNotNull(a.peek(cs.subList(e - w + 1, e) + f)); assertFalse(pk.closed); assertTrue(va.closed)
            if (fingerprint(pk) != before) peeks++
            assertEquals(before, fingerprint(va)); assertSame(va, a.last); assertEquals(fingerprint(vb), fingerprint(va)) }
        assertTrue(peeks > 50, "the tentative reading must differ from the committed one sometimes")
    }

    @Test fun a_repeated_candle_is_ignored_and_a_gap_restarts_the_minds() {
        val cs = market(500); val tm = walk(model, cs.subList(0, 400)); val v = assertNotNull(tm.last)
        assertSame(v, tm.step(cs.subList(400 - w, 400))); assertSame(v, tm.step(cs.subList(399 - w, 399)))
        val gap = assertNotNull(tm.step(cs.subList(450 - w, 450))); assertEquals(1, gap.warm)
        for (k in 0 until 150) assertTrue(gap.state(k) == MindState.WATCHING || gap.state(k) == MindState.STALKING || gap.state(k) == MindState.READY)
    }

    private val token = Regex("""\d[\d.]*(?:,\d+)?""")
    private fun forms(x: Double): List<String> = if (x.isNaN() || x.isInfinite()) emptyList() else (0..3).flatMap { d -> listOf(String.format(Locale("pt", "BR"), "%,.${d}f", abs(x)), String.format(Locale("pt", "BR"), "%.${d}f", abs(x))) }

    @Test fun thoughts_quote_only_numbers_that_exist_in_the_view() {
        val states = HashSet<String>(); var hunches = 0; var skips = 0
        walk(measured, market(900)) { v, e -> if (e % 3 == 0) for (k in 0 until 150) { val m = v.mind(k); val t = v.thought(k); val p = v.perception
            val ok = HashSet<String>()
            for (x in listOf(m.conviction, m.theta, m.timer.toDouble(), m.age.toDouble(), m.entry, m.invalidation, m.losses.toDouble(), m.hunchCases.toDouble(), m.hunchMean, m.horizon.toDouble(), m.contextCalls.toDouble(), m.contextMean, p.levelDistance, p.level)) ok += forms(x)
            ok += token.findAll(m.trader.rule + " " + m.trader.style).map { it.value }
            for (tk in token.findAll(t)) assertTrue(tk.value.trimEnd('.') in ok, "number ${tk.value} of \"$t\" is not in the view")
            assertEquals(t, v.thought(k)); assertTrue(t.isNotBlank())
            if (m.skipsContext) { skips++; assertTrue(t.startsWith("Neste contexto")); assertTrue("300" in t && "5,25" in t); assertFalse(m.available); assertEquals(0, m.vote) }
            else { states += m.state.name
                when (m.state) { MindState.WATCHING -> assertTrue(t.startsWith("Nada para mim")); MindState.STALKING -> assertTrue(t.startsWith("Tenho uma tese de ")); MindState.READY -> assertTrue(t.startsWith("Convicção ") && "Falta só o gatilho" in t)
                    MindState.IN_IDEA -> assertTrue(t.startsWith("Entrei há ")); MindState.INVALIDATED -> assertTrue(t.startsWith("Errei: fechou além de ")); MindState.COOLING -> assertTrue(t.startsWith("Perdi ")) }
                if ("Palpite: padrão visto 512 vezes, média 0,012 ATR" in t) hunches++ } } }
        assertEquals(MindState.values().map { it.name }.toSet(), states); assertTrue(hunches > 0); assertTrue(skips > 0)
        // with no measurement the mind says so instead of inventing a hunch
        var none = 0; walk(model, market(400)) { v, _ -> for (k in 0 until 150) if (v.state(k) == MindState.STALKING) { assertTrue("Sem palpite medido." in v.thought(k)); assertEquals(0.0, v.mind(k).intuition); none++ } }
        assertTrue(none > 0)
    }

    @Test fun intuition_is_bounded_and_zero_without_enough_cases() {
        assertEquals(0.0, MindsModel.shrunk(199, 500.0, 5000.0)); assertTrue(MindsModel.shrunk(100_000, 1e6, 1.1e7) <= MindsModel.I_PART_MAX)
        assertTrue(MindsModel.shrunk(400, 40.0, 500.0) > 0); assertTrue(MindsModel.shrunk(400, -40.0, 500.0) < 0)
        for (k in 0 until 150) for (s in listOf(-1, 1)) assertTrue(abs(measured.intuition(k, s, 7, 0)) <= MindsModel.I_MAX)
        assertEquals(0.02, measured.intuition(0, 1, 7, 0), 1e-12); assertEquals(-0.02, measured.intuition(0, -1, 7, 0), 1e-12); assertEquals(0.0, measured.with(useB = false).intuition(0, 1, 7, 0))
    }

    @Test fun perception_sees_a_swing_only_two_candles_later_and_never_the_future() {
        val cs = market(400)
        for (e in listOf(200, 263, 331, 400)) { val a = assertNotNull(Perception.of(RoomCtx(cs.subList(0, e)))); val b = assertNotNull(Perception.of(RoomCtx(cs.subList(e - w, e) )))
            assertEquals(a.summary, b.summary); assertEquals(a.structure, b.structure); assertEquals(a.swingHighs.toList(), b.swingHighs.toList()); assertEquals(a.pullback, b.pullback); assertEquals(a.breakQuality, b.breakQuality)
            val win = cs.subList(e - w, e); val last2 = win.takeLast(2).maxOf { it.high }
            for (h in a.swingHighs) assertTrue(win.dropLast(2).any { it.high == h }, "a swing high must be at least two candles old")
            if (a.swingHighs.isNotEmpty() && win[w - 3].high == a.swingHighs[0]) assertTrue(a.swingHighs[0] > last2)
            assertTrue(a.closeLocation in 0.0..1.0 && a.touches >= 0 && a.levelDistance >= 0) }
        assertNull(Perception.of(RoomCtx(cs.take(100))))
    }

    @Test fun the_view_feeds_the_desk_in_the_shape_of_the_rooms() {
        var sides = 0
        walk(model, market(700)) { v, _ -> val rv = assertNotNull(v.asRoomsView); assertEquals(v.dir, rv.dir); assertEquals(v.key, rv.key); assertEquals(v.plan, rv.plan); assertEquals(3, rv.rooms.size)
            for (r in 0 until 3) { assertEquals(v.rooms[r].buy, rv.rooms[r].buy); assertEquals(v.rooms[r].sell, rv.rooms[r].sell); assertEquals(v.rooms[r].dir, rv.rooms[r].dir); assertEquals(Rooms.SIZE, rv.rooms[r].votes.size)
                assertEquals(v.rooms[r].buy, rv.rooms[r].votes.count { it.dir > 0 }); assertEquals(v.rooms[r].noVote, rv.rooms[r].votes.count { !it.available }) }
            if (v.dir != 0) sides++ }
        assertTrue(sides > 0)
        // the old rooms are untouched by a mind stepping on the same candles
        val cs = market(300); val before = assertNotNull(Rooms.evaluate(cs, 0)); TraderMinds(model).step(cs); assertEquals(before, assertNotNull(Rooms.evaluate(cs, 0)))
    }

    @Test fun stepping_on_a_shared_scan_equals_stepping_on_the_candles() {
        val cs = market(500); val a = TraderMinds(model); val b = TraderMinds(model)
        for (e in SuperRooms.CANDLES..cs.size) { val va = assertNotNull(a.step(cs.subList(e - w, e))); val sc = assertNotNull(SuperRooms.scan(cs.subList(e - SuperRooms.CANDLES, e), 0))
            assertEquals(fingerprint(va), fingerprint(assertNotNull(b.step(sc, cs[e - 1].openTime)))) }
    }

    @Test fun one_mind_per_family_leaves_thirty_voters() {
        val m = model.with(onePerFamily = true)
        walk(m, market(400)) { v, _ -> for (r in v.rooms) assertEquals(40, r.noVote - (r.states[MindState.COOLING.ordinal] + r.states[MindState.INVALIDATED.ordinal])) }
    }

    @Test fun the_generated_tables_load_and_the_flag_is_what_the_lab_wrote() {
        val g = MindsModel.generated; assertEquals(3, g.horizon.size); assertTrue(g.lead >= 1); assertEquals(RoomStats.cost, g.cost)
        assertNotNull(TraderMinds().replay(market(TraderMinds.CANDLES)))
        if (MindStats.mindsDriveAlerts) assertTrue(MindStats.testDiff > 2 * MindStats.testDiffSe && MindStats.walkForwardBetter >= 3 && MindStats.mindsTestPerDay <= MindStats.baseTestPerDay)
    }
}
