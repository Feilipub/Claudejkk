package btc.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import btc.engine.Scalp30Desk
import btc.engine.SecondFeed

/**
 * Mode 3 — Scalp 30s. Keeps Binance's 1-second BTCUSDT feed and the desk of specialists running, alerts ONCE at the close of every
 * 1-minute candle with the side, and again when the 30 seconds end. It sends no order, reads no broker account and holds no credential.
 * One worker thread owns the desk; the feed posts to it.
 */
class Scalp30Service : Service() {
    private lateinit var prefs: S30Prefs
    private var thread: HandlerThread? = null; private var worker: Handler? = null; private val main = Handler(Looper.getMainLooper())
    private var feed: SecondFeed? = null; private var desk: Scalp30Desk? = null; private var tone: ToneGenerator? = null; private var float: Scalp30Float? = null
    @Volatile private var destroyed = false
    private var guard: ReversalGuard? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); prefs = S30Prefs(this); getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CH, "Scalp 30s ligado", NotificationManager.IMPORTANCE_LOW)); foreground("Ligando…")
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 95) }.getOrNull()
        val t = HandlerThread("scalp30-desk").also { it.start() }; thread = t; val w = Handler(t.looper); worker = w
        val tf = prefs.tf; S30Hub.tf = tf; val d = Scalp30Desk(S30Hub.model(tf), prefs.delaySec); runCatching { d.restore(prefs.history) }; desk = d
        val g = ReversalGuard(this); guard = g
        val f = SecondFeed(S30Hub.SYMBOL, { s -> w.post { d.onSecond(s); if (prefs.revAlert) runCatching { g.offer(s, feed?.now() ?: 0L) } } }, { p, _ -> w.post { d.onPrice(p) } }, backfillSec = if (tf == 5) 1600 else 600); feed = f; f.start()
        S30Hub.running = true; S30Hub.service = this; w.post(loop)
        main.post { if (!destroyed && android.provider.Settings.canDrawOverlays(this)) float = Scalp30Float(this, prefs).also { it.show() } } }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { destroyed = true; worker?.removeCallbacksAndMessages(null); runCatching { feed?.stop() }; runCatching { guard?.stop() }; thread?.quitSafely(); desk?.let { runCatching { prefs.history = it.save() } }
        runCatching { float?.hide() }; main.post { runCatching { float?.hide() }; runCatching { tone?.release() } }; S30Hub.clear(); super.onDestroy() }

    private var lastNote = ""
    private val loop = object : Runnable { override fun run() { if (destroyed) return
        runCatching { val f = feed ?: return@runCatching; val d = desk ?: return@runCatching; d.delaySec = prefs.delaySec
            val v = d.tick(f.now()); S30Hub.view = v; S30Hub.connected = f.connected; S30Hub.note = f.note; S30Hub.latencyMs = f.latencyMs; S30Hub.reconnects = f.reconnects
            d.fresh?.let { s -> if (s.dir != 0 && f.connected) alert(if (s.dir > 0) 1 else 2) }
            d.settled?.let { r -> prefs.history = d.save(); if (prefs.exitAlert && !r.gross.isNaN() && f.connected) alert(3) }
            val line = if (!f.connected) "Sem conexão: " + f.note else (v.active?.let { S30Hub.arrow(it.dir) + " · saia em " + S30Hub.left(((it.exitAt - v.now) / 1000).coerceAtLeast(0)) } ?: "Próximo sinal no fechamento do candle")
            val key = if (v.active != null) "a" + v.active!!.time else line
            if (key != lastNote) { lastNote = key; foreground(line) }
            main.post { float?.update() } }
        worker?.postDelayed(this, 250) } }

    /** The user tapped "entrei": count the result from this instant too. */
    fun userEntered(done: (Boolean) -> Unit) { val w = worker ?: return done(false); w.post { val ok = runCatching { desk?.userEntered(feed?.now() ?: 0L) ?: false }.getOrDefault(false); main.post { done(ok) } } }
    fun clearHistory() { worker?.post { desk?.clearHistory(); prefs.history = "" } }

    /** 1 = COMPRA (one tone), 2 = VENDA (two tones), 3 = the holding time ended (a long low tone). The side is known without looking. */
    private fun alert(kind: Int) { main.post { if (destroyed) return@post
        if (prefs.vibrate) runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(when (kind) { 1 -> longArrayOf(0, 130); 2 -> longArrayOf(0, 90, 90, 90); else -> longArrayOf(0, 350) }, -1)) }
        if (prefs.sound) runCatching { tone?.startTone(when (kind) { 1 -> ToneGenerator.TONE_PROP_BEEP; 2 -> ToneGenerator.TONE_PROP_BEEP2; else -> ToneGenerator.TONE_PROP_NACK }, if (kind == 3) 300 else 180) } } }

    private fun foreground(text: String) { val open = PendingIntent.getActivity(this, 30, Intent(this, Scalp30Activity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH).setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle(S30Hub.name(S30Hub.tf) + " · " + S30Hub.SYMBOL).setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 31, Intent(this, Scalp30Service::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(30, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(30, n) } }
    companion object { const val CH = "scalp30"; const val ACTION_STOP = "btc.overlay.S30_STOP" }
}
