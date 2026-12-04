package btc.engine

/**
 * Live analysis desk of ONE instrument: its own scalping state, specialists panel and opinion timeline.
 * Closed M1 candles commit the state; the open candle is only previewed (early signal, live risk), so a
 * confirmed signal never repaints. Late or insufficient data blocks the signal instead of guessing.
 */
class ScalpDesk(val inst: Instrument, var config: EngineConfig = EngineConfig(), var scalp: ScalpConfig = ScalpConfig(), private val indicators: List<Indicator> = Indicators.all()) {
    var state = ScalpStateData(); private set
    val timeline = OpinionTimeline()
    private var warmed = false; private var lastCommitted = Long.MIN_VALUE
    private var earlyDir = 0; private var earlyBar = Long.MIN_VALUE; private var earlySince = 0L
    /** Follower of the open operation for the fast exit; null while there is none (or the option is off). */
    private var fast: FastExit? = null
    private val excluded = indicators.filter { it.source !in inst.sources }.map { it.name }.toSet()

    class Update(val signal: ScalpSignal, val panel: SpecialistPanel?, val trades: List<ScalpTrade>, val opened: Boolean, val change: OpinionChange?, val features: Features?)

    /** Forgets everything (instrument data restarted or settings changed). */
    fun reset() { state = ScalpStateData(); warmed = false; lastCommitted = Long.MIN_VALUE; fast = null }

    fun features(candles: List<Candle>) = Features(Series(candles), indicators, keepValues = true, useLiveOnly = config.useLiveOnly, excluded = excluded + config.disabled)

    /**
     * @param candles consecutive M1 candles ending with the latest; [lastClosed] says whether that one is final.
     * @param problems what is wrong with the data right now (shown to the user); [stale] blocks the signal.
     * @param priceMs when the latest price was received (0 = now): the fast exit never judges a price older than its limit.
     */
    fun update(candles: List<Candle>, lastClosed: Boolean, spread: Double = Double.NaN, stale: Boolean = false, problems: List<String> = emptyList(),
               pre: Features? = null, blocks: List<String> = emptyList(), nowMs: Long = 0, priceMs: Long = 0): Update {
        val last = candles.size - 1
        if (candles.size < MIN_CANDLES) return Update(blocked(candles, "coletando dados: ${candles.size} de $MIN_CANDLES candles M1", problems), null, emptyList(), false, null, null)
        if (stale) return Update(blocked(candles, "dados atrasados: sinais bloqueados" + (if (state.pos != null) "; havia uma operação aberta, agora sem acompanhamento" else ""), problems), null, emptyList(), false, null, null)
        val f = pre ?: features(candles)
        val times = LongArray(candles.size) { candles[it].openTime }
        val lastClosedIdx = if (lastClosed) last else last - 1
        val trades = ArrayList<ScalpTrade>(); var opened = false; var shown: ScalpEngine.Step? = null
        if (!warmed) {
            for (i in LiveEngine.WARMUP until lastClosedIdx) state = ScalpEngine.step(state, f, i, times, config, scalp, inst, detail = false).state
            lastCommitted = times[maxOf(0, lastClosedIdx - 1)] / 60_000; warmed = true
        }
        for (i in LiveEngine.WARMUP..lastClosedIdx) {
            val bar = times[i] / 60_000; if (bar <= lastCommitted) continue
            val s = ScalpEngine.step(state, f, i, times, config, scalp, inst, detail = i == last); state = s.state; lastCommitted = bar
            s.closed?.let { trades += it }; if (s.opened) opened = true; if (i == last) shown = s
        }
        var s = shown ?: ScalpEngine.step(state, f, last, times, config, scalp, inst, detail = true, commit = false)
        // 5.1 intrabar: act inside the open candle once the setup has held long enough (entries) or at once (exits)
        if (shown == null && scalp.intrabar && nowMs > 0) {
            val g = s.signal!!; val bar = times[last] / 60_000
            if (g.early == 0 || g.early != earlyDir || bar != earlyBar) { earlyDir = g.early; earlyBar = bar; earlySince = nowMs }
            val enter = g.early != 0 && nowMs - earlySince >= scalp.confirmSeconds * 1000L
            val leave = state.pos != null && g.exit
            if (enter || leave) {
                // an intrabar exit only closes: the reverse entry still has to hold for the confirmation time
                val c = ScalpEngine.step(state, f, last, times, config, scalp, inst, detail = true, commit = true, closeOnly = leave && !enter)
                state = c.state; c.closed?.let { trades += it }; if (c.opened) opened = true; s = c; earlyDir = 0
            }
        }
        // fast protective exit: the open operation is judged on every price update, whatever the entry logic says
        var warn = ""; val fc = scalp.fastExit?.takeIf { it.active }; val p = state.pos
        if (fc == null || p == null) fast = null else {
            val bar = times[last] / 60_000; val c = candles[last]; val t = if (nowMs > 0) nowMs else c.openTime + (if (lastClosed) 60_000 else 0)
            val fx = fast?.takeIf { it.entryTime == p.entryTime && it.dir == p.dir && it.cfg == fc } ?: FastExit(fc, p.dir, p.entry, p.atr0, p.entryBar, p.entryTime, p.best).also { fast = it }
            fx.sync(p.best)
            // the entry candle also holds prices from before the entry: only what is seen from now on counts there
            val own = bar > p.entryBar
            val ev = fx.tick(t, bar, c.close, if (own) c.high else c.close, if (own) c.low else c.close, if (priceMs > 0) priceMs else t)
            if (ev != null && ev.hard) PanelExit.close(state, bar, t, c.close, ev.text, inst, scalp, fc)?.let { (ns, tr) ->
                state = ns; trades += tr; fast = null
                s = ScalpEngine.step(state, f, last, times, config, scalp, inst, detail = true, commit = false) }
            else if (ev != null) warn = ev.text
        }
        var sig = s.signal!!
        if (warn.isNotEmpty()) sig = sig.copy(fastWarn = warn)
        if (problems.isNotEmpty()) sig = sig.copy(dataProblems = problems)
        val v = ConsensusEngine.view(f, last, config, sig.regime)
        val ctx = AgentContext(f, last, times[last], v, sig.regime, SidewaysDetector.score(f, last, config), inst, config, null, times[last] / 60_000, spread, false, blocks, s.trigger)
        val panel = Specialists.panel(ctx, sig.duration, sig.pos)
        return Update(sig, panel, trades, opened, timeline.add(panel), f)
    }

    private fun blocked(candles: List<Candle>, why: String, problems: List<String>) = ScalpSignal(
        inst.symbol, ScalpState.AGUARDAR, 0, false, "", false, false, candles.lastOrNull()?.close ?: Double.NaN, candles.lastOrNull()?.openTime ?: 0, 0, 0, null, 0,
        Quality.INVALID, Level.BAIXO, null, 0, emptyList(), emptyList(), emptyList(), why, "", 0, problems, 0, null, 0, emptyList(), Regime.entries.first(), Double.NaN, null, 0, why)

    companion object { const val MIN_CANDLES = LiveEngine.WARMUP + 30 }
}
