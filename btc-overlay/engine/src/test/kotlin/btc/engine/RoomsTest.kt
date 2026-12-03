package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomsTest {
    private fun trend(step: Double) = List(RoomCtx.WINDOW) { k -> val p = 100_000.0 + k * step; Candle(Fixtures.T0 + k * 60_000L, p - step * 0.8, p + 4, p - step * 0.8 - 4, p, 10.0, 100.0, if (step > 0) 7.0 else 3.0) }
    private fun view(dir: Int, plan: RoomPlan?) = RoomsView(0, emptyList(), dir, 0, plan)

    @Test fun three_rooms_of_fifty_distinct_traders() {
        assertEquals(150, Rooms.traders.size); assertEquals(150, Rooms.traders.map { it.id }.toSet().size)
        for (r in 0 until 3) assertEquals(50, Rooms.traders.count { it.room == r })
        assertEquals(150, Rooms.traders.map { it.room to it.style + it.rule }.toSet().size)
    }

    @Test fun too_little_history_gives_no_reading() { assertNull(Rooms.evaluate(trend(20.0).take(60), 0)) }

    @Test fun a_steady_rise_puts_the_trend_room_on_the_buy_side_and_a_fall_on_the_sell_side() {
        val up = assertNotNull(Rooms.evaluate(trend(20.0), 0)); val down = assertNotNull(Rooms.evaluate(trend(-20.0), 0))
        assertEquals(1, up.rooms[2].dir); assertEquals(-1, down.rooms[2].dir)
        assertTrue(up.rooms[2].buy > up.rooms[2].sell); assertEquals(up.rooms[2].buy, down.rooms[2].sell)
    }

    @Test fun traders_without_taker_data_abstain_instead_of_guessing() {
        val bare = trend(20.0).map { it.copy(takerBuy = Double.NaN) }
        val v = assertNotNull(Rooms.evaluate(bare, 0))
        assertTrue(v.rooms.flatMap { it.votes }.any { !it.available && it.trader.style.contains("luxo") })
        assertTrue(v.rooms.flatMap { it.votes }.filter { !it.available }.all { it.dir == 0 })
    }

    @Test fun one_entry_per_change_of_side_then_close_when_the_time_is_up() {
        val d = RoomsDesk(holdMs = 0); val plan = RoomPlan(2, 1000, 0.4, -3.0)
        val a = d.update(view(1, plan), 100.0, 0)
        assertEquals(RoomAlertKind.ENTRADA, a.single().kind); assertEquals("COMPRA — FAÇA 2 MINUTOS DE SCALP", a.single().text)
        assertTrue(d.update(view(1, plan), 101.0, 60_000).isEmpty())
        val c = d.update(view(1, plan), 102.0, 120_000)
        assertEquals("FECHE A OPERAÇÃO", c.single().text); assertNull(d.op)
        assertTrue(d.update(view(1, plan), 103.0, 180_000).isEmpty())          // the same standing reading is not a new signal
        d.update(view(0, null), 103.0, 240_000)
        assertEquals(RoomAlertKind.ENTRADA, d.update(view(1, plan), 103.0, 300_000).single().kind)
    }

    @Test fun rooms_turning_against_the_trade_close_it_and_may_open_the_other_side() {
        val d = RoomsDesk(holdMs = 0, flipExit = true)
        d.update(view(1, RoomPlan(5, 1000, 0.4, -3.0)), 100.0, 0)
        val a = d.update(view(-1, RoomPlan(1, 1000, 0.4, -3.0)), 99.0, 60_000)
        assertEquals(listOf(RoomAlertKind.FECHE, RoomAlertKind.ENTRADA), a.map { it.kind }); assertEquals("VENDA — SCALP RÁPIDO (1 MIN)", a[1].text)
        assertEquals("VIRADA", d.trades.single().why)
    }

    @Test fun without_the_flip_exit_the_trade_runs_to_the_clock_and_a_dead_feed_still_closes_it() {
        val d = RoomsDesk(holdMs = 0, flipExit = false)
        d.update(view(1, RoomPlan(2, 1000, 0.4, -3.0)), 100.0, 0)
        assertTrue(d.update(view(-1, RoomPlan(1, 1000, 0.4, -3.0)), 99.0, 60_000).isEmpty())
        assertTrue(d.update(null, 99.0, 90_000).isEmpty())
        val c = d.update(null, 98.0, 120_000).single()
        assertEquals(RoomAlertKind.FECHE, c.kind); assertTrue(c.why.contains("SEM DADOS")); assertNull(d.op)
    }

    @Test fun target_and_stop_close_the_trade_and_the_stop_wins_inside_one_candle() {
        fun v(dir: Int) = RoomsView(0, emptyList(), dir, 0, RoomPlan(5, 1000, 0.4, -3.0), 100.0, 2.0)
        val a = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false); a.update(v(1), 100.0, 0)
        assertEquals(104.0, a.op!!.target); assertEquals(98.0, a.op!!.stop)
        assertEquals("ALVO ATINGIDO", a.update(v(1), 103.0, 60_000, 104.5, 102.0).single().why); assertEquals(104.0, a.trades.single().exit)
        val b = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false); b.update(v(1), 100.0, 0)
        assertEquals("stop técnico atingido", b.update(v(1), 100.0, 60_000, 105.0, 97.0).single().why); assertEquals(98.0, b.trades.single().exit)
    }

    @Test fun a_combination_never_measured_gives_no_instruction_and_a_flicker_is_ignored() {
        assertTrue(RoomsDesk(holdMs = 0).update(view(1, null), 100.0, 0).isEmpty())
        val d = RoomsDesk(holdMs = 3000); val plan = RoomPlan(1, 1000, 0.4, -3.0)
        assertTrue(d.update(view(1, plan), 100.0, 0).isEmpty()); assertTrue(d.update(view(0, null), 100.0, 1000).isEmpty())
        assertTrue(d.update(view(1, plan), 100.0, 2000).isEmpty())
        assertEquals(1, d.update(view(1, plan), 100.0, 5000).size)
    }
}

