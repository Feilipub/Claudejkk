package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Stages of a reversal of the move in progress. A stage is a COUNT of independent evidences, never a probability. */
enum class ReversalStage(val label: String, val short: String) {
    NONE("SEM SINAL DE REVERSÃO", "sem sinal"), WATCH("REVERSÃO EM OBSERVAÇÃO", "observação"), DEVELOPING("REVERSÃO EM DESENVOLVIMENTO", "em desenvolvimento"), CONFIRMED("REVERSÃO CONFIRMADA", "confirmada"),
}

/** Stages of an entry signal, from the first reading to the validated command. Presentation of the decision engine's own state. */
enum class SignalStage(val label: String) {
    NONE("SEM SINAL"), EARLY("SINAL INICIAL"), DEVELOPING("SINAL EM FORMAÇÃO"), STRONG("SINAL FORTE"), CONFIRMED("SINAL CONFIRMADO"), INVALIDATED("SINAL INVALIDADO"),
}

/** One evidence of reversal: [key] names its group (correlated readings share a group and count once), [fact] is the observed number. */
class RevEvidence(val key: String, val name: String, val fact: String, val structural: Boolean = false)

/**
 * What the reversal module read at a closed candle. [trend] = side of the leg being questioned (0 = no leg worth the name);
 * [legAtr] its size in ATR; [retrace] how much of it was already given back (0..1). [measured] = what the lab counted for this stage on
 * the test period: [cases, share that went 1 ATR against the leg first, share that went 1 ATR with it first]; null = not measured.
 */
class ReversalRead(val trend: Int, val legAtr: Double, val retrace: Double, val stage: ReversalStage, val evidence: List<RevEvidence>, val measured: DoubleArray?, val base: Double) {
    /** Side the price would take if the reversal happens. */
    val dir get() = -trend
    val count get() = evidence.size
    /** 0..100, share of the evidence groups present. Not a probability. */
    val score get() = (100.0 * min(1.0, count / ReversalIntel.FULL.toDouble())).roundToInt()
    /** A pullback that has not broken anything yet. */
    val pullback get() = stage != ReversalStage.NONE && stage != ReversalStage.CONFIRMED && retrace < 0.382
}

/** Reversal Intelligence: evidences on CLOSED M1 candles only (no repainting), one count per group of correlated readings. */
object ReversalIntel {
    const val WINDOW = 12; const val LEG_ATR = 2.0; const val RECENT = 5; const val WATCH = 2; const val DEVELOPING = 3; const val CONFIRMED = 4; const val FULL = 6
    /** Barrier of the lab's ground truth, in ATR, and the candles it looks ahead. */
    const val BARRIER = 1.0; const val LOOK = 10

    /** The leg in progress at candle [i]: side, size in ATR and the share already given back. Side 0 = none. */
    fun leg(f: Features, i: Int): Triple<Int, Double, Double> {
        val a = f.atr[i]; if (i < WINDOW + 8 || a.isNaN() || a <= 0) return Triple(0, 0.0, 0.0)
        var ih = i; var il = i; for (k in i - WINDOW + 1..i) { if (f.s.h[k] >= f.s.h[ih]) ih = k; if (f.s.l[k] <= f.s.l[il]) il = k }
        val size = f.s.h[ih] - f.s.l[il]; if (size < LEG_ATR * a || ih == il) return Triple(0, 0.0, 0.0)
        val up = ih > il; val last = if (up) ih else il; if (i - last > RECENT) return Triple(0, 0.0, 0.0)
        val back = if (up) (f.s.h[ih] - f.close[i]) / size else (f.close[i] - f.s.l[il]) / size
        if (back > 0.618) return Triple(0, 0.0, 0.0)          // most of the leg is gone: there is nothing left to reverse
        return Triple(if (up) 1 else -1, size / a, back.coerceIn(0.0, 1.0))
    }

    private fun n1(x: Double) = String.format(java.util.Locale("pt", "BR"), "%.1f", x)
    private fun n2(x: Double) = String.format(java.util.Locale("pt", "BR"), "%.2f", x)

