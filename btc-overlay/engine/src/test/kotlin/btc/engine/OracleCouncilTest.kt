package btc.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Oráculo's interpreters and prophets on hand-built inputs and hand-built tables: one rule at a time, no market data needed. */
class OracleCouncilTest {
    private val cfg = EngineConfig(); private val t0 = 1_800_000_000_000L; private val sel = "2026-01-01 a 2026-06-30"; private val tst = "2026-07-01 a 2026-12-02"
    private val fams = mapOf("Tendência" to 0.5, "Momentum" to 0.6, "Fluxo" to 0.3)
    private fun cons(score: Double, f: Map<String, Double> = fams, fast: Double = score) = OracleConsensus(score, if (score >= Oracle.DIR) 1 else if (score <= -Oracle.DIR) -1 else 0, 80, f, emptyList(), 30, 0, fast, 2)
    private fun mkt(lo: Double = 99_900.0, hi: Double = 100_100.0, structure: Int = 0, atrPct: Double = 0.5, trend: Int = 1, body: Double = 0.3, levelKey: Int = -1, level: Double = Double.NaN) =
        CouncilMarket(100_080.0, 99_920.0, structure, hi, lo, atrPct, trend, body, levelKey, level)
    private fun row(vararg x: Double) = x
    /** Alcance and Desfecho cells of [mkt] with a consensus reading: middle volatility tercile, moderate trend, ATR at its median. */
    private val aKey = OracleCouncil.alcanceKey(mkt(), "CONSENSO"); private val dKey = OracleCouncil.desfechoKey(mkt(), "CONSENSO"); private val hour = OracleCouncil.hourOf(t0)
    private val tables = CouncilTables(sel, tst, 6.4,
        alcance = mapOf(aKey to row(1000.0, 900.0, 0.46, 0.47, 0.01, 0.01, 0.3, 0.7, 1.2, 0.3, 0.6, 1.1, 0.68, 0.61, 0.49, 0.48)),
        continuacao = mapOf(1 to row(500.0, 400.0, 0.48, 0.60, 0.02, 0.02, 0.2, 0.01, 0.21), 0 to row(120.0, 90.0, 0.5, 0.5, 0.05, 0.05, 0.2, 0.0, 0.2)),
        nivel = mapOf(0 to row(700.0, 100.0, 0.55, 0.40, 0.02, 0.05, 0.12)),
        hora = mapOf(hour to row(2000.0, 1800.0, 0.10, -0.20, 0.30, 0.30, -6.30, -6.60, 45.0, 40.0)),
        desfecho = mapOf(dKey to row(1200.0, 1100.0, -0.50, 0.20, 0.30, 0.30, 0.45, 0.37, 0.15, 0.03, -6.90, -6.20, 0.46, 0.36, 0.15, 0.03)),
        strong = row(5000.0, -0.90, 0.20, 30000.0, 0.10, 0.10, 4000.0, -0.5, 0.2, 28000.0, 0.0, 0.1))
    private val council = OracleCouncil(Instrument.BTCUSDT, tables, CouncilVeto.OFF)
    private val gold = OracleCouncil(Instrument.XAUUSD, null, CouncilVeto.OFF)
    private fun inp(side: Int = 1, price: Double = 100_000.0, atr: Double = 50.0, cost: Double = 6.4, c: OracleConsensus? = cons(0.4), kind: String = "CONSENSO", op: OracleOp? = null, opBars: Int = 0,
                    signal: Double = price, target: Double = price + side * 60.0, stop: Double = price - side * 50.0, proj: Projection? = null, second: Int = 60, closed: Boolean = true,
                    entryFamilies: List<String> = emptyList(), market: CouncilMarket? = mkt()) =
        CouncilInput(t0, price, atr, cost, OracleLevel.AGRESSIVO, c, side, kind, op, opBars, op?.entry ?: price, signal, target, stop, proj, second, closed, Oracle.HORIZON, entryFamilies, market)
    private fun proj(d: Int, px: Double) = Projection(d, px, px + d * 60.0, px + d * 20.0, px + d * 90.0, px - d * 50.0, 0.1, 2, 5, 0.5, Level.MODERADO, 1000, false, "teste")
    private fun op(d: Int = 1, entry: Double = 100_000.0, score0: Double = 0.4) = OracleOp(d, entry, t0 - 120_000, t0 / 60_000 - 2, 50.0, entry - d * 50.0, entry + d * 60.0, true, proj(d, entry), "teste", 50, score0, 60, OracleLevel.AGRESSIVO, "CONSENSO", 6.4, null)
    private fun CouncilView.of(w: Interpreter) = interpreter(w)

