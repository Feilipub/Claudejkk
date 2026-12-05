package btc.overlay

import android.content.Context
import android.os.Handler
import btc.engine.BrokerPosition
import btc.engine.Candle
import btc.engine.CapitalProtection
import btc.engine.Council
import btc.engine.ExecOutcome
import btc.engine.ExecutionEngine
import btc.engine.Instrument
import btc.engine.PaperBroker
import btc.engine.PerformanceBook
import btc.engine.ProtectionState
import btc.engine.Quote
import btc.engine.QuoteCandles
import btc.engine.Readiness
import btc.engine.Robot
import btc.engine.RobotOutput
import btc.engine.RobotState
import btc.engine.SavedPosition
import btc.engine.ScreenFrame
import btc.engine.ScreenReader
import btc.engine.ScreenState
import btc.engine.Venue
import java.util.concurrent.Executors

/**
 * Runs the robot of the selected instrument inside the overlay service. Every method that touches
 * the robot runs on the robot's own thread ([worker]), never on the analysis thread: a close on MetaTrader
 * sleeps for seconds. Candles arrive through a latest-wins inbox; the screens talk to it through [RobotController].
 */
class RobotRunner(private val ctx: Context, private val worker: Handler, private val main: Handler, private val onChange: () -> Unit) : RobotController {
    private val settings = RobotSettings(ctx); private val engineSettings = Prefs(ctx)
    private val pool = Executors.newFixedThreadPool(4)
    private val paper = PaperBroker()
    private val screenBroker = ScreenBroker({ settings.venue }, { settings.autoCloses }, { if (settings.venue == Venue.DEMO) settings.autoCloses = settings.autoCloses + 1 }) { readScreen(System.currentTimeMillis()) }
    private val goldCandles = QuoteCandles()
    private lateinit var protection: CapitalProtection
    private lateinit var exec: ExecutionEngine
    private lateinit var robot: Robot
    private lateinit var perf: PerformanceBook
    @Volatile lateinit var instrument: Instrument; private set
    private var candles: List<Candle> = emptyList(); private var closed = false; private var feedAt = 0L; private var feedOk = false
    private var lastQuote: Quote? = null
    private var savedProtection: ProtectionState? = null; private var savedReadiness: Readiness? = null; private var bars = 0L

    /** false = assisted execution is switched off: the runner only reads the platform's screen (quotes for gold, open position). */
    @Volatile var active = false
    // written on the worker thread after every update, read from any thread
    @Volatile private var openNow = false; @Volatile private var troubleNow: String? = null; @Volatile private var lockNow: String? = null

    /**
     * true while the robot has a position registered, or an order that was sent and never confirmed (a position may
     * exist): in both cases the robot's strip stays on the panel. Safe to call from any thread.
     */
    fun hasOpenPosition(): Boolean = openNow || lockNow != null
    /**
     * Short text when the user is needed: a position is open and a close attempt failed, a safe state is set, it was
     * restored after a restart and not seen again, or the exit has to be done by hand; or an order was sent and never
     * confirmed. null otherwise. Read-only and safe to call from any thread.
     */
    fun trouble(): String? = troubleNow

    init { build(paused = true); RobotHub.controller = this }

    /** Why the robot cannot be rebuilt now, or null. A rebuild would drop the position, its stop and target, or the unconfirmed order, from the running robot. */
    private fun locked(): String? = if (::robot.isInitialized && (robot.position != null || exec.hasUnconfirmed)) LOCKED else null

