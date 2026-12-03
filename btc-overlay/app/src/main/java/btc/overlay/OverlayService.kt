package btc.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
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
import btc.engine.Candle
import btc.engine.Consensus
import btc.engine.Signal
import btc.engine.Tally
import btc.overlay.ui.OverlayPanel
import btc.overlay.ui.PanelState
import btc.overlay.ui.Theme.dpi
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Foreground service that keeps the floating COMPRA/VENDA panel above other apps. */
class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var panel: OverlayPanel
    private lateinit var params: WindowManager.LayoutParams

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("consensus").apply { start() }
    private val workerH = Handler(worker.looper)
    private val pending = AtomicReference<Pair<List<Candle>, Boolean>?>(null)

    private lateinit var settings: Settings
    private lateinit var consensus: Consensus
    private var feed: BinanceFeed? = null
    private var warmedUp = false
    private var alerted = Signal.NEUTRO
    private var tone: ToneGenerator? = null

    // last computed values, read on the main thread
    @Volatile private var status: String? = "Conectando…"
    @Volatile private var votes = IntArray(0)
    @Volatile private var price: Double? = null
    @Volatile private var forming: Signal? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        consensus = Consensus(settings.threshold)
        startInForeground()
        buildOverlay()
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        feed = BinanceFeed(settings.symbol, ::onCandles) { s ->
            status = if (s == "Ao vivo") null else s; main.post(::render)
        }.also { it.start() }
        main.post(clock)
    }

    override fun onDestroy() {
        feed?.stop(); worker.quitSafely(); main.removeCallbacksAndMessages(null)
        runCatching { wm.removeView(panel) }; tone?.release()
        super.onDestroy()
    }

    // ---- data path: feed thread -> worker thread (latest update wins) -> main thread ----

    private fun onCandles(candles: List<Candle>, closed: Boolean) {
        // A candle-close event is never dropped; ticks in between may be coalesced.
        val prev = pending.getAndSet(candles to (closed || pending.get()?.second == true))
        if (prev == null) workerH.post(::compute)
    }

    private fun compute() {
        val (candles, closed) = pending.getAndSet(null) ?: return
        if (!warmedUp) { warmUp(candles); warmedUp = true }
        val v = consensus.lastVotes(candles)
        val tally = consensus.tally(v)
        if (settings.liveTicks || closed) consensus.update(tally)
        votes = v; price = candles.last().close; forming = consensus.peek(tally)
        main.post(::render)
    }

    /** Replays closed history so the panel opens with the position the rule holds right now. */
    private fun warmUp(candles: List<Candle>) {
        val closedBars = candles.dropLast(1)
        val m = Consensus.voteMatrix(closedBars, consensus.indicators)
        for (i in 50 until closedBars.size) {
            var b = 0; var s = 0
            for (k in m.indices) { val x = m[k][i]; if (x > 0) b++ else if (x < 0) s++ }
            consensus.update(Tally(b, s, m.size))
        }
        alerted = consensus.signal
    }

    // ---- UI ----

    private val clock = object : Runnable {
        override fun run() { render(); main.postDelayed(this, 1000) }
    }

    private fun render() {
        val sig = consensus.signal
        if (sig != alerted && sig != Signal.NEUTRO) { alert(); alerted = sig }
        val secs = (60 - (System.currentTimeMillis() / 1000) % 60).toInt()
        panel.apply(PanelState(sig, votes, consensus.threshold, price, secs, if (settings.liveTicks) null else forming, status))
    }

    private fun alert() {
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 90, 70, 90), -1))
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
    }

    private fun buildOverlay() {
        wm = getSystemService(WindowManager::class.java)
        panel = OverlayPanel(this, settings.symbol)
        params = WindowManager.LayoutParams(
            dpi(232), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dpi(12); y = dpi(180) }
        panel.setOnTouchListener(DragListener())
        wm.addView(panel, params)
        render()
    }

    /** Drag to move; tap toggles compact mode; long-press (1.5 s) closes the overlay. */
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
                    if (moved) { params.x = px + dx.toInt(); params.y = py + dy.toInt(); wm.updateViewLayout(panel, params) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (!moved && e.eventTime - downAt < 400) {
                        panel.compact = !panel.compact
                        params.width = if (panel.compact) WindowManager.LayoutParams.WRAP_CONTENT else dpi(232)
                        wm.updateViewLayout(panel, params)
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
