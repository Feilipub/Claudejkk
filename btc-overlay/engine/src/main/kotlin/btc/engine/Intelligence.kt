package btc.engine

import kotlin.math.max
import kotlin.math.min

enum class Regime(val label: String) {
    FORTE_ALTA("Forte alta"), ALTA_MODERADA("Alta moderada"), LATERAL("Lateral"),
    BAIXA_MODERADA("Baixa moderada"), FORTE_BAIXA("Forte baixa"),
    ALTA_VOLATILIDADE("Alta volatilidade"), INSTAVEL("Mercado instável"),
}

/** MARKET REGIME ENGINE: classifies bar i using ADX, EMA50 slope, volatility rank and whipsaws. */
object RegimeEngine {
    fun classify(f: Features, i: Int, c: EngineConfig, sidewaysScore: Int): Regime {
        val vol = f.atrPct[i].orZero(); val adx = f.adx[i].orZero(); val slope = f.slope[i]
        return when {
            vol >= c.volHighPct && f.crosses[i] >= c.unstableCrosses -> Regime.INSTAVEL
            vol >= c.volHighPct -> Regime.ALTA_VOLATILIDADE
            sidewaysScore >= c.sidewaysScoreOn || adx < c.adxLow -> Regime.LATERAL
            adx >= c.adxStrong && slope >= c.slopeStrong -> Regime.FORTE_ALTA
            adx >= c.adxStrong && slope <= -c.slopeStrong -> Regime.FORTE_BAIXA
            slope >= 0 -> Regime.ALTA_MODERADA
            else -> Regime.BAIXA_MODERADA
        }
    }

    /** Regime-dependent group weight multipliers (renormalised by the caller). */
    fun weightMultiplier(r: Regime, g: Group): Double = when (r) {
        Regime.FORTE_ALTA, Regime.FORTE_BAIXA, Regime.ALTA_MODERADA, Regime.BAIXA_MODERADA ->
            if (g == Group.TENDENCIA || g == Group.MOMENTUM) 1.25 else if (g == Group.REVERSAO) 0.8 else 1.0
        Regime.LATERAL -> if (g == Group.REVERSAO || g == Group.ESTRUTURA) 1.25 else if (g == Group.TENDENCIA) 0.8 else 1.0
        Regime.ALTA_VOLATILIDADE, Regime.INSTAVEL -> if (g == Group.VOLUME || g == Group.FLUXO || g == Group.CANDLES) 1.2 else 1.0
    }
}

/** SIDEWAYS MARKET DETECTOR: 0..100, higher = more range-bound. */
object SidewaysDetector {
    fun score(f: Features, i: Int, c: EngineConfig): Int {
        var s = 0.0
        val adx = f.adx[i].orZero()
        if (adx < c.adxLow + 6) s += 30 * clamp((c.adxLow + 6 - adx) / 10.0, 0.0, 1.0)
        val bbw = f.bbwPct[i]; if (!bbw.isNaN() && bbw < 0.30) s += 25 * (0.30 - bbw) / 0.30
        s += 25 * clamp((f.crosses[i] - 2) / 4.0, 0.0, 1.0)
        var fake = false; for (k in max(0, i - 9)..i) if (f.fakeout[k] != 0) fake = true
        if (fake) s += 20
        return s.toInt().coerceIn(0, 100)
    }
}

