package btc.engine

import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What a specialist can say. INDISPONIVEL = it had no real data or did not answer in time; it is never guessed. */
enum class Stance(val label: String) { COMPRA("COMPRA"), VENDA("VENDA"), NEUTRO("NEUTRO"), SAIR("SAIR"), INDISPONIVEL("INDISPONÍVEL") }

/** Independent evidence families: agreement across families counts more than agreement inside one. */
enum class Evidence { PRECO, VOLUME, FLUXO, LIVRO, DERIVATIVOS, ESTRUTURA, RISCO }

/** Structured assessment of one specialist for one bar. */
data class Report(
    val agent: Int, val stance: Stance,
    /** Strength of the agent's own evidence, 0..1. It is not a probability of profit. */
    val strength: Double,
    val reasons: List<String>,
    /** Names of the indicators / measurements actually used (only those that had real data). */
    val data: List<String>,
    /** Time of the bar analysed (ms) and how long the analysis took. */
    val at: Long, val micros: Long = 0,
    /** Risk Manager only: this entry must not happen. */
    val veto: Boolean = false,
    /** Exit Specialist only: first exit level. */
    val attention: Boolean = false,
) {
    val dir get() = when (stance) { Stance.COMPRA -> 1; Stance.VENDA -> -1; else -> 0 }
}

/** Everything a specialist may look at for bar [i]. Built once per bar and shared read-only. */
class AgentContext(
    val f: Features, val i: Int, val time: Long, val view: ConsensusView, val regime: Regime, val sideways: Int,
    val instrument: Instrument, val config: EngineConfig, val position: PositionInfo?, val bar: Long,
    /** Spread right now in price units (NaN when the broker / book did not show it). */
    val spread: Double = Double.NaN,
    /** Data older than the stale limit. */
    val stale: Boolean = false,
    /** Reasons from the capital-protection engine that forbid a new entry right now (empty = allowed). */
    val protectionBlocks: List<String> = emptyList(),
    /** Direction confirmed by the validated 86-indicator consensus on this candle (0 = none). See [EngineSignal]. */
    val engineSignal: Int = 0,
) {
    val px get() = f.close[i]
    val atr get() = f.atr[i]
    /** Mean vote (-1..1) of the named indicators that have real data, with the names used; null if none has data. */
    fun mean(names: List<String>): Pair<Double, List<String>>? {
        var s = 0.0; val used = ArrayList<String>()
        for (n in names) { val k = f.idx(n); if (k >= 0 && f.avail[k][i]) { s += f.votes[k][i]; used += n } }
        return if (used.isEmpty()) null else s / used.size to used
    }
    fun vote(name: String) = f.voteOf(f.idx(name), i)
    fun has(name: String) = f.idx(name).let { it >= 0 && f.avail[it][i] }
}

/** One of the 15 specialists. Pure function of the context: no hidden state, so it can run in parallel and be backtested. */
abstract class Agent(val id: Int, val name: String, val specialty: String, val evidence: Evidence, val weight: Double) {
    abstract fun analyse(c: AgentContext): Report
    protected fun out(c: AgentContext, stance: Stance, strength: Double, reasons: List<String>, data: List<String>, veto: Boolean = false, attention: Boolean = false) =
        Report(id, stance, clamp(strength, 0.0, 1.0), reasons, data, c.time, 0, veto, attention)
    protected fun unavailable(c: AgentContext, why: String) = Report(id, Stance.INDISPONIVEL, 0.0, listOf(why), emptyList(), c.time)
    /** Stance from a signed score: beyond ±[th] it takes a side. */
    protected fun side(score: Double, th: Double) = if (score >= th) Stance.COMPRA else if (score <= -th) Stance.VENDA else Stance.NEUTRO
}

/** The 15 specialists. Each reads a different slice of real data and has its own rules. */
object Agents {
    const val RISK = 13; const val EXIT = 14; const val MASTER = 15