    @Test fun structureIsAgainstBuyingTheTopOfTheRangeAndReadsTheSwings() {
        val top = council.read(inp(price = 100_090.0)).of(Interpreter.ESTRUTURA)
        assertEquals(CouncilStance.CONTRA, top.stance); assertTrue("Comprando no topo da faixa" in top.text, top.text); assertEquals(0.95, top.fields.getValue("rangePos"), 1e-9)
        assertTrue("Último fundo confirmado em 99.920" in top.text && "3,4 ATR" in top.text, top.text)
        val sellTop = council.read(inp(side = -1, price = 100_090.0)).of(Interpreter.ESTRUTURA); assertEquals(CouncilStance.FAVOR, sellTop.stance, "selling the upper part of a mixed range")
        assertEquals(CouncilStance.CONTRA, council.read(inp(side = -1, price = 99_905.0)).of(Interpreter.ESTRUTURA).stance, "selling the bottom of the range")
        val against = council.read(inp(market = mkt(structure = -1))).of(Interpreter.ESTRUTURA); assertEquals(CouncilStance.CONTRA, against.stance); assertTrue("contra a estrutura" in against.text && "descendentes" in against.text)
        assertEquals(CouncilStance.FAVOR, council.read(inp(market = mkt(structure = 1))).of(Interpreter.ESTRUTURA).stance)
        assertEquals(CouncilStance.NEUTRO, council.read(inp()).of(Interpreter.ESTRUTURA).stance, "the middle of a mixed range says nothing")
        assertEquals(CouncilStance.FAVOR, council.read(inp(price = 99_950.0)).of(Interpreter.ESTRUTURA).stance, "buying the lower part of a mixed range")
        assertEquals(CouncilStance.NEUTRO, council.read(inp(side = 0)).of(Interpreter.ESTRUTURA).stance); assertEquals(CouncilStance.NEUTRO, council.read(inp(market = null)).of(Interpreter.ESTRUTURA).stance)
    }

    @Test fun costIsTheDeskArithmeticAndNothingElse() {
        val ok = council.read(inp()).of(Interpreter.CUSTO)
        assertEquals(CouncilStance.FAVOR, ok.stance); assertEquals(Oracle.breakEven(60.0, 50.0, 6.4), ok.fields.getValue("breakEven"), 1e-12); assertEquals(1.2, ok.fields.getValue("rr"), 1e-12)
        assertTrue("retorno/risco 1,20" in ok.text && "51,3%" in ok.text, ok.text)
        val tight = council.read(inp(target = 100_020.0)).of(Interpreter.CUSTO); assertEquals(CouncilStance.CONTRA, tight.stance); assertTrue("Conta apertada" in tight.text)
        val none = council.read(inp(target = 100_015.0)).of(Interpreter.CUSTO); assertEquals(CouncilStance.CONTRA, none.stance); assertTrue("Não paga o custo" in none.text, "15 is below three costs of 6.4")
        assertEquals(CouncilStance.NEUTRO, council.read(inp(target = 100_040.0, stop = 99_960.0)).of(Interpreter.CUSTO).stance, "46.4 / 80 = 58% sits between the two limits")
        assertEquals(CouncilStance.CONTRA, council.read(inp(cost = 12.0, target = 100_040.0, stop = 99_960.0)).of(Interpreter.CUSTO).stance, "the user's own higher cost changes the reading")
        val bare = council.read(inp(target = Double.NaN, stop = Double.NaN)).of(Interpreter.CUSTO); assertTrue("1 ATR" in bare.text); assertEquals(56.4 / 100.0, bare.fields.getValue("breakEven"), 1e-12)
        MeasuredHit.of("BTCUSDT", OracleLevel.AGRESSIVO)?.let { assertEquals(it.share, ok.fields.getValue("measuredShare"), 0.0); assertTrue(MeasuredHit.LABEL in ok.text) }
        val g = gold.read(inp(price = 4000.0, atr = 2.0, cost = 0.2, target = 4002.4, stop = 3998.0)).of(Interpreter.CUSTO); assertTrue("não medido para XAUUSD" in g.text && g.fields.getValue("measuredShare").isNaN())
    }

