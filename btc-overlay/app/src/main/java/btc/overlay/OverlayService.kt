package btc.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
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
import android.widget.Toast
import btc.engine.OracleCouncil
import btc.engine.RoomExit
import btc.engine.RoomExitConfig
import btc.engine.Alert
import btc.engine.MindView
import btc.engine.OracleMind
import btc.engine.AlertEngine
import btc.engine.AlertSnapshot
import btc.engine.AlertType
import btc.engine.BinanceFeed
import btc.engine.Advice
import btc.engine.Box
import btc.engine.OracleCommand
import btc.engine.OracleDesk
import btc.engine.RoomAlert
import btc.engine.RoomAlertKind
import btc.engine.Rooms
import btc.engine.RoomsDesk
import btc.engine.RoomsView
import btc.engine.SuperAudit
import btc.engine.SuperModel
import btc.engine.SuperRooms
import btc.engine.TraderMinds
import btc.engine.MindsModel
import btc.engine.RoomCtx
import btc.engine.SuperView
import btc.engine.TraderMemory
import btc.overlay.ui.RoomsWindow
import btc.engine.OracleInput
import btc.engine.OracleMessage
import btc.engine.OracleState
import btc.engine.OracleView
import btc.engine.Specialists
import btc.engine.Candle
import btc.engine.ConnStatus
import btc.engine.Grade
import btc.engine.Instrument
import btc.engine.LiveEngine
import btc.engine.QuoteCandles
import btc.engine.RobotState
import btc.engine.ScalpDesk
import btc.engine.ScalpState
import btc.engine.ScalpTrade
import btc.engine.Trade
import btc.engine.CouncilStance
import btc.engine.TonyComm
import btc.engine.TonyEvidence
import btc.engine.TonyHealth
import btc.engine.TonyInputs
import btc.engine.TonyIntensity
import btc.engine.TonyJournal
import btc.engine.TonyMessage
import btc.engine.TonyMindRoom
import btc.engine.TonyMinds
import btc.engine.TonyProfile
import btc.engine.TonyStatsLive
import btc.engine.TonyVoice
import btc.engine.TraderTony
import btc.overlay.ui.OracleWindow
import btc.overlay.ui.TonyWindow
import btc.overlay.ui.PanelData
import btc.overlay.ui.RobotStrip
import btc.overlay.ui.SignalPanel
import btc.overlay.ui.SpecialistsIcon
import btc.overlay.ui.SpecialistsWindow
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Foreground service of the FLOATING CONTROL CENTER. It owns three independent overlay windows
 * (main panel, specialists icon, specialists window), one analysis desk per instrument and the alert
 * system. Market data arrives on the feed thread, is analysed on one worker thread (latest update
 * wins, closed candles are never dropped) and drawn on the main thread.
 */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout
    @Volatile private var btcRecent: List<Candle> = emptyList(); @Volatile private var goldRecent: List<Candle> = emptyList()
    private lateinit var panel: SignalPanel
    private lateinit var panelParams: WindowManager.LayoutParams
    private var strip: RobotStrip? = null
    private var icon: SpecialistsIcon? = null; private var iconParams: WindowManager.LayoutParams? = null
    private var spec: SpecialistsWindow? = null; private var specParams: WindowManager.LayoutParams? = null

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("engine").apply { start() }
    private val workerH = Handler(worker.looper)
    // the robot has its own thread: a close on MetaTrader sleeps for seconds and must never hold back an exit alert
    private val robotThread = HandlerThread("robot").apply { start() }
    private val robotH = Handler(robotThread.looper)
    private val pending = AtomicReference<Pair<List<Candle>, Boolean>?>(null)

    private lateinit var engine: LiveEngine
    private lateinit var btcDesk: ScalpDesk
    private lateinit var goldDesk: ScalpDesk
    private val goldCandles = QuoteCandles(); private var goldRun = 0; private var goldQuoteAt = 0L
    private lateinit var log: TradeLog
    private val alerts = AlertEngine()
    // Oráculo: one desk per instrument, never mixed
    private val btcOracle = OracleDesk(Instrument.BTCUSDT, clock = System::currentTimeMillis, council = OracleCouncil(Instrument.BTCUSDT)) { engine.config }; private val goldOracle = OracleDesk(Instrument.XAUUSD, clock = System::currentTimeMillis, council = OracleCouncil(Instrument.XAUUSD)) { engine.config }
    private val oracleViews = java.util.concurrent.ConcurrentHashMap<String, OracleView>()
    // the Oráculo's single voice: one mind per instrument, fed with everything the app reads
    private val ptBr = java.util.Locale("pt", "BR")
    private val btcMind = OracleMind(Instrument.BTCUSDT.defaultCost, "1 BTC", true) { String.format(ptBr, "%,.0f", it) }
    private val goldMind = OracleMind(Instrument.XAUUSD.defaultCost, "1 onça", false) { String.format(ptBr, "%,.2f", it) }
    private var carryHigh = Double.NaN; private var carryLow = Double.NaN; private var tonyHigh = Double.NaN; private var tonyLow = Double.NaN
    private val mindViews = java.util.concurrent.ConcurrentHashMap<String, MindView>(); private var savedRoom: String? = null; private var aliveAt = 0L
    private var oracleWin: OracleWindow? = null; private var oracleParams: WindowManager.LayoutParams? = null; private var goldBars = 0
    private var feed: BinanceFeed? = null
    private var tone: ToneGenerator? = null
    // the phone's own speech engine reads the Oráculo's sentence; silent when the engine or the Portuguese voice is missing
    private var tts: android.speech.tts.TextToSpeech? = null; @Volatile private var ttsOk = false
    private var runner: RobotRunner? = null

    @Volatile private var btc: ScalpDesk.Update? = null
    @Volatile private var gold: ScalpDesk.Update? = null
    @Volatile private var conn: ConnStatus? = null
    private var lastAlert = ""; private var lastAlertAt = 0L; private var lastAlertExit = false
    /** The notice line of the panel (main thread). For 10 s after an exit text, anything that is not an exit is added after it instead of erasing it. */
    private fun note(text: String, exit: Boolean, at: Long) {
        if (!exit && lastAlertExit && at - lastAlertAt in 0 until 10_000) { lastAlert = lastAlert.substringBefore(" → ") + " → " + text; return }
        lastAlert = text; lastAlertAt = at; lastAlertExit = exit }
    private var lastRobotState: RobotState? = null
    /** Once a second: with the feed silent no update arrives, so the rooms' clock is run from here and the time exit is still announced. */
    private fun silentClock() { val now = System.currentTimeMillis(); val dead = feed?.isStale() == true
        // the feed went silent with an operation open: one buzz, because nothing else will speak until data returns
        if (!dead) staleWarned = false else if (!staleWarned && now - staleAt > 30_000 && ((if (tonyOn) tony?.op != null else roomsDesk.op != null || btcOracle.op != null) || runner?.hasOpenPosition() == true)) { staleWarned = true; staleAt = now
            main.post { lastAlert = "DADOS ATRASADOS com operação aberta: gerencie pela corretora"; lastAlertAt = System.currentTimeMillis(); log.event("STALE_WITH_OP", lastAlertAt, "")
                alert(4, FEED_OP); renderSoon() } }
        // a dead feed delivers nothing, so the Oráculo's own "no data" rule (warning, then SAIA after its time limit) is run from this clock
        if (dead && btcOracle.op != null) btc?.signal?.let { sg -> runCatching {
            val (ov, said) = btcOracle.update(sg.copy(blocked = "sem dados da Binance"), null, null, OracleInput(false, now)); oracleViews["BTCUSDT"] = ov
            if (said.isNotEmpty()) { val audible = prefs.alertOn(AlertType.ORACULO) && prefs.alertBtc; main.post { said.forEach { deliverOracle(it, audible) } } } }.onFailure { err("ORACLE_CLOCK", it) } }
        // the robot's own position is in trouble (close failed, safe state, close by hand): the exit buzz, repeated every 20 s until it is resolved
        val tr = runCatching { runner?.trouble() }.getOrNull(); if (tr == null) troubleAt = 0L else if (now - troubleAt > 20_000) { troubleAt = now
            main.post { lastAlert = "ROBÔ: $tr"; lastAlertAt = System.currentTimeMillis(); alert(4, EXIT); renderSoon() } }
        if (dead && tonyOn && prefs.tonyAsset == "BTCUSDT" && (feed?.lastReceivedAt ?: 0L) > 0L) tonyStep("BTCUSDT", btcRecent, false, conn?.state != ConnStatus.State.RECONECTANDO, true, now, Double.NaN, Double.NaN, Double.NaN, 0L)          // no update arrives from a dead feed: Tony is told so from this clock
        val o = roomsDesk.op ?: return; if (!dead && now < o.end) return          // a flat tape publishes nothing: the time exit does not wait for the next price change
        val ra = roomsDesk.update(null, btc?.signal?.price ?: o.entry, now, blind = dead); if (ra.isEmpty()) return
        lastRoomAlert = ra.last(); ra.forEach { a -> main.post { deliverRoom(a) } }; val prev = LiveState.rooms["BTCUSDT"]
        lastRoomClose = ra.lastOrNull { it.kind == RoomAlertKind.FECHE } ?: lastRoomClose; LiveState.rooms["BTCUSDT"] = RoomsLive(prev?.view, roomsDesk.op, lastRoomAlert, prev?.team, roomScore(), lastRoomClose); main.post(::render); val sv = roomsDesk.save(); savedRoom = sv; prefs.roomOp = sv }
    @Volatile private var lastRoomClose: RoomAlert? = null
    // the broker's real BTC spread by UTC hour, as read from MetaTrader's screen (only when it is being read): shown in Settings beside "Seu custo"
    private var spreadSeenAt = 0L; private var spreadSavedAt = 0L; private val spreadSum = DoubleArray(24); private val spreadN = IntArray(24)
    private fun loadSpread() { prefs.spreadHours.split(';').forEachIndexed { i, s -> if (i < 24) { val p = s.split(':'); if (p.size == 2) { spreadSum[i] = p[0].toDoubleOrNull() ?: 0.0; spreadN[i] = p[1].toIntOrNull() ?: 0 } } } }
    private fun noteSpread(sp: Double, at: Long, now: Long) { spreadSeenAt = at; val h = ((at / 3_600_000) % 24).toInt(); spreadSum[h] += sp; spreadN[h] += 1
        if (now - spreadSavedAt > 60_000) { spreadSavedAt = now; prefs.spreadHours = (0 until 24).joinToString(";") { String.format(java.util.Locale.US, "%.2f:%d", spreadSum[it], spreadN[it]) } } }
    private var scoreN = -1; private var scoreEnd = 0L; private var scoreCost = 0f; private var scoreText = ""
    /** The rooms' virtual trades of this session, with the user's own cost taken out. Rebuilt only when a trade closes or the cost changes. */
    private fun roomScore(): String { val tr = roomsDesk.trades; val cost = prefs.costBtc; val last = tr.lastOrNull()?.end ?: 0L; if (tr.size == scoreN && last == scoreEnd && cost == scoreCost) return scoreText; scoreN = tr.size; scoreEnd = last; scoreCost = cost
        // operations closed with no known price (no data, app closed) are counted apart and stay out of the sum
        val known = tr.filter { it.why != RoomsDesk.NO_PRICE }; val blind = tr.size - known.size
        scoreText = if (tr.isEmpty()) "" else { val gross = known.sumOf { (it.exit - it.entry) * it.dir }; val net = gross - cost * known.size
            String.format(ptBr, "Salas, desde que a central ligou (virtual, seu custo): %d op. · bruto %+.1f · líquido %+.1f por BTC · lote 0,01: US$ %+.2f", known.size, gross, net, net / 100) +
                (if (blind > 0) " · $blind sem preço, fora da soma" else "") }
        return scoreText }
    private var staleWarned = false; private var troubleAt = 0L
    private val tick = object : Runnable { override fun run() { val now = System.currentTimeMillis(); if (now - aliveAt > 15_000) { aliveAt = now; prefs.alive = now }          // proves the worker loop is alive, with or without feed
        runCatching { goldTick() }.onFailure { err("GOLD_TICK", it) }; runCatching { silentClock() }.onFailure { err("CLOCK", it) }; workerH.postDelayed(this, 1000) } }
    private var errAt = 0L
    /** A failure in the analysis is logged (at most once every 10 s) and shown; it never takes the service down silently. */
    private fun err(where: String, t: Throwable) { val now = System.currentTimeMillis(); if (now - errAt < 10_000) return; errAt = now; log.event("ENGINE_ERROR", now, where + " " + t.toString().replace(',', ' '))
        main.post { lastAlert = "ERRO DE ANÁLISE ($where): confira os sinais na corretora"; lastAlertAt = now; renderSoon() } }
    @Volatile private var destroyed = false
    /**
     * MODO 2, Trader Tony. While true the normal windows are not shown and none of the normal sources (panel, specialists, rooms, Oráculo, robot)
     * commands an entry or an exit: their analysis goes on and feeds Tony, their messages are only logged. Data warnings (connection, late data,
     * spread) still pass, because they are about the feed and not a signal of either mode.
     */
    @Volatile private var tonyOn = false
    private val clock = object : Runnable { override fun run() { render(); main.postDelayed(this, 1000) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this); log = TradeLog(this); wm = getSystemService(WindowManager::class.java); tonyOn = prefs.tonyMode
        if (!android.provider.Settings.canDrawOverlays(this) || runCatching { startInForeground() }.isFailure) { dead = true; stopSelf(); return }
        buildEngines()
        // an unexpected death is noticed by the flag that stayed up: say so now, then keep the flag and the alarm while running
        WatchdogReceiver.clearNotice(this); prefs.killNotified = false          // the user is turning it on: any old "parou" notice is over
        prefs.runFlag = true; prefs.alive = System.currentTimeMillis(); WatchdogReceiver.schedule(this)
        savedRoom = prefs.roomOp; if (savedRoom!!.isNotEmpty()) roomsDesk.restore(savedRoom!!)          // the rooms' open operation survives a restart: its FECHE is still announced
        runCatching { loadSpread() }
        runner = RobotRunner(this, robotH, main) { render() }.also { it.active = prefs.execEnabled && !prefs.tonyMode }
        buildWindows()
        tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, prefs.soundVolume) }.getOrNull()
        if (prefs.oracleVoice) tts = runCatching { android.speech.tts.TextToSpeech(this) { st -> ttsOk = st == android.speech.tts.TextToSpeech.SUCCESS && runCatching { (tts?.setLanguage(java.util.Locale("pt", "BR")) ?: -2) >= 0 }.getOrDefault(false); runCatching { tts?.setSpeechRate(1.15f); tts?.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()) } } }.getOrNull()
        feed = BinanceFeed("BTCUSDT", ::onCandles, { s -> conn = s; main.post(::render) }, staleMs = engine.config.staleMs).also { it.start() }
        staleAt = System.currentTimeMillis()          // the feed is "stale" until its first message: no dead-feed alarm in the first 30 s
        workerH.postDelayed(tick, 1000); main.post(clock); LiveState.running = true
        applyGuard()
    }

    /** The fast-reversal watcher (1-second BTCUSDT feed): on while the user keeps it on and the panel is not on gold. */
    private var guard: ReversalGuard? = null
    private fun applyGuard() { val want = S30Prefs(this).revAlert && (prefs.symbol != "XAUUSD" || (prefs.tonyMode && prefs.tonyAsset != "XAUUSD"))
        if (want && guard == null) guard = runCatching { ReversalGuard(this).also { it.start() } }.getOrNull() else if (!want && guard != null) { runCatching { guard?.stop() }; guard = null } }

    private var dead = false
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (dead) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_RELOAD) reload()
        return START_NOT_STICKY          // a background restart could not show the overlay or go foreground on Android 15
    }

    override fun onDestroy() {
        destroyed = true
        if (dead) { runCatching { worker.quitSafely() }; runCatching { robotThread.quitSafely() }; super.onDestroy(); return }
        if (!dead) { prefs.runFlag = false; WatchdogReceiver.cancel(this) }
        // each step guarded: a failure in one must not leave the floating windows orphaned on the screen
        runCatching { if (prefs.superRooms && superDirty) superMemory?.let { prefs.superMemory = it.save() } }          // what the device learned in the last minute is not lost on stop
        runCatching { tony?.let { t -> prefs.saveTonyState(t.inst.symbol, t.save()); prefs.saveTonyJournal(t.inst.symbol, t.journal.save()) } }
        runCatching { guard?.stop() }; guard = null
        runCatching { feed?.stop() }; LiveState.clear(); runCatching { workerH.removeCallbacksAndMessages(null) }; runCatching { robotH.removeCallbacksAndMessages(null); runner?.let { r -> r.halt(); robotH.post { runCatching { r.stop() } } } }; RobotHub.clear(); runCatching { robotThread.quitSafely() }; runCatching { worker.quitSafely() }; main.removeCallbacksAndMessages(null)
        runCatching { removeWindows() }; runCatching { tone?.release() }; runCatching { tts?.shutdown() }
        super.onDestroy()
    }

    private fun buildEngines() {
        val c = prefs.engineConfig(); val sc = prefs.scalpConfig()
        engine = LiveEngine(c); btcDesk = ScalpDesk(Instrument.BTCUSDT, c, sc); goldDesk = ScalpDesk(Instrument.XAUUSD, c, sc)
        alerts.prefs = prefs.alertPrefs(); oracleViews.clear(); LiveState.tonyMode = prefs.tonyMode
        superOn = prefs.superRooms; superAlerts = superOn && prefs.superAlerts; superFails = 0; LiveState.superOff = false; mindsFails.clear()
        btcMind.reset(); goldMind.reset(); mindViews.clear()
        for (o in listOf(btcOracle, goldOracle)) { if (o.op == null) o.reset()          // a settings change never drops an operation being followed
            o.level = prefs.oracleLevel; o.memory.restore(prefs.oracleMemory(o.inst.symbol)) }
    }

    /** Settings changed while running: new engine parameters, alert preferences and windows. */
    private fun reload() {
        workerH.post { tony?.let { t -> runCatching { prefs.saveTonyState(t.inst.symbol, t.save()); prefs.saveTonyJournal(t.inst.symbol, t.journal.save()) } }; if (!prefs.tonyMode) { tony = null; LiveState.tony = null }; tonyFails = 0
            buildEngines(); btc = null; gold = null; goldRun = 0; runner?.active = prefs.execEnabled && !prefs.tonyMode; runner?.reload() }
        tone?.release(); tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, prefs.soundVolume) }.getOrNull()
        val specOpen = spec != null; tonyOn = prefs.tonyMode          // main thread, before the windows are rebuilt: no normal message is delivered after the switch
        removeWindows(); buildWindows(); if (specOpen && !tonyOn) toggleSpecialists()
        applyGuard()
    }

    // ---- data: feed thread -> worker thread -> main thread ----

    private fun onCandles(candles: List<Candle>, lastClosed: Boolean) {
        if (lastClosed) pendingClosed.set(candles)       // a final candle is never merged into the next open one
        candles.lastOrNull()?.let { livePx = it.close; livePxAt = System.currentTimeMillis() }          // the panel's price does not wait for the analysis
        val prev = pending.getAndSet(candles to lastClosed)
        if (prev == null) workerH.post(::compute)
    }

    private val pendingClosed = java.util.concurrent.atomic.AtomicReference<List<Candle>?>(null)
    @Volatile private var livePx = Double.NaN; @Volatile private var livePxAt = 0L
    private fun compute() {
        val fin = pendingClosed.getAndSet(null); val (candles, closed) = pending.getAndSet(null) ?: return
        if (destroyed) return
        runCatching { if (fin != null && fin !== candles) process(fin, true); process(candles, closed) }.onFailure { err("BTC", it) }
    }

    // ---- operation rooms ----
    private val roomViews = HashMap<String, RoomsView?>(); private val roomsDesk = RoomsDesk(holdMs = 1500, flipMs = 10_000); @Volatile private var lastRoomAlert: RoomAlert? = null
    private var roomsWin: RoomsWindow? = null; private var roomMemo: RoomsView? = null; private var roomKey = 0L

    // ---- Super Salas: information and review beside the rooms. Written by the worker thread only (the two switches and the restore of the memory also at start, before the feed exists); the screens read the SuperLive it publishes ----
    @Volatile private var superOn = true; @Volatile private var superAlerts = false
    // built on first use and guarded: a damaged generated table switches the Super Salas off, it never stops the service
    private val superMemory: TraderMemory? by lazy { runCatching { TraderMemory(SuperModel.generated.prior).also { m -> runCatching { m.restore(prefs.superMemory) } } }.getOrNull() }          // first use is on the worker, only with the feature on: switched off, nothing of it is even loaded
    private val superAudit = SuperAudit()
    private var superMemo: SuperView? = null; private var superKey = 0L; private var superMicros = 0L; private var superSeen = Long.MIN_VALUE
    private var superDirty = false; private var superSavedAt = 0L; private var superFindingsAt = 0L
    /** Failures in a row; at the third the Super Salas switch themselves off until the next reload, so a broken review never keeps an error on the screen. */
    private var superFails = 0
    private var superEvalAt = 0L
    /** The Super Salas reading of this update (null = off, late data or no reading) and, only with the opt-in, the view the alerts are fed with. */
    private var superNow: SuperView? = null; private var superDesk: RoomsView? = null

    /**
     * Worker thread. The Super Salas reading of [candles], published in [LiveState.superRooms]. [rk] is the memo key of the plain rooms: the same
     * candle with the same closed flag is not evaluated twice. The view's time is the candle's open time, as the memory needs it; the wall clock goes
     * in [SuperLive.at]. A closed candle is fed once to the device memory and to the audit; the memory is written at most once a minute.
     */
    private fun superRooms(candles: List<Candle>, closed: Boolean, stale: Boolean, rk: Long, now: Long): SuperView? {
        if (destroyed) return null
        val mem = superMemory ?: return null; val lc = candles.lastOrNull() ?: return null; val prev = LiveState.superRooms["BTCUSDT"]
        if (stale) {          // the last reading stays on the screens, marked late; nothing is evaluated or learned from late data
            if (prev != null && !prev.stale) LiveState.superRooms["BTCUSDT"] = SuperLive(prev.view, prev.at, prev.evalMicros, true, superAudit.findings(mem, true, prev.evalMicros), superAudit.readings, mem, superAudit, superAlerts)
            return null }
        val key = rk * 2 + (if (closed) 1 else 0)
        // information only: a forming candle is reviewed at most once a second (the screens refresh at 1 Hz); closed candles always, and every change when the alerts depend on it
        val keep = !closed && !superAlerts && superMemo?.time == lc.openTime && now - superEvalAt < 1000
        if (superMemo == null || (key != superKey && !keep)) { val t0 = System.nanoTime(); superMemo = SuperRooms.evaluate(candles, lc.openTime, memory = mem, closed = closed); superMicros = (System.nanoTime() - t0) / 1000; superKey = key; superEvalAt = now }
        val v = superMemo ?: run { LiveState.superRooms.remove("BTCUSDT"); return null }
        if (closed && lc.openTime > superSeen) { superSeen = lc.openTime; mem.observe(v, lc.close); superAudit.observe(v); superDirty = true; superFindingsAt = 0L }
        if (superDirty && now - superSavedAt >= 60_000) { superSavedAt = now; superDirty = false; prefs.superMemory = mem.save() }
        val fresh = prev == null || prev.stale || now - superFindingsAt >= 1000          // the audit's counts are redone on a closed candle and at most once a second
        if (fresh) superFindingsAt = now
        LiveState.superRooms["BTCUSDT"] = SuperLive(v, now, superMicros, false, if (fresh) superAudit.findings(mem, false, superMicros) else prev!!.findings, superAudit.readings, mem, superAudit, superAlerts)
        return v
    }

    // ---- trader minds: INFORMATION ONLY. The lab's switch (MindStats.mindsDriveAlerts) is read and published with every reading, and nothing here feeds
    // RoomsDesk, superDesk or any alert: the rooms' alerts keep their source whatever the switch says. Worker thread only; the screens read the MindsLive ----
    // one set of 150 minds per instrument, never mixed. Gold was not measured: its minds run on the neutral model (nothing calibrated), and the screens say so.
    // The ten analytical machines are computed inside the same step (TraderMinds reads them on the candles it is given) and travel in the MindsLive; like the
    // minds they are information only. Their Custo machine measures against the user's own cost for BTCUSDT and the instrument's default for gold
    private val btcMinds: TraderMinds? by lazy { runCatching { TraderMinds() }.getOrNull() }
    private val goldMinds: TraderMinds? by lazy { runCatching { TraderMinds(MindsModel.neutral(Instrument.XAUUSD.defaultCost)) }.getOrNull() }
    private val mindsTried = HashMap<String, Long>(); private val mindsPeekAt = HashMap<String, Long>(); private val mindsFails = HashMap<String, Int>()

    /**
     * Worker thread, after this update's alerts are out. [candles] end in a closed candle when [lastClosed], else in the forming one. Every closed candle is
     * stepped once and in order; at start, after a gap or after a reading that could not be made, the state is rebuilt by replaying the closed history the
     * service already holds. The forming candle is only peeked (nothing is committed), at most once a second. A failure is logged and costs nothing else;
     * at the third in a row the minds of that symbol stay off until the engines are rebuilt.
     */
    private fun mindsStep(sym: String, candles: List<Candle>, lastClosed: Boolean, stale: Boolean, now: Long) {
        if (destroyed || (mindsFails[sym] ?: 0) >= 3) return
        runCatching {
            val gold = sym == "XAUUSD"; val m = (if (gold) goldMinds else btcMinds) ?: return; val prev = LiveState.minds[sym]
            if (stale) { if (prev != null && !prev.stale) LiveState.minds[sym] = MindsLive(prev.view, prev.at, true, prev.measured); return }          // the last reading stays, marked late; late data is neither stepped nor peeked
            m.cost = if (gold) Instrument.XAUUSD.defaultCost else prefs.costBtc.toDouble()
            val done = if (lastClosed) candles else candles.subList(0, maxOf(0, candles.size - 1)); val lc = done.lastOrNull()
            if (lc != null && lc.openTime > (m.last?.time ?: Long.MIN_VALUE) && lc.openTime != mindsTried[sym]) { mindsTried[sym] = lc.openTime; val c = m.last
                if (done.size < RoomCtx.MIN_BARS) m.reset()          // a gap left too little history: the old state is not carried over it
                else if (c != null && lc.openTime == c.time + TraderMinds.BAR_MS) m.step(done) else m.replay(done) }
            val v = if (lastClosed) m.last?.takeIf { it.time == lc?.openTime }
                else if (candles.size < RoomCtx.MIN_BARS) null
                else if (prev != null && !prev.stale && !prev.closed && prev.view.time == candles.last().openTime && now - (mindsPeekAt[sym] ?: 0L) < 1000) prev.view          // the screens refresh at 1 Hz
                else { mindsPeekAt[sym] = now; m.peek(candles) }
            if (v == null) LiveState.minds.remove(sym) else LiveState.minds[sym] = MindsLive(v, now, false, !gold)
            mindsFails[sym] = 0
        }.onFailure { mindsFails[sym] = (mindsFails[sym] ?: 0) + 1; LiveState.minds.remove(sym); runCatching { log.event("MINDS_ERROR", now, sym + " " + it.toString().replace(',', ' ')) } }
    }

    // ---- Trader Tony: the second operator. One instance for the asset chosen in his window; fed, stepped and saved on the worker thread only.
    // He receives the rooms, their reviewers, the minds, the machines, the Oráculo and its council as inputs and decides alone. No order is ever sent ----
    private var tony: TraderTony? = null; private var tonyBar = Long.MIN_VALUE; private var tonySaved = ""; private var tonySavedAt = 0L; private var tonyJournalAt = 0L; private var tonyFails = 0; private var tonyOpId = 0L
    private val tonyTalk = ArrayList<TonyMessage>()
    private var tonyWin: TonyWindow? = null; private var tonyParams: WindowManager.LayoutParams? = null
    /** Worker thread. The Tony of [sym], built on first use with his saved state and journal; null when Tony mode is off or he operates another asset. */
    private fun tonyFor(sym: String): TraderTony? {
        if (!tonyOn || sym != prefs.tonyAsset) return null
        val prof = TonyProfile.entries[prefs.tonyProfile.coerceIn(0, 2)]; val inten = TonyIntensity.entries[prefs.tonyIntensity.coerceIn(0, 2)]
        var t = tony
        if (t == null || t.inst.symbol != sym) { tony?.let { old -> runCatching { prefs.saveTonyState(old.inst.symbol, old.save()); prefs.saveTonyJournal(old.inst.symbol, old.journal.save()) } }
            val j = TonyJournal(); runCatching { j.restore(prefs.tonyJournal(sym)) }
            t = TraderTony(if (sym == "XAUUSD") Instrument.XAUUSD else Instrument.BTCUSDT, prof, journal = j, voice = TonyVoice(inten))
            val st = prefs.tonyState(sym); if (st.isNotEmpty()) runCatching { t.restore(st) }          // an operation open when the app closed comes back and is reconciled against the candles since
            tony = t; tonyBar = Long.MIN_VALUE; tonySaved = st; tonyTalk.clear(); tonyOpId = t.op?.id ?: 0L }
        if (t.profile != prof) t.setProfile(prof)          // the open operation keeps the parameters it was opened with
        t.voice.intensity = inten
        return t
    }
    /** What the other engines say, in the shape Tony takes. Counts and stances only; the council's veto is not passed on because the lab did not adopt it. */
    private fun tonyEvidence(sym: String): List<TonyEvidence> { val out = ArrayList<TonyEvidence>()
        runCatching { LiveState.minds[sym]?.takeIf { !it.stale }?.machines?.all?.forEach { m -> if (m.available) out += TonyEvidence("Máquina " + m.name, if (m.directional) m.dir else 0, 0.5) } }
        runCatching { oracleViews[sym]?.council?.let { cv -> cv.interpreters.forEach { n -> out += TonyEvidence(n.who.label, if (n.stance == CouncilStance.FAVOR) cv.side else if (n.stance == CouncilStance.CONTRA) -cv.side else 0, 0.5, false, n.text) } } }
        return out }
    private fun tonyMinds(sym: String): TonyMinds? = runCatching { LiveState.minds[sym]?.takeIf { !it.stale }?.view?.rooms?.map { r -> TonyMindRoom(r.name, r.buy, r.sell, 0, 0) }?.let { TonyMinds(it) } }.getOrNull()

    /**
     * Worker thread, after the normal engines of this update. [candles] end in a closed candle when [closed] (stepped once), else in the forming one (peeked).
     * The state is written at once when the operation or the phase changes, so a restart resumes it; the journal when an operation closes.
     */
    private fun tonyStep(sym: String, candles: List<Candle>, closed: Boolean, connected: Boolean, stale: Boolean, now: Long, spread: Double, hi: Double, lo: Double, receivedNs: Long, blocked: String = "") {
        if (destroyed || tonyFails >= 3) return
        val t = runCatching { tonyFor(sym) }.getOrNull() ?: return
        runCatching {
            val lc = candles.lastOrNull(); if (closed && lc != null && lc.openTime <= tonyBar) return
            val cost = if (sym == "BTCUSDT") prefs.costBtc.toDouble() else Double.NaN
            val inp = TonyInputs(candles, now, superView = if (sym == "BTCUSDT") superNow else null, rooms = roomViews[sym], minds = tonyMinds(sym), oracle = oracleViews[sym], evidence = tonyEvidence(sym),
                health = TonyHealth(connected, stale, if (sym == "BTCUSDT") (feed?.lastReceivedAt ?: 0L).let { if (it > 0) now - it else 0L } else now - goldQuoteAt), cost = cost, spread = spread, high = hi, low = lo, receivedNs = receivedNs)
            val v = if (closed) { if (lc != null) tonyBar = lc.openTime; t.step(inp) } else t.peek(inp)
            if (v.messages.isNotEmpty()) { tonyTalk.addAll(v.messages); while (tonyTalk.size > 40) tonyTalk.removeAt(0); val ms = v.messages; main.post { ms.forEach(::deliverTony) } }
            val id = t.op?.id ?: 0L; val sv = t.save()
            if (sv != tonySaved && (id != tonyOpId || v.closed != null || now - tonySavedAt > 5000)) { tonySaved = sv; tonySavedAt = now; tonyOpId = id; prefs.saveTonyState(sym, sv) }
            if (v.closed != null || now - tonyJournalAt > 60_000) { tonyJournalAt = now; prefs.saveTonyJournal(sym, t.journal.save()) }
            v.closed?.let { c -> log.event("TONY_TRADE", c.exitTime, "$sym ${c.profile.name} ${c.dir} ${c.play.name} ${c.kind.name} entry=${c.entry} exit=${c.exit} net=${"%.2f".format(java.util.Locale.US, c.net)} bars=${c.bars} ${c.resultLabel.replace(',', ' ')}") }
            val f = v.frame; val d = v.op?.dir ?: v.side
            LiveState.tony = TonyLive(sym, v, now, candles.lastOrNull()?.close ?: Double.NaN, ArrayList(tonyTalk), TonyStatsLive.of(t.journal, cost, sym, null),
                if (f == null) Double.NaN else f.speed * (if (d != 0) d else 1), if (f == null) Double.NaN else f.accel * (if (d != 0) d else 1), blocked.ifEmpty { v.health })
            tonyFails = 0
        }.onFailure { tonyFails++; runCatching { log.event("TONY_ERROR", now, sym + " " + it.toString().replace(',', ' ')) }
            if (tonyFails >= 3) { LiveState.tony = TonyLive(sym, null, now, Double.NaN, ArrayList(tonyTalk), null, Double.NaN, Double.NaN, "Tony parou por erro de análise: reinicie a central. Se estiver em uma operação, gerencie pela corretora.")
                main.post { alert(4, FEED_OP, vib = prefs.tonyVibrate, snd = prefs.tonySound); renderSoon() } } }
    }

    /** A message of Tony reaches the user. His own switches for sound and vibration; an exit cuts whatever is sounding. Main thread. */
    private fun deliverTony(m: TonyMessage) {
        if (destroyed || !tonyOn) return
        log.event("TONY_" + m.comm.name, m.time, m.text.replace(',', ' '))
        val v = prefs.tonyVibrate; val s = prefs.tonySound
        when (m.comm) { TonyComm.ENTRADA -> alert(2, if (m.dir < 0) SELL else BUY, m.dir, v, s); TonyComm.SAIDA -> alert(4, EXIT, 0, v, s); TonyComm.ALVO_ALCANCADO -> alert(4, EXIT_TARGET, 0, v, s)
            TonyComm.RISCO -> alert(3, WARN, 0, v, s); TonyComm.DADOS -> alert(1, FEED, 0, v, s); TonyComm.OPORTUNIDADE, TonyComm.ALVO_PROXIMO, TonyComm.ALVO_ATUALIZADO -> alert(1, INFO, 0, v, s); else -> {} }
        renderSoon()
    }

    private fun sizeTony() {
        val v = tonyWin ?: return; val p = tonyParams ?: return; val dm = resources.displayMetrics
        v.minimized = prefs.tonyMin
        p.width = if (prefs.tonyMin) wrap() else minOf(dpi(prefs.tonyWidth), dm.widthPixels); p.height = if (prefs.tonyMin) wrap() else minOf(dpi(prefs.tonyHeight), dm.heightPixels - dpi(40))
        runCatching { wm.updateViewLayout(v, p) }
    }
    /** Quick sizes of Tony's window: command strip → standard → full → strip. */
    private fun cycleTony() {
        val next = when { prefs.tonyHeight < 200 -> 300 to 330; prefs.tonyHeight < 420 -> 340 to 560; else -> 280 to 150 }
        prefs.tonyWidth = next.first; prefs.tonyHeight = next.second; prefs.tonyMin = false; sizeTony()
    }
    private fun showTony() {
        if (tonyWin != null) return
        val p = overlayParams(wrap(), wrap(), prefs.tonyX, prefs.tonyY); clamp(p, null)
        val v = TonyWindow(this, prefs)
        v.handle.setOnTouchListener(Dragger(v, p, pinch = false, onTap = { if (prefs.tonyMin) { prefs.tonyMin = false; sizeTony() } }, onLong = { prefs.tonyMin = !prefs.tonyMin; sizeTony() }) { clamp(p, v); runCatching { wm.updateViewLayout(v, p) }; prefs.tonyX = p.x; prefs.tonyY = p.y })
        v.grip.setOnTouchListener(Resizer(220, 110, 2000, 3000, { prefs.tonyWidth to prefs.tonyHeight }) { w, h, _ -> prefs.tonyWidth = w; prefs.tonyHeight = h; sizeTony() })
        v.onMinimize = { prefs.tonyMin = !prefs.tonyMin; sizeTony() }
        v.onCycleSize = { cycleTony() }
        v.onSettings = { workerH.post { runCatching { tonyFor(prefs.tonyAsset) } }; render() }          // profile and intensity apply at once; an asset change is picked up by the next update of that asset
        v.onHistory = { runCatching { startActivity(Intent(this, TonyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        // the user says he really entered or left: at the broker's price when MetaTrader is being read, else at the reference price, and the window says which
        v.onReal = { entered -> val live = LiveState.tony; val off = if (live?.symbol == "BTCUSDT") LiveState.offset(System.currentTimeMillis()) else Double.NaN; val px = (live?.price ?: Double.NaN) + (if (off.isNaN()) 0.0 else off)
            if (px > 0) workerH.post { runCatching { val t = tony ?: return@runCatching; val ok = if (entered) t.markReal(px) else t.markRealExit(px, System.currentTimeMillis())
                if (ok) { prefs.saveTonyState(t.inst.symbol, t.save()); prefs.saveTonyJournal(t.inst.symbol, t.journal.save()) }
                main.post { toast(if (!ok) "Nada para marcar agora" else if (entered) "Posição real marcada" else "Saída real marcada") } } } }
        if (runCatching { wm.addView(v, p) }.isFailure) return
        tonyWin = v; tonyParams = p; sizeTony()
    }

    private fun showRooms() {
        if (roomsWin != null || !prefs.roomsVisible) return
        val p = overlayParams(wrap(), wrap(), prefs.roomsX, prefs.roomsY); clamp(p, null)
        val v = RoomsWindow(this); v.compact = prefs.roomsMin
        v.setOnTouchListener(Dragger(v, p, pinch = false, onTap = { prefs.roomsMin = !prefs.roomsMin; v.compact = prefs.roomsMin }, onLong = { runCatching { startActivity(Intent(this, RoomsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { clamp(p, v); runCatching { wm.updateViewLayout(v, p) }; prefs.roomsX = p.x; prefs.roomsY = p.y })
        if (runCatching { wm.addView(v, p) }.isSuccess) { roomsWin = v; roomsParams = p
            // the strip grows when an operation starts: keep its whole width on the screen
            v.addOnLayoutChangeListener { _, l, _, rt, _, ol, _, ort, _ -> if (rt - l != ort - ol) { val x0 = p.x; clamp(p, v); if (p.x != x0) { runCatching { wm.updateViewLayout(v, p) }; prefs.roomsX = p.x } } } }          // same bound as a drag
    }

    /** An instruction of the rooms reaches the user: its own vibration and tone, so it is recognised without looking. */
    private fun deliverRoom(a: RoomAlert) {
        if (destroyed) return
        log.event("ROOMS_" + a.kind.name, a.time, (a.text + " | " + a.why).replace(',', ' '))
        if (tonyOn) return          // Tony mode: the rooms keep analysing and are logged, they do not command
        val feche = a.kind == RoomAlertKind.FECHE; val sound = prefs.alertBtc && prefs.roomsAlerts
        // entries follow the switches and the strip; a FECHE always leaves its text (the panel and the Oráculo show the rooms' operation even with the strip hidden)
        if (!feche && (!sound || !prefs.roomsVisible)) return
        val txt = if (feche) "FECHE A " + (if (a.dir > 0) "COMPRA" else "VENDA") + " · " + a.why else a.text          // every exit names its source and its side
        note("Salas BTC: $txt", feche, a.time)          // an entry in the same second does not erase the close
        if (feche) { if (sound) { runCatching { tts?.stop() }; alert(4, EXIT) } } else alert(2, if (a.dir > 0) BUY else SELL, a.dir)          // the side is felt; the minutes are in the text
        renderSoon()
    }

    private fun process(candles: List<Candle>, closed: Boolean) {
        val t0 = System.nanoTime(); val now = System.currentTimeMillis()
        val stale = feed?.isStale() == true
        val src = feed?.sources()
        val problems = listOfNotNull("livro de ofertas".takeIf { src?.book == false }, "futuros".takeIf { src?.futures == false }, "contratos em aberto".takeIf { src?.openInterest == false })
        val f = if (stale || candles.size < ScalpDesk.MIN_CANDLES) null else btcDesk.features(candles)
        if (f != null) { val u = engine.updateDetailed(candles, closed, false, now, f); LiveState.out = u.display; LiveState.sources = src; LiveState.updatedAt = now }
        val q = RobotHub.screen?.takeIf { now - it.time < 3000 && it.confident && it.instrument == Instrument.BTCUSDT }?.quote
        if (q != null && candles.isNotEmpty() && !stale) { LiveState.brokerOffset = (q.bid + q.ask) / 2 - candles.last().close; LiveState.brokerOffsetAt = now }
        if (q != null && q.time != spreadSeenAt && q.spread > 0 && q.spread < 500) noteSpread(q.spread, q.time, now)          // each reading once; an absurd value is a misread, not a spread
        val lc = candles.lastOrNull(); val rk = if (lc == null) 0L else lc.openTime * 31 + lc.close.toBits() * 7 + lc.volume.toBits() + candles.size
        roomViews["BTCUSDT"] = if (stale) null else if (rk == roomKey && roomMemo != null) roomMemo!!.copy(time = now)      // same candle, same votes: 150 rules are not run twice
            else runCatching { Rooms.evaluate(candles, now) }.getOrNull().also { roomMemo = it; roomKey = rk }
        // Super Salas beside the rooms. Information only, so it runs AFTER this update's alerts are out; only with the opt-in (its view feeds the alerts) it has to run first.
        // A failure is logged, the signals, the rooms and their alerts go on without it, and at the third in a row it switches itself off and says so.
        fun superStep() {
            superNow = if (superOn) runCatching { superRooms(candles, closed, stale, rk, now).also { superFails = 0 } }.onFailure { log.event("SUPER_ERROR", now, it.toString().replace(',', ' '))
                if (++superFails >= 3) { superOn = false; superMemo = null; LiveState.superRooms.clear(); LiveState.superOff = true
                    if (superAlerts) main.post { lastAlert = "Super Salas desligadas por erro: os alertas das salas voltaram às salas atuais"; lastAlertAt = System.currentTimeMillis(); renderSoon() } } }.getOrNull()
                else { if (superMemo != null || LiveState.superRooms.isNotEmpty()) { superMemo = null; LiveState.superRooms.clear() }; null }
            superDesk = if (superAlerts) runCatching { superNow?.asRoomsView?.copy(time = now) }.getOrNull() else null          // opt-in only: the weighted side, key and plan in the shape the alerts take
        }
        if (superAlerts) superStep() else { superDesk = null; if (stale || !superOn) superNow = null }
        var up = btcDesk.update(candles, closed, q?.spread ?: Double.NaN, stale, problems, f, nowMs = now, priceMs = feed?.lastReceivedAt ?: 0L); btcRecent = candles.takeLast(45)
        up = ScalpDesk.Update(up.signal.copy(latencyMicros = (System.nanoTime() - t0) / 1000), up.panel, up.trades, up.opened, up.change, up.features)
        val fd = feed
        publish(up, now, conn?.state != ConnStatus.State.RECONECTANDO, stale, q?.let { it.spread > Instrument.BTCUSDT.maxSpread } ?: false, closed, fd?.lastEventAt ?: 0L, fd?.lastReceivedAt ?: 0L, fd?.feedLatency ?: -1L)
        btc = up
        if (!superAlerts) superStep()
        mindsStep("BTCUSDT", candles, closed, stale, now)          // information only, after everything that alerts
        if (tonyOn) { tonyStep("BTCUSDT", candles, closed, conn?.state != ConnStatus.State.RECONECTANDO, stale, now, q?.spread ?: Double.NaN, tonyHigh, tonyLow, t0); tonyHigh = Double.NaN; tonyLow = Double.NaN }
        main.post(::render)
        runCatching { runner?.onBtcCandles(candles, closed, stale) }          // a handoff to the robot's own thread, after this update's alerts are out
    }

    /** Once a second on the worker: gold is analysed from the broker's own bid/ask read on MetaTrader's screen. */
    private fun goldTick() {
        if (prefs.symbol != "XAUUSD" && !prefs.alertGold && !(tonyOn && prefs.tonyAsset == "XAUUSD")) return
        val now = System.currentTimeMillis()
        val reading = RobotHub.accessibility != null || RobotHub.captureActive
        val q = RobotHub.screen?.takeIf { now - it.time < 3000 && it.confident && it.instrument == Instrument.XAUUSD }?.quote          // the reading's own time (one volatile read): a quote read once is never stamped as new again while the robot thread is busy
        if (q != null && q.time > goldQuoteAt) { goldCandles.onQuote(q); goldQuoteAt = q.time }
        val run = goldCandles.contiguous(); if (run < goldRun) goldDesk.reset(); goldRun = run          // a gap in the quotes restarts the analysis
        val cs = goldCandles.candles().takeLast(run + 1)
        val stale = now - goldQuoteAt > engine.config.staleMs
        var up = goldDesk.update(cs, false, q?.spread ?: Double.NaN, stale && cs.size >= ScalpDesk.MIN_CANDLES, listOf("volume (a corretora não mostra)", "livro de ofertas", "futuros"), nowMs = now); goldRecent = cs.takeLast(30)
        if (!reading) up = ScalpDesk.Update(up.signal.copy(blocked = "XAUUSD usa o preço da sua corretora: ligue a leitura da tela do MetaTrader na tela inicial, em Execução assistida e leitura de tela"), null, emptyList(), false, null, null)
        else if (q == null && cs.size < ScalpDesk.MIN_CANDLES) up = ScalpDesk.Update(up.signal.copy(blocked = "Abra o XAUUSD no MetaTrader para o aplicativo ler o preço · " + up.signal.blocked), null, emptyList(), false, null, null)
        roomViews["XAUUSD"] = if (stale) null else runCatching { Rooms.evaluate(cs, now, emptyMap()) }.getOrNull()      // no calibration for gold: reading only, no instruction
        val newBar = cs.size != goldBars; goldBars = cs.size
        publish(up, now, reading, stale, q?.let { it.spread > Instrument.XAUUSD.maxSpread } ?: false, newBar, 0L, if (q != null) now else 0L, -1L)     // the broker's screen carries no event time: never estimated
        mindsStep("XAUUSD", cs, false, stale, now)
        if (tonyOn) { val why = if (!reading) "XAUUSD usa o preço da sua corretora: ligue a leitura da tela do MetaTrader" else if (cs.size < ScalpDesk.MIN_CANDLES) "coletando candles do XAUUSD pela tela do MetaTrader (cerca de 90 minutos)" else ""
            if (newBar && cs.size > 1) tonyStep("XAUUSD", cs.subList(0, cs.size - 1), true, reading, stale, now, q?.spread ?: Double.NaN, Double.NaN, Double.NaN, 0L, why)
            tonyStep("XAUUSD", cs, false, reading, stale, now, q?.spread ?: Double.NaN, Double.NaN, Double.NaN, 0L, why) }
        gold = up; main.post(::render)
    }

    /** Opinion and scalper message as of the last CLOSED candle, per symbol: alerts about them never follow the flicker of the open candle. */
    private val settled = HashMap<String, Triple<Int, String, String>>()

    private fun publish(up: ScalpDesk.Update, now: Long, connected: Boolean, stale: Boolean, spreadHigh: Boolean, closedCandle: Boolean, eventMs: Long, receivedMs: Long, feedLatency: Long) {
        val g = up.signal; val sym = g.symbol
        LiveState.signals[sym] = g; up.panel?.let { LiveState.panels[sym] = it } ?: LiveState.panels.remove(sym)
        for (t in up.trades) log.trade(toTrade(t))
        if (up.opened) log.event("ENTRY", g.time, "$sym ${g.pos?.dir} ${g.quality.label}")
        val pos = RobotHub.screen?.takeIf { now - it.time < 3000 && it.confident && it.instrument?.symbol == sym && it.positionVisible }?.let { it.position != null }
        val pn = up.panel
        // SAIA and CUIDADO are urgent and pass at once; everything else waits for the candle to close
        if (pn != null && (closedCandle || sym !in settled || pn.headlineAdvice == Advice.SAIR || pn.headlineAdvice == Advice.CUIDADO))
            settled[sym] = Triple(pn.overall, pn.headline, pn.headlineAdvice?.takeIf { it != Advice.AGUARDAR && it != Advice.MANTER }?.let { it.name + pn.headlineDir } ?: "")
        val set = settled[sym] ?: Triple(0, "", "")
        val fired = alerts.update(AlertSnapshot(sym, now, g.state, g.quality, g.early, g.exit && g.pos == null, g.attention || (g.exit && g.pos != null), g.reversal,          /* the hard exit alert only for a close decided at the candle close; on the open candle it is a warning, which can still be taken back */
            connected, stale, spreadHigh,
            pn?.opinions?.firstOrNull { it.id == Specialists.RISK }?.veto == true, set.first, g.duration?.takeIf { g.state != ScalpState.AGUARDAR }?.likely ?: "", pos,
            if (g.exit) g.exitWhy else if (g.state != ScalpState.AGUARDAR) "força ${g.strength}" else "",
            set.second, set.third, warn = g.fastWarn))
        if (fired.isNotEmpty()) main.post { fired.forEach(::deliver) }
        val od = if (sym == "XAUUSD") goldOracle else btcOracle
        val audible = prefs.alertOn(AlertType.ORACULO) && (if (sym == "XAUUSD") prefs.alertGold else prefs.alertBtc)
        // trades between two updates: a touch of the target or stop is not lost, and nothing is thrown away while nobody could check it (reconnecting, no panel)
        if (sym == "BTCUSDT") feed?.book?.drainExtremes()?.let { carryHigh = if (carryHigh.isNaN()) it.first else maxOf(carryHigh, it.first); carryLow = if (carryLow.isNaN()) it.second else minOf(carryLow, it.second) }
        var ex = if (sym == "BTCUSDT" && !carryHigh.isNaN()) carryHigh to carryLow else null
        if (sym == "BTCUSDT" && ex != null) { tonyHigh = if (tonyHigh.isNaN()) ex.first else maxOf(tonyHigh, ex.first); tonyLow = if (tonyLow.isNaN()) ex.second else minOf(tonyLow, ex.second) }          // the trades between two updates, for Tony's stop and target touches
        // an operation put back after a restart is judged on everything traded since it started, stop first
        if (sym == "BTCUSDT" && roomsDesk.restored) roomsDesk.op?.let { o -> val since = btcRecent.filter { it.openTime + 60_000 > o.start }
            if (since.isNotEmpty()) ex = maxOf(since.maxOf { it.high }, ex?.first ?: g.price) to minOf(since.minOf { it.low }, ex?.second ?: g.price) }
        val (ov, said) = od.update(g, up.panel, up.features, OracleInput(closedCandle, now, eventMs, receivedMs, spreadHigh, feedLatency, roomViews[sym], ex?.first ?: Double.NaN, ex?.second ?: Double.NaN)); oracleViews[sym] = ov
        if (now - aliveAt > 15_000) { aliveAt = now; prefs.alive = now }
        for (t in od.drainTrades()) log.event("ORACLE_TRADE", t.exitTime, "$sym ${t.level.name} ${t.dir} ${t.why} ${t.kind} entry=${t.entry} exit=${t.exit} net=${"%.2f".format(java.util.Locale.US, t.net)} bars=${t.bars} sec=${t.second}")
        if (closedCandle && up.panel != null) prefs.saveOracleMemory(sym, od.memory.serialize())
        if (said.isNotEmpty()) main.post { said.forEach { deliverOracle(it, audible) } }
        val plain = roomViews[sym]; val rv = if (sym == "BTCUSDT") superDesk ?: plain else plain          // alerts and strip: the plain rooms, unless the user opted for the weighted consensus
        if (sym == "BTCUSDT") {
            roomsDesk.exitCfg = if (prefs.roomsCalcExit) RoomExit.SHIPPED else RoomExitConfig.OFF; val shut = btcRecent.let { r -> if (closedCandle) r else r.dropLast(1) }
            val ra = roomsDesk.update(if (stale || !connected) null else rv, g.price, now, maxOf(g.price, ex?.first ?: g.price), minOf(g.price, ex?.second ?: g.price), blind = stale, closed = shut)      // without data only the clock runs: the time exit is still announced
            if (ra.isNotEmpty()) { lastRoomAlert = ra.last(); lastRoomClose = ra.lastOrNull { it.kind == RoomAlertKind.FECHE } ?: lastRoomClose; ra.forEach { a -> main.post { deliverRoom(a) } }       // both texts at once; the gate replays the entry's buzz when the FECHE buzz ends
                roomsDesk.op?.let { o -> workerH.postDelayed({ runCatching { silentClock() } }, (o.end - now + 20).coerceAtLeast(20)) } }          // the time exit is checked at the very second it is due
            LiveState.rooms[sym] = RoomsLive(rv, roomsDesk.op, lastRoomAlert, rv?.team(), roomScore(), lastRoomClose, roomsDesk.exitView)          // the team is the 150 rules alone, as the lab measured it
            val sv = roomsDesk.save(); if (sv != savedRoom) { savedRoom = sv; prefs.roomOp = sv }          // written at once (commit): a FECHE is not repeated after a kill
        } else LiveState.rooms[sym] = RoomsLive(rv, null, null, rv?.team())
        if (sym == "BTCUSDT" && ((!(stale || !connected) && up.panel != null && up.features != null) || (roomsDesk.op == null && od.op == null))) { carryHigh = Double.NaN; carryLow = Double.NaN }          // gold never clears what BTC carries
        btcMind.cost = prefs.costBtc.toDouble(); btcOracle.cost = prefs.costBtc.toDouble()          // the user's own round-trip cost: the Oráculo's cost gates, its virtual results and the break-even it shows
        runCatching { mindViews[sym] = (if (sym == "XAUUSD") goldMind else btcMind).update(ov, roomViews[sym], if (sym == "BTCUSDT") roomsDesk.op else null, g.pos?.dir ?: g.early, said, od.wisdom, now, if (sym == "BTCUSDT") superNow else null) }.onFailure { log.event("MIND_ERROR", now, it.toString().replace(',', ' ')) }          // the voice must never take the signals down with it
        // spoken: only a sentence written in this very update, in its short form; an entry or exit cuts whatever was being said
        if (!tonyOn && audible && prefs.sound && sym == prefs.symbol && prefs.oracleVoice && ttsOk) mindViews[sym]?.talk?.firstOrNull { it.time == now && it.spoken.isNotEmpty() }?.let { l ->
            runCatching { tts?.speak(l.spoken, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "o" + l.time) } }
    }

    /** The one tag every window shows while the rooms are in an operation: side and time left, with the levels on the long form. */
    private fun roomTag(long: Boolean): String { val o = roomsDesk.op ?: return ""; val left = ((o.end - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        val t = "SALAS: " + (if (o.dir > 0) "COMPRA" else "VENDA") + " " + left / 60 + ":" + String.format(java.util.Locale.US, "%02d", left % 60)
        val off = LiveState.offset(System.currentTimeMillis())          // the same rule as the strip: broker prices when MetaTrader is being read, otherwise named as Binance
        return if (long && !o.target.isNaN()) t + String.format(java.util.Locale("pt", "BR"), " · alvo %,.0f · stop %,.0f ", o.target + (if (off.isNaN()) 0.0 else off), o.stop + (if (off.isNaN()) 0.0 else off)) + (if (off.isNaN()) "Binance" else "MT5") else t }

    private fun toTrade(t: ScalpTrade) = Trade(t.dir, t.entryTime, t.exitTime, t.entry, t.exit, t.pnlNet, t.bars, Grade.entries[minOf(t.quality.ordinal, 3)], t.regime, t.reason.replace(',', ' '), 0.0, 0.0)

    // ---- alerts ----

    /** Several windows can speak in the same instant and the phone only plays the last buzz: the most urgent one wins, duplicates are dropped. */
    private var buzzUntil = 0L; private var buzzPri = 0
    private class Buzz(val pri: Int, val dur: Long, val tag: Int, val born: Long, val play: () -> Unit)
    private var buzzNow: Buzz? = null
    /**
     * Plays [b] unless something more urgent is still sounding. 4 = hard exit, 3 = warning, 2 = entry, 1 = the rest.
     * An exit never queues: it plays at once and replaces what is sounding (the same one twice within 0.3 s is one buzz).
     * An entry is not lost to an exit or to an entry of the other side: it is replayed when that ends, unless it is by then older than 2.5 s. Main thread.
     */
    private fun buzz(b: Buzz) { val now = System.currentTimeMillis(); if (destroyed) return
        if (b.pri == 2 && now - b.born > 2500) return          // an entry buzz this late would mislead
        val c = buzzNow
        if (now < buzzUntil && c != null) {
            if (b.pri < c.pri) { if (b.pri == 2) main.postDelayed({ buzz(b) }, buzzUntil - now + 20); return }
            if (b.pri == c.pri) { if (b.tag == c.tag && (b.pri < 3 || now - buzzAt < 300)) return
                if (b.pri == 2) { main.postDelayed({ buzz(b) }, buzzUntil - now + 20); return }; if (b.pri < 2) return }
            // an entry cut short by an exit is not replayed: the last thing felt after an exit must not be "buy" or "sell"
        }
        buzzUntil = now + b.dur + 150; buzzAt = now; buzzNow = b; runCatching(b.play) }
    /** One table of shapes for every source, so the same command always feels and sounds the same. */
    private val BUY = 0; private val SELL = 1; private val EXIT = 2; private val EXIT_TARGET = 3; private val WARN = 4; private val FEED = 5; private val FEED_OP = 6; private val INFO = 7
    private val shapes = arrayOf(longArrayOf(0, 90, 70, 90), longArrayOf(0, 90, 70, 90, 70, 90), longArrayOf(0, 300, 120, 300, 120, 300), longArrayOf(0, 300, 120, 300, 120, 300),
        longArrayOf(0, 350, 100, 80), longArrayOf(0, 400), longArrayOf(0, 400, 150, 400), longArrayOf(0, 40))          // 2 short buy · 3 short sell · 3 long exit · long+short warning · 1 long feed · 2 long feed with operation
    private fun alert(pri: Int, shape: Int, tag: Int = 0, vib: Boolean = prefs.vibrate, snd: Boolean = prefs.sound) = buzz(Buzz(pri, shapes[shape].sum(), tag * 10 + shape, System.currentTimeMillis()) {
        if (vib) { val on = prefs.vibrateStrength.coerceIn(1, 255); val t = shapes[shape]
            runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(t, IntArray(t.size) { if (it % 2 == 1) on else 0 }, -1)) } }
        if (snd) { val st = prefs.soundStyle
            val tn = when (shape) { BUY -> if (st == 1) ToneGenerator.TONE_CDMA_PIP else if (st == 2) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP; SELL -> ToneGenerator.TONE_PROP_BEEP2
                EXIT -> ToneGenerator.TONE_PROP_NACK; EXIT_TARGET -> if (st == 2) ToneGenerator.TONE_PROP_NACK else ToneGenerator.TONE_PROP_ACK; WARN -> ToneGenerator.TONE_PROP_PROMPT
                FEED, FEED_OP -> ToneGenerator.TONE_SUP_ERROR; else -> ToneGenerator.TONE_CDMA_ABBR_ALERT }
            runCatching { tone?.startTone(tn, if (shape == EXIT || shape == EXIT_TARGET) 400 else if (shape == FEED || shape == FEED_OP) 300 else 180) } } })
    private var buzzAt = 0L; private var blockBuzzAt = 0L; private var staleAt = 0L
    /** One redraw for any number of alerts delivered in the same instant. Main thread. */
    private var renderPending = false
    private fun renderSoon() { if (renderPending) return; renderPending = true; main.post { renderPending = false; render() } }

    private fun deliver(a: Alert) {
        if (destroyed) return
        if (tonyOn && a.type !in setOf(AlertType.CONEXAO_PERDIDA, AlertType.DADOS_ATRASADOS, AlertType.SPREAD_ELEVADO)) { log.event("ALERT_" + a.type.name, a.time, "(modo Tony: não entregue) " + a.text.replace(',', ' ')); return }
        note((if (a.type == AlertType.MENSAGEM || a.type == AlertType.OPINIAO_MUDOU) "Especialistas: " else "Painel: ") + a.text, a.type == AlertType.SAIDA, System.currentTimeMillis())          // the source that said it: the specialists' count is not the panel's signal
        log.event("ALERT_" + a.type.name, a.time, a.text.replace(',', ' '))
        val kind = when (a.type) { AlertType.COMPRA, AlertType.VENDA -> 0; AlertType.SAIDA, AlertType.REVERSAO, AlertType.PERDEU_FORCA, AlertType.INVALIDADO -> 1
            AlertType.CONEXAO_PERDIDA, AlertType.DADOS_ATRASADOS, AlertType.SPREAD_ELEVADO, AlertType.RISCO_EXCESSIVO -> 2; else -> 3 }
        when { a.type == AlertType.SAIDA -> { runCatching { tts?.stop() }; alert(4, EXIT) }; kind == 1 -> alert(3, WARN); kind == 0 -> alert(2, if (a.type == AlertType.VENDA) SELL else BUY, if (a.type == AlertType.VENDA) -1 else 1)
            kind == 2 -> alert(1, FEED); else -> alert(1, INFO) }
        renderSoon()
    }

    /**
     * A message of the Oráculo reaches the screen: stamps the emission time (the last step of the latency trail),
     * logs the whole trail and gives each command its own vibration, so it can be told apart with the phone muted.
     */
    private fun deliverOracle(m: OracleMessage, audible: Boolean) {
        if (destroyed) return
        m.emittedMs = System.currentTimeMillis()
        log.event("ORACLE_" + (if (m.command == OracleCommand.NENHUM) m.state.name else m.command.name), m.time,
            m.text.replace(',', ' ') + " | evento=${m.eventMs} recebido=${m.receivedMs} calculado=${m.computedMs} exibido=${m.emittedMs} total_ms=${m.totalLatency}")
        if (tonyOn) return          // Tony mode: the Oráculo is evidence for Tony, never a second voice
        if (m.command == OracleCommand.SAIA && !audible) { note("Oráculo: " + m.text, true, m.emittedMs); renderSoon() }          // with its sound switched off an exit still leaves its text
        if (m.command != OracleCommand.NENHUM && audible) {
            note("Oráculo: " + m.text, m.command == OracleCommand.SAIA, m.emittedMs)
            val blocked = m.state == OracleState.BLOQUEADA && m.emittedMs - blockBuzzAt < 60_000          // the reason of a blocked entry changes often: one buzz a minute
            when { m.command == OracleCommand.SAIA -> alert(4, if (m.state == OracleState.ALVO) EXIT_TARGET else EXIT); m.command == OracleCommand.COMPRA -> alert(2, BUY, 1); m.command == OracleCommand.VENDA -> alert(2, SELL, -1)
                !blocked -> { if (m.state == OracleState.BLOQUEADA) blockBuzzAt = m.emittedMs; alert(1, WARN) } }
        }
        renderSoon()
    }

    // ---- windows ----

    private fun overlayParams(w: Int, h: Int, x: Int, y: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }

    private val density get() = resources.displayMetrics.density
    /** Keeps a window reachable: at least 48 dp of it stays inside the screen. */
    private fun clamp(p: WindowManager.LayoutParams, v: View?) { val dm = resources.displayMetrics; val w = v?.width?.takeIf { it > 0 } ?: dpi(60); val keep = dpi(48)
        p.x = p.x.coerceIn(minOf(0, keep - w), maxOf(0, dm.widthPixels - keep)); p.y = p.y.coerceIn(0, maxOf(0, dm.heightPixels - keep - dpi(24))) }
    private var roomsParams: WindowManager.LayoutParams? = null
    private fun clampAll() {
        val rw = roomsWin; val rp = roomsParams; if (rw != null && rp != null) { clamp(rp, rw); val dm = resources.displayMetrics; rp.y = rp.y.coerceIn(0, (dm.heightPixels - rw.height).coerceAtLeast(0)); runCatching { wm.updateViewLayout(rw, rp) }; prefs.roomsX = rp.x; prefs.roomsY = rp.y }
        if (::root.isInitialized && root.isAttachedToWindow) { clamp(panelParams, root); runCatching { wm.updateViewLayout(root, panelParams) }; prefs.panelX = panelParams.x; prefs.panelY = panelParams.y }
        val iv = icon; val ip = iconParams; if (iv != null && ip != null) { clamp(ip, iv); runCatching { wm.updateViewLayout(iv, ip) }; prefs.iconX = ip.x; prefs.iconY = ip.y }
        val sv = spec; val sp = specParams; if (sv != null && sp != null) { clamp(sp, sv); sizeSpec(); prefs.specX = sp.x; prefs.specY = sp.y }
        val ow = oracleWin; val op = oracleParams; if (ow != null && op != null) { clamp(op, ow); sizeOracle(); prefs.oracleX = op.x; prefs.oracleY = op.y }
        val tw = tonyWin; val tp = tonyParams; if (tw != null && tp != null) { clamp(tp, tw); sizeTony(); prefs.tonyX = tp.x; prefs.tonyY = tp.y }
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) { super.onConfigurationChanged(newConfig); main.postDelayed({ clampAll() }, 300) }
    private fun wrap() = WindowManager.LayoutParams.WRAP_CONTENT

    /** Size of the main panel's content: explicit when open, wrapping the pill when minimised. The window itself wraps it. */
    private fun sizePanel() {
        panel.minimized = prefs.panelMin
        panel.layoutParams = LinearLayout.LayoutParams(if (prefs.panelMin) wrap() else dpi(prefs.panelWidth), if (prefs.panelMin) wrap() else dpi(if (prefs.mode == PanelMode.COMPACTO) minOf(prefs.panelHeight, 56) else prefs.panelHeight))
    }

    private fun sizeSpec() {
        val v = spec ?: return; val p = specParams ?: return; val dm = resources.displayMetrics
        v.minimized = prefs.specMin
        p.width = if (prefs.specMin) wrap() else minOf(dpi(prefs.specWidth), dm.widthPixels); p.height = if (prefs.specMin) wrap() else minOf(dpi(prefs.specHeight), dm.heightPixels - dpi(40))
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** Quick sizes: compact → standard → expanded → compact. */
    private fun cyclePanel() {
        val next = when { prefs.panelWidth < 240 -> Prefs.PANEL_W to Prefs.PANEL_H; prefs.panelWidth < 290 -> 300 to 300; else -> 200 to 70 }
        prefs.panelWidth = next.first; prefs.panelHeight = next.second; prefs.panelMin = false; sizePanel(); root.post { separate() }
    }

    private fun sizeOracle() {
        val v = oracleWin ?: return; val p = oracleParams ?: return; val dm = resources.displayMetrics
        v.minimized = prefs.oracleMin
        p.width = if (prefs.oracleMin) wrap() else minOf(dpi(prefs.oracleWidth), dm.widthPixels); p.height = if (prefs.oracleMin) wrap() else minOf(dpi(prefs.oracleHeight), dm.heightPixels - dpi(40))
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** Quick sizes of the Oráculo: message strip → standard → full (chart and history) → strip. */
    private fun cycleOracle() {
        val next = when { prefs.oracleHeight < 150 -> Prefs.ORACLE_W to Prefs.ORACLE_H; prefs.oracleHeight < 300 -> 330 to 430; else -> 230 to 84 }
        prefs.oracleWidth = next.first; prefs.oracleHeight = next.second; prefs.oracleMin = false; sizeOracle()
    }

    private fun showOracle() {
        if (oracleWin != null || !prefs.oracleVisible) return
        val p = overlayParams(wrap(), wrap(), prefs.oracleX, prefs.oracleY); clamp(p, null)
        val v = OracleWindow(this, prefs) { prefs.oracleVisible = false; prefs.oracleMin = false; android.widget.Toast.makeText(this, "Oráculo oculto: reative em Configurações", android.widget.Toast.LENGTH_LONG).show(); oracleWin?.let { runCatching { wm.removeView(it) } }; oracleWin = null; oracleParams = null }
        v.handle.setOnTouchListener(Dragger(v, p, pinch = false, onTap = { if (prefs.oracleMin) { prefs.oracleMin = false; sizeOracle() } }, onLong = { prefs.oracleMin = !prefs.oracleMin; sizeOracle() }) { clamp(p, v); runCatching { wm.updateViewLayout(v, p) }; prefs.oracleX = p.x; prefs.oracleY = p.y })
        v.grip.setOnTouchListener(Resizer(170, 70, 2000, 3000, { prefs.oracleWidth to prefs.oracleHeight }) { w, h, _ -> prefs.oracleWidth = w; prefs.oracleHeight = h; sizeOracle() })
        v.onMinimize = { prefs.oracleMin = !prefs.oracleMin; sizeOracle() }
        v.onCycleSize = { cycleOracle() }
        if (runCatching { wm.addView(v, p) }.isFailure) return
        oracleWin = v; oracleParams = p; sizeOracle()
    }

    private fun cycleSpec() {
        val dm = resources.displayMetrics; val fullW = (dm.widthPixels / density).toInt() - 12; val fullH = (dm.heightPixels / density * 0.82f).toInt()
        val next = when { prefs.specHeight < 400 -> Prefs.SPEC_W to Prefs.SPEC_H; prefs.specHeight < fullH - 20 -> fullW to fullH; else -> 260 to 300 }          // by height: on a 360 dp screen the full width is close to the standard one and the step was skipped
        prefs.specWidth = next.first; prefs.specHeight = next.second; prefs.specMin = false; sizeSpec()
    }

    private fun buildWindows() {
        panel = SignalPanel(this, prefs)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(panel) }
        sizePanel()
        strip = if (prefs.execEnabled || runner?.hasOpenPosition() == true) RobotStrip(this, robotListener).also {
            it.background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(prefs.theme.surface) }; it.setPadding(dpi(10), dpi(6), dpi(10), dpi(8))
            root.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(4) }) } else null
        panelParams = overlayParams(wrap(), wrap(), prefs.panelX, prefs.panelY)
        root.visibility = if (prefs.panelVisible && !tonyOn) View.VISIBLE else View.GONE          // Tony mode: the normal windows are off the screen, their analysis goes on
        panel.handle.setOnTouchListener(Dragger(root, panelParams, pinch = true, onTap = { act(prefs.panelTap, true) }, onLong = { prefs.panelMin = !prefs.panelMin; sizePanel(); root.post { separate() } }) { clamp(panelParams, root); runCatching { wm.updateViewLayout(root, panelParams) }; prefs.panelX = panelParams.x; prefs.panelY = panelParams.y; separate() })
        panel.grip.setOnTouchListener(Resizer(150, 60, 420, 460, { prefs.panelWidth to prefs.panelHeight }) { w, h, done -> prefs.panelWidth = w; prefs.panelHeight = h; sizePanel(); if (done) root.post { separate() } })
        panel.onMinimize = { prefs.panelMin = !prefs.panelMin; sizePanel(); root.post { separate() } }
        panel.onCycleSize = { cyclePanel() }
        clamp(panelParams, null); if (runCatching { wm.addView(root, panelParams) }.isFailure) { stopSelf(); return }
        if (prefs.iconVisible && !tonyOn) {
            val v = SpecialistsIcon(this, prefs); val p = overlayParams(dpi(prefs.iconSize), dpi(prefs.iconSize), prefs.iconX, prefs.iconY)
            v.setOnTouchListener(Dragger(v, p, pinch = false, onTap = { act(prefs.iconTap, false) }, onLong = {}) { clamp(p, v); runCatching { wm.updateViewLayout(v, p) }; prefs.iconX = p.x; prefs.iconY = p.y; separate() })
            clamp(p, null); runCatching { wm.addView(v, p) }; icon = v; iconParams = p
        }
        if (tonyOn) showTony() else { showOracle(); showRooms() }
        render()
    }

    private fun removeWindows() {
        for (v in listOfNotNull(if (::root.isInitialized) root else null, icon, spec, oracleWin, roomsWin, tonyWin)) runCatching { wm.removeView(v) }
        roomsWin = null; roomsParams = null; tonyWin = null; tonyParams = null
        icon = null; iconParams = null; spec = null; specParams = null; oracleWin = null; oracleParams = null
    }

    /** Keeps the specialists icon from sitting on top of the main panel: it is moved just above or below it. */
    private fun separate() {
        val iv = icon ?: return; val ip = iconParams ?: return
        if (root.visibility != View.VISIBLE || root.width == 0) return
        val a = Rect(panelParams.x, panelParams.y, panelParams.x + root.width, panelParams.y + root.height); val b = Rect(ip.x, ip.y, ip.x + iv.width, ip.y + iv.height)
        if (!Rect.intersects(a, b)) return
        ip.y = if (a.top - iv.height - dpi(6) >= 0) a.top - iv.height - dpi(6) else a.bottom + dpi(6)
        runCatching { wm.updateViewLayout(iv, ip) }; prefs.iconX = ip.x; prefs.iconY = ip.y
    }

    private fun act(a: TapAction, fromPanel: Boolean) {
        when (a) {
            TapAction.ALTERNAR -> if (fromPanel) cyclePanel() else toggleSpecialists()
            TapAction.ESPECIALISTAS -> toggleSpecialists()
            TapAction.INDICADORES -> startActivity(Intent(this, IndicatorsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            TapAction.CONFIGURAR -> startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            TapAction.NADA -> {}
        }
    }

    private fun toggleSpecialists() {
        spec?.let { runCatching { wm.removeView(it) }; spec = null; specParams = null; return }
        val dm = resources.displayMetrics
        val p = overlayParams(wrap(), wrap(), prefs.specX.coerceIn(0, maxOf(0, dm.widthPixels - dpi(120))), prefs.specY.coerceIn(0, maxOf(0, dm.heightPixels - dpi(120))))
        val v = SpecialistsWindow(this, prefs) { toggleSpecialists() }
        v.handle.setOnTouchListener(Dragger(v, p, pinch = false, onTap = {}, onLong = {}) { clamp(p, v); runCatching { wm.updateViewLayout(v, p) }; prefs.specX = p.x; prefs.specY = p.y })
        v.grip.setOnTouchListener(Resizer(240, 260, 2000, 3000, { prefs.specWidth to prefs.specHeight }) { w, h, _ -> prefs.specWidth = w; prefs.specHeight = h; sizeSpec() })
        v.onMinimize = { prefs.specMin = !prefs.specMin; sizeSpec() }
        v.onCycleSize = { cycleSpec() }
        if (runCatching { wm.addView(v, p) }.isFailure) return
        spec = v; specParams = p; sizeSpec(); render()
    }

    private fun render() {
        if (destroyed) return
        if (!::panel.isInitialized) return
        val sym = prefs.symbol; val gold = sym == "XAUUSD"
        val up = if (gold) this.gold else btc; val desk = if (gold) goldDesk else btcDesk
        val live = livePx.takeIf { !gold && !it.isNaN() && System.currentTimeMillis() - livePxAt < 3000 }          // newest trade price: price and result line are not held back by a slow analysis
        val secs = (60 - (System.currentTimeMillis() / 1000) % 60).toInt()
        val alert = lastAlert.takeIf { System.currentTimeMillis() - lastAlertAt < 10_000 } ?: ""
        panel.apply(PanelData(up?.signal?.let { g -> if (live != null && g.blocked.isEmpty()) g.copy(price = live) else g }, if (gold) null else conn, secs, if (gold) "Corretora (tela do MetaTrader)" else "Binance", alert, if (gold) goldRecent else btcRecent, if (gold) "" else roomTag(true)))
        icon?.set(up?.panel); spec?.set(up?.panel, desk.timeline.changes); oracleWin?.set(oracleViews[sym], mindViews[sym], if (gold) "" else roomTag(false).let { t -> val c = lastRoomClose?.takeIf { System.currentTimeMillis() - it.time < 12_000 }; if (c == null) t else if (t.isEmpty()) "SALAS: FECHE A " + (if (c.dir > 0) "COMPRA" else "VENDA") else "FECHE → $t" }, LiveState.superRooms[sym])          // a close of the rooms is named on the Oráculo too, for as long as the strip blinks it
        roomsWin?.set(LiveState.rooms[sym], LiveState.superRooms[sym], LiveState.minds[sym])
        tonyWin?.set(LiveState.tony?.takeIf { it.symbol == prefs.tonyAsset }, conn?.state == ConnStatus.State.RECONECTANDO, if (prefs.tonyAsset == "BTCUSDT") LiveState.offset(System.currentTimeMillis()) else Double.NaN)
        LiveState.conn = conn; LiveState.stale = feed?.isStale() ?: true
        val ro = RobotHub.output; strip?.apply(ro)
        if (root.isAttachedToWindow) { val loc = IntArray(2); root.getLocationOnScreen(loc); RobotHub.panelBox = Box(loc[0], loc[1], loc[0] + root.width, loc[1] + root.height) } else RobotHub.panelBox = null
        // every other floating window too: the robot refuses to tap a MetaTrader button that one of them covers
        RobotHub.overlayBoxes = listOfNotNull<View>(roomsWin, oracleWin, spec, icon, tonyWin).filter { it.isAttachedToWindow && it.width > 0 }.map { v -> val l = IntArray(2); v.getLocationOnScreen(l); Box(l[0], l[1], l[0] + v.width, l[1] + v.height) }
        val rs = ro?.state
        if (strip != null && rs != lastRobotState) {
            if (rs == RobotState.SAIA) { if (!lastAlert.startsWith("ROBÔ:") || System.currentTimeMillis() - lastAlertAt > 5000) { lastAlert = "ROBÔ: SAIA DA OPERAÇÃO"; lastAlertAt = System.currentTimeMillis() }; alert(4, EXIT) } else if (rs == RobotState.PREPARANDO) alert(1, WARN)
            lastRobotState = rs
        }
    }

    private fun toast(s: String) { if (s.isNotEmpty()) Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    /** Buttons of the optional assisted-execution strip. In Autônomo the AUTO button switches unattended execution on and off. */
    private val robotListener = object : RobotStrip.Listener {
        override fun startPause() { val c = RobotHub.controller ?: return; val o = RobotHub.output
            if (o == null || o.state == RobotState.PAUSADO) { if (o?.blocks?.any { "EMERGÊNCIA" in it } == true) c.clearEmergency(); c.start() } else c.pause() }
        override fun auto() { val c = RobotHub.controller ?: return; val on = RobotHub.output?.autoEnabled != true
            c.setAuto(on) { why -> toast(if (why != null) "Execução automática NÃO ligada: $why" else if (on) "Execução automática LIGADA: o robô abre e fecha sozinho dentro dos seus limites. Toque em MANUAL para desligar." else "Execução automática desligada.") } }
        override fun approve() { RobotHub.controller?.approve { toast(it.message) } }
        override fun close() { RobotHub.controller?.closePosition { toast(it) } }
        override fun emergency() { RobotHub.controller?.emergency { toast("EMERGÊNCIA: " + it.joinToString("; ")) } }
        override fun warRoom() { toggleSpecialists() }
    }

    /** Drag to move; two-finger pinch resizes the main panel; a short tap and a 1.5 s press are reported. */
    private inner class Dragger(private val view: View, private val p: WindowManager.LayoutParams, private val pinch: Boolean,
                                private val onTap: () -> Unit, private val onLong: () -> Unit, private val onEnd: () -> Unit) : View.OnTouchListener {
        private var sx = 0f; private var sy = 0f; private var px = 0; private var py = 0; private var downAt = 0L; private var moved = false
        private val longPress = Runnable { moved = true; onLong() }
        private var span = 0f; private var spanW = 0; private var spanH = 0
        private val slop = android.view.ViewConfiguration.get(this@OverlayService).scaledTouchSlop
        private fun spread(e: MotionEvent) = kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (pinch && e.pointerCount >= 2) {
                main.removeCallbacks(longPress); moved = true
                if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN || span == 0f) { span = spread(e); spanW = panel.width; spanH = panel.height }
                else if (e.actionMasked == MotionEvent.ACTION_MOVE && span > 0f && !prefs.panelMin) {
                    val k = spread(e) / span
                    prefs.panelWidth = (spanW * k / density).toInt().coerceIn(150, 420); prefs.panelHeight = (spanH * k / density).toInt().coerceIn(60, 460); sizePanel()
                }
                return true
            }
            if (span != 0f) { span = 0f; sx = e.rawX; sy = e.rawY; px = p.x; py = p.y }       // after a pinch the remaining finger starts a fresh drag
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; px = p.x; py = p.y; downAt = e.eventTime; moved = false; main.postDelayed(longPress, 1500) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) > slop || abs(dy) > slop) { moved = true; main.removeCallbacks(longPress) }
                    if (moved) { p.x = px + dx.toInt(); p.y = py + dy.toInt(); runCatching { wm.updateViewLayout(view, p) } }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (!moved && e.eventTime - downAt < 400) onTap() else if (view.isAttachedToWindow) onEnd()
                }
            }
            return true
        }
    }

    /** The corner grip: free resize in dp between the given limits; [apply] gets (width, height, finished). */
    private inner class Resizer(private val minW: Int, private val minH: Int, private val maxW: Int, private val maxH: Int,
                                private val current: () -> Pair<Int, Int>, private val apply: (Int, Int, Boolean) -> Unit) : View.OnTouchListener {
        private var sx = 0f; private var sy = 0f; private var w0 = 0; private var h0 = 0
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val dm = resources.displayMetrics; val capW = minOf(maxW, (dm.widthPixels / density).toInt()); val capH = minOf(maxH, (dm.heightPixels / density).toInt() - 40)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; val c = current(); w0 = c.first; h0 = c.second }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    apply((w0 + (e.rawX - sx) / density).toInt().coerceIn(minW, capW), (h0 + (e.rawY - sy) / density).toInt().coerceIn(minH, capH), e.actionMasked != MotionEvent.ACTION_MOVE)
            }
            return true
        }
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("overlay", "Sinal flutuante", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "overlay").setContentTitle("BTC Signal ativo").setContentText("Toque para abrir o aplicativo")
            .setSmallIcon(android.R.drawable.ic_menu_compass).setOngoing(true)
            .setContentIntent(android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Parar", android.app.PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), android.app.PendingIntent.FLAG_IMMUTABLE)).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
    }

    companion object { const val ACTION_RELOAD = "btc.overlay.RELOAD"; const val ACTION_STOP = "btc.overlay.STOP" }
}