    private class Trend : Agent(1, "Master Trend Scalper", "Direção de curtíssimo prazo", Evidence.PRECO, 1.2) {
        private val set = listOf("SMMA(3)", "EMA 3/8", "WMA 5/10", "HMA(9)", "KAMA(5)", "Supertrend", "Parabolic SAR", "DMI +DI/-DI", "Inclinação MM 3/5", "Eficiência Fractal(5)", "VHF(10)")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem dados de preço")
            val why = ArrayList<String>(); var s = m
            val d = if (m > 0) 1 else -1
            why += "médias curtas ${if (m > 0) "para cima" else "para baixo"} (${pct(abs(m))})"
            val aligned = c.f.slope[c.i] * d > 0 && (c.px - c.f.ema50[c.i]) * d > 0
            if (aligned) why += "alinhado com a estrutura (EMA50)" else { s *= 0.6; why += "contra a EMA50" }
            if (c.f.runLen[c.i] * d >= 5) { s *= 0.5; why += "sequência longa: possível exaustão" }
            return out(c, side(s, 0.45), abs(s), why, used + "EMA50")
        }
    }

    private class Momentum : Agent(2, "Momentum Specialist", "Aceleração e desaceleração", Evidence.PRECO, 1.0) {
        private val set = listOf("RSI(7)", "MACD", "Estocastico", "StochRSI", "CMO(5)", "Momentum(4)", "ROC(3)", "TSI(5,8)", "PPO(3,8,3)", "Fisher(5)", "SMI(5,3,3)")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem dados de preço")
            val why = arrayListOf("osciladores ${pct(abs(m))} ${if (m > 0) "compradores" else "vendedores"}"); var s = m
            val d = if (m > 0) 1 else -1
            if (c.f.rsiDiv[c.i] == -d || c.f.macdDiv[c.i] == -d) { s *= 0.4; why += "divergência contra" }
            if (c.i > 0 && abs(c.f.macdHist[c.i]) < abs(c.f.macdHist[c.i - 1]) && c.f.macdHist[c.i] * d > 0) { s *= 0.8; why += "perda de força" }
            return out(c, side(s, 0.45), abs(s), why, used + "divergências RSI/MACD")
        }
    }

    private class OrderFlow : Agent(3, "Order Flow Specialist", "Fluxo de ordens agressoras", Evidence.FLUXO, 1.2) {
        private val set = listOf("Delta de Volume", "Inclinação CVD(5)", "Taker Buy Ratio", "Pressão Taker Venda", "Lambda de Kyle(10)", "Intensidade de Negócios", "Desvio Tam. Médio")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem dados de negócios (taker) para este instrumento")
            val why = arrayListOf(if (m > 0) "agressão compradora ${pct(m)}" else if (m < 0) "agressão vendedora ${pct(-m)}" else "fluxo equilibrado")
            val prev = if (c.i > 0) listOf("Delta de Volume", "Taker Buy Ratio").sumOf { c.f.voteOf(c.f.idx(it), c.i - 1) } else 0
            if (prev * m < 0) why += "mudança de fluxo nesta vela"
            return out(c, side(m, 0.4), abs(m), why, used)
        }
    }

    private class Liquidity : Agent(4, "Liquidity Hunter", "Varreduras e rejeições", Evidence.ESTRUTURA, 1.0) {
        override fun analyse(c: AgentContext): Report {
            val f = c.f; val i = c.i; val why = ArrayList<String>(); var s = 0.0
            val sf = c.vote("Swing Failure"); if (sf != 0) { s += 0.5 * sf; why += "varredura de ${if (sf > 0) "fundo" else "topo"} com retorno" }
            val fb = c.vote("Rompimento Falho"); if (fb != 0) { s += 0.4 * fb; why += "rompimento falho" }
            if (f.rejection[i] != 0) { s += 0.3 * f.rejection[i]; why += "rejeição de preço" }
            val pv = c.vote("Proximidade de Pivô"); if (pv != 0) { s += 0.2 * pv; why += if (pv > 0) "sobre suporte" else "sob resistência" }
            val q = c.vote("Qualidade de Rompimento"); if (q != 0) { s += 0.4 * q; why += "rompimento com corpo e volume" }
            if (why.isEmpty()) why += "nenhuma região de liquidez tocada"
            return out(c, side(s, 0.4), abs(s), why, listOf("Swing Failure", "Rompimento Falho", "Proximidade de Pivô", "Qualidade de Rompimento", "pavios"))
        }
    }

    private class PriceAction : Agent(5, "Price Action Expert", "Leitura de candles", Evidence.PRECO, 1.0) {
        override fun analyse(c: AgentContext): Report {
            val s0 = c.f.s; val i = c.i; val why = ArrayList<String>(); var s = 0.0
            if (i < 2) return unavailable(c, "poucas velas")
            val body = s0.c[i] - s0.o[i]; val pb = s0.c[i - 1] - s0.o[i - 1]; val range = s0.h[i] - s0.l[i]
            if (body * pb < 0 && abs(body) > abs(pb) && max(s0.o[i], s0.c[i]) >= max(s0.o[i - 1], s0.c[i - 1]) && min(s0.o[i], s0.c[i]) <= min(s0.o[i - 1], s0.c[i - 1])) {
                s += 0.5 * sign(body); why += "engolfo de ${if (body > 0) "alta" else "baixa"}"
            }
            if (range > 0) {
                val up = s0.h[i] - max(s0.o[i], s0.c[i]); val lo = min(s0.o[i], s0.c[i]) - s0.l[i]
                if (lo / range >= 0.6 && abs(body) / range <= 0.3) { s += 0.4; why += "pin bar de alta" }
                if (up / range >= 0.6 && abs(body) / range <= 0.3) { s -= 0.4; why += "pin bar de baixa" }
            }
            val dsp = c.vote("Candle de Deslocamento"); if (dsp != 0) { s += 0.4 * dsp; why += "candle de deslocamento" }
            if (c.f.structure[i] != 0) { s += 0.3 * c.f.structure[i]; why += if (c.f.structure[i] > 0) "topos e fundos ascendentes" else "topos e fundos descendentes" }
            if (c.f.fakeout[i] != 0) { s += 0.3 * c.f.fakeout[i]; why += "rompimento falso" }
            val m = c.mean(listOf("Corpo/Range", "Desequilíbrio de Pavios", "CLV(3)", "Pressão Consecutiva", "Heikin-Ashi"))
            if (m != null) { s += 0.4 * m.first }
            if (why.isEmpty()) why += "sem padrão de candle relevante"
            return out(c, side(s, 0.45), abs(s), why, listOf("OHLC das 2 últimas velas", "estrutura de topos e fundos") + (m?.second ?: emptyList()))
        }
        private fun sign(x: Double) = if (x > 0) 1 else if (x < 0) -1 else 0
    }

    private class Reversal : Agent(6, "Reversal Hunter", "Exaustão e reversões", Evidence.PRECO, 0.8) {
        override fun analyse(c: AgentContext): Report {
            val i = c.i; if (i < 5) return unavailable(c, "poucas velas")
            val move = c.f.move5[i]; val d = if (move > 0) 1 else if (move < 0) -1 else 0
            if (d == 0) return out(c, Stance.NEUTRO, 0.0, listOf("sem movimento para reverter"), listOf("variação de 5 velas"))
            val (rev, why0) = ReversalIntelligence.score(c.f, i, d)
            val why = ArrayList(why0); var s = rev / 100.0
            val mr = c.mean(listOf("Z-Score vs EMA3", "Desvio da Mediana(5)", "VWAP Z-Score"))
            if (mr != null && mr.first * d < 0) { s += 0.3 * abs(mr.first); why += "preço esticado contra a média" }
            if (abs(c.f.runLen[i]) >= 5) { s += 0.15; why += "exaustão (${abs(c.f.runLen[i])} velas seguidas)" }
            if (why.isEmpty()) why += "sem sinal de reversão"
            // votes AGAINST the recent move only with strong evidence; otherwise stays out
            return out(c, if (s >= 0.5) (if (d > 0) Stance.VENDA else Stance.COMPRA) else Stance.NEUTRO, s, why, listOf("divergências", "estrutura", "rejeição") + (mr?.second ?: emptyList()))
        }
    }

    private class Volatility : Agent(7, "Volatility Expert", "Expansão, compressão e perigo", Evidence.PRECO, 0.8) {
        private val set = listOf("ATR(5)", "NATR(5)", "Vol. Histórica(10)", "Parkinson(10)", "Garman-Klass(10)")
        override fun analyse(c: AgentContext): Report {
            val vol = c.f.atrPct[c.i]; if (vol.isNaN()) return unavailable(c, "histórico de volatilidade insuficiente")
            val why = ArrayList<String>()
            if (vol >= c.config.volHighPct && c.f.crosses[c.i] >= c.config.unstableCrosses)
                return out(c, Stance.NEUTRO, 0.0, listOf("condição perigosa: volatilidade extrema e sem direção"), listOf("ATR em percentil", "cruzamentos EMA 3/8"))
            val bbw = c.f.bbwPct[c.i]
            if (!bbw.isNaN() && bbw < 0.15) return out(c, Stance.NEUTRO, 0.0, listOf("compressão: aguardando expansão"), listOf("largura de Bollinger em percentil"))
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem dados")
            why += if (m != 0.0) "expansão de volatilidade ${if (m > 0) "para cima" else "para baixo"}" else "volatilidade normal, sem expansão"
            if (vol >= c.config.volHighPct) why += "volatilidade alta"
            return out(c, side(m, 0.4), abs(m), why, used + "ATR em percentil")
        }
    }

    private class Volume : Agent(8, "Volume Intelligence", "Confirmação por volume", Evidence.VOLUME, 1.0) {
        private val set = listOf("Volume Relativo(5)", "Volume ROC(3)", "Volume Z-Score(10)", "OBV", "VWAP(30)", "Chaikin MF", "MFI(7)")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem volume real para este instrumento")
            val why = ArrayList<String>(); var s = m
            val rv = c.f.relVol[c.i]
            if (!rv.isNaN()) { if (rv >= 1.5) why += "volume ${"%.1f".format(rv)}× a média" else if (rv < 0.7) { s *= 0.5; why += "volume fraco" } }
            val d = c.f.move5[c.i]
            if (c.f.volTrend[c.i] < 0.7 && abs(d) > 1.0) { s *= 0.6; why += "divergência: preço anda, volume cai" }
            why += "volume ${if (m > 0) "comprador" else if (m < 0) "vendedor" else "neutro"} (${pct(abs(m))})"
            return out(c, side(s, 0.4), abs(s), why, used)
        }
    }

    private class Breakout : Agent(9, "Breakout Specialist", "Rompimentos válidos", Evidence.ESTRUTURA, 1.0) {
        override fun analyse(c: AgentContext): Report {
            val f = c.f; val i = c.i; if (i < 12) return unavailable(c, "poucas velas")
            val hh = (i - 10 until i).maxOf { f.s.h[it] }; val ll = (i - 10 until i).minOf { f.s.l[it] }
            val d = if (f.close[i] > hh) 1 else if (f.close[i] < ll) -1 else 0
            val data = listOf("máxima/mínima de 10 velas", "Qualidade de Rompimento", "Expansão de Range(5)", "Candle de Deslocamento")
            if (d == 0) {
                // retest: broke out in the last 5 bars and is holding the level
                for (k in 1..5) { val j = i - k; if (j < 11) break
                    val h2 = (j - 10 until j).maxOf { f.s.h[it] }; val l2 = (j - 10 until j).minOf { f.s.l[it] }
                    if (f.close[j] > h2 && f.s.l[i] <= h2 * 1.0002 && f.close[i] > h2) return out(c, Stance.COMPRA, 0.5, listOf("reteste do rompimento segurou"), data)
                    if (f.close[j] < l2 && f.s.h[i] >= l2 * 0.9998 && f.close[i] < l2) return out(c, Stance.VENDA, 0.5, listOf("reteste do rompimento segurou"), data)
                }
                return out(c, Stance.NEUTRO, 0.0, listOf("preço dentro da faixa de 10 velas"), data)
            }
            val why = arrayListOf("fechou ${if (d > 0) "acima da máxima" else "abaixo da mínima"} de 10 velas"); var s = 0.4
            if (c.vote("Qualidade de Rompimento") == d) { s += 0.3; why += "corpo forte e volume" }
            if (c.vote("Expansão de Range(5)") == d) { s += 0.15; why += "range em expansão" }
            if (c.vote("Candle de Deslocamento") == d) { s += 0.15; why += "velocidade" }
            var fake = false; for (k in max(0, i - 5)..i) if (f.fakeout[k] == -d) fake = true
            if (fake || c.sideways >= c.config.sidewaysScoreOn) { s *= 0.4; why += if (fake) "falsa quebra recente" else "mercado lateral" }
            return out(c, if (s >= 0.5) (if (d > 0) Stance.COMPRA else Stance.VENDA) else Stance.NEUTRO, s, why, data)
        }
    }

    private class Microstructure : Agent(10, "Market Maker Behavior Analyst", "Microestrutura observável do livro", Evidence.LIVRO, 1.0) {
        private val set = listOf("Desequilíbrio L1", "Desequilíbrio 5 níveis", "Microprice", "OFI")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem livro de ofertas para este instrumento")
            val why = arrayListOf(if (m > 0) "livro pesado na compra" else if (m < 0) "livro pesado na venda" else "livro equilibrado"); var s = m
            val z = c.f.spreadZ[c.i]; if (!z.isNaN() && z > 2.0) { s *= 0.3; why += "spread anormalmente largo" }
            // absorption: aggressive flow one way while the price does not follow
            val delta = c.f.s.delta[c.i]; val v = c.f.s.v[c.i]; val body = c.f.s.c[c.i] - c.f.s.o[c.i]
            if (!delta.isNaN() && v > 0 && abs(delta) / v > 0.3 && delta * body <= 0) why += "possível absorção: agressão ${if (delta > 0) "compradora" else "vendedora"} sem avanço do preço"
            return out(c, side(s, 0.4), abs(s), why, used + "spread")
        }
    }

    private class BtcSpecialist : Agent(11, "BTC Specialist", "Bitcoin: derivativos e liquidações", Evidence.DERIVATIVOS, 1.0) {
        private val set = listOf("OI ROC(1m)", "Divergência OI/Preço(5)", "Basis Perp-Spot Z(10)", "Fluxo de Liquidações", "Prêmio Mark/Index Z(10)")
        override fun analyse(c: AgentContext): Report {
            if (c.instrument.market != Market.CRIPTO) return unavailable(c, "não se aplica a ${c.instrument.symbol}")
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem dados de futuros (open interest, liquidações, basis)")
            val why = ArrayList<String>()
            if (c.vote("Fluxo de Liquidações") != 0) why += "liquidações de ${if (c.vote("Fluxo de Liquidações") > 0) "vendidos" else "comprados"}"
            if (c.vote("OI ROC(1m)") != 0) why += "posições novas a favor do movimento"
            if (c.vote("Divergência OI/Preço(5)") != 0) why += "movimento por fechamento de posições"
            if (c.vote("Basis Perp-Spot Z(10)") != 0) why += "perpétuo ${if (c.vote("Basis Perp-Spot Z(10)") > 0) "acima" else "abaixo"} do spot"
            if (why.isEmpty()) why += "derivativos sem sinal"
            return out(c, side(m, 0.35), abs(m), why, used)
        }
    }

    private class GoldSpecialist : Agent(12, "Gold Specialist", "XAUUSD: spread, horário e volatilidade", Evidence.PRECO, 1.0) {
        override fun analyse(c: AgentContext): Report {
            if (c.instrument.market != Market.METAL) return unavailable(c, "não se aplica a ${c.instrument.symbol}")
            if (c.spread.isNaN()) return unavailable(c, "a corretora não mostrou bid/ask")
            val hour = ((c.time / 3_600_000) % 24).toInt(); val why = ArrayList<String>()
            if (hour in c.instrument.blockedHoursUtc) return out(c, Stance.NEUTRO, 0.0, listOf("horário de rolagem/baixa liquidez do ouro"), listOf("hora UTC"))
            if (c.spread > c.instrument.maxSpread) return out(c, Stance.NEUTRO, 0.0, listOf("spread do ouro alto (${"%.2f".format(c.spread)})"), listOf("bid/ask da corretora"))
            val active = c.instrument.activeHoursUtc?.contains(hour) ?: true
            val (m, used) = c.mean(listOf("EMA 3/8", "Inclinação MM 3/5", "Momentum(4)", "Eficiência Fractal(5)", "CLV(3)")) ?: return unavailable(c, "sem velas")
            var s = m; why += "movimento do ouro ${if (m > 0) "comprador" else if (m < 0) "vendedor" else "neutro"}"
            // spread must be small relative to the minute's range, otherwise the cost eats the scalp
            if (c.atr > 0 && c.spread > 0.5 * c.atr) { s *= 0.3; why += "spread grande para a volatilidade atual" }
            if (!active) { s *= 0.6; why += "fora do horário de maior atividade (Londres/Nova York)" } else why += "horário ativo"
            return out(c, side(s, 0.45), abs(s), why, used + listOf("bid/ask da corretora", "hora UTC", "ATR"))
        }
    }

    private class RiskManager : Agent(RISK, "Risk Manager", "Proteção de capital (veto)", Evidence.RISCO, 0.0) {
        override fun analyse(c: AgentContext): Report {
            val why = ArrayList<String>(); val data = arrayListOf("ATR", "stop técnico", "regime", "limites de capital")
            if (c.stale) why += "dados atrasados"
            why += c.protectionBlocks
            if (c.atr.isNaN() || c.atr <= 0) why += "sem ATR para calcular o stop"
            val cost = if (c.spread.isNaN()) c.instrument.defaultCost else c.spread
            if (!c.spread.isNaN()) { data += "spread"; if (c.spread > c.instrument.maxSpread) why += "spread acima do limite" }
            if (c.atr > 0 && cost > 0.6 * c.config.stopAtr * c.atr) why += "custo grande demais para o stop técnico"
            if (c.regime == Regime.INSTAVEL) why += "mercado instável"
            val hour = ((c.time / 3_600_000) % 24).toInt(); if (hour in c.instrument.blockedHoursUtc) why += "horário bloqueado para ${c.instrument.symbol}"
            val pos = c.position
            if (pos != null) {
                val deter = pos.mae() > c.config.stopAtr * c.atr
                return out(c, Stance.NEUTRO, 0.0, if (deter) listOf("posição além do stop técnico") else listOf("posição dentro do risco"), data, veto = why.isNotEmpty(), attention = deter)
            }
            return if (why.isEmpty()) out(c, Stance.NEUTRO, 1.0, listOf("APROVADO: risco dentro dos limites"), data)
            else out(c, Stance.NEUTRO, 0.0, why, data, veto = true)
        }
    }

    private class ExitSpecialist : Agent(EXIT, "Exit Specialist", "Somente saída", Evidence.RISCO, 0.0) {
        override fun analyse(c: AgentContext): Report {
            val pos = c.position ?: return out(c, Stance.NEUTRO, 0.0, listOf("sem posição aberta"), emptyList())
            val th = min(0.99, c.config.threshold)
            val rev = ReversalIntelligence.score(c.f, c.i, pos.dir).first
            val (risk, why) = ExitIntelligence.risk(c.f, c.i, pos, c.view, th, c.regime, rev, c.bar, c.config)
            val data = listOf("risco de saída 0–100", "stop/trailing", "consenso contra", "fluxo e livro")
            return when {
                risk >= c.config.exitRiskOn -> out(c, Stance.SAIR, risk / 100.0, listOf("SAIA DA OPERAÇÃO (risco $risk)") + why, data)
                risk >= c.config.attentionRiskOn -> out(c, Stance.NEUTRO, risk / 100.0, listOf("ATENÇÃO (risco $risk)") + why, data, attention = true)
                else -> out(c, Stance.NEUTRO, risk / 100.0, listOf("posição saudável (risco $risk)"), data)
            }
        }
    }

    private fun pct(x: Double) = "${(x * 100).toInt()}%"

    /** Specialists 1..14 (the Master Strategist is the [Council] itself). */
    fun specialists(): List<Agent> = listOf(Trend(), Momentum(), OrderFlow(), Liquidity(), PriceAction(), Reversal(), Volatility(), Volume(),
        Breakout(), Microstructure(), BtcSpecialist(), GoldSpecialist(), RiskManager(), ExitSpecialist())
    const val MASTER_NAME = "Master Strategist"
    const val MASTER_SPECIALTY = "Decisão final do conselho"
}

