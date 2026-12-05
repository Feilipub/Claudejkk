package btc.engine

import kotlin.test.*

class ProtectionTest {
    private val btc = Instrument.BTCUSDT; private val t = RF.NOON
    private fun ok(p: CapitalProtection, now: Long = t, spread: Double = 2.0, age: Long = 100, exp: Double = 0.0) = p.blocks(now, btc, spread, age, exp)

    @Test fun withoutConfiguredLimitsNothingIsAllowed() {
        assertTrue(ok(CapitalProtection(null)).any { "não configurados" in it })
        assertTrue(ok(CapitalProtection(RF.limits.copy(maxDailyLoss = 0.0))).any { "perda diária" in it })
        assertEquals(0.0, CapitalProtection(null).size(btc, 100.0))
    }
    @Test fun everyLimitBlocks() {
        assertEquals(emptyList(), ok(CapitalProtection(RF.limits)))
        assertTrue(ok(CapitalProtection(RF.limits), age = 6_000).any { "atrasados" in it })
        assertTrue(ok(CapitalProtection(RF.limits), spread = 11.0).any { "spread" in it })
        assertTrue(ok(CapitalProtection(RF.limits), spread = Double.NaN).any { "desconhecido" in it })
        assertTrue(ok(CapitalProtection(RF.limits), exp = 1.0).any { "exposição" in it })
        assertTrue(ok(CapitalProtection(RF.limits.copy(allowedHoursUtc = setOf(3)))).any { "horário" in it })
        assertTrue(CapitalProtection(RF.limits).blocks(RF.NOON + 9 * 3_600_000, Instrument.XAUUSD, 0.2, 100, 0.0).any { "bloqueado" in it })
    }
    @Test fun dailyLossTradesAndStreak() {
        val p = CapitalProtection(RF.limits)
        p.onOpen(t, 0.05); p.onClose(t + 1000, -60.0)
        assertTrue(ok(p, t + 2000).any { "tempo mínimo" in it }); assertFalse(ok(p, t + 120_000).any { "perda diária" in it })
        p.onClose(t + 130_000, -50.0); p.onClose(t + 260_000, -45.0)
        val b = ok(p, t + 600_000); assertTrue(b.any { "perda diária" in it }); assertTrue(b.any { "consecutivas" in it })
        assertEquals(emptyList(), ok(p.also { it.resetLossStreak(t) }, t + 86_400_000), "a new day resets the daily counters")
        val q = CapitalProtection(RF.limits.copy(maxTradesPerDay = 2, minSecondsBetweenTrades = 0)); q.onOpen(t, 0.01); q.onOpen(t, 0.01)
        assertTrue(ok(q).any { "número máximo" in it })
    }
    @Test fun sizeComesFromRiskAndStopOnly() {
        val p = CapitalProtection(RF.limits)
        assertEquals(0.5, p.size(btc, 100.0), 1e-9)                    // 50 / (100 * 1)
        assertEquals(1.0, p.size(btc, 10.0), 1e-9)                     // capped by exposure
        assertEquals(0.0, p.size(btc, 6_000.0), 1e-9)                  // min lot would risk 60 > 50
        assertEquals(0.0, p.size(btc, 0.0)); assertEquals(0.0, p.size(btc, Double.NaN))
        assertEquals(0.05, CapitalProtection(RF.limits).size(Instrument.XAUUSD, 10.0), 1e-9)   // 50 / (10 * 100 oz)
    }
    @Test fun neverBiggerAfterALossNoMartingale() {
        val p = CapitalProtection(RF.limits)
        val first = p.size(btc, 200.0); assertEquals(0.25, first, 1e-9)
        p.onOpen(t, first); p.onClose(t + 1, -50.0)
        assertTrue(p.size(btc, 50.0) <= first, "a tighter stop must not enlarge the position after a loss")
        repeat(5) { p.onOpen(t, p.size(btc, 200.0)); p.onClose(t + 1, -50.0); assertTrue(p.size(btc, 20.0) <= first) }
        p.onOpen(t, 0.25); p.onClose(t + 1, +80.0)
        assertEquals(1.0, p.size(btc, 20.0), 1e-9, "after a win the size is again risk / stop, capped by exposure")
    }
    @Test fun emergencyAndSafeStateBlockUntilTheUserClears() {
        val p = CapitalProtection(RF.limits)
        p.emergencyStop(t); assertTrue(ok(p).any { "EMERGÊNCIA" in it }); assertTrue(ok(p, t + 86_400_000 * 3).any { "EMERGÊNCIA" in it })
        p.clearEmergency(t); assertEquals(emptyList(), ok(p))
        p.enterSafeState(t, "conexão perdida"); assertTrue(ok(p).any { "conexão perdida" in it }); p.leaveSafeState(t); assertEquals(emptyList(), ok(p))
        assertTrue(p.log().any { "EMERGÊNCIA" in it }, "the log survives the emergency")
    }
    @Test fun unknownResultNeverReachesTheDailyLossOrTheStreak() {
        val p = CapitalProtection(RF.limits); p.onClose(t, -100.0); p.onClose(t, Double.NaN); p.onCloseUnknown(t)
        assertEquals(-100.0, p.state.dayPnl); assertEquals(1, p.state.consecutiveLosses); assertTrue(p.state.lastWasLoss)
        p.onClose(t, -60.0); assertTrue(ok(p, t + 120_000).any { "perda diária" in it }, "the daily loss limit must still work after an unknown result")
    }
    @Test fun theFirstSafeReasonIsKeptAndOnlyConnectionLossGivesWay() {
        val p = CapitalProtection(RF.limits)
        p.enterSafeState(t, "fechamento automático falhou"); p.enterSafeState(t, CapitalProtection.CONNECTION_LOST); p.enterSafeState(t, "outra")
        assertEquals("fechamento automático falhou", p.state.safeReason)
        val q = CapitalProtection(RF.limits); q.enterSafeState(t, CapitalProtection.CONNECTION_LOST); q.enterSafeState(t, "fechamento sem confirmação")
        assertEquals("fechamento sem confirmação", q.state.safeReason, "a real problem replaces the self-clearing reason")
    }
}