/** Snapshot of the 86-indicator consensus at one bar. Shares are 0..1; means are -1..1 (NaN = group/source without data). */
class ConsensusView(
    val buy: Int, val sell: Int, val neutral: Int, val unavailable: Int,
    val weightedBuy: Double, val weightedSell: Double,
    val groupMean: DoubleArray, val groupAvail: IntArray, val groupTotal: IntArray,
    val sourceMean: DoubleArray,
    /** Groups pointing clearly against the dominant direction. */
    val conflicts: List<Group>,
    /** Share of available indicators whose vote did not change over the last 3 bars. */
    val stability: Double,
    /** 0..100 quality of the consensus, independent of the agreement percentage. */
    val quality: Int,
    /** Effective weight of every indicator in the weighted consensus (sums to 1; 0 = not counted). */
    val weights: DoubleArray,
) {
    val available get() = buy + sell + neutral
    val total get() = available + unavailable
    /** Raw shares over the available indicators (neutral votes count against both sides). */
    val rawBuy get() = if (available == 0) 0.0 else buy.toDouble() / available
    val rawSell get() = if (available == 0) 0.0 else sell.toDouble() / available
    /** Agreement among the indicators that took a side. */
    val agreeBuy get() = if (buy + sell == 0) 0.0 else buy.toDouble() / (buy + sell)
    val agreeSell get() = if (buy + sell == 0) 0.0 else sell.toDouble() / (buy + sell)
    val dominant get() = if (weightedBuy > weightedSell) 1 else if (weightedSell > weightedBuy) -1 else 0
    fun groupMean(g: Group) = groupMean[g.ordinal]
    /** Mean of the group in direction [dir], 0 when the group has no data. */
    fun toward(g: Group, dir: Int) = groupMean[g.ordinal].orZero() * dir
    fun has(g: Group) = groupAvail[g.ordinal] > 0
}

/**
 * 86 INDICATOR CONSENSUS ENGINE. Each indicator votes +1/-1/0; correlated indicators (same
 * [Clusters] entry) are averaged into one vote; each group contributes the mean of its clusters
 * times its regime-adjusted weight; groups without data are left out and the weights renormalised.
 */
object ConsensusEngine {
    fun view(f: Features, i: Int, c: EngineConfig, r: Regime): ConsensusView {
        val ng = Group.entries.size; val ns = Source.entries.size; val nk = f.votes.size
        var buy = 0; var sell = 0; var neutral = 0; var un = 0; var stable = 0
        val cSum = DoubleArray(f.clusterCount); val cCnt = IntArray(f.clusterCount); val cGroup = IntArray(f.clusterCount)
        val gSum = DoubleArray(ng); val gAvail = IntArray(ng); val gTotal = IntArray(ng)
        val sSum = DoubleArray(ns); val sCnt = IntArray(ns)
        for (k in 0 until nk) {
            val g = f.groupOf[k]; gTotal[g]++
            if (!f.avail[k][i]) { un++; continue }
            val v = f.votes[k][i].toInt()
            if (v > 0) buy++ else if (v < 0) sell++ else neutral++
            val cl = f.clusterOf[k]; cSum[cl] += v; cCnt[cl]++; cGroup[cl] = g
            gSum[g] += v; gAvail[g]++; sSum[f.sourceOf[k]] += v; sCnt[f.sourceOf[k]]++
            if (i >= 2 && f.votes[k][i - 1].toInt() == v && f.votes[k][i - 2].toInt() == v) stable++
        }
        val gBuy = DoubleArray(ng); val gSell = DoubleArray(ng); val gClusters = IntArray(ng)
        for (cl in 0 until f.clusterCount) {
            if (cCnt[cl] == 0) continue
            val m = cSum[cl] / cCnt[cl]; val g = cGroup[cl]; gClusters[g]++
            if (m > 0) gBuy[g] += m else gSell[g] -= m
        }
        var wb = 0.0; var ws = 0.0; var wt = 0.0; var wAll = 0.0; val gW = DoubleArray(ng)
        for (g in Group.entries) {
            val w = (c.groupWeights[g] ?: 0.0) * RegimeEngine.weightMultiplier(r, g)
            if (gTotal[g.ordinal] > 0) wAll += w
            if (gClusters[g.ordinal] == 0) continue
            gW[g.ordinal] = w; wt += w
            wb += w * gBuy[g.ordinal] / gClusters[g.ordinal]; ws += w * gSell[g.ordinal] / gClusters[g.ordinal]
        }
        if (wt > 0) { wb /= wt; ws /= wt }
        val weights = DoubleArray(nk) { k ->
            if (!f.avail[k][i] || wt == 0.0) 0.0 else gW[f.groupOf[k]] / wt / gClusters[f.groupOf[k]] / cCnt[f.clusterOf[k]]
        }
        val gMean = DoubleArray(ng) { if (gAvail[it] == 0) Double.NaN else gSum[it] / gAvail[it] }
        val sMean = DoubleArray(ns) { if (sCnt[it] == 0) Double.NaN else sSum[it] / sCnt[it] }
        val dir = if (wb > ws) 1 else if (ws > wb) -1 else 0
        val conflicts = Group.entries.filter { gAvail[it.ordinal] > 0 && gMean[it.ordinal] * dir < -0.2 }
        val available = buy + sell + neutral
        val stability = if (available == 0) 0.0 else stable.toDouble() / available
        // quality: how trustworthy the reading is (coverage, independent sources, stability, participation, conflicts)
        val groupsWithData = gAvail.count { it > 0 }
        val srcAvail = sCnt.count { it > 0 }; val srcAgree = (0 until ns).count { sCnt[it] > 0 && sMean[it] * dir > 0.1 }
        var q = 0.0
        q += 20.0 * (if (wAll == 0.0) 0.0 else wt / wAll)
        q += 25.0 * (if (srcAvail == 0) 0.0 else srcAgree.toDouble() / srcAvail)
        q += 20.0 * stability
        q += 15.0 * (if (available == 0) 0.0 else min(1.0, (buy + sell).toDouble() / available / 0.6))
        q += 20.0 * (if (groupsWithData == 0) 0.0 else 1.0 - conflicts.size.toDouble() / groupsWithData)
        return ConsensusView(buy, sell, neutral, un, wb, ws, gMean, gAvail, gTotal, sMean, conflicts, stability,
            q.toInt().coerceIn(0, 100), weights)
    }
}

