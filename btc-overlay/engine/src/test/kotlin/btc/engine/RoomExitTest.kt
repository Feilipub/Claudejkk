package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomExitTest {
    private fun flat(n: Int = 40, px: Double = 100_000.0) = List(n) { Candle(it * 60_000L, px, px + 5, px - 5, px + (if (it % 2 == 0) 2 else -2), 1.0) }
    private val plan = RoomPlan(5, 500, 0.5, 1.0)
    private fun view(dir: Int, px: Double, t: Long) = RoomsView(t, emptyList(), dir, 1, plan, px, 40.0)

    @Test fun `the giveback lock closes a winner that returns, and never fires before it is armed`() {
        val cs = flat(); val t0 = cs.last().openTime + 60_000; val dk = RoomsDesk(0, 0, 3.0, 1.5, 0.0, false, false, RoomExit.SHIPPED)
        assertEquals(RoomAlertKind.ENTRADA, dk.update(view(1, 100_000.0, t0), 100_000.0, t0, closed = cs).single().kind)
        assertTrue(dk.update(view(1, 99_995.0, t0 + 1000), 99_995.0, t0 + 1000, closed = cs).isEmpty(), "not armed: a small move against is not an exit")
        assertTrue(dk.update(view(1, 100_020.0, t0 + 2000), 100_020.0, t0 + 2000, closed = cs).isEmpty()); assertNotNull(dk.exitView); assertTrue(!dk.exitView!!.trail.isNaN())
        val out = dk.update(view(1, 100_011.0, t0 + 3000), 100_011.0, t0 + 3000, closed = cs).single()
        assertEquals(RoomAlertKind.FECHE, out.kind); assertTrue(out.why.startsWith("SAÍDA CALCULADA")); assertEquals("DEVOLUCAO", dk.trades.single().why); assertNull(dk.op)
    }

    @Test fun `with the rules off or without candles the desk behaves as before`() {
        val cs = flat(); val t0 = cs.last().openTime + 60_000
        for (dk in listOf(RoomsDesk(0, 0, 3.0, 1.5, 0.0, false, false), RoomsDesk(0, 0, 3.0, 1.5, 0.0, false, false, RoomExit.SHIPPED))) { val c = if (dk.exitCfg.any) null else cs
            dk.update(view(1, 100_000.0, t0), 100_000.0, t0, closed = c); dk.update(view(1, 100_020.0, t0 + 2000), 100_020.0, t0 + 2000, closed = c)
            assertTrue(dk.update(view(1, 100_011.0, t0 + 3000), 100_011.0, t0 + 3000, closed = c).isEmpty()); assertNotNull(dk.op) }
    }
}
