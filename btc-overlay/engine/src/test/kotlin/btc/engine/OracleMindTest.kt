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
    private fun mind() = OracleMind(6.4) { String.format(java.util.Locale.US, "%.0f", it) }
    private fun trade(dir: Int, net: Double) = OracleTrade(dir, 0, 0, 100.0, 100.0, net, 1, "STOP", 60, OracleLevel.AGRESSIVO)

    @Test fun every_part_on_one_side_is_one_voice_and_a_split_is_said_as_a_split() {
        val a = mind().update(view(cons(1, 0.5)), rooms(1), null, 1, emptyList(), OracleWisdom(), 10_000)
        assertEquals(1, a.dir); assertTrue(a.verdict.startsWith("Uma só voz: COMPRA")); assertTrue(a.talk.first().text.contains("compra"))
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
        assertTrue(a.talk.first().text.contains("+20")); assertEquals(1, a.talk.size)
        assertEquals(1, m.update(view(cons(1, 0.5), op, 21.0, 121.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 21_000).talk.size)
        val c = m.update(view(cons(1, 0.5), op, -15.0, 85.0), rooms(1), null, 1, emptyList(), OracleWisdom(), 30_000)
        assertEquals(2, c.talk.size); assertTrue(c.talk.first().text.contains("stop"))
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
    }
}