    /** Returns null when the robot was (re)built, otherwise why the existing one was kept. */
    private fun build(paused: Boolean): String? {
        locked()?.let { return it }
        val was = if (::instrument.isInitialized) instrument else null
        instrument = settings.instrument
        protection = CapitalProtection(settings.limits, settings.protection)
        exec = ExecutionEngine(if (settings.venue == Venue.PAPER) paper else screenBroker, protection, settings.mode, settings.readiness)
        perf = settings.loadPerformance(); RobotHub.perf = perf
        robot = Robot(instrument, engineSettings.engineConfig(), Council(btc.engine.CouncilConfig(requireEngineSignal = true), pool = pool, performance = { a, i -> perf.forWeights(a, i) }), exec, perf)
        robot.paused = paused; if (was != instrument) goldCandles.reset(); screenBroker.forget()          // an unrelated settings change does not throw away the gold warm-up
        // Written with commit() at the three moments that matter (before the tap, on the confirmed fill, on the settle), never per tick.
        // Not guarded by "mine": a runner that was replaced must still be able to record an order that was already on its way.
        robot.journal = { settings.saved = it }
        restoreSaved(System.currentTimeMillis())
        return null
    }

    /**
     * What was on disk when this robot was built (a restart, or the settings coming back to the saved instrument and
     * venue). Nothing here assumes the position still exists: the robot is paused, AUTO is off, entries are blocked,
     * and only a reading of MetaTrader confirms or settles it (see [Robot.recover]).
     */
    private fun restoreSaved(now: Long) {
        val sv = settings.saved ?: return
        when {
            // the paper position lived in this app's memory and died with it: there is nothing to look after and no result to book
            sv.venue == Venue.PAPER -> { settings.saved = null; RobotHub.lastMessage = "operação de paper trading interrompida pelo reinício: descartada, fora das estatísticas" }
            // the settings now point elsewhere: this robot cannot watch it. Entries are blocked; the record is kept until the user checks (CONFERI)
            sv.symbol != instrument.symbol || sv.venue != settings.venue -> protection.enterSafeState(now, SAVED_ELSEWHERE + "${sv.symbol} em ${sv.venue.label}: confira o MetaTrader")
            else -> {
                if (protection.state.safeReason?.startsWith(SAVED_ELSEWHERE) == true) protection.leaveSafeState(now)          // it is this robot's again: the reason below replaces the notice
                if (sv.confirmed) screenBroker.restore(BrokerPosition(sv.symbol, sv.dir, sv.lots, sv.entry))
                if (robot.recover(sv, now)) { openNow = sv.confirmed; troubleNow = if (sv.confirmed) RECOVERING else UNCONFIRMED }
                else { screenBroker.forget(); protection.enterSafeState(now, SAVED_ELSEWHERE + "${sv.symbol} que não pôde ser lida: confira o MetaTrader") }          // a damaged record still blocks entries
            }
        }
        lockNow = locked()
    }

    /**
     * Runs one robot step. A failure is never swallowed with the automation armed: AUTO goes off, the safe state
     * "erro interno" blocks new entries until the user checks (CONFERI) and the panel is told.
     */
    private inline fun guarded(now: Long, block: () -> Unit) {
        try { block() } catch (e: Exception) {
            android.util.Log.e("RobotRunner", "robot step failed", e)
            runCatching { exec.disableAuto(); exec.reject(); protection.enterSafeState(now, "erro interno") }
            runCatching {
                val prev = RobotHub.output; val why = protection.state.safeReason ?: "erro interno"
                publish(RobotOutput(instrument, prev?.state ?: RobotState.PAUSADO, prev?.decision, null, robot.position, prev?.positionLots ?: 0.0, Double.NaN,
                    prev?.stop ?: Double.NaN, prev?.target ?: Double.NaN, null, listOf("estado seguro: $why"), prev?.price ?: Double.NaN, prev?.spread ?: Double.NaN,
                    Long.MAX_VALUE / 4, false, "erro interno (${e.javaClass.simpleName}): AUTO desligado" + (if (robot.position != null) ", o stop do robô pode não estar funcionando: confira a posição no MetaTrader" else ""),
                    now, 0, exec.mode, exec.broker.venue, exec.autoEnabled))
            }
        }
    }

