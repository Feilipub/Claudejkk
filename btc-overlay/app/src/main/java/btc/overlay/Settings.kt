package btc.overlay

import android.content.Context

/** User-tunable values, persisted in SharedPreferences (data-driven, not hardcoded). */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("btc_overlay", Context.MODE_PRIVATE)

    /** Share of indicators (0..1) that must agree before the signal flips. */
    var threshold: Double
        get() = p.getFloat("threshold", 0.80f).toDouble()
        set(v) = p.edit().putFloat("threshold", v.toFloat()).apply()

    /** true = decide on every tick of the forming candle; false = only on closed candles. */
    var liveTicks: Boolean
        get() = p.getBoolean("live", false)
        set(v) = p.edit().putBoolean("live", v).apply()

    var symbol: String
        get() = p.getString("symbol", "BTCUSDT")!!
        set(v) = p.edit().putString("symbol", v).apply()
}
