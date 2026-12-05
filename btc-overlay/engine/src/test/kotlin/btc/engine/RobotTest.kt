package btc.engine

import kotlin.test.*

class RobotTest {
    private val btc = Instrument.BTCUSDT
    private class Rig(mode: Mode, auto: Boolean, limits: RiskLimits? = RF.limits.copy(minSecondsBetweenTrades = 0, maxTradesPerDay = 50, maxDailyLoss = 1e9, maxConsecutiveLosses = 99)) {
        val paper = PaperBroker(); val prot = CapitalProtection(limits); val exec = ExecutionEngine(paper, prot, mode); val perf = PerformanceBook()
        val robot = Robot(Instrument.BTCUSDT, EngineConfig(), Council(), exec, perf)
        val states = ArrayList<RobotState>(); val outs = ArrayList<RobotOutput>()
        init { robot.paused = false; if (auto) assertNull(exec.enableAuto(0)) }
        /** Feeds candles one closed bar at a time, with the quote at each close (spread 2). */
        fun run(cs: List<Candle>, from: Int = 100, connected: (Int) -> Boolean = { true }, each: (Int, RobotOutput) -> Unit = { _, _ -> }) {
            for (i in from until cs.size) {
                val q = Quote("BTCUSDT", cs[i].close - 1, cs[i].close + 1, cs[i].openTime + 59_000); paper.onQuote(q)
                val o = robot.update(cs.subList(0, i + 1), true, q, q.time, 100, connected(i)); states += o.state; outs += o; each(i, o)
            }
        }
    }
    private val market = Fixtures.withFlow(Fixtures.upThenCrash())