    /** Binance candles (from the analysis thread). Used only when the robot's instrument is BTCUSDT. */
    fun onBtcCandles(cs: List<Candle>, lastClosed: Boolean, stale: Boolean) {
        // called on the analysis thread: only hands the newest update over. feedAt is the time it arrived, so a wait behind a close never makes old candles look fresh
        if (inbox.getAndSet(Feed(cs, lastClosed, stale, System.currentTimeMillis())) == null) worker.post(::drain)
    }
    private class Feed(val cs: List<Candle>, val closed: Boolean, val stale: Boolean, val at: Long)
    private val inbox = java.util.concurrent.atomic.AtomicReference<Feed?>(null)
    private fun drain() { val f = inbox.getAndSet(null) ?: return; if (stopped) return
        candles = f.cs; closed = f.closed; feedAt = f.at; feedOk = !f.stale
        if ((active || openNow || lockNow != null) && instrument == Instrument.BTCUSDT) step() }          // an open position keeps its stop, and an unconfirmed order keeps being watched, even with assisted execution switched off
    @Volatile private var stopped = false
    private val loop = object : Runnable { override fun run() { if (stopped) return; tick(); if (!stopped) worker.postDelayed(this, 1000) } }          // re-posted after the tick returns: it cannot pile up
    init { worker.postDelayed(loop, 1000) }

    /** Once a second (robot thread): refresh the screen reading and, for gold, advance the robot on broker quotes. */
    fun tick() { val now = System.currentTimeMillis(); guarded(now) { tickNow(now) } }

    private fun tickNow(now: Long) {
        val s = readScreen(now)
        if (!active && !openNow && lockNow == null) return
        if (instrument == Instrument.XAUUSD) {
            val q = s?.takeIf { it.confident && it.instrument == Instrument.XAUUSD }?.quote?.copy(time = now)
            if (q != null) { goldCandles.onQuote(q); lastQuote = q }
            robot.entriesOff = !active
            val out = robot.update(goldCandles.candles(), false, q, now, if (q == null) Long.MAX_VALUE / 4 else now - RobotHub.screenAt, connected = q != null)
            publish(out)
        } else if ((candles.isNotEmpty() || lockNow != null) && now - feedAt > 1500) step()          // keeps stops and the safe state alive when the feed is silent, or never came (a restored position before the first candle)
    }

    /** A command from the screens: on the robot thread, never after [stop], and a failure goes through [guarded] instead of killing the app. */
    private fun cmd(block: () -> Unit) { worker.post { if (!stopped) guarded(System.currentTimeMillis(), block) } }

    private fun step() { if (stopped) return
        // Binance candles and prices must never reach the robot of another instrument: gold only advances on broker quotes
        if (instrument != Instrument.BTCUSDT) { tick(); return }
        val now = System.currentTimeMillis(); guarded(now) { stepNow(now) }
    }

    private fun stepNow(now: Long) {
        val cs = candles; if (cs.isEmpty() && lockNow == null) return          // with a position (or an unconfirmed order) the robot runs on the broker's quote even before the first candle
        val s = RobotHub.screen?.takeIf { now - RobotHub.screenAt < 3000 && it.confident && it.instrument == Instrument.BTCUSDT }
        // the feed only tells us it is late while it still speaks: silence for 10 s is a lost connection too
        val age = now - feedAt; val live = feedOk && age < 10_000 && cs.isNotEmpty()
        // real broker bid/ask when MetaTrader is being read; otherwise the Binance price with the typical broker spread, but only
        // while the feed is alive: a frozen candle stamped "now" is not a price, and the stop must not be judged (nor a result shown) on it
        val q = s?.quote?.copy(time = now) ?: if (live) cs.last().close.let { Quote(instrument.symbol, it - instrument.defaultCost / 2, it + instrument.defaultCost / 2, now) } else null
        if (q != null) { lastQuote = q; paper.onQuote(q) }
        robot.entriesOff = !active
        publish(robot.update(cs, closed, q, now, if (live) age else maxOf(age, 60_000), connected = live))
    }