    @Test fun timeReadsTheCandleClockAndTheOperationAgainstItsProjection() {
        val closed = council.read(inp()).of(Interpreter.TEMPO); assertEquals(CouncilStance.NEUTRO, closed.stance); assertTrue("Candle fechado" in closed.text)
        val forming = council.read(inp(second = 20, closed = false)).of(Interpreter.TEMPO); assertTrue("20 s de 60" in forming.text && "faltam 40 s" in forming.text && "20 s de leitura sustentada" in forming.text, forming.text)
        val inside = council.read(inp(op = op(), opBars = 2)).of(Interpreter.TEMPO); assertEquals(CouncilStance.FAVOR, inside.stance); assertEquals(8.0, inside.fields.getValue("barsLeft"), 0.0); assertTrue("dentro dos 2 a 5 candles" in inside.text)
        val late = council.read(inp(op = op(), opBars = 6)).of(Interpreter.TEMPO); assertEquals(CouncilStance.CONTRA, late.stance); assertTrue("passou dos 2 a 5 candles" in late.text && "Saída por tempo em 4 candles" in late.text, late.text)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(op = op().copy(projection = null), opBars = 6)).of(Interpreter.TEMPO).stance, "without a projection there is no window to compare with")
    }

    @Test fun consensusCountsFamiliesNamesTheDivergenceAndQuotesTheMeasuredFact() {
        val clean = council.read(inp()).of(Interpreter.CONSENSO); assertEquals(CouncilStance.FAVOR, clean.stance); assertTrue("3 de 3 famílias a favor da compra, 0 contra" in clean.text, clean.text)
        val div = council.read(inp(c = cons(0.4, fams + ("Reversão" to -0.5)))).of(Interpreter.CONSENSO); assertEquals(CouncilStance.CONTRA, div.stance); assertTrue("divergência forte: Reversão" in div.text)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(c = cons(0.3, mapOf("Tendência" to 0.5, "Momentum" to 0.6, "Liquidez" to 0.1)))).of(Interpreter.CONSENSO).stance, "two families are not enough to be in favour")
        assertEquals(CouncilStance.CONTRA, council.read(inp(side = -1)).of(Interpreter.CONSENSO).stance, "every family is on the other side")
        // the table of this test says stretched entries did worse by more than 2 SE: -0.90 +- 0.20 against +0.10 +- 0.10
        val hot = council.read(inp(c = cons(0.6))).of(Interpreter.CONSENSO); assertEquals(CouncilStance.CONTRA, hot.stance)
        assertTrue("−0,90" in hot.text && "n=5.000" in hot.text && "+0,10" in hot.text && sel in hot.text && "pior" in hot.text, hot.text); assertEquals(-0.90, hot.fields.getValue("strongGross"), 0.0)
        val mild = OracleCouncil(Instrument.BTCUSDT, CouncilTables(sel, tst, 6.4, emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), row(5000.0, 0.0, 0.2, 30000.0, 0.1, 0.1)), CouncilVeto.OFF).read(inp(c = cons(0.6))).of(Interpreter.CONSENSO)
        assertEquals(CouncilStance.FAVOR, mild.stance, "a difference inside 2 SE does not turn it"); assertTrue("dentro de 2 erros-padrão" in mild.text)
        val g = gold.read(inp(c = cons(0.6))).of(Interpreter.CONSENSO); assertEquals(CouncilStance.FAVOR, g.stance); assertTrue("não medida para XAUUSD" in g.text)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(side = 0, c = cons(0.1))).of(Interpreter.CONSENSO).stance); assertEquals(CouncilStance.NEUTRO, council.read(inp(c = null)).of(Interpreter.CONSENSO).stance)
    }

    @Test fun volatilityComparesTheCandleWithTheCostAndSaysHowCloseTheGateIs() {
        val dead = council.read(inp(atr = 20.0)).of(Interpreter.REGIME); assertEquals(CouncilStance.CONTRA, dead.stance); assertTrue("Mercado morto" in dead.text && "3,1 custos" in dead.text, dead.text)
        val live = council.read(inp(atr = 60.0, market = mkt(atrPct = 0.7))).of(Interpreter.REGIME); assertEquals(CouncilStance.FAVOR, live.stance); assertTrue("expansão" in live.text && "percentil 70" in live.text)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(atr = 40.0)).of(Interpreter.REGIME).stance); assertEquals(CouncilStance.CONTRA, council.read(inp(atr = 40.0, market = mkt(atrPct = 0.05))).of(Interpreter.REGIME).stance)
        assertEquals(minOf(50.0 / 12.8, 60.0 / 19.2), live.fields.getValue("gateMargin"), 1e-12)
        val near = council.read(inp(target = 100_022.0, stop = 99_985.0)).of(Interpreter.REGIME); assertTrue("perto de atuar" in near.text, near.text)
        assertTrue("barra esta entrada" in council.read(inp(target = 100_015.0)).of(Interpreter.REGIME).text)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(atr = Double.NaN)).of(Interpreter.REGIME).stance)
    }

    @Test fun exitSaysWhetherTheEntryThesisIsStillStanding() {
        assertEquals(CouncilStance.NEUTRO, council.read(inp()).of(Interpreter.SAIDA).stance, "no operation, nothing to follow")
        val names = fams.keys.toList()
        val alive = council.read(inp(price = 100_010.0, op = op(), opBars = 1, entryFamilies = names)).of(Interpreter.SAIDA)
        assertEquals(CouncilStance.FAVOR, alive.stance); assertTrue("3 de 3 famílias da entrada ainda apoiam a compra" in alive.text, alive.text); assertEquals(1.2, alive.fields.getValue("stopAtr"), 1e-9); assertEquals(1.0, alive.fields.getValue("targetAtr"), 1e-9)
        val weak = council.read(inp(op = op(), opBars = 1, entryFamilies = names, c = cons(0.3, mapOf("Tendência" to 0.5, "Momentum" to 0.0, "Fluxo" to -0.1)))).of(Interpreter.SAIDA)
        assertEquals(CouncilStance.CONTRA, weak.stance); assertTrue("Tese enfraquecida: 1 de 3" in weak.text)
        val flip = council.read(inp(op = op(), opBars = 1, entryFamilies = names, c = cons(-0.1, fams))).of(Interpreter.SAIDA); assertEquals(CouncilStance.CONTRA, flip.stance); assertTrue("Risco de virada" in flip.text && flip.fields.getValue("flipRisk") == 1.0)
        assertEquals(CouncilStance.NEUTRO, council.read(inp(op = op(), opBars = 1, entryFamilies = names, c = cons(0.1, fams, fast = 0.1))).of(Interpreter.SAIDA).stance, "standing, but at less than half the entry's consensus")
        assertEquals(CouncilStance.NEUTRO, council.read(inp(op = op(), c = null)).of(Interpreter.SAIDA).stance)
    }

    @Test fun manualExecutionStatesItsRuleAndThePriceItHoldsUntil() {
        val ok = council.read(inp(price = 100_005.0, signal = 100_000.0)).of(Interpreter.EXECUCAO)
        assertEquals(CouncilStance.FAVOR, ok.stance); assertTrue("Entrada ainda válida até 100.013" in ok.text && "regra: até 0,25 ATR" in ok.text && "+0,10 ATR" in ok.text, ok.text); assertEquals(100_012.5, ok.fields.getValue("validUntil"), 1e-9)
        val gone = council.read(inp(price = 100_020.0, signal = 100_000.0)).of(Interpreter.EXECUCAO); assertEquals(CouncilStance.CONTRA, gone.stance); assertTrue("Entrada passou" in gone.text && "0,40 ATR (3,1 custos)" in gone.text, gone.text)
        val sunk = council.read(inp(price = 99_970.0, signal = 100_000.0, stop = 99_950.0, target = 100_060.0)).of(Interpreter.EXECUCAO); assertEquals(CouncilStance.CONTRA, sunk.stance); assertTrue("metade do caminho até o stop" in sunk.text)
        val sell = council.read(inp(side = -1, price = 99_980.0, signal = 100_000.0)).of(Interpreter.EXECUCAO); assertEquals(CouncilStance.CONTRA, sell.stance); assertEquals(99_987.5, sell.fields.getValue("validUntil"), 1e-9)
        val open = council.read(inp(price = 100_004.0, op = op(), opBars = 1)).of(Interpreter.EXECUCAO); assertEquals(CouncilStance.FAVOR, open.stance, "with an operation, the signalled price is its entry")
        assertEquals(CouncilStance.NEUTRO, council.read(inp(side = 0)).of(Interpreter.EXECUCAO).stance); assertEquals(CouncilStance.NEUTRO, council.read(inp(signal = Double.NaN)).of(Interpreter.EXECUCAO).stance)
    }

    @Test fun reachProphetRepeatsItsTableWithNPeriodAndTheTestColumn() {
        val p = council.read(inp()).prophet(Prophet.ALCANCE)
        assertTrue(p.available && !p.unstable); assertEquals(1000, p.n); assertEquals(sel, p.period); assertEquals(0.46, p.value, 0.0); assertEquals(900, p.nTest); assertEquals(0.47, p.valueTest, 0.0); assertEquals(tst, p.testPeriod)
        assertTrue("Em 1.000 leituras parecidas" in p.text && sel in p.text && "46,0%" in p.text && "n=900" in p.text && "47,0%" in p.text && "INSTÁVEL" !in p.text, p.text)
        assertTrue("Mediana a favor 0,70 ATR (US$ 35)" in p.text && "contra 0,60 ATR (US$ 30)" in p.text, "quantiles in ATR and in USD of the current ATR: ${p.text}"); assertEquals(35.0, p.fields.getValue("mfeQ50Usd"), 1e-9)
        assertTrue("chance" !in p.text.lowercase() && "vai " !in p.text.lowercase(), "a count of the past, never a forecast")
        val none = council.read(inp(side = 0, kind = "")).prophet(Prophet.ALCANCE); assertTrue(!none.available && none.why == OracleCouncil.NOT_NOW)
        val other = council.read(inp(kind = "MOTOR")).prophet(Prophet.ALCANCE); assertTrue(!other.available && other.why == OracleCouncil.SMALL && other.n == 0, "a cell the table does not have is a small sample, not a guess")
    }

    @Test fun continuationProphetMarksItselfUnstableWhenTheTestDisagrees() {
        val p = council.read(inp(market = mkt(body = 1.2))).prophet(Prophet.CONTINUACAO)
        assertTrue(p.available && p.unstable, "0.48 against 0.60 with errors of 0.02 is far more than 2 SE"); assertTrue("INSTÁVEL" in p.text && "500 candles de impulso de alta" in p.text && "48,0%" in p.text && "60,0%" in p.text, p.text)
        assertTrue(OracleCouncil.unstable(row(0.0, 0.0, 0.48, 0.60, 0.02, 0.02)) && !OracleCouncil.unstable(row(0.0, 0.0, 0.48, 0.52, 0.02, 0.02)))
        val quiet = council.read(inp()).prophet(Prophet.CONTINUACAO); assertTrue(!quiet.available && quiet.why == OracleCouncil.NOT_NOW && "0,3 ATR" in quiet.text)
        val down = council.read(inp(market = mkt(body = -1.2))).prophet(Prophet.CONTINUACAO); assertTrue(!down.available && down.why == OracleCouncil.SMALL && down.n == 120 && "mínimo 300" in down.text, down.text)
        assertEquals(-1, OracleCouncil.continuacaoKey(0.99)); assertEquals(1, OracleCouncil.continuacaoKey(1.0)); assertEquals(2, OracleCouncil.continuacaoKey(-1.5)); assertEquals(5, OracleCouncil.continuacaoKey(3.0))
    }

    @Test fun levelProphetSpeaksOnlyWhenALevelWasTouchedAndSaysWhenTheTestIsTooSmall() {
        val p = council.read(inp(market = mkt(levelKey = 0, level = 100_080.0))).prophet(Prophet.NIVEL)
        assertTrue(p.available && !p.unstable, "a test column under the minimum n is not compared"); assertTrue("Nível 100.080" in p.text && "700 casos" in p.text && "55,0%" in p.text && "45,0%" in p.text && "não conferido fora da amostra" in p.text, p.text)
        assertTrue(!council.read(inp()).prophet(Prophet.NIVEL).available); assertEquals(OracleCouncil.SMALL, council.read(inp(market = mkt(levelKey = 2, level = 99_920.0))).prophet(Prophet.NIVEL).why)
    }

    @Test fun hourAndOutcomeProphetsReportTheOraculoOwnScoreboard() {
        val h = council.read(inp()).prophet(Prophet.HORA)
        assertTrue(h.available && !h.unstable); assertEquals(0.10, h.value, 0.0); assertTrue("às $hour h UTC (2.000 operações" in h.text && "bruto +0,10 e líquido −6,30" in h.text && "US$ 45" in h.text && "−0,20" in h.text, h.text)
        val d = council.read(inp()).prophet(Prophet.DESFECHO)
        assertTrue(d.available && !d.unstable); assertEquals(-0.50, d.value, 0.0); assertEquals(0.20, d.valueTest, 0.0)
        assertTrue("Em 1.200 entradas do Oráculo como esta (tendência moderada, volatilidade alta, consenso ponderado" in d.text && "45% terminaram no alvo, 37% no stop, 15% por virada e 3% por tempo" in d.text && "bruto −0,50 e líquido −6,90" in d.text, d.text)
        assertEquals(1.0, d.fields.getValue("target") + d.fields.getValue("stop") + d.fields.getValue("flip") + d.fields.getValue("time"), 1e-9)
        assertTrue(!council.read(inp(side = 0, kind = "")).prophet(Prophet.DESFECHO).available)
    }

    @Test fun withoutATableEveryProphetSaysNotMeasuredAndTheInterpretersStillSpeak() {
        val v = gold.read(inp(price = 4000.0, atr = 2.0, cost = 0.2, target = 4002.4, stop = 3998.0, signal = 4000.0, market = mkt(lo = 3996.0, hi = 4004.0)))
        assertEquals(5, v.prophets.size); assertTrue(v.prophets.all { !it.available && it.why == OracleCouncil.NOT_MEASURED && "não medido para XAUUSD" in it.text && it.n == 0 && it.value.isNaN() })
        assertEquals(7, v.interpreters.size); assertTrue(v.interpreters.all { it.text.isNotEmpty() }); assertTrue("Profetas: não medido para XAUUSD" in v.summary)
        assertNull(CouncilTables.of("XAUUSD"), "gold has no generated table")
    }

    @Test fun theViewCountsStancesAndTheSummaryIsAssembledFromThem() {
        val v = council.read(inp(price = 100_090.0, signal = 100_090.0, target = 100_150.0, stop = 100_040.0))
        assertEquals(listOf(*Interpreter.entries.toTypedArray()), v.interpreters.map { it.who }); assertEquals(listOf(*Prophet.entries.toTypedArray()), v.prophets.map { it.who })
        assertEquals(7, v.favor + v.contra + v.neutral); assertEquals(v.interpreters.count { it.stance == CouncilStance.CONTRA }, v.contra); assertEquals(v.interpreters.count { it.stance == CouncilStance.FAVOR }, v.favor)
        assertTrue(v.summary.startsWith("Conselho sobre a COMPRA: ${v.favor} a favor, ${v.contra} contra") && "Contra: Estrutura" in v.summary && "Profetas com tabela agora: 3 de 5" in v.summary, v.summary)
        assertEquals("", v.veto, "no veto is configured"); assertTrue(council.read(inp(side = 0, kind = "")).summary.startsWith("Conselho sem lado"))
        assertTrue(council.read(inp(op = op(), opBars = 1)).summary.startsWith("Conselho sobre a COMPRA aberta"))
    }

    @Test fun theSameInputAlwaysGivesTheSameView() {
        val xs = listOf(inp(), inp(side = -1, price = 99_905.0), inp(op = op(), opBars = 3, entryFamilies = fams.keys.toList()), inp(side = 0, kind = "", c = null, market = null), inp(market = mkt(body = 1.2, levelKey = 0, level = 100_080.0)))
        val other = OracleCouncil(Instrument.BTCUSDT, tables, CouncilVeto.OFF)
        for (x in xs) { val a = council.read(x); assertEquals(a, council.read(x)); assertEquals(a, other.read(x)); assertEquals(a.summary, other.read(x).summary) }
    }

    @Test fun vetoesAreConfigurationAndOffRestoresThePreviousBehaviour() {
        assertEquals(CouncilVeto(OracleCouncilStats.vetoContraK, OracleCouncilStats.vetoDesfecho, OracleCouncilStats.vetoCost), CouncilVeto()); assertTrue(!CouncilVeto.OFF.active)
        assertEquals(OracleCouncilStats.councilVetoes, CouncilVeto().active, "the generated flag and the generated defaults say the same thing")
        if (OracleCouncilStats.adopted.isEmpty()) assertEquals(CouncilVeto.OFF, CouncilVeto(), "nothing passed the adoption rule: the council is information only")
        val top = inp(price = 100_090.0, signal = 100_090.0, target = 100_150.0, stop = 100_040.0)
        fun veto(v: CouncilVeto, x: CouncilInput = top) = OracleCouncil(Instrument.BTCUSDT, tables, v).read(x).veto
        assertTrue("1 intérpretes contra (Estrutura)" in veto(CouncilVeto(1, false, false)), veto(CouncilVeto(1, false, false))); assertEquals("", veto(CouncilVeto(2, false, false)))
        assertTrue("resultado bruto negativo no período de seleção (1200 casos)" in veto(CouncilVeto(0, true, false))); assertEquals("", veto(CouncilVeto(0, true, false), inp(side = 1, kind = "MOTOR")), "no table cell, no veto")
        assertEquals("", veto(CouncilVeto(0, false, true)), "structure is not a cost reason"); assertTrue("Custo" in veto(CouncilVeto(0, false, true), inp(target = 100_020.0)))
        assertEquals("", veto(CouncilVeto(1, true, true), inp(op = op(), opBars = 1, target = 100_020.0)), "an open operation is never vetoed")
    }

    // ---- the desk ----
    private fun tick(k: Int, price: Double, score: Double, hi: Double = price, lo: Double = price, m: CouncilMarket? = mkt(lo = price - 100, hi = price + 100)) =
        OracleTick(t0 + k * 60_000L, t0 / 60_000 + k, price, hi, lo, true, 50.0, cons(score), 0, market = m)
    private fun desk(cn: OracleCouncil?) = OracleDesk(Instrument.BTCUSDT, OracleLevel.AGRESSIVO, { 0L }, signal = OracleSignal.LEGACY, council = cn) { cfg }
    /** Entry, target, entry, flip into the other side, stop, a blocked re-entry, a time exit: every kind of message the desk writes. */
    private val script = listOf(Triple(100_000.0, 0.4, 0.0), Triple(100_070.0, 0.4, 70.0), Triple(100_070.0, 0.1, 0.0), Triple(100_075.0, 0.4, 0.0), Triple(100_060.0, -0.4, 0.0), Triple(100_140.0, -0.4, 80.0), Triple(100_140.0, -0.4, 0.0)) +
        List(14) { Triple(100_140.0 + it, if (it == 1) 0.1 else 0.4, 0.0) }

    @Test fun attachingTheCouncilWithoutAVetoChangesNothingTheDeskSaysOrDoes() {
        val plain = desk(null); val off = desk(council); val dflt = desk(OracleCouncil(Instrument.BTCUSDT, tables))
        var entries = 0
        for ((k, s) in script.withIndex()) { val (px, score, up) = s
            val a = plain.step(tick(k + 1, px, score, hi = px + up, m = null)) { d, _ -> proj(d, px) }; val b = off.step(tick(k + 1, px, score, hi = px + up)) { d, _ -> proj(d, px) }
            assertEquals(a, b, "messages at step $k"); assertEquals(plain.op, off.op); assertEquals(plain.drainTrades(), off.drainTrades())
            if (a.any { it.command == OracleCommand.COMPRA || it.command == OracleCommand.VENDA }) { entries++; assertNotNull(off.entryCouncil, "the decision's reading is kept for the app"); assertNull(plain.entryCouncil) }
            if (!OracleCouncilStats.councilVetoes) assertEquals(a, dflt.step(tick(k + 1, px, score, hi = px + up)) { d, _ -> proj(d, px) }, "the generated default is information only") }
        assertTrue(entries >= 3, "the script must exercise entries, exits and a flip: $entries")
    }

    @Test fun anAdoptedVetoBlocksTheEntryWithItsReasonAndOnlyThen() {
        val top = mkt(lo = 99_800.0, hi = 100_010.0); val on = desk(OracleCouncil(Instrument.BTCUSDT, tables, CouncilVeto(1, false, false))); val off = desk(council)
        val m = on.step(tick(1, 100_000.0, 0.4, m = top)) { d, _ -> proj(d, 100_000.0) }.single()
        assertNull(on.op); assertEquals(OracleCommand.ATENCAO, m.command); assertTrue("bloqueada: conselho: 1 intérpretes contra (Estrutura)" in m.text, m.text)
        off.step(tick(1, 100_000.0, 0.4, m = top)) { d, _ -> proj(d, 100_000.0) }; val o = assertNotNull(off.op); assertEquals(1, off.entryCouncil!!.contra); assertEquals(fams.keys.toList(), off.entryFamilies)
        assertEquals(1, off.readDir); assertEquals("CONSENSO", off.readKind); assertEquals(100_000.0, off.formPrice, 0.0); assertEquals(100_060.0, o.target, 1e-9)
        assertNotNull(desk(OracleCouncil(Instrument.BTCUSDT, tables, CouncilVeto(1, false, false))).also { it.step(tick(1, 100_000.0, 0.4)) { d, _ -> proj(d, 100_000.0) } }.op, "nobody against: no veto")
    }

    @Test fun theLiveViewCarriesTheCouncilAndIsOtherwiseIdentical() {
        val cs = Fixtures.withFlow(Fixtures.wave(420)); val sd = ScalpDesk(Instrument.BTCUSDT, cfg, ScalpProfiles.config(ScalpProfile.AGRESSIVO, ScalpProfiles.defaults(ScalpProfile.AGRESSIVO)))
        val plain = OracleDesk(Instrument.BTCUSDT, OracleLevel.ULTRA) { cfg }; val with = OracleDesk(Instrument.BTCUSDT, OracleLevel.ULTRA, council = OracleCouncil(Instrument.BTCUSDT, tables, CouncilVeto.OFF)) { cfg }
        val g = OracleDesk(Instrument.XAUUSD, OracleLevel.ULTRA, council = OracleCouncil(Instrument.XAUUSD)) { cfg }
        var said = 0; var ops = 0
        for (k in 330..420) { val u = sd.update(cs.take(k), true); val t = u.signal.time; val i = OracleInput(true, t + 60_000, high = cs[k - 1].high, low = cs[k - 1].low)
            val (a, am) = plain.update(u.signal, u.panel, u.features, i); val (b, bm) = with.update(u.signal, u.panel, u.features, i)
            assertEquals(am, bm, "messages at candle $k"); assertEquals(a.copy(intel = null), b.copy(council = null, intel = null), "the rest of the view at candle $k"); assertNull(a.council); said += am.size; if (b.op != null) ops++
            if (u.panel != null) { val c = assertNotNull(b.council); assertEquals(7, c.interpreters.size); assertEquals(5, c.prophets.size); assertEquals(b.op?.dir ?: c.side, c.side)
                if (b.op != null) assertTrue(c.interpreter(Interpreter.SAIDA).fields.containsKey("stillSupport") && c.interpreter(Interpreter.EXECUCAO).fields.getValue("signalPrice") == b.op!!.entry)
                val gv = g.update(u.signal.copy(symbol = "XAUUSD"), u.panel, u.features, i).first.council!!; assertTrue(gv.prophets.all { it.why == OracleCouncil.NOT_MEASURED }) } }
        assertTrue(said > 0 && ops > 0, "the fixture must make the Oráculo speak and operate: $said messages, $ops candles in an operation")
        assertNull(with.update(sd.update(cs, true).signal, null, null, OracleInput(false, 0)).first.council, "no data, no council reading")
    }

    @Test fun marketFactsUseOnlyThePastAndTheLastClosedCandle() {
        val cs = Fixtures.wave(300); val f = Features(Series(cs), Indicators.all()); var touched = 0
        for (i in 60 until 300) { val m = assertNotNull(OracleCouncil.market(f, i, true, cfg))
            assertEquals((i - OracleCouncil.RANGE + 1..i).maxOf { cs[it].high }, m.rangeHigh, 0.0); assertEquals((i - OracleCouncil.RANGE + 1..i).minOf { cs[it].low }, m.rangeLow, 0.0)
            assertEquals((cs[i].close - cs[i].open) / f.atr[i], m.bodyAtr, 1e-12)
            if (m.levelKey >= 0) { touched++; if (m.levelKey < 2) assertTrue(cs[i].high > m.levelPrice && cs[i - 1].high <= m.levelPrice && m.levelPrice == f.swingHigh[i - 1] && (cs[i].close > m.levelPrice) == (m.levelKey == 0))
                else assertTrue(cs[i].low < m.levelPrice && cs[i - 1].low >= m.levelPrice && m.levelPrice == f.swingLow[i - 1] && (cs[i].close < m.levelPrice) == (m.levelKey == 2)) }
            val forming = assertNotNull(OracleCouncil.market(f, i, false, cfg)); val before = assertNotNull(OracleCouncil.market(f, i - 1, true, cfg))
            assertEquals(before.bodyAtr, forming.bodyAtr, 0.0); assertEquals(before.levelKey, forming.levelKey); assertEquals(m.rangeHigh, forming.rangeHigh, 0.0) }
        assertTrue(touched > 5, "the fixture must touch pivots: $touched")
        val i = 200; val cut = Features(Series(cs.take(i + 1)), Indicators.all()); val a = OracleCouncil.market(f, i, true, cfg)!!; val b = OracleCouncil.market(cut, i, true, cfg)!!
        assertEquals(listOf(a.swingHigh, a.swingLow, a.rangeHigh, a.rangeLow, a.atrPct, a.bodyAtr, a.levelPrice), listOf(b.swingHigh, b.swingLow, b.rangeHigh, b.rangeLow, b.atrPct, b.bodyAtr, b.levelPrice), "no candle after i is read")
        assertEquals(listOf(a.structure, a.trend, a.levelKey), listOf(b.structure, b.trend, b.levelKey)); assertNull(OracleCouncil.market(f, 10, true, cfg))
    }

    @Test fun theGeneratedTablesAreWellFormedWhereTheyExist() {
        val t = CouncilTables.of("BTCUSDT") ?: return
        assertTrue(t.selection.isNotEmpty() && t.test.isNotEmpty() && t.cost > 0)
        for ((name, m, size) in listOf(Triple("alcance", t.alcance, 16), Triple("continuacao", t.continuacao, 9), Triple("nivel", t.nivel, 7), Triple("hora", t.hora, 10), Triple("desfecho", t.desfecho, 16)))
            for ((k, r) in m) { assertEquals(size, r.size, "$name[$k]"); assertTrue(r[0] >= 0 && r[1] >= 0, "$name[$k] counts") }
        for (m in listOf(t.alcance, t.continuacao, t.nivel)) for (r in m.values) if (r[0] > 0) assertTrue(r[2] in 0.0..1.0, "a share")
        for (r in t.desfecho.values) if (r[0] > 0) { assertEquals(1.0, r[6] + r[7] + r[8] + r[9], 2e-3, "the four endings add up"); assertEquals(r[2] - t.cost, r[10], 2e-3, "net = gross - cost") }
        val v = OracleCouncil(Instrument.BTCUSDT).read(inp()); assertTrue(v.prophets.none { it.why == OracleCouncil.NOT_MEASURED }); assertTrue(v.prophets.filter { it.available }.all { it.n >= OracleCouncil.MIN_N && it.period == t.selection })
    }
}
