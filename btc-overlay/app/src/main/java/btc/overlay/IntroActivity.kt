package btc.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.animation.LinearInterpolator
import java.util.Random

/**
 * Cinematic opening shown at app start.
 *
 * FRC TRADER opening: a real, free-licence photograph of Ocean Drive at night with the
 * name switching on as a neon sign, the tag line, the creator credit and a fade out. No
 * film image, character or line is reproduced. It then opens
 * [MainActivity]. A tap anywhere skips it. The intro is shown only while the
 * boolean preference [PREF] in the `btc_overlay` preferences is `true`
 * (the default, so the first launch always shows it).
 */
class IntroActivity : Activity() {

    companion object {
        /** First credit line (small, muted). */
        const val CREDIT_1 = "PROJETO CRIADO E IDEALIZADO POR"

        /** Second credit line (highlighted creator name). */
        const val CREDIT_2 = "FELIPE RODRIGUES CAMPOS"

        /** Preference key: `true` shows the intro, `false` skips it. */
        const val PREF = "intro"

        private const val PREFS_FILE = "btc_overlay"
        private const val DURATION_MS = 6000L
        private const val BG = 0xFF0D0221.toInt()
    }

    private var launched = false
    private var animator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // shown when enabled, and always once after an update so a new opening is never missed
        val sp = getSharedPreferences(PREFS_FILE, MODE_PRIVATE); val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        val fresh = sp.getString("intro_ver", "") != ver; if (fresh) sp.edit().putString("intro_ver", ver).apply()
        if (!sp.getBoolean(PREF, true)) {          // turned off by the user: never forced back, not even after an update
            openMain(false)
            return
        }

        window.setBackgroundDrawable(ColorDrawable(BG))
        @Suppress("DEPRECATION")
        window.statusBarColor = BG
        @Suppress("DEPRECATION")
        window.navigationBarColor = BG

        val view = IntroView(this)
        view.setOnClickListener { openMain(true) }
        setContentView(view)

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                view.progress = it.animatedValue as Float
                view.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) openMain(true)
                }
            })
            start()
        }
    }

    override fun onDestroy() {
        // Block any late launch, then stop the animation.
        launched = true
        animator?.let {
            it.removeAllUpdateListeners()
            it.cancel()
        }
        animator = null
        super.onDestroy()
    }

    /** Opens [MainActivity] exactly once and closes the intro. */
    private fun openMain(fade: Boolean) {
        if (launched) return
        launched = true
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        @Suppress("DEPRECATION")
        if (fade) {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    /**
     * The opening: a real photograph of Ocean Drive at night (free licence, see [btc.overlay.ui.Miami.CREDITS]) slowly
     * pushed in, the name switching on like a neon sign, the tag line, the creator credit and a fade out; driven by [progress] (0..1).
     */
    private class IntroView(context: Context) : View(context) {
        /** Timeline position, 0..1. */
        var progress = 0f

        private val d = resources.displayMetrics.density
        private val bmp = btc.overlay.ui.Miami.photo(context, btc.overlay.ui.Miami.BG_STREET); private val m = android.graphics.Matrix(); private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val script = btc.overlay.ui.Miami.script(context); private val deco = btc.overlay.ui.Miami.deco(context); private val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        private val pink = btc.overlay.ui.Miami.PINK; private val cyan = btc.overlay.ui.Miami.CYAN; private val white = 0xFFFDF4FF.toInt(); private val soft = 0xFFD9CCEE.toInt()
        private var shade: Shader? = null

        init { setLayerType(LAYER_TYPE_SOFTWARE, null) }          // blur shadows on text (the neon glow) need the software layer

        private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        /** 0 before [a], 1 after [b], eased in between. */
        private fun seg(a: Float, b: Float) = ease((progress - a) / (b - a))
        private fun alpha(c: Int, k: Float) = (c and 0xFFFFFF) or ((255 * k.coerceIn(0f, 1f)).toInt() shl 24)

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            shade = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0x800D0221.toInt(), 0x400D0221, 0xE60D0221.toInt(), 0xFF0D0221.toInt()), floatArrayOf(0f, 0.30f, 0.62f, 1f), Shader.TileMode.CLAMP)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
            c.drawColor(BG)
            // 1. the photograph fades in and is slowly pushed in
            val show = seg(0.0f, 0.22f)
            if (bmp != null) { photo.alpha = (255 * show).toInt(); btc.overlay.ui.Miami.cover(c, bmp, w, h, m, photo, 1f + 0.08f * progress) }
            fill.shader = shade; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
            // 2. the name switches on like a neon sign: two short flickers, then steady
            val on = seg(0.24f, 0.40f); val flick = if ((progress > 0.30f && progress < 0.32f) || (progress > 0.35f && progress < 0.36f)) 0.25f else 1f; val ty = h * 0.66f
            if (on > 0f) { txt.typeface = script; txt.letterSpacing = 0f; txt.textSize = w * 0.19f
                txt.color = alpha(pink, on * flick); txt.setShadowLayer(22 * d, 0f, 0f, alpha(pink, on * flick)); c.drawText("FRC Trader", cx, ty, txt)
                txt.color = alpha(0xFFFFE3F3.toInt(), on * flick); txt.setShadowLayer(4 * d, 0f, 0f, alpha(pink, on * flick)); c.drawText("FRC Trader", cx, ty, txt) }
            // 3. tag line and product line
            val tag = seg(0.48f, 0.64f)
            if (tag > 0f) { txt.typeface = deco; txt.letterSpacing = 0.22f; txt.textSize = w * 0.044f; txt.color = alpha(cyan, tag); txt.setShadowLayer(8 * d, 0f, 0f, alpha(cyan, tag)); c.drawText("O MERCADO É SEU", cx, ty + w * 0.10f, txt)
                txt.clearShadowLayer(); txt.typeface = sans; txt.letterSpacing = 0.18f; txt.textSize = w * 0.026f; txt.color = alpha(soft, tag); c.drawText("BTC SIGNAL 7.2 · SCALP M1 · SALAS · ORÁCULO", cx, ty + w * 0.16f, txt) }
            txt.clearShadowLayer()
            // 4. creator credit
            val cr = seg(0.66f, 0.80f)
            txt.typeface = sans; txt.letterSpacing = 0.2f; txt.textSize = w * 0.022f; txt.color = alpha(soft, cr); c.drawText(CREDIT_1, cx, h - d * 62, txt)
            txt.letterSpacing = 0.08f; txt.textSize = w * 0.034f; txt.color = alpha(white, cr); c.drawText(CREDIT_2, cx, h - d * 42, txt)
            txt.letterSpacing = 0.1f; txt.textSize = w * 0.028f; txt.color = alpha(soft, 0.8f); c.drawText("toque para pular", cx, d * 44, txt)
            // 5. fade to black
            val out = seg(0.93f, 1f); if (out > 0f) { fill.color = alpha(Color.BLACK, out); c.drawRect(0f, 0f, w, h, fill) }
        }
    }
}
