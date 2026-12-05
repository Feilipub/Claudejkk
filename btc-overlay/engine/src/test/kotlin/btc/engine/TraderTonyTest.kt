package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Deterministic market for Tony's tests: trends, ranges and reversals with fixed pseudo-noise (a fixed linear congruential sequence, no randomness). */
internal object TonyMarket {
    const val SIZE = 3000
    fun make(n: Int, seed: Long = 7L): List<Candle> { var s = seed; var p = Fixtures.BASE; val out = ArrayList<Candle>(n)
        fun u(): Double { s = (s * 6364136223846793005L + 1442695040888963407L); return ((s ushr 33) % 10_000).toDouble() / 10_000.0 - 0.5 }
        for (i in 0 until n) { val drift = when ((i / 90) % 6) { 0 -> 6.0; 1 -> 0.0; 2 -> -7.0; 3 -> 0.5; 4 -> 9.0; else -> -5.0 }
            val o = p; val c = o + drift + 40 * u() + 12 * sin(i / 4.0); val hi = max(o, c) + 6 + 14 * abs(u()); val lo = min(o, c) - 6 - 14 * abs(u()); val v = 8 + 30 * abs(u()) + (if (abs(c - o) > 25) 25.0 else 0.0)
            out += Candle(Fixtures.T0 + i * 60_000L, o, hi, lo, c, v, trades = 100.0, takerBuy = v * (0.5 + (if (c > o) 0.18 else -0.18)), perpClose = c + 2); p = c }
        return out }
    val candles: List<Candle> by lazy { make(SIZE) }
    val W = TonyFrame.CANDLES
    private val views = arrayOfNulls<SuperView>(SIZE)
    fun window(i: Int, cs: List<Candle> = candles) = cs.subList(i - W + 1, i + 1)
    fun rooms(i: Int): SuperView? = views[i] ?: SuperRooms.evaluate(window(i), candles[i].openTime)?.also { views[i] = it }
    /** What the app hands to [TraderTony.step] at the close of candle [i]. */
    fun inputs(i: Int, health: TonyHealth = TonyHealth()) = TonyInputs(window(i), candles[i].openTime + 60_000, superView = rooms(i), health = health)
    fun tony(profile: TonyProfile, cfg: TonyConfig = TonyConfig.base(profile), inst: Instrument = Instrument.BTCUSDT, model: TonyModel = TonyModel.neutral(), voice: TonyVoice = TonyVoice(), probe: ((String) -> Unit)? = null) =
        TraderTony(inst, profile, model, cfg, TonyJournal(), voice, probe)
    /** Steps [t] over closed candles [from, to) and returns every view. */
    fun run(t: TraderTony, from: Int = W - 1, to: Int = SIZE): List<TonyView> = (from until to).map { t.step(inputs(it)) }
    /** Steps until an operation is open; returns the index of the candle that opened it. */
    fun untilOpen(t: TraderTony, from: Int = W - 1, dir: Int = 0): Int { for (i in from until SIZE) { t.step(inputs(i)); val o = t.op; if (o != null && (dir == 0 || o.dir == dir)) return i }; error("no operation opened") }
}

class TraderTonyTest {
    private val m = TonyMarket
    private val moderado by lazy { m.tony(TonyProfile.MODERADO).let { it to m.run(it) } }
    private val agressivo by lazy { m.tony(TonyProfile.AGRESSIVO).let { it to m.run(it) } }

    // ---------------------------------------------------------------- inputs: every room, his own conclusion
    @Test fun `reads the families of all three rooms and forms his own side`() {
        val i = 400; val sv = m.rooms(i)!!; val fam = TonySources.families(sv)
        assertEquals(SuperRooms.FAMILIES, fam.size); assertEquals(3, sv.rooms.size)
        val v = m.tony(TonyProfile.AGRESSIVO).step(m.inputs(i)); val f = v.frame!!
        assertTrue(f.src.hasRooms); assertTrue(v.consensus.available)
        assertEquals(fam.count { it > 0 } , (0 until 30).count { f.src.fam[it] > 0 }); assertTrue(v.consensus.buyN + v.consensus.sellN <= TonyBrain.CLUSTERS)
        // across the run every room contributes at least one family with a side
        val seen = BooleanArray(3); for (k in m.W - 1 until 600) { val s = TonySources.families(m.rooms(k)!!); for (q in 0 until 30) if (s[q].toInt() != 0) seen[q / 10] = true }
        assertTrue(seen.all { it })
    }

    @Test fun `his side is not a copy of the rooms nor of the Oraculo`() {
        val (_, views) = agressivo
        assertTrue(views.any { it.consensus.dir != 0 && it.consensus.dir != it.consensus.superDir }, "Tony's weighted side differs from the rooms' side somewhere")
        assertTrue(views.any { it.op != null && it.disagreesRooms }, "an open operation with the rooms on the other side exists")
    }

    @Test fun `without rooms and without the Oraculo there is no consensus and no entry`() {
        val t = m.tony(TonyProfile.AGRESSIVO)
        for (i in m.W - 1 until 700) { val v = t.step(TonyInputs(m.window(i), m.candles[i].openTime + 60_000)); assertFalse(v.consensus.available); assertNull(v.op) }
        assertTrue(t.journal.trades.isEmpty())
    }

    @Test fun `plain rooms are accepted when the super rooms are missing`() {
        val t = m.tony(TonyProfile.AGRESSIVO); var any = false
        for (i in m.W - 1 until 900) { val v = t.step(TonyInputs(m.window(i), m.candles[i].openTime + 60_000, rooms = m.rooms(i)!!.base)); any = any || v.consensus.available }
        assertTrue(any)
    }