    @Test fun startsPausedAndWarmsUpBeforeDeciding() {
        val r = Robot(btc, EngineConfig(), Council(), ExecutionEngine(PaperBroker(), CapitalProtection(RF.limits)))
        assertEquals(RobotState.PAUSADO, r.update(market.subList(0, 200), true, null, RF.NOON, 100).state)
        r.paused = false
        val o = r.update(market.subList(0, 40), true, null, RF.NOON, 100); assertEquals(RobotState.ANALISANDO, o.state); assertNull(o.decision); assertTrue("aquecendo" in o.message)
    }
    @Test fun observerAnalysesButNeverTrades() {
        val g = Rig(Mode.OBSERVADOR, false); g.run(market)
        assertTrue(g.outs.any { it.decision?.dir != 0 && it.decision != null }, "the council must find at least one entry in this market")
        assertEquals(0, g.paper.fills.size); assertNull(g.paper.snapshot(btc)!!.position); assertTrue(g.states.none { it == RobotState.POSICAO_ABERTA })
        assertTrue(g.outs.filter { it.plan != null }.all { it.exec?.status == ExecStatus.NADA })
    }
    @Test fun copilotPreparesAndWaitsForApproval() {
        val g = Rig(Mode.COPILOTO, false); var approved = false
        g.run(market) { _, o -> if (!approved && o.state == RobotState.PREPARANDO) { assertNull(g.paper.snapshot(btc)!!.position); assertEquals(ExecStatus.EXECUTADA, g.robot.approve(o.time + 1_000, 100).status); approved = true } }
        assertTrue(approved); assertTrue(g.states.any { it == RobotState.POSICAO_ABERTA })
    }
    @Test fun paperAutonomousTradesAreRiskSizedProtectedAndRecorded() {
        val g = Rig(Mode.AUTONOMO, true); var checked = 0
        g.run(market) { _, o -> val p = o.position; if (p != null) { checked++
            assertTrue((o.stop - p.entryPrice) * p.dir < 0 && (o.target - p.entryPrice) * p.dir > 0)
            assertTrue(kotlin.math.abs(p.entryPrice - o.stop) * o.positionLots * btc.contractSize <= 50.0 * 1.0001, "risk above the limit") } }
        assertTrue(checked > 0, "no position was ever opened"); assertTrue(g.robot.closed.isNotEmpty())
        for (f in g.robot.closed) { assertEquals(Venue.PAPER, f.venue); assertTrue(f.reason.isNotEmpty()) }
        assertEquals(g.robot.closed.sumOf { it.pnl }, g.prot.state.dayPnl + 0.0, 1e-6)
        assertEquals(g.robot.closed.size, g.exec.readiness.paperTrades); assertEquals(0, g.exec.readiness.demoTrades)
        assertTrue(g.outs.none { it.position != null && it.plan != null })
        // one decision per closed candle, at most one order per candle
        assertEquals(g.paper.fills.size, g.paper.fills.map { it.entryTime / 60_000 }.distinct().size)
    }
    @Test fun neverInvertsDirectlyFromOnePositionToTheOpposite() {
        val g = Rig(Mode.AUTONOMO, true); var prev = 0
        g.run(market) { _, o -> val d = o.position?.dir ?: 0; assertFalse(prev != 0 && d != 0 && d != prev, "position flipped without being flat first"); prev = d }
    }
    @Test fun stopIsHitBetweenCandles() {
        val g = Rig(Mode.AUTONOMO, true); var done = false
        g.run(market) { i, o -> val p = o.position
            if (!done && p != null) { done = true
                val bad = o.stop - p.dir * 5.0; val q = Quote("BTCUSDT", bad - 1, bad + 1, market[i].openTime + 59_500); g.paper.onQuote(q)
                val after = g.robot.update(market.subList(0, i + 1), true, q, q.time, 100)
                assertNull(after.position); assertEquals("stop técnico", g.robot.closed.last().reason); assertTrue(g.robot.closed.last().pnl < 0); assertTrue(g.prot.state.lastWasLoss)
            } }
        assertTrue(done)
    }
    @Test fun lossLimitsStopTheRobot() {
        val g = Rig(Mode.AUTONOMO, true, RF.limits.copy(minSecondsBetweenTrades = 0, maxConsecutiveLosses = 1, maxDailyLoss = 1e9)); var stopped = false
        g.run(market) { i, o -> val p = o.position
            if (!stopped && p != null) { stopped = true; val bad = o.stop - p.dir * 5.0; val q = Quote("BTCUSDT", bad - 1, bad + 1, market[i].openTime + 59_500); g.paper.onQuote(q); g.robot.update(market.subList(0, i + 1), true, q, q.time, 100) } }
        assertEquals(1, g.robot.closed.size, "after the allowed losing streak no new trade may open"); assertTrue(g.outs.last().blocks.any { "consecutivas" in it })
        assertTrue(g.outs.last().decision!!.vetoed || g.outs.last().decision!!.dir == 0)
    }
    @Test fun withoutLimitsNothingIsExecutedEvenInPaper() {
        val g = Rig(Mode.COPILOTO, false, limits = null); g.run(market)
        assertEquals(0, g.paper.fills.size); assertTrue(g.outs.all { it.position == null }); assertTrue(g.outs.last().blocks.any { "não configurados" in it })
        assertTrue(g.outs.mapNotNull { it.decision }.all { it.vetoed })
    }
    @Test fun lostConnectionIsASafeStateAndRecovers() {
        val g = Rig(Mode.AUTONOMO, true)
        g.run(market.subList(0, 180), connected = { it < 150 })
        assertTrue(g.outs.last().blocks.any { "conexão perdida" in it }); assertTrue("estado seguro" in g.outs.last().message)
        val opened = g.paper.fills.size + (if (g.paper.snapshot(btc)!!.position != null) 1 else 0)
        g.run(market.subList(0, 185), from = 180); assertTrue(g.outs.last().blocks.none { "conexão" in it })
        assertTrue(opened >= 0)
    }
    @Test fun emergencyPausesAndBlocks() {
        val g = Rig(Mode.AUTONOMO, true); var fired = false
        g.run(market) { _, o -> if (!fired && o.position != null) { fired = true; g.exec.emergency(o.time, btc, closePositions = true) } }
        assertTrue(fired); assertEquals(RobotState.PAUSADO, g.outs.last().state); assertFalse(g.exec.autoEnabled); assertNull(g.paper.snapshot(btc)!!.position)
        assertEquals(1, g.paper.fills.size, "no trade after the emergency stop")
    }
    @Test fun agentsAreScoredOnlyOnObservedOutcomes() {
        val g = Rig(Mode.OBSERVADOR, false); g.run(market)
        val scored = (1..12).sumOf { g.perf.total(it, btc, Sample.VALIDACAO).n }; val called = g.outs.mapNotNull { it.decision }.distinct().dropLast(PerformanceBook.HORIZON).sumOf { d -> d.reports.count { it.dir != 0 && it.agent != Agents.MASTER } }
        assertTrue(scored > 0); assertEquals(called, scored); assertEquals(0, g.perf.total(1, btc, Sample.TREINO).n); assertEquals(0, g.perf.total(Agents.MASTER, btc, Sample.VALIDACAO).n)
    }
    @Test fun goldRunsOnBrokerQuotesOnly() {
        val qc = QuoteCandles(); val t = RF.NOON
        for (m in 0 until 140) for (s in listOf(5, 25, 45)) { val p = 2650.0 + m * 0.12 + (s - 25) * 0.002; qc.onQuote(Quote("XAUUSD", p - 0.1, p + 0.1, t + m * 60_000L + s * 1000L)) }
        val paper = PaperBroker(); val exec = ExecutionEngine(paper, CapitalProtection(RF.limits.copy(maxSpread = 0.5)), Mode.OBSERVADOR)
        val robot = Robot(Instrument.XAUUSD, EngineConfig(), Council(), exec); robot.paused = false
        val q = Quote("XAUUSD", 2666.6, 2666.8, t + 139 * 60_000L + 50_000); paper.onQuote(q)
        val o = robot.update(qc.candles(), false, q, q.time, 100)
        val by = o.decision!!.reports.associateBy { it.agent }
        for (k in listOf(3, 8, 10, 11)) assertEquals(Stance.INDISPONIVEL, by[k]!!.stance)
        assertNotEquals(Stance.INDISPONIVEL, by[12]!!.stance); assertNotEquals(Stance.INDISPONIVEL, by[1]!!.stance); assertEquals(4, o.decision!!.unavailable)
    }
    /** A demo robot holding a long position opened through the scripted broker, with a wide stop and target. */
    private class Held(limits: RiskLimits = RF.limits.copy(minSecondsBetweenTrades = 0)) {
        val broker = RF.FakeBroker().apply { snap = RF.snapshot(); afterOpen = BrokerPosition("BTCUSDT", 1, 0.01, 60_002.0) }
        val prot = CapitalProtection(limits); val exec = ExecutionEngine(broker, prot, Mode.AUTONOMO, Readiness(30, 0, false, true))
        val robot = Robot(Instrument.BTCUSDT, EngineConfig(), Council(), exec); val t = RF.NOON
        val quote = Quote("BTCUSDT", 59_900.0, 59_902.0, t)
        init {
            assertNull(exec.enableAuto(t))
            // entry through the public Copiloto path of the engine: plan -> approve
            val plan = Robot::class.java.getDeclaredField("plan").apply { isAccessible = true }
            plan.set(robot, Plan(1, 60_002.0, 56_002.0, 66_002.0, 0.01, 40.0, 60.0, 0.02))
            exec.mode = Mode.COPILOTO; assertEquals(ExecStatus.AGUARDANDO_APROVACAO, exec.onPlan(RF.request("h", lots = 0.01, dist = 4_000.0), t, 100).status)
            assertEquals(ExecStatus.EXECUTADA, robot.approve(t + 1_000, 100).status); exec.mode = Mode.AUTONOMO; assertNotNull(robot.position)
        }
        fun update(q: Quote?, connected: Boolean = true, at: Long = t + 2_000) = robot.update(emptyList(), true, q, at, 100, connected)
    }
    @Test fun exitWithoutPriceUsesTheLastQuoteAndIsLabelledApproximate() {
        val h = Held(); h.update(h.quote)                                        // the robot has seen a quote
        h.broker.closeResult = OrderResult(OrderState.EXECUTADA, Double.NaN)
        assertTrue("fechada" in h.robot.closeByUser(h.t + 3_000))
        val f = h.robot.closed.single(); assertEquals(59_900.0, f.exit); assertFalse(f.pnl.isNaN()); assertTrue("aproximado" in f.reason)
        assertEquals((59_900.0 - 60_002.0) * 0.01 * Instrument.BTCUSDT.contractSize, h.prot.state.dayPnl, 1e-9); assertEquals(1, h.prot.state.consecutiveLosses); assertNull(h.prot.state.safeReason)
    }
    @Test fun exitWithNoPriceAtAllBlocksEntriesAndNeverPoisonsTheDailyLoss() {
        val h = Held(); h.prot.onClose(h.t, -40.0)                                // one loss already counted today
        h.broker.closeResult = OrderResult(OrderState.EXECUTADA, Double.NaN)
        h.robot.closeByUser(h.t + 3_000)                                          // no quote was ever seen
        assertNull(h.robot.position); assertTrue(h.robot.closed.single().pnl.isNaN()); assertTrue("desconhecido" in h.robot.closed.single().reason)
        assertEquals(-40.0, h.prot.state.dayPnl); assertEquals(1, h.prot.state.consecutiveLosses, "an unknown result must not reset the streak")
        assertFalse(h.exec.autoEnabled); assertEquals(0, h.exec.readiness.demoTrades)
        assertTrue(h.update(h.quote).blocks.any { "resultado da última operação desconhecido" in it })
    }
    @Test fun aDoubtfulReadBackDoesNotConfirmTheClose() {
        val h = Held(); h.update(h.quote); h.broker.confidentAfterClose = false
        assertTrue("falhou" in h.robot.closeByUser(h.t + 3_000)); assertNotNull(h.robot.position); assertTrue(h.robot.closeFailed)
        assertFalse(h.exec.autoEnabled); assertTrue(h.robot.closed.isEmpty()); assertEquals(0.0, h.prot.state.dayPnl)
    }
    @Test fun reconnectionOnlyClearsTheSafeStateItSet() {
        val h = Held(); h.prot.enterSafeState(h.t, "fechamento automático falhou")
        h.update(h.quote, connected = false); assertEquals("fechamento automático falhou", h.prot.state.safeReason)
        assertTrue(h.update(h.quote, connected = true).blocks.any { "fechamento automático falhou" in it }, "a reconnection must not clear a more serious reason")
        h.exec.reconcile(h.t); assertNull(h.prot.state.safeReason)
        h.update(h.quote, connected = false); assertEquals(CapitalProtection.CONNECTION_LOST, h.prot.state.safeReason)
        h.update(h.quote, connected = true); assertNull(h.prot.state.safeReason)
    }
    @Test fun aPositionThatVanishesDisarmsTheAutomation() {
        val h = Held(); h.update(h.quote); h.broker.snap = RF.snapshot()            // the platform no longer lists it
        val o = h.update(h.quote)
        assertNull(o.position); assertFalse(h.exec.autoEnabled); assertTrue(o.blocks.any { "sumiu da plataforma" in it }); assertTrue("fora do robô" in h.robot.closed.single().reason)
    }
    @Test fun aPositionThatVanishesWithNoQuoteEverSeenIsNeverPricedAtItsEntry() {
        val h = Held(); h.broker.snap = RF.snapshot()
        val o = h.update(null)
        assertNull(o.position); assertTrue(h.robot.closed.single().pnl.isNaN(), "the entry price is not an exit price"); assertEquals(0.0, h.prot.state.dayPnl)
        assertTrue(o.blocks.any { "desconhecido" in it })
    }

