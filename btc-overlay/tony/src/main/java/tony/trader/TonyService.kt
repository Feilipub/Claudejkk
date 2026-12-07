package tony.trader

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
import btc.engine.Quote
import btc.engine.QuoteCandles
import btc.engine.ScalpDesk
import btc.engine.TonyComm
import btc.engine.TonyCore
import btc.engine.TonyCoreView
import btc.engine.TonyHealth
import btc.engine.TonyIntensity
import btc.engine.TonyJournal
import btc.engine.TonyMessage
import btc.engine.TonyOpState
import btc.engine.TonyPhase
import btc.engine.TonyProfile
import java.io.File
import java.util.Calendar
import java.util.concurrent.atomic.AtomicReference

/**
 * TRADER TONY's own engine room: the MARKET DATA CENTRE (Binance for BTCUSDT, the user's configured source for XAUUSD), the analysis
 * thread that runs [TonyCore], the alerts and the persistence. A foreground service so it keeps working with the broker's app in front.
 * It never sends an order and needs no other application.
 */
class TonyService : Service() {
    private lateinit var prefs: TonyPrefs; private lateinit var db: TonyDb
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("tony-brain").apply { start() }; private val workerH = Handler(worker.looper)
    private val goldThread = HandlerThread("tony-gold").apply { start() }; private val goldH = Handler(goldThread.looper)
    private var feed: BinanceFeed? = null; @Volatile private var conn: ConnStatus? = null
    private var gold: GoldSource? = null; private val goldCandles = QuoteCandles(); @Volatile private var goldQuote: Quote? = null; private var goldBars = 0; private var goldSavedBar = 0L
    private var core: TonyCore? = null; private var sym = ""
    private val pending = AtomicReference<Pair<List<Candle>, Boolean>?>(null); private val pendingClosed = AtomicReference<List<Candle>?>(null)
    @Volatile private var lastCandles: List<Candle> = emptyList()
    private var supremeAt = 0L; private var marketSeen = 0L
    private var savedState = ""; private var savedAt = 0L; private var journalAt = 0L; private var memoryAt = 0L; private var opId = 0L; private var aliveAt = 0L; private var fails = 0
    private var tone: ToneGenerator? = null; private val lastAlertAt = HashMap<TonyAlert, Long>(); private var lastOpState: TonyOpState? = null; private var lastRiskAlerts: List<String> = emptyList(); private var wasConnected = true
    @Volatile private var destroyed = false; private var dead = false
    private var float: TonyFloat? = null
    /** Main thread. The floating window exists while the user wants it and the system permission is granted; it is redrawn once a second. */
    private fun syncFloat() { if (destroyed) return; val want = prefs.floatOn && TonyFloat.allowed(this)
        if (want && float == null) float = TonyFloat(this, prefs).also { it.show() } else if (!want && float != null) { float?.hide(); float = null } }
    private val floatTick = object : Runnable { override fun run() { if (destroyed) return; runCatching { syncFloat(); float?.update() }; main.postDelayed(this, 1000) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = TonyPrefs(this); db = TonyDb(this)
        if (runCatching { startInForeground() }.isFailure) { dead = true; stopSelf(); return }
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, prefs.volume) }.getOrNull()
        prefs.wanted = true; prefs.alive = System.currentTimeMillis(); TonyHub.service = this; TonyHub.running = true; TonyHub.status = TonyStatus.ONLINE
        db.event("START", "ativo ${prefs.asset} perfil ${prefs.profile}")
        workerH.post { build() }; workerH.postDelayed(tick, 1000); main.post(floatTick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (dead) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) { prefs.wanted = false; stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_RELOAD) workerH.post { reload() }
        return START_NOT_STICKY          // a restart from the background could not go foreground on recent Android: the app says Tony stopped instead of pretending
    }

    override fun onDestroy() {
        destroyed = true
        if (!dead) { runCatching { workerH.post { runCatching { persist(true) }; runCatching { feed?.stop() } } }; runCatching { db.event("STOP", "") } }
        runCatching { float?.hide() }; float = null; runCatching { worker.quitSafely() }; runCatching { goldThread.quitSafely() }; main.removeCallbacksAndMessages(null); runCatching { tone?.release() }; TonyHub.clear()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- build and reload (worker thread)
    private fun build() {
        sym = prefs.asset; val inst = if (sym == "XAUUSD") Instrument.XAUUSD else Instrument.BTCUSDT
        val j = TonyJournal(); runCatching { j.restore(prefs.journal(sym)) }
        val c = TonyCore(inst, profile(), j, TonyIntensity.entries[prefs.intensity.coerceIn(0, 2)])
        savedState = prefs.state(sym); if (savedState.isNotEmpty()) runCatching { c.restore(savedState) }          // an operation open when the app closed comes back and is reconciled against the candles since
        runCatching { c.restoreTalk(db.messages(sym, TonyCore.TALK)) }; runCatching { if (inst == Instrument.BTCUSDT) c.memory?.restore(prefs.memory) }
        runCatching { c.supreme.restore(prefs.supreme(sym)) }; runCatching { c.specialists.restore(prefs.specialists(sym)) }; marketSeen = 0L
        applySettings(c); core = c; opId = c.tony.op?.id ?: 0L; fails = 0; lastCandles = emptyList(); pending.set(null); pendingClosed.set(null)
        runCatching { feed?.stop() }; feed = null; gold = null; goldCandles.reset(); goldQuote = null; goldBars = 0; goldH.removeCallbacksAndMessages(null)
        if (inst == Instrument.BTCUSDT) { TonyHub.source = "Binance Spot (WebSocket)"; feed = BinanceFeed("BTCUSDT", ::onCandles, { s -> conn = s }).also { it.start() } }
        else { TonyHub.source = "fonte do XAUUSD configurada por você"; gold = GoldSource(prefs.goldUrl, prefs.goldHeader, prefs.goldBid, prefs.goldAsk); loadGold(); goldH.post(goldPoll) }
    }
    private fun profile() = TonyProfile.entries[prefs.profile.coerceIn(0, 2)]
    private fun applySettings(c: TonyCore) { c.setProfile(profile()); c.tony.voice.intensity = TonyIntensity.entries[prefs.intensity.coerceIn(0, 2)]; c.risk.cfg = prefs.risk
        c.cost = if (c.inst == Instrument.BTCUSDT) prefs.costBtc.toDouble() else prefs.costGold.toDouble(); c.supreme.deadlineMicros = prefs.deadlineMs.coerceIn(20, 5000) * 1000L }
    /** Settings changed. The asset only changes with no operation open; everything else applies to the running core, and an open operation keeps its own parameters. */
    private fun reload() { val c = core
        if (c != null && prefs.asset != sym && c.tony.op != null) { prefs.asset = sym; db.event("ASSET_KEPT", "operação aberta em $sym") }
        if (c == null || prefs.asset != sym) { persist(true); build() } else { applySettings(c)
            if (sym == "XAUUSD") gold = GoldSource(prefs.goldUrl, prefs.goldHeader, prefs.goldBid, prefs.goldAsk) }
        main.post { runCatching { tone?.release() }; tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, prefs.volume) }.getOrNull() }
    }

    // ---------------------------------------------------------------- market data centre
    private fun onCandles(candles: List<Candle>, lastClosed: Boolean) {          // feed thread
        if (lastClosed) pendingClosed.set(candles)          // a closed candle is never merged into the next forming one
        if (pending.getAndSet(candles to lastClosed) == null) workerH.post(::compute)
    }
    private fun compute() { val fin = pendingClosed.getAndSet(null); val (candles, closed) = pending.getAndSet(null) ?: return; if (destroyed || sym != "BTCUSDT") return
        val t0 = System.nanoTime(); val f = feed ?: return; val now = System.currentTimeMillis(); val stale = f.isStale(); val ex = f.book.drainExtremes()
        val h = TonyHealth(conn?.state != ConnStatus.State.RECONECTANDO, stale, if (f.lastReceivedAt > 0) now - f.lastReceivedAt else 0L)
        if (fin != null && fin !== candles) step(fin, true, h, Double.NaN, Double.NaN, Double.NaN, t0, "")
        step(candles, closed, h, Double.NaN, ex?.first ?: Double.NaN, ex?.second ?: Double.NaN, t0, if (candles.size < ScalpDesk.MIN_CANDLES) "carregando o histórico M1 da Binance" else "")
        TonyHub.reconnects = f.reconnects; TonyHub.latencyMs = f.feedLatency
    }

    private val goldFile get() = File(filesDir, "xauusd_m1.csv")
    /** Closed gold candles collected before, if they are from the last 15 minutes back without a gap: the collection does not start from zero after a restart. Prices are the ones that were read; nothing is filled in. */
    private fun loadGold() = runCatching { val now = System.currentTimeMillis(); val rows = goldFile.takeIf { it.exists() }?.readLines()?.mapNotNull { l -> val p = l.split(','); if (p.size != 5) null else runCatching { Candle(p[0].toLong(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), Double.NaN) }.getOrNull() } ?: return@runCatching
        if (rows.isEmpty() || now - rows.last().openTime > 15 * 60_000L) return@runCatching
        for (c in rows) for ((k, px) in listOf(c.open, c.high, c.low, c.close).withIndex()) goldCandles.onQuote(Quote("XAUUSD", px, px, c.openTime + k * 10_000L)) }
    private val goldPoll = object : Runnable { override fun run() { if (destroyed || sym != "XAUUSD") return; val now = System.currentTimeMillis()
        val q = runCatching { gold?.poll(now) }.getOrNull(); if (q != null) goldQuote = q
        workerH.post { goldStep(q) }; goldH.postDelayed(this, 1000) } }
    private fun goldStep(q: Quote?) { if (destroyed || sym != "XAUUSD") return; val now = System.currentTimeMillis(); val g = gold ?: return
        if (q != null) goldCandles.onQuote(q)
        val run = goldCandles.contiguous(); val cs = goldCandles.candles().takeLast(run + 1); val last = goldQuote; val stale = last == null || now - last.time > 5000
        val why = if (g.error.isNotEmpty() && stale) g.error else if (cs.size < ScalpDesk.MIN_CANDLES) "coletando candles do XAUUSD: ${cs.size} de ${ScalpDesk.MIN_CANDLES} (cada candle é um minuto real de cotações)" else ""
        val h = TonyHealth(g.error.isEmpty(), stale, if (last == null) 0L else now - last.time); val newBar = cs.size != goldBars; goldBars = cs.size
        if (newBar && cs.size > 1) { step(cs.subList(0, cs.size - 1), true, h, last?.spread ?: Double.NaN, Double.NaN, Double.NaN, 0L, why)
            val done = cs.subList(0, cs.size - 1); if (done.last().openTime != goldSavedBar) { goldSavedBar = done.last().openTime; runCatching { goldFile.writeText(done.takeLast(600).joinToString("\n") { "${it.openTime},${it.open},${it.high},${it.low},${it.close}" }) } } }
        step(cs, false, h, last?.spread ?: Double.NaN, Double.NaN, Double.NaN, 0L, why)
        TonyHub.latencyMs = g.latencyMs; TonyHub.feedNote = g.error
    }

    private fun dayStart(): Long = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    // ---------------------------------------------------------------- one tick of the brain (worker thread)
    private fun step(candles: List<Candle>, closed: Boolean, health: TonyHealth, spread: Double, hi: Double, lo: Double, receivedNs: Long, blocked: String) {
        val c = core ?: return; if (destroyed || fails >= 3) return
        runCatching {
            val v = c.onCandles(candles, closed, health, dayStart(), spread, hi, lo, receivedNs, blocked); lastCandles = candles
            TonyHub.view = v; TonyHub.down = c.down; TonyHub.status = status(v, health)
            for (m in v.said) { db.message(m); main.post { deliver(m, v) } }
            v.closedTrade?.let { t -> db.trade(t); db.event("TRADE", "${t.symbol} ${t.profile.name} ${t.dir} ${t.play.name} ${t.kind.name} entrada=${t.entry} saida=${t.exit} liquido=${t.net} ${t.resultLabel}") }
            v.market?.events?.filter { it.time > marketSeen }?.let { es -> if (es.isNotEmpty()) { if (marketSeen != 0L) for (e in es) db.event("MARKET", e.type + ": " + e.text); marketSeen = es.maxOf { it.time } } }
            sideAlerts(v, health); persist(v.closedTrade != null); fails = 0
        }.onFailure { fails++; db.event("ERROR", it.toString())
            if (fails >= 3) { TonyHub.status = TonyStatus.INSTAVEL; TonyHub.feedNote = "Tony parou por erro de análise: reinicie. Se estiver em uma operação, gerencie pela corretora."; main.post { alert(TonyAlert.DADOS, 2, "Tony parou por erro de análise", "Reinicie o Tony. Se estiver em uma operação, gerencie pela corretora.", true) } } }
    }
    private fun status(v: TonyCoreView, h: TonyHealth): TonyStatus { val t = v.tony
        return if (t?.op != null) (if (h.ok) TonyStatus.ACOMPANHANDO else TonyStatus.INSTAVEL) else if (!h.ok) TonyStatus.INSTAVEL else if (v.blocked.isNotEmpty()) TonyStatus.ONLINE else if (!v.risk.ok && core?.risk?.cfg?.paused == true) TonyStatus.PAUSADO
            else if (t?.phase == TonyPhase.ENTRY_CANDIDATE || t?.scanner?.eligible == true) TonyStatus.ANALISANDO else TonyStatus.AGUARDANDO }
    /** Alerts that are not one of Tony's own messages: momentum weakening, the risk centre and the connection. Each fires on the change, once. */
    private fun sideAlerts(v: TonyCoreView, h: TonyHealth) { val st = v.tony?.op?.state
        if (st == TonyOpState.ENFRAQUECENDO && lastOpState != st) main.post { alert(TonyAlert.MOMENTUM, 1, "Momentum enfraquecendo", "A operação perdeu força. A tese ainda vale; Tony segue acompanhando.", true) }
        lastOpState = st
        val fresh = v.risk.alerts.filter { it !in lastRiskAlerts }; lastRiskAlerts = v.risk.alerts
        if (fresh.isNotEmpty()) { db.event("RISK", fresh.joinToString("; ")); main.post { alert(TonyAlert.RISCO, 1, fresh.joinToString(" · "), v.risk.blocks.firstOrNull()?.let { "Sem novas entradas: $it." } ?: (v.degraded ?: "Atenção."), v.tony?.op != null) } }
        if (!h.connected && wasConnected) { db.event("CONN_LOST", ""); main.post { alert(TonyAlert.CONEXAO, 2, "Conexão perdida", if (v.tony?.op != null) "Operação aberta sem dados: gerencie pela corretora." else "Tony suspendeu novas entradas até os dados voltarem.", v.tony?.op != null) } }
        wasConnected = h.connected }
    /** State at once when the operation changes (so a restart resumes it and repeats nothing), otherwise every few seconds; journal and memory once a minute. */
    private fun persist(force: Boolean) { val c = core ?: return; val now = System.currentTimeMillis(); val id = c.tony.op?.id ?: 0L; val sv = c.save()
        if (sv != savedState && (force || id != opId || now - savedAt > 5000)) { savedState = sv; savedAt = now; opId = id; prefs.saveState(sym, sv) }
        if (force || now - journalAt > 60_000) { journalAt = now; prefs.saveJournal(sym, c.journal.save()) }
        if (force || now - supremeAt > 60_000) { supremeAt = now; runCatching { prefs.saveSupreme(sym, c.supreme.save()); prefs.saveSpecialists(sym, c.specialists.save()) } }
        if (sym == "BTCUSDT" && (force || now - memoryAt > 60_000)) { memoryAt = now; c.memory?.let { prefs.memory = it.save() } } }

    /** Once a second: proof of life, and with a silent feed the brain is still told so (no update arrives from a dead connection). */
    private val tick = object : Runnable { override fun run() { if (destroyed) return; val now = System.currentTimeMillis()
        if (now - aliveAt > 15_000) { aliveAt = now; prefs.alive = now }
        runCatching { val f = feed; if (sym == "BTCUSDT" && f != null && f.lastReceivedAt > 0 && f.isStale()) step(lastCandles, false, TonyHealth(conn?.state != ConnStatus.State.RECONECTANDO, true, now - f.lastReceivedAt), Double.NaN, Double.NaN, Double.NaN, 0L, "")
            else if (sym == "BTCUSDT" && f != null && f.lastReceivedAt == 0L) { TonyHub.status = TonyStatus.ONLINE; TonyHub.feedNote = "conectando à Binance" } else if (sym == "BTCUSDT") TonyHub.feedNote = "" }
        workerH.postDelayed(this, 1000) } }

    /** The user says he really entered or left, at [price] (the price he saw at his broker, or the reference price). */
    fun markReal(entered: Boolean, price: Double, done: (Boolean) -> Unit) { workerH.post { val c = core; val ok = c != null && price > 0 && runCatching { if (entered) c.tony.markReal(price) else c.tony.markRealExit(price, System.currentTimeMillis()) }.getOrDefault(false)
        if (ok) { persist(true); db.event(if (entered) "REAL_ENTRY" else "REAL_EXIT", "$sym $price") }; main.post { done(ok) } } }
    fun clearJournal(done: () -> Unit) { workerH.post { core?.journal?.clear(); prefs.saveJournal(sym, ""); db.event("JOURNAL_CLEARED", sym); main.post(done) } }

    // ---------------------------------------------------------------- alerts (main thread)
    private fun quiet(): Boolean { val a = prefs.quietFrom; val b = prefs.quietTo; if (a == b) return false; val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); return if (a < b) h in a until b else h >= a || h < b }
    private fun deliver(m: TonyMessage, v: TonyCoreView) { if (destroyed) return
        val inOp = v.tony?.op != null || m.comm == TonyComm.SAIDA || m.comm == TonyComm.ALVO_ALCANCADO
        when (m.comm) { TonyComm.ENTRADA -> alert(if (m.dir < 0) TonyAlert.VENDA else TonyAlert.COMPRA, if (m.dir < 0) 4 else 3, m.command, m.line.ifEmpty { m.reason }, false)
            TonyComm.SAIDA -> alert(TonyAlert.SAIDA, 5, m.command, m.reason, true); TonyComm.ALVO_ALCANCADO -> alert(TonyAlert.ALVO_ALCANCADO, 6, m.command, m.reason, true)
            TonyComm.ALVO_PROXIMO -> alert(TonyAlert.ALVO_PROXIMO, 0, m.command, m.reason, false); TonyComm.RISCO -> alert(TonyAlert.REVERSAO, 1, m.command, m.reason, true)
            TonyComm.FORMACAO -> alert(TonyAlert.OPORTUNIDADE, 0, m.command, m.line.ifEmpty { m.reason }, false); TonyComm.PROTEGER -> alert(TonyAlert.REVERSAO, 1, m.command, m.reason, true)
            TonyComm.MOMENTUM -> alert(TonyAlert.MOMENTUM, 1, m.command, m.reason, true); TonyComm.ALVO_ATINGIDO -> alert(TonyAlert.ALVO_ALCANCADO, 6, m.command, m.reason, true)
            TonyComm.OPORTUNIDADE, TonyComm.PROXIMA -> alert(TonyAlert.OPORTUNIDADE, 0, m.command, m.line.ifEmpty { m.reason }, false); TonyComm.DADOS -> alert(TonyAlert.DADOS, 2, m.command, m.reason, inOp); else -> {} } }
    private val shapes = arrayOf(longArrayOf(0, 40), longArrayOf(0, 350, 100, 80), longArrayOf(0, 400), longArrayOf(0, 90, 70, 90), longArrayOf(0, 90, 70, 90, 70, 90), longArrayOf(0, 300, 120, 300, 120, 300), longArrayOf(0, 300, 120, 300))
    /** [shape]: 0 info, 1 warning, 2 feed, 3 buy, 4 sell, 5 exit, 6 target. [urgent] passes the quiet hours (an exit or a problem with an operation open). */
    private fun alert(kind: TonyAlert, shape: Int, title: String, text: String, urgent: Boolean) { if (destroyed || !prefs.alertOn(kind)) return; val now = System.currentTimeMillis()
        if (now - (lastAlertAt[kind] ?: 0L) < prefs.antiRepeat * 1000L && shape < 3) return; lastAlertAt[kind] = now
        if (quiet() && !urgent) return
        if (prefs.vibrate) runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(shapes[shape], -1)) }
        if (prefs.sound) { val st = prefs.soundStyle; val tn = when (shape) { 3 -> if (st == 1) ToneGenerator.TONE_CDMA_PIP else if (st == 2) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP; 4 -> ToneGenerator.TONE_PROP_BEEP2; 5 -> ToneGenerator.TONE_PROP_NACK
                6 -> ToneGenerator.TONE_PROP_ACK; 1 -> ToneGenerator.TONE_PROP_PROMPT; 2 -> ToneGenerator.TONE_SUP_ERROR; else -> ToneGenerator.TONE_CDMA_ABBR_ALERT }
            runCatching { tone?.startTone(tn, if (shape >= 5) 400 else if (shape == 2) 300 else 180) } }
        // the text goes up as a notification too, so it is read over the broker's app; it only appears if the user allowed notifications
        runCatching { getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(this, CH_SIGNAL).setContentTitle("TONY · $title").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_menu_compass).setAutoCancel(true).setWhen(now).setShowWhen(true).setContentIntent(open()).build()) }
    }
    private fun open() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
    private fun startInForeground() { val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "Tony em operação", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_SIGNAL, "Sinais do Tony", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })          // sound and vibration are played by the app, with the user's own switches
        val n = Notification.Builder(this, CH_RUN).setContentTitle("Trader Tony ativo").setContentText("Analisando o mercado. Toque para abrir.").setSmallIcon(android.R.drawable.ic_menu_compass).setOngoing(true).setContentIntent(open())
            .addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 1, Intent(this, TonyService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n) }

    companion object { const val ACTION_STOP = "tony.trader.STOP"; const val ACTION_RELOAD = "tony.trader.RELOAD"; private const val CH_RUN = "tony_run"; private const val CH_SIGNAL = "tony_signal" }
}
