package btc.overlay

import android.content.Context
import android.os.Handler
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
import btc.engine.ScreenFrame
import btc.engine.ScreenReader
import btc.engine.ScreenState
import btc.engine.Venue
import java.util.concurrent.Executors

/**
 * Runs the robot of the selected instrument inside the overlay service. Every method that touches
 * the robot runs on the service's worker thread; the screens talk to it through [RobotController].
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
    lateinit var instrument: Instrument; private set
    private var candles: List<Candle> = emptyList(); private var closed = false; private var feedAt = 0L; private var feedOk = false
    private var lastQuote: Quote? = null
    private var savedProtection: ProtectionState? = null; private var savedReadiness: Readiness? = null; private var bars = 0L

    /** false = assisted execution is switched off: the runner only reads the platform's screen (quotes for gold, open position). */
    @Volatile var active = false

    init { build(paused = true); RobotHub.controller = this }

    private fun build(paused: Boolean) {
        instrument = settings.instrument
        protection = CapitalProtection(settings.limits, settings.protection)
        exec = ExecutionEngine(if (settings.venue == Venue.PAPER) paper else screenBroker, protection, settings.mode, settings.readiness)
        perf = settings.loadPerformance(); RobotHub.perf = perf
        robot = Robot(instrument, engineSettings.engineConfig(), Council(btc.engine.CouncilConfig(requireEngineSignal = true), pool = pool, performance = { a, i -> perf.forWeights(a, i) }), exec, perf)
        robot.paused = paused; goldCandles.reset(); screenBroker.forget()
    }

    /** Binance candles (worker thread). Used only when the robot's instrument is BTCUSDT. */
    fun onBtcCandles(cs: List<Candle>, lastClosed: Boolean, stale: Boolean) {
        candles = cs; closed = lastClosed; feedAt = System.currentTimeMillis(); feedOk = !stale
        if (active && instrument == Instrument.BTCUSDT) step()
    }

    /** Once a second (worker thread): refresh the screen reading and, for gold, advance the robot on broker quotes. */
    fun tick() {
        val now = System.currentTimeMillis()
        val s = readScreen(now)
        if (!active) return
        if (instrument == Instrument.XAUUSD) {
            val q = s?.takeIf { it.confident && it.instrument == Instrument.XAUUSD }?.quote?.copy(time = now)
            if (q != null) { goldCandles.onQuote(q); lastQuote = q }
            val out = robot.update(goldCandles.candles(), false, q, now, if (q == null) Long.MAX_VALUE / 4 else now - RobotHub.screenAt, connected = q != null)
            publish(out)
        } else if (candles.isNotEmpty() && now - feedAt > 1500) step()          // keeps stops and the safe state alive when the feed is silent
    }

    private fun step() {
        val now = System.currentTimeMillis(); val cs = candles; if (cs.isEmpty()) return
        val s = RobotHub.screen?.takeIf { now - RobotHub.screenAt < 3000 && it.confident && it.instrument == Instrument.BTCUSDT }
        // real broker bid/ask when MetaTrader is being read; otherwise the Binance price with the typical broker spread
        val q = s?.quote?.copy(time = now) ?: cs.last().close.let { Quote(instrument.symbol, it - instrument.defaultCost / 2, it + instrument.defaultCost / 2, now) }
        lastQuote = q; paper.onQuote(q)
        val age = now - feedAt
        publish(robot.update(cs, closed, q, now, if (feedOk) age else maxOf(age, 60_000), connected = feedOk || age < 5000))
    }

    private fun publish(out: btc.engine.RobotOutput) {
        RobotHub.output = out; if (out.message.isNotEmpty()) RobotHub.lastMessage = out.message
        if (protection.state != savedProtection) { savedProtection = protection.state; settings.protection = protection.state }
        if (exec.readiness != savedReadiness) { savedReadiness = exec.readiness; settings.readiness = exec.readiness }
        val bar = out.time / 60_000; if (bar != bars) { bars = bar; if (bar % 10 == 0L) settings.savePerformance(perf) }
        main.post(onChange)
    }

    /** Reads MetaTrader's screen: the accessibility tree first, the OCR words when the tree does not show the trading panel. */
    private fun readScreen(now: Long): ScreenState? {
        val acc = RobotHub.accessibility; val tree = acc?.texts()
        if (acc != null && tree == null) { RobotHub.screen = null; return null }          // another app is in front: nothing is read
        val dm = ctx.resources.displayMetrics; val zones = settings.zones(dm.widthPixels, dm.heightPixels)
        val ref = if (candles.isEmpty()) Double.NaN else candles.last().close
        fun read(items: List<btc.engine.ScreenText>): ScreenState {
            val f = ScreenFrame(items, dm.widthPixels, dm.heightPixels, tree?.first, now)
            val st = ScreenReader.read(f, zones)
            return if (st.instrument == Instrument.BTCUSDT && !ref.isNaN()) ScreenReader.read(f, zones, ref) else st
        }
        var st = read(tree?.second ?: emptyList())
        val ocr = RobotHub.ocr.takeIf { now - RobotHub.ocrAt < 4000 }
        if (!st.confident && !st.sensitive && !ocr.isNullOrEmpty()) st = read(ocr)
        if (acc == null && !RobotHub.captureActive) { RobotHub.screen = null; return null }
        RobotHub.screen = st; RobotHub.screenAt = now
        return st
    }

    fun stop() { settings.savePerformance(perf); pool.shutdownNow(); RobotHub.controller = null }

    // ---- RobotController: every command hops to the worker thread ----
    override fun start() { worker.post { robot.paused = false; step() } }
    override fun pause() { worker.post { robot.paused = true; exec.disableAuto(); exec.reject(); step() } }
    override fun setAuto(on: Boolean, done: (String?) -> Unit) { worker.post {
        val why = if (on) exec.enableAuto(System.currentTimeMillis()) else { exec.disableAuto(); null }
        step(); main.post { done(why) } } }
    override fun approve(done: (ExecOutcome) -> Unit) { worker.post { val o = robot.approve(System.currentTimeMillis(), System.currentTimeMillis() - feedAt); step(); main.post { done(o) } } }
    override fun reject() { worker.post { exec.reject(); step() } }
    override fun closePosition(done: (String) -> Unit) { worker.post {
        val now = System.currentTimeMillis()
        val msg = if (exec.broker is PaperBroker || screenBroker.canClose) robot.closeByUser(now).let { if ("falhou" in it) "$it. Se você já fechou no MetaTrader, toque em FECHAR de novo depois que a posição sumir da tela." else it } else { screenBroker.forget(); robot.markClosed(lastQuote, now) + ". Confira no MetaTrader que ela foi mesmo fechada." }
        step(); main.post { done(msg) } } }
    override fun emergency(done: (List<String>) -> Unit) { worker.post {
        val log = exec.emergency(System.currentTimeMillis(), instrument, settings.closeOnEmergency); robot.paused = true
        step(); main.post { done(log) } } }
    override fun clearEmergency() { worker.post { protection.clearEmergency(System.currentTimeMillis()); step() } }
    override fun reconcile() { worker.post { exec.reconcile(System.currentTimeMillis()); step() } }
    /** Settings changed: rebuild with the new instrument, mode, venue and limits. The robot comes back paused. */
    override fun reload() { worker.post { settings.savePerformance(perf); build(paused = true); if (instrument == Instrument.BTCUSDT) step() else tick() } }
}