    private fun publish(out: btc.engine.RobotOutput) {
        val mine = RobotHub.controller === this          // a runner that was replaced by a new service never writes over the new one
        if (mine) { RobotHub.output = out; if (out.message.isNotEmpty()) RobotHub.lastMessage = out.message }
        val open = robot.position != null; val safe = protection.state.safeReason
        val byHand = exec.broker !is PaperBroker && (!screenBroker.canClose || screenBroker.mustCloseByHand)
        openNow = open; lockNow = locked()
        troubleNow = when {
            // the tap may still have landed: a position can exist that the robot does not hold and that has no stop. This must buzz, not sit in a muted line
            !open && exec.hasUnconfirmed -> UNCONFIRMED
            !open -> null
            robot.closeFailed -> if (byHand) "Fechamento falhou: FECHE A POSIÇÃO MANUALMENTE no MetaTrader" else "Fechamento da posição falhou: confira o MetaTrader"
            robot.recovering -> RECOVERING
            safe != null -> "Posição aberta em estado seguro ($safe): confira o MetaTrader"
            out.state == RobotState.SAIA && (byHand || !exec.autoEnabled) -> "SAIA DA " + (if ((robot.position?.dir ?: 0) > 0) "COMPRA" else "VENDA") + ": feche a posição manualmente"
            else -> null
        }
        // a runner that was replaced never writes its counters over the new one's
        if (mine && protection.state != savedProtection) { savedProtection = protection.state; settings.protection = protection.state }
        if (mine && exec.readiness != savedReadiness) { savedReadiness = exec.readiness; settings.readiness = exec.readiness }
        val bar = out.time / 60_000; if (bar != bars) { bars = bar; if (bar % 10 == 0L) settings.savePerformance(perf) }
        main.post(onChange)
    }

    /** Reads MetaTrader's screen: the accessibility tree first, the OCR words when the tree does not show the trading panel. */
    private fun readScreen(now: Long): ScreenState? {
        val acc = RobotHub.accessibility; val tree = acc?.texts()
        if (acc != null && tree == null) { if (RobotHub.controller === this) RobotHub.screen = null; return null }          // another app is in front: nothing is read
        val dm = ctx.resources.displayMetrics; val zones = settings.zones(dm.widthPixels, dm.heightPixels)
        // the Binance close only vouches for the broker's price while the feed is alive: checked against a frozen candle, a move of
        // more than 2% during an outage would discard every MetaTrader frame and blind the stop exactly when it is needed
        val ref = if (candles.isEmpty() || !feedOk || now - feedAt > 10_000) Double.NaN else candles.last().close
        fun read(items: List<btc.engine.ScreenText>): ScreenState {
            val f = ScreenFrame(items, dm.widthPixels, dm.heightPixels, tree?.first, now)
            val st = ScreenReader.read(f, zones)
            return if (st.instrument == Instrument.BTCUSDT && !ref.isNaN()) ScreenReader.read(f, zones, ref) else st
        }
        var st = read(tree?.second ?: emptyList()); var dataAt = now
        val ocrAt = RobotHub.ocrAt; val ocr = RobotHub.ocr.takeIf { now - ocrAt < 4000 }
        if (!st.confident && !st.sensitive && !ocr.isNullOrEmpty()) { st = read(ocr); dataAt = ocrAt }      // OCR words can be seconds old: the broker checks this before tapping
        if (acc == null && !RobotHub.captureActive) { if (RobotHub.controller === this) RobotHub.screen = null; return null }
        if (RobotHub.controller === this) { RobotHub.screen = st; RobotHub.screenAt = now; RobotHub.screenDataAt = dataAt }
        return st
    }

    fun stop() { stopped = true; settings.savePerformance(perf); pool.shutdownNow(); if (RobotHub.controller === this) RobotHub.controller = null }

