package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SUPREME 3.0: the layer above Trader Tony. Everything runs on the deterministic market of [TonyMarket]. */
class TonySupremeTest {
    private val cs = TonyMarket.candles
    private val w = 400
    private class Run(val core: TonyCore, val views: List<TonyCoreView>)
    private fun run(profile: TonyProfile, to: Int = 1500, exitMaster: Boolean? = null): Run { val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, profile, clock = { clock[0] }); if (exitMaster != null) core.supreme.exitMaster = exitMaster
        val out = ArrayList<TonyCoreView>(); for (i in w until to) { clock[0] = cs[i].openTime + 60_000; out += core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L) }; return Run(core, out) }
    private val agressivo by lazy { run(TonyProfile.AGRESSIVO) }
    private fun frame(i: Int, closed: Boolean = true) = TonyFrame.build(TonyMarket.window(i), closed, TonySources.NONE, null, Double.NaN)!!

    @Test fun `twelve cores report on every tick, each with facts and its own time`() {
        val s = agressivo.views.last().supreme!!
        assertEquals(SupremeCore.entries, s.cores.map { it.core }); assertEquals(12, s.cores.size)
        for (c in s.cores) { assertTrue(c.facts.isNotEmpty(), c.core.label); assertTrue(c.state.isNotEmpty()); assertTrue(c.strength in 0.0..1.0); assertTrue(c.micros >= 0) }
        assertTrue(s.decision.contributors.size >= 10); assertTrue(SupremeCore.STRATEGY.label in s.decision.contributors)
    }

    @Test fun `the cores change with the market, they are not constants`() {
        val vs = agressivo.views.mapNotNull { it.supreme }
        for (k in listOf(SupremeCore.MARKET, SupremeCore.PRICE_ACTION, SupremeCore.MOMENTUM, SupremeCore.LIQUIDITY, SupremeCore.PATTERN, SupremeCore.PSYCHOLOGY))
            assertTrue(vs.map { it.cores[k.ordinal].state }.toSet().size >= 3, "${k.label} always says the same")
        assertTrue(vs.map { it.cores[SupremeCore.MOMENTUM.ordinal].dir }.toSet() == setOf(-1, 0, 1))
    }

    @Test fun `the detectors find setups of several kinds and all four classes`() {
        val all = agressivo.views.flatMap { it.supreme!!.setups }
        assertTrue(all.map { it.kind }.toSet().size >= 8, "kinds seen: ${all.map { it.kind }.toSet()}")
        assertEquals(SetupClass.entries.toSet(), all.map { it.cls }.toSet())
        for (s in all) { assertTrue(s.strength in 0.0..1.0); assertTrue(s.confirmations <= s.checks); assertTrue(s.note.isNotEmpty()); if (s.cls == SetupClass.INVALID) assertTrue(s.against.isNotEmpty()) }
    }

    @Test fun `a setup never reads past its candle and its level is on the losing side of the price`() {
        for (i in 600 until 900) { val f = frame(i); val mood = SupremeScan.mood(TonyMarket.window(i), f); val a = SupremeScan.scan(TonyMarket.window(i), f, TonyConsensus.NONE, mood)
            // the same candle with the future appended and cut again gives the same answer
            val b = SupremeScan.scan(cs.subList(i - TonyMarket.W + 1, i + 50).subList(0, TonyMarket.W), f, TonyConsensus.NONE, mood)
            assertEquals(a.map { it.key + it.cls }, b.map { it.key + it.cls })
            for (s in a) if (s.valid) assertTrue((f.price - s.level) * s.dir > 0, "${s.label} level ${s.level} price ${f.price}") }
    }

    @Test fun `a forming candle is never strong or confirmed`() {
        var seen = 0
        for (i in 600 until 1100) { val f = frame(i, closed = false); val mood = SupremeScan.mood(TonyMarket.window(i), f)
            for (s in SupremeScan.scan(TonyMarket.window(i), f, TonyConsensus.NONE, mood)) { seen++; assertTrue(s.cls == SetupClass.EARLY || s.cls == SetupClass.INVALID) } }
        assertTrue(seen > 20)
    }

    @Test fun `the decision uses the classes of the specification and always carries its facts`() {
        val ds = agressivo.views.map { it.supreme!!.decision }
        val acts = ds.map { it.action }.toSet(); assertTrue(SupremeAction.WAIT in acts); assertTrue(acts.any { it == SupremeAction.BUY || it == SupremeAction.STRONG_BUY || it == SupremeAction.SELL || it == SupremeAction.STRONG_SELL }); assertTrue(SupremeAction.EXIT in acts || SupremeAction.INVALIDATED in acts)
        val cmds = ds.map { it.command }.toSet()
        assertTrue("ENTRE NA COMPRA" in cmds || "ENTRE NA VENDA" in cmds); assertTrue("AGUARDE — OPORTUNIDADE EM FORMAÇÃO" in cmds)
        for (d in ds) { assertTrue(d.justification.isNotEmpty()); assertTrue(d.time > 0); assertTrue(d.tookMicros >= 0); assertTrue(d.deadlineMicros > 0)
            if (d.action != SupremeAction.WAIT && d.action != SupremeAction.EXIT && d.action != SupremeAction.INVALIDATED) { assertFalse(d.stop.isNaN()); assertTrue(d.targets.isNotEmpty()); assertTrue(d.invalidation.isNotEmpty()); assertFalse(d.price.isNaN()) } }
    }

    @Test fun `an entry decision matches the operation Tony opened, on the same side`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); var checked = 0
        for (i in w until 1500) { clock[0] = cs[i].openTime + 60_000; val v = core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); val op = core.tony.op ?: continue; val d = v.supreme!!.decision; checked++
            assertTrue(if (op.dir > 0) d.action == SupremeAction.BUY || d.action == SupremeAction.STRONG_BUY else d.action == SupremeAction.SELL || d.action == SupremeAction.STRONG_SELL)
            assertEquals(op.stop, d.stop); assertEquals(op.targets.size, d.targets.size); assertEquals(if (op.state == TonyOpState.RECEM_ABERTA) "ENTRE NA ${TonyFmt.side(op.dir)}" else d.command, d.command) }
        assertTrue(checked > 20)
    }

    @Test fun `target master gives points, percent and reward to risk, and a probability only from a measured table`() {
        val clock0 = longArrayOf(0); val core0 = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock0[0] }); var seen = 0
        for (i in w until 1500) { clock0[0] = cs[i].openTime + 60_000; val v = core0.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); val op = core0.tony.op ?: continue; seen++
            val tr = v.supreme!!.targets; assertEquals("operação aberta", tr.source); assertFalse(tr.stale); assertEquals(v.tony!!.frame!!.time, tr.updatedAt)
            for (t in tr.targets) { assertEquals("TARGET ${t.index}", t.name); assertTrue(t.points > 0); assertEquals(t.points / op.entry * 100, t.percent, 1e-9); assertTrue(t.rr > 0); assertTrue(t.basis.isNotEmpty())
                assertEquals((t.price - v.tony!!.frame!!.price) * op.dir, t.left, 1e-6)
                if (t.freq == null) assertTrue("indisponível" in t.probabilityText) else assertTrue(t.n >= TonyModel.MIN_CELL) }
            assertEquals(1, tr.targets.count { it.active }) }
        assertTrue(seen > 20)
        // gold was never measured: no probability at all
        val clock = longArrayOf(0); val gold = TonyCore(Instrument.XAUUSD, TonyProfile.AGRESSIVO, clock = { clock[0] }); val g = TonyMarket.make(1300).map { it.copy(open = it.open / 30, high = it.high / 30, low = it.low / 30, close = it.close / 30, takerBuy = Double.NaN, perpClose = Double.NaN) }
        for (i in w until 1300) { clock[0] = g[i].openTime + 60_000; val v = gold.onCandles(g.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); v.supreme?.targets?.targets?.forEach { assertNull(it.freq) } }
    }

    @Test fun `targets are recalculated while the operation is open and frozen honestly without data`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); var i = w; var left = HashSet<Double>()
        while (i < 2000) { clock[0] = cs[i].openTime + 60_000; val v = core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); i++; if (v.tony?.op != null && v.supreme!!.closed == null) { left.add(v.supreme!!.targets.targets[0].left); if (left.size >= 3) break } }
        assertTrue(left.size >= 3, "the distance left must follow the price")
        clock[0] += 5000; val blind = core.onCandles(cs.subList(i - w + 1, i + 1), false, TonyHealth(connected = false), 0L)
        if (blind.tony?.op != null) { val tr = blind.supreme!!.targets; assertTrue(tr.stale); assertTrue("nenhum preço é inventado" in tr.note) }
    }

    @Test fun `exit master speaks once per fact, gives its reason and writes it in the operation's trace`() {
        val msgs = ArrayList<TonyMessage>(); val rc = walk(TonyProfile.AGRESSIVO, 2400) { msgs += it.said }
        val exitComms = setOf(TonyComm.ALVO_ATINGIDO, TonyComm.MOMENTUM, TonyComm.PROTEGER); val em = msgs.filter { it.comm in exitComms }
        assertTrue(em.any { it.comm == TonyComm.ALVO_ATINGIDO }); assertTrue(em.any { it.comm == TonyComm.MOMENTUM })
        for (m in em) { assertTrue(m.opId != 0L); assertTrue(m.reason.length > 20) }
        // a target is announced at most once per operation
        assertTrue(em.filter { it.comm == TonyComm.ALVO_ATINGIDO }.groupBy { it.opId to it.command }.values.all { it.size == 1 })
        val traced = rc.journal.trades.flatMap { it.trace }.filter { it.startsWith("Exit Master") }; assertTrue(traced.isNotEmpty())
        assertTrue(rc.journal.trades.all { t -> t.trace.any { it.startsWith(TonySupreme.CLASS_TAG) } || t.bars == 0 })
    }

    /** Runs without keeping the views: [each] sees every tick. */
    private fun walk(profile: TonyProfile, to: Int, exitMaster: Boolean? = null, each: (TonyCoreView) -> Unit = {}): TonyCore { val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, profile, clock = { clock[0] }); if (exitMaster != null) core.supreme.exitMaster = exitMaster
        for (i in w until to) { clock[0] = cs[i].openTime + 60_000; each(core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L)) }; return core }

    @Test fun `with exit master off it only advises, with it on every close of his has a recorded reason`() {
        val off = walk(TonyProfile.AGRESSIVO, 2600, false); assertTrue(off.journal.trades.none { it.kind == TonyExit.MASTER })
        var closes = 0
        val on = walk(TonyProfile.AGRESSIVO, 2600, true) { v -> v.supreme?.closed?.let { t -> closes++; assertEquals(TonyExit.MASTER, t.kind); assertEquals(t, v.closedTrade); assertTrue(v.said.any { it.command == "SAÍDA RECOMENDADA — SAIA DA OPERAÇÃO" }); assertEquals(SupremeAction.EXIT, v.supreme!!.decision.action) } }
        val ms = on.journal.trades.filter { it.kind == TonyExit.MASTER }; assertEquals(closes, ms.size)
        for (t in ms) { assertTrue(t.gross > t.cost, "exit master only protects an open profit"); assertTrue("devolvido" in t.exitReason) }
    }

    @Test fun `one operation at a time and no duplicated or conflicting signal with the new layer`() {
        for (r in listOf(agressivo, run(TonyProfile.CONTINUO, to = 1200))) { var open = 0L
            for (v in r.views) { val entries = v.said.filter { it.comm == TonyComm.ENTRADA }; assertTrue(entries.size <= 1)
                if (entries.isNotEmpty()) { assertTrue(open == 0L || v.closedTrade != null || r.core.journal.trades.any { it.id == open }, "entry while another operation was open"); open = entries[0].opId }
                // a formation alert never comes with an entry, and never while an operation is open
                if (v.said.any { it.comm == TonyComm.FORMACAO }) { assertTrue(entries.isEmpty()); assertNull(v.tony?.op) } }
            val keys = r.views.flatMap { it.said }.filter { it.comm == TonyComm.ENTRADA }.map { it.opId }; assertEquals(keys.size, keys.toSet().size) }
    }

    @Test fun `formation alerts are said with priority but never flood`() {
        val f = agressivo.views.flatMap { v -> v.said.filter { it.comm == TonyComm.FORMACAO } }
        assertTrue(f.isNotEmpty()); assertTrue(f.all { it.command == "AGUARDE — OPORTUNIDADE EM FORMAÇÃO" && "Ainda não é entrada" in it.reason })
        assertTrue(f.size < agressivo.views.size / 3, "${f.size} alerts in ${agressivo.views.size} candles")
    }

    @Test fun `every specialist has an identity, a memory of his own and an assistant with its own record`() {
        val d = agressivo.views.last().supreme!!.debate!!; assertEquals(50, d.profiles.size); assertEquals((1..50).toList(), d.profiles.map { it.id })
        assertEquals(50, SpecialistDesk.STYLES.size); assertTrue(SpecialistDesk.STYLES.toSet().size >= 8)
        val called = d.profiles.filter { it.calls > 0 }; assertTrue(called.size >= 20, "${called.size} specialists with settled calls")
        assertTrue(called.map { it.calls }.toSet().size > 5, "memories are independent"); assertTrue(called.any { it.errors > 0 && it.lastError.isNotEmpty() }); assertTrue(called.any { it.history.isNotEmpty() })
        assertTrue(d.profiles.any { it.assistantCalls > 0 }); assertTrue(d.profiles.filter { it.dir != 0 }.all { it.verdict != AssistantVerdict.CALADO && it.assistantNote.isNotEmpty() })
        assertTrue(d.profiles.filter { it.dir == 0 }.all { it.verdict == AssistantVerdict.CALADO })
        val verdicts = agressivo.views.mapNotNull { it.supreme?.debate }.flatMap { x -> x.profiles.map { it.verdict } }.toSet(); assertTrue(AssistantVerdict.CONTESTA in verdicts && AssistantVerdict.ENDOSSA in verdicts)
    }

    @Test fun `the debate is never a head count`() {
        val ds = agressivo.views.mapNotNull { it.supreme?.debate }; assertTrue(ds.any { it.divergent }); assertTrue(ds.map { it.conclusion }.toSet().size >= 2)
        for (d in ds) { assertTrue(d.reason.isNotEmpty() && d.conclusionText.isNotEmpty())
            if (d.conclusion != 0) { val wn = d.side(d.conclusion); val ls = d.side(-d.conclusion); assertTrue(wn.proven >= SpecialistDesk.MIN_PROVEN); assertTrue(wn.record >= SpecialistDesk.RATIO * ls.record); assertTrue(d.quality > 0.5) }
            if (d.buy.proven + d.sell.proven <= SpecialistDesk.MIN_PROVEN) { assertEquals(0, d.conclusion); assertTrue("contar cabeças não decide" in d.conclusionText) } }
        // the larger side lost at least once: record beats numbers
        assertTrue(ds.any { it.conclusion != 0 && it.side(it.conclusion).members < it.side(-it.conclusion).members }, "the minority with the better record must be able to win")
    }

    @Test fun `the debate reaches Tony as evidence and he may disagree with it`() {
        val traces = agressivo.core.journal.trades.flatMap { it.trace }; assertTrue(traces.any { "Debate dos 50 especialistas" in it })
        assertTrue(agressivo.views.any { it.supreme!!.disagreesDebate }, "Tony must be able to hold a side against the debate")
    }

    @Test fun `specialist memory and supreme memory survive a restart and refuse damaged text`() {
        val r = agressivo; val a = r.core.specialists.save(); val b = SpecialistDesk(); assertTrue(b.restore(a)); assertEquals(a, b.save()); assertEquals(r.core.specialists.settled, b.settled)
        assertFalse(SpecialistDesk().restore("SPEC1|x")); assertFalse(SpecialistDesk().restore("lixo"))
        val m = r.core.supreme.save(); val t = TonySupreme(Instrument.BTCUSDT, TonyMarket.tony(TonyProfile.AGRESSIVO)); assertTrue(t.restore(m)); assertEquals(m, t.save()); assertFalse(t.restore("SUPMEM1|1|2")); assertTrue(r.core.supreme.memory.settled > 100)
    }

    @Test fun `the review writes findings from counts and proposals that it never applies`() {
        var lastV: TonyCoreView? = null; val rc = walk(TonyProfile.AGRESSIVO, 2800) { lastV = it }; val rv = lastV!!.supreme!!.review!!
        assertTrue(rv.sample > 100); assertTrue(rv.findings.any { "vistos" in it }, rv.findings.joinToString(" | "))
        if (rv.proposals.isNotEmpty()) assertTrue(rv.proposals.last().startsWith("Nenhuma dessas mudanças é aplicada sozinha"))
        assertEquals(TonyConfig.of(TonyProfile.AGRESSIVO), rc.tony.config, "the review changed a parameter")
    }

    @Test fun `the market center logs gaps, anomalies and connection changes`() {
        val c = MarketCenter(Instrument.BTCUSDT); val win = cs.subList(0, 400); val t = win.last().openTime + 30_000
        val ok = c.update(win, TonyHealth(), 2.0, t); assertTrue(ok.ok); assertEquals(1.0, ok.quality); assertEquals(0, ok.gaps); assertEquals(2.0, ok.spreadMean)
        val holed = win.subList(0, 300) + win.subList(305, 400); val g = c.update(holed, TonyHealth(), 30.0, t); assertEquals(5, g.gaps); assertFalse(g.ok); assertTrue(g.events.any { it.type == "LACUNA" }); assertTrue(g.events.any { it.type == "SPREAD ELEVADO" }); assertTrue(g.quality < 1.0)
        val jump = win.dropLast(1) + win.last().copy(close = win.last().close * 1.05, high = win.last().close * 1.05); assertTrue(c.update(jump, TonyHealth(), Double.NaN, t).anomalies.any { "salto" in it })
        val lost = c.update(win, TonyHealth(connected = false), Double.NaN, t + 1000); assertFalse(lost.connected); assertTrue(lost.events.any { it.type == "CONEXÃO PERDIDA" })
        assertTrue(c.update(win, TonyHealth(), Double.NaN, t + 2000).events.any { it.type == "RECONECTADO" })
        assertTrue(c.update(win, TonyHealth(), Double.NaN, t + 600_000).anomalies.any { "fora de sincronia" in it })
        assertTrue("corretora" in MarketCenter(Instrument.XAUUSD).update(win, TonyHealth(), 0.3, t).contract)
    }

    @Test fun `an unchanged forming candle is answered from the cache and says nothing twice`() {
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); for (i in w until 600) { clock[0] = cs[i].openTime + 60_000; core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L) }
        val forming = cs.subList(600 - w + 1, 601); clock[0] = cs[600].openTime + 10_000
        val a = core.onCandles(forming, false, TonyHealth(), 0L); assertEquals(0L, core.cacheHits); clock[0] += 300
        val b = core.onCandles(forming, false, TonyHealth(), 0L); assertEquals(1L, core.cacheHits); assertTrue(b.said.isEmpty()); assertTrue(a.tony === b.tony)
        clock[0] += 300; val moved = forming.dropLast(1) + forming.last().copy(close = forming.last().close + 1); core.onCandles(moved, false, TonyHealth(), 0L); assertEquals(1L, core.cacheHits)
        clock[0] += 300; core.onCandles(moved, false, TonyHealth(stale = true), 0L); assertEquals(1L, core.cacheHits, "a change of health is never cached")
        clock[0] += 2000; core.onCandles(moved, false, TonyHealth(stale = true), 0L); assertEquals(1L, core.cacheHits, "the cache expires after a second")
    }

    @Test fun `latency is measured and a late decision is flagged, never hidden`() {
        val l = SupremeLatency(8); assertEquals(-1L, l.stats()[0]); for (k in 1..10) l.add(k * 1000L, 5000); val s = l.stats(); assertEquals(10L, l.count); assertEquals(5L, l.late); assertEquals(10_000L, s[4]); assertTrue(s[1] in 3000..10_000)
        val s2 = agressivo.views.last().supreme!!; assertEquals(agressivo.views.size.toLong(), s2.decisions); assertTrue(s2.latency[0] >= 0)
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] }); core.supreme.deadlineMicros = 1
        for (i in w until 420) { clock[0] = cs[i].openTime + 60_000; core.onCandles(cs.subList(i - w + 1, i + 1), true, TonyHealth(), 0L) }
        clock[0] += 5000; core.onCandles(cs.subList(420 - w + 1, 421), false, TonyHealth(), 0L); clock[0] += 5000
        val v = core.onCandles(cs.subList(420 - w + 1, 420) + cs[420].copy(close = cs[420].close + 3), false, TonyHealth(), 0L)
        assertFalse(v.supreme!!.decision.onTime); assertTrue(v.supreme!!.lateDecisions > 0); assertEquals(listOf("revisores das salas", "mentes"), v.cached)
    }

    @Test fun `the new voice lines are original and personality never changes a fact`() {
        for (c in listOf(TonyComm.FORMACAO, TonyComm.PROTEGER, TonyComm.MOMENTUM, TonyComm.ALVO_ATINGIDO)) assertTrue(TonyVoice.POOLS.getValue(c).all { it.isNotEmpty() })
        val a = TonyVoice(TonyIntensity.DISCRETO).say(0, "BTCUSDT", TonyComm.PROTEGER, "PROTEJA O LUCRO", "o melhor resultado foi 40,00"); val b = TonyVoice(TonyIntensity.INTENSO).say(0, "BTCUSDT", TonyComm.PROTEGER, "PROTEJA O LUCRO", "o melhor resultado foi 40,00")
        assertEquals(a.command, b.command); assertEquals(a.reason, b.reason); assertEquals("", a.line); assertTrue(b.line.isNotEmpty())
    }

    @Test fun `without data there is no decision to enter and nothing is invented`() {
        val clock = longArrayOf(cs[500].openTime); val core = TonyCore(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, clock = { clock[0] })
        val v = core.onCandles(cs.subList(0, 50), true, TonyHealth(), 0L); val d = v.supreme?.decision
        if (d != null) { assertEquals(SupremeAction.WAIT, d.action); assertTrue(d.price.isNaN()); assertTrue(d.targets.isEmpty()) }
        assertNotNull(v.market); assertTrue(v.market!!.quality < 1.0)
    }
}
