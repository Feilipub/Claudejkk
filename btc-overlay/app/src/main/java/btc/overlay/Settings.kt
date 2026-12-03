package btc.overlay

import android.content.Context
import btc.engine.EngineConfig
import btc.engine.Grade

/** User-tunable values persisted in SharedPreferences. Defaults come from the validated [EngineConfig]. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("btc_overlay", Context.MODE_PRIVATE)
    private val d = EngineConfig()

    var threshold: Double
        get() = p.getFloat("threshold3", d.threshold.toFloat()).toDouble()
        set(v) = p.edit().putFloat("threshold3", v.toFloat()).apply()

    var minGrade: Grade
        get() = runCatching { Grade.valueOf(p.getString("minGrade", d.minGrade.name)!!) }.getOrDefault(d.minGrade)
        set(v) = p.edit().putString("minGrade", v.name).apply()

    /** Close the virtual position when SAIA DA OPERAÇÃO fires (validated default: advisory only). */
    var exitClosesPosition: Boolean
        get() = p.getBoolean("exitCloses", d.exitEnabled)
        set(v) = p.edit().putBoolean("exitCloses", v).apply()

    /** true = decide on every tick of the forming candle; false = only on closed candles. */
    var liveTicks: Boolean
        get() = p.getBoolean("live", false)
        set(v) = p.edit().putBoolean("live", v).apply()

    var vibrate: Boolean
        get() = p.getBoolean("vibrate", true)
        set(v) = p.edit().putBoolean("vibrate", v).apply()

    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()

    /** Let the live-only sources (order book, open interest, liquidations, mark premium) vote. */
    var useLiveOnly: Boolean
        get() = p.getBoolean("useLiveOnly", d.useLiveOnly)
        set(v) = p.edit().putBoolean("useLiveOnly", v).apply()

    val symbol: String get() = p.getString("symbol", "BTCUSDT")!!

    fun engineConfig() = d.copy(threshold = threshold, minGrade = minGrade, exitEnabled = exitClosesPosition, useLiveOnly = useLiveOnly)

    /** Rollback to the validated production values. */
    fun resetToValidated() = p.edit().remove("threshold3").remove("useLiveOnly").remove("minGrade").remove("exitCloses").remove("live").apply()
}