    /** The evidences against a leg on side [t] at closed candle [i], at most one per group. */
    fun evidence(f: Features, i: Int, t: Int): List<RevEvidence> {
        val e = ArrayList<RevEvidence>(); if (t == 0 || i < 8) return e
        val s = f.s; val a = f.atr[i]; val c = f.close
        val m0 = f.macdHist[i] * t; val m1 = f.macdHist[i - 1] * t; val m2 = f.macdHist[i - 2] * t
        if (m0 < m1 && m1 < m2) e += RevEvidence("momentum", "Momentum perdendo força", "histograma do MACD caiu 3 candles seguidos a favor do movimento")
        val now3 = (c[i] - c[i - 3]) * t; val prev3 = (c[i - 3] - c[i - 6]) * t
        if (prev3 > 0 && now3 < 0.4 * prev3) e += RevEvidence("decel", "Desaceleração", "últimos 3 candles andaram ${n2(now3 / a)} ATR contra ${n2(prev3 / a)} ATR dos 3 anteriores")
        if (f.rsiDiv[i] == -t || f.macdDiv[i] == -t) e += RevEvidence("div", "Divergência", "preço fez novo extremo e ${if (f.rsiDiv[i] == -t) "o RSI" else "o MACD"} não acompanhou")
        val sw = if (t > 0) f.swingLow[i] else f.swingHigh[i]
        if (!sw.isNaN() && (c[i] - sw) * t < 0) e += RevEvidence("structure", "Estrutura quebrada", "fechou ${if (t > 0) "abaixo do último fundo" else "acima do último topo"} confirmado", true)
        if (f.fakeout[i] == -t) e += RevEvidence("fakeout", "Rompimento falhou", "passou do ${if (t > 0) "topo" else "fundo"} anterior e fechou de volta")
        if (f.rejection[i] == -t || f.rejection[i - 1] == -t) e += RevEvidence("rejection", "Rejeição", "pavio longo contra o movimento")
        val counter = (c[i] - s.o[i]) * t < 0
        if (counter && f.relVol[i] >= 1.5) e += RevEvidence("volume", "Volume contra", "candle contrário com volume ${n1(f.relVol[i])}× a média")
        else if (f.volTrend[i] < 0.7) e += RevEvidence("volume", "Volume secando", "volume dos últimos 5 candles em ${(f.volTrend[i] * 100).roundToInt()}% da média de 20")
        val body = (s.o[i] - c[i]) * t; val two = (s.o[i - 1] - c[i]) * t
        if (body >= 0.8 * a) e += RevEvidence("counter", "Aceleração contrária", "candle contrário de ${n2(body / a)} ATR")
        else if (two >= 1.0 * a && (c[i - 1] - s.o[i - 1]) * t < 0 && counter) e += RevEvidence("counter", "Aceleração contrária", "dois candles contrários somando ${n2(two / a)} ATR")
        var ext = 50.0; for (k in i - 4..i) { val r = f.rsi[k]; if (!r.isNaN()) ext = if (t > 0) max(ext, r) else min(ext, r) }
        if ((if (t > 0) ext >= 70 else ext <= 30) && (f.rsi[i] - f.rsi[i - 1]) * t < 0) e += RevEvidence("exhaust", if (t > 0) "Exaustão compradora" else "Exaustão vendedora", "RSI chegou a ${ext.roundToInt()} e virou")
        val pa = f.atr[i - 1]
        if (!pa.isNaN() && pa > 0 && s.h[i] - s.l[i] >= 1.8 * pa) e += RevEvidence("vol", "Volatilidade em salto", "candle de ${n1((s.h[i] - s.l[i]) / pa)} ATR")
        val lost = (c[i] - f.ema20[i]) * t < 0 && (1..3).any { k -> (c[i - k] - f.ema20[i - k]) * t >= 0 }
        if (lost) e += RevEvidence("level", "Nível perdido", "fechou ${if (t > 0) "abaixo" else "acima"} da média de 20", true)
        return e
    }

    fun stage(ev: List<RevEvidence>): ReversalStage = if (ev.size >= CONFIRMED && ev.any { it.structural }) ReversalStage.CONFIRMED else if (ev.size >= DEVELOPING) ReversalStage.DEVELOPING else if (ev.size >= WATCH) ReversalStage.WATCH else ReversalStage.NONE

    /** Reading at CLOSED candle [i]; null when there is no leg to question. */
    fun read(f: Features, i: Int, symbol: String): ReversalRead? {
        val (t, size, back) = leg(f, i); if (t == 0) return null
        val ev = evidence(f, i, t); val st = stage(ev)
        val m = if (symbol == "BTCUSDT") OracleIntelStats.reversal[st.name] else null
        return ReversalRead(t, size, back, st, ev, m, if (symbol == "BTCUSDT") OracleIntelStats.reversalBase else Double.NaN)
    }

