package btc.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.FastReversalStats
import btc.engine.RevAlert
import btc.engine.ReversalWatch
import btc.engine.Sec
import btc.engine.SecondFeed
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi

/**
 * Fast-reversal alert for BTCUSDT, read second by second. The specialists read closed 1-minute candles, so a sharp turn inside a candle
 * reaches them late; this watcher warns the moment the price gives back, in a few seconds, several times its normal move against the
 * recent run. It is detection, not prediction: the banner carries what the lab measured about what came next. It never sends an order.
 */
class ReversalGuard(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper()); private val watch = ReversalWatch(FastReversalStats.model); private val lock = Any()
    private var feed: SecondFeed? = null; private var tone: ToneGenerator? = null; private var banner: LinearLayout? = null; @Volatile private var stopped = false
    private val prefs = S30Prefs(ctx)

    /** Own 1-second feed (modes 1 and 2). Mode 3 already has one and calls [offer] instead. */
    fun start() { tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100) }.getOrNull()
        val f = SecondFeed(S30Hub.SYMBOL, { s -> offer(s, feed?.now() ?: System.currentTimeMillis()) }); feed = f; f.start() }
    fun stop() { stopped = true; runCatching { feed?.stop() }; main.post { hide(); runCatching { tone?.release() } } }

    /** One closed second; [now] = the exchange's time. Old seconds (the backfill) fill the window but never alert. */
    fun offer(s: Sec, now: Long) { val a = synchronized(lock) { watch.onSecond(s) } ?: return; if (stopped || now - a.time > 4_000) return; LiveReversal.last = a; main.post { if (!stopped) show(a) } }

    private fun show(a: RevAlert) {
        if (prefs.vibrate) runCatching { ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 70, 60, 70, 60, 250), -1)) }
        if (prefs.sound) runCatching { (tone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100).also { tone = it }).startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600) }
        if (!android.provider.Settings.canDrawOverlays(ctx)) return
        hide(); val v = view(ctx, a); val wm = ctx.getSystemService(WindowManager::class.java)
        val p = WindowManager.LayoutParams(ctx.dpi(300), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = ctx.dpi(70) }
        v.setOnClickListener { hide() }; runCatching { wm.addView(v, p); banner = v }; main.postDelayed({ if (banner === v) hide() }, 20_000)
    }
    private fun hide() { banner?.let { b -> runCatching { ctx.getSystemService(WindowManager::class.java).removeView(b) } }; banner = null }

    companion object {
        /** What the lab measured for the rule in use, in one sentence for the screens. */
        fun measured(): String { val m = FastReversalStats.model ?: return "O laboratório ainda não mediu este alerta."; val a = m.after[60]
            return "Medido fora da amostra em ${m.n} alertas (cerca de ${String.format(S30Hub.BR, "%.0f", m.perDay)} por dia): 60 s depois o preço seguiu na direção da reversão em ${S30Hub.pct(a?.get(0) ?: Double.NaN, 0)} das vezes, e o alerta chegou em média ${String.format(S30Hub.BR, "%.0f", m.vsClose[1])} s antes do fechamento do candle. O ganho médio de sair no alerta não se distingue de zero: é aviso de movimento forte agora, não previsão." }
        /** The banner. Built here so the look can be rendered and checked without a window. */
        fun view(ctx: Context, a: RevAlert): LinearLayout { val down = a.dir < 0; val color = if (down) Theme.SELL else Theme.BUY; val m = FastReversalStats.model
            fun tv(s: String, size: Float, c: Int, bold: Boolean) = TextView(ctx).apply { text = s; textSize = size; setTextColor(c); typeface = if (bold) Theme.BOLD else Theme.MEDIUM; includeFontPadding = false }
            return LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(14), ctx.dpi(10), ctx.dpi(14), ctx.dpi(10)); background = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(Color.parseColor("#F5140816")); setStroke(ctx.dpi(2), color) }
                addView(tv(if (down) "⚠ REVERSÃO RÁPIDA ▼ PARA BAIXO" else "⚠ REVERSÃO RÁPIDA ▲ PARA CIMA", 15f, color, true))
                addView(tv((if (down) "Caiu " else "Subiu ") + String.format(S30Hub.BR, "%.0f", a.move) + " em ${a.seconds} s, depois de " + (if (down) "subir " else "cair ") + String.format(S30Hub.BR, "%.0f", a.run) + ". " + (if (down) "Comprado? Proteja ou saia." else "Vendido? Proteja ou saia."), 13f, Theme.TEXT, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(4) })
                addView(tv(if (m == null) "sem medição do laboratório" else "É aviso, não previsão: no teste seguiu nessa direção em " + S30Hub.pct(m.after[60]?.get(0) ?: Double.NaN, 0) + " das vezes (60 s). Toque para fechar.", 11f, Theme.MUTED, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(4) }) } }
    }
}

/** The last fast reversal seen, for the screens. */
object LiveReversal { @Volatile var last: RevAlert? = null }
