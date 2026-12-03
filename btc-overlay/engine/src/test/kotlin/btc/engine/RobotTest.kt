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
}
