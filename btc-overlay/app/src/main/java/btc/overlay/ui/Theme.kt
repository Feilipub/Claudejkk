package btc.overlay.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface

/** Visual tokens shared by the overlay and the setup screen. */
object Theme {
    val BG = Color.parseColor("#0B1220")          // app background
    val SURFACE = Color.parseColor("#EB0F172A")   // glass card (92% alpha)
    val CARD = Color.parseColor("#111A2E")
    val STROKE = Color.parseColor("#1E293B")
    val TEXT = Color.parseColor("#F8FAFC")
    val MUTED = Color.parseColor("#94A3B8")
    val BUY = Color.parseColor("#22C55E")
    val BUY_SOFT = Color.parseColor("#3322C55E")
    val SELL = Color.parseColor("#EF4444")
    val SELL_SOFT = Color.parseColor("#33EF4444")
    val IDLE = Color.parseColor("#64748B")
    val ACCENT = Color.parseColor("#F7931A")      // bitcoin orange

    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    /** Tabular figures so prices and counters don't jitter while updating. */
    const val TNUM = "tnum"

    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
}
