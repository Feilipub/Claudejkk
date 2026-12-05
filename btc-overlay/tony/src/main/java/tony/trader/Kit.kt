package tony.trader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.Candle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Tony's own visual language: black terminal, gold, red and white. Nothing is shared with any other app's screens. */
object Kit {
    val BLACK = Color.parseColor("#070604"); val PANEL = Color.parseColor("#14110B"); val LINE = Color.parseColor("#3A3018")
    val GOLD = Color.parseColor("#E8C15A"); val GOLD_DIM = Color.parseColor("#8A7333"); val RED = Color.parseColor("#C8102E"); val INK = Color.parseColor("#F6F1E4"); val MUTED = Color.parseColor("#B9AE96")
    val BUY = Color.parseColor("#22C55E"); val SELL = Color.parseColor("#EF4444"); val WARN = Color.parseColor("#FBBF24")
    val BR = Locale("pt", "BR")
    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD); val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    /** Off-device image checks only: a folder to read the assets from when there is no packaged APK. Never set on a phone. */
    private val DIR: String? = System.getProperty("tony.assets")
    private val fonts = HashMap<String, Typeface>(); private var photo: Bitmap? = null; private var photoTried = false
    private fun font(ctx: Context, file: String, fb: Typeface) = synchronized(fonts) { fonts.getOrPut(file) { runCatching { val d = DIR; if (d != null) Typeface.createFromFile(java.io.File(d, "fonts/$file")) else Typeface.createFromAsset(ctx.applicationContext.assets, "fonts/$file") }.getOrDefault(fb) } }
    fun deco(ctx: Context) = font(ctx, "Righteous-Regular.ttf", BOLD)
    fun script(ctx: Context) = font(ctx, "MrDafoe-Regular.ttf", Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC))
    fun avatarPhoto(ctx: Context): Bitmap? = synchronized(fonts) { if (!photoTried) { photoTried = true; photo = runCatching { (DIR?.let { java.io.File(it, "tony/tony_neon.jpg").inputStream() } ?: ctx.applicationContext.assets.open("tony/tony_neon.jpg")).use { BitmapFactory.decodeStream(it) } }.getOrNull() }; photo }

    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun a(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    fun Context.tv(s: CharSequence, size: Float, color: Int = INK, face: Typeface = REGULAR) = TextView(this).apply { text = s; textSize = size; setTextColor(color); typeface = face; includeFontPadding = false; setLineSpacing(dp(2f), 1f) }
    fun Context.cap(s: String, color: Int = GOLD) = tv(s, 11f, color, BOLD).apply { letterSpacing = 0.14f }
    fun Context.card(stroke: Int = LINE) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(16), dpi(14), dpi(16), dpi(16)); background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(PANEL); setStroke(dpi(1), stroke) } }
    fun Context.lp(top: Int = 0, h: Int = -1) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, if (h < 0) LinearLayout.LayoutParams.WRAP_CONTENT else dpi(h)).apply { topMargin = dpi(top) }
    fun Context.button(label: String, color: Int, filled: Boolean, onClick: () -> Unit) = tv(label, 14f, if (filled) BLACK else color, BOLD).apply { gravity = Gravity.CENTER; letterSpacing = 0.04f
        background = GradientDrawable().apply { cornerRadius = dp(12f); if (filled) setColor(color) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), color) } }; isClickable = true; setOnClickListener { onClick() } }
    fun Context.segmented(labels: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout { val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; val views = ArrayList<TextView>()
        fun paint(sel: Int) = views.forEachIndexed { i, v -> v.setTextColor(if (i == sel) BLACK else INK); (v.background as GradientDrawable).apply { setColor(if (i == sel) GOLD else Color.TRANSPARENT); setStroke(dpi(1), if (i == sel) GOLD else LINE) } }
        labels.forEachIndexed { i, l -> val v = tv(l, 13f, INK, BOLD).apply { gravity = Gravity.CENTER; maxLines = 1; background = GradientDrawable().apply { cornerRadius = dp(10f) }; isClickable = true; setOnClickListener { paint(i); onPick(i) } }
            views += v; row.addView(v, LinearLayout.LayoutParams(0, dpi(38), 1f).apply { if (i > 0) marginStart = dpi(6) }) }
        paint(selected); return row }
    /** Label on the left, value on the right. */
    fun Context.row(k: String, v: String, color: Int = INK) = LinearLayout(this).apply { val stacked = k.length + v.length > 42; orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        if (stacked) { addView(tv(k, 13f, MUTED)); addView(tv(v, 13f, color, MEDIUM), lp(2)); return@apply }
        addView(tv(k, 13f, MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(tv(v, 13f, color, MEDIUM).apply { fontFeatureSettings = "tnum"; gravity = Gravity.END }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(10) }) }
    fun px(x: Double, btc: Boolean) = if (x.isNaN() || x.isInfinite()) "–" else String.format(BR, if (btc) "%,.0f" else "%,.2f", x)
    fun sg(x: Double, d: Int = 2) = if (x.isNaN() || x.isInfinite()) "–" else String.format(BR, "%+,.${d}f", x)
    fun n(x: Double, d: Int = 2) = if (x.isNaN() || x.isInfinite()) "–" else String.format(BR, "%,.${d}f", x)
    fun pct(x: Double) = if (x.isNaN()) "–" else String.format(BR, "%.0f%%", x * 100)
    fun side(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
}

/** Tony's mark: a real photograph of neon tubes cut to a disc with his initial in the script face, inside a gold ring that turns while he is reading the market. */
class TonyAvatar(ctx: Context) : View(ctx) {
    private val photo = Kit.avatarPhoto(ctx); private val disc = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.script(ctx); textAlign = Paint.Align.CENTER; color = Color.WHITE }; private val m = Matrix(); private val box = android.graphics.RectF()
    var tint = Kit.GOLD; var angle = 0f; var live = false
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { val b = photo ?: return; val s = max(w.toFloat() / b.width, h.toFloat() / b.height); m.reset(); m.setScale(s, s); m.postTranslate((w - b.width * s) / 2f, (h - b.height * s) / 2f)
        disc.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) } }
    override fun onDraw(c: Canvas) { val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val r = s * 0.44f
        if (photo == null) disc.color = Color.parseColor("#2A0F0F"); c.drawCircle(cx, cy, r, disc)
        ink.textSize = s * 0.74f; ink.setShadowLayer(s * 0.1f, 0f, 0f, Kit.RED); c.drawText("T", cx - s * 0.02f, cy + s * 0.25f, ink)
        ring.strokeWidth = s * 0.045f; ring.color = Kit.a(tint, 110); c.drawCircle(cx, cy, r, ring)
        if (live) { box.set(cx - r, cy - r, cx + r, cy + r); ring.color = tint; ring.strokeWidth = s * 0.07f; c.drawArc(box, angle, 80f, false, ring) } }
}