    // ---- F1: the tap of an unconfirmed order lands late ----
    /** A demo robot in AUTO whose scripted platform shows nothing after the order: the result is unknown. */
    private class Unanswered(at: Long = RF.NOON) {
        val broker = RF.FakeBroker().apply { snap = RF.snapshot(); afterOpen = null; result = OrderResult(OrderState.DESCONHECIDO) }
        val prot = CapitalProtection(RF.limits.copy(minSecondsBetweenTrades = 0)); val exec = ExecutionEngine(broker, prot, Mode.AUTONOMO, Readiness(30, 0, false, true))
        val robot = Robot(Instrument.BTCUSDT, EngineConfig(), Council(), exec); val saved = ArrayList<SavedPosition?>(); val t = at
        val req = RF.request("u", lots = 0.01, dist = 4_000.0, at = t); val quote = Quote("BTCUSDT", 60_000.0, 60_002.0, t)
        init {
            robot.journal = { saved += it }; robot.paused = false; assertNull(exec.enableAuto(t))
            assertEquals(ExecStatus.SEM_CONFIRMACAO, exec.onPlan(req, t, 100).status); assertEquals(1, broker.opens)
        }
        fun update(at: Long, q: Quote? = quote) = robot.update(emptyList(), true, q, at, 100)
    }
    @Test fun theLatePositionOfAnUnconfirmedOrderIsAdoptedWithItsOwnStop() {
        val u = Unanswered()
        assertEquals(false, u.saved.single()!!.confirmed, "the intent is on disk before the tap"); assertEquals(u.req.stop, u.saved.single()!!.stop)
        assertNull(u.update(u.t + 2_000).position); assertTrue(u.exec.hasUnconfirmed); assertFalse(u.exec.autoEnabled)
        u.broker.snap = RF.snapshot(position = BrokerPosition("BTCUSDT", 1, 0.01, 60_010.0))          // the tap landed at second 8
        val o = u.update(u.t + 8_000)
        assertEquals(60_010.0, o.position!!.entryPrice); assertEquals(0.01, o.positionLots); assertEquals(u.req.stop + 8.0, o.stop, 1e-9); assertEquals(u.req.target + 8.0, o.target, 1e-9)
        assertFalse(u.exec.hasUnconfirmed); assertFalse(u.exec.autoEnabled, "taking the position over never re-arms the automation")
        assertNotNull(u.prot.state.safeReason, "the safe state stays until the user looks"); assertEquals(1, u.prot.state.dayTrades)
        assertTrue(u.saved.last()!!.confirmed); assertEquals(60_010.0, u.saved.last()!!.entry); assertEquals(1, u.broker.opens, "no second order")
        // and it is protected from now on: the stop closes it
        val bad = Quote("BTCUSDT", o.stop - 5, o.stop - 3, u.t + 9_000)
        assertNull(u.update(u.t + 9_000, bad).position); assertEquals(1, u.broker.closes); assertEquals("stop técnico", u.robot.closed.single().reason); assertNull(u.saved.last())
    }
    @Test fun anUnrelatedOrLatePositionIsNotAdopted() {
        val wrong = Unanswered(); wrong.broker.snap = RF.snapshot(position = BrokerPosition("BTCUSDT", -1, 0.01, 60_000.0))
        assertNull(wrong.update(wrong.t + 5_000).position); assertTrue(wrong.exec.hasUnconfirmed)
        val late = Unanswered(); late.broker.snap = RF.snapshot(position = BrokerPosition("BTCUSDT", 1, 0.01, 60_010.0))
        assertNull(late.update(late.t + 61_000).position, "after a minute it could be anything: the user decides"); assertTrue(late.exec.hasUnconfirmed)
        assertFalse(late.saved.last()!!.confirmed, "the intent stays on disk")
    }