    /** Lab only: what the price did after candle [i] — 1 = went [BARRIER] ATR against the leg first, -1 = with it first, 0 = neither in [LOOK] candles. A candle touching both counts as neither. */
    fun truth(f: Features, i: Int, t: Int): Int { val a = f.atr[i] * BARRIER; val px = f.close[i]
        for (k in i + 1..min(f.n - 1, i + LOOK)) { val adv = if (t > 0) px - f.s.l[k] >= a else f.s.h[k] - px >= a; val fav = if (t > 0) f.s.h[k] - px >= a else px - f.s.l[k] >= a
            if (adv && fav) return 0; if (adv) return 1; if (fav) return -1 }
        return 0 }
}

/**
 * Duration of an operation as a distribution, in M1 candles: among similar past cases that reached the level, 20% took [fast] or less,
 * half took [likely] or less and 80% took [slow] or less. [within] = candles -> share of ALL similar cases that had reached it by then.
 * It is a projection, never a deadline.
 */
class TimeEstimate(val fast: Int, val likely: Int, val slow: Int, val within: List<Pair<Int, Double>>, val samples: Int) {
    val text get() = if (fast == slow) "$fast min" else "$fast a $slow min, provável $likely"
}

/** One target of the Target Engine. [reach] = share of similar past cases that touched it before the stop (NaN = not measured). */
class TargetLevel(val name: String, val role: String, val price: Double, val dist: Double, val distPct: Double, val rr: Double, val reach: Double, val time: TimeEstimate?, val basis: String, val paysCost: Boolean)

/** One scenario of the Prediction Engine. [share] = how often similar past cases ended this way (NaN = not measured). */
class Scenario(val name: String, val dir: Int, val low: Double, val high: Double, val horizon: String, val condition: String, val share: Double, val invalidation: Double)

/** The eight scores, 0..100. Each is a documented formula over normalised variables ([OracleIntel.scores]); none is a probability. */
class OracleScores(val opportunity: Int, val direction: Int, val reversal: Int, val continuation: Int, val exhaustion: Int, val entry: Int, val reliability: Int, val targets: Int)

/** Everything the 4.0 layer adds to the Oráculo's view. Observed facts, measured shares and model scores are kept apart. */
class OracleIntelView(
    val signal: SignalStage, val reversal: ReversalRead?,
    /** T1, T2 (the Oráculo's own target, unchanged) and T3 when it has a basis. Empty = no side or no measured table. */
    val targets: List<TargetLevel>,
    /** Remaining time to T2 for the operation in progress, re-estimated from its age and progress; null = no operation or not measured. */
    val remaining: TimeEstimate?, val remainingReach: Double,
    val scenarios: List<Scenario>,
    /** Why there is no forecast (empty when [scenarios] is not). */
    val noForecast: String,
    val scores: OracleScores,
    /** Observed facts, in words: volatility, momentum, distance to levels. */
    val facts: List<String>,
    /** How the scores were computed, one line each (the audit trail). */
    val audit: List<String>,
)

/** ORÁCULO 4.0 intelligence layer: targets, time, scenarios and scores. It never changes the decision engine; it describes and measures. */
object OracleIntel {
    const val T1_SHARE = 0.6
    /** T3 is shown only in a trending condition and when the lab saw it reached at least this often. */
    const val T3_MIN_REACH = 0.15
    /** Fewer similar cases than this = no forecast. */
    const val MIN_SAMPLES = 300

    private fun cellRow(symbol: String, cell: Int) = if (symbol == "BTCUSDT") OracleIntelStats.cells[cell]?.takeIf { it[0] >= MIN_SAMPLES } else null
    private fun time(r: DoubleArray, at: Int, cum: Int = -1): TimeEstimate? { if (r[at].isNaN() || r[at] <= 0) return null
        return TimeEstimate(r[at].roundToInt().coerceAtLeast(1), r[at + 1].roundToInt().coerceAtLeast(1), r[at + 2].roundToInt().coerceAtLeast(1), if (cum < 0) emptyList() else listOf(2, 3, 5, 10).map { it to r[cum + it - 1] }, r[0].toInt()) }

