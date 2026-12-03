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
            if (g == Group.TENDENCIA || g == Group.MEDIAS) 1.25 else 1.0
        Regime.LATERAL -> if (g == Group.OSCILADORES || g == Group.CANAIS) 1.25 else if (g == Group.TENDENCIA) 0.8 else 1.0
        Regime.ALTA_VOLATILIDADE, Regime.INSTAVEL -> if (g == Group.VOLUME || g == Group.VELAS) 1.2 else 1.0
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

/** Weighted consensus: mean vote per group times regime-adjusted group weight. */
object WeightedConsensus {
    /** Returns (buyShare, sellShare) of total weight, each 0..1. */
    fun shares(f: Features, i: Int, c: EngineConfig, r: Regime): Pair<Double, Double> {
        val buy = DoubleArray(Group.entries.size); val sell = DoubleArray(Group.entries.size)
        for (k in f.votes.indices) { val v = f.votes[k][i]; if (v > 0) buy[f.groupOf[k]]++ else if (v < 0) sell[f.groupOf[k]]++ }
        var wb = 0.0; var ws = 0.0; var wt = 0.0
        for (g in Group.entries) {
            val size = f.groupSize[g.ordinal]; if (size == 0) continue
            val w = (c.groupWeights[g] ?: 0.0) * RegimeEngine.weightMultiplier(r, g)
            wb += w * buy[g.ordinal] / size; ws += w * sell[g.ordinal] / size; wt += w
        }
        return if (wt == 0.0) 0.0 to 0.0 else wb / wt to ws / wt
    }

    /** Number of groups whose mean vote points in [dir]. */
    fun groupsAgreeing(f: Features, i: Int, dir: Int): Int = f.groupMeans(i).count { it * dir > 0.2 }
}

/** ENTRY CONFIRMATION ENGINE: grades a prospective entry in direction [dir] (+1 buy, -1 sell). */
object EntryConfirmation {
    data class Result(val score: Int, val grade: Grade, val groups: Int, val reasons: List<String>)

    fun evaluate(f: Features, i: Int, dir: Int, weightedShare: Double, sideways: Int, c: EngineConfig): Result {
        val reasons = ArrayList<String>()
        val groups = WeightedConsensus.groupsAgreeing(f, i, dir)
        var s = 35.0 * groups / Group.entries.size
        s += 15.0 * clamp((weightedShare - 0.5) / 0.5, 0.0, 1.0)
        val trendOk = f.slope[i] * dir > 0 && (f.close[i] - f.ema50[i]) * dir > 0
        if (trendOk) s += 15 else reasons += "contra a tendência"
        s += 10 * clamp((f.adx[i].orZero() - c.adxLow) / (c.adxStrong - c.adxLow), 0.0, 1.0)
        s += 10 * clamp((f.relVol[i] - 0.8) / 0.7, 0.0, 1.0)
        val atr = f.atr[i]
        val stretch = if (atr > 0) (f.close[i] - f.ema20[i]) * dir / atr else 0.0
        if (stretch > c.stretchHardAtr) { s -= 20; reasons += "preço esticado" }
        else if (stretch > c.stretchSoftAtr) { s -= 10; reasons += "preço um pouco esticado" }
        val level = if (dir > 0) f.swingHigh[i] else f.swingLow[i]
        if (!level.isNaN() && atr > 0) {
            val room = (level - f.close[i]) * dir / atr
            if (room in 0.0..c.srProximityAtr) { s -= 10; reasons += if (dir > 0) "perto da resistência" else "perto do suporte" }
        }
        var fakeAgainst = false; for (k in max(0, i - 5)..i) if (f.fakeout[k] == -dir) fakeAgainst = true
        if (fakeAgainst) { s -= 10; reasons += "rompimento falso recente" }
        if (sideways >= c.sidewaysScoreOn) { s -= 15.0 * sideways / 100; reasons += "mercado lateral" }
        val score = s.toInt().coerceIn(0, 100)
        val grade = when {
            score >= 80 && groups >= 6 && sideways < c.sidewaysScoreOn -> Grade.A_PLUS
            score >= 65 && groups >= 5 -> Grade.A
            score >= 50 -> Grade.B
            else -> Grade.C
        }
        return Result(score, grade, groups, reasons)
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
    fun risk(f: Features, i: Int, pos: PositionInfo, rawTally: Tally, threshold: Double, regime: Regime,
             reversal: Int, c: EngineConfig): Pair<Int, List<String>> {
        val d = pos.dir; val why = ArrayList<String>(); var r = 0.0
        val atr = f.atr[i]; val px = f.close[i]
        val with = if (d > 0) rawTally.buyPct else rawTally.sellPct
        val against = if (d > 0) rawTally.sellPct else rawTally.buyPct
        if (with < 0.6) { r += 20 * clamp((0.6 - with) / 0.6, 0.0, 1.0); if (with < 0.4) why += "perda de força" }
        if (f.rsiDiv[i] == -d || f.macdDiv[i] == -d) { r += 15; why += "divergência contra" }
        val lvl = if (d > 0) f.swingLow[i] else f.swingHigh[i]
        if (!lvl.isNaN() && (px - lvl) * d < 0 && (pos.entryPrice - lvl) * d > 0) { r += 25; why += "estrutura rompida" }
        if (i >= 3 && atr > 0) {
            val adverse = (f.close[i - 3] - px) * d / atr
            if (adverse > 1.5) { r += 15 * clamp((adverse - 1.5) / 1.5 + 0.5, 0.0, 1.0); why += "volatilidade contra" }
        }
        if ((px - f.ema20[i]) * d < 0) { r += 10; why += "perdeu a média de 20" }
        if (f.volTrend[i] < 0.7) { r += 5; why += "volume enfraquecendo" }
        if (against >= 0.5 && against < threshold) { r += 15 * (against - 0.5) / (threshold - 0.5 + 1e-9); why += "reversão em formação" }
        if ((px - pos.stop(atr, c)) * d <= 0) { r += 30; why += "stop técnico atingido" }
        pos.trail(atr, c)?.let { if ((px - it) * d <= 0) { r += 20; why += "trailing stop atingido" } }
        if (regime == Regime.INSTAVEL || regime == Regime.ALTA_VOLATILIDADE) { r += 10; why += regime.label.lowercase() }
        if (reversal >= 50) r += 5
        return min(100.0, r).toInt() to why
    }

    fun level(risk: Int) = when { risk >= 75 -> "Recomendar saída"; risk >= 60 -> "Risco elevado"; risk >= 40 -> "Atenção"; else -> "Normal" }
}
