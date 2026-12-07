package btc.engine

import kotlin.test.*

class ExecutionTest {
    private val t = RF.NOON; private val btc = Instrument.BTCUSDT
    private fun engine(b: Broker, mode: Mode, ready: Readiness = Readiness(RF.let { 30 }, 20, true, true)) = ExecutionEngine(b, CapitalProtection(RF.limits), mode, ready)
    private fun fake(venue: Venue = Venue.DEMO) = RF.FakeBroker(venue).apply { snap = RF.snapshot(); afterOpen = BrokerPosition("BTCUSDT", 1, 0.05, 60_002.0) }

    @Test fun observerNeverSendsAnything() {
        val b = fake(); val o = engine(b, Mode.OBSERVADOR).onPlan(RF.request(), t, 100)
        assertEquals(ExecStatus.NADA, o.status); assertEquals(0, b.opens)
    }
    @Test fun copilotWaitsForTheUser() {
        val b = fake(); val e = engine(b, Mode.COPILOTO)
        assertEquals(ExecStatus.AGUARDANDO_APROVACAO, e.onPlan(RF.request(), t, 100).status); assertEquals(0, b.opens)
        val o = e.approve(t + 5_000, 100); assertEquals(ExecStatus.EXECUTADA, o.status); assertEquals(1, b.opens); assertEquals(60_002.0, o.price)
        assertEquals(ExecStatus.NADA, e.approve(t + 6_000, 100).status); assertEquals(1, b.opens)
    }
    @Test fun oldApprovalIsRefused() {
        val b = fake(); val e = engine(b, Mode.COPILOTO); e.onPlan(RF.request(), t, 100)
        assertEquals(ExecStatus.BLOQUEADA, e.approve(t + 25_000, 100).status); assertEquals(0, b.opens)
    }
    @Test fun autonomousNeedsExplicitActivationAndLimits() {
        val b = fake(); val e = engine(b, Mode.AUTONOMO)
        assertEquals(ExecStatus.AGUARDANDO_APROVACAO, e.onPlan(RF.request("a"), t, 100).status); assertEquals(0, b.opens)
        e.reject(); assertNull(e.enableAuto(t))
        assertEquals(ExecStatus.EXECUTADA, e.onPlan(RF.request("b"), t, 100).status); assertEquals(1, b.opens)
        val noLimits = ExecutionEngine(fake(), CapitalProtection(null), Mode.AUTONOMO, Readiness(30, 20, true, true))
        assertNotNull(noLimits.enableAuto(t)); assertFalse(noLimits.autoEnabled)
        assertNotNull(engine(fake(), Mode.COPILOTO).enableAuto(t))
    }
    @Test fun realAccountNeedsOnlyTheUsersExplicitActivation() {
        fun gate(r: Readiness) = ExecutionEngine(fake(Venue.REAL), CapitalProtection(RF.limits), Mode.AUTONOMO, r).enableAuto(t)
        assertTrue("explicitamente" in gate(Readiness())!!); assertTrue("explicitamente" in gate(Readiness(30, 20))!!)
        assertNull(gate(Readiness(realEnabledByUser = true)), "the practice run is a recommendation, not a lock")
        assertNull(ExecutionEngine(PaperBroker(), CapitalProtection(RF.limits), Mode.AUTONOMO).enableAuto(t), "paper trading is always available")
        val e = ExecutionEngine(fake(Venue.REAL), CapitalProtection(RF.limits), Mode.COPILOTO, Readiness()); e.onPlan(RF.request(), t, 100)
        assertEquals(ExecStatus.BLOQUEADA, e.approve(t, 100).status, "without the activation nothing reaches a real account")
        assertTrue("paper" in Readiness(realEnabledByUser = true).advice(Venue.REAL)!!); assertTrue("demo" in Readiness(30, 0).advice(Venue.REAL)!!)
        assertNull(Readiness(30, 20).advice(Venue.REAL)); assertNull(Readiness().advice(Venue.PAPER))
    }
    @Test fun tenValidationsAndEachOneCanFail() {
        val e = engine(fake(), Mode.COPILOTO)
        fun failed(req: OrderRequest = RF.request(), snap: BrokerSnapshot? = RF.snapshot(), age: Long = 100) = e.validate(req, snap, t, age).filter { !it.ok }.map { it.name }
        assertEquals(10, e.validate(RF.request(), RF.snapshot(), t, 100).size); assertEquals(emptyList(), failed())
        assertEquals(listOf("Plataforma"), failed(snap = RF.snapshot(confident = false)))
        assertTrue("Plataforma" in failed(snap = null))
        assertEquals(listOf("Ativo"), failed(snap = RF.snapshot(symbol = "ETHUSDm"))); assertEquals(listOf("Ativo"), failed(snap = RF.snapshot(symbol = null)))
        assertEquals(listOf("Timeframe M1"), failed(snap = RF.snapshot(tf = "M5")))
        assertEquals(listOf("Direção"), failed(RF.request().let { it.copy(stop = it.target) }))
        assertEquals(listOf("Volume", "Limite de risco"), failed(RF.request(lots = 2.0)))
        assertEquals(listOf("Spread", "Limite de risco"), failed(snap = RF.snapshot(ask = 60_030.0)))
        assertEquals(listOf("Spread"), failed(RF.request(price = 59_900.0)), "price ran away from the plan: slippage")
        assertEquals(listOf("Limite de risco"), failed(RF.request(lots = 0.9, dist = 100.0)))
        assertEquals(listOf("Limite de risco"), failed(age = 9_000))
        assertEquals(listOf("Sem ordem duplicada"), failed(snap = RF.snapshot(position = BrokerPosition("BTCUSDT", 1, 0.05, 1.0))).filter { it == "Sem ordem duplicada" })
        assertEquals(listOf("Sem ordem duplicada"), failed(snap = RF.snapshot(pending = 1)))
        val other = ExecutionEngine(fake(), CapitalProtection(RF.limits), Mode.COPILOTO, Readiness(30, 20, true, true), expectedAccount = "999")
        assertEquals(listOf("Conta"), other.validate(RF.request(), RF.snapshot(), t, 100).filter { !it.ok }.map { it.name })
    }
    @Test fun theSameOrderIsNeverSentTwice() {
        val b = fake(); val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        assertEquals(ExecStatus.EXECUTADA, e.onPlan(RF.request("x"), t, 100).status)
        b.snap = RF.snapshot()                                                // the position was closed meanwhile
        assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request("x"), t + 120_000, 100).status); assertEquals(1, b.opens)
    }
    @Test fun noConfirmationMeansNoRetryAndSafeState() {
        val b = fake().apply { afterOpen = null; result = OrderResult(OrderState.DESCONHECIDO) }; val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        val o = e.onPlan(RF.request("x"), t, 100)
        assertEquals(ExecStatus.SEM_CONFIRMACAO, o.status); assertEquals(1, b.opens); assertFalse(e.autoEnabled)
        assertNotNull(e.protection.state.safeReason)
        assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request("y"), t + 120_000, 100).status); assertEquals(1, b.opens, "nothing is clicked again blindly")
        e.reconcile(t); e.enableAuto(t); b.afterOpen = BrokerPosition("BTCUSDT", 1, 0.05, 60_002.0)
        assertEquals(ExecStatus.EXECUTADA, e.onPlan(RF.request("z"), t + 240_000, 100).status)
    }
    @Test fun aClickThatReportsSuccessIsStillCheckedAgainstTheBroker() {
        val b = fake().apply { afterOpen = null }; val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        assertEquals(ExecStatus.SEM_CONFIRMACAO, e.onPlan(RF.request(), t, 100).status)
        val w = fake().apply { afterOpen = BrokerPosition("BTCUSDT", -1, 0.05, 60_000.0) }; val e2 = engine(w, Mode.AUTONOMO); e2.enableAuto(t)
        assertEquals(ExecStatus.SEM_CONFIRMACAO, e2.onPlan(RF.request(), t, 100).status, "a position in the wrong direction is an inconsistency")
    }
    @Test fun refusalIsReportedAndCountsNoTrade() {
        val b = fake().apply { result = OrderResult(OrderState.RECUSADA, message = "Not enough money") }; val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        val o = e.onPlan(RF.request(), t, 100); assertEquals(ExecStatus.RECUSADA, o.status); assertTrue("Not enough money" in o.message)
        assertEquals(0, e.protection.state.dayTrades); assertNull(e.protection.state.safeReason)
    }
    @Test fun communicationFailureBlocks() {
        val b = fake().apply { snap = null }; val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request(), t, 100).status); assertEquals(0, b.opens)
    }
    @Test fun emergencyStopsEverything() {
        val b = fake(); val e = engine(b, Mode.AUTONOMO); e.enableAuto(t); e.onPlan(RF.request("a"), t, 100)
        val done = e.emergency(t + 1000, btc, closePositions = true)
        assertFalse(e.autoEnabled); assertEquals(1, b.closes); assertNull(b.snap!!.position); assertTrue(done.any { "bloqueadas" in it })
        assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request("b"), t + 600_000, 100).status); assertNotNull(e.enableAuto(t + 600_000))
        val keep = fake(); val e2 = engine(keep, Mode.AUTONOMO); e2.enableAuto(t); e2.onPlan(RF.request("a"), t, 100)
        e2.emergency(t, btc, closePositions = false); assertEquals(0, keep.closes, "closing positions follows the user's configuration")
        val c = fake().apply { cancelOk = false }; assertTrue(engine(c, Mode.COPILOTO).emergency(t, btc, false).any { "não foi possível cancelar" in it })
    }
    @Test fun aTimeoutMessageIsAnUnknownResultNotARefusal() {
        for (m in listOf("Timeout", "No connection", "Sem conexão")) {
            val s = ScreenReader.read(RF.mt5(extra = listOf(ScreenText(m, Box(300, 1500, 700, 1540)))))
            assertEquals(Feedback.RECUSADA, s.feedback); assertTrue(ScreenReader.outcomeUnknown(s.feedbackText), "$m does not say what happened to the order")
        }
        assertFalse(ScreenReader.outcomeUnknown("Not enough money")); assertFalse(ScreenReader.outcomeUnknown("Requote")); assertFalse(ScreenReader.outcomeUnknown(null))
        // what the engine does with that unknown answer: one send, no second one on the next candle, the order kept as unconfirmed
        val b = fake().apply { afterOpen = null; result = OrderResult(OrderState.DESCONHECIDO, message = "Timeout") }; val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        assertEquals(ExecStatus.SEM_CONFIRMACAO, e.onPlan(RF.request("x"), t, 100).status); assertEquals("x", e.unconfirmedRequest?.id)
        assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request("y"), t + 60_000, 100).status); assertEquals(1, b.opens)
    }
    @Test fun theIntentIsHandedOverBeforeTheOrderLeaves() {
        val b = fake(); val e = engine(b, Mode.AUTONOMO); e.enableAuto(t); var opensWhenWritten = -1
        e.onSend = { opensWhenWritten = b.opens }
        e.onPlan(RF.request(lots = 2.0), t, 100); assertEquals(-1, opensWhenWritten, "a blocked order writes nothing")
        assertEquals(ExecStatus.EXECUTADA, e.onPlan(RF.request(), t, 100).status); assertEquals(0, opensWhenWritten, "written before the broker is touched")
    }
    @Test fun anOrderFromBeforeARestartIsUnconfirmedAgain() {
        val b = fake(); val e = engine(b, Mode.AUTONOMO); e.enableAuto(t)
        e.restoreUnconfirmed(RF.request("old", at = t - 600_000), t)
        assertTrue(e.hasUnconfirmed); assertFalse(e.autoEnabled); assertEquals(CapitalProtection.UNCONFIRMED_BEFORE_RESTART, e.protection.state.safeReason)
        e.enableAuto(t); assertEquals(ExecStatus.BLOQUEADA, e.onPlan(RF.request("new"), t + 1_000, 100).status); assertEquals(0, b.opens)
        e.reconcile(t + 2_000); assertFalse(e.hasUnconfirmed); assertNull(e.protection.state.safeReason)
    }
    @Test fun aVenueThatCannotCloseNeverRunsUnattended() {
        val b = object : Broker by fake() { override val canClose get() = false }
        val e = engine(b, Mode.AUTONOMO); assertTrue("Copiloto" in e.enableAuto(t)!!); assertFalse(e.autoEnabled)
    }
    @Test fun paperBrokerPaysTheRealSpreadAndNeverLeavesTheDevice() {
        val p = PaperBroker(); p.onQuote(Quote("BTCUSDT", 60_000.0, 60_006.4, t))
        assertEquals(Venue.PAPER, p.venue)
        assertEquals(60_006.4, p.open(RF.request(lots = 0.07)).price); assertEquals(OrderState.RECUSADA, p.open(RF.request("o2")).state)
        p.onQuote(Quote("BTCUSDT", 60_100.0, 60_106.4, t + 60_000)); p.close(btc)
        val f = p.fills.single(); assertEquals((60_100.0 - 60_006.4) * 0.07, f.pnl, 1e-9); assertEquals(Venue.PAPER, f.venue)
        p.offline = true; assertNull(p.snapshot(btc)); assertEquals(OrderState.DESCONHECIDO, p.open(RF.request("o3")).state)
    }
}