/** One horizontal level drawn on the chart. */
class ChartLine(val price: Double, val label: String, val color: Int, val dashed: Boolean = false)

/** M1 candles with the levels of the operation. Only real candles are drawn; a missing minute is a gap. */
class TonyChart(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f * resources.displayMetrics.scaledDensity; typeface = Kit.MEDIUM }
    private val dash = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    var candles: List<Candle> = emptyList(); var lines: List<ChartLine> = emptyList(); var btc = true; var note = ""
    fun set(cs: List<Candle>, ls: List<ChartLine>, isBtc: Boolean, why: String) { candles = cs; lines = ls; btc = isBtc; note = why; invalidate() }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density; val padR = 58f * d; val padT = 8f * d; val padB = 8f * d
        p.style = Paint.Style.FILL; p.pathEffect = null; p.color = Kit.a(Kit.GOLD, 10); c.drawRect(0f, 0f, w, h, p)
        if (candles.size < 2) { txt.color = Kit.MUTED; txt.textAlign = Paint.Align.CENTER; c.drawText(note.ifEmpty { "sem candles ainda" }, w / 2f, h / 2f, txt); return }
        var hi = candles.maxOf { it.high }; var lo = candles.minOf { it.low }; for (l in lines) if (!l.price.isNaN()) { hi = max(hi, l.price); lo = min(lo, l.price) }
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0; fun y(x: Double) = padT + ((hi - x) / span * (h - padT - padB)).toFloat()
        // grid
        p.color = Kit.a(Kit.MUTED, 28); p.strokeWidth = 1f; txt.textAlign = Paint.Align.LEFT; txt.color = Kit.a(Kit.MUTED, 170)
        for (k in 0..4) { val v = lo + span * k / 4; c.drawLine(0f, y(v), w - padR, y(v), p); c.drawText(Kit.px(v, btc), w - padR + 4f * d, y(v) + 4f * d, txt) }
        val n = candles.size; val t0 = candles.first().openTime; val bars = ((candles.last().openTime - t0) / 60_000L + 1).toInt().coerceAtLeast(n); val bw = (w - padR) / bars
        for (cd in candles) { val k = ((cd.openTime - t0) / 60_000L).toInt(); val x = k * bw + bw / 2f; val up = cd.close >= cd.open; p.color = if (up) Kit.BUY else Kit.SELL; p.strokeWidth = max(1f, d * 0.8f)
            c.drawLine(x, y(cd.high), x, y(cd.low), p); val top = y(max(cd.open, cd.close)); val bot = y(min(cd.open, cd.close)); c.drawRect(x - bw * 0.34f, top, x + bw * 0.34f, max(bot, top + 1f), p) }
        for (l in lines) { if (l.price.isNaN()) continue; p.color = l.color; p.strokeWidth = 1.4f * d; p.style = Paint.Style.STROKE; p.pathEffect = if (l.dashed) dash else null; c.drawLine(0f, y(l.price), w - padR, y(l.price), p)
            p.style = Paint.Style.FILL; p.pathEffect = null; txt.color = l.color; c.drawText(l.label, 4f * d, y(l.price) - 3f * d, txt) }
        val last = candles.last().close; p.color = Kit.INK; p.strokeWidth = 1f; c.drawLine(0f, y(last), w - padR, y(last), p); txt.color = Kit.INK; c.drawText(Kit.px(last, btc), w - padR + 4f * d, y(last) - 3f * d, txt)
    }
}

/** Centre-zero bar for a signed reading (speed of the move, consensus lead). */
class TonyBar(ctx: Context) : View(ctx) { private val p = Paint(Paint.ANTI_ALIAS_FLAG); var value = Float.NaN; var full = 1.5f
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val r = h / 2f; val mid = w / 2f; p.color = Kit.a(Kit.MUTED, 50); c.drawRoundRect(0f, 0f, w, h, r, r, p); if (value.isNaN()) return
        val x = mid + (value / full).coerceIn(-1f, 1f) * mid; p.color = if (value >= 0f) Kit.BUY else Kit.SELL; c.drawRoundRect(min(mid, x), 0f, max(mid, x), h, r, r, p); p.color = Kit.INK; c.drawRect(mid - 1f, 0f, mid + 1f, h, p) } }