    // ---- RobotController: every command hops to the worker thread ----
    /** Called from any thread when the service is going away: no queued entry is sent after it. */
    fun halt() { halts.incrementAndGet(); screenBroker.halt = true }
    private val halts = java.util.concurrent.atomic.AtomicInteger()
    // INICIAR lifts the halt only if no PAUSAR / emergency was tapped after it
    override fun start() { val n = halts.get(); cmd { if (halts.get() == n) screenBroker.halt = false; robot.paused = false; step() } }
    override fun pause() { halt(); cmd { robot.paused = true; exec.disableAuto(); exec.reject(); step() } }
    override fun setAuto(on: Boolean, done: (String?) -> Unit) { cmd {
        // the strip stays on the panel while a position is open even with assisted execution off: its AUTO button must not arm anything then
        val why = if (on && !active) "Execução assistida está desligada nas Configurações" else if (on) exec.enableAuto(System.currentTimeMillis()) else { exec.disableAuto(); null }
        step(); main.post { done(why) } } }
    override fun approve(done: (ExecOutcome) -> Unit) { cmd { val o = robot.approve(System.currentTimeMillis(), System.currentTimeMillis() - feedAt); step(); main.post { done(o) } } }
    override fun reject() { cmd { exec.reject(); step() } }
    override fun closePosition(done: (String) -> Unit) { cmd {
        val now = System.currentTimeMillis()
        screenBroker.userAsked()                              // the user's own FECHAR gives the automatic close a fresh set of attempts
        val msg = if (exec.broker is PaperBroker || screenBroker.canClose) robot.closeByUser(now).let { if ("falhou" in it) "$it. Se você já fechou no MetaTrader, deixe a aba Negociação aberta por alguns segundos: o robô registra o fechamento quando a posição não aparece mais lá." else it } else { screenBroker.forget(); robot.markClosed(lastQuote, now) + ". Confira no MetaTrader que ela foi mesmo fechada." }
        step(); main.post { done(msg) } } }
    override fun emergency(done: (List<String>) -> Unit) { halt(); cmd {
        val log = exec.emergency(System.currentTimeMillis(), instrument, settings.closeOnEmergency); robot.paused = true
        step(); main.post { done(log) } } }
    override fun clearEmergency() { cmd { protection.clearEmergency(System.currentTimeMillis()); step() } }
    override fun reconcile() { cmd { exec.reconcile(System.currentTimeMillis()); step() } }
    override fun conferi(done: (String) -> Unit) { cmd {
        val now = System.currentTimeMillis()
        exec.disableAuto(); exec.reconcile(now); protection.resetLossStreak(now)      // never re-arms anything: AUTO stays off until the user taps it
        // the user looked at the platform: a saved order or position that this robot does not hold is over. One it holds stays on disk until it is settled.
        if (robot.position == null) { settings.saved = null; screenBroker.forget() }
        val still = if (robot.recovering) " A posição restaurada continua sem confirmação: abra a aba Negociação do MetaTrader para o robô ler." else ""
        step(); main.post { done("Conferido: estado seguro e pausa por perdas liberados. O AUTO continua desligado.$still") } } }
    override fun configLock(): String? = lockNow
    /**
     * Settings changed: rebuild with the new instrument, mode, venue and limits. The robot comes back paused.
     * Refused while a position is open or an order is unconfirmed: the running robot is kept as it is.
     * A rebuilt robot takes back whatever is saved on disk ([restoreSaved]).
     */
    override fun reload() { cmd { settings.savePerformance(perf); build(paused = true)?.let { RobotHub.lastMessage = it }; step() } }

    private companion object {
        const val LOCKED = "há posição aberta ou ordem sem confirmação: feche a posição (botão FECHAR no painel) ou confira o MetaTrader e toque em CONFERI antes de mudar a configuração"
        const val UNCONFIRMED = "Ordem enviada SEM CONFIRMAÇÃO: pode haver posição aberta sem stop. Confira o MetaTrader"
        const val RECOVERING = "Posição restaurada após reinício, NÃO confirmada: abra a aba Negociação do MetaTrader"
        const val SAVED_ELSEWHERE = "há posição salva de "
    }
}
