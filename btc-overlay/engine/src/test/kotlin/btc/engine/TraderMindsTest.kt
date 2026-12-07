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
    /** A model where the machines are inside the conviction (every machine weight 0.03, vetoes on) and one trader (index 3) has a bad record in the only context the neutral cuts produce. */
    private val measured = MindsModel(model.volCuts, model.trendEr, cost, model.horizon, model.weights, model.thetaOffset, 2,
        IntArray(900).also { it[3 * 6] = 300; it[3 * 6 + 1] = 300 }, DoubleArray(900).also { it[3 * 6] = -5.25; it[3 * 6 + 1] = 5.25 }, DoubleArray(18) { 0.03 }, RoomStats.plans, null, machineEvidence = true, machineVetoes = true)
    private fun fingerprint(v: MindsView) = (0 until 150).joinToString("|") { k -> val m = v.mind(k); "${m.state}:${m.side}:${m.available}:${m.vote}:${m.conviction}:${m.timer}:${m.age}:${m.invalidation}:${m.losses}" } + "#${v.dir}#${v.key}"
    private fun walk(m: MindsModel, cs: List<Candle>, machineCost: Double = m.cost, each: (MindsView, Int) -> Unit = { _, _ -> }): TraderMinds { val tm = TraderMinds(m); tm.cost = machineCost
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
        val states = HashSet<String>(); var skips = 0
        walk(measured, market(900)) { v, e -> if (e % 3 == 0) for (k in 0 until 150) { val m = v.mind(k); val t = v.thought(k); val p = v.perception
            val ok = HashSet<String>()
            for (x in listOf(m.conviction, m.theta, m.timer.toDouble(), m.age.toDouble(), m.entry, m.invalidation, m.losses.toDouble(), m.contextCalls.toDouble(), m.contextMean, p.levelDistance, p.level)) ok += forms(x)
            ok += token.findAll(m.trader.rule + " " + m.trader.style).map { it.value }
            for (tk in token.findAll(t)) assertTrue(tk.value.trimEnd('.') in ok, "number ${tk.value} of \"$t\" is not in the view")
            assertEquals(t, v.thought(k)); assertTrue(t.isNotBlank())
            if (m.skipsContext) { skips++; assertTrue(t.startsWith("Neste contexto")); assertTrue("300" in t && "5,25" in t); assertFalse(m.available); assertEquals(0, m.vote) }
            else { states += m.state.name
                when (m.state) { MindState.WATCHING -> assertTrue(t.startsWith("Nada para mim")); MindState.STALKING -> assertTrue(t.startsWith("Tenho uma tese de ")); MindState.READY -> assertTrue(t.startsWith("Convicção ") && "Falta só o gatilho" in t)
                    MindState.IN_IDEA -> assertTrue(t.startsWith("Entrei há ")); MindState.INVALIDATED -> assertTrue(t.startsWith("Errei: ")); MindState.COOLING -> assertTrue(t.startsWith("Perdi ")) } } } }
        assertEquals(MindState.values().map { it.name }.toSet(), states); assertTrue(skips > 0)
    }

    @Test fun the_conviction_is_the_evidence_alone_and_no_thought_mentions_a_hunch() {
        var seen = 0
        walk(model, market(500)) { v, _ -> val p = v.perception; for (k in 0 until 150) { val m = v.mind(k); val t = v.thought(k); assertFalse("alpite" in t || "ntuição" in t)
            if (m.state == MindState.STALKING || m.state == MindState.READY) { seen++
                // the neutral model: every evidence weight W_MAX / 2, no machine term
                assertEquals(MindsModel.K_NEUTRAL + m.side * (MindsModel.W_MAX / 2) * (0 until 6).sumOf { p.codes[it].toInt() }, m.conviction, 1e-12) } } }
        assertTrue(seen > 1000)
    }

    @Test fun a_mind_consults_the_machines_of_its_style_and_says_what_they_told() {
        // readings only: the neutral model keeps the machines out of the conviction, so every note is a reading and nothing is vetoed
        walk(model, market(400)) { v, e -> assertEquals(Machines.COUNT, v.machines.all.size); if (e % 7 == 0) for (k in 0 until 150) { val notes = v.consulted(k)
            assertEquals(Machines.consults(k / SuperRooms.VARIANTS).toList(), notes.map { it.machine.index }); assertTrue(notes.all { it.effect == MachineEffect.READING && it.text.startsWith(it.machine.name) }); assertEquals(-1, v.mind(k).vetoBy) } }
        // inside the conviction: evidence for and against, and vetoes, all appear; a note's arrow is the machine's own hint
        val effects = HashSet<MachineEffect>(); var vetoedThoughts = 0
        walk(measured, market(900)) { v, _ -> for (k in 0 until 150) { val m = v.mind(k); val g = k / SuperRooms.VARIANTS
            if (m.state == MindState.STALKING || m.state == MindState.READY) {
                // K = neutral + side × (evidence of the perception + machine term of the style)
                val ev = (0 until 6).sumOf { measured.weights[k / Rooms.SIZE * 6 + it] * v.perception.codes[it] }
                assertEquals(MindsModel.K_NEUTRAL + m.side * (ev + measured.machineTerm(g, v.machines.signal)), m.conviction, 1e-12)
                for (n in v.consulted(k)) { effects += n.effect; if (n.effect == MachineEffect.VETO) { assertEquals(n.machine.index, Machines.veto(g, m.side, v.machines.signal)); assertTrue(n.text.endsWith("(veto)")) }
                    else if (n.machine.directional && n.machine.index != Machines.VOLUME) assertEquals("${n.machine.name} ${n.machine.hint}", n.text) } }
            if (m.vetoBy >= 0 && m.state == MindState.READY) { vetoedThoughts++; assertEquals(m.vetoBy, Machines.veto(g, m.side, v.machines.signal)); assertTrue("Veto da máquina ${Machines.NAMES[m.vetoBy]}: " in v.thought(k)) }
            if (m.state == MindState.INVALIDATED && m.vetoBy == Machines.ESTRUTURA) assertTrue("máquina Estrutura" in v.thought(k)) } }
        assertEquals(MachineEffect.values().toSet(), effects); assertTrue(vetoedThoughts > 0)
    }

    @Test fun a_vetoed_entry_never_happens() {
        val prev = arrayOfNulls<MindState>(150); var entries = 0
        walk(measured, market(900)) { v, _ -> for (k in 0 until 150) { val st = v.state(k)
            if (st == MindState.IN_IDEA && prev[k] != MindState.IN_IDEA) { entries++; assertEquals(-1, Machines.veto(k / SuperRooms.VARIANTS, v.side(k), v.machines.signal), "trader $k entered against a veto") }
            prev[k] = st } }
        assertTrue(entries > 0)
        // a cost no 2 ATR target can pay: Custo says "sem espaço", and no style that consults it enters at all
        var blocked = 0; var others = 0
        walk(measured, market(700), machineCost = 1e9) { v, _ -> assertTrue(v.machines.cost.noRoom); for (k in 0 until 150) { val custo = Machines.consults(k / SuperRooms.VARIANTS, Machines.CUSTO)
            if (v.state(k) == MindState.IN_IDEA) { assertFalse(custo); others++ }
            if (custo && v.mind(k).vetoBy == Machines.CUSTO) { blocked++; assertTrue("Veto da máquina Custo: sem espaço." in v.thought(k)); assertTrue(v.consulted(k).any { it.text == "Custo: sem espaço (veto)" }) } } }
        assertTrue(blocked > 0 && others > 0)
        // the same candles with the machines as readings only: the vetoes change what the minds do
        val a = ArrayList<String>(); val b = ArrayList<String>(); val cs = market(700)
        walk(measured, cs) { v, _ -> a += fingerprint(v) }; walk(measured.with(machineEvidence = false, machineVetoes = false), cs) { v, _ -> b += fingerprint(v) }
        assertTrue(a != b)
    }

    @Test fun machine_term_and_vetoes_follow_the_style_s_own_list() {
        val up = 1; val down = 2          // two bits per directional machine: Estrutura, Níveis, Impulso, Rejeição, Compressão, Volume
        val sig = up or (down shl 2) or (up shl 4) or (up shl 8)
        // style 0 (Rompimento) consults Estrutura, Níveis, Compressão and Custo: +0.03 −0.03 +0.03
        assertEquals(0.03, measured.machineTerm(0, sig), 1e-12); assertEquals(0.0, measured.with(machineEvidence = false).machineTerm(0, sig))
        // style 10 (RSI no extremo) consults Rejeição, Níveis and Impulso: 0 −0.03 +0.03
        assertEquals(0.0, measured.machineTerm(10, sig), 1e-12)
        assertEquals(Machines.CUSTO, Machines.veto(0, 1, Machines.F_NO_ROOM)); assertEquals(-1, Machines.veto(7, 1, Machines.F_NO_ROOM))
        assertEquals(Machines.NIVEIS, Machines.veto(0, 1, Machines.F_BLOCK_UP)); assertEquals(-1, Machines.veto(0, -1, Machines.F_BLOCK_UP)); assertEquals(Machines.NIVEIS, Machines.veto(0, -1, Machines.F_BLOCK_DOWN))
        assertEquals(Machines.VOLATILIDADE, Machines.veto(7, 1, Machines.F_DEAD)); assertEquals(-1, Machines.veto(0, 1, Machines.F_DEAD))
        val climaxUp = 1 shl 16
        assertEquals(Machines.IMPULSO, Machines.veto(1, 1, climaxUp)); assertEquals(-1, Machines.veto(1, -1, climaxUp)); assertEquals(-1, Machines.veto(10, 1, climaxUp), "the Reversão room trades against the climax")
        for (g in 0 until SuperRooms.FAMILIES) { val c = Machines.consults(g); assertTrue(c.size in 3..4 && c.toSet().size == c.size && c.all { it in 0 until Machines.COUNT }); for (m in 0 until Machines.COUNT) assertEquals(m in c, Machines.consults(g, m)) }
        assertEquals((0 until Machines.COUNT).toSet(), (0 until SuperRooms.FAMILIES).flatMap { Machines.consults(it).toList() }.toSet(), "every machine is consulted by some style")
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