    // ---- F2: what is written, and what a restart does with it ----
    @Test fun thePositionIsWrittenWhenItOpensAndErasedWhenItSettles() {
        val broker = RF.FakeBroker().apply { snap = RF.snapshot(); afterOpen = BrokerPosition("BTCUSDT", 1, 0.01, 60_005.0) }
        val exec = ExecutionEngine(broker, CapitalProtection(RF.limits), Mode.COPILOTO, Readiness(30, 0, false, true))
        val robot = Robot(btc, EngineConfig(), Council(), exec); val saved = ArrayList<SavedPosition?>(); robot.journal = { saved += it }
        val req = RF.request("j", lots = 0.01, dist = 4_000.0)
        exec.onPlan(req, RF.NOON, 100); assertTrue(saved.isEmpty(), "nothing is written for an order that only waits for approval")
        assertEquals(ExecStatus.EXECUTADA, robot.approve(RF.NOON + 1_000, 100).status)
        assertEquals(listOf(false, true), saved.map { it!!.confirmed }); val s = saved.last()!!
        assertEquals(SavedPosition("BTCUSDT", Venue.DEMO, 1, 0.01, 60_005.0, s.entryTime, s.entryBar, req.stop + 3.0, req.target + 3.0, true), s)
        assertTrue("fechada" in robot.closeByUser(RF.NOON + 5_000)); assertNull(saved.last())
        // a refused order leaves nothing behind
        val no = RF.FakeBroker().apply { snap = RF.snapshot(); result = OrderResult(OrderState.RECUSADA, message = "Requote") }
        val e2 = ExecutionEngine(no, CapitalProtection(RF.limits), Mode.COPILOTO, Readiness(30, 0, false, true)); val r2 = Robot(btc, EngineConfig(), Council(), e2); val w = ArrayList<SavedPosition?>(); r2.journal = { w += it }
        e2.onPlan(RF.request("k", lots = 0.01, dist = 4_000.0), RF.NOON, 100); assertEquals(ExecStatus.RECUSADA, r2.approve(RF.NOON + 1_000, 100).status)
        assertEquals(2, w.size); assertFalse(w[0]!!.confirmed); assertNull(w[1])
    }
    /** A demo robot rebuilt after a restart from a position saved an hour earlier; the platform has not shown it yet. */
    private class Restarted(confirmed: Boolean = true) {
        val t = RF.NOON; val then = t - 3_600_000
        val sv = SavedPosition("BTCUSDT", Venue.DEMO, 1, 0.01, 60_002.0, then, then / 60_000, 56_002.0, 66_002.0, confirmed)
        val held = BrokerPosition("BTCUSDT", 1, 0.01, 60_002.0)
        /** unverified + the believed position: what the screen broker reports for a restored position it has not read. */
        val broker = RF.FakeBroker().apply { unverified = confirmed; snap = RF.snapshot(position = if (confirmed) held else null) }
        val prot = CapitalProtection(RF.limits.copy(minSecondsBetweenTrades = 0)); val exec = ExecutionEngine(broker, prot, Mode.AUTONOMO, Readiness(30, 0, false, true))
        val robot = Robot(Instrument.BTCUSDT, EngineConfig(), Council(), exec); val saved = ArrayList<SavedPosition?>()
        val quote = Quote("BTCUSDT", 63_000.0, 63_002.0, t)          // an hour later the market is far from the entry
        init { robot.journal = { saved += it }; robot.paused = false; assertNull(exec.enableAuto(t)); assertTrue(robot.recover(sv, t)) }
        fun update(at: Long, q: Quote? = quote) = robot.update(emptyList(), true, q, at, 100)
    }
    @Test fun aRestoredPositionComesBackPausedUnconfirmedAndWithItsStop() {
        val r = Restarted()
        assertTrue(r.robot.recovering); assertTrue(r.robot.paused); assertFalse(r.exec.autoEnabled); assertEquals(CapitalProtection.RECOVERED, r.prot.state.safeReason)
        val o = r.update(r.t + 1_000)
        assertEquals(RobotState.PAUSADO, o.state); assertEquals(60_002.0, o.position!!.entryPrice); assertEquals(56_002.0, o.stop); assertEquals(66_002.0, o.target); assertEquals(0.01, o.positionLots)
        assertTrue(r.robot.recovering, "a believed position is not a confirmation"); assertTrue(o.blocks.any { "restaurada" in it }); assertTrue("NÃO confirmada" in o.message)
        assertTrue(r.saved.isEmpty(), "nothing is rewritten per tick"); assertEquals(0, r.prot.state.dayTrades, "the trade was counted before the restart")
        assertFalse(Robot(Instrument.XAUUSD, EngineConfig(), Council(), ExecutionEngine(RF.FakeBroker(), CapitalProtection(RF.limits))).recover(r.sv, r.t), "another instrument's position is never taken")
    }
    @Test fun aRestoredPositionSeenAgainOnThePlatformIsConfirmed() {
        val r = Restarted(); r.update(r.t + 1_000)
        r.broker.unverified = false                                                  // the platform itself shows it now
        val o = r.update(r.t + 2_000)
        assertFalse(r.robot.recovering); assertNull(r.prot.state.safeReason); assertNotNull(o.position); assertEquals(56_002.0, o.stop)
        assertTrue(r.robot.paused); assertFalse(r.exec.autoEnabled, "confirmation never re-arms anything"); assertTrue(r.robot.closed.isEmpty())
        // a reason that the restart did not set is not lifted by the reading
        val k = Restarted(); k.exec.reconcile(k.t); k.prot.enterSafeState(k.t, "fechamento automático falhou"); k.broker.unverified = false; k.update(k.t + 2_000)
        assertFalse(k.robot.recovering); assertEquals("fechamento automático falhou", k.prot.state.safeReason)
    }
    @Test fun aRestoredPositionThatIsGoneSettlesAsUnknownNeverAtTheLateQuote() {
        val r = Restarted(); r.prot.onClose(r.t, -40.0); r.update(r.t + 1_000)       // one loss already counted today; the robot has seen today's quote
        r.broker.snap = RF.snapshot()                                                // the Trade tab positively lists nothing
        val o = r.update(r.t + 2_000)
        assertNull(o.position); assertFalse(r.robot.recovering); val f = r.robot.closed.single()
        assertTrue(f.pnl.isNaN() && f.exit.isNaN(), "the quote of an hour later says nothing about the result"); assertTrue("desconhecido" in f.reason); assertTrue("reinício" in f.reason)
        assertEquals(-40.0, r.prot.state.dayPnl); assertEquals(1, r.prot.state.consecutiveLosses); assertEquals(0, r.exec.readiness.demoTrades)
        assertTrue(o.blocks.any { "resultado da última operação desconhecido" in it }); assertFalse(r.exec.autoEnabled); assertNull(r.saved.single())
    }
    @Test fun theStopStaysArmedOnARestoredPositionAndAnUnseenExitIsUnknown() {
        val r = Restarted(); val bad = Quote("BTCUSDT", 55_990.0, 55_992.0, r.t + 1_000)
        // the broker only closes a line it reads; here it finds none and reports the position gone, still never read
        assertNull(r.update(r.t + 1_000, bad).position); assertEquals(1, r.broker.closes); assertTrue(r.robot.closed.single().pnl.isNaN())
        // the line WAS read during the close: the position existed until now, so this close has a real price
        val s = Restarted(); s.update(s.t + 1_000); s.broker.unverified = false; s.broker.closeResult = OrderResult(OrderState.EXECUTADA, 55_990.0)
        assertTrue("fechada" in s.robot.closeByUser(s.t + 2_000)); assertEquals(55_990.0, s.robot.closed.single().exit); assertFalse(s.robot.closed.single().pnl.isNaN()); assertNull(s.prot.state.safeReason)
    }
    @Test fun anOrderStillUnconfirmedAfterARestartStaysBlocked() {
        val r = Restarted(confirmed = false)
        assertNull(r.robot.position); assertFalse(r.robot.recovering); assertTrue(r.exec.hasUnconfirmed); assertTrue(r.robot.paused); assertFalse(r.exec.autoEnabled)
        assertEquals(CapitalProtection.UNCONFIRMED_BEFORE_RESTART, r.prot.state.safeReason)
        val o = r.update(r.t + 1_000); assertNull(o.position); assertTrue(o.blocks.any { "sem confirmação" in it })
        r.exec.enableAuto(r.t); assertEquals(ExecStatus.BLOQUEADA, r.exec.onPlan(RF.request("n", lots = 0.01, dist = 4_000.0, at = r.t + 2_000), r.t + 2_000, 100).status); assertEquals(0, r.broker.opens)
        // a position that shows up an hour after the order is not assumed to be it
        r.broker.snap = RF.snapshot(position = r.held)
        assertNull(r.update(r.t + 3_000).position); assertTrue(r.exec.hasUnconfirmed); assertNotNull(r.prot.state.safeReason); assertTrue(r.saved.isEmpty(), "the intent on disk is untouched")
        r.exec.reconcile(r.t + 4_000); assertFalse(r.exec.hasUnconfirmed)                 // only the user (CONFERI) clears it
    }

