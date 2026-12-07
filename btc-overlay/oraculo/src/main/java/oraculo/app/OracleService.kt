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
import btc.engine.BoardStation
import btc.engine.NcStage

/**
 * The continuous cycle of the binary desk: one live feed and one [BoardStation] (100 specialists, four expiries) per asset. Every
 * update of the feed is validated and recomputed on a worker thread, the result is published to [Hub], each forecast that was
 * frozen when its candle opened is settled and stored, the specialists' memory is saved, and the final forecast of the expiry on
 * screen alerts the user when it recommends a side. It sends no order.
 */
class OracleService : Service() {
    private class Line(val asset: Assets.Asset) { var feed: BinanceFeed? = null; var station: BoardStation? = null; var conn: ConnStatus? = null
        val pending = java.util.concurrent.atomic.AtomicReference<Pair<List<Candle>, Boolean>?>(null); var last: Pair<List<Candle>, Boolean>? = null
        var alertedTarget = 0L; var note = ""; var block: String? = ""; var call = 0 }
    private lateinit var prefs: Prefs; private lateinit var store: Store
    private var thread: HandlerThread? = null; private var worker: Handler? = null; private val main = Handler(Looper.getMainLooper()); private var tone: ToneGenerator? = null
    private val lines = Assets.all.map { Line(it) }
    @Volatile private var destroyed = false
    private var floats: Floats? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); prefs = Prefs(this); Ui.apply(prefs.theme); store = Store(this); channels(); foreground("Ligando os motores…")
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        val t = HandlerThread("oraculo-cycle").also { it.start() }; thread = t; val w = Handler(t.looper); worker = w
        for (l in lines) {
            // gold has no futures stream of its own here: only the spot candles of the reference token
            val f = if (l.asset.symbol == "BTCUSDT") BinanceFeed(l.asset.feed, { c, closed -> offer(l, c, closed) }, { s -> l.conn = s })
                else BinanceFeed(l.asset.feed, { c, closed -> offer(l, c, closed) }, { s -> l.conn = s }, staleMs = 20_000, futRestHosts = emptyList(), futWsHosts = emptyList())
            l.feed = f
            // the packs are parsed on the worker thread (they are large); the feed starts once the station exists
            w.post { runCatching { val st = BoardStation(l.asset.symbol, l.asset.source, Assets.lab(l.asset.symbol), Assets.neutral(l.asset.symbol)); store.loadMem(l.asset.symbol, st.engine.memory); l.station = st; f.start() }.onFailure { l.note = "falha ao carregar os modelos: " + it.javaClass.simpleName } } }
        floats = Floats(this, prefs).also { it.sync() }
        Hub.running = true; Hub.service = this; Hub.startedAt = System.currentTimeMillis(); store.addLog(System.currentTimeMillis(), "", "MOTORES", "ligados"); w.postDelayed(tick, 1000) }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int { if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }; return START_STICKY }
    override fun onDestroy() { destroyed = true; worker?.removeCallbacksAndMessages(null); for (l in lines) runCatching { l.feed?.stop() }; for (l in lines) l.station?.let { runCatching { store.saveMem(l.asset.symbol, it.engine.memory) } }; thread?.quitSafely()
        runCatching { store.addLog(System.currentTimeMillis(), "", "MOTORES", "desligados") }; runCatching { floats?.close() }; main.post { runCatching { tone?.release() } }; Hub.clear(); super.onDestroy() }

    /** Settings changed: the payout and the expiry are read on the next cycle; the windows follow at once. */
    fun applySettings() { syncWindows() }
    /** Opens or closes the floating window to match the settings and the permission. */
    fun syncWindows() { main.post { if (!destroyed) floats?.sync() } }

    private fun offer(l: Line, c: List<Candle>, closed: Boolean) { Hub.updates.merge(l.asset.symbol, 1L, Long::plus)
        if (l.pending.getAndSet(c to closed) == null) worker?.post { compute(l) } }
    /** Once a second each asset is recomputed on its last candles even when no trade arrived, so the stage of the forecast and the data checks follow the clock. */
    private val tick = object : Runnable { override fun run() { if (destroyed) return; for (l in lines) if (l.pending.get() == null) l.last?.let { compute(l, it) }
        status(); main.post { if (!destroyed) floats?.update() }; worker?.postDelayed(this, 1000) } }

    private fun compute(l: Line, given: Pair<List<Candle>, Boolean>? = null) {
        val (cs, closed) = given ?: l.pending.getAndSet(null) ?: return; val st = l.station ?: return; val f = l.feed ?: return; if (destroyed || cs.isEmpty()) return
        if (given == null) l.last = cs to closed
        runCatching { val t0 = System.nanoTime(); val now = f.now(); val live = l.conn?.state == ConnStatus.State.AO_VIVO; val sym = l.asset.symbol; val payout = prefs.payout / 100.0
            val v = st.update(cs, closed, now, live, f.isStale(), f.feedLatency, payout)
            Hub.computeMicros[sym] = (System.nanoTime() - t0) / 1000; Hub.views = Hub.views + (sym to v)
            Hub.conn = Hub.conn + (sym to (l.conn?.let { c -> when (c.state) { ConnStatus.State.AO_VIVO -> "ao vivo" + (c.latencyMs?.let { " · $it ms" } ?: ""); ConnStatus.State.ATRASADO -> "atrasado"; ConnStatus.State.RECONECTANDO -> "reconectando"; else -> "conectando" } + (if (c.note.isNotEmpty()) " · " + c.note else "") } ?: "conectando"))
            val done = st.drain(); for (s in done) store.addBin(s, payout, l.asset.source); if (done.isNotEmpty()) store.saveMem(sym, st.engine.memory)
            if (v.block != l.block) { l.block = v.block; store.addLog(now, sym, if (v.block == null) "DADOS" else "BLOQUEIO", v.block ?: "dados válidos: previsões liberadas") }
            val h = prefs.expiry; val fc = v.forecasts.getOrNull(h); val shown = prefs.bothAssets || prefs.asset == sym; val call = v.side(h) * 10 + (if (v.block == null) fc?.level ?: 0 else 0)
            if (call != l.call) { l.call = call; main.post { if (!destroyed) floats?.update() } }
            // every final forecast concludes a side; the alert sounds from the strength the user chose
            if (fc != null && v.block == null && fc.stage == NcStage.FINAL && fc.target != l.alertedTarget) { l.alertedTarget = fc.target
                if (fc.level >= prefs.alertLevel) { val hit = st.lab.hz.getOrNull(h)?.bands?.getOrNull(fc.level)?.takeIf { it[0] > 0 }?.let { it[1] / it[0] }
                    store.addLog(now, sym, fc.callLabel, "exp. ${fc.expiry} min · força ${fc.strength}" + (hit?.let { " (no teste " + Ui.pct(it, 1) + ")" } ?: "") + " · ${fc.inFavour} de ${fc.active} especialistas a favor" + (if (fc.pays) " · cobre o payout" else ""))
                    if (prefs.alert && shown) alert(l.asset, Ui.arrow(fc.side) + fc.callLabel + " · força ${fc.strength} · exp. ${fc.expiry} min", fc.side, (hit?.let { "no teste esta força acertou " + Ui.pct(it, 1) + " · " } ?: "") + "previsão, não ordem") } }
        }.onFailure { l.note = it.javaClass.simpleName + ": " + (it.message ?: "") }
    }

    private var lastLine = ""
    private fun status() { val v = Hub.views[prefs.asset]; val h = prefs.expiry; val line = if (v == null) "Conectando…" else if (v.block != null) prefs.asset + " · bloqueado: dados" else prefs.asset + " · exp. ${btc.engine.Board.EXPIRY[h]} min · " + (v.forecasts.getOrNull(h)?.let { Ui.arrow(it.side) + it.callLabel + " · força " + it.strength } ?: "aquecendo")
        if (line != lastLine) { lastLine = line; foreground(line) } }

    private fun alert(a: Assets.Asset, title: String, dir: Int, detail: String) { main.post { if (destroyed) return@post
        // one pulse and one tone for buy, two for sell: the side is known without looking
        if (prefs.vibrate) runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(if (dir > 0) longArrayOf(0, 140) else longArrayOf(0, 90, 90, 90), -1)) }
        if (prefs.sound) runCatching { tone?.startTone(if (dir > 0) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_BEEP2, 200) }
        runCatching { val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            getSystemService(NotificationManager::class.java).notify(if (a.symbol == "BTCUSDT") 11 else 12, Notification.Builder(this, CH_SIG).setSmallIcon(R.drawable.ic_oraculo).setContentTitle(a.label + " · " + title).setContentText(detail).setAutoCancel(true).setTimeoutAfter(60_000).setContentIntent(open).build()) } } }

    private fun channels() { val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Oráculo ligado", NotificationManager.IMPORTANCE_LOW)); nm.createNotificationChannel(NotificationChannel(CH_SIG, "Previsões do Oráculo", NotificationManager.IMPORTANCE_HIGH)) }
    private fun foreground(text: String) { val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_oraculo).setContentTitle("Oráculo").setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 1, Intent(this, OracleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n) } }
    fun notes() = lines.filter { it.note.isNotEmpty() }.joinToString(" · ") { it.asset.symbol + ": " + it.note }
    companion object { const val CH = "run"; const val CH_SIG = "sig"; const val ACTION_STOP = "oraculo.app.STOP" }
}