/** Final action of the council for one bar. */
enum class Action(val label: String) { COMPRAR("COMPRA"), VENDER("VENDA"), SAIR("SAIR"), NAO_OPERAR("NÃO OPERAR"), MANTER("MANTER") }

/**
 * Tunables of the council. Defaults are the configuration chosen by the council backtest of
 * 2026-12-03 on training + validation data only (`btc-overlay/docs/council-backtest-report.md`):
 * out of sample it made 280 trades in 5 months (1.8 a day, about 13 hours each), 29.6% winners,
 * profit factor 1.14. With tight scalping stops every tested configuration lost money.
 */
data class CouncilConfig(
    /** Weighted share of the directional specialists (0..1) needed for an entry. */
    val threshold: Double = 0.60,
    /** Minimum number of specialists on the winning side. */
    val minAgents: Int = 4,
    /** Minimum number of independent evidence families on the winning side. */
    val minFamilies: Int = 2,
    /** Each specialist must answer within this time or is shown as unavailable. */
    val deadlineMs: Long = 200,
    /** Performance may move a specialist's weight only inside this band, and only after [minDecisions]. */
    val perfBand: Double = 0.2, val minDecisions: Int = 300,
    /** Technical stop distance in ATR(14) and target as a multiple of that distance. */
    val stopAtr: Double = 8.0, val targetR: Double = 3.0,
    /** true = the council may only enter in the direction the validated 86-indicator consensus confirms on the same candle. */
    val requireEngineSignal: Boolean = false,
)

