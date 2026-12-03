package btc.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/** What one analytical specialist says about the current candle. Analysis only: specialists never trade. */
data class Opinion(
    val id: Int, val title: String,
    /** +1 buy, -1 sell, 0 neutral. Meaningless when [available] is false. */
    val dir: Int, val available: Boolean,
    /** 0..100 strength of the specialist's own evidence. Not a probability. */
    val intensity: Int,
    val reading: String, val pros: List<String>, val cons: List<String>,
    /** Share of this specialist's past directional calls that were right after costs (lab, out of sample); null = never measured. */
    val confidence: Double?, val confidenceN: Int,
    val invalidation: List<String>,
    /** How long moves lasted in the past when this specialist took a side; null = no history. */
    val duration: DurationEstimate?,
    val veto: Boolean = false,
) {
    val stance get() = if (!available) "SEM DADOS" else if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "NEUTRO"
}

/** The specialists panel for one instrument at one moment. */
data class SpecialistPanel(
    val symbol: String, val time: Long, val opinions: List<Opinion>,
    /** Overall reading of the panel: +1, -1 or 0. It describes the specialists; the operational signal is the scalping engine's. */
    val overall: Int, val net: Double,
    val divergences: List<String>, val why: String,
    val duration: DurationEstimate?, val dataQuality: Int,
) {
    val buyers get() = opinions.filter { it.available && it.dir > 0 }
    val sellers get() = opinions.filter { it.available && it.dir < 0 }
    val neutral get() = opinions.filter { it.available && it.dir == 0 }
    val missing get() = opinions.filter { !it.available }
    val overallLabel get() = if (overall > 0) "COMPRA" else if (overall < 0) "VENDA" else "NEUTRO"
}

/** One change of the panel's overall opinion. */
data class OpinionChange(val time: Long, val from: Int, val to: Int, val why: String)

/** Remembers when the overall opinion changed and why (which specialists changed side). */
class OpinionTimeline(private val keep: Int = 40) {
    private val items = ArrayDeque<OpinionChange>(); private var last: SpecialistPanel? = null
    val changes: List<OpinionChange> get() = items.toList()

    /** Returns the change when the overall opinion moved, else null. */
    fun add(p: SpecialistPanel): OpinionChange? {
        val prev = last; last = p
        if (prev == null || prev.overall == p.overall) return null
        val moved = p.opinions.mapNotNull { o -> prev.opinions.firstOrNull { it.id == o.id }?.takeIf { it.available && o.available && it.dir != o.dir }?.let { "${o.title}: ${it.stance} → ${o.stance}" } }
        val c = OpinionChange(p.time, prev.overall, p.overall, moved.take(4).joinToString("; ").ifEmpty { "a intensidade das opiniões mudou" })
        items.addLast(c); while (items.size > keep) items.removeFirst()
        return c
    }
}

/** The 15 analytical specialists of the 5.0 panel, built on the tested specialist rules of the council. */
object Specialists {
    const val RISK = 15
    /** 5.0 specialist id -> title. */
    val titles = listOf("Tendência", "Momentum", "Volume", "Price action", "Rompimentos", "Reversões", "Volatilidade", "Liquidez",
        "Fluxo comprador e vendedor", "Estrutura de mercado", "Indicadores", "Padrões de candles", "BTC", "XAUUSD", "Gestão de risco")
    /** 5.0 id -> ids of the council agents whose rules it uses (16..18 are the three added in 5.0). */
    private val source = mapOf(1 to listOf(1), 2 to listOf(2), 3 to listOf(8), 4 to listOf(5), 5 to listOf(9), 6 to listOf(6), 7 to listOf(7), 8 to listOf(4, 10),
        9 to listOf(3), 10 to listOf(16), 11 to listOf(17), 12 to listOf(18), 13 to listOf(11), 14 to listOf(12), 15 to listOf(Agents.RISK))

