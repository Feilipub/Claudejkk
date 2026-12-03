package btc.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.Candle
import btc.engine.Consensus
import btc.engine.Signal
import btc.engine.Tally
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Foreground service that draws the floating COMPRA/VENDA panel over other apps. */
class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var signalText: TextView
    private lateinit var detailText: TextView
    private lateinit var barBuy: View
    private lateinit var barSell: View
    private lateinit var bars: LinearLayout
    private lateinit var details: LinearLayout
    private lateinit var params: WindowManager.LayoutParams
    private val bg = GradientDrawable().apply { cornerRadius = 28f }

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("consensus").apply { start() }
    private val workerH = Handler(worker.looper)
    private val pending = AtomicReference<Pair<List<Candle>, Boolean>?>(null)

    private lateinit var settings: Settings
    private lateinit var consensus: Consensus
    private var feed: BinanceFeed? = null
    private var warmedUp = false
    private var lastShown = Signal.NEUTRO
    private var status = "Conectando..."
    private var lastBarTime = 0L
    private var tone: ToneGenerator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        consensus = Consensus(settings.threshold)
        startInForeground()
        buildOverlay()
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        feed = BinanceFeed(settings.symbol, ::onCandles) { s -> status = s; main.post { render(null, null, null) } }
            .also { it.start() }
        main.post(clock)
    }

    override fun onDestroy() {
        feed?.stop(); worker.quitSafely(); main.removeCallbacksAndMessages(null)
        runCatching { wm.removeView(root) }; tone?.release()
        super.onDestroy()
    }

    // ---- data path: feed thread -> worker thread (latest update wins) -> main thread ----

    private fun onCandles(candles: List<Candle>, closed: Boolean) {
        // Never drop a candle-close event; ticks in between may be coalesced.
        val prev = pending.getAndSet(candles to (closed || pending.get()?.second == true))
        if (prev == null) workerH.post(::compute)
    }

    private fun compute() {
        val (candles, closed) = pending.getAndSet(null) ?: return
        if (!warmedUp) { warmUp(candles); warmedUp = true }
        val tally = consensus.tally(consensus.lastVotes(candles))
        val sig = when {
            settings.liveTicks || closed -> consensus.update(tally)
            else -> consensus.signal
        }
        val forming = consensus.peek(tally)
        lastBarTime = candles.last().openTime
        val price = candles.last().close
        main.post { render(sig, tally, price, forming) }
    }

    /** Replays closed history so the panel starts with the signal the rule would hold now. */
    private fun warmUp(candles: List<Candle>) {
        val closedBars = candles.dropLast(1)
        val m = Consensus.voteMatrix(closedBars, consensus.indicators)
        for (i in 50 until closedBars.size) {
            var b = 0; var s = 0
            for (k in m.indices) { val v = m[k][i]; if (v > 0) b++ else if (v < 0) s++ }
            consensus.update(Tally(b, s, m.size))
        }
        lastShown = consensus.signal
    }

    // ---- UI ----

    private var lastTally: Tally? = null
    private var lastPrice: Double? = null
    private var lastForming: Signal? = null

    private val clock = object : Runnable {
        override fun run() { render(null, null, null); main.postDelayed(this, 1000) }
    }

    private fun render(sig: Signal?, tally: Tally?, price: Double?, forming: Signal? = null) {
        if (tally != null) { lastTally = tally; lastPrice = price; lastForming = forming }
        val s = sig ?: consensus.signal
        if (sig != null && s != lastShown && s != Signal.NEUTRO) { alert(); lastShown = s }

        when (s) {
            Signal.COMPRA -> { bg.setColor(Color.rgb(22, 163, 74)); signalText.text = "▲ COMPRA" }
            Signal.VENDA -> { bg.setColor(Color.rgb(220, 38, 38)); signalText.text = "▼ VENDA" }
            Signal.NEUTRO -> { bg.setColor(Color.rgb(64, 64, 64)); signalText.text = "AGUARDE" }
        }
        val t = lastTally
        val secs = 60 - ((System.currentTimeMillis() / 1000) % 60)
        detailText.text = if (t == null) status else buildString {
            append(String.format(Locale.US, "▲%d  ▼%d  de %d", t.buy, t.sell, t.total))
            lastPrice?.let { append(String.format(Locale.US, "   %.2f", it)) }
            append("\nvela fecha em ${secs}s")
            val f = lastForming
            if (!settings.liveTicks && f != null && f != s && f != Signal.NEUTRO) append("  · virando p/ ${f.name}")
            if (status != "Ao vivo") append("\n$status")
        }
        if (t != null) {
            (barBuy.layoutParams as LinearLayout.LayoutParams).weight = t.buy.toFloat() + 0.01f
            (barSell.layoutParams as LinearLayout.LayoutParams).weight = t.sell.toFloat() + 0.01f
            bars.requestLayout()
        }
    }

    private fun alert() {
        val vib = getSystemService(Vibrator::class.java)
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 80, 120), -1))
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 200)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildOverlay() {
        wm = getSystemService(WindowManager::class.java)
        signalText = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 26f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }
        detailText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 11f; gravity = Gravity.CENTER }
        barBuy = View(this).apply { setBackgroundColor(Color.rgb(134, 239, 172)) }
        barSell = View(this).apply { setBackgroundColor(Color.rgb(252, 165, 165)) }
        bars = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(barBuy, LinearLayout.LayoutParams(0, dp(5), 1f))
            addView(barSell, LinearLayout.LayoutParams(0, dp(5), 1f))
        }
        details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bars, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(5)).apply { topMargin = dp(4) })
            addView(detailText)
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = bg; alpha = 0.92f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            addView(signalText); addView(details)
        }
        params = WindowManager.LayoutParams(
            dp(190), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(200) }
        root.setOnTouchListener(DragListener())
        wm.addView(root, params)
        render(null, null, null)
    }

    /** Drag to move; tap toggles compact mode; long-press closes the overlay. */
    private inner class DragListener : View.OnTouchListener {
        private var sx = 0f; private var sy = 0f; private var px = 0; private var py = 0
        private var downAt = 0L; private var moved = false
        private val longPress = Runnable { stopSelf() }
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; px = params.x; py = params.y; downAt = e.eventTime; moved = false
                    main.postDelayed(longPress, 1500)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) > 12 || abs(dy) > 12) { moved = true; main.removeCallbacks(longPress) }
                    if (moved) { params.x = px + dx.toInt(); params.y = py + dy.toInt(); wm.updateViewLayout(root, params) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (!moved && e.eventTime - downAt < 400) {
                        details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }
                }
            }
            return true
        }
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("overlay", "Sinal flutuante", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "overlay")
            .setContentTitle("BTC Sinal ativo")
            .setContentText("Segure o painel por 1,5 s para fechar")
            .setSmallIcon(android.R.drawable.ic_menu_compass).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }
}
