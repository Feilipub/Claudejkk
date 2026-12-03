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
 * Draws a short (~5 s) canvas-only sequence (grid, data particles, candlestick
 * chart, light sweep, logo, creator credit, fade out) and then opens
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
        private const val DURATION_MS = 5200L
        private const val BG = 0xFF05070B.toInt()
    }

    private var launched = false
    private var animator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!getSharedPreferences(PREFS_FILE, MODE_PRIVATE).getBoolean(PREF, true)) {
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

        // Colours
        private val cGrid = 0xFF0F1722.toInt()
        private val cOrange = 0xFFF7931A.toInt()
        private val cBlue = 0xFF38BDF8.toInt()
        private val cUp = 0xFF22C55E.toInt()
        private val cDown = 0xFFEF4444.toInt()
        private val cWhite = 0xFFF8FAFC.toInt()
        private val cMuted = 0xFF94A3B8.toInt()

        // Paints (all pre-allocated)
        private val gridPaint = Paint().apply { color = cGrid; strokeWidth = 1f }
        private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        private val candlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sweepPaint = Paint()
        private val linePaint = Paint()
        private val fadePaint = Paint().apply { color = Color.BLACK }
        private val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        private val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            letterSpacing = 0.18f
        }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cMuted
            typeface = Typeface.SANS_SERIF
            letterSpacing = 0.3f
            textAlign = Paint.Align.CENTER
        }
        private val credit1Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cMuted
            typeface = Typeface.SANS_SERIF
            letterSpacing = 0.2f
            textAlign = Paint.Align.CENTER
        }
        private val credit2Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cWhite
            typeface = bold
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }

        // Particles: deterministic drifting data lines
        private val particleCount = 64
        private val pX = FloatArray(particleCount)
        private val pY = FloatArray(particleCount)
        private val pLen = FloatArray(particleCount)
        private val pSpeed = FloatArray(particleCount)
        private val pAlpha = FloatArray(particleCount)
        private val pBlue = BooleanArray(particleCount)

        // Candles: fixed series normalised to 0..1 (0 = lowest price)
        private val candleCount = 26
        private val cOpen = FloatArray(candleCount)
        private val cClose = FloatArray(candleCount)
        private val cHigh = FloatArray(candleCount)
        private val cLow = FloatArray(candleCount)

        // Layout, computed in onSizeChanged
        private var density = 1f
        private var logoW1 = 0f
        private var logoW = 0f
        private var logoY = 0f
        private var subY = 0f
        private var lineY = 0f
        private var lineHalf = 0f
        private var credit1Y = 0f
        private var credit2Y = 0f
        private var chartL = 0f
        private var chartR = 0f
        private var chartT = 0f
        private var chartB = 0f
        private var bandW = 0f

        private val logoA = "BTC "
        private val logoB = "SIGNAL"
        private val subText = "5.6 · EQUIPE E CRIPTOMOEDAS"

        init {
            density = resources.displayMetrics.density

            val rp = Random(20090103L)
            for (i in 0 until particleCount) {
                pX[i] = rp.nextFloat()
                pY[i] = rp.nextFloat()
                pLen[i] = 0.015f + rp.nextFloat() * 0.07f
                pSpeed[i] = 0.25f + rp.nextFloat() * 0.9f
                pAlpha[i] = 0.06f + rp.nextFloat() * 0.20f
                pBlue[i] = rp.nextInt(3) == 0
            }

            // Random walk with a mild upward drift.
            val rc = Random(21000000L)
            var price = 100f
            var min = Float.MAX_VALUE
            var max = -Float.MAX_VALUE
            for (i in 0 until candleCount) {
                val o = price
                val c = o + (rc.nextFloat() - 0.40f) * 5.2f
                val hi = maxOf(o, c) + rc.nextFloat() * 1.8f
                val lo = minOf(o, c) - rc.nextFloat() * 1.8f
                cOpen[i] = o; cClose[i] = c; cHigh[i] = hi; cLow[i] = lo
                if (lo < min) min = lo
                if (hi > max) max = hi
                price = c
            }
            val range = if (max - min > 0f) max - min else 1f
            for (i in 0 until candleCount) {
                cOpen[i] = (cOpen[i] - min) / range
                cClose[i] = (cClose[i] - min) / range
                cHigh[i] = (cHigh[i] - min) / range
                cLow[i] = (cLow[i] - min) / range
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w <= 0 || h <= 0) return
            val wf = w.toFloat()
            val hf = h.toFloat()
            val base = minOf(wf, hf)

            // Logo: shrink until it fits in 80% of the width.
            var s = base * 0.088f
            logoPaint.textSize = s
            while (s > 8f && logoPaint.measureText(logoA) + logoPaint.measureText(logoB) > wf * 0.80f) {
                s *= 0.95f
                logoPaint.textSize = s
            }
            logoW1 = logoPaint.measureText(logoA)
            logoW = logoW1 + logoPaint.measureText(logoB)
            val logoSize = s

            subPaint.textSize = base * 0.030f

            // Credit line 2 never exceeds 86% of the width.
            s = base * 0.058f
            credit2Paint.textSize = s
            while (s > 6f && credit2Paint.measureText(CREDIT_2) > wf * 0.86f) {
                s *= 0.95f
                credit2Paint.textSize = s
            }
            val c2Size = s

            s = base * 0.027f
            credit1Paint.textSize = s
            while (s > 5f && credit1Paint.measureText(CREDIT_1) > wf * 0.86f) {
                s *= 0.95f
                credit1Paint.textSize = s
            }

            logoY = hf * 0.30f
            subY = logoY + logoSize * 0.75f
            lineY = subY + subPaint.textSize * 1.5f
            credit1Y = lineY + c2Size * 1.7f
            credit2Y = credit1Y + c2Size * 1.4f
            lineHalf = wf * 0.30f

            chartL = wf * 0.08f
            chartR = wf * 0.92f
            chartT = hf * 0.58f
            chartB = hf * 0.84f

            bandW = wf * 0.30f
            sweepPaint.shader = LinearGradient(
                0f, 0f, bandW, 0f,
                intArrayOf(0x0038BDF8, 0x4038BDF8, 0x0038BDF8),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            linePaint.shader = LinearGradient(
                -lineHalf, 0f, lineHalf, 0f,
                intArrayOf(0x00F7931A, 0xFFF7931A.toInt(), 0x00F7931A),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            particlePaint.strokeWidth = maxOf(1f, density * 1.1f)
        }

        /** Smoothstep-eased progress of [t] inside the window [a]..[b]. */
        private fun phase(t: Float, a: Float, b: Float): Float {
            val x = (t - a) / (b - a)
            if (x <= 0f) return 0f
            if (x >= 1f) return 1f
            return x * x * (3f - 2f * x)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val t = progress

            canvas.drawColor(BG)

            // 1. Grid
            val gridA = phase(t, 0f, 0.12f)
            if (gridA > 0f) {
                gridPaint.alpha = (gridA * 255f).toInt()
                val step = w / 12f
                var x = step
                while (x < w) {
                    canvas.drawLine(x, 0f, x, h, gridPaint)
                    x += step
                }
                var y = step
                while (y < h) {
                    canvas.drawLine(0f, y, w, y, gridPaint)
                    y += step
                }
            }

            // 2. Drifting data lines
            val partA = phase(t, 0.05f, 0.14f) * (1f - phase(t, 0.48f, 0.60f))
            if (partA > 0f) {
                for (i in 0 until particleCount) {
                    val len = pLen[i] * w
                    var fx = pX[i] + pSpeed[i] * t
                    fx -= fx.toInt()
                    val x = fx * (w + len) - len
                    val y = pY[i] * h
                    particlePaint.color = if (pBlue[i]) cBlue else cOrange
                    particlePaint.alpha = (pAlpha[i] * partA * 255f).toInt()
                    canvas.drawLine(x, y, x + len, y, particlePaint)
                }
            }

            // 3. Candlestick chart (dims once the logo takes over)
            val chartP = (t - 0.15f) / 0.40f
            if (chartP > 0f) {
                val dim = 1f - 0.55f * phase(t, 0.55f, 0.75f)
                val slot = (chartR - chartL) / candleCount
                val bodyHalf = slot * 0.31f
                val ch = chartB - chartT
                val wickW = maxOf(1f, density * 0.9f)
                val minBody = maxOf(1f, density * 0.75f)
                val head = (if (chartP > 1f) 1f else chartP) * (candleCount + 4f)
                for (i in 0 until candleCount) {
                    var g = (head - i) / 4f
                    if (g <= 0f) break
                    if (g > 1f) g = 1f
                    g = g * g * (3f - 2f * g)
                    val o = cOpen[i]
                    val c = o + (cClose[i] - o) * g
                    val hi = o + (cHigh[i] - o) * g
                    val lo = o + (cLow[i] - o) * g
                    val cx = chartL + slot * (i + 0.5f)
                    candlePaint.color = if (cClose[i] >= o) cUp else cDown
                    candlePaint.alpha = (g * dim * 235f).toInt()
                    canvas.drawRect(
                        cx - wickW * 0.5f, chartB - hi * ch,
                        cx + wickW * 0.5f, chartB - lo * ch, candlePaint
                    )
                    var top = chartB - maxOf(o, c) * ch
                    var bot = chartB - minOf(o, c) * ch
                    if (bot - top < minBody) {
                        val mid = (top + bot) * 0.5f
                        top = mid - minBody * 0.5f
                        bot = mid + minBody * 0.5f
                    }
                    canvas.drawRect(cx - bodyHalf, top, cx + bodyHalf, bot, candlePaint)
                }
            }

            // 4. Light sweep across the chart
            val sweepRaw = (t - 0.45f) / 0.25f
            if (sweepRaw > 0f && sweepRaw < 1f) {
                val sp = phase(t, 0.45f, 0.70f)
                val pad = (chartB - chartT) * 0.12f
                canvas.save()
                canvas.translate(-bandW + (w + bandW) * sp, 0f)
                canvas.drawRect(0f, chartT - pad, bandW, chartB + pad, sweepPaint)
                canvas.restore()
            }

            // 4b. Thin glowing line under the logo
            val lineP = phase(t, 0.47f, 0.70f)
            if (lineP > 0f) {
                val th = maxOf(1f, density * 0.75f)
                canvas.save()
                canvas.translate(w * 0.5f, lineY)
                canvas.scale(lineP, 1f)
                linePaint.alpha = (lineP * 48f).toInt()
                canvas.drawRect(-lineHalf, -th * 3f, lineHalf, th * 3f, linePaint)
                linePaint.alpha = (lineP * 230f).toInt()
                canvas.drawRect(-lineHalf, -th * 0.5f, lineHalf, th * 0.5f, linePaint)
                canvas.restore()
            }

            // 5. Logo
            val logoP = phase(t, 0.50f, 0.80f)
            if (logoP > 0f) {
                val a = (logoP * 255f).toInt()
                val sc = 0.94f + 0.06f * logoP
                val x0 = (w - logoW) * 0.5f
                canvas.save()
                canvas.scale(sc, sc, w * 0.5f, logoY)
                logoPaint.color = cWhite
                logoPaint.alpha = a
                canvas.drawText(logoA, x0, logoY, logoPaint)
                logoPaint.color = cOrange
                logoPaint.alpha = a
                canvas.drawText(logoB, x0 + logoW1, logoY, logoPaint)
                subPaint.alpha = (phase(t, 0.58f, 0.80f) * 255f).toInt()
                canvas.drawText(subText, w * 0.5f, subY, subPaint)
                canvas.restore()
            }

            // 6. Creator credit
            val c1 = phase(t, 0.68f, 0.84f)
            if (c1 > 0f) {
                credit1Paint.alpha = (c1 * 255f).toInt()
                canvas.drawText(CREDIT_1, w * 0.5f, credit1Y, credit1Paint)
            }
            val c2 = phase(t, 0.72f, 0.92f)
            if (c2 > 0f) {
                val glow = ((c2 * 150f).toInt() shl 24) or 0x00F7931A
                credit2Paint.setShadowLayer(density * 7f, 0f, 0f, glow)
                credit2Paint.alpha = (c2 * 255f).toInt()
                canvas.drawText(CREDIT_2, w * 0.5f, credit2Y + (1f - c2) * density * 6f, credit2Paint)
            }

            // 7. Fade to black
            val out = phase(t, 0.92f, 1f)
            if (out > 0f) {
                fadePaint.alpha = (out * 255f).toInt()
                canvas.drawRect(0f, 0f, w, h, fadePaint)
            }
        }
    }
}