    private class Structure : Agent(16, "Estrutura", "Topos e fundos", Evidence.ESTRUTURA, 1.0) {
        override fun analyse(c: AgentContext): Report {
            val f = c.f; val i = c.i; val why = ArrayList<String>(); var s = 0.0
            if (f.swingHigh[i].isNaN() && f.swingLow[i].isNaN()) return unavailable(c, "ainda sem topos e fundos confirmados")
            if (f.structure[i] > 0) { s += 0.5; why += "topos e fundos ascendentes" } else if (f.structure[i] < 0) { s -= 0.5; why += "topos e fundos descendentes" } else why += "estrutura mista"
            if (!f.swingHigh[i].isNaN() && c.px > f.swingHigh[i]) { s += 0.3; why += "acima do último topo" }
            if (!f.swingLow[i].isNaN() && c.px < f.swingLow[i]) { s -= 0.3; why += "abaixo do último fundo" }
            val m = c.mean(listOf("Swing Failure", "Proximidade de Pivô", "Rompimento Falho", "Candle de Deslocamento"))
            if (m != null) s += 0.3 * m.first
            return out(c, side(s, 0.4), abs(s), why, listOf("topos e fundos") + (m?.second ?: emptyList()))
        }
    }

    private class IndicatorsDesk : Agent(17, "Indicadores", "Consenso ponderado", Evidence.PRECO, 1.0) {
        override fun analyse(c: AgentContext): Report {
            val v = c.view; if (v.available == 0) return unavailable(c, "nenhum indicador com dados")
            val net = v.weightedBuy - v.weightedSell
            val why = listOf("${v.buy} indicadores compram, ${v.sell} vendem, ${v.neutral} neutros", "consenso ponderado ${(v.weightedBuy * 100).roundToInt()}% compra / ${(v.weightedSell * 100).roundToInt()}% venda") +
                (if (v.conflicts.isNotEmpty()) listOf("famílias em conflito: " + v.conflicts.joinToString(", ") { it.label.lowercase() }) else emptyList())
            return out(c, side(net, 0.25), abs(net) / 0.6, why, emptyList())
        }
    }

    private class Candles : Agent(18, "Candles", "Padrões de candles", Evidence.PRECO, 1.0) {
        private val set = listOf("Heikin-Ashi", "Elder Ray", "Vela atual", "Corpo/Range", "Desequilíbrio de Pavios", "CLV(3)", "Expansão de Range(5)", "Pressão Consecutiva")
        override fun analyse(c: AgentContext): Report {
            val (m, used) = c.mean(set) ?: return unavailable(c, "sem candles suficientes")
            var s = m; val why = ArrayList<String>()
            why += "candles ${if (m > 0.2) "compradores" else if (m < -0.2) "vendedores" else "sem padrão claro"}"
            val rj = c.f.rejection[c.i]; if (rj != 0) { s += 0.3 * rj; why += if (rj > 0) "pavio inferior longo (rejeição de baixa)" else "pavio superior longo (rejeição de alta)" }
            return out(c, side(s, 0.4), abs(s), why, used)
        }
    }

    private val extra: List<Agent> = listOf(Structure(), IndicatorsDesk(), Candles())
    private val agents: Map<Int, Agent> = (Agents.specialists() + extra).associateBy { it.id }

    /** Raw direction of specialist [id] (2 = unavailable), for the lab. */
    fun dirOf(id: Int, c: AgentContext): Int = merge(id, c).let { if (it.stance == Stance.INDISPONIVEL) 2 else it.dir }

    private fun merge(id: Int, c: AgentContext): Report {
        val rs = source.getValue(id).map { agents.getValue(it).analyse(c) }
        val ok = rs.filter { it.stance != Stance.INDISPONIVEL }
        if (ok.isEmpty()) return rs.first().copy(reasons = rs.flatMap { it.reasons })
        if (ok.size == 1) return ok.first()
        val s = ok.sumOf { it.dir * it.strength } / ok.size
        return Report(id, if (s >= 0.3) Stance.COMPRA else if (s <= -0.3) Stance.VENDA else Stance.NEUTRO, minOf(1.0, abs(s)), ok.flatMap { it.reasons }, ok.flatMap { it.data }, c.time)
    }