/** One of the ten simultaneous entry checks. [ok] is null when the data needed is unavailable (not assessed). */
data class Check(val name: String, val ok: Boolean?, val note: String = "")

/**
 * ULTRA ENTRY PRECISION ENGINE: ten checks evaluated together for a prospective entry in
 * direction [dir] (+1 buy, -1 sell). The grade comes from how many assessed checks fail.
 */
object EntryConfirmation {
    data class Result(val score: Int, val grade: Grade, val passed: Int, val assessed: Int, val checks: List<Check>, val reasons: List<String>) {
        /** Entry after the move already ran (used by the backtest's "late entries" metric). */
        var late: Boolean = false
    }

    fun evaluate(f: Features, i: Int, dir: Int, v: ConsensusView, sideways: Int, regime: Regime, c: EngineConfig): Result {
        val atr = f.atr[i]; val px = f.close[i]; val checks = ArrayList<Check>(10)
        fun add(name: String, ok: Boolean?, note: String) { checks += Check(name, ok, if (ok == false) note else "") }

        // 1 direção
        val trendOk = f.slope[i] * dir > 0 && (px - f.ema50[i]) * dir > 0
        add("Direção", if (!v.has(Group.TENDENCIA)) null else v.toward(Group.TENDENCIA, dir) > 0.2 && trendOk, "contra a tendência")
        // 2 momentum
        add("Momentum", if (!v.has(Group.MOMENTUM)) null else v.toward(Group.MOMENTUM, dir) > 0.2, "momentum fraco")
        // 3 volume
        add("Volume", if (!v.has(Group.VOLUME)) null else f.relVol[i] >= 0.8 && v.toward(Group.VOLUME, dir) >= 0.0, "volume não confirma")
        // 4 fluxo de ordens (agressão real)
        val taker = if (f.s.takerBuy[i].isNaN() || f.s.v[i] == 0.0) Double.NaN else f.s.delta[i] / f.s.v[i]
        add("Fluxo de ordens", if (!v.has(Group.FLUXO) || taker.isNaN()) null else v.toward(Group.FLUXO, dir) >= 0.0 && taker * dir > -0.15, "contra o fluxo agressivo")
        // 5 estrutura
        val level = if (dir > 0) f.swingHigh[i] else f.swingLow[i]
        val room = if (level.isNaN() || atr.isNaN() || atr == 0.0) Double.NaN else (level - px) * dir / atr
        val nearLevel = !room.isNaN() && room in 0.0..c.srProximityAtr
        add("Estrutura", f.structure[i] != -dir && !nearLevel && v.toward(Group.ESTRUTURA, dir) >= 0.0,
            if (nearLevel) (if (dir > 0) "perto da resistência" else "perto do suporte") else "estrutura contra")
        // 6 volatilidade
        val vol = f.atrPct[i]
        add("Volatilidade", if (vol.isNaN()) null else vol >= 0.10 && vol < c.volHighPct && regime != Regime.INSTAVEL,
            if (!vol.isNaN() && vol < 0.10) "volatilidade baixa demais" else "volatilidade instável")
        // 7 liquidez (livro de ofertas real)
        val sz = f.spreadZ[i]
        add("Liquidez", if (!v.has(Group.LIVRO)) null else v.toward(Group.LIVRO, dir) >= 0.0 && (sz.isNaN() || sz < 2.0), "livro de ofertas contra")
        // 8 confirmação de candle
        add("Candle", if (!v.has(Group.CANDLES)) null else v.toward(Group.CANDLES, dir) > 0.0 && f.rejection[i] != -dir, "candle não confirma")
        // 9 risco de falso rompimento
        var fakeAgainst = false; for (k in max(0, i - 5)..i) if (f.fakeout[k] == -dir) fakeAgainst = true
        val trap = f.voteOf(f.idx("Rompimento Falho"), i) == -dir || f.voteOf(f.idx("Swing Failure"), i) == -dir
        add("Falso rompimento", !fakeAgainst && !trap && sideways < c.sidewaysScoreOn,
            if (sideways >= c.sidewaysScoreOn) "mercado lateral" else "rompimento falso recente")
        // 10 condições de entrada: não tardia, não esticada, não exausta, leitura estável
        val stretch = if (atr > 0) (px - f.ema20[i]) * dir / atr else 0.0
        val late = f.move5[i] * dir > c.lateMoveAtr
        val exhausted = f.runLen[i] * dir >= 5 || v.toward(Group.REVERSAO, dir) < -0.4
        val unstable = v.stability < c.minStability
        add("Condições de entrada", !(stretch > c.stretchSoftAtr || late || exhausted || unstable),
            when { late -> "entrada tardia"; stretch > c.stretchSoftAtr -> "preço esticado"; exhausted -> "movimento exausto"; else -> "oscilação momentânea" })

        val assessed = checks.count { it.ok != null }; val passed = checks.count { it.ok == true }; val fails = assessed - passed
        val score = if (assessed == 0) 0 else 100 * passed / assessed
        val grade = when {
            fails == 0 && assessed >= 7 -> Grade.A_PLUS
            fails <= 1 && assessed >= 6 -> Grade.A
            fails <= 3 -> Grade.B
            else -> Grade.C
        }
        return Result(score, grade, passed, assessed, checks, checks.filter { it.ok == false }.map { it.note }).also { it.late = late }
    }
}

