package btc.engine

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Thresholds of the panel's FAST PROTECTIVE EXIT, all in ATR of the entry candle (the same ATR the trailing rule uses).
 * A threshold of 0 switches its rule off. The values the app uses come from the panel-exit lab ([PanelExitStats]);
 * `btc-overlay/docs/panel-exit-lab.md` says what each one did on data it had not seen.
 */
data class FastExitConfig(
    /** Hard tier: a rule closes the followed operation at once and raises SAIA DA OPERAÇÃO. */
    val exit: Boolean = false,
    /** Warning tier: the same rules at [warnShare] of their thresholds only say that the operation is giving back. */
    val warn: Boolean = true,
    /** Giveback: armed once the best point is at least this many ATR beyond the entry. */
    val mfeAtr: Double = 0.0,
    /** Giveback: exit when the price has returned this share of the distance from the entry to the best point (0 = off). */
    val backShare: Double = 0.0,
    /** Giveback, alternative form: exit when the price is this many ATR behind the best point (0 = off). */
    val backAtr: Double = 0.0,
    /** Adverse speed: exit when the price is this many ATR worse than the best price seen in the last [speedSeconds] (0 = off). */
    val speedAtr: Double = 0.0, val speedSeconds: Int = 60,
    /** Rejection wick: the forming candle made a new best point and the price is now this many ATR behind it (0 = off). */
    val wickAtr: Double = 0.0,
    val warnShare: Double = 0.6,
    /** After a hard exit the same side is not entered again up to this many candles later. */
    val blockBars: Int = 3,
    /** A price older than this is never judged: late data cannot close an operation. */
    val maxAgeMs: Long = 3_000,
) {
    val active get() = (exit || warn) && ((mfeAtr > 0 && (backShare > 0 || backAtr > 0)) || speedAtr > 0 || wickAtr > 0)
}

/** The three rules of the fast exit. */
enum class FastExitRule { DEVOLUCAO, VELOCIDADE, PAVIO }

/** What one price update produced: a hard exit ([hard]) or a warning. Every number comes from prices that were seen. */
class FastExitEvent(val rule: FastExitRule, val hard: Boolean, val text: String, /** Best point of the operation so far. */ val peak: Double,
                    /** Distance from [peak] to [price], in price units. */ val back: Double, val price: Double, val time: Long)

/**
 * Follows ONE open operation price update by price update, independently of the entry logic. It only knows the entry, the
 * ATR of the entry candle and the prices it was shown; it fires its hard exit at most once and is then spent.
 *
 * @param best best price already seen for the operation before this follower existed (an operation restored from history).
 */
class FastExit(val cfg: FastExitConfig, val dir: Int, val entry: Double, val atr: Double, val entryBar: Long, val entryTime: Long = 0, best: Double = entry) {
    /** Best point of the operation: the most favourable price seen since the entry. */
    var peak = if ((best - entry) * dir > 0) best else entry; private set
    var fired = false; private set
    private var bar = Long.MIN_VALUE; private var barStart = peak; private var lastAt = Long.MIN_VALUE
    private val winT = ArrayDeque<Long>(); private val winP = ArrayDeque<Double>()

    /** A best close the engine has committed (candles this follower did not see tick by tick). */
    fun sync(best: Double) { if ((best - peak) * dir > 0) peak = best }

