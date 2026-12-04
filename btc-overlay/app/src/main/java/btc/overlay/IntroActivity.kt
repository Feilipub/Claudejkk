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
 * FRC TRADER opening: an original 1980s Miami crime-noir sequence drawn on the
 * canvas (striped sunset, palm silhouettes, blind-slat light, art-deco gold
 * frame, gold candle skyline, monogram, title, creator credit, fade out). No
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
        private const val DURATION_MS = 7600L
        private const val BG = 0xFF050305.toInt()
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

    /** Canvas-only view rendering the whole sequence from [progress] (0..1). */
    private class IntroView(context: Context) : View(context) {
        /** Timeline position, 0..1. */
        var progress = 0f

        private val gold = 0xFFD4AF37.toInt(); private val goldHi = 0xFFFFE9A3.toInt(); private val red = 0xFFB91C1C.toInt(); private val pink = 0xFFFF2E88.toInt(); private val white = 0xFFF8FAFC.toInt()
        private val d = resources.displayMetrics.density
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val serif = Typeface.create(Typeface.SERIF, Typeface.BOLD); private val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val path = Path(); private val rnd = Random(1983)
        private val bars = FloatArray(34) { 0.18f + rnd.nextFloat() * 0.82f }; private val barUp = BooleanArray(34) { rnd.nextFloat() > 0.42f }
        private var sun: Shader? = null

        private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        /** 0 before [a], 1 after [b], eased in between. */
        private fun seg(a: Float, b: Float) = ease((progress - a) / (b - a))
        private fun alpha(c: Int, k: Float) = (c and 0xFFFFFF) or ((255 * k.coerceIn(0f, 1f)).toInt() shl 24)

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            sun = LinearGradient(0f, h * 0.16f, 0f, h * 0.52f, intArrayOf(0xFFFFC857.toInt(), pink, red), null, Shader.TileMode.CLAMP)
        }

        private fun palm(c: Canvas, x: Float, base: Float, height: Float, lean: Float, k: Float) {
            line.color = alpha(Color.BLACK, k); line.strokeWidth = height * 0.045f
            val tx = x + lean; val ty = base - height
            path.rewind(); path.moveTo(x, base); path.quadTo(x + lean * 0.2f, base - height * 0.55f, tx, ty); c.drawPath(path, line)
            line.strokeWidth = height * 0.03f
            for (i in 0 until 7) { val an = Math.toRadians(200.0 + i * 23.0); val len = height * (0.42f + 0.08f * (i % 3))
                val ex = tx + (Math.cos(an) * len).toFloat(); val ey = ty + (Math.sin(an) * len * 0.55f).toFloat() + len * 0.22f
                path.rewind(); path.moveTo(tx, ty); path.quadTo((tx + ex) / 2, ty - len * 0.28f, ex, ey); c.drawPath(path, line) }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
            c.drawColor(BG)
            // 1. striped sunset rising behind the horizon
            val rise = seg(0.02f, 0.34f); val horizon = h * 0.52f; val r = w * 0.36f; val sy = horizon + r * 0.9f - rise * r * 1.25f
            fill.shader = sun; fill.alpha = (255 * rise).toInt()
            c.save(); c.clipRect(0f, 0f, w, horizon); c.drawCircle(cx, sy, r, fill); c.restore(); fill.shader = null; fill.alpha = 255
            fill.color = BG; for (i in 0 until 7) { val y = sy + r * (0.05f + i * 0.14f); val th = d * (2f + i * 1.6f); if (y < horizon) c.drawRect(cx - r, y, cx + r, minOf(y + th, horizon), fill) }
            // glow on the water line
            line.color = alpha(pink, rise * 0.9f); line.strokeWidth = d * 1.5f; c.drawLine(w * 0.06f, horizon, w * 0.94f, horizon, line)
            // 2. palms in silhouette
            val pk = seg(0.10f, 0.36f)
            palm(c, w * 0.13f, horizon + d * 2, h * 0.30f, w * 0.07f, pk); palm(c, w * 0.26f, horizon + d * 2, h * 0.20f, -w * 0.03f, pk)
            palm(c, w * 0.88f, horizon + d * 2, h * 0.33f, -w * 0.08f, pk); palm(c, w * 0.74f, horizon + d * 2, h * 0.18f, w * 0.03f, pk)
            // 2b. gold wire globe rising in front of the sun
            val gk = seg(0.26f, 0.50f)
            if (gk > 0f) { val gr = w * 0.115f; val gy = horizon - gr * 1.2f + (1f - gk) * gr * 2.4f
                c.save(); c.clipRect(0f, 0f, w, horizon); fill.color = BG; c.drawCircle(cx, gy, gr, fill); line.color = alpha(gold, gk); line.strokeWidth = d * 2f; c.drawCircle(cx, gy, gr, line); line.strokeWidth = d
                for (k in floatArrayOf(0.35f, 0.72f)) c.drawOval(cx - gr * k, gy - gr, cx + gr * k, gy + gr, line)
                c.drawLine(cx - gr, gy, cx + gr, gy, line); for (k in floatArrayOf(-0.5f, 0.5f)) c.drawLine(cx - gr * 0.866f, gy + gr * k, cx + gr * 0.866f, gy + gr * k, line)
                c.restore() }
            // 3. gold candle skyline growing under the horizon, mirrored like a reflection
            val grow = seg(0.22f, 0.56f); val bw = w * 0.88f / bars.size
            for (i in bars.indices) { val k = ease(grow * 1.6f - i.toFloat() / bars.size * 0.6f); if (k <= 0f) continue
                val bh = h * 0.13f * bars[i] * k; val x = w * 0.06f + i * bw
                fill.color = alpha(if (barUp[i]) gold else red, 0.85f); c.drawRect(x + bw * 0.2f, horizon + d * 6, x + bw * 0.8f, horizon + d * 6 + bh, fill) }
            // 4. blind-slat light crossing the scene
            val sweep = seg(0.30f, 0.62f)
            if (sweep > 0f && sweep < 1f) { fill.color = alpha(goldHi, 0.10f); c.save(); c.rotate(-14f, cx, h / 2)
                val x0 = -w + sweep * w * 2.4f; for (i in 0 until 6) c.drawRect(x0 + i * d * 26, -h * 0.2f, x0 + i * d * 26 + d * 12, h * 1.2f, fill); c.restore() }
            // 5. art-deco double frame drawing itself, with stepped corners
            val fr = seg(0.36f, 0.66f); val m = d * 18
            if (fr > 0f) { line.color = alpha(gold, 0.95f)
                for ((k, inset) in floatArrayOf(m, m + d * 6).withIndex()) { line.strokeWidth = d * (if (k == 0) 2f else 0.8f); val per = 2 * (w - 2 * inset) + 2 * (h - 2 * inset); var left = per * fr
                    val pts = floatArrayOf(inset, inset, w - inset, inset, w - inset, h - inset, inset, h - inset, inset, inset)
                    for (s in 0 until 4) { val x1 = pts[s * 2]; val y1 = pts[s * 2 + 1]; val x2 = pts[s * 2 + 2]; val y2 = pts[s * 2 + 3]
                        val len = Math.abs(x2 - x1) + Math.abs(y2 - y1); val f = (left / len).coerceIn(0f, 1f); if (f > 0f) c.drawLine(x1, y1, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f, line); left -= len } }
                if (fr > 0.9f) for (sx in intArrayOf(-1, 1)) for (sy2 in intArrayOf(-1, 1)) { val px = if (sx < 0) m else w - m; val py = if (sy2 < 0) m else h - m
                    for (j in 1..3) c.drawLine(px - sx * d * 0f, py - sy2 * -d * 5f * j, px - sx * -d * (22f - 6f * j), py - sy2 * -d * 5f * j, line) } }
            // 6. monogram, title, rule and tag line
            val mono = seg(0.44f, 0.62f); val title = seg(0.56f, 0.76f); val tag = seg(0.70f, 0.84f); val ty = h * 0.66f
            txt.typeface = serif; txt.letterSpacing = 0.10f; txt.textSize = w * 0.30f * (1.25f - 0.25f * mono)
            txt.shader = LinearGradient(0f, ty - w * 0.26f, 0f, ty, goldHi, gold, Shader.TileMode.CLAMP); txt.alpha = (255 * mono).toInt()
            c.drawText("FRC", cx, ty, txt); txt.shader = null
            val word = "T R A D E R"; val shown = word.substring(0, (word.length * title).toInt().coerceIn(0, word.length))
            txt.typeface = sans; txt.letterSpacing = 0.12f; txt.textSize = w * 0.062f; txt.color = alpha(white, 1f); c.drawText(shown, cx, ty + w * 0.105f, txt)
            line.color = alpha(red, title * (if (progress > 0.76f && progress < 0.80f && ((progress * 400).toInt() % 2 == 0)) 0.35f else 1f)); line.strokeWidth = d * 2.5f;        // one neon flicker
             val half = w * 0.27f * title; c.drawLine(cx - half, ty + w * 0.135f, cx + half, ty + w * 0.135f, line)
            txt.typeface = serif; txt.letterSpacing = 0.30f; txt.textSize = w * 0.034f; txt.color = alpha(goldHi, tag); c.drawText("O MERCADO É SEU", cx, ty + w * 0.20f, txt)
            txt.typeface = sans; txt.letterSpacing = 0.22f; txt.textSize = w * 0.024f; txt.color = alpha(0xFFB8A88A.toInt(), tag); c.drawText("BTC SIGNAL 6.10 · SCALP M1 · SWING", cx, ty + w * 0.25f, txt)
            // 7. creator credit
            val cr = seg(0.78f, 0.90f)
            txt.letterSpacing = 0.2f; txt.textSize = w * 0.022f; txt.color = alpha(0xFFB8A88A.toInt(), cr); c.drawText(CREDIT_1, cx, h - m - d * 44, txt)
            txt.letterSpacing = 0.08f; txt.textSize = w * 0.034f; txt.color = alpha(white, cr); c.drawText(CREDIT_2, cx, h - m - d * 24, txt)
            txt.typeface = sans; txt.letterSpacing = 0.1f; txt.textSize = w * 0.028f; txt.color = alpha(0xFFB8A88A.toInt(), 0.8f); c.drawText("toque para pular", cx, m + d * 26, txt)
            // 8. fade to black
            val out = seg(0.93f, 1f); if (out > 0f) { fill.color = alpha(Color.BLACK, out); c.drawRect(0f, 0f, w, h, fill) }
        }
    }
}
