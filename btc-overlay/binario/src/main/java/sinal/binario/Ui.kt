package sinal.binario

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.BinaryView
import java.util.Locale

/** The app's own look: dark slate, amber, green for ACIMA and red for ABAIXO. */
object Ui {
    val BG = Color.parseColor("#0A0D12"); val PANEL = Color.parseColor("#131922"); val LINE = Color.parseColor("#263041")
    val AMBER = Color.parseColor("#F5A623"); val INK = Color.parseColor("#F1F5F9"); val MUTED = Color.parseColor("#9AA7B8"); val DIM = Color.parseColor("#64748B")
    val UP = Color.parseColor("#22C55E"); val DOWN = Color.parseColor("#EF4444"); val WARN = Color.parseColor("#FBBF24")
    val BR = Locale("pt", "BR")
    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD); val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun Context.tv(s: CharSequence, size: Float, color: Int = INK, face: Typeface = REGULAR) = TextView(this).apply { text = s; textSize = size; setTextColor(color); typeface = face; includeFontPadding = false; setLineSpacing(dp(2f), 1f) }
    fun Context.cap(s: String, color: Int = AMBER) = tv(s, 11f, color, BOLD).apply { letterSpacing = 0.12f }
    fun Context.card(stroke: Int = LINE) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(14), dpi(16), dpi(16)); background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(PANEL); setStroke(dpi(1), stroke) } }
    fun Context.lp(top: Int = 0, h: Int = -1) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, if (h < 0) LinearLayout.LayoutParams.WRAP_CONTENT else dpi(h)).apply { topMargin = dpi(top) }
    fun Context.button(label: String, color: Int, filled: Boolean, onClick: () -> Unit) = tv(label, 14f, if (filled) BG else color, BOLD).apply { gravity = Gravity.CENTER; letterSpacing = 0.04f
        background = GradientDrawable().apply { cornerRadius = dp(12f); if (filled) setColor(color) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), color) } }; isClickable = true; setOnClickListener { onClick() } }
    /** Label on the left, value on the right; stacked when the two do not fit one line of a 360 dp screen. */
    fun Context.row(k: String, v: String, color: Int = INK) = LinearLayout(this).apply { val stacked = k.length + v.length > 40; orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        if (stacked) { addView(tv(k, 13f, MUTED)); addView(tv(v, 13f, color, MEDIUM), lp(2)); return@apply }
        addView(tv(k, 13f, MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(tv(v, 13f, color, MEDIUM).apply { fontFeatureSettings = "tnum"; gravity = Gravity.END }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(10) }) }
    fun pct(x: Double, d: Int = 1) = if (x.isNaN()) "–" else String.format(BR, "%.${d}f%%", x * 100)
    fun px(x: Double) = if (x.isNaN()) "–" else String.format(BR, "%.4f", x)
    fun n(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(BR, "%+.${d}f", x)
    fun dirColor(d: Int) = if (d > 0) UP else if (d < 0) DOWN else MUTED
    fun arrow(d: Int) = if (d > 0) "▲ ACIMA" else if (d < 0) "▼ ABAIXO" else "SEM SINAL"
}

/** The user's settings and the saved history. Nothing here is a credential: the app has none. */
class BinPrefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("sinal30", Context.MODE_PRIVATE)
    /** The broker's payout for a win, in percent (the user reads it on the broker's screen). */
    var payout: Int get() = p.getInt("payout", 85).coerceIn(50, 100); set(v) { p.edit().putInt("payout", v.coerceIn(50, 100)).apply() }
    /** Seconds the user takes from the alert to the tap in the broker's app; the result of each signal is counted from then. */
    var delaySec: Int get() = p.getInt("delay", 2).coerceIn(0, 6); set(v) { p.edit().putInt("delay", v.coerceIn(0, 6)).apply() }
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) { p.edit().putBoolean("sound", v).apply() }
    var vibrate: Boolean get() = p.getBoolean("vibrate", true); set(v) { p.edit().putBoolean("vibrate", v).apply() }
    var floating: Boolean get() = p.getBoolean("float", false); set(v) { p.edit().putBoolean("float", v).apply() }
    var floatX: Int get() = p.getInt("fx", 40); set(v) { p.edit().putInt("fx", v).apply() }
    var floatY: Int get() = p.getInt("fy", 300); set(v) { p.edit().putInt("fy", v).apply() }
    var askedNotif: Boolean get() = p.getBoolean("askedNotif", false); set(v) { p.edit().putBoolean("askedNotif", v).apply() }
    var history: String get() = p.getString("history", "") ?: ""; set(v) { p.edit().putString("history", v).apply() }
}

/** In-process state shared by the service (writer) and the screens (readers). Each published view is immutable. */
object BinHub {
    /** [SYMBOL] = where the live price comes from (Binance, best bid and ask); [STATS] = the measured asset whose rule is applied (real EUR/USD ticks). */
    const val SYMBOL = "EURUSDT"; const val ASSET = "EUR/USD"; const val STATS = "EURUSD"
    @Volatile var spread = Double.NaN
    @Volatile var running = false
    @Volatile var view: BinaryView? = null
    @Volatile var connected = false; @Volatile var synced = false; @Volatile var note = ""; @Volatile var latencyMs = -1L; @Volatile var reconnects = 0
    @Volatile var service: SignalService? = null
    fun clear() { running = false; view = null; connected = false; synced = false; note = ""; latencyMs = -1; service = null }
}
