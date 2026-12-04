package btc.overlay.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View

/**
 * Header of the main screen: a real photograph of Ocean Drive at night (free licence, see [Miami.CREDITS]) with the name
 * written over it in a neon script. Nothing here is drawn to imitate a film or a game; without the photo it falls back to
 * the plain night colour.
 */
class NoirBanner(ctx: Context, private val sub: String) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val bmp = Miami.photo(ctx, Miami.BANNER); private val m = Matrix(); private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG); private val clip = Path()
    private val script = Miami.script(ctx); private val deco = Miami.deco(ctx)
    private var shade: Shader? = null

    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(MeasureSpec.getSize(ws), (176 * d).toInt())
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        clip.rewind(); clip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 18 * d, 18 * d, Path.Direction.CW)
        shade = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0x660D0221, 0x330D0221, 0xF20D0221.toInt()), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        setLayerType(LAYER_TYPE_SOFTWARE, null)          // the neon glow is a blur shadow on text: drawn once, the view never animates
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.save(); c.clipPath(clip); c.drawColor(Miami.NIGHT)
        if (bmp != null) Miami.cover(c, bmp, w, h, m, photo)
        fill.shader = shade; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        // the name, as a neon sign
        txt.typeface = script; txt.textAlign = Paint.Align.LEFT; txt.letterSpacing = 0f; txt.textSize = h * 0.34f
        val x = 18 * d; val y = h * 0.60f
        txt.color = Miami.PINK; txt.setShadowLayer(14 * d, 0f, 0f, Miami.PINK); c.drawText("FRC Trader", x, y, txt)
        txt.color = 0xFFFFE3F3.toInt(); txt.setShadowLayer(3 * d, 0f, 0f, Miami.PINK); c.drawText("FRC Trader", x, y, txt)
        txt.typeface = deco; txt.letterSpacing = 0.20f; txt.textSize = h * 0.075f; txt.color = Miami.CYAN; txt.setShadowLayer(6 * d, 0f, 0f, Miami.CYAN); c.drawText("O MERCADO É SEU", x + 2 * d, h * 0.76f, txt)
        txt.clearShadowLayer(); txt.typeface = Theme.MEDIUM; txt.letterSpacing = 0.02f; txt.textSize = h * 0.066f; txt.color = 0xFFE9DDF7.toInt()
        val sw = txt.measureText(sub); if (sw > w - 2 * x) txt.textSize *= (w - 2 * x) / sw
        c.drawText(sub, x + 2 * d, h * 0.90f, txt)
        c.restore()
        line.color = Miami.PINK; line.strokeWidth = 1.5f * d; c.drawRoundRect(d, d, w - d, h - d, 18 * d, 18 * d, line)
    }
}
