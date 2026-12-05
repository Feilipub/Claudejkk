package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OracleMindTest {
    private fun cons(dir: Int, fast: Double) = OracleConsensus(0.5 * dir, dir, 20, emptyMap(), emptyList(), 30, 0, fast, 3)
    private fun view(c: OracleConsensus?, op: OracleOp? = null, pnl: Double = 0.0, price: Double = 100.0) =
        OracleView("BTCUSDT", 0, OracleState.ANALISANDO, null, c, null, "", emptyList(), emptyList(), emptyList(), price, op = op, opPnl = pnl)
    private fun rooms(dir: Int) = RoomsView(0, emptyList(), dir, 0, null, 100.0, 50.0)
    private fun mind() = OracleMind(6.4, "1 BTC", true) { String.format(java.util.Locale.US, "%.0f", it) }
    private fun trade(dir: Int, net: Double) = OracleTrade(dir, 0, 0, 100.0, 100.0, net, 1, "STOP", 60, OracleLevel.AGRESSIVO)

    @Test fun every_part_on_one_side_is_one_voice_and_a_split_is_said_as_a_split() {
        val a = mind().update(view(cons(1, 0.5)), rooms(1), null, 1, emptyList(), OracleWisdom(), 10_000)
        assertEquals(1, a.dir); assertTrue(a.verdict.startsWith("Uma só voz: COMPRA (4 de 4)")); assertTrue(a.talk.first().text.contains("compra"))
        // two of four on one side is a lean, never "one voice"
        assertTrue(mind().update(view(cons(0, 0.0)), rooms(1), null, 1, emptyList(), OracleWisdom(), 10_000).verdict.startsWith("COMPRA: Motor, Salas (2 de 4); o resto neutro"))
        val b = mind().update(view(cons(1, 0.5)), rooms(-1), null, -1, emptyList(), OracleWisdom(), 10_000)
        assertEquals(0, b.dir); assertTrue(b.verdict.startsWith("Dividido"))
    }

    @Test fun without_data_it_says_so_and_takes_no_side() {
        val v = mind().update(view(null), null, null, 0, emptyList(), OracleWisdom(), 10_000)
        assertEquals(0, v.dir); assertTrue(v.talk.first().text.contains("sem dados"))
    }

    @Test fun inside_a_trade_it_reports_the_real_result_and_does_not_repeat_itself_within_the_same_window() {
        val op = OracleOp(1, 100.0, 0, 0, 50.0, 60.0, 180.0, false, null, "x", 50, 0.3, 60, OracleLevel.AGRESSIVO)
        val m = mind(); val a = m.update(view(cons(1, 0.5), op, 20.0, 120.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 20_000)
        assertTrue(a.talk.first().text.contains("paga o custo")); assertEquals(1, a.talk.size); assertTrue(a.verdict.startsWith("Na COMPRA: 4 de 4"))
        assertEquals(1, m.update(view(cons(1, 0.5), op, 21.0, 121.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 25_000).talk.size)
        // a gain smaller than the cost is never called "ahead"
        assertTrue(m.update(view(cons(1, 0.5), op, 3.0, 103.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 30_000).talk.first().text.startsWith("Ainda não paga"))
        val c = m.update(view(cons(1, 0.5), op, -15.0, 85.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 40_000)
        assertEquals(3, c.talk.size); assertTrue(c.talk.first().text.contains("stop"))
        // without data inside the trade it stops coaching
        assertTrue(m.update(view(null, op, -15.0, 85.0), null, null, 0, emptyList(), OracleWisdom(), 50_000).talk.first().text.startsWith("Sem dados"))
    }

    @Test fun an_exit_and_an_entry_in_the_same_update_are_said_as_one_turn_and_the_rooms_operation_is_their_voice() {
        val op = OracleOp(-1, 100.0, 0, 0, 50.0, 140.0, 20.0, false, null, "x", 50, 0.3, 60, OracleLevel.AGRESSIVO)
        fun msg(cmd: OracleCommand, st: OracleState, text: String) = OracleMessage(0, "BTCUSDT", st, text, -1, 0, cmd)
        val v = mind().update(view(cons(-1, -0.5), op), rooms(1), RoomOp(-1, 100.0, 0, 2, RoomPlan(2, 1, 0.4, -3.0)), -1,
            listOf(msg(OracleCommand.SAIA, OracleState.ENCERRADA, "Leitura virou para venda"), msg(OracleCommand.VENDA, OracleState.ATIVA, "VENDA VALIDADA")), OracleWisdom(), 10_000)
        val l = v.talk.first { it.tone == -1 }; assertTrue(l.text.startsWith("Fecha a compra e vira: VENDA")); assertEquals("Oráculo: fecha e vira. venda. Agora.", l.spoken)
        assertEquals(-1, v.voices.last().dir)
        // the rooms' reading (buy) has left their open sell: the Oráculo does not claim to be whole, and says why
        assertTrue(!l.text.contains("inteiro")); assertTrue(v.verdict.contains("a leitura delas já mudou"))
    }

    @Test fun the_rules_only_veto_when_switched_on_but_always_report() {
        val off = OracleWisdom(false, false, false); val on = OracleWisdom(true, true, true)
        for (w in listOf(off, on)) { w.onTrade(trade(1, -5.0)); w.onTrade(trade(1, -5.0)); repeat(4) { w.onEntry(1000L * it) } }
        assertEquals("", off.veto(1, 5000, -1)); assertEquals(3, off.notes(1, 5000, -1).size)
        assertTrue(on.veto(1, 5000, -1).contains("salas")); assertTrue(on.veto(1, 5000, 0).contains("serrote"))
        assertTrue(on.veto(1, 5000 + 700_000, 0).contains("perdas")); assertEquals("", on.veto(-1, 5000 + 700_000, 0))
        on.onTrade(trade(1, 3.0)); assertEquals("", on.veto(1, 5000 + 700_000, 0))
    }

    @Test fun trades_between_two_updates_keep_their_extremes_until_drained() {
        val b = CandleBook(); assertNull(b.drainExtremes())
        b.onKline(Candle(60_000, 100.0, 101.0, 99.0, 100.0, 1.0), false)
        b.onTrade(61_000, 103.0); b.onTrade(62_000, 97.0); b.onTrade(63_000, 100.5)
        assertEquals(103.0 to 97.0, b.drainExtremes()); assertNull(b.drainExtremes())
    }

    @Test fun the_rooms_operation_survives_a_restart_and_still_closes_on_time() {
        val a = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false)
        a.update(RoomsView(0, emptyList(), 1, 0, RoomPlan(2, 1000, 0.4, -3.0), 100.0, 2.0), 100.0, 0)
        val saved = a.save(); assertTrue(saved.isNotEmpty())
        val b = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false); assertTrue(b.restore(saved)); assertEquals(a.op, b.op)
        assertEquals(RoomAlertKind.FECHE, b.update(null, 100.0, 120_000).single().kind)
        assertEquals("", b.save()); assertTrue(!RoomsDesk().restore("lixo"))
        // reopened after the time ran out: no target or stop is claimed from today's price, even if it is beyond the old target
        val c = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false); c.restore(saved)
        val late = c.update(RoomsView(0, emptyList(), 1, 0, RoomPlan(2, 1000, 0.4, -3.0), 110.0, 2.0), 110.0, 3_600_000, 110.0, 110.0).first()
        assertTrue(late.why.contains("resultado desconhecido")); assertEquals(RoomsDesk.NO_PRICE, c.trades.single().why)          // no known price: kept out of any sum
        // reopened in time: the extremes since the entry decide, stop first
        val d = RoomsDesk(0, 0, 2.0, 1.0, 0.0, false, false); d.restore(saved); assertTrue(d.restored)
        assertTrue(d.update(RoomsView(0, emptyList(), 1, 0, RoomPlan(2, 1000, 0.4, -3.0), 105.0, 2.0), 105.0, 60_000, 105.0, 97.0).single().why.startsWith("stop")); assertTrue(!d.restored)
    }
    @Test fun with_a_super_view_the_rooms_voice_names_who_sustains_its_side_and_nothing_else_changes() {
        val cl = List(200) { 100_000.0 + 900 * kotlin.math.sin(it / 23.0) + 260 * kotlin.math.sin(it / 5.0) + it * 1.5 }
        val cs = cl.mapIndexed { i, c -> val o = if (i == 0) c else cl[i - 1]; val v = 8.0 + (i % 11); Candle(Fixtures.T0 + i * 60_000L, o, maxOf(o, c) + 6 + i % 5, minOf(o, c) - 6 - i % 3, c, v, 100.0, v * 0.5, c) }
        val sv = SuperRooms.evaluate(cs, cs.last().openTime)!!
        for (d in listOf(1, -1)) {
            val plain = mind().update(view(cons(d, 0.5 * d)), rooms(d), null, d, emptyList(), OracleWisdom(), 10_000); val sup = mind().update(view(cons(d, 0.5 * d)), rooms(d), null, d, emptyList(), OracleWisdom(), 10_000, sv)
            assertEquals(plain.dir, sup.dir); assertEquals(plain.verdict, sup.verdict); assertEquals(plain.talk.map { it.text }, sup.talk.map { it.text }); assertEquals(plain.voices.dropLast(1), sup.voices.dropLast(1))
            val names = sv.rooms.filter { it.dir == d }.map { it.name }; val detail = sup.voices.last().detail
            assertTrue(detail.startsWith(plain.voices.last().detail)); assertTrue(detail.contains("consenso ponderado")); assertTrue(names.all { detail.contains(it) })
            assertTrue(if (names.isEmpty()) detail.contains("nenhuma sala sustenta") else detail.contains("sustenta"))
        }
        // no side in the rooms: nothing to sustain, the detail is the plain one
        assertEquals(mind().update(view(cons(1, 0.5)), rooms(0), null, 1, emptyList(), OracleWisdom(), 10_000).voices.last().detail, mind().update(view(cons(1, 0.5)), rooms(0), null, 1, emptyList(), OracleWisdom(), 10_000, sv).voices.last().detail)
    }
}
