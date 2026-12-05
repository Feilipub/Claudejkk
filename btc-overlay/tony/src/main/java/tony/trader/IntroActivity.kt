package tony.trader

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Opening of the application: about three seconds, a tap skips it. Decoration only: the moving candles behind the title are a drawing, not market data. */
class IntroActivity : Activity() {
    private var done = false; private var anim: ValueAnimator? = null
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
        if (TonyHub.running || savedInstanceState != null) { go(); return }          // Tony already working: straight to the command centre
        val v = IntroView(this); setContentView(v); v.setOnClickListener { go() }
        anim = ValueAnimator.ofFloat(0f, 1f).apply { duration = 3400; interpolator = LinearInterpolator(); addUpdateListener { v.t = it.animatedValue as Float; v.invalidate(); if (v.t >= 1f) go() }; start() }
    }
    private fun go() { if (done) return; done = true; anim?.cancel(); startActivity(Intent(this, MainActivity::class.java)); finish(); @Suppress("DEPRECATION") overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out) }
    override fun onDestroy() { anim?.cancel(); super.onDestroy() }
}

class IntroView(ctx: Context) : View(ctx) {
    var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val photo = Kit.avatarPhoto(ctx); private val disc = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val m = Matrix(); private val box = RectF()
    private val deco = Kit.deco(ctx); private val script = Kit.script(ctx)
    private fun seg(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun ease(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h * 0.36f; c.drawColor(Kit.BLACK)
        // faint candles drifting behind (decoration)
        val cw = w / 34f; val drift = t * cw * 6f; p.style = Paint.Style.FILL
        for (i in -2..40) { val x = i * cw - drift % cw; val k = i + (drift / cw).toInt(); val mid = h * 0.60f + h * 0.07f * sin(k / 5.0).toFloat() + h * 0.03f * sin(k / 1.7).toFloat(); val body = cw * (0.6f + ((k * 7) % 5 + 5) % 5 * 0.35f); val up = (k * 3 % 4 + 4) % 4 != 0
            p.color = Kit.a(if (up) Kit.GOLD else Kit.RED, (38 * seg(0.05f, 0.4f)).toInt()); c.drawRect(x + cw * 0.2f, mid - body, x + cw * 0.8f, mid + body, p); c.drawRect(x + cw * 0.47f, mid - body * 1.6f, x + cw * 0.53f, mid + body * 1.6f, p) }
        // glow
        val g = ease(seg(0f, 0.45f)); p.shader = RadialGradient(cx, cy, w * 0.75f, intArrayOf(Kit.a(Kit.GOLD, (70 * g).toInt()), Kit.a(Kit.RED, (28 * g).toInt()), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
        // avatar
        val s = w * 0.36f * (0.6f + 0.4f * ease(seg(0f, 0.3f))); val r = s / 2f; val al = (255 * seg(0f, 0.22f)).toInt()
        photo?.let { b -> val sc = max(s / b.width, s / b.height); m.reset(); m.setScale(sc, sc); m.postTranslate(cx - b.width * sc / 2f, cy - b.height * sc / 2f); disc.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) } }
        if (photo == null) disc.color = Color.parseColor("#2A0F0F"); disc.alpha = al; c.drawCircle(cx, cy, r, disc)
        txt.typeface = script; txt.textSize = s * 0.84f; txt.color = Kit.a(Color.WHITE, al); txt.letterSpacing = 0f; txt.setShadowLayer(s * 0.1f, 0f, 0f, Kit.RED); c.drawText("T", cx - s * 0.02f, cy + s * 0.28f, txt); txt.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.03f; p.color = Kit.a(Kit.GOLD, al / 2); c.drawCircle(cx, cy, r * 1.08f, p)
        box.set(cx - r * 1.08f, cy - r * 1.08f, cx + r * 1.08f, cy + r * 1.08f); p.color = Kit.a(Kit.GOLD, al); p.strokeWidth = s * 0.05f; c.drawArc(box, -90f + t * 620f, 40f + 280f * ease(seg(0.05f, 0.6f)), false, p); p.style = Paint.Style.FILL
        // title, letter by letter
        val title = "TRADER TONY"; val ty = cy + r + h * 0.105f; txt.typeface = deco; txt.textSize = w * 0.108f; txt.letterSpacing = 0.08f
        val shown = (title.length * seg(0.28f, 0.6f)).toInt().coerceIn(0, title.length); val full = txt.measureText(title); txt.textAlign = Paint.Align.LEFT; txt.color = Kit.GOLD
        if (shown > 0) { txt.setShadowLayer(w * 0.03f, 0f, 0f, Kit.a(Kit.GOLD, 130)); c.drawText(title, 0, shown, cx - full / 2f, ty, txt); txt.clearShadowLayer() }
        txt.textAlign = Paint.Align.CENTER
        // gold rule
        val lw = w * 0.34f * ease(seg(0.5f, 0.72f)); p.color = Kit.GOLD; c.drawRect(cx - lw, ty + h * 0.022f, cx + lw, ty + h * 0.022f + max(2f, h * 0.0016f), p)
        txt.typeface = Kit.BOLD; txt.textSize = w * 0.04f; txt.letterSpacing = 0.34f; txt.color = Kit.a(Kit.INK, (255 * seg(0.56f, 0.74f)).toInt()); c.drawText("THE SCALPING MASTER", cx, ty + h * 0.065f, txt)
        txt.textSize = w * 0.031f; txt.letterSpacing = 0.16f; txt.color = Kit.a(Kit.RED, (255 * seg(0.7f, 0.86f)).toInt()); c.drawText("ONE APP. ONE MISSION. MASTER THE SCALP.", cx, ty + h * 0.115f, txt)
        txt.typeface = Kit.REGULAR; txt.textSize = w * 0.028f; txt.letterSpacing = 0.05f; txt.color = Kit.a(Kit.MUTED, (150 * min(seg(0.1f, 0.3f), 1f)).toInt()); c.drawText("toque para pular", cx, h * 0.94f, txt)
        // fade out
        val out = seg(0.93f, 1f); if (out > 0f) c.drawColor(Kit.a(Kit.BLACK, (255 * out).toInt()))
    }
}