    /** Distances of the three targets in ATR for a table row of [ScalpStats.oracle] ([samples, q25, q50, q75, ...]): T1 a share of T2, T2 the median excursion, T3 the upper quartile. */
    fun targetAtr(row: DoubleArray) = doubleArrayOf(T1_SHARE * row[2], row[2], max(row[3], 1.5 * row[2]))

    /**
     * The three targets for a move on [dir] from [entry] with stop distance [stopDist] and T2 at [t2Dist] (the Oráculo's own target).
     * [cell] = the market condition's cell and [row] its excursion row; the shares and times come from the lab's table for that cell.
     */
    fun targets(symbol: String, f: Features, i: Int, dir: Int, entry: Double, stopDist: Double, t2Dist: Double, cell: Int, row: DoubleArray?, cost: Double, trending: Boolean): List<TargetLevel> {
        if (dir == 0 || t2Dist <= 0) return emptyList()
        val st = cellRow(symbol, cell); val a = f.atr[i]; val k = if (row != null && row[2] > 0 && a > 0) t2Dist / (row[2] * a) else 1.0
        val d = if (row != null) targetAtr(row).map { it * a * k } else listOf(T1_SHARE * t2Dist, t2Dist, 1.5 * t2Dist)
        val level = if (dir > 0) f.swingHigh[i] else f.swingLow[i]
        fun basis(dist: Double, what: String): String { val p = entry + dir * dist
            val lv = if (level.isNaN() || (level - entry) * dir <= 0) "" else if ((level - p) * dir < 0) "; passa do ${if (dir > 0) "último topo" else "último fundo"} confirmado" else "; antes do ${if (dir > 0) "último topo" else "último fundo"} confirmado"
            return what + lv }
        val out = ArrayList<TargetLevel>()
        fun add(n: String, role: String, dist: Double, reachAt: Int, timeAt: Int, cum: Int, what: String) { out += TargetLevel(n, role, entry + dir * dist, dist, 100 * dist / entry, Oracle.rr(dist, stopDist), st?.get(reachAt) ?: Double.NaN, st?.let { time(it, timeAt, cum) }, basis(dist, what), dist > cost) }
        add("ALVO 1", "proteção ou parcial", d[0], 1, 6, -1, "${(T1_SHARE * 100).roundToInt()}% da distância do alvo principal")
        add("ALVO 2", "alvo principal", d[1], 2, 9, 15, "mediana do quanto o preço andou a favor em situações parecidas")
        if (trending && st != null && st[3] >= T3_MIN_REACH) add("ALVO 3", "extensão", d[2], 3, 12, -1, "quartil superior do movimento a favor, só em tendência")
        return out
    }

    /** Remaining candles to T2 of an operation [bars] old that has covered [progress] of the distance (negative = behind the entry). */
    fun remaining(symbol: String, bars: Int, progress: Double): Pair<TimeEstimate?, Double> {
        if (symbol != "BTCUSDT" || bars < 1) return null to Double.NaN
        val r = OracleIntelStats.remaining[progressKey(bars, progress)]?.takeIf { it[0] >= 100 } ?: return null to Double.NaN
        return time(r, 2) to r[1]
    }
    fun progressKey(bars: Int, progress: Double) = bars.coerceIn(1, 9) * 4 + (if (progress < 0) 0 else if (progress < 0.33) 1 else if (progress < 0.66) 2 else 3)

    /** The three scenarios for a move on [dir]; empty with the reason when the condition has no measured history or no side stands out. */
    fun scenarios(symbol: String, dir: Int, price: Double, atr: Double, targets: List<TargetLevel>, stop: Double, cell: Int, why: (String) -> Unit): List<Scenario> {
        if (dir == 0) { why("sem direção predominante: não há previsão confiável agora"); return emptyList() }
        val st = cellRow(symbol, cell) ?: run { why(if (symbol == "BTCUSDT") "poucos casos parecidos no histórico: sem previsão confiável" else "sem histórico medido para $symbol: sem previsão"); return emptyList() }
        val t2 = targets.firstOrNull { it.name == "ALVO 2" } ?: run { why("sem alvo calculado"); return emptyList() }
        val t = t2.time; val hz = if (t == null) "até ${Oracle.HORIZON} min" else "${t.fast} a ${t.slow} min"
        val side = if (dir > 0) "alta" else "baixa"
        return listOf(
            Scenario("CENÁRIO PRINCIPAL", dir, min(price, t2.price), max(price, t2.price), hz, "seguir em $side sem tocar o stop", st[2], stop),
            Scenario("CENÁRIO ALTERNATIVO", 0, price - 0.5 * atr, price + 0.5 * atr, "até ${Oracle.HORIZON} min", "lateralizar: nem alvo nem stop em ${Oracle.HORIZON} candles", st[5], t2.price),
            Scenario("CENÁRIO DE REVERSÃO", -dir, min(price, stop), max(price, stop), "até ${Oracle.HORIZON} min", "voltar até o stop antes do alvo", st[4], t2.price))
    }