    /**
     * One price update. [hi] and [lo] are the extremes of candle [bar] so far, when all of that candle belongs to the
     * operation; otherwise pass the price itself. [priceAt] is when [price] was received: older than [FastExitConfig.maxAgeMs]
     * and the update is ignored altogether.
     * @return the hard exit (once), a warning while a milder threshold is crossed, or null.
     */
    fun tick(now: Long, bar: Long, price: Double, hi: Double = price, lo: Double = price, priceAt: Long = now): FastExitEvent? {
        if (fired || !cfg.active || atr.isNaN() || atr <= 0 || price.isNaN() || price <= 0) return null
        if (now - priceAt > cfg.maxAgeMs || now < lastAt) return null
        lastAt = now
        if (bar != this.bar) { this.bar = bar; barStart = peak }
        val fav = if (dir > 0) maxOf(hi, price) else minOf(lo, price)
        if (!fav.isNaN() && (fav - peak) * dir > 0) peak = fav
        val mfe = (peak - entry) * dir; val back = (peak - price) * dir
        // the best price among the updates of the last seconds (never an old one: after a silence the window is empty)
        while (winT.isNotEmpty() && now - winT.first() > cfg.speedSeconds * 1000L) { winT.removeFirst(); winP.removeFirst() }
        var ref = Double.NaN; var refAt = now
        for (k in winT.indices) if (ref.isNaN() || (winP[k] - ref) * dir > 0) { ref = winP[k]; refAt = winT[k] }
        winT.addLast(now); winP.addLast(price)
        val speed = if (ref.isNaN()) 0.0 else (ref - price) * dir
        val newBest = (peak - barStart) * dir > 0
        fun rule(k: Double): FastExitRule? = when {
            cfg.wickAtr > 0 && newBest && back >= k * cfg.wickAtr * atr -> FastExitRule.PAVIO
            cfg.mfeAtr > 0 && mfe >= cfg.mfeAtr * atr && ((cfg.backShare > 0 && back >= k * cfg.backShare * mfe) || (cfg.backAtr > 0 && back >= k * cfg.backAtr * atr)) -> FastExitRule.DEVOLUCAO
            cfg.speedAtr > 0 && speed >= k * cfg.speedAtr * atr -> FastExitRule.VELOCIDADE
            else -> null
        }
        val hard = rule(1.0)
        val r = (if (cfg.exit) hard else null) ?: (if (cfg.warn) hard ?: rule(cfg.warnShare) else null) ?: return null
        val isHard = cfg.exit && hard != null; if (isHard) fired = true
        val head = if (isHard) "Saída rápida: " else "Operação devolvendo: "
        val text = head + when (r) {
            FastExitRule.DEVOLUCAO -> (if (isHard) "devolveu " else "") + "${(100 * back / mfe).roundToInt()}% do melhor ponto (${px(peak)})"
            FastExitRule.PAVIO -> "pavio de ${amount(back)} após nova ${if (dir > 0) "máxima" else "mínima"} (${px(peak)})"
            FastExitRule.VELOCIDADE -> "${if (dir > 0) "caiu" else "subiu"} ${amount(speed)} em ${maxOf(1, (now - refAt) / 1000)} s" + (if (isHard) " contra a operação" else "")
        }
        return FastExitEvent(r, isHard, text, peak, if (r == FastExitRule.VELOCIDADE) speed else back, price, now)
    }

    private companion object {
        val BR = Locale("pt", "BR")
        fun px(x: Double) = String.format(BR, if (x >= 10_000) "%,.0f" else "%,.2f", x)
        fun amount(x: Double) = String.format(BR, if (x >= 100) "%,.0f" else "%,.1f", x)
    }
}

/** Glue between the fast exit and the scalping state machine, shared by [ScalpDesk] and the lab so both close an operation the same way. */
object PanelExit {
    /**
     * Closes the followed operation of [st] at [price] because of a fast exit. The ordinary cooldown applies, and the same
     * side stays blocked for [FastExitConfig.blockBars] candles: the consensus that opened the operation has not changed yet,
     * so re-entering on it would be the same operation again. The opposite side is never blocked.
     */
    fun close(st: ScalpStateData, bar: Long, time: Long, price: Double, why: String, inst: Instrument, sc: ScalpConfig, fx: FastExitConfig): Pair<ScalpStateData, ScalpTrade>? {
        val p = st.pos ?: return null
        val t = ScalpTrade(p.dir, p.entryTime, time, p.entry, price, (price - p.entry) * p.dir - inst.defaultCost, (bar - p.entryBar).toInt(), p.quality, why, p.bucket, p.regime, p.setup)
        return ScalpStateData(null, bar, why, bar + sc.cooldownBars, p.dir, bar + fx.blockBars) to t
    }

    /** Hard exit offered for the profile at all: 0 = left out (it lost in the lab), 1 = optional and off, 2 = on by default. */
    fun status(p: ScalpProfile) = PanelExitStats.status[p.name] ?: 0

    /** The lab's thresholds for [p] with the two tiers switched as asked; null = nothing to run (previous behaviour). */
    fun config(p: ScalpProfile, exit: Boolean, warn: Boolean): FastExitConfig? {
        val r = PanelExitStats.rules[p.name] ?: return null
        val hard = exit && status(p) > 0
        if (!hard && !warn) return null
        return FastExitConfig(hard, warn, r[0], r[1], r[2], r[3], PanelExitStats.SPEED_SECONDS, r[4], PanelExitStats.WARN_SHARE, PanelExitStats.BLOCK_BARS).takeIf { it.active }
    }
}