    // ---- F5: assisted execution switched off ----
    @Test fun withEntriesOffTheStopStillWorksAndNothingNewIsOpened() {
        val g = Rig(Mode.AUTONOMO, true); var done = false
        g.run(market) { i, o -> val p = o.position
            if (!done && p != null) { done = true; g.robot.entriesOff = true                  // the user switches assisted execution off with a position open
                val bad = o.stop - p.dir * 5.0; val q = Quote("BTCUSDT", bad - 1, bad + 1, market[i].openTime + 59_500); g.paper.onQuote(q)
                assertNull(g.robot.update(market.subList(0, i + 1), true, q, q.time, 100).position, "the stop of the open position is kept") } }
        assertTrue(done); assertEquals(1, g.robot.closed.size, "no re-entry after the stop"); assertEquals(1, g.paper.fills.size); assertNull(g.paper.snapshot(btc)!!.position)
        assertTrue(g.outs.last().entriesOff)
        val off = Rig(Mode.AUTONOMO, true); off.robot.entriesOff = true; off.run(market)
        assertEquals(0, off.paper.fills.size); assertTrue(off.outs.all { it.position == null && it.plan == null && it.exec == null })
        assertTrue(off.outs.any { it.decision?.dir != 0 && it.decision != null && "Execução assistida desligada" in it.message }, "the council saw entries and none was planned")
    }
    @Test fun withEntriesOffAPendingApprovalIsRefused() {
        val g = Rig(Mode.COPILOTO, false); var tried = false
        g.run(market) { _, o -> if (!tried && o.state == RobotState.PREPARANDO) { tried = true; g.robot.entriesOff = true
            assertEquals(ExecStatus.BLOQUEADA, g.robot.approve(o.time + 1_000, 100).status); assertNull(g.exec.pending) } }
        assertTrue(tried); assertEquals(0, g.paper.fills.size); assertNull(g.paper.snapshot(btc)!!.position)
    }
}
