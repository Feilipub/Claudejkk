package btc.overlay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * The Miami look of the screens: real photographs under free licences (credits in [CREDITS] and in assets/licenses) and
 * open-licence display fonts. Everything is loaded from the app's assets and cached; a missing or unreadable file falls
 * back to the plain dark background and the system font, never to a crash.
 */
object Miami {
    const val NIGHT = 0xFF0D0221.toInt()
    const val PINK = 0xFFFF2E97.toInt()
    const val CYAN = 0xFF22E3FF.toInt()
    /** Ocean Drive at night, portrait. */
    const val BG_STREET = "bg_oceandrive_red.jpg"
    /** Palms against the sunset, portrait. */
    const val BG_PALMS = "bg_palms_sunset.jpg"
    const val BANNER = "banner_oceandrive_red.jpg"
    /** Shown on the settings screen: the share-alike photos need a visible credit. */
    const val CREDITS = "Fotos: “Ocean Drive by night” de Gzzz (Wikimedia Commons, CC BY-SA 4.0, recortadas e escurecidas); palmeiras ao pôr do sol de Stuart Guest-Smith (CC0). tubos de neon de Christy Ash izelle (CC0), no avatar do Trader Tony. " +
        "Fontes: Mr Dafoe, Tilt Neon e Righteous (SIL Open Font License 1.1). Nenhuma imagem de filme ou de jogo é usada."

    /** Off-device image checks only: a folder to read the assets from when there is no packaged APK. Never set on a phone. */
    private val DIR: String? = System.getProperty("btc.assets")
    private val fonts = HashMap<String, Typeface>(); private val photos = HashMap<String, Bitmap?>()

    private fun font(ctx: Context, file: String, fallback: Typeface): Typeface = synchronized(fonts) {
        fonts.getOrPut(file) { runCatching { val dir = DIR; if (dir != null) Typeface.createFromFile(java.io.File(dir, "fonts/$file")) else Typeface.createFromAsset(ctx.applicationContext.assets, "fonts/$file") }.getOrDefault(fallback) } }
    /** Neon script, for the name only. */
    fun script(ctx: Context) = font(ctx, "MrDafoe-Regular.ttf", Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC))
    /** Rounded neon-tube face, for short headings. */
    fun neon(ctx: Context) = font(ctx, "TiltNeon-Regular.ttf", Theme.BOLD)
    /** Art-deco face, for tag lines. */
    fun deco(ctx: Context) = font(ctx, "Righteous-Regular.ttf", Theme.BOLD)

    /** The photograph [name] (assets/miami), decoded once at half memory cost; null when it cannot be read. */
    fun photo(ctx: Context, name: String): Bitmap? = synchronized(photos) {
        photos.getOrPut(name) { runCatching { (DIR?.let { java.io.File(it, "miami/$name").inputStream() } ?: ctx.applicationContext.assets.open("miami/$name")).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) } }.getOrNull() } }

    /** Screen background: the photo cropped to fill, under a night scrim strong enough for body text ([top]..[bottom] alpha 0..255). */
    fun backdrop(ctx: Context, name: String = BG_PALMS, top: Int = 150, bottom: Int = 236): Drawable = Backdrop(photo(ctx, name), top, bottom)

    /** Draws [bmp] centre-cropped into [w] x [h] at the canvas origin. */
    fun cover(c: Canvas, bmp: Bitmap, w: Float, h: Float, m: Matrix, p: Paint, zoom: Float = 1f) {
        val s = maxOf(w / bmp.width, h / bmp.height) * zoom
        m.reset(); m.setScale(s, s); m.postTranslate((w - bmp.width * s) / 2f, (h - bmp.height * s) / 2f); c.drawBitmap(bmp, m, p)
    }

    private class Backdrop(private val bmp: Bitmap?, private val top: Int, private val bottom: Int) : Drawable() {
        private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val scrim = Paint(); private val m = Matrix()
        override fun onBoundsChange(b: android.graphics.Rect) {
            scrim.shader = LinearGradient(0f, 0f, 0f, b.height().toFloat(), (NIGHT and 0xFFFFFF) or (top shl 24), (NIGHT and 0xFFFFFF) or (bottom shl 24), Shader.TileMode.CLAMP) }
        override fun draw(c: Canvas) { val b = bounds; c.drawColor(NIGHT)
            if (bmp != null) cover(c, bmp, b.width().toFloat(), b.height().toFloat(), m, p)
            c.drawRect(0f, 0f, b.width().toFloat(), b.height().toFloat(), scrim) }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    }
}
