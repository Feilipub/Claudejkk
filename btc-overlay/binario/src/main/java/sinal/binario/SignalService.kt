package sinal.binario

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
import btc.engine.BinaryDesk
import btc.engine.BinaryStats
import btc.engine.SecondFeed

/**
 * Keeps the 1-second price feed and the desk running while the user is in the broker's app, and alerts once per minute with the signal.
 * It sends no order, reads no broker account and holds no credential. One worker thread owns the desk; the feed posts to it.
 */
class SignalService : Service() {
    private lateinit var prefs: BinPrefs
    private var thread: HandlerThread? = null; private var worker: Handler? = null; private val main = Handler(Looper.getMainLooper())
    private var feed: SecondFeed? = null; private var desk: BinaryDesk? = null; private var tone: ToneGenerator? = null; private var float: BinFloat? = null
    @Volatile private var destroyed = false

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); prefs = BinPrefs(this); channels(); foreground("Ligando…")
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        val t = HandlerThread("sinal30-desk").also { it.start() }; thread = t; val w = Handler(t.looper); worker = w
        val d = BinaryDesk(BinaryStats.pairs[BinHub.STATS], prefs.delaySec, fxHours = true); runCatching { d.restore(prefs.history) }; desk = d
        val f = SecondFeed(BinHub.SYMBOL, { s -> w.post { d.onSecond(s) } }, { p, _ -> w.post { d.onPrice(p) } }, mid = true); feed = f; f.start()
        BinHub.running = true; BinHub.service = this; w.post(loop); applyFloat() }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { destroyed = true; worker?.removeCallbacksAndMessages(null); runCatching { feed?.stop() }; thread?.quitSafely(); desk?.let { runCatching { prefs.history = it.save() } }
        main.post { runCatching { float?.hide() }; runCatching { tone?.release() } }; BinHub.clear(); super.onDestroy() }

    private var lastNote = ""
    private val loop = object : Runnable { override fun run() { if (destroyed) return
        runCatching { val f = feed ?: return@runCatching; val d = desk ?: return@runCatching; d.delaySec = prefs.delaySec
            val v = d.tick(f.now()); BinHub.view = v; BinHub.connected = f.connected; BinHub.synced = f.synced; BinHub.note = f.note; BinHub.latencyMs = f.latencyMs; BinHub.reconnects = f.reconnects; BinHub.spread = f.spread
            d.fresh?.let { s -> if (s.dir != 0 && f.connected) alert(s.dir) }
            if (d.settled != null) prefs.history = d.save()
            val line = if (!f.connected) "Sem conexão: " + f.note else if (v.marketClosed) "Mercado de câmbio fechado" else (v.signal?.let { Ui.arrow(it.dir) + " · " + BinHub.ASSET } ?: "Aguardando o fechamento do candle")
            if (line != lastNote) { lastNote = line; foreground(line) }
            main.post { float?.update() } }
        worker?.postDelayed(this, 250) } }

    /** The user tapped "entrei": count the result from this instant too. */
    fun userEntered(done: (Boolean) -> Unit) { val w = worker ?: return done(false); w.post { val ok = runCatching { desk?.userEntered(feed?.now() ?: 0L) ?: false }.getOrDefault(false); main.post { done(ok) } } }
    fun clearHistory() { worker?.post { desk?.clearHistory(); prefs.history = "" } }
    fun applyFloat() { main.post { if (destroyed) return@post
        if (prefs.floating && android.provider.Settings.canDrawOverlays(this)) { if (float == null) float = BinFloat(this, prefs).also { it.show() } } else { float?.hide(); float = null } } }

    private fun alert(dir: Int) { main.post { if (destroyed) return@post
        if (prefs.vibrate) runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(if (dir > 0) longArrayOf(0, 120) else longArrayOf(0, 90, 90, 90), -1)) }
        // one short tone for ACIMA, two for ABAIXO: the side is known without looking
        if (prefs.sound) runCatching { tone?.startTone(if (dir > 0) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_BEEP2, 180) } } }

    private fun channels() { getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CH, "Sinal 30s ligado", NotificationManager.IMPORTANCE_LOW)) }
    private fun foreground(text: String) { val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_bin).setContentTitle("Sinal 30s · " + BinHub.ASSET).setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 1, Intent(this, SignalService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n) } }
    companion object { const val CH = "run"; const val ACTION_STOP = "sinal.binario.STOP" }
}
