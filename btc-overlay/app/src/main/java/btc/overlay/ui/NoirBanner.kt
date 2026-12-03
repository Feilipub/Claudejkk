package btc.overlay.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Header of the FRC Trader screens: an original 1980s Miami crime-noir plate drawn on the canvas (striped sunset,
 * palm silhouettes, gold wire globe, art-deco frame, serif gold title, red rule). A slow band of light crosses it.
 * No film image, character or line is reproduced.
 */
class NoirBanner(ctx: Context, private val sub: String) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val gold = 0xFFD4AF37.toInt(); private val goldHi = 0xFFFFE9A3.toInt(); private val red = 0xFFB91C1C.toInt(); private val pink = 0xFFFF2E88.toInt(); private val bg = 0xFF070506.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path(); private val oval = RectF()
    private val serif = Typeface.create(Typeface.SERIF, Typeface.BOLD); private val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private var t = 0f; private var anim: ValueAnimator? = null

    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(MeasureSpec.getSize(ws), (168 * d).toInt())
    // animated only while really on screen: the main screen stays attached behind the overlay for the whole session
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible)
        if (visible && anim == null) anim = ValueAnimator.ofFloat(0f, 1f).apply { duration = 7000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() }
        else if (!visible) { anim?.cancel(); anim = null } }
    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }
    private var sunSh: Shader? = null; private var goldSh: Shader? = null
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { val hz = h * 0.70f; val r = h * 0.46f; val sy = hz - r * 0.18f
        sunSh = LinearGradient(0f, sy - r, 0f, hz, intArrayOf(0xFFFFC857.toInt(), pink, red), null, Shader.TileMode.CLAMP); goldSh = LinearGradient(0f, h * 0.16f, 0f, h * 0.50f, goldHi, gold, Shader.TileMode.CLAMP) }

    private fun palm(c: Canvas, x: Float, base: Float, h: Float, lean: Float) {
        line.color = Color.BLACK; line.strokeWidth = h * 0.05f; val tx = x + lean; val ty = base - h
        path.rewind(); path.moveTo(x, base); path.quadTo(x + lean * 0.2f, base - h * 0.55f, tx, ty); c.drawPath(path, line); line.strokeWidth = h * 0.032f
        for (i in 0 until 7) { val an = Math.toRadians(200.0 + i * 23.0); val len = h * (0.42f + 0.08f * (i % 3)); val ex = tx + (Math.cos(an) * len).toFloat(); val ey = ty + (Math.sin(an) * len * 0.55f).toFloat() + len * 0.22f
            path.rewind(); path.moveTo(tx, ty); path.quadTo((tx + ex) / 2, ty - len * 0.28f, ex, ey); c.drawPath(path, line) }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val m = 6 * d
        fill.shader = null; fill.color = bg; c.drawRoundRect(0f, 0f, w, h, 14 * d, 14 * d, fill)
        c.save(); path.rewind(); path.addRoundRect(m, m, w - m, h - m, 8 * d, 8 * d, Path.Direction.CW); c.clipPath(path)
        // sunset with blind stripes, on the right
        val hz = h * 0.70f; val r = h * 0.46f; val sx = w * 0.76f; val sy = hz - r * 0.18f
        fill.shader = sunSh
        c.save(); c.clipRect(0f, 0f, w, hz); c.drawCircle(sx, sy, r, fill); c.restore(); fill.shader = null
        fill.color = bg; for (i in 0 until 6) { val y = sy + r * (0.05f + i * 0.15f); if (y < hz) c.drawRect(sx - r, y, sx + r, minOf(y + d * (1.5f + i), hz), fill) }
        line.color = pink; line.strokeWidth = d; c.drawLine(m, hz, w - m, hz, line)
        palm(c, w * 0.60f, hz + d, h * 0.44f, w * 0.03f); palm(c, w * 0.93f, hz + d, h * 0.52f, -w * 0.04f)
        // gold wire globe in front of the sun
        val gr = h * 0.17f; val gy = hz - gr * 1.15f
        fill.color = bg; c.drawCircle(sx, gy, gr, fill); line.color = gold; line.strokeWidth = d * 1.2f; c.drawCircle(sx, gy, gr, line); line.strokeWidth = d * 0.7f
        for (k in floatArrayOf(0.35f, 0.72f)) { oval.set(sx - gr * k, gy - gr, sx + gr * k, gy + gr); c.drawOval(oval, line) }
        c.drawLine(sx - gr, gy, sx + gr, gy, line); for (k in floatArrayOf(-0.5f, 0.5f)) { val hw = gr * 0.866f; c.drawLine(sx - hw, gy + gr * k, sx + hw, gy + gr * k, line) }
        // title
        txt.textAlign = Paint.Align.LEFT; txt.typeface = serif; txt.letterSpacing = 0.08f; txt.textSize = h * 0.36f
        txt.shader = goldSh; c.drawText("FRC", m + 14 * d, h * 0.48f, txt); txt.shader = null
        txt.typeface = sans; txt.letterSpacing = 0.42f; txt.textSize = h * 0.095f; txt.color = 0xFFFAF5E6.toInt(); c.drawText("TRADER", m + 16 * d, h * 0.62f, txt)
        line.color = red; line.strokeWidth = d * 2.5f; c.drawLine(m + 16 * d, h * 0.68f, m + 16 * d + h * 0.95f, h * 0.68f, line)
        txt.typeface = serif; txt.letterSpacing = 0.22f; txt.textSize = h * 0.068f; txt.color = goldHi; c.drawText("O MERCADO É SEU", m + 16 * d, h * 0.80f, txt)
        txt.typeface = sans; txt.letterSpacing = 0.04f; txt.textSize = h * 0.062f; txt.color = 0xFFB8A88A.toInt(); c.drawText(sub, m + 16 * d, h * 0.91f, txt)
        // slow band of light, like sun through a blind
        fill.color = 0x16FFE9A3; c.save(); c.rotate(-14f, w / 2, h / 2); val x0 = -w * 0.6f + t * w * 2.2f
        for (i in 0 until 4) c.drawRect(x0 + i * d * 16, -h, x0 + i * d * 16 + d * 7, h * 2, fill); c.restore()
        c.restore()
        // art-deco double frame with stepped corners
        line.color = gold; line.strokeWidth = d * 1.6f; c.drawRoundRect(m, m, w - m, h - m, 8 * d, 8 * d, line); line.strokeWidth = d * 0.6f; c.drawRoundRect(m + 4 * d, m + 4 * d, w - m - 4 * d, h - m - 4 * d, 6 * d, 6 * d, line)
    }
}
