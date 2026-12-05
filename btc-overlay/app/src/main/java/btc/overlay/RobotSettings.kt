package btc.overlay

import android.content.Context
import btc.engine.Box
import btc.engine.Instrument
import btc.engine.Mode
import btc.engine.PerformanceBook
import btc.engine.ProtectionState
import btc.engine.Readiness
import btc.engine.RiskLimits
import btc.engine.SavedPosition
import btc.engine.Venue
import java.io.File

/** Everything the robot persists: choices, risk limits, readiness counters, protection state and agent statistics. */
class RobotSettings(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("btc_robot", Context.MODE_PRIVATE)

    var instrument: Instrument
        get() = Instrument.all.firstOrNull { it.symbol == p.getString("instrument", null) } ?: Instrument.BTCUSDT
        set(v) = p.edit().putString("instrument", v.symbol).apply()
    var mode: Mode
        get() = runCatching { Mode.valueOf(p.getString("mode", "OBSERVADOR")!!) }.getOrDefault(Mode.OBSERVADOR)
        set(v) = p.edit().putString("mode", v.name).apply()
    /** Declared by the user. PAPER never leaves the device. */
    var venue: Venue
        get() = runCatching { Venue.valueOf(p.getString("venue", "PAPER")!!) }.getOrDefault(Venue.PAPER)
        set(v) = p.edit().putString("venue", v.name).apply()
    var closeOnEmergency: Boolean
        get() = p.getBoolean("closeOnEmergency", true)
        set(v) = p.edit().putBoolean("closeOnEmergency", v).apply()
    /** Automatic closes this device completed and confirmed on the MetaTrader screen (conta demo). */
    var autoCloses: Int
        get() = p.getInt("autoCloses", 0)
        set(v) = p.edit().putInt("autoCloses", v).apply()
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()

    /** null until the user saves every limit. */
    var limits: RiskLimits?
        get() = if (!p.getBoolean("limitsSet", false)) null else RiskLimits(
            p.getFloat("riskPerTrade", 0f).toDouble(), p.getFloat("dailyLoss", 0f).toDouble(), p.getInt("maxTrades", 0), p.getInt("maxLosses", 0),
            p.getFloat("maxLots", 0f).toDouble(), p.getFloat("maxSpread", 0f).toDouble(), p.getFloat("maxSlippage", 0f).toDouble(), p.getInt("minSeconds", 0),
            (p.getInt("hourFrom", 0)..p.getInt("hourTo", 23)).toSet(), p.getInt("staleMs", 5000).toLong())
        set(v) {
            if (v == null) { p.edit().putBoolean("limitsSet", false).apply(); return }
            p.edit().putBoolean("limitsSet", true).putFloat("riskPerTrade", v.maxRiskPerTrade.toFloat()).putFloat("dailyLoss", v.maxDailyLoss.toFloat())
                .putInt("maxTrades", v.maxTradesPerDay).putInt("maxLosses", v.maxConsecutiveLosses).putFloat("maxLots", v.maxExposureLots.toFloat())
                .putFloat("maxSpread", v.maxSpread.toFloat()).putFloat("maxSlippage", v.maxSlippage.toFloat()).putInt("minSeconds", v.minSecondsBetweenTrades)
                .putInt("hourFrom", v.allowedHoursUtc.minOrNull() ?: 0).putInt("hourTo", v.allowedHoursUtc.maxOrNull() ?: 23).putInt("staleMs", v.staleMs.toInt()).apply()
        }

    var readiness: Readiness
        get() = Readiness(p.getInt("paperTrades", 0), p.getInt("demoTrades", 0), p.getBoolean("realEnabled", false), p.getBoolean("demoEnabled", false))
        set(v) = p.edit().putInt("paperTrades", v.paperTrades).putInt("demoTrades", v.demoTrades).putBoolean("realEnabled", v.realEnabledByUser).putBoolean("demoEnabled", v.demoEnabledByUser).apply()

    var protection: ProtectionState
        get() = ProtectionState(p.getLong("pDay", -1), p.getFloat("pPnl", 0f).toDouble(), p.getInt("pTrades", 0), p.getInt("pLosses", 0), p.getLong("pLast", 0),
            p.getFloat("pLots", 0f).toDouble(), p.getBoolean("pLoss", false), p.getBoolean("pEmergency", false), p.getString("pSafe", null))      // the safe state survives a restart
        set(v) = p.edit().putLong("pDay", v.day).putFloat("pPnl", v.dayPnl.toFloat()).putInt("pTrades", v.dayTrades).putInt("pLosses", v.consecutiveLosses)
            .putLong("pLast", v.lastTradeAt).putFloat("pLots", v.lastLots.toFloat()).putBoolean("pLoss", v.lastWasLoss).putBoolean("pEmergency", v.emergency).putString("pSafe", v.safeReason).apply()

    private fun dbl(k: String) = Double.fromBits(p.getLong(k, Double.NaN.toRawBits()))
    /**
     * The robot's order or position, so a kill cannot orphan it (null = none). Prices are stored as raw bits (a float
     * loses cents at BTC prices) and written with commit(): the write must be on disk before the tap that follows it.
     */
    var saved: SavedPosition?
        get() {
            val sym = p.getString("oSym", null) ?: return null
            return SavedPosition(sym, runCatching { Venue.valueOf(p.getString("oVenue", "REAL")!!) }.getOrDefault(Venue.REAL), p.getInt("oDir", 0),
                dbl("oLots"), dbl("oEntry"), p.getLong("oTime", 0), p.getLong("oBar", 0), dbl("oStop"), dbl("oTarget"), p.getBoolean("oOk", false))
        }
        set(v) {
            val e = p.edit()
            if (v == null) e.remove("oSym") else e.putString("oSym", v.symbol).putString("oVenue", v.venue.name).putInt("oDir", v.dir)
                .putLong("oLots", v.lots.toRawBits()).putLong("oEntry", v.entry.toRawBits()).putLong("oTime", v.entryTime).putLong("oBar", v.entryBar)
                .putLong("oStop", v.stop.toRawBits()).putLong("oTarget", v.target.toRawBits()).putBoolean("oOk", v.confirmed)
            e.commit()
        }

    /** Privacy bands, in percent of the screen height hidden at the top and at the bottom before any reading. */
    var hideTopPct: Int
        get() = p.getInt("hideTop", 4)
        set(v) = p.edit().putInt("hideTop", v.coerceIn(0, 40)).apply()
    var hideBottomPct: Int
        get() = p.getInt("hideBottom", 0)
        set(v) = p.edit().putInt("hideBottom", v.coerceIn(0, 40)).apply()
    fun zones(w: Int, h: Int): List<Box> = buildList {
        if (hideTopPct > 0) add(Box(0, 0, w, h * hideTopPct / 100)); if (hideBottomPct > 0) add(Box(0, h - h * hideBottomPct / 100, w, h))
    }

    private val perfFile get() = File(ctx.filesDir, "agents.txt")
    fun loadPerformance(): PerformanceBook = runCatching { PerformanceBook.parse(perfFile.readText()) }.getOrDefault(PerformanceBook())
    fun savePerformance(b: PerformanceBook) { runCatching { perfFile.writeText(b.serialize()) } }
}