/** The entry signal of the 3.0 engine (weighted consensus, agreement and entry grade), as one number. */
object EngineSignal {
    fun of(f: Features, i: Int, v: ConsensusView, sideways: Int, regime: Regime, c: EngineConfig): Int {
        val th = min(0.99, c.threshold + if (sideways >= c.sidewaysScoreOn) c.sidewaysThresholdBoost else 0.0)
        val cand = if (v.quality < c.minQuality) 0 else if (v.weightedBuy >= th && v.agreeBuy >= c.agreeMin) 1 else if (v.weightedSell >= th && v.agreeSell >= c.agreeMin) -1 else 0
        if (cand == 0) return 0
        val minGrade = if (regime == Regime.INSTAVEL && c.minGrade.ordinal > Grade.A.ordinal) Grade.A else c.minGrade
        return if (EntryConfirmation.evaluate(f, i, cand, v, sideways, regime, c).grade.ordinal <= minGrade.ordinal) cand else 0
    }
}

/** Result of one council meeting. */
class Decision(
    val action: Action, val dir: Int, val reports: List<Report>,
    val buy: Int, val sell: Int, val neutral: Int, val exit: Int, val unavailable: Int,
    /** Weighted share of the winning side among specialists that answered with direction capability. */
    val score: Double, val families: Int,
    val vetoed: Boolean, val vetoReasons: List<String>, val attention: Boolean,
    /** The Master Strategist's own structured report (agent 15). */
    val master: Report, val micros: Long,
)