class CryptoTest {
    @Test fun klines_are_parsed_and_an_error_body_gives_nothing() {
        val cs = Crypto.parseKlines("""[[1700000000000,"100.5","101.0","99.0","100.0","12.5",1700000059999,"1250.0",42,"7.5","750.0","0"],[1700000060000,"100.0","102.0","100.0","101.5","3.0",1700000119999,"300.0",10,"1.0","100.0","0"]]""")
        assertEquals(2, cs.size); assertEquals(101.5, cs[1].close); assertEquals(7.5, cs[0].takerBuy); assertEquals(42.0, cs[0].trades)
        assertTrue(Crypto.parseKlines("""{"code":-1121,"msg":"Invalid symbol."}""").isEmpty())
    }

    @Test fun the_team_is_rarely_neutral_and_the_swing_plan_puts_the_stop_on_the_losing_side() {
        val up = List(RoomCtx.WINDOW) { k -> val p = 3000.0 + k * 2.0; Candle(Fixtures.T0 + k * 3_600_000L, p - 1.6, p + 1, p - 2.6, p, 10.0, 100.0, 7.0) }
        val v = assertNotNull(Rooms.evaluate(up, 0, emptyMap())); val t = v.team()
        assertEquals(1, t.dir); assertTrue(t.buy - t.sell >= Team.MIN_LEAD); assertTrue(t.story.isNotEmpty())
        val s = assertNotNull(Crypto.swing(v))
        assertTrue(s.stop < s.entry && s.target > s.entry); assertEquals(2 * v.atr, s.risk, 1e-9)
        assertNull(Crypto.swing(v, TeamView(10, 10, 0, "", Double.NaN)))
    }
}