    private fun invalidation(id: Int, dir: Int, c: AgentContext): List<String> {
        if (dir == 0) return emptyList()
        val f = c.f; val i = c.i; val out = ArrayList<String>()
        val lvl = if (dir > 0) f.swingLow[i] else f.swingHigh[i]
        fun p(x: Double) = String.format(java.util.Locale.US, "%.2f", x)
        when (id) {
            1 -> out += "fechamento ${if (dir > 0) "abaixo" else "acima"} da média de 20 (${p(f.ema20[i])})"
            2 -> out += "momentum cruzar para o lado oposto"
            3 -> out += "volume relativo cair abaixo de 0,7 da média"
            5 -> out += "preço voltar para dentro da faixa rompida"
            6 -> out += "nova ${if (dir > 0) "mínima" else "máxima"} depois do sinal de exaustão"
            7 -> out += "volatilidade passar ao regime instável"
            8 -> out += "livro de ofertas ou varredura apontar contra"
            9 -> out += "fluxo agressor inverter"
            11 -> out += "consenso ponderado cair abaixo de ${(c.config.threshold * 50).roundToInt()}%"
            12 -> out += "candle de corpo cheio contra"
        }
        if (!lvl.isNaN() && (c.px - lvl) * dir > 0) out += "fechamento ${if (dir > 0) "abaixo do último fundo" else "acima do último topo"} (${p(lvl)})"
        return out
    }

    /** Runs the 15 specialists on the context. [signalDuration] is the engine's estimate for the current scalp, shown at the top. */
    fun panel(c: AgentContext, signalDuration: DurationEstimate?): SpecialistPanel {
        val ops = (1..15).map { id ->
            val r = merge(id, c); val avail = r.stance != Stance.INDISPONIVEL; val dir = r.dir
            val pros = ArrayList<String>(); val cons = ArrayList<String>()
            if (dir != 0) {
                pros += r.reasons
                for (n in r.data.distinct()) { val k = c.f.idx(n); if (k >= 0 && c.f.avail[k][c.i] && c.f.votes[k][c.i].toInt() == -dir) cons += "$n aponta o lado oposto" }
            }
            val st = ScalpStats.specialist[id]?.takeIf { c.instrument == Instrument.BTCUSDT }
            val h = ScalpStats.specialistDuration[id]?.takeIf { dir != 0 && c.instrument == Instrument.BTCUSDT && it.sum() >= DurationModel.MIN_SAMPLES }
            val dur = h?.let { DurationEstimate(DurationModel.remaining(it, 0, 0.25), DurationModel.remaining(it, 0, 0.75), DurationModel.remaining(it, 0, 0.10), DurationModel.remaining(it, 0, 0.90),
                signalDuration?.reversalRisk ?: Level.MODERADO, "histórico das chamadas deste especialista", it.sum()) }
            Opinion(id, titles[id - 1], dir, avail, (r.strength * 100).roundToInt(),
                if (!avail) r.reasons.joinToString("; ") else if (id == RISK) (if (r.veto) "NÃO OPERAR: " else "sem impedimento: ") + r.reasons.joinToString("; ").ifEmpty { "limites e condições dentro do normal" } else r.reasons.joinToString("; "),
                pros, cons, if (dir != 0) st?.second else null, st?.first ?: 0, invalidation(id, dir, c), dur, r.veto)
        }
        val voters = ops.filter { it.available && it.id != RISK }
        val net = if (voters.isEmpty()) 0.0 else voters.sumOf { it.dir * it.intensity / 100.0 } / voters.size
        val b = voters.count { it.dir > 0 }; val s = voters.count { it.dir < 0 }
        val overall = if (net >= 0.15 && b > s) 1 else if (net <= -0.15 && s > b) -1 else 0
        val div = voters.filter { overall != 0 && it.dir == -overall && it.intensity >= 40 }.map { "${it.title} vê ${it.stance.lowercase()}: ${it.pros.firstOrNull() ?: it.reading}" }
        val risk = ops.last()
        val why = "$b a favor de compra, $s de venda, ${voters.size - b - s} neutros, ${15 - voters.size - 1} sem dados" + (if (risk.veto) "; gestão de risco recomenda não operar" else "")
        return SpecialistPanel(c.instrument.symbol, c.time, ops, overall, net, div, why, signalDuration, if (c.view.total == 0) 0 else 100 * c.view.available / c.view.total)
    }
}
