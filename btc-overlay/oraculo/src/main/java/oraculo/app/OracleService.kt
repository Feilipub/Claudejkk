package oraculo.app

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
import btc.engine.BinanceFeed
import btc.engine.Candle
import btc.engine.ConnStatus
import btc.engine.Instrument
import btc.engine.NcFeatures
import btc.engine.NcStage
import btc.engine.OracleLevel
import btc.engine.OracleStation

/**
 * The continuous intelligence cycle: one live feed and one [OracleStation] per asset. Every update of the feed is validated, the
 * indicators and the two brains are recomputed on a worker thread, the result is published to [Hub], settled forecasts and closed
 * virtual operations go to the database, and a change of the operational message alerts the user. It sends no order.
 */
class OracleService : Service() {
    private class Line(val asset: Assets.Asset) { var feed: BinanceFeed? = null; var station: OracleStation? = null; var conn: ConnStatus? = null
        val pending = java.util.concurrent.atomic.AtomicReference<Pair<List<Candle>, Boolean>?>(null); var last: Pair<List<Candle>, Boolean>? = null
        var action = "AGUARDAR"; var saved = 0; var alertedTarget = 0L; var note = "" }
    private lateinit var prefs: Prefs; private lateinit var store: Store
    private var thread: HandlerThread? = null; private var worker: Handler? = null; private val main = Handler(Looper.getMainLooper()); private var tone: ToneGenerator? = null
    private val lines = Assets.all.map { Line(it) }
    @Volatile private var destroyed = false
    private var floats: Floats? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); prefs = Prefs(this); Ui.apply(prefs.theme); store = Store(this); channels(); foreground("Ligando os motores…")
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        val t = HandlerThread("oraculo-cycle").also { it.start() }; thread = t; val w = Handler(t.looper); worker = w
        for (l in lines) { l.station = station(l.asset)
            // gold has no futures stream of its own here: only the spot candles of the reference token
            val f = if (l.asset.symbol == "BTCUSDT") BinanceFeed(l.asset.feed, { c, closed -> offer(l, c, closed) }, { s -> l.conn = s })
                else BinanceFeed(l.asset.feed, { c, closed -> offer(l, c, closed) }, { s -> l.conn = s }, staleMs = 20_000, futRestHosts = emptyList(), futWsHosts = emptyList())
            l.feed = f; f.start() }
        floats = Floats(this, prefs).also { it.sync() }
        Hub.running = true; Hub.service = this; Hub.startedAt = System.currentTimeMillis(); w.postDelayed(tick, 1000) }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { destroyed = true; worker?.removeCallbacksAndMessages(null); for (l in lines) runCatching { l.feed?.stop() }; thread?.quitSafely()
        runCatching { floats?.close() }; main.post { runCatching { tone?.release() } }; Hub.clear(); super.onDestroy() }

    private fun station(a: Assets.Asset) = OracleStation(if (a.symbol == "BTCUSDT") Instrument.BTCUSDT else Instrument.XAUUSD, a.source, Assets.pack(a.symbol), OracleLevel.entries[prefs.level], guide = NcLab.of(a.symbol).guide(Assets.pack(a.symbol))).also { it.oracle.cost = prefs.cost(a.symbol); it.useGuided = prefs.scalpEngine == 0 && it.guided != null }
    /** Settings changed: the scalping brain restarts with the new level; the next-candle brain and both histories are untouched. */
    fun applySettings() { worker?.post { for (l in lines) { l.station?.oracle?.let { it.level = OracleLevel.entries[prefs.level]; it.cost = prefs.cost(l.asset.symbol) }; l.station?.let { it.useGuided = prefs.scalpEngine == 0 && it.guided != null } } }; syncWindows() }
    /** Opens or closes the floating windows to match the settings and the permission. */
    fun syncWindows() { main.post { if (!destroyed) floats?.sync() } }

    private fun offer(l: Line, c: List<Candle>, closed: Boolean) { Hub.updates.merge(l.asset.symbol, 1L, Long::plus)
        if (l.pending.getAndSet(c to closed) == null) worker?.post { compute(l) } }
    /** Once a second each asset is recomputed on its last candles even when no trade arrived, so the stage of the forecast and the data checks follow the clock. */
    private val tick = object : Runnable { override fun run() { if (destroyed) return; for (l in lines) if (l.pending.get() == null) l.last?.let { compute(l, it) }
        status(); main.post { if (!destroyed) floats?.update() }; worker?.postDelayed(this, 1000) } }

    private fun compute(l: Line, given: Pair<List<Candle>, Boolean>? = null) {
        val (cs, closed) = given ?: l.pending.getAndSet(null) ?: return; val st = l.station ?: return; val f = l.feed ?: return; if (destroyed || cs.isEmpty()) return
        if (given == null) l.last = cs to closed
        runCatching { val t0 = System.nanoTime(); val now = f.now(); val live = l.conn?.state == ConnStatus.State.AO_VIVO
            val (v, said) = st.update(cs, closed, now, live, f.isStale(), f.feedLatency)
            Hub.computeMicros[l.asset.symbol] = (System.nanoTime() - t0) / 1000; Hub.views = Hub.views + (l.asset.symbol to v)
            Hub.conn = Hub.conn + (l.asset.symbol to (l.conn?.let { c -> when (c.state) { ConnStatus.State.AO_VIVO -> "ao vivo" + (c.latencyMs?.let { " · $it ms" } ?: ""); ConnStatus.State.ATRASADO -> "atrasado"; ConnStatus.State.RECONECTANDO -> "reconectando"; else -> "conectando" } + (if (c.note.isNotEmpty()) " · " + c.note else "") } ?: "conectando"))
            for (t in st.drainTrades()) store.addTrade(l.asset.symbol, t)
            while (l.saved < st.next.settledCount) { val k = st.next.settledCount - l.saved - 1; val s = st.next.history.elementAtOrNull(k); l.saved++; if (s == null) continue
                val i = cs.indexOfLast { it.openTime == s.f.target - 60_000L }; val prev = if (i > 15) NcFeatures.label(cs[i], NcFeatures.atr(cs, i - 1)) else 0; store.addPred(s, prev) }
            val a = v.signal.action; val shown = prefs.bothAssets || prefs.asset == l.asset.symbol
            if (a != l.action) { val was = l.action; l.action = a; main.post { if (!destroyed) floats?.update() }
                if (a != "AGUARDAR" && !a.startsWith("MANTER")) { store.addSignal(now, l.asset.symbol, a, v.signal.reason, v.price); if (prefs.scalpAlert && shown) alert(l.asset, a, v.signal.dir, Ui.px(v.price, l.asset.symbol)) }
                else if (was.startsWith("ENTRAR") && a.startsWith("MANTER")) { /* same operation, no new alert */ } }
            val nc = v.next
            if (nc != null && nc.stage == NcStage.FINAL && nc.target != l.alertedTarget) { l.alertedTarget = nc.target
                val rank = when (nc.confidence) { "MUITO ALTA", "ALTA" -> 2; "MODERADA" -> 1; else -> 0 }
                if (prefs.nextAlert && shown && nc.call != 0 && rank >= prefs.nextMinConf && nc.trained) alert(l.asset, "PRÓXIMA VELA: " + nc.callLabel + " " + Ui.pct(maxOf(nc.up, nc.down)), nc.call, "previsão, não confirmação", soft = true) }
            for (m in said) if (m.command == btc.engine.OracleCommand.ATENCAO) store.addSignal(now, l.asset.symbol, "ATENÇÃO", m.text, v.price)
        }.onFailure { l.note = it.javaClass.simpleName + ": " + (it.message ?: "") }
    }

    private var lastLine = ""
    private fun status() { val v = Hub.views[prefs.asset]; val line = if (v == null) "Conectando…" else v.signal.action + " · " + prefs.asset + (v.next?.let { " · próxima vela " + it.callLabel } ?: "")
        if (line != lastLine) { lastLine = line; foreground(line) } }

    private fun alert(a: Assets.Asset, title: String, dir: Int, detail: String, soft: Boolean = false) { main.post { if (destroyed) return@post
        if (prefs.vibrate) runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(if (soft) longArrayOf(0, 40) else if (dir > 0) longArrayOf(0, 140) else if (dir < 0) longArrayOf(0, 90, 90, 90) else longArrayOf(0, 60, 60, 60, 60, 60), -1)) }
        // one tone for buy, two for sell, a different one for attention and exit: the side is known without looking
        if (prefs.sound) runCatching { tone?.startTone(if (soft) ToneGenerator.TONE_PROP_ACK else if (dir > 0 && "ENTRAR" in title) ToneGenerator.TONE_PROP_BEEP else if (dir < 0 && "ENTRAR" in title) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_NACK, if (soft) 80 else 200) }
        if (!soft) runCatching { val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            getSystemService(NotificationManager::class.java).notify(if (a.symbol == "BTCUSDT") 11 else 12, Notification.Builder(this, CH_SIG).setSmallIcon(R.drawable.ic_oraculo).setContentTitle(a.label + " · " + title).setContentText(detail + " · análise, não ordem").setAutoCancel(true).setContentIntent(open).build()) } } }

    private fun channels() { val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Oráculo ligado", NotificationManager.IMPORTANCE_LOW)); nm.createNotificationChannel(NotificationChannel(CH_SIG, "Sinais do Oráculo", NotificationManager.IMPORTANCE_HIGH)) }
    private fun foreground(text: String) { val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_oraculo).setContentTitle("Oráculo").setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 1, Intent(this, OracleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n) } }
    fun notes() = lines.filter { it.note.isNotEmpty() }.joinToString(" · ") { it.asset.symbol + ": " + it.note }
    companion object { const val CH = "run"; const val CH_SIG = "sig"; const val ACTION_STOP = "oraculo.app.STOP" }
}
