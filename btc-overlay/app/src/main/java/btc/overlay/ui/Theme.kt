package btc.overlay.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface

/** Visual tokens shared by the overlay and the setup screen. */
object Theme {
    val BG = Color.parseColor("#0D0221")          // app background: Miami night (the screens put a photograph under it)
    val SURFACE = Color.parseColor("#EB120B0D")   // glass card (92% alpha)
    val CARD = Color.parseColor("#D9150A28")       // card: night glass over the photograph
    val STROKE = Color.parseColor("#6B2F78")          // dim neon line
    val TEXT = Color.parseColor("#FAF5E6")
    val MUTED = Color.parseColor("#C9BBDD")
    val BUY = Color.parseColor("#22C55E")
    val BUY_SOFT = Color.parseColor("#3322C55E")
    val SELL = Color.parseColor("#EF4444")
    val SELL_SOFT = Color.parseColor("#33EF4444")
    val IDLE = Color.parseColor("#7A6E5C")
    val EXIT = Color.parseColor("#F97316")        // SAIA DA OPERAÇÃO
    val REVERSAL = Color.parseColor("#EAB308")    // POSSÍVEL REVERSÃO
    val WAIT = Color.parseColor("#CBD5E1")        // AGUARDANDO
    val ACCENT = Color.parseColor("#D4AF37")      // gold

    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    /** Tabular figures so prices and counters don't jitter while updating. */
    const val TNUM = "tnum"

    fun colorOf(d: btc.engine.Display) = when (d) {
        btc.engine.Display.COMPRA -> BUY; btc.engine.Display.VENDA -> SELL; btc.engine.Display.SAIA -> EXIT
        btc.engine.Display.REVERSAO -> REVERSAL; btc.engine.Display.AGUARDANDO -> IDLE
    }

    /** Risk 0..100 colour: normal, atenção, elevado, saída. */
    fun riskColor(r: Int) = when { r >= 75 -> SELL; r >= 60 -> EXIT; r >= 40 -> REVERSAL; else -> BUY }

    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
}
