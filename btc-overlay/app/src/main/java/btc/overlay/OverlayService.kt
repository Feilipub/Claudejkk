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
import btc.engine.BinanceFeed
import btc.engine.Candle
import btc.engine.ConnStatus
import btc.engine.Display
import btc.engine.LiveEngine
import btc.engine.Output
import btc.engine.RobotState
import btc.overlay.ui.OverlayPanel
import btc.overlay.ui.RobotStrip
import android.widget.Toast
import btc.overlay.ui.PanelState
import btc.overlay.ui.Theme.dpi
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/** Foreground service that keeps the floating panel above other apps. */
class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var panel: OverlayPanel
    private lateinit var params: WindowManager.LayoutParams

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("engine").apply { start() }
    private val workerH = Handler(worker.looper)
    private val pending = AtomicReference<Pair<List<Candle>, Boolean>?>(null)

    private lateinit var settings: Settings
    private lateinit var engine: LiveEngine
    private lateinit var log: TradeLog
    private var feed: BinanceFeed? = null
    private var tone: ToneGenerator? = null

    @Volatile private var out: Output? = null
    @Volatile private var conn: ConnStatus? = null
    private var lastAlerted: Display? = null
    private var lastPosDir = 0
    private var lastAttention = false
    private var attentionShown = false
    private var runner: RobotRunner? = null
    private var lastRobotState: RobotState? = null
    private val robotTick = object : Runnable { override fun run() { runCatching { runner?.tick() }; workerH.postDelayed(this, 1000) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this); log = TradeLog(this)
        engine = LiveEngine(settings.engineConfig())
        startInForeground()
        runner = RobotRunner(this, workerH, main) { render() }
        buildOverlay()
        workerH.postDelayed(robotTick, 1000)
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        feed = BinanceFeed(settings.symbol, ::onCandles, { s -> conn = s; main.post(::render) },
            staleMs = engine.config.staleMs).also { it.start() }
        main.post(clock)
    }

    override fun onDestroy() {
        feed?.stop(); LiveState.clear(); workerH.removeCallbacksAndMessages(null); runner?.stop(); RobotHub.clear(); worker.quitSafely(); main.removeCallbacksAndMessages(null)
        runCatching { wm.removeView(panel) }; tone?.release()
        super.onDestroy()
    }

    // ---- feed thread -> worker thread (latest wins, closes never dropped) -> main thread ----

    private fun onCandles(candles: List<Candle>, lastClosed: Boolean) {
        val prev = pending.getAndSet(candles to (lastClosed || pending.get()?.second == true))
        if (prev == null) workerH.post(::compute)
    }

    private fun compute() {
        val (candles, closed) = pending.getAndSet(null) ?: return
        val staleNow = feed?.isStale() == true
        runCatching { runner?.onBtcCandles(candles, closed, staleNow) }
        if (staleNow) { main.post(::render); return }      // never decide on stale data
        val u = engine.updateDetailed(candles, closed, settings.liveTicks, System.currentTimeMillis())
        u.trades.forEach(log::trade)
        for (o in u.committed) {
            if (o.positionDir != 0 && o.positionDir != lastPosDir) log.event("ENTRY", candles.last().openTime, "${o.positionDir} ${o.grade.name} ${o.regime.name}")
            if (o.exitFired) log.event("EXIT_ALERT", candles.last().openTime, o.riskReasons.joinToString(" / "))
            if (o.reversalFired) log.event("REVERSAL", candles.last().openTime, o.reversalReasons.joinToString(" / "))
            if (o.attention && !lastAttention) log.event("ATTENTION", candles.last().openTime, o.riskReasons.joinToString(" / "))
            lastAttention = o.attention
            lastPosDir = o.positionDir
        }
        out = u.display
        LiveState.out = u.display; LiveState.sources = feed?.sources(); LiveState.updatedAt = System.currentTimeMillis()
        main.post(::render)
    }

    // ---- UI ----

    private val clock = object : Runnable { override fun run() { render(); main.postDelayed(this, 1000) } }

    private fun render() {
        val stale = feed?.isStale() ?: true
        val o = out
        val secs = (60 - (System.currentTimeMillis() / 1000) % 60).toInt()
        val ro = RobotHub.output
        panel.apply(PanelState(o, conn, secs, stale, feed?.sources(), ro))
        if (panel.isAttachedToWindow) { val loc = IntArray(2); panel.getLocationOnScreen(loc); RobotHub.panelBox = btc.engine.Box(loc[0], loc[1], loc[0] + panel.width, loc[1] + panel.height) }
        // the robot asks for attention: approval needed, or leave the trade
        val rs = ro?.state
        if (rs != lastRobotState) {
            if (settings.vibrate && (rs == RobotState.SAIA || rs == RobotState.PREPARANDO))
                getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(if (rs == RobotState.SAIA) longArrayOf(0, 250, 100, 250, 100, 250) else longArrayOf(0, 120, 80, 120), -1))
            if (settings.sound && rs == RobotState.SAIA) tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
            lastRobotState = rs
        }
        LiveState.conn = conn; LiveState.stale = stale
        // exit level 1 (ATENÇÃO): one short vibration when it starts; risk is evaluated in real time on the forming candle
        val att = o != null && !stale && o.attention
        if (att && !attentionShown && settings.vibrate) getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
        attentionShown = att
        val d = if (o == null || stale) null else o.display
        if (d != null && d != lastAlerted && d != Display.AGUARDANDO) {
            if (lastAlerted != null) alert(d)
            lastAlerted = d
        }
    }

    private fun alert(d: Display) {
        if (settings.vibrate) {
            val pattern = when (d) {
                Display.SAIA -> longArrayOf(0, 250, 100, 250, 100, 250)
                Display.REVERSAO -> longArrayOf(0, 60, 60, 60)
                else -> longArrayOf(0, 90, 70, 90)
            }
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
        if (settings.sound) tone?.startTone(if (d == Display.SAIA) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP, 180)
    }

    private fun buildOverlay() {
        wm = getSystemService(WindowManager::class.java)
        panel = OverlayPanel(this, settings.symbol, robotListener) {
            startActivity(Intent(this, IndicatorsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        params = WindowManager.LayoutParams(
            dpi(PANEL_W), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dpi(12); y = dpi(180) }
        panel.setOnTouchListener(DragListener())
        wm.addView(panel, params)
        render()
    }

    private fun toast(s: String) { if (s.isNotEmpty()) Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    /** Buttons of the robot section of the panel. */
    private val robotListener = object : RobotStrip.Listener {
        override fun startPause() { val c = RobotHub.controller ?: return; val o = RobotHub.output
            if (o == null || o.state == RobotState.PAUSADO) { if (o?.blocks?.any { "EMERGÊNCIA" in it } == true) c.clearEmergency(); c.start() } else c.pause() }
        override fun auto() { val c = RobotHub.controller ?: return; val on = RobotHub.output?.autoEnabled != true
            c.setAuto(on) { why -> toast(if (why != null) "Execução automática não ativada: $why" else if (on) "Execução automática LIGADA" else "Modo manual") } }
        override fun approve() { RobotHub.controller?.approve { toast(it.message) } }
        override fun close() { RobotHub.controller?.closePosition { toast(it) } }
        override fun emergency() { RobotHub.controller?.emergency { toast("EMERGÊNCIA: " + it.joinToString("; ")) } }
        override fun warRoom() { startActivity(Intent(this@OverlayService, WarRoomActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Drag to move; pinch with two fingers to resize; tap toggles compact mode; long-press (1.5 s) closes the overlay. */
    private inner class DragListener : View.OnTouchListener {
        private var sx = 0f; private var sy = 0f; private var px = 0; private var py = 0
        private var downAt = 0L; private var moved = false
        private val longPress = Runnable { stopSelf() }
        private var pinch = 0f; private var pinchW = 0
        private fun spread(e: MotionEvent) = kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (e.pointerCount >= 2) {                      // pinch: resize between 220 and 360 dp
                main.removeCallbacks(longPress); moved = true
                if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN || pinch == 0f) { pinch = spread(e); pinchW = panel.width }
                else if (e.actionMasked == MotionEvent.ACTION_MOVE && pinch > 0f && !panel.compact) {
                    params.width = (pinchW * spread(e) / pinch).toInt().coerceIn(dpi(220), dpi(360)); wm.updateViewLayout(panel, params)
                }
                return true
            }
            pinch = 0f
            when (e.actionMasked) {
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
                        params.width = if (panel.compact) WindowManager.LayoutParams.WRAP_CONTENT else dpi(PANEL_W)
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
            .setContentTitle("BTC Signal 4.0 ativo")
            .setContentText("Segure o painel por 1,5 s para fechar")
            .setSmallIcon(android.R.drawable.ic_menu_compass).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    companion object { const val PANEL_W = 272 }
}