    private fun pct(x: Double) = (100 * x.coerceIn(0.0, 1.0)).roundToInt()

    /**
     * The eight scores. Every input is normalised to 0..1 and the weights are written here; the lab reports how the opportunity score
     * sorted real results ([OracleIntelStats.scoreBands]). A score is an ordering aid, not a chance.
     */
    fun scores(f: Features, i: Int, cons: OracleConsensus?, dir: Int, rev: ReversalRead?, targets: List<TargetLevel>, stopDist: Double, cost: Double, samples: Int, audit: MutableList<String>): OracleScores {
        val a = f.atr[i]; val adx = f.adx[i].let { if (it.isNaN()) 0.0 else it }
        val consN = if (cons == null) 0.0 else min(1.0, abs(cons.score) / 0.8); val adxN = min(1.0, adx / 40.0)
        val direction = pct(0.6 * consN + 0.4 * adxN)
        // the reversal reading only speaks against [dir] when its leg is on that side
        val against = rev != null && dir != 0 && rev.trend == dir
        val reversal = if (rev == null) 0 else rev.score
        val fastN = if (cons == null || dir == 0) 0.0 else ((cons.fast * dir + 1) / 2).coerceIn(0.0, 1.0)
        val continuation = pct((1 - (if (against) reversal / 100.0 else 0.0)) * (0.5 + 0.5 * fastN) * (if (dir == 0) 0.0 else 1.0))
        val rsi = f.rsi[i].let { if (it.isNaN()) 50.0 else it }; val stretch = if (a > 0) abs(f.close[i] - f.ema20[i]) / a else 0.0
        val exhaustion = pct(0.5 * min(1.0, max(0.0, abs(rsi - 50) - 15) / 20.0) + 0.5 * min(1.0, stretch / 3.0))
        val t2 = targets.firstOrNull { it.name == "ALVO 2" }
        val costN = if (t2 == null || t2.dist <= 0) 0.0 else (1 - cost / t2.dist).coerceIn(0.0, 1.0)
        val be = if (t2 == null) Double.NaN else Oracle.breakEven(t2.dist, stopDist, cost)
        val edgeN = if (t2 == null || t2.reach.isNaN() || be.isNaN()) 0.0 else ((t2.reach - be) / 0.10 + 0.5).coerceIn(0.0, 1.0)
        val entry = pct(0.5 * costN + 0.5 * edgeN)
        val reliability = pct(min(1.0, samples / 5000.0) * (1 - min(1.0, OracleIntelStats.calibrationError / 0.10)))
        val t1 = targets.firstOrNull(); val tq = if (t2 == null) 0 else pct(0.5 * (if (t1 != null && t1.paysCost) 1.0 else 0.0) + 0.5 * min(1.0, (if (t2.rr.isNaN()) 0.0 else t2.rr) / 1.5))
        val opportunity = if (dir == 0) 0 else (0.30 * direction + 0.25 * continuation + 0.30 * entry + 0.15 * (100 - exhaustion)).roundToInt()
        audit += "Força direcional $direction = 60% consenso (${pct(consN)}) + 40% ADX (${adx.roundToInt()})"
        audit += "Reversão $reversal = ${rev?.count ?: 0} de ${ReversalIntel.FULL} grupos de evidência" + (if (rev != null && !against && dir != 0) " (contra o outro lado, não contra esta leitura)" else "")
        audit += "Continuidade $continuation = (1 − reversão contra) × momentum rápido a favor (${pct(fastN)})"
        audit += "Exaustão $exhaustion = 50% RSI (${rsi.roundToInt()}) + 50% distância da média de 20 (${String.format(java.util.Locale.US, "%.1f", stretch)} ATR)"
        audit += "Qualidade da entrada $entry = 50% alvo contra custo (${pct(costN)}) + 50% folga do acerto medido sobre o empate (${pct(edgeN)})"
        audit += "Confiabilidade $reliability = casos parecidos ($samples) × erro de calibração do teste (${String.format(java.util.Locale.US, "%.1f", OracleIntelStats.calibrationError * 100)} pp)"
        audit += "Qualidade dos alvos $tq = alvo 1 paga o custo + risco-retorno do alvo 2"
        audit += "Oportunidade $opportunity = 30% direção + 25% continuidade + 30% entrada + 15% (100 − exaustão)"
        return OracleScores(opportunity, direction, reversal, continuation, exhaustion, entry, reliability, tq)
    }

