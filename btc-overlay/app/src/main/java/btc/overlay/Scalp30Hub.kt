package btc.overlay

import android.content.Context
import btc.engine.Scalp30View
import java.util.Locale

/** Settings and saved history of mode 3 (Scalp 30s). Kept apart from the other modes' settings; nothing here is a credential. */
class S30Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("scalp30", Context.MODE_PRIVATE)
    /** Mode 3 is the chosen operation mode. */
    var enabled: Boolean get() = p.getBoolean("on", false); set(v) { p.edit().putBoolean("on", v).apply() }
    /** Round-trip cost of one operation in price units (spread + commission at the user's broker), in tenths. The lab used 6.40. */
    var costTenths: Int get() = p.getInt("cost", 64).coerceIn(0, 300); set(v) { p.edit().putInt("cost", v.coerceIn(0, 300)).apply() }
    val cost get() = costTenths / 10.0
    /** Seconds from the alert to the user's tap in the broker's app; each call's result is counted from then. */
    var delaySec: Int get() = p.getInt("delay", 2).coerceIn(0, 6); set(v) { p.edit().putInt("delay", v.coerceIn(0, 6)).apply() }
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) { p.edit().putBoolean("sound", v).apply() }
    var vibrate: Boolean get() = p.getBoolean("vibrate", true); set(v) { p.edit().putBoolean("vibrate", v).apply() }
    /** A third alert when the 30 seconds end. */
    var exitAlert: Boolean get() = p.getBoolean("exit", true); set(v) { p.edit().putBoolean("exit", v).apply() }
    /** Fast-reversal alert on the 1-second feed (all modes, BTCUSDT). */
    var revAlert: Boolean get() = p.getBoolean("rev", true); set(v) { p.edit().putBoolean("rev", v).apply() }
    var floatX: Int get() = p.getInt("fx", 30); set(v) { p.edit().putInt("fx", v).apply() }
    var floatY: Int get() = p.getInt("fy", 260); set(v) { p.edit().putInt("fy", v).apply() }
    var history: String get() = p.getString("history", "") ?: ""; set(v) { p.edit().putString("history", v).apply() }
}

/** In-process state of mode 3 shared by the service (writer) and the screens (readers). Each published view is immutable. */
object S30Hub {
    const val SYMBOL = "BTCUSDT"
    @Volatile var running = false
    @Volatile var view: Scalp30View? = null
    @Volatile var connected = false; @Volatile var note = ""; @Volatile var latencyMs = -1L; @Volatile var reconnects = 0
    @Volatile var service: Scalp30Service? = null
    fun clear() { running = false; view = null; connected = false; note = ""; latencyMs = -1; service = null }

    val BR = Locale("pt", "BR")
    fun pct(x: Double, d: Int = 1) = if (x.isNaN()) "–" else String.format(BR, "%.${d}f%%", x * 100)
    fun sg(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(BR, "%+.${d}f", x)
    fun px(x: Double) = if (x.isNaN()) "–" else String.format(BR, "%,.2f", x)
    fun tier(t: Int) = when (t) { 2 -> "forte"; 1 -> "média"; else -> "fraca" }
    fun arrow(d: Int) = if (d > 0) "▲ COMPRA" else if (d < 0) "▼ VENDA" else "SEM SINAL"
}
