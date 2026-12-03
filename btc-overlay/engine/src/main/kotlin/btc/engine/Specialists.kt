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
    /** Preset operational message of this specialist for the scalp being followed (empty = none). */
    val advice: Advice? = null, val message: String = "",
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
    /** What most scalping specialists are saying right now, e.g. "7 de 10 scalpers: SAIA DA OPERAÇÃO" (empty = no data). */
    val headline: String = "", val headlineAdvice: Advice? = null, val headlineDir: Int = 0,
) {
    val buyers get() = opinions.filter { it.available && it.dir > 0 }
    val sellers get() = opinions.filter { it.available && it.dir < 0 }
    val neutral get() = opinions.filter { it.available && it.dir == 0 }
    val missing get() = opinions.filter { !it.available }
    val overallLabel get() = if (overall > 0) "COMPRA" else if (overall < 0) "VENDA" else "NEUTRO"
}

/** The preset messages a scalping specialist can send. ADICIONAR is only ever sent while the followed scalp is in profit. */
enum class Advice(val label: String) {
    ENTRAR("ENTRE"), MANTER("MANTENHA"), ADICIONAR("ADICIONE UM LOTE"), STOP("AJUSTE O STOP"), CUIDADO("CUIDADO"), SAIR("SAIA DA OPERAÇÃO"), AGUARDAR("AGUARDE"),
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
        "Fluxo comprador e vendedor", "Estrutura de mercado", "Indicadores", "Padrões de candles", "BTC", "XAUUSD", "Gestão de risco",
        "Scalper EMA 2/5", "Scalper RSI(2)", "Scalper Estocástico(3)", "Scalper Aceleração", "Scalper Micro-rompimento", "Scalper VWAP(5)", "Scalper de Pavio",
        "Scalper de Fluxo(2)", "Scalper de Expansão", "Scalper de Sequência",
        "Micro Momentum Hunter", "Rapid Entry Specialist", "Candle Psychology Analyst", "Wick Rejection Hunter", "Micro Breakout Specialist",
        "Pullback Scalper", "Momentum Exhaustion Detector", "Volume Explosion Analyst", "Buyers vs Sellers Specialist", "Volatility Burst Hunter",
        "False Breakout Hunter", "Short-Term Trend Continuation", "Mean Reversion Scalper", "Liquidity Sweep Detector", "Precision Exit Specialist")
    const val COUNT = 40
    /** Ids of the short-period scalping specialists: ten from 5.1 and the fifteen of the Oráculo update. */
    val SCALPERS = 16..40
    /** What each Oráculo-update specialist computes and what cancels its call (shown in the specialists window). */
    val about: Map<Int, String> = mapOf(
        26 to "Variação de 3 candles dividida pelo desvio-padrão das variações de 20 candles (z). Chama acima de 1 desvio. Invalida quando z volta a zero.",
        27 to "Candle de corpo ≥ 0,5 ATR fechando no quarto extremo, logo depois de um candle estreito (< 0,7 ATR). Invalida se o candle seguinte fechar abaixo da metade dele.",
        28 to "Posição do fechamento dentro do candle (CLV) dos 3 últimos candles, ponderada pela amplitude e pelo tamanho do corpo. Invalida quando o CLV médio troca de sinal.",
        29 to "Pavio ≥ 55% do candle que fura a mínima/máxima dos 5 candles anteriores e fecha de volta. Invalida se o extremo do pavio for perdido.",
        30 to "Fechamento ≥ 0,15 ATR além da faixa de 5 candles com volume ≥ 1,2× a média. Invalida se o preço voltar para dentro da faixa.",
        31 to "EMA 8 acima/abaixo da EMA 21, recuo de 2 candles contra e fechamento além da máxima/mínima do candle anterior. Invalida ao perder o fundo do recuo.",
        32 to "Movimento ≥ 2 ATR em 5 candles com corpos encolhendo e volume caindo: chama contra o movimento. Invalida com novo candle forte a favor do movimento.",
        33 to "Volume ≥ 2 desvios acima da média de 20 candles; direção pelo fechamento do candle. Sem volume no ativo = indisponível. Invalida se o candle seguinte devolver metade.",
        34 to "Saldo comprador − vendedor de 5 candles sobre o volume (CVD5), comparado com a variação do preço para detectar absorção. Invalida quando o saldo troca de sinal.",
        35 to "Amplitude do candle ≥ 2× a amplitude média de 20 candles, com fechamento no terço extremo. Invalida se o candle seguinte ficar dentro e contra.",
        36 to "Candle anterior fechou fora da faixa de 8 candles e o atual fechou de volta dentro: opera contra o rompimento. Invalida se o preço fechar fora de novo.",
        37 to "Inclinação da regressão linear de 8 fechamentos (ATR por candle) com R² ≥ 0,6. Invalida quando o R² cai abaixo de 0,4 ou a inclinação inverte.",
        38 to "Fechamento anterior a 1,8 desvio-padrão ou mais da média de 10 candles e candle atual voltando: opera de volta à média. Invalida com novo extremo.",
        39 to "Mínima/máxima fura o extremo dos 15 candles anteriores e o fechamento volta para dentro. Invalida se o extremo varrido for perdido no fechamento.",
        40 to "Não procura entradas. Aponta contra o movimento curto quando 2 de 3 ocorrem: devolução ≥ 0,6 ATR do extremo de 5 candles, fechamento na metade contrária, fluxo invertido.",
    )
    /** 5.0 id -> ids of the council agents whose rules it uses (16..18 are the three added in 5.0). */
    private val source = mapOf(1 to listOf(1), 2 to listOf(2), 3 to listOf(8), 4 to listOf(5), 5 to listOf(9), 6 to listOf(6), 7 to listOf(7), 8 to listOf(4, 10),
        9 to listOf(3), 10 to listOf(16), 11 to listOf(17), 12 to listOf(18), 13 to listOf(11), 14 to listOf(12), 15 to listOf(Agents.RISK)) + (16..40).associateWith { listOf(it + 5) }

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

    /**
     * The ten 5.1 scalpers: each is one short formula (2 to 5 candles) on the M1 series, so it reacts within
     * a candle or two. [calc] returns a signed score (-1..1) and its reason, or null when the data is missing.
     */
    private class Scalper(id: Int, name: String, private val need: Int, private val th: Double, private val calc: (Features, Int) -> Pair<Double, String>?) : Agent(id, name, "Scalping M1 de período curto", Evidence.PRECO, 1.0) {
        override fun analyse(c: AgentContext): Report {
            if (c.i < need || c.atr.isNaN() || c.atr <= 0) return unavailable(c, "ainda sem candles suficientes")
            val (sc, why) = calc(c.f, c.i) ?: return unavailable(c, "sem o dado necessário neste ativo")
            return out(c, side(sc, th), abs(sc), listOf(why), emptyList())
        }
    }
    private fun ema(x: DoubleArray, i: Int, n: Int, back: Int = 12): Double { val a = 2.0 / (n + 1); var e = x[i - back]; for (k in i - back + 1..i) e += a * (x[k] - e); return e }
    private fun fmt(x: Double) = String.format(java.util.Locale.US, "%.2f", x)
    private val scalpers: List<Agent> = listOf(
        Scalper(21, "EMA 2/5", 14, 0.25) { f, i -> val d = (ema(f.close, i, 2) - ema(f.close, i, 5)) / f.atr[i]; val p = (ema(f.close, i - 1, 2) - ema(f.close, i - 1, 5)) / f.atr[i]
            clamp(d * 4, -1.0, 1.0) to (if (d * p < 0) "EMA 2 acabou de cruzar a EMA 5" else "EMA 2 ${if (d > 0) "acima" else "abaixo"} da EMA 5") },
        Scalper(22, "RSI(2)", 6, 0.3) { f, i -> var up = 0.0; var dn = 0.0; for (k in i - 1..i) { val d = f.close[k] - f.close[k - 1]; if (d > 0) up += d else dn -= d }
            val rsi = if (up + dn == 0.0) 50.0 else 100 * up / (up + dn); val turn = f.close[i] - f.close[i - 1]
            // momentum reading: a 2-period RSI leaving an extreme in the direction of the last candle
            (if (rsi >= 90 && turn > 0) 0.8 else if (rsi <= 10 && turn < 0) -0.8 else (rsi - 50) / 80) to "RSI(2) em ${rsi.roundToInt()}" },
        Scalper(23, "Estocástico(3)", 6, 0.3) { f, i -> fun k(j: Int): Double { var h = -Double.MAX_VALUE; var l = Double.MAX_VALUE; for (m in j - 2..j) { h = maxOf(h, f.s.h[m]); l = minOf(l, f.s.l[m]) }; return if (h == l) 50.0 else 100 * (f.close[j] - l) / (h - l) }
            val now = k(i); val d = (k(i) + k(i - 1)) / 2
            clamp((now - d) / 30 + (now - 50) / 120, -1.0, 1.0) to "%K(3) ${now.roundToInt()} ${if (now > d) "acima" else "abaixo"} da média de 2" },
        Scalper(24, "Aceleração", 6, 0.3) { f, i -> val v1 = (f.close[i] - f.close[i - 2]) / f.atr[i]; val v0 = (f.close[i - 2] - f.close[i - 4]) / f.atr[i]; val acc = v1 - v0
            (if (v1 * acc > 0) clamp(v1 / 1.5, -1.0, 1.0) else v1 / 6) to (if (v1 * acc > 0) "preço acelerando ${if (v1 > 0) "para cima" else "para baixo"} (${fmt(v1)} ATR em 2 candles)" else "movimento desacelerando") },
        Scalper(25, "Micro-rompimento", 6, 0.5) { f, i -> var h = -Double.MAX_VALUE; var l = Double.MAX_VALUE; for (m in i - 3 until i) { h = maxOf(h, f.s.h[m]); l = minOf(l, f.s.l[m]) }
            val px = f.close[i]; (if (px > h) minOf(1.0, 0.6 + (px - h) / f.atr[i]) else if (px < l) -minOf(1.0, 0.6 + (l - px) / f.atr[i]) else 0.0) to
                (if (px > h) "fechou acima da máxima dos 3 candles anteriores (${fmt(h)})" else if (px < l) "fechou abaixo da mínima dos 3 candles anteriores (${fmt(l)})" else "dentro da faixa dos últimos 3 candles") },
        Scalper(26, "VWAP(5)", 6, 0.3) { f, i -> var pv = 0.0; var vv = 0.0; for (m in i - 4..i) { val v = f.s.v[m]; if (v.isNaN()) return@Scalper null; pv += f.s.typical[m] * v; vv += v }
            if (vv <= 0) null else { val vw = pv / vv; clamp((f.close[i] - vw) / f.atr[i] * 2, -1.0, 1.0) to "preço ${if (f.close[i] >= vw) "acima" else "abaixo"} da VWAP de 5 candles (${fmt(vw)})" } },
        Scalper(27, "Pavio", 3, 0.4) { f, i -> val o = f.s.o[i]; val c = f.close[i]; val h = f.s.h[i]; val l = f.s.l[i]; val r = h - l
            if (r <= 0) 0.0 to "candle sem amplitude" else { val low = (minOf(o, c) - l) / r; val up = (h - maxOf(o, c)) / r
                (if (low >= 0.55 && r >= 0.6 * f.atr[i]) 0.8 else if (up >= 0.55 && r >= 0.6 * f.atr[i]) -0.8 else (low - up) / 2) to (if (low >= 0.55 && r >= 0.6 * f.atr[i]) "pavio inferior longo: compradores defenderam" else if (up >= 0.55 && r >= 0.6 * f.atr[i]) "pavio superior longo: vendedores defenderam" else "sem rejeição clara") } },
        Scalper(28, "Fluxo(2)", 4, 0.25) { f, i -> var d = 0.0; var v = 0.0; for (m in i - 1..i) { if (f.s.delta[m].isNaN()) return@Scalper null; d += f.s.delta[m]; v += f.s.v[m] }
            if (v <= 0) null else clamp(d / v * 3, -1.0, 1.0) to "agressão ${if (d > 0) "compradora" else "vendedora"} de ${(abs(d) / v * 100).roundToInt()}% do volume em 2 candles" },
        Scalper(29, "Expansão", 8, 0.4) { f, i -> var tr3 = 0.0; for (m in i - 2..i) tr3 += f.s.h[m] - f.s.l[m]; val ex = tr3 / 3 / f.atr[i]; val dir = (f.close[i] - f.close[i - 3]) / f.atr[i]
            (if (ex >= 1.2) clamp(dir / 2, -1.0, 1.0) else 0.0) to (if (ex >= 1.2) "amplitude dos últimos 3 candles ${fmt(ex)}× o ATR, ${if (dir > 0) "para cima" else "para baixo"}" else "amplitude curta: sem expansão") },
        Scalper(30, "Sequência", 8, 0.4) { f, i -> var n = 0; val d = if (f.close[i] > f.s.o[i]) 1 else if (f.close[i] < f.s.o[i]) -1 else 0
            if (d != 0) { var m = i; while (m > i - 6 && (f.close[m] - f.s.o[m]) * d > 0) { n++; m-- } }
            // 2 or 3 candles in a row = continuation; 5 or more = exhaustion, the call fades
            (when { n in 2..3 -> 0.7 * d; n == 4 -> 0.3 * d; n >= 5 -> -0.5 * d; else -> 0.0 }) to (if (n >= 5) "$n candles seguidos: movimento esticado" else "$n candle(s) seguido(s) ${if (d > 0) "de alta" else if (d < 0) "de baixa" else ""}".trim()) },
    )
    private fun sd(x: DoubleArray, i: Int, n: Int): Double { var m = 0.0; for (k in i - n + 1..i) m += x[k]; m /= n; var v = 0.0; for (k in i - n + 1..i) v += (x[k] - m) * (x[k] - m); return kotlin.math.sqrt(v / n) }
    private fun hiOf(f: Features, a: Int, b: Int): Double { var h = -Double.MAX_VALUE; for (m in a..b) h = maxOf(h, f.s.h[m]); return h }
    private fun loOf(f: Features, a: Int, b: Int): Double { var l = Double.MAX_VALUE; for (m in a..b) l = minOf(l, f.s.l[m]); return l }
    private fun clv(f: Features, m: Int): Double { val r = f.s.h[m] - f.s.l[m]; return if (r <= 0) 0.0 else (2 * f.close[m] - f.s.h[m] - f.s.l[m]) / r }

    /** The fifteen specialists of the Oráculo update (ids 26..40). Each uses a different quantity; [about] says which. */
    private val oracleScalpers: List<Agent> = listOf(
        Scalper(31, "Micro Momentum Hunter", 26, 0.5) { f, i -> var m = 0.0; var v = 0.0; for (k in i - 19..i) m += f.close[k] - f.close[k - 1]; m /= 20
            for (k in i - 19..i) { val d = f.close[k] - f.close[k - 1] - m; v += d * d }; val s1 = kotlin.math.sqrt(v / 20)
            if (s1 <= 0) 0.0 to "sem variação" else { val z = (f.close[i] - f.close[i - 3]) / (s1 * 1.732); clamp(z / 2, -1.0, 1.0) to "variação de 3 candles = ${fmt(z)} desvios" } },
        Scalper(32, "Rapid Entry Specialist", 4, 0.5) { f, i -> val a = f.atr[i]; val body = (f.close[i] - f.s.o[i]) / a; val prev = (f.s.h[i - 1] - f.s.l[i - 1]) / a; val c = clv(f, i)
            (if (prev < 0.7 && body >= 0.5 && c >= 0.5) 0.75 else if (prev < 0.7 && body <= -0.5 && c <= -0.5) -0.75 else 0.0) to
                (if (prev < 0.7 && abs(body) >= 0.5 && c * body > 0 && abs(c) >= 0.5) "candle de ${fmt(abs(body))} ATR saindo de um candle estreito" else "sem saída de compressão") },
        Scalper(33, "Candle Psychology Analyst", 4, 0.3) { f, i -> var num = 0.0; var den = 0.0; var bodyR = 0.0
            for (m in i - 2..i) { val r = f.s.h[m] - f.s.l[m]; num += clv(f, m) * r; den += r; if (r > 0) bodyR += abs(f.close[m] - f.s.o[m]) / r }
            if (den <= 0) 0.0 to "candles sem amplitude" else { val s1 = num / den * (0.5 + bodyR / 6); clamp(s1 * 1.4, -1.0, 1.0) to "fechamentos na parte ${if (s1 > 0) "alta" else "baixa"} dos 3 últimos candles (CLV ${fmt(num / den)})" } },
        Scalper(34, "Wick Rejection Hunter", 8, 0.5) { f, i -> val o = f.s.o[i]; val c = f.close[i]; val h = f.s.h[i]; val l = f.s.l[i]; val r = h - l
            if (r <= 0) 0.0 to "candle sem amplitude" else { val low = (minOf(o, c) - l) / r; val up = (h - maxOf(o, c)) / r; val pl = loOf(f, i - 5, i - 1); val ph = hiOf(f, i - 5, i - 1)
                (if (low >= 0.55 && l < pl && c > pl) 0.85 else if (up >= 0.55 && h > ph && c < ph) -0.85 else 0.0) to
                    (if (low >= 0.55 && l < pl && c > pl) "pavio furou a mínima de 5 candles (${fmt(pl)}) e foi rejeitado" else if (up >= 0.55 && h > ph && c < ph) "pavio furou a máxima de 5 candles (${fmt(ph)}) e foi rejeitado" else "sem rejeição em nível") } },
        Scalper(35, "Micro Breakout Specialist", 8, 0.5) { f, i -> val h = hiOf(f, i - 5, i - 1); val l = loOf(f, i - 5, i - 1); val a = f.atr[i]; val rv = f.relVol[i]; val volOk = rv.isNaN() || rv >= 1.2
            val need = if (rv.isNaN()) 0.3 else 0.15; val px = f.close[i]
            (if (px - h >= need * a && volOk) 0.8 else if (l - px >= need * a && volOk) -0.8 else 0.0) to
                (if (abs(px - (h + l) / 2) > (h - l) / 2 && volOk) "rompeu a faixa de 5 candles" + (if (rv.isNaN()) "" else " com volume ${fmt(rv)}× a média") else "sem rompimento confirmado") },
        Scalper(36, "Pullback Scalper", 45, 0.5) { f, i -> val e8 = ema(f.close, i, 8, 40); val e21 = ema(f.close, i, 21, 40); val up = e8 > e21; val dn = e8 < e21
            val back = f.close[i - 1] - f.close[i - 3]
            (if (up && back < 0 && f.close[i] > f.s.h[i - 1]) 0.75 else if (dn && back > 0 && f.close[i] < f.s.l[i - 1]) -0.75 else 0.0) to
                (if (up && back < 0 && f.close[i] > f.s.h[i - 1]) "recuo de 2 candles acabou: fechou acima da máxima anterior" else if (dn && back > 0 && f.close[i] < f.s.l[i - 1]) "repique de 2 candles acabou: fechou abaixo da mínima anterior" else "sem retomada depois de recuo") },
        Scalper(37, "Momentum Exhaustion Detector", 8, 0.5) { f, i -> val mv = f.move5[i]; val b0 = abs(f.close[i] - f.s.o[i]); val b1 = abs(f.close[i - 1] - f.s.o[i - 1]); val b2 = abs(f.close[i - 2] - f.s.o[i - 2])
            val volDown = f.s.v[i].isNaN() || f.s.v[i] < f.s.v[i - 1]; val tired = abs(mv) >= 2.0 && b0 < b1 && b1 < b2 && volDown
            (if (tired) -0.7 * kotlin.math.sign(mv) else 0.0) to (if (tired) "movimento de ${fmt(abs(mv))} ATR com corpos encolhendo: força acabando" else "sem sinal de exaustão") },
        Scalper(38, "Volume Explosion Analyst", 24, 0.5) { f, i -> if (f.s.v[i].isNaN()) return@Scalper null; val v20 = DoubleArray(20) { f.s.v[i - 20 + it] }; if (v20.any { it.isNaN() }) return@Scalper null
            val m = v20.average(); val s1 = kotlin.math.sqrt(v20.sumOf { (it - m) * (it - m) } / 20); val z = if (s1 <= 0) 0.0 else (f.s.v[i] - m) / s1; val c = clv(f, i)
            (if (z >= 2.0 && abs(c) >= 0.3) clamp(c * 1.2, -1.0, 1.0) else 0.0) to (if (z >= 2.0) "volume ${fmt(z)} desvios acima da média, fechamento ${if (c > 0) "em cima" else "embaixo"}" else "volume normal") },
        Scalper(39, "Buyers vs Sellers Specialist", 8, 0.3) { f, i -> var d = 0.0; var v = 0.0; for (m in i - 4..i) { if (f.s.delta[m].isNaN()) return@Scalper null; d += f.s.delta[m]; v += f.s.v[m] }
            if (v <= 0) null else { val r = d / v; val mv = f.close[i] - f.close[i - 5]; val absorb = r * mv < 0 && abs(r) >= 0.08
                clamp(r * 5, -1.0, 1.0) to (if (absorb) "absorção: saldo ${if (r > 0) "comprador" else "vendedor"} de ${(abs(r) * 100).roundToInt()}% em 5 candles contra o preço" else "saldo ${if (r > 0) "comprador" else "vendedor"} de ${(abs(r) * 100).roundToInt()}% do volume em 5 candles") } },
        Scalper(40, "Volatility Burst Hunter", 24, 0.5) { f, i -> var m = 0.0; for (k in i - 20 until i) m += f.s.h[k] - f.s.l[k]; m /= 20; val r = f.s.h[i] - f.s.l[i]; val c = clv(f, i)
            (if (m > 0 && r >= 2 * m && abs(c) >= 0.33) 0.8 * kotlin.math.sign(c) else 0.0) to (if (m > 0 && r >= 2 * m) "candle ${fmt(r / m)}× maior que a média de 20" else "sem explosão de volatilidade") },
        Scalper(41, "False Breakout Hunter", 12, 0.5) { f, i -> val h = hiOf(f, i - 9, i - 2); val l = loOf(f, i - 9, i - 2)
            (if (f.close[i - 1] > h && f.close[i] < h) -0.8 else if (f.close[i - 1] < l && f.close[i] > l) 0.8 else 0.0) to
                (if (f.close[i - 1] > h && f.close[i] < h) "rompimento de ${fmt(h)} não se sustentou" else if (f.close[i - 1] < l && f.close[i] > l) "perda de ${fmt(l)} não se sustentou" else "sem rompimento falho") },
        Scalper(42, "Short-Term Trend Continuation", 10, 0.5) { f, i -> val n = 8; var sx = 0.0; var sy = 0.0; var sxy = 0.0; var sxx = 0.0; var syy = 0.0
            for (k in 0 until n) { val y = f.close[i - n + 1 + k]; sx += k; sy += y; sxy += k * y; sxx += k * k; syy += y * y }
            val den = n * sxx - sx * sx; val vy = n * syy - sy * sy; val slope = (n * sxy - sx * sy) / den; val r2 = if (vy <= 0) 0.0 else (n * sxy - sx * sy).let { it * it } / (den * vy)
            (if (r2 >= 0.6) clamp(slope / f.atr[i] * 4, -1.0, 1.0) else 0.0) to "inclinação de ${fmt(slope / f.atr[i])} ATR por candle, R² ${fmt(r2)}" },
        Scalper(43, "Mean Reversion Scalper", 14, 0.5) { f, i -> var m = 0.0; for (k in i - 10..i - 1) m += f.close[k]; m /= 10; val s1 = sd(f.close, i - 1, 10); val z = if (s1 <= 0) 0.0 else (f.close[i - 1] - m) / s1
            // the PREVIOUS close was stretched and this candle closes back towards the mean
            val turn = (f.close[i] - f.close[i - 1]) * z < 0 && (f.close[i] - f.s.o[i]) * z < 0
            (if (abs(z) >= 1.8 && turn) -0.75 * kotlin.math.sign(z) else 0.0) to (if (abs(z) >= 1.8) "preço esteve a ${fmt(abs(z))} desvios da média de 10" + (if (turn) " e este candle já voltou" else ", ainda sem virada") else "preço perto da média de 10") },
        Scalper(44, "Liquidity Sweep Detector", 18, 0.5) { f, i -> val pl = loOf(f, i - 15, i - 1); val ph = hiOf(f, i - 15, i - 1); val rv = f.relVol[i]; val boost = if (!rv.isNaN() && rv >= 1.5) 0.15 else 0.0
            (if (f.s.l[i] < pl && f.close[i] > pl) 0.75 + boost else if (f.s.h[i] > ph && f.close[i] < ph) -(0.75 + boost) else 0.0) to
                (if (f.s.l[i] < pl && f.close[i] > pl) "varreu a mínima de 15 candles (${fmt(pl)}) e voltou" else if (f.s.h[i] > ph && f.close[i] < ph) "varreu a máxima de 15 candles (${fmt(ph)}) e voltou" else "sem varredura de liquidez") },
        Scalper(45, "Precision Exit Specialist", 8, 0.5) { f, i -> val mv = f.close[i - 1] - f.close[i - 5]; val d = kotlin.math.sign(mv); val a = f.atr[i]
            if (d == 0.0) 0.0 to "sem movimento para acompanhar" else { val ext = if (d > 0) hiOf(f, i - 4, i) else loOf(f, i - 4, i); var n = 0
                if ((ext - f.close[i]) * d >= 0.6 * a) n++; if (clv(f, i) * d < 0) n++; if (!f.s.delta[i].isNaN() && f.s.delta[i] * d < 0 && !f.s.delta[i - 1].isNaN() && f.s.delta[i - 1] * d > 0) n++
                (if (n >= 2) -0.8 * d else 0.0) to (if (n >= 2) "$n de 3 sinais de saída contra o movimento ${if (d > 0) "de alta" else "de baixa"}" else "movimento curto ainda íntegro") } },
    )
    private val extra: List<Agent> = listOf(Structure(), IndicatorsDesk(), Candles()) + scalpers + oracleScalpers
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
    /** Distance to the stop in price units and what it costs on the smallest lot (0.01): the broker's quote differs from the feed, the distance does not. */
    private fun dist(px: Double, stop: Double, c: AgentContext): String { val d = abs(px - stop)
        return "a ${fmt(d)} do preço; perda de cerca de US$ ${fmt((d + c.instrument.defaultCost) * c.instrument.minLot * c.instrument.contractSize)} por ${c.instrument.minLot} lote" }

    /** Preset message of one scalper for the scalp being followed. Adding a lot is only ever suggested while the scalp is in profit. */
    private fun advise(o: Opinion, c: AgentContext, pos: ScalpPos?, veto: Boolean): Pair<Advice, String> {
        val f = c.f; val i = c.i; val a = c.atr; val cost = c.instrument.defaultCost
        /** Stop for an entry at bar [at]: beyond the extreme of the three candles up to it, with a 0.2 ATR margin. */
        fun raw(d: Int, at: Int, atr: Double): Double { var lv = if (d > 0) Double.MAX_VALUE else -Double.MAX_VALUE
            for (m in maxOf(0, at - 2)..at) lv = if (d > 0) minOf(lv, f.s.l[m]) else maxOf(lv, f.s.h[m]); return lv - d * 0.2 * atr }
        if (pos == null) {
            if (o.dir == 0) return Advice.AGUARDAR to "Aguarde: sem entrada"
            if (o.intensity < 50) return Advice.AGUARDAR to "Aguarde: sinal de ${if (o.dir > 0) "compra" else "venda"} ainda fraco"
            val st = raw(o.dir, i, a)
            // a stop closer than twice the round-trip cost is inside the noise of the spread: no entry call
            return if (veto) Advice.AGUARDAR to "Aguarde: a gestão de risco recomenda não operar agora"
                else if (abs(c.px - st) < 2 * cost) Advice.AGUARDAR to "Aguarde: o stop ficaria dentro do custo do spread"
                else Advice.ENTRAR to "${if (o.dir > 0) "COMPRE" else "VENDA"} agora; stop em ${fmt(st)} (${dist(c.px, st, c)})"
        }
        // The stop only ever tightens: best of the stops since the entry candle, never looser than the first one.
        val age = (c.bar - pos.entryBar).toInt().coerceIn(0, i); var best = raw(pos.dir, i - age, pos.atr0)
        for (k in i - age + 1..i) { val r = raw(pos.dir, k, pos.atr0); if ((r - best) * pos.dir > 0 && (f.close[k] - r) * pos.dir > 0) best = r }
        val stop = "${fmt(best)} (${dist(c.px, best, c)})"; val locked = (best - pos.entry) * pos.dir >= cost     // the stop already protects the first lot
        val gain = (c.px - pos.entry) * pos.dir - cost      // net of the round-trip cost
        return when {
            o.dir == -pos.dir && o.intensity >= 60 -> Advice.SAIR to "SAIA DA OPERAÇÃO: ${o.reading}"
            o.dir == -pos.dir -> Advice.CUIDADO to "Cuidado: ${o.reading}"
            o.dir == pos.dir && gain >= pos.atr0 && o.intensity >= 60 && locked && !veto -> Advice.ADICIONAR to "Pode adicionar mais um lote a favor (a operação está no lucro depois do custo); stop de tudo em $stop"
            gain > 0 -> Advice.STOP to "Coloque o stop em $stop"
            o.dir == 0 -> Advice.CUIDADO to "Cuidado: a operação está negativa e o impulso sumiu"
            else -> Advice.MANTER to "Mantenha; stop em $stop"
        }
    }

    /** Runs the 25 specialists on the context. [signalDuration] is the engine's estimate for the current scalp; [pos] the scalp being followed. */
    fun panel(c: AgentContext, signalDuration: DurationEstimate?, pos: ScalpPos? = null): SpecialistPanel {
        val ops = (1..COUNT).map { id ->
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
                pros, cons, if (dir != 0) st?.second else null, st?.first ?: 0, invalidation(id, dir, c) + listOfNotNull(about[id]), dur, r.veto)
                }.let { all -> val veto = all[RISK - 1].veto; all.map { o -> if (o.id in SCALPERS && o.available) advise(o, c, pos, veto).let { (k, m) -> o.copy(advice = k, message = m) } else o } }
        val voters = ops.filter { it.available && it.id != RISK }
        val net = if (voters.isEmpty()) 0.0 else voters.sumOf { it.dir * it.intensity / 100.0 } / voters.size
        val b = voters.count { it.dir > 0 }; val s = voters.count { it.dir < 0 }
        val overall = if (net >= 0.15 && b > s) 1 else if (net <= -0.15 && s > b) -1 else 0
        val div = voters.filter { overall != 0 && it.dir == -overall && it.intensity >= 40 }.map { "${it.title} vê ${it.stance.lowercase()}: ${it.pros.firstOrNull() ?: it.reading}" }
        val risk = ops[RISK - 1]
        val said = ops.filter { it.advice != null }; val n = said.size
        val need = maxOf(3, n / 4)     // a quarter of the scalpers that spoke, never fewer than three
        fun cnt(a: Advice, d: Int = 0) = said.count { it.advice == a && (d == 0 || it.dir == d) }
        // Safety first: three scalpers saying SAIA outrank any number saying add or hold; entries are counted per direction.
        val head: Triple<String, Advice, Int>? = when {
            n == 0 -> null
            pos != null && cnt(Advice.SAIR) >= need -> Triple("${cnt(Advice.SAIR)} de $n scalpers: SAIA DA OPERAÇÃO", Advice.SAIR, 0)
            pos != null && cnt(Advice.SAIR) + cnt(Advice.CUIDADO) >= need -> Triple("${cnt(Advice.SAIR) + cnt(Advice.CUIDADO)} de $n scalpers: CUIDADO", Advice.CUIDADO, 0)
            pos == null -> { val bu = cnt(Advice.ENTRAR, 1); val se = cnt(Advice.ENTRAR, -1)
                if (bu >= need && bu >= se + 2) Triple("$bu de $n scalpers: COMPRE", Advice.ENTRAR, 1) else if (se >= need && se >= bu + 2) Triple("$se de $n scalpers: VENDA", Advice.ENTRAR, -1)
                else if (bu > 0 && se > 0) Triple("Scalpers divididos: $bu compram, $se vendem. AGUARDE", Advice.AGUARDAR, 0) else Triple("${n - bu - se} de $n scalpers: AGUARDE", Advice.AGUARDAR, 0) }
            else -> said.groupingBy { it.advice!! }.eachCount().maxByOrNull { it.value }!!.let { Triple("${it.value} de $n scalpers: ${it.key.label}", it.key, 0) }
        }
        val why = "$b a favor de compra, $s de venda, ${voters.size - b - s} neutros, ${COUNT - voters.size - 1} sem dados" + (if (risk.veto) "; gestão de risco recomenda não operar" else "")
        return SpecialistPanel(c.instrument.symbol, c.time, ops, overall, net, div, why, signalDuration, if (c.view.total == 0) 0 else 100 * c.view.available / c.view.total,
            head?.first ?: "", head?.second, head?.third ?: 0)
    }
}