/** REVERSAL INTELLIGENCE: 0..100 evidence that the move in direction [dir] is turning. */
object ReversalIntelligence {
    fun score(f: Features, i: Int, dir: Int): Pair<Int, List<String>> {
        val why = ArrayList<String>(); var s = 0
        if (f.rsiDiv[i] == -dir) { s += 20; why += "divergência RSI" }
        if (f.macdDiv[i] == -dir) { s += 20; why += "divergência MACD" }
        val lvl = if (dir > 0) f.swingLow[i] else f.swingHigh[i]
        if (!lvl.isNaN() && (f.close[i] - lvl) * dir < 0) { s += 20; why += "estrutura rompida" }
        if (f.structure[i] == -dir) { s += 10; why += "topos/fundos invertidos" }
        if (f.rejection[i] == -dir) { s += 15; why += "rejeição de preço" }
        if (f.fakeout[i] == -dir) { s += 15; why += "rompimento falso" }
        if (f.relVol[i] > 2.0 && (f.close[i] - f.s.o[i]) * dir < 0) { s += 10; why += "volume forte contra" }
        if (i > 0 && f.macdHist[i] * dir < 0 && f.macdHist[i - 1] * dir >= 0) { s += 10; why += "cruzamento de momentum" }
        return min(100, s) to why
    }
}