/**
 * MULTI-AGENT CONSENSUS ENGINE. The Master Strategist (agent 15) collects the 14 reports, weighs
 * them by specialty, by independence of evidence and (inside a narrow band) by measured
 * out-of-sample performance, and decides. It can never override the Risk Manager's veto, and the
 * Exit Specialist can close a position but never invert it.
 */
class Council(val config: CouncilConfig = CouncilConfig(), val agents: List<Agent> = Agents.specialists(), private val pool: ExecutorService? = null,
              /** Performance multiplier source: (agent id, instrument) -> hit rate and number of scored decisions, out of sample. */
              private val performance: (Int, Instrument) -> Pair<Double, Int>? = { _, _ -> null }) {

    /** Runs every specialist (in parallel when a pool is given, each with the configured deadline) and decides. */
    fun meet(c: AgentContext): Decision {
        val t0 = System.nanoTime()
        val reports: List<Report> = if (pool == null) agents.map { timed(it, c) } else {
            val futures = agents.map { a -> pool.submit(Callable { timed(a, c) }) }
            val deadline = System.nanoTime() + config.deadlineMs * 1_000_000
            futures.mapIndexed { k, fu ->
                try { fu.get(max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS) }
                catch (e: Exception) { fu.cancel(true); Report(agents[k].id, Stance.INDISPONIVEL, 0.0, listOf("sem resposta no prazo de ${config.deadlineMs} ms"), emptyList(), c.time) }
            }
        }
        return decide(c, reports, (System.nanoTime() - t0) / 1000)
    }

    private fun timed(a: Agent, c: AgentContext): Report {
        val t = System.nanoTime()
        return try { a.analyse(c).copy(micros = (System.nanoTime() - t) / 1000) }
        catch (e: Exception) { Report(a.id, Stance.INDISPONIVEL, 0.0, listOf("erro na análise: ${e.javaClass.simpleName}"), emptyList(), c.time) }
    }

    /** Weight of a specialist: its specialty weight, nudged by measured performance inside a narrow band. */
    fun weightOf(a: Agent, inst: Instrument): Double {
        val p = performance(a.id, inst) ?: return a.weight
        if (p.second < config.minDecisions) return a.weight           // a few lucky calls never make an expert
        return a.weight * (1.0 + clamp((p.first - 0.5) * 4, -config.perfBand, config.perfBand))
    }

    /** Pure decision from a set of reports (also used directly by tests). */
    fun decide(c: AgentContext, reports: List<Report>, micros: Long = 0): Decision {
        val byId = agents.associateBy { it.id }
        var buy = 0; var sell = 0; var neutral = 0; var exit = 0; var un = 0
        var wb = 0.0; var ws = 0.0; var wt = 0.0
        val famBuy = HashSet<Evidence>(); val famSell = HashSet<Evidence>()
        for (r in reports) {
            val a = byId[r.agent] ?: continue
            when (r.stance) { Stance.COMPRA -> buy++; Stance.VENDA -> sell++; Stance.NEUTRO -> neutral++; Stance.SAIR -> exit++; Stance.INDISPONIVEL -> un++ }
            if (r.stance == Stance.INDISPONIVEL || a.weight == 0.0) continue
            val w = weightOf(a, c.instrument); wt += w
            if (r.dir > 0) { wb += w * (0.5 + 0.5 * r.strength); famBuy += a.evidence } else if (r.dir < 0) { ws += w * (0.5 + 0.5 * r.strength); famSell += a.evidence }
        }
        val shareB = if (wt == 0.0) 0.0 else wb / wt; val shareS = if (wt == 0.0) 0.0 else ws / wt
        val risk = reports.firstOrNull { it.agent == Agents.RISK }; val ex = reports.firstOrNull { it.agent == Agents.EXIT }
        val vetoed = risk == null || risk.stance == Stance.INDISPONIVEL || risk.veto           // no risk report = no trade
        val vetoWhy = if (risk == null || risk.stance == Stance.INDISPONIVEL) listOf("Risk Manager indisponível") else if (risk.veto) risk.reasons else emptyList()
        val attention = ex?.attention == true || (c.position != null && risk?.attention == true)
        val why = ArrayList<String>()
        val agreed = if (shareB >= config.threshold && buy >= config.minAgents && famBuy.size >= config.minFamilies) 1
            else if (shareS >= config.threshold && sell >= config.minAgents && famSell.size >= config.minFamilies) -1 else 0
        val unconfirmed = config.requireEngineSignal && agreed != 0 && c.engineSignal != agreed
        val dir = if (unconfirmed) 0 else agreed
        val pos = c.position
        val action = when {
            pos != null && ex?.stance == Stance.SAIR -> { why += "Exit Specialist pediu saída"; Action.SAIR }
            pos != null -> { why += if (dir == -pos.dir) "conselho contra a posição: aguardando a saída, sem inversão automática" else "posição mantida"; Action.MANTER }
            dir != 0 && vetoed -> { why += "consenso de ${if (dir > 0) "compra" else "venda"} VETADO pelo Risk Manager"; Action.NAO_OPERAR }
            dir > 0 -> { why += "consenso de compra aprovado pelo Risk Manager"; Action.COMPRAR }
            dir < 0 -> { why += "consenso de venda aprovado pelo Risk Manager"; Action.VENDER }
            else -> { why += "sem consenso"; Action.NAO_OPERAR }
        }
        if (unconfirmed && pos == null) why += "especialistas a favor, mas o consenso de 86 indicadores não confirmou"
        else if (dir == 0 && pos == null) {
            if (max(shareB, shareS) < config.threshold) why += "peso do lado dominante ${(max(shareB, shareS) * 100).toInt()}% < ${(config.threshold * 100).toInt()}%"
            else why += "poucos especialistas ou fontes independentes do mesmo lado"
        }
        if (un > 0) why += "$un especialista(s) indisponível(is)"
        val lead = max(shareB, shareS)
        val master = Report(Agents.MASTER, when (action) { Action.COMPRAR -> Stance.COMPRA; Action.VENDER -> Stance.VENDA; Action.SAIR -> Stance.SAIR; else -> Stance.NEUTRO },
            lead, why, listOf("relatórios dos 14 especialistas"), c.time, micros)
        return Decision(action, if (action == Action.COMPRAR) 1 else if (action == Action.VENDER) -1 else 0, reports + master,
            buy, sell, neutral, exit, un, lead, if (shareB >= shareS) famBuy.size else famSell.size, vetoed, vetoWhy, attention, master, micros)
    }
}
