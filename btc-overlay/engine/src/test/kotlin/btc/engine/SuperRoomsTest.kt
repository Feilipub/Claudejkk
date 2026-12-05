package btc.engine

import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SuperRoomsTest {
    private val cost = 6.4
    /** Wavy market with taker and perpetual data, so no reviewer abstains for lack of a feed. Deterministic. */
    private fun market(n: Int): List<Candle> { val cl = List(n) { 100_000.0 + 900 * sin(it / 23.0) + 260 * sin(it / 5.0) + it * 1.5 }
        return cl.mapIndexed { i, c -> val o = if (i == 0) c else cl[i - 1]; val v = 8.0 + (i % 11)
            Candle(Fixtures.T0 + i * 60_000L, o, maxOf(o, c) + 6 + i % 5, minOf(o, c) - 6 - i % 3, c, v, 100.0, v * (0.5 + 0.2 * sin(i / 3.0)), c + 10 * sin(i / 4.0)) } }
    private val all = SuperConfig(filter = true, decor = true, weights = true)
    private val model = SuperModel.neutral(cost, RoomStats.plans)
    private fun votes(vararg buy: Int) = ByteArray(SuperRooms.TRADERS).also { for (k in buy) it[k] = 1 }
    private fun agree() = ByteArray(SuperRooms.TRADERS)

    @Test fun one_reviewer_per_trader_and_no_two_alike() {
        assertEquals(150, Assistants.all.size); assertEquals(30, Assistants.specialties.size)
        for ((k, a) in Assistants.all.withIndex()) { assertEquals(Rooms.traders[k].id, a.trader.id); assertEquals(k, a.index) }
        assertEquals(150, Assistants.all.map { it.signature }.toSet().size)
        assertEquals(30, Assistants.specialties.map { it.name }.toSet().size)
    }

    @Test fun a_review_never_sees_candles_after_its_own() {
        val full = market(420)
        for (j in listOf(200, 263, 331, 419)) {
            val past = full.subList(0, j); val window = full.subList(j - SuperRooms.CANDLES, j)
            // the same candles up to j with a different future appended: asked for bar j, the answer cannot change
            val other = past + market(40).map { it.copy(close = it.close * 1.3, high = it.high * 1.4) }
            val a = assertNotNull(SuperRooms.evaluate(past, 0, all, model)); val b = assertNotNull(SuperRooms.evaluate(window, 0, all, model))
            val c = assertNotNull(SuperRooms.evaluate(other.subList(0, j), 0, all, model))
            for (v in listOf(b, c)) { assertEquals(a.dir, v.dir); assertEquals(a.key, v.key)
                for (r in 0 until 3) for (k in 0 until Rooms.SIZE) { val p = a.rooms[r].pairs[k]; val q = v.rooms[r].pairs[k]
                    assertEquals(p.verdict, q.verdict); assertEquals(p.age, q.age); assertEquals(p.review, q.review) } }
        }
    }

    @Test fun the_review_is_a_function_of_the_candles_up_to_the_vote() {
        val full = market(300); val x = RoomCtx(full.subList(0, 250)); val y = RoomCtx(full.subList(110, 250))
        val base = assertNotNull(Rooms.evaluate(x, 0)); val rc = RoomContext.of(x, base, model)
        for (a in Assistants.all) { val v = a.trader.vote(x); assertEquals(a.review(x, v, rc, model.memory, 2, 1.0), a.review(y, v, rc, model.memory, 2, 1.0)) }
    }

    @Test fun a_vote_the_reviewer_disagrees_with_or_calls_late_does_not_count() {
        val v = votes(0, 5, 10, 15, 20, 25, 30)          // seven buyers of seven different styles in the Impulso room
        val filter = SuperConfig(filter = true); val acc = DoubleArray(5)
        assertEquals(1, SuperRooms.tally(0, v, 0, agree(), 0, filter, model, acc)); assertEquals(7.0, acc[0])
        val vd = agree(); vd[0] = Assistant.DISAGREE.toByte(); vd[5] = Assistant.LATE.toByte()
        assertEquals(0, SuperRooms.tally(0, v, 0, vd, 0, filter, model, acc)); assertEquals(5.0, acc[0]); assertEquals(45.0, acc[2])
        assertEquals(1, SuperRooms.tally(0, v, 0, vd, 0, SuperConfig.OFF, model, acc))          // filter off: the same verdicts change nothing
    }

    @Test fun on_real_candles_every_disagreed_vote_is_out_of_the_count() {
        val full = market(420); var seen = 0
        for (j in 150..419 step 7) { val v = SuperRooms.evaluate(full.subList(0, j), 0, SuperConfig(filter = true), model) ?: continue
            for (r in v.rooms) { for (p in r.pairs) if (p.dir != 0 && p.verdict != Verdict.AGREE) { seen++; assertFalse(p.counted); assertTrue(p.review.points.any { !it.agrees }) }
                assertEquals(r.pairs.count { it.counted && it.dir > 0 }.toDouble(), r.buy); assertEquals(r.pairs.count { it.counted && it.dir < 0 }.toDouble(), r.sell) } }
        assertTrue(seen > 100, "the sample must contain disagreements: $seen")
    }

    @Test fun five_variants_of_one_style_are_one_opinion() {
        val decor = SuperConfig(decor = true, familyLead = 2.0); val acc = DoubleArray(5)
        val one = votes(0, 1, 2, 3, 4, 5)          // a whole family plus one head of another
        assertEquals(1, SuperRooms.tally(0, one, 0, agree(), 0, SuperConfig.OFF, model, acc)); assertEquals(6.0, acc[0])
        assertEquals(0, SuperRooms.tally(0, one, 0, agree(), 0, decor, model, acc)); assertEquals(1.0, acc[0])
        val two = votes(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        assertEquals(1, SuperRooms.tally(0, two, 0, agree(), 0, decor, model, acc)); assertEquals(2.0, acc[0]); assertEquals(2.0, acc[3])
        assertEquals(1, SuperRooms.familyVote(two, 0, 0, null)); assertEquals(0, SuperRooms.familyVote(one, 0, 1, null))
        // families measured as near-copies share one voice
        val twins = SuperModel(model.volCuts, model.trendEr, MemoryTable(), model.weights, DoubleArray(30) { if (it < 2) 0.5 else 1.0 }, emptyMap(), cost)
        assertEquals(0, SuperRooms.tally(0, two, 0, agree(), 0, decor, twins, acc)); assertEquals(1.0, acc[0])
    }

    @Test fun weights_are_bounded_and_only_come_from_the_model() {
        assertTrue(SuperModel.generated.weights.all { it in SuperRooms.W_MIN..SuperRooms.W_MAX }); assertEquals(180, SuperModel.generated.weights.size)
        assertFailsWith<IllegalArgumentException> { SuperModel(model.volCuts, 0.2, MemoryTable(), DoubleArray(180) { 2.5 }, model.corr, emptyMap(), cost) }
        assertFailsWith<IllegalArgumentException> { SuperModel(model.volCuts, 0.2, MemoryTable(), DoubleArray(180) { 0.1 }, model.corr, emptyMap(), cost) }
        val heavy = SuperModel(model.volCuts, model.trendEr, MemoryTable(), DoubleArray(180) { if (it / 6 == 0 && it % 6 == 3) 2.0 else 1.0 }, model.corr, emptyMap(), cost)
        val v = votes(0, 1, 2); val acc = DoubleArray(5)
        SuperRooms.tally(0, v, 0, agree(), 3, SuperConfig(weights = true), heavy, acc); assertEquals(6.0, acc[0])
        SuperRooms.tally(0, v, 0, agree(), 2, SuperConfig(weights = true), heavy, acc); assertEquals(3.0, acc[0])
    }

    @Test fun live_memory_round_trips_stays_bounded_and_never_changes_a_verdict() {
        val prior = MemoryTable(); for (k in 0 until 6) repeat(300) { prior.add(k, if (k == 2) -4.0 else 9.0, cost) }
        val m = TraderMemory(prior, cost); assertTrue(m.bad(0, 2)); assertFalse(m.bad(0, 1)); assertFalse(m.bad(1, 2)); assertEquals(1, m.badCells)
        m.record(0, 1, 12.0); m.record(0, 1, -3.0); m.record(149, 5, 7.5)
        val s = m.save(); val n = TraderMemory(prior, cost); assertTrue(n.restore(s)); assertEquals(s, n.save())
        assertEquals(2, n.live.calls[1]); assertEquals(1, n.live.wins[1]); assertEquals(9.0, n.live.gross[1]); assertEquals(1, n.live.calls[149 * 6 + 5])
        assertFalse(n.restore("1,2")); assertFalse(n.restore("9999,1,1,1.0")); assertFalse(n.restore("1,2,3,4.0")); assertEquals(s, n.save())
        assertTrue(n.restore("")); assertEquals("", n.save())
        repeat(TraderMemory.LIVE_CAP * 3) { m.record(0, 2, 20.0) }; assertTrue(m.live.calls[2] < TraderMemory.LIVE_CAP)
        assertTrue(m.bad(0, 2)); assertFalse(m.bad(0, 1))          // thousands of live wins in the bad cell: the verdict input is still the prior
        assertTrue(m.note(0, 2).contains("neste aparelho")); assertTrue(m.note(3, 0).contains("sem conclusão"))
    }

    @Test fun live_memory_scores_a_call_two_closed_candles_later_and_drops_it_across_a_gap() {
        val full = market(420); val m = TraderMemory(MemoryTable(), cost); var first = -1
        for (j in 300..330) { val v = assertNotNull(SuperRooms.evaluate(full.subList(0, j), full[j - 1].openTime, all, model)); m.observe(v, full[j - 1].close)
            if (first < 0 && m.live.calls.sum() > 0) first = j }
        assertEquals(303, first); val seen = m.live.calls.sum(); assertTrue(seen > 0)          // 300 only records the votes, 301 opens the first calls, 303 scores them
        val late = assertNotNull(SuperRooms.evaluate(full.subList(0, 400), full[399].openTime, all, model)); m.observe(late, full[399].close)
        assertEquals(seen, m.live.calls.sum())
    }

    @Test fun with_every_component_off_the_side_is_the_one_of_the_plain_rooms() {
        val full = market(420); var sided = 0
        for (j in 144..420) { val cs = full.subList(0, j); val a = Rooms.evaluate(cs, 7); val b = SuperRooms.evaluate(cs, 7, SuperConfig.OFF, model)
            if (a == null) { assertNull(b); continue }; assertNotNull(b)
            assertEquals(a.dir, b.dir); assertEquals(a.key, b.key); assertEquals(a.plan, b.plan); assertEquals(a, b.asRoomsView); if (a.dir != 0) sided++
            for (r in 0 until 3) { assertEquals(a.rooms[r].dir, b.rooms[r].dir); assertEquals(a.rooms[r].buy.toDouble(), b.rooms[r].buy); assertEquals(a.rooms[r].sell.toDouble(), b.rooms[r].sell); assertEquals(a.rooms[r].neutral.toDouble(), b.rooms[r].neutral) } }
        assertTrue(sided > 30, "the sample must take sides: $sided")
    }

    @Test fun the_desk_runs_on_the_super_view_unchanged() {
        val full = market(420); val d = RoomsDesk(holdMs = 0); var entries = 0
        for (j in 144..420) { val v = SuperRooms.evaluate(full.subList(0, j), full[j - 1].openTime, SuperConfig.OFF, model) ?: continue
            entries += d.update(v.asRoomsView, full[j - 1].close, full[j - 1].openTime + 60_000).count { it.kind == RoomAlertKind.ENTRADA } }
        assertTrue(entries > 0)
    }

    @Test fun a_standing_vote_is_aged_and_a_short_history_is_never_called_late() {
        val full = market(420); val long = assertNotNull(SuperRooms.scan(full.subList(0, 400), 0)); val short = assertNotNull(SuperRooms.scan(full.subList(260, 400), 0))
        assertTrue(long.votes.contentEquals(short.votes)); assertTrue(short.ages.all { it.toInt() == 0 })
        assertTrue(long.ages.any { it.toInt() == SuperRooms.AGE_BARS }); assertTrue(long.ages.all { it in 0..SuperRooms.AGE_BARS })
        val prev = assertNotNull(SuperRooms.scan(full.subList(0, 399), 0))
        for (k in 0 until 150) { val v = long.votes[k].toInt(); if (v != 1 && v != -1) assertEquals(0, long.ages[k].toInt()) else assertEquals(prev.votes[k] == long.votes[k], long.ages[k] > 0) }
        val v = assertNotNull(SuperRooms.evaluate(full.subList(260, 400), 0, all, model)); assertTrue(v.rooms.all { r -> r.pairs.none { it.verdict == Verdict.LATE } })
    }

    @Test fun a_forming_candle_or_a_side_on_few_families_is_early_not_confirmed() {
        val full = market(420)
        val views = (150..420).mapNotNull { SuperRooms.evaluate(full.subList(0, it), 0, all, model) }.filter { it.dir != 0 }; assertTrue(views.isNotEmpty())
        for (v in views) { assertEquals(v.familiesOnSide < SuperRooms.EARLY_FAMILIES, v.early); assertEquals(!v.early, v.confirmed); assertTrue(v.invalidation.contains("nível mais próximo contra") || v.invalidation.contains("sem nível")) }
        val j = (150..420).first { SuperRooms.evaluate(full.subList(0, it), 0, all, model)?.dir ?: 0 != 0 }
        val forming = assertNotNull(SuperRooms.evaluate(full.subList(0, j), 0, all, model, closed = false)); assertTrue(forming.early); assertFalse(forming.confirmed)
    }

    @Test fun the_report_gives_texts_with_numbers_and_never_a_review_for_no_vote() {
        val full = market(420); val v = assertNotNull(SuperRooms.evaluate(full.subList(0, 380), 0, all, model))
        for (r in v.rooms) { for (p in r.pairs) { if (p.dir == 0) { assertEquals(Verdict.NO_VOTE, p.verdict); assertTrue(p.review.points.isEmpty()) }
                for (pt in p.review.points) assertTrue(pt.text.any { it.isDigit() }, pt.text) }
            assertTrue(r.evidenceBuy.size <= SuperRooms.EVIDENCE_TOP && r.evidenceSell.size <= SuperRooms.EVIDENCE_TOP); assertEquals(10, r.families.size) }
        assertTrue(v.rooms.sumOf { it.evidenceBuy.size + it.evidenceSell.size + it.objections.size } > 0)
    }

    @Test fun the_audit_counts_redundant_families_rubber_stamps_and_stale_data() {
        val a = SuperAudit(200); val twin = votes(0, 1, 2, 3, 4, 5, 6, 7, 8, 9); val vd = ByteArray(150) { (if (twin[it].toInt() == 0) Assistant.NO_VOTE else Assistant.AGREE).toByte() }
        repeat(150) { a.observe(twin, 0, vd) }; assertEquals(150, a.readings)
        assertEquals(1, a.redundant().size); assertEquals(1.0, a.redundant()[0][2]); assertEquals((0..9).toList(), a.rubberStamps())
        val f = a.findings(null, true, 123).associateBy { it.code }
        assertEquals(1.0, f.getValue("REDUNDANTES").value); assertEquals(10.0, f.getValue("CARIMBOS").value); assertEquals(1.0, f.getValue("DADOS").value); assertEquals(123.0, f.getValue("TEMPO").value)
        // a reviewer that objects half the time is no rubber stamp, and families that part ways are not redundant
        val b = SuperAudit(200); val lone = votes(0, 1, 2, 3, 4)
        repeat(150) { i -> val d = ByteArray(150) { Assistant.NO_VOTE.toByte() }; for (k in 0..4) d[k] = (if (i % 2 == 0) Assistant.AGREE else Assistant.DISAGREE).toByte(); b.observe(if (i % 2 == 0) twin else lone, 0, d) }
        assertTrue(b.redundant().isEmpty()); assertTrue(b.rubberStamps().isEmpty()); assertEquals(0.5, b.agreeShare(0))
        // a trader clearly below its lab record on this device is reported, with the memory untouched
        val prior = MemoryTable(); repeat(400) { prior.add(0, if (it % 2 == 0) 20.0 else -20.0, cost) }; val m = TraderMemory(prior, cost); repeat(60) { m.record(0, 0, -20.0) }
        assertEquals(listOf(0), b.belowPrior(m)); assertEquals(1.0, b.findings(m, false, 1).first { it.code == "ABAIXO_DO_HISTORICO" }.value)
    }

    @Test fun the_generated_calibration_is_readable() {
        assertNotNull(MemoryTable.restore(SuperRoomStats.prior)); assertEquals(30, SuperRoomStats.corr.size); assertTrue(SuperRoomStats.corr.all { it > 0.0 && it <= 1.0 })
        assertTrue(SuperRoomStats.volCuts[0] < SuperRoomStats.volCuts[1]); assertNotNull(SuperModel.generated.memory)
        assertTrue(SuperRoomStats.use.strict > 0.0 && SuperRoomStats.use.familyLead > 0.0)
    }
}