/** POSITION MANAGEMENT ENGINE: simulated metrics of the open virtual position. */
data class PositionInfo(
    val dir: Int, val entryPrice: Double, val entryTime: Long, val entryIndex: Long,
    val grade: Grade, val regime: Regime,
    val best: Double, val worst: Double,
    val late: Boolean = false,
) {
    fun pnl(price: Double, cost: Double) = (price - entryPrice) * dir - cost
    fun pct(price: Double) = (price - entryPrice) * dir / entryPrice * 100
    fun mfe() = (best - entryPrice) * dir
    fun mae() = (entryPrice - worst) * dir
    fun stop(atr: Double, c: EngineConfig) = entryPrice - dir * c.stopAtr * atr
    /** Trailing stop, active only after the trade moved [EngineConfig.trailActivateAtr] ATR in favour. */
    fun trail(atr: Double, c: EngineConfig): Double? =
        if (mfe() >= c.trailActivateAtr * atr) best - dir * c.trailAtr * atr else null
}

/** EXIT INTELLIGENCE ENGINE: position-relative risk 0..100 and its reasons. */
object ExitIntelligence {
    fun risk(f: Features, i: Int, pos: PositionInfo, v: ConsensusView, threshold: Double, regime: Regime,
             reversal: Int, bar: Long, c: EngineConfig): Pair<Int, List<String>> {
        val d = pos.dir; val why = ArrayList<String>(); var r = 0.0
        val atr = f.atr[i]; val px = f.close[i]
        val with = if (d > 0) v.weightedBuy else v.weightedSell
        val against = if (d > 0) v.weightedSell else v.weightedBuy
        if (with < 0.4) { r += 20 * clamp((0.4 - with) / 0.4, 0.0, 1.0); if (with < 0.2) why += "perda de força" }
        // 3.0: real aggression, order book and liquidations against the position
        if (v.has(Group.FLUXO) && v.toward(Group.FLUXO, d) < -0.3) { r += 10; why += "fluxo agressivo contra" }
        if (v.has(Group.LIVRO) && v.toward(Group.LIVRO, d) < -0.3) { r += 8; why += "livro de ofertas contra" }
        if (f.voteOf(f.idx("Fluxo de Liquidações"), i) == -d) { r += 7; why += "liquidações contra" }
        if (bar - pos.entryIndex >= 3 && atr > 0 && pos.mfe() < 0.3 * atr) { r += 8; why += "falha de continuidade" }
        if (f.rsiDiv[i] == -d || f.macdDiv[i] == -d) { r += 15; why += "divergência contra" }
        val lvl = if (d > 0) f.swingLow[i] else f.swingHigh[i]
        if (!lvl.isNaN() && (px - lvl) * d < 0 && (pos.entryPrice - lvl) * d > 0) { r += 25; why += "estrutura rompida" }
        if (i >= 3 && atr > 0) {
            val adverse = (f.close[i - 3] - px) * d / atr
            if (adverse > 1.5) { r += 15 * clamp((adverse - 1.5) / 1.5 + 0.5, 0.0, 1.0); why += "volatilidade contra" }
        }
        if ((px - f.ema20[i]) * d < 0) { r += 10; why += "perdeu a média de 20" }
        if (f.volTrend[i] < 0.7) { r += 5; why += "volume enfraquecendo" }
        val half = threshold / 2
        if (against >= half && against < threshold) { r += 15 * (against - half) / (threshold - half + 1e-9); why += "reversão em formação" }
        if ((px - pos.stop(atr, c)) * d <= 0) { r += 30; why += "stop técnico atingido" }
        pos.trail(atr, c)?.let { if ((px - it) * d <= 0) { r += 20; why += "trailing stop atingido" } }
        if (regime == Regime.INSTAVEL || regime == Regime.ALTA_VOLATILIDADE) { r += 10; why += regime.label.lowercase() }
        if (reversal >= 50) r += 5
        return min(100.0, r).toInt() to why
    }

    fun level(risk: Int) = when { risk >= 75 -> "Recomendar saída"; risk >= 60 -> "Risco elevado"; risk >= 40 -> "Atenção"; else -> "Normal" }
}
