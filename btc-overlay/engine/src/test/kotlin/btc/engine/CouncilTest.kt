package btc.engine

import java.util.concurrent.Executors
import kotlin.test.*

class CouncilTest {
    private val up = Fixtures.withFlow(Fixtures.trend(300, 12.0))
    private val council = Council()
    private fun all(s: Stance, vararg over: Report): List<Report> {
        val m = (1..12).associateWith { RF.report(it, s) }.toMutableMap()
        m[Agents.RISK] = RF.report(Agents.RISK, Stance.NEUTRO); m[Agents.EXIT] = RF.report(Agents.EXIT, Stance.NEUTRO)
        for (r in over) m[r.agent] = r
        return m.values.toList()
    }
    private val pos = PositionInfo(1, 60_000.0, 0, 0, Grade.A, Regime.ALTA_MODERADA, 60_000.0, 60_000.0)

    @Test fun fifteenDistinctSpecialists() {
        val d = council.meet(RF.ctx(up))
        assertEquals((1..15).toList(), d.reports.map { it.agent }.sorted())
        assertEquals(14, council.agents.map { it.name }.distinct().size)
        assertEquals(15, d.buy + d.sell + d.neutral + d.exit + d.unavailable + 1)
        for (r in d.reports) { assertTrue(r.reasons.isNotEmpty(), "agent ${r.agent} must justify"); assertEquals(up.last().openTime, r.at) }
    }
    @Test fun specialistsUseDifferentEvidence() {
        val d = council.meet(RF.ctx(up)); val sets = d.reports.filter { it.agent <= 12 && it.data.isNotEmpty() }.map { it.data.toSet() }
        assertTrue(sets.size >= 10)
        for (a in sets.indices) for (b in a + 1 until sets.size) {
            val overlap = sets[a].intersect(sets[b]).size.toDouble() / minOf(sets[a].size, sets[b].size)
            assertTrue(overlap < 0.5, "two specialists share most of their inputs: ${sets[a]} / ${sets[b]}")
        }
    }
    @Test fun marketSpecialistsApplyOnlyToTheirMarket() {
        val btc = council.meet(RF.ctx(up)).reports.associateBy { it.agent }
        assertEquals(Stance.INDISPONIVEL, btc[12]!!.stance); assertNotEquals(Stance.INDISPONIVEL, btc[11]!!.stance)
        val gold = council.meet(RF.ctx(Fixtures.trend(300, 0.05, 2650.0).map { it.copy(volume = Double.NaN, high = it.high - 1.9, low = it.low + 1.9) }, Instrument.XAUUSD, spread = 0.2)).reports.associateBy { it.agent }
        assertEquals(Stance.INDISPONIVEL, gold[11]!!.stance); assertNotEquals(Stance.INDISPONIVEL, gold[12]!!.stance)
        for (k in listOf(3, 8, 10)) assertEquals(Stance.INDISPONIVEL, gold[k]!!.stance, "agent $k has no real data for gold and must say so")
        assertEquals(Stance.INDISPONIVEL, council.meet(RF.ctx(Fixtures.trend(300, 0.05, 2650.0), Instrument.XAUUSD, spread = Double.NaN)).reports.first { it.agent == 12 }.stance)
    }
    @Test fun missingDataIsUnavailableNeverAVote() {
        val plain = council.meet(RF.ctx(Fixtures.trend(300, 12.0))).reports.associateBy { it.agent }       // candles without flow / book / futures
        for (k in listOf(3, 10, 11)) { assertEquals(Stance.INDISPONIVEL, plain[k]!!.stance); assertEquals(0, plain[k]!!.dir) }
    }
    @Test fun riskManagerVetoCannotBeOverruled() {
        val ok = council.decide(RF.ctx(up), all(Stance.COMPRA)); assertEquals(Action.COMPRAR, ok.action); assertEquals(12, ok.buy)
        val veto = council.decide(RF.ctx(up), all(Stance.COMPRA, RF.report(Agents.RISK, Stance.NEUTRO, veto = true)))
        assertEquals(Action.NAO_OPERAR, veto.action); assertEquals(0, veto.dir); assertTrue(veto.vetoed); assertEquals(Stance.NEUTRO, veto.master.stance)
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), all(Stance.COMPRA).filter { it.agent != Agents.RISK }).action, "no risk report = no trade")
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), all(Stance.COMPRA, RF.report(Agents.RISK, Stance.INDISPONIVEL))).action)
    }
    @Test fun realRiskManagerVetoes() {
        fun risk(c: AgentContext) = council.meet(c).reports.first { it.agent == Agents.RISK }
        assertFalse(risk(RF.ctx(up)).veto)
        assertTrue(risk(RF.ctx(up, stale = true)).veto); assertTrue(risk(RF.ctx(up, spread = 40.0)).veto)
        assertTrue(risk(RF.ctx(up, blocks = listOf("perda diária máxima atingida"))).let { it.veto && "perda diária máxima atingida" in it.reasons })
    }
    @Test fun exitSpecialistClosesButNeverInverts() {
        val c = RF.ctx(up, position = pos)
        val d = council.decide(c, all(Stance.VENDA, RF.report(Agents.EXIT, Stance.SAIR)))
        assertEquals(Action.SAIR, d.action); assertEquals(0, d.dir, "leaving is not selling")
        val hold = council.decide(c, all(Stance.VENDA)); assertEquals(Action.MANTER, hold.action); assertEquals(0, hold.dir)
        assertEquals(Action.MANTER, council.decide(c, all(Stance.COMPRA)).action, "no pyramiding on an open position")
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), all(Stance.NEUTRO, RF.report(Agents.EXIT, Stance.SAIR))).action, "nothing to exit without a position")
    }
    @Test fun consensusIsNotAHeadCount() {
        // five price-based specialists agree, everybody else neutral: one evidence family only
        val oneFamily = all(Stance.NEUTRO, *listOf(1, 2, 5, 6, 7).map { RF.report(it, Stance.COMPRA) }.toTypedArray())
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), oneFamily).action)
        // strength matters: the same heads with weak evidence do not reach the threshold
        val weak = council.decide(RF.ctx(up), all(Stance.NEUTRO, *(1..8).map { RF.report(it, Stance.COMPRA, 0.0) }.toTypedArray()))
        val strong = council.decide(RF.ctx(up), all(Stance.NEUTRO, *(1..8).map { RF.report(it, Stance.COMPRA, 1.0) }.toTypedArray()))
        assertTrue(strong.score > weak.score); assertEquals(Action.NAO_OPERAR, weak.action); assertEquals(Action.COMPRAR, strong.action)
        // a split council does nothing
        val split = all(Stance.NEUTRO, *(1..6).map { RF.report(it, Stance.COMPRA) }.toTypedArray(), *(7..12).map { RF.report(it, Stance.VENDA) }.toTypedArray())
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), split).action)
    }
    @Test fun confirmationByThe86IndicatorConsensusCanBeRequired() {
        val gated = Council(CouncilConfig(requireEngineSignal = true)); val c = RF.ctx(up)
        fun with(sig: Int) = AgentContext(c.f, c.i, c.time, c.view, c.regime, c.sideways, c.instrument, c.config, null, c.bar, c.spread, engineSignal = sig)
        assertEquals(Action.NAO_OPERAR, gated.decide(with(0), all(Stance.COMPRA)).action); assertEquals(Action.NAO_OPERAR, gated.decide(with(-1), all(Stance.COMPRA)).action)
        assertEquals(Action.COMPRAR, gated.decide(with(1), all(Stance.COMPRA)).action)
        assertEquals(Action.NAO_OPERAR, gated.decide(with(1), all(Stance.NEUTRO)).action, "the 86 alone do not trade: the specialists must agree too")
    }
    @Test fun unavailableAgentsAreCountedAsSuchAndDoNotDiluteOrVote() {
        val d = council.decide(RF.ctx(up), all(Stance.COMPRA, RF.report(3, Stance.INDISPONIVEL), RF.report(10, Stance.INDISPONIVEL), RF.report(11, Stance.INDISPONIVEL)))
        assertEquals(3, d.unavailable); assertEquals(9, d.buy); assertEquals(Action.COMPRAR, d.action)
        assertEquals(Action.NAO_OPERAR, council.decide(RF.ctx(up), all(Stance.INDISPONIVEL)).action)
    }
    @Test fun slowOrBrokenAgentBecomesUnavailable() {
        val slow = object : Agent(1, "lento", "teste", Evidence.PRECO, 1.0) { override fun analyse(c: AgentContext): Report { Thread.sleep(2_000); return out(c, Stance.COMPRA, 1.0, listOf("x"), listOf("x")) } }
        val broken = object : Agent(2, "quebrado", "teste", Evidence.PRECO, 1.0) { override fun analyse(c: AgentContext): Report = error("boom") }
        val pool = Executors.newFixedThreadPool(4)
        try {
            val c = Council(CouncilConfig(deadlineMs = 100), listOf(slow, broken) + Agents.specialists().drop(2), pool)
            val t0 = System.nanoTime(); val d = c.meet(RF.ctx(up)); val ms = (System.nanoTime() - t0) / 1_000_000
            assertEquals(Stance.INDISPONIVEL, d.reports.first { it.agent == 1 }.stance); assertTrue("prazo" in d.reports.first { it.agent == 1 }.reasons[0])
            assertEquals(Stance.INDISPONIVEL, d.reports.first { it.agent == 2 }.stance)
            assertTrue(ms < 1_000, "the council must not wait for a slow agent ($ms ms)")
        } finally { pool.shutdownNow() }
    }
    @Test fun parallelAndSequentialAgree() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val a = Council().meet(RF.ctx(up)); val b = Council(pool = pool).meet(RF.ctx(up))
            assertEquals(a.reports.map { Triple(it.agent, it.stance, it.strength) }, b.reports.map { Triple(it.agent, it.stance, it.strength) })
        } finally { pool.shutdownNow() }
    }
    @Test fun historyMovesWeightsOnlyALittleAndOnlyWithEnoughSample() {
        val a = Agents.specialists()[0]
        fun w(hit: Double, n: Int) = Council(performance = { _, _ -> hit to n }).weightOf(a, Instrument.BTCUSDT)
        assertEquals(a.weight, w(1.0, 50), 1e-12, "50 lucky calls do not make an expert")
        assertEquals(a.weight * 1.2, w(1.0, 5_000), 1e-12); assertEquals(a.weight * 0.8, w(0.0, 5_000), 1e-12)
        assertEquals(a.weight * 1.08, w(0.52, 5_000), 1e-9); assertEquals(a.weight, Council().weightOf(a, Instrument.BTCUSDT), 1e-12)
    }
    @Test fun noLookAhead() {
        val cs = Fixtures.withFlow(Fixtures.wave(420))
        for (i in listOf(200, 260, 333)) {
            val full = council.meet(RF.ctx(cs, at = i)); val cut = council.meet(RF.ctx(cs.subList(0, i + 1)))
            assertEquals(cut.reports.map { Triple(it.agent, it.stance, it.strength) }, full.reports.map { Triple(it.agent, it.stance, it.strength) }, "bar $i")
            assertEquals(cut.action, full.action)
        }
    }
    @Test fun decisionTakesMilliseconds() {
        val c = RF.ctx(up); repeat(50) { council.meet(c) }
        val t0 = System.nanoTime(); repeat(200) { council.meet(c) }; val us = (System.nanoTime() - t0) / 200_000
        println("council meeting: $us µs"); assertTrue(us < 20_000)
    }
    @Test fun performanceBookSeparatesSamplesAndNeedsOutcomes() {
        val b = PerformanceBook(); val btc = Instrument.BTCUSDT
        repeat(10) { b.record(1, btc, Sample.TREINO, 12, VolBucket.NORMAL, +5.0) }; repeat(4) { b.record(1, btc, Sample.VALIDACAO, 12, VolBucket.ALTA, if (it == 0) 3.0 else -2.0) }
        assertEquals(1.0, b.total(1, btc, Sample.TREINO).hitRate); assertEquals(0.25, b.total(1, btc, Sample.VALIDACAO).hitRate); assertEquals(0.75, b.total(1, btc, Sample.VALIDACAO).falseRate)
        assertEquals(-0.75, b.total(1, btc, Sample.VALIDACAO).expectancy, 1e-12)
        assertEquals(0.25 to 4, b.forWeights(1, btc), "weights see only the out-of-sample slice"); assertNull(b.forWeights(2, btc)); assertNull(b.forWeights(1, Instrument.XAUUSD))
        assertEquals(4, b.byVol(1, btc, Sample.VALIDACAO, VolBucket.ALTA).n); assertEquals(4, b.byHour(1, btc, Sample.VALIDACAO, 12).n); assertEquals(0, b.byHour(1, btc, Sample.VALIDACAO, 3).n)
        assertEquals("amostra pequena (4)", b.status(1, btc, 300)); assertEquals("sem histórico", b.status(9, btc, 300))
        val copy = PerformanceBook.parse(b.serialize()); assertEquals(0.25 to 4, copy.forWeights(1, btc)); assertEquals(10, copy.total(1, btc, Sample.TREINO).n)
    }
}