    @Test fun `minds and extra evidence are listed but weigh nothing, and a veto blocks entries`() {
        val minds = TonyMinds(listOf(TonyMindRoom("Impulso", 9, 0, 3, 0))); val ev = listOf(TonyEvidence("Máquina da sala", 1, 0.9))
        val plain = m.tony(TonyProfile.AGRESSIVO); val fed = m.tony(TonyProfile.AGRESSIVO); val vetoed = m.tony(TonyProfile.AGRESSIVO)
        for (i in m.W - 1 until 900) { val a = plain.step(m.inputs(i)); val b = fed.step(m.inputs(i).copy(minds = minds, evidence = ev)); vetoed.step(m.inputs(i).copy(evidence = listOf(TonyEvidence("Guarda", 0, 1.0, veto = true, note = "teste"))))
            assertEquals(a.consensus.buyW, b.consensus.buyW); assertEquals(a.consensus.sellW, b.consensus.sellW); assertEquals(a.op?.op?.id, b.op?.op?.id) }
        assertTrue(plain.journal.trades.isNotEmpty()); assertEquals(plain.journal.trades.size, fed.journal.trades.size)
        assertTrue(fed.journal.trades.first().trace.any { "mentes 12 compra" in it && "não medido" in it }); assertTrue(fed.journal.trades.first().trace.any { "Máquina da sala" in it })
        assertTrue(vetoed.journal.trades.isEmpty() && vetoed.op == null, "a veto blocks every entry")
    }

    // ---------------------------------------------------------------- profiles
    @Test fun `both profiles trade with their own parameters`() {
        val (tm, _) = moderado; val (ta, _) = agressivo
        assertTrue(tm.journal.trades.size >= 10 && ta.journal.trades.size >= 10)
        assertTrue(tm.journal.trades.all { it.profile == TonyProfile.MODERADO } && ta.journal.trades.all { it.profile == TonyProfile.AGRESSIVO })
        val cm = TonyConfig.base(TonyProfile.MODERADO); val ca = TonyConfig.base(TonyProfile.AGRESSIVO)
        assertTrue(cm.minLead > ca.minLead && cm.minScore > ca.minScore && cm.maxContra < ca.maxContra && cm.minR2 > ca.minR2)
        assertFalse(cm.allowEarly); assertTrue(ca.allowEarly); assertFalse(cm.intrabarEntries || ca.intrabarEntries, "entries inside the candle are off until validated")
        assertTrue(tm.journal.trades.none { it.entryClass == TonyEntryClass.EARLY }, "Moderado never enters early")
        assertTrue(tm.journal.trades.none { it.regime == TonyRegime.INSTAVEL })
        assertTrue(ta.journal.trades.map { it.entryTime }.toSet() != tm.journal.trades.map { it.entryTime }.toSet(), "the profiles do not issue the same entries")
    }

    @Test fun `the shipped profile configurations come from the generated statistics and parse`() {
        for (p in TonyProfile.entries) { val c = TonyConfig.of(p); assertEquals(p, c.profile); assertEquals(c, TonyConfig.parse(c.save())); assertEquals(p == TonyProfile.CONTINUO, c.basic); assertFalse(c.intrabarEntries)
            assertEquals(0.0, c.mindsWeight); assertEquals(0.0, c.evidenceWeight) }
        assertNull(TonyConfig.parse("x;y")); assertEquals(TonyConfig.BASIC, TonyConfig.parse(TonyConfig.BASIC.save()))
    }