    /** Signal stage from the decision engine's own state. */
    fun signalStage(v: OracleView): SignalStage = when {
        v.state == OracleState.INVALIDADA || v.state == OracleState.BLOQUEADA -> SignalStage.INVALIDATED
        v.op != null -> SignalStage.CONFIRMED
        v.forming != 0 && v.needSeconds > 0 && v.heldSeconds * 2 >= v.needSeconds && v.strength >= 60 -> SignalStage.STRONG
        v.forming != 0 && v.heldSeconds > 0 -> SignalStage.DEVELOPING
        v.forming != 0 || (v.consensus?.let { abs(it.fast) >= 0.2 && it.fastN >= 1 } == true) -> SignalStage.EARLY
        else -> SignalStage.NONE
    }

    /** The whole layer for the view [v] of [symbol], read on the last CLOSED candle [i] of [f]. */
    fun read(symbol: String, f: Features, i: Int, v: OracleView, cfg: EngineConfig): OracleIntelView {
        val o = v.op; val cons = v.consensus; val dir = o?.dir ?: (if (v.forming != 0) v.forming else cons?.dir ?: 0); val a = f.atr[i]
        val bucket = DurationModel.bucket(f, i, cfg); val strong = cons?.strong ?: false
        val table = ScalpStats.oracle[symbol]; val cellA = Oracle.cell(bucket, strong); val cellB = Oracle.cell(bucket, !strong)
        val cell = if ((table?.get(cellA)?.get(0) ?: 0.0) >= Oracle.MIN_SAMPLES) cellA else cellB; val row = table?.get(cell)?.takeIf { it[0] >= Oracle.MIN_SAMPLES }
        val entry = o?.entry ?: v.price; val stopDist = if (o != null) abs(o.entry - o.stop) else Oracle.INVALID_ATR * a
        val t2Dist = if (o != null) abs(o.target - o.entry) else v.projection?.let { abs(it.target - it.price) } ?: (if (row != null) row[2] * a else 0.0)
        val rev = ReversalIntel.read(f, i, symbol)
        val tg = if (a.isNaN() || a <= 0) emptyList() else targets(symbol, f, i, dir, entry, stopDist, t2Dist, cell, row, v.cost, bucket / 4 >= 1)
        var why = ""; val sc = if (a.isNaN() || a <= 0) emptyList<Scenario>().also { why = "volatilidade não medida" } else scenarios(symbol, dir, v.price, a, tg, entry - dir * stopDist, cell) { why = it }
        val (rem, remReach) = if (o != null && t2Dist > 0) remaining(symbol, v.opBars, v.opPnl / t2Dist) else null to Double.NaN
        val audit = ArrayList<String>(); val scores = scores(f, i, cons, dir, rev, tg, stopDist, v.cost, cellRow(symbol, cell)?.get(0)?.toInt() ?: 0, audit)
        val facts = ArrayList<String>()
        if (a > 0) facts += "Volatilidade: candle médio de ${String.format(java.util.Locale("pt", "BR"), "%.2f", a)} (${if (f.atrPct[i] >= 0.5) "acima" else "abaixo"} da mediana recente)"
        facts += "Regime: ${DurationModel.describe(bucket)}"
        if (rev != null) facts += "Perna de ${if (rev.trend > 0) "alta" else "baixa"} de ${String.format(java.util.Locale("pt", "BR"), "%.1f", rev.legAtr)} ATR, ${(rev.retrace * 100).roundToInt()}% devolvida"
        return OracleIntelView(signalStage(v), rev, tg, rem, remReach, sc, why, scores, facts, audit)
    }
}