    @Test fun `a profile change in the middle of an operation keeps the opening parameters`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(t); val o = t.op!!
        t.setProfile(TonyProfile.MODERADO, TonyConfig.base(TonyProfile.MODERADO))
        assertEquals(TonyProfile.MODERADO, t.profile); assertEquals(TonyProfile.AGRESSIVO, t.op!!.cfg.profile)
        var k = i + 1; while (t.journal.trades.isEmpty()) { val v = t.step(m.inputs(k++)); assertEquals(TonyProfile.MODERADO, v.profile) }
        val closed = t.journal.trades.first(); assertEquals(o.id, closed.id); assertEquals(TonyProfile.AGRESSIVO, closed.profile)
        while (t.journal.trades.size < 2 && k < TonyMarket.SIZE) t.step(m.inputs(k++))
        assertEquals(TonyProfile.MODERADO, t.journal.trades[1].profile)
    }

    // ---------------------------------------------------------------- entries
    @Test fun `buy and sell entries carry coherent levels and a command`() {
        for ((t, views) in listOf(moderado, agressivo)) { val tr = t.journal.trades
            assertTrue(tr.any { it.dir > 0 } && tr.any { it.dir < 0 })
            for (x in tr) { assertTrue((x.entry - x.stop0) * x.dir > 0, "stop on the losing side"); assertTrue((x.t1 - x.entry) * x.dir > 0)
                if (!x.t2.isNaN()) assertTrue((x.t2 - x.t1) * x.dir >= 0); if (!x.t3.isNaN()) assertTrue((x.t3 - x.t2) * x.dir > 0) }
            val entries = views.flatMap { it.messages }.filter { it.comm == TonyComm.ENTRADA }
            assertEquals(tr.size + (if (t.op != null) 1 else 0), entries.size)
            for (e in entries) { assertEquals(if (e.dir > 0) "ENTRE NA COMPRA — BTCUSDT" else "ENTRE NA VENDA — BTCUSDT", e.command); assertTrue("stop" in e.reason && "Referência" in e.reason); assertTrue(e.opId > 0) }
        }
    }

    @Test fun `an entry respects the profile minimums and explains itself`() {
        val (t, views) = agressivo; val cfg = TonyConfig.base(TonyProfile.AGRESSIVO)
        for (v in views) for (o in v.ranking.filter { it.eligible }) { val p = o.plan!!
            assertTrue(o.score >= cfg.minScore - 1e-9); assertTrue(p.targets[0].r >= cfg.minR1 - 1e-9); assertTrue(p.stopDist > 0); assertTrue(p.targets[0].dist >= cfg.costMult * p.cost - 1e-9)
            assertEquals(TonyOpportunity.PARTS.size, o.parts.size); assertTrue(o.score in 0.0..1.0) }
        for (x in t.journal.trades) { val tx = x.trace.joinToString("\n")
            for (k in listOf("oportunidade:", "playbook:", "dados usados:", "fontes consultadas:", "a favor:", "contra:", "entrada:", "ALVO PRÓXIMO", "saídas previstas:", "saída:", "resultado:")) assertTrue(k in tx, "trace has '$k'")
            assertTrue("não é probabilidade" in tx) }
    }

    @Test fun `discarded opportunities say why and late ones are never chased`() {
        val (_, views) = moderado; val all = views.flatMap { it.ranking }
        assertTrue(all.any { it.status == TonyOppStatus.DESCARTADA } && all.any { it.status == TonyOppStatus.OBSERVACAO } && all.any { it.status == TonyOppStatus.CONFIRMADA })
        assertTrue(all.filter { !it.eligible }.all { it.reason.isNotBlank() })
        assertTrue(all.any { it.late }); assertTrue(all.filter { it.late }.none { it.eligible })
        val passed = views.flatMap { it.messages }.filter { it.comm == TonyComm.PASSOU }
        assertTrue(passed.isNotEmpty()); assertTrue(passed.all { it.command == "ENTRADA PERDIDA — NÃO PERSIGA" })
        assertTrue("Essa entrada já passou. Não vou perseguir o mercado. Procurando o próximo ponto." in TonyVoice.POOLS.getValue(TonyComm.PASSOU)[0])
    }

    // ---------------------------------------------------------------- one operation at a time, no duplicates
    @Test fun `one operation at a time, the scanner keeps running, no duplicated signal`() {
        for ((t, views) in listOf(moderado, agressivo)) { val tr = t.journal.trades
            assertEquals(tr.size, tr.map { it.id }.toSet().size); for (k in 1 until tr.size) assertTrue(tr[k].entryTime >= tr[k - 1].exitTime, "operations never overlap")
            var open = 0L
            for (v in views) { val entries = v.messages.count { it.comm == TonyComm.ENTRADA }; assertTrue(entries <= 1)
                if (entries == 1 && open != 0L) assertTrue(v.closed != null && v.closed!!.id == open, "a new entry comes only after the previous operation closed")
                open = v.op?.op?.id ?: 0L }
            assertTrue(views.any { it.op != null && it.ranking.isNotEmpty() }, "opportunities are still ranked while an operation is open")
            assertTrue(views.filter { it.op != null }.all { v -> v.messages.none { it.comm == TonyComm.ENTRADA && it.opId != v.op!!.op.id } })
        }
    }

    @Test fun `the next operation can start on the very tick the previous one closed`() {
        val (t, views) = agressivo; val tr = t.journal.trades
        assertTrue((1 until tr.size).any { tr[it].entryTime == tr[it - 1].exitTime }, "consecutive operations with no artificial wait")
        assertTrue(views.count { it.closed != null } >= tr.size - 1)
        assertTrue(views.filter { it.closed != null && it.op == null }.all { v -> v.phase == TonyPhase.TRADE_CLOSED && v.messages.any { it.comm == TonyComm.PROXIMA } })
    }

    @Test fun `the same closed candle twice decides nothing twice`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(t); val id = t.op!!.id; val n = t.journal.entries(null, null)
        val again = t.step(m.inputs(i)); assertTrue(again.messages.isEmpty()); assertEquals(id, t.op!!.id); assertEquals(n, t.journal.entries(null, null))
        val a = m.tony(TonyProfile.AGRESSIVO); val b = m.tony(TonyProfile.AGRESSIVO)
        for (k in m.W - 1 until 1200) { a.step(m.inputs(k)); b.step(m.inputs(k)); b.step(m.inputs(k)) }
        assertEquals(a.journal.trades.map { it.save() }, b.journal.trades.map { it.save() })
    }

    @Test fun `the engine is deterministic`() {
        val a = m.tony(TonyProfile.MODERADO); val b = m.tony(TonyProfile.MODERADO); val ma = m.run(a, to = 1500).flatMap { it.messages }.map { it.text }; val mb = m.run(b, to = 1500).flatMap { it.messages }.map { it.text }
        assertEquals(ma, mb); assertEquals(a.journal.save(), b.journal.save())
    }

    // ---------------------------------------------------------------- targets, management and exits
    @Test fun `targets and stops are tracked at their own prices`() {
        val (t, views) = agressivo; val tr = t.journal.trades
        val target = tr.filter { it.kind == TonyExit.TARGET }; val stop = tr.filter { it.kind == TonyExit.PROTECTIVE }
        assertTrue(target.isNotEmpty() && stop.isNotEmpty())
        for (x in target) { assertEquals(x.finalTarget, x.exit); assertTrue(x.gross > 0) }
        for (x in stop) { assertEquals(x.stopFinal, x.exit); if (x.stopFinal == x.stop0) assertTrue(x.gross < 0) }
        for (x in tr) { assertEquals(x.gross - x.cost, x.net, 1e-9); assertTrue(x.mfe >= 0 && x.mae >= 0); assertTrue(x.simulated); assertEquals("resultado SIMULADO por preço de referência", x.resultLabel) }
        // a protected stop sits at entry plus cost, and only after target 1 was touched
        val prot = views.flatMap { it.messages }.filter { it.command == "ALVO 1 ALCANÇADO — STOP PROTEGIDO" }
        assertTrue(prot.isNotEmpty())
        for (x in tr.filter { it.stopFinal != it.stop0 }) assertTrue((x.stopFinal - x.entry) * x.dir >= x.cost - 1e-9, "a moved stop never sits on the losing side of entry plus cost")
    }

    @Test fun `the open operation exposes everything the specification lists`() {
        val t = m.tony(TonyProfile.AGRESSIVO); m.untilOpen(t); val i = m.candles.indexOfFirst { it.openTime == t.op!!.bar }
        val v = t.step(m.inputs(i + 1)).op ?: return
        assertEquals(t.op!!.entry, v.entry); assertTrue(v.price > 0); assertEquals((v.price - v.entry) * v.dir, v.pnl, 1e-9); assertEquals((v.target - v.price) * v.dir, v.distanceToTarget, 1e-9)
        assertTrue(v.zoneLow.isNaN() || v.zoneLow <= v.zoneHigh, "an exit zone that was not measured stays unknown"); assertTrue(v.estimatedBarsLow <= v.estimatedBarsHigh); assertEquals(1, v.bars); assertNotNull(v.state); assertNotNull(v.momentum)
        assertEquals("posição SIMULADA por preço de referência", v.label); assertEquals(v.op.target.freqText, v.probabilityText)
    }

    @Test fun `early exits happen for their own reasons and at the candle close`() {
        val (t, _) = agressivo; val tr = t.journal.trades; val byTime = m.candles.associateBy { it.openTime + 60_000 }
        for (kind in listOf(TonyExit.MOMENTUM, TonyExit.INVALIDATION, TonyExit.TIME)) { val xs = tr.filter { it.kind == kind }; assertTrue(xs.isNotEmpty(), "$kind happens")
            for (x in xs) { assertEquals(byTime.getValue(x.exitTime).close, x.exit, "a thesis exit is priced at the close it was decided on"); assertTrue(x.exitReason.isNotBlank()) } }
        assertTrue(tr.filter { it.kind == TonyExit.TIME }.all { it.bars >= TonyConfig.base(TonyProfile.AGRESSIVO).horizon })
        assertTrue(tr.filter { it.kind == TonyExit.INVALIDATION }.all { "invalidação" in it.exitReason || "convergência virou" in it.exitReason })
    }

    @Test fun `the reference Tony basico only takes stop and target at fixed distances`() {
        val t = m.tony(TonyProfile.AGRESSIVO, TonyConfig.BASIC); m.run(t, to = 1500); val tr = t.journal.trades
        assertTrue(tr.size > 20); assertTrue(tr.all { it.play == TonyPlaybook.CONVERGENCIA && (it.kind == TonyExit.TARGET || it.kind == TonyExit.PROTECTIVE || it.kind == TonyExit.TIME) })
        for (x in tr) { assertEquals(1.0, abs(x.entry - x.stop0) / x.atr, 1e-6); assertEquals(2.0, abs(x.finalTarget - x.entry) / x.atr, 1e-6) }
    }

    @Test fun `a forming candle closes on a stop touch and never opens an entry while intrabar entries are off`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(t); val o = t.op!!; val next = m.candles[i + 1]
        val forming = next.copy(high = max(next.open, o.entry), low = min(next.open, o.entry), close = o.entry)
        val calm = t.peek(TonyInputs(m.window(i) .drop(1) + forming, forming.openTime + 20_000, price = o.entry, high = o.entry, low = o.entry))
        assertNotNull(calm.op); assertTrue(calm.messages.none { it.comm == TonyComm.ENTRADA })
        val beyond = o.stop - o.dir * 1.0
        val v = t.peek(TonyInputs(m.window(i).drop(1) + forming.copy(low = min(forming.low, beyond), high = max(forming.high, beyond), close = beyond), forming.openTime + 40_000, price = beyond, high = max(o.entry, beyond), low = min(o.entry, beyond)))
        val closed = assertNotNull(v.closed); assertEquals(TonyExit.PROTECTIVE, closed.kind); assertEquals(o.stop, closed.exit); assertNull(t.op)
        // idle peeks over many forming candles: no entry is ever issued inside a candle
        val idle = m.tony(TonyProfile.AGRESSIVO)
        for (k in m.W until 500) { val c = m.candles[k]; val f = c.copy(close = (c.open + c.close) / 2); val pv = idle.peek(TonyInputs(m.window(k - 1).drop(1) + f, c.openTime + 30_000)); assertTrue(pv.messages.none { it.comm == TonyComm.ENTRADA }); assertNull(idle.op) }
    }

    // ---------------------------------------------------------------- no opportunity
    @Test fun `a dead market gives no entry and an honest word, without flooding`() {
        val flat = List(700) { k -> val p = Fixtures.BASE + (if (k % 2 == 0) 0.5 else -0.5); Candle(Fixtures.T0 + k * 60_000L, p, p + 1, p - 1, p, 5.0, trades = 50.0, takerBuy = 2.5, perpClose = p) }
        val t = m.tony(TonyProfile.AGRESSIVO); val msgs = ArrayList<TonyMessage>()
        for (i in m.W - 1 until flat.size) { val win = m.window(i, flat); val v = t.step(TonyInputs(win, flat[i].openTime + 60_000, superView = SuperRooms.evaluate(win, flat[i].openTime))); msgs += v.messages; assertNull(v.op)
            assertTrue(v.phase == TonyPhase.SCANNING || v.phase == TonyPhase.IDLE || v.phase == TonyPhase.ENTRY_CANDIDATE) }
        assertTrue(t.journal.trades.isEmpty()); assertTrue(msgs.none { it.comm == TonyComm.ENTRADA })
        assertTrue(msgs.any { it.comm == TonyComm.ANALISANDO }); assertTrue(msgs.any { it.comm == TonyComm.SEM_OPORTUNIDADE && it.command == "SEM OPORTUNIDADE — FIQUE DE FORA" })
        val idle = msgs.filter { it.comm == TonyComm.ANALISANDO || it.comm == TonyComm.SEM_OPORTUNIDADE }
        for (k in 1 until idle.size) assertTrue(idle[k].time - idle[k - 1].time >= TraderTony.IDLE_GAP_MS, "idle talk is rate limited")
    }

    // ---------------------------------------------------------------- data problems
    @Test fun `a lost connection never invents an exit and gives up as unknown`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(t); val o = t.op!!; val now = m.candles[i].openTime + 60_000; val off = TonyHealth(connected = false)
        val v1 = t.step(m.inputs(i + 1, off).copy(now = now + 30_000)); assertNotNull(v1.op); assertEquals(o.stop, v1.op!!.stop); assertEquals("sem conexão com o mercado", v1.health)
        val said = v1.messages.single(); assertEquals(TonyComm.DADOS, said.comm); assertTrue("nenhum preço de saída é inventado" in said.reason)
        val v2 = t.step(m.inputs(i + 1, off).copy(now = now + 60_000)); assertTrue(v2.messages.isEmpty(), "said once"); assertNotNull(t.op)
        val v3 = t.step(m.inputs(i + 1, off).copy(now = now + 30_000 + TraderTony.NO_DATA_MS)); val x = assertNotNull(v3.closed)
        assertEquals(TonyExit.NO_DATA, x.kind); assertFalse(x.known); assertTrue(x.exit.isNaN() && x.gross.isNaN()); assertEquals("resultado desconhecido", x.resultLabel); assertNull(t.op)
        val st = TonyStatsLive.of(t.journal); assertEquals(1, st.closed); assertEquals(1, st.unknown); assertTrue(st.hitRate.isNaN() && st.expectancy.isNaN())
        // without an operation: idle, and no entry while the feed is down
        val idle = m.tony(TonyProfile.AGRESSIVO); for (k in m.W - 1 until 600) { val v = idle.step(m.inputs(k, off)); assertEquals(TonyPhase.IDLE, v.phase); assertNull(v.op) }
        assertEquals(0, idle.journal.entries(null, null))
    }

    @Test fun `late data pauses decisions and the operation resumes when the feed is back`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(t); val o = t.op!!; val now = m.candles[i].openTime + 60_000
        val v = t.step(m.inputs(i + 1, TonyHealth(stale = true, ageMs = 45_000)).copy(now = now + 45_000))
        assertTrue("dados atrasados há 45 s" in v.health); assertEquals(o.id, t.op!!.id); assertEquals(TonyComm.DADOS, v.messages.single().comm); assertEquals("DADOS ATRASADOS — OPERAÇÃO SEM ACOMPANHAMENTO", v.messages.single().command)
        val back = t.step(m.inputs(i + 1)); assertEquals("", back.health); assertTrue(back.op != null || back.closed != null, "the operation is followed again from real candles")
        assertTrue(t.journal.trades.all { it.known })
        // stale data with nothing open: no entry
        val idle = m.tony(TonyProfile.AGRESSIVO); for (k in m.W - 1 until 600) idle.step(m.inputs(k, TonyHealth(stale = true))); assertEquals(0, idle.journal.entries(null, null))
        // too few candles: no reading, no entry
        val few = m.tony(TonyProfile.AGRESSIVO).step(TonyInputs(m.candles.subList(0, 50), m.candles[49].openTime + 60_000)); assertNull(few.frame); assertEquals("candles insuficientes para ler o mercado", few.health)
    }

    // ---------------------------------------------------------------- restart
    @Test fun `a restart in the middle of an operation resumes it exactly`() {
        val whole = m.tony(TonyProfile.AGRESSIVO); val i = m.untilOpen(whole); val saved = whole.save(); val journal = whole.journal.save()
        var k = i + 1; while (whole.journal.trades.isEmpty()) whole.step(m.inputs(k++))
        val again = m.tony(TonyProfile.MODERADO); assertTrue(again.restore(saved)); assertTrue(again.journal.restore(journal))
        assertEquals(TonyProfile.AGRESSIVO, again.profile); assertEquals(TonyPhase.IN_POSITION, again.phase); assertEquals(saved, again.save())
        var q = i + 1; while (again.journal.trades.isEmpty()) again.step(m.inputs(q++))
        val a = whole.journal.trades.first(); val b = again.journal.trades.first()
        assertEquals(k, q); assertEquals(a.copy(trace = emptyList()).save(), b.copy(trace = emptyList()).save()); assertFalse(b.estimated)
    }

    @Test fun `an operation that ended while the app was closed is labelled and estimated`() {
        val whole = m.tony(TonyProfile.AGRESSIVO, TonyConfig.BASIC); val i = m.untilOpen(whole); val saved = whole.save(); val o = whole.op!!
        var k = i + 1; while (whole.journal.trades.isEmpty()) whole.step(m.inputs(k++)); val truth = whole.journal.trades.first()
        val again = m.tony(TonyProfile.AGRESSIVO, TonyConfig.BASIC); assertTrue(again.restore(saved))
        val v = again.step(m.inputs(k + 5)); val x = assertNotNull(v.closed)
        assertEquals(o.id, x.id); assertEquals(TonyExit.OFFLINE, x.kind); assertTrue(x.estimated && x.known); assertEquals(truth.exit, x.exit)
        assertTrue("encerrada enquanto o app estava fechado" in x.resultLabel); assertTrue(v.messages.any { it.comm == TonyComm.SAIDA && it.command == "OPERAÇÃO ENCERRADA" })
        // candles missing in between: nothing is claimed
        val gap = m.tony(TonyProfile.AGRESSIVO, TonyConfig.BASIC); assertTrue(gap.restore(saved)); val far = i + 400
        val g = assertNotNull(gap.step(m.inputs(far)).closed); assertEquals(TonyExit.OFFLINE, g.kind); assertFalse(g.known); assertTrue(g.exit.isNaN())
    }

    @Test fun `state of another instrument or damaged text is refused`() {
        val t = m.tony(TonyProfile.AGRESSIVO); m.untilOpen(t); val saved = t.save()
        assertFalse(m.tony(TonyProfile.AGRESSIVO, inst = Instrument.XAUUSD).restore(saved)); assertFalse(m.tony(TonyProfile.AGRESSIVO).restore("lixo")); assertFalse(m.tony(TonyProfile.AGRESSIVO).restore(saved.substringBefore('\n') + "\nlixo|lixo"))
        val idle = m.tony(TonyProfile.MODERADO); val fresh = m.tony(TonyProfile.AGRESSIVO); assertTrue(fresh.restore(idle.save())); assertEquals(TonyProfile.MODERADO, fresh.profile); assertNull(fresh.op)
        val o = t.op!!; val back = assertNotNull(TonyOp.parse(o.save())); assertEquals(o.save(), back.save()); assertEquals(o.targets.map { it.price to it.freq }, back.targets.map { it.price to it.freq })
    }

    // ---------------------------------------------------------------- the Oráculo is one voice, not the boss
    @Test fun `Tony can enter against the Oraculo and says so`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val ses = TonySession(); val msgs = ArrayList<TonyMessage>(); var disagree = 0
        for (i in 0 until m.W - 1) ses.add(m.candles[i])
        for (i in m.W - 1 until 1500) { ses.add(m.candles[i]); val sv = m.rooms(i)!!; val against = if (sv.dir != 0) -sv.dir else TonySources.ABSENT
            val f = TonyFrame.build(m.window(i), true, TonySources(TonySources.families(sv), true, sv.base.dir, sv.dir, against), sv.base, ses.vwap)
            val v = t.advance(f, m.candles[i].openTime + 60_000); msgs += v.messages; if (v.op != null && v.disagreesOracle) disagree++ }
        assertTrue(disagree > 0); val entries = msgs.filter { it.comm == TonyComm.ENTRADA }
        assertTrue(entries.any { "Tony discorda do Oráculo" in it.reason }); assertTrue(entries.filter { "Tony discorda do Oráculo" in it.reason }.all { it.line in TonyVoice.POOLS.getValue(TonyComm.ENTRADA)[1].map { l -> l.replace("{S}", TonyFmt.side(it.dir)).replace("{s}", TonyFmt.side(it.dir).lowercase()) } })
        assertTrue(t.journal.trades.any { x -> x.trace.any { "Oráculo no lado oposto" in it } })
    }

    // ---------------------------------------------------------------- real position informed by the user
    @Test fun `a real position is labelled real and closes on the informed price`() {
        val t = m.tony(TonyProfile.AGRESSIVO); assertFalse(t.markReal(100.0), "nothing open"); val i = m.untilOpen(t); val o = t.op!!
        assertFalse(t.markRealExit(o.entry, 0), "a simulated position has no real exit"); assertFalse(t.markReal(-1.0)); assertTrue(t.markReal(o.entry + 3))
        val v = t.step(m.inputs(i + 1)); if (v.op != null) { assertEquals("posição REAL informada pelo usuário", v.op!!.label)
            val out = o.entry + 3 + o.dir * 20.0; assertTrue(t.markRealExit(out, m.candles[i + 1].openTime + 90_000)); val x = t.journal.trades.last()
            assertTrue(x.real && !x.simulated); assertEquals(TonyExit.USER, x.kind); assertEquals(20.0, x.gross, 1e-9); assertEquals("resultado REAL informado pelo usuário", x.resultLabel); assertNull(t.op)
            assertEquals(1, TonyStatsLive.of(t.journal).real) }
    }

    // ---------------------------------------------------------------- measured frequencies only
    @Test fun `XAUUSD was not measured, so no frequency is ever shown for it`() {
        val t = TraderTony(Instrument.XAUUSD, TonyProfile.AGRESSIVO); assertFalse(t.model.measured); val views = m.run(t, to = 1200)
        val targets = views.flatMap { it.ranking }.mapNotNull { it.plan }.flatMap { it.targets }
        assertTrue(targets.isNotEmpty()); assertTrue(targets.all { it.freq == null && it.freqText == "probabilidade indisponível" })
        assertTrue(views.flatMap { it.messages }.filter { it.comm == TonyComm.ENTRADA }.all { "probabilidade indisponível" in it.reason })
        assertNull(TonyRecord.of("XAUUSD", TonyProfile.AGRESSIVO)); assertNull(TonyRecord.of("XAUUSD", TonyProfile.MODERADO))
    }

    @Test fun `a frequency shown for BTCUSDT is a count from the generated table`() {
        assertTrue(TonyStats.generated); val model = TonyModel.of(Instrument.BTCUSDT); assertTrue(model.measured); assertTrue(model.cells.isNotEmpty())
        val t = TraderTony(Instrument.BTCUSDT, TonyProfile.AGRESSIVO, config = TonyConfig.base(TonyProfile.AGRESSIVO)); val views = m.run(t, to = 1500); var checked = 0
        for (v in views) for (o in v.ranking) for (tg in o.plan?.targets ?: emptyList()) { val f = tg.freq
            if (f == null) assertEquals(TonyTarget.UNAVAILABLE, tg.freqText) else { val cell = assertNotNull(model.cell(o.play, v.frame!!.volCtx)); assertTrue(tg.n >= TonyModel.MIN_CELL); assertEquals(cell.n, tg.n)
                assertEquals(cell.reachAt(tg.r), f, 1e-9); assertTrue(f in 0.0..1.0); assertTrue("casos medidos" in tg.freqText); checked++ } }
        assertTrue(checked > 0)
    }

    @Test fun `the excursion table interpolates and inverts consistently`() {
        val cell = TonyCell(1000, DoubleArray(TonyCell.POINTS) { 1.0 / (1 + (it + 1) * TonyCell.STEP) }, 3.0, 6.0, 0.2, 0.9, 2.0)
        assertEquals(0.5, cell.reachAt(1.0), 1e-9); assertEquals(1.0 / 3, cell.reachAt(2.0), 1e-9); assertEquals(1.0, cell.reachAt(0.0)); assertTrue(cell.reachAt(7.0).isNaN())
        assertEquals(1.0, cell.rAt(0.5), 1e-9); assertEquals(2.0, cell.rAt(1.0 / 3), 1e-6); assertTrue(cell.rAt(0.01).isNaN())
        val back = assertNotNull(TonyCell.parse(cell.save())); assertEquals(cell.n, back.n); assertEquals(cell.reachAt(1.5), back.reachAt(1.5), 1e-4); assertNull(TonyCell.parse("1;2;3"))
    }

    @Test fun `the lab record is a past measurement with its warning`() {
        assertNull(TonyRecord.of("BTCUSDT", TonyProfile.CONTINUO), "the continuous profile is measured in docs/office-lab.md, not in TonyStats")
        for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) { val r = assertNotNull(TonyRecord.of("BTCUSDT", p)); assertTrue(r.ops > 0); assertTrue(r.period.startsWith(TonyStats.testFrom)); assertEquals(r.net + TonyStats.cost, r.gross, 0.011)
            assertEquals(if (p == TonyProfile.MODERADO) TonyStats.paysCostModerado else TonyStats.paysCostAgressivo, r.paysCost) }
        assertEquals(TonyStats.paysCostModerado || TonyStats.paysCostAgressivo, TonyStats.paysCost); assertFalse(TonyStats.intrabarValidated)
        for (k in listOf("MODERADO", "AGRESSIVO", "BASICO", "ORACULO", "SALAS")) assertTrue(k in TonyStats.record, "the lab compared against $k")
    }

    // ---------------------------------------------------------------- journal and statistics
    @Test fun `history and statistics are kept per profile and asset and survive a round trip`() {
        val (ta, _) = agressivo; val (tm, _) = moderado; val j = TonyJournal(); for (x in ta.journal.trades) j.add(x); for (x in tm.journal.trades) j.add(x.copy(symbol = "XAUUSD"))
        j.count("BTCUSDT", TonyProfile.AGRESSIVO, 50, ta.journal.trades.size); j.count("XAUUSD", TonyProfile.MODERADO, 30, tm.journal.trades.size)
        val byP = TonyStatsLive.byProfile(j); val byA = TonyStatsLive.byAsset(j)
        assertEquals(ta.journal.trades.size, byP.getValue(TonyProfile.AGRESSIVO).closed); assertEquals(tm.journal.trades.size, byA.getValue("XAUUSD").closed); assertEquals(50, byP.getValue(TonyProfile.AGRESSIVO).analysed)
        val s = TonyStatsLive.of(ta.journal); val tr = ta.journal.trades
        assertEquals(tr.count { it.net > 0 }.toDouble() / tr.size, s.hitRate, 1e-9); assertEquals(tr.sumOf { it.net }, s.net, 1e-6); assertEquals(s.net / tr.size, s.expectancy, 1e-9); assertTrue(s.maxDrawdown >= 0 && s.meanMinutes > 0)
        assertEquals(tr.sumOf { it.gross - 10.0 }, TonyStatsLive.of(ta.journal, cost = 10.0).net, 1e-6, "the user's own cost replaces the estimate")
        val back = TonyJournal(); assertTrue(back.restore(j.save())); assertEquals(j.trades.map { it.save() }, back.trades.map { it.save() }); assertEquals(50, back.analysed("BTCUSDT", TonyProfile.AGRESSIVO)); assertEquals(30, back.analysed("XAUUSD", null)); assertEquals(j.entries(null, null), back.entries(null, null))
        for (x in tr.take(20)) assertEquals(x.save(), TonyTrade.parse(x.save())!!.save()); assertNull(TonyTrade.parse("a|b"))
        assertTrue(ta.journal.analysed("BTCUSDT", TonyProfile.AGRESSIVO) >= ta.journal.entries("BTCUSDT", TonyProfile.AGRESSIVO)); assertEquals(tr.size + (if (ta.op != null) 1 else 0), ta.journal.entries(null, null))
    }

    // ---------------------------------------------------------------- personality: words only
    @Test fun `personality changes the words and nothing else`() {
        val runs = TonyIntensity.entries.map { lvl -> val t = m.tony(TonyProfile.AGRESSIVO, voice = TonyVoice(lvl)); t to m.run(t, to = 1500).flatMap { it.messages } }
        val base = runs[1]; for ((t, msgs) in runs) { assertEquals(base.first.journal.trades.map { it.copy(trace = emptyList()) }, t.journal.trades.map { it.copy(trace = emptyList()) })
            assertEquals(base.second.map { Triple(it.comm, it.command, it.reason) }, msgs.map { Triple(it.comm, it.command, it.reason) }) }
        assertTrue(runs[0].second.all { it.line.isEmpty() && it.text == "${it.command}. ${it.reason}" }); assertTrue(runs[1].second.all { it.line.isNotEmpty() && it.line in it.text })
        assertTrue(runs[2].second.all { m -> TonyVoice.EXTRA.any { it in m.text } })
        val lines = base.second.filter { it.comm == TonyComm.ENTRADA }.map { it.line }; assertTrue(lines.toSet().size > 1, "the same state does not always use the same sentence")
        assertTrue((1 until lines.size).count { lines[it] == lines[it - 1] } < lines.size / 2)
    }

    @Test fun `every state of the specification has original lines and no borrowed character`() {
        for (c in TonyComm.entries) { val pools = TonyVoice.POOLS.getValue(c); assertTrue(pools.isNotEmpty() && pools.all { it.isNotEmpty() }) }
        val all = (TonyVoice.POOLS.values.flatten().flatten() + TonyVoice.EXTRA).joinToString(" ").lowercase()
        for (bad in listOf("montana", "scarface", "say hello", "little friend", "o mundo é seu", "the world is yours", "droga", "cocaína", "matar", "garant", "lucro certo", "sem risco")) assertFalse(bad in all, "'$bad' is not in Tony's mouth")
        assertFalse(Regex("\\b(arma|armas|tiro|pó)\\b").containsMatchIn(all))
        val v = TonyVoice(); val a = v.say(0, "BTCUSDT", TonyComm.ANALISANDO, "ANALISANDO — AGUARDE", "regime lateral"); val b = v.say(0, "BTCUSDT", TonyComm.ANALISANDO, "ANALISANDO — AGUARDE", "regime lateral")
        assertTrue(a.line != b.line); assertEquals("regime lateral.", a.reason); assertTrue(a.text.startsWith("ANALISANDO — AGUARDE. "))
    }

    @Test fun `progress talk about an open operation is rate limited`() {
        val (_, views) = agressivo; val prog = views.flatMap { it.messages }.filter { it.comm == TonyComm.ANDAMENTO }
        assertTrue(prog.isNotEmpty()); for (k in 1 until prog.size) assertTrue(prog[k].time - prog[k - 1].time >= TraderTony.PROGRESS_GAP_MS)
        assertTrue(prog.all { it.command == "MANTENHA A OPERAÇÃO" })
    }

    // ---------------------------------------------------------------- module guard and timing
    @Test fun `a module that fails is reported unavailable and the core keeps running`() {
        val t = m.tony(TonyProfile.AGRESSIVO, probe = { if (it == "consenso") throw IllegalStateException("teste") })
        for (i in m.W - 1 until 700) { val v = t.step(m.inputs(i)); assertTrue("consenso" in v.modulesDown); assertFalse(v.consensus.available); assertNull(v.op); assertNotNull(v.frame) }
        val g = m.tony(TonyProfile.AGRESSIVO, probe = { if (it == "gestão") throw IllegalStateException("teste") }); val i = m.untilOpen(g); val o = g.op!!; var k = i + 1
        while (g.op != null && k < i + 100) { val v = g.step(m.inputs(k++)); if (g.op != null) assertTrue("gestão" in v.modulesDown) }
        val x = g.journal.trades.first(); assertEquals(o.id, x.id); assertTrue(x.kind == TonyExit.PROTECTIVE || x.kind == TonyExit.TARGET || x.kind == TonyExit.TIME, "with management down only price and time close the operation")
        val broken = m.tony(TonyProfile.AGRESSIVO, probe = { if (it == "regime") throw IllegalStateException("teste") }); val bv = broken.step(m.inputs(500)); assertTrue("regime" in bv.modulesDown)
    }

    @Test fun `a slow module is skipped after repeated overruns`() {
        val g = TonyGuard(1_000) { if (it == "padrões") Thread.sleep(3) }; var ran = 0
        repeat(TonyGuard.TRIP) { g.run(TonyGuard.PATTERNS) { ran++ } }; assertEquals(TonyGuard.TRIP, ran); assertFalse(g.failed[TonyGuard.PATTERNS])
        repeat(TonyGuard.SKIP) { g.run(TonyGuard.PATTERNS) { ran++ } }; assertEquals(TonyGuard.TRIP, ran, "skipped"); assertTrue(g.failed[TonyGuard.PATTERNS]); assertEquals(listOf("padrões"), g.down())
        g.run(TonyGuard.PATTERNS) { ran++ }; assertEquals(TonyGuard.TRIP + 1, ran, "tried again after the pause")
        val off = TonyGuard(0) { Thread.sleep(2) }; repeat(10) { off.run(0) { ran++ } }; assertTrue(off.down().isEmpty(), "a budget of 0 switches the time rule off")
    }

    @Test fun `every tick carries its timings per stage`() {
        val t = m.tony(TonyProfile.AGRESSIVO); val ns = System.nanoTime(); val v = t.step(m.inputs(500).copy(receivedNs = ns))
        assertEquals(ns, v.timing.receivedNs); assertTrue(v.timing.frameMicros >= 0 && v.timing.modulesMicros >= 0 && v.timing.totalMicros >= v.timing.frameMicros); assertTrue(v.timing.sinceReceivedMicros >= v.timing.totalMicros)
        assertEquals(TonyGuard.NAMES.size, v.timing.perModuleMicros.size); assertEquals(-1, t.step(m.inputs(501)).timing.sinceReceivedMicros)
    }

    // ---------------------------------------------------------------- market reading
    @Test fun `the frame names regimes and momentum from real candle arithmetic`() {
        val (_, views) = agressivo; val frames = views.mapNotNull { it.frame }
        assertTrue(frames.map { it.regime }.toSet().size >= 5, "several regimes appear"); assertTrue(frames.map { it.momentum }.toSet().size >= 4)
        for (f in frames) { assertTrue(f.atr > 0); assertTrue(f.hi20 >= f.lo20); assertTrue(f.quality in 0.0..1.0); if (f.regime == TonyRegime.ALTA) assertTrue(f.regimeDir > 0); if (f.regime == TonyRegime.BAIXA) assertTrue(f.regimeDir < 0)
            for (tr in f.triggers) { assertTrue(tr.dir == 1 || tr.dir == -1); assertTrue(tr.note.isNotBlank()); assertTrue(tr.quality in 0.0..1.0) } }
        val up = TonyFrame.build(Fixtures.trend(200, 12.0), true, TonySources.NONE, null, Double.NaN)!!; assertEquals(TonyRegime.ALTA, up.regime)
        val down = TonyFrame.build(Fixtures.trend(200, -12.0, 90_000.0), true, TonySources.NONE, null, Double.NaN)!!; assertEquals(TonyRegime.BAIXA, down.regime)
        assertTrue(up.buyShare1.isNaN() && up.perpLead.isNaN(), "a field the candles do not carry stays unknown, never estimated")
        assertNull(TonyFrame.build(Fixtures.trend(50, 1.0), true, TonySources.NONE, null, Double.NaN))
    }

    @Test fun `a frame never reads past its last candle`() {
        val i = 900; val a = TonyFrame.build(m.window(i), true, TonySources.NONE, null, Double.NaN)!!
        val tampered = m.candles.toMutableList(); for (k in i + 1 until i + 50) tampered[k] = tampered[k].copy(close = 1.0, high = 2.0, low = 0.5)
        val b = TonyFrame.build(m.window(i, tampered), true, TonySources.NONE, null, Double.NaN)!!
        assertEquals(a.regime, b.regime); assertEquals(a.momentum, b.momentum); assertEquals(a.atr, b.atr); assertEquals(a.triggers.map { it.play to it.dir }, b.triggers.map { it.play to it.dir })
    }
}
