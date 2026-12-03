package btc.engine

/** What the panel shows. Priority: SAIA > REVERSAO > position > AGUARDANDO. */
enum class Display(val label: String) {
    COMPRA("COMPRA"), VENDA("VENDA"), SAIA("SAIA DA OPERAÇÃO"), REVERSAO("POSSÍVEL REVERSÃO"), AGUARDANDO("AGUARDANDO"),
}

/** A closed virtual trade (simulated from prices, never a real fill). */
data class Trade(
    val dir: Int, val entryTime: Long, val exitTime: Long, val entryPrice: Double, val exitPrice: Double,
    val pnlNet: Double, val bars: Int, val grade: Grade, val regime: Regime, val reason: String,
    val mfe: Double, val mae: Double,
) {
    val win get() = pnlNet > 0
    /** Whipsaw: lost money and was closed within 3 bars. */
    val falseSignal get() = pnlNet <= 0 && bars <= 3
}

/** Decision state carried bar to bar. Immutable so a forming bar can be previewed without committing. */
data class EngineStateData(
    val pos: PositionInfo? = null,
    val exitArmed: Boolean = true,
    val cooldownUntil: Long = Long.MIN_VALUE,
    val lastExitBar: Long = Long.MIN_VALUE,
    val lastReversalAlertBar: Long = Long.MIN_VALUE,
)

/** Everything the UI and the statistics need about one bar. */
data class Output(
    val display: Display,
    val positionDir: Int,
    val price: Double,
    val tally: Tally,
    val weightedBuy: Double,
    val weightedSell: Double,
    val effectiveThreshold: Double,
    val regime: Regime,
    val sideways: Int,
    val grade: Grade,
    val entryScore: Int,
    val entryNotes: List<String>,
    val risk: Int,
    val riskReasons: List<String>,
    val reversal: Int,
    val reversalReasons: List<String>,
    val position: PositionInfo?,
    val atr: Double,
    val stop: Double?,
    val trail: Double?,
    /** Historical (validation) win rate for the grade, or null when not calibrated. */
    val calibratedHitRate: Double?,
    val exitFired: Boolean,
    val reversalFired: Boolean,
)

/** The single decision pipeline, shared by the app and the backtest. */
object Decider {
    /** Bars a POSSÍVEL REVERSÃO alert stays visible after the last confirming bar. */
    const val REVERSAL_HOLD = 2
    data class Step(val state: EngineStateData, val out: Output, val closed: Trade?)

    /** Global bar number (minutes since epoch) so state survives a sliding live window. */
    fun barId(f: Features, i: Int, times: LongArray) = times[i] / 60_000

    fun step(st: EngineStateData, f: Features, i: Int, times: LongArray, c: EngineConfig): Step {
        val bar = barId(f, i, times); val px = f.close[i]; val atr = f.atr[i]
        val tally = f.tally(i)
        val sideways = SidewaysDetector.score(f, i, c)
        val regime = RegimeEngine.classify(f, i, c, sideways)
        val (wb, ws) = WeightedConsensus.shares(f, i, c, regime)
        val th = minOf(0.99, c.threshold + if (sideways >= c.sidewaysScoreOn) c.sidewaysThresholdBoost else 0.0)
        val candidate = when {
            tally.buyPct >= th && wb >= th -> 1
            tally.sellPct >= th && ws >= th -> -1
            else -> 0
        }
        val minGrade = if (regime == Regime.INSTAVEL && c.minGrade.ordinal > Grade.A.ordinal) Grade.A else c.minGrade
        val evalDir = if (candidate != 0) candidate else if (wb >= ws) 1 else -1
        val entry = EntryConfirmation.evaluate(f, i, evalDir, if (evalDir > 0) wb else ws, sideways, c)
        val gradeOk = candidate != 0 && entry.grade.ordinal <= minGrade.ordinal

        var pos = st.pos; var armed = st.exitArmed; var cooldown = st.cooldownUntil; var lastExit = st.lastExitBar
        var closed: Trade? = null; var exitFired = false

        fun close(reason: String) {
            val p = pos!!
            closed = Trade(p.dir, p.entryTime, times[i], p.entryPrice, px, p.pnl(px, c.costUsd), (bar - p.entryIndex).toInt(),
                p.grade, p.regime, reason, p.mfe(), p.mae())
            pos = null
        }
        fun open(dir: Int) {
            pos = PositionInfo(dir, px, times[i], bar, entry.grade, regime, px, px); armed = true
        }

        var risk = 0; var riskWhy: List<String> = emptyList()
        if (pos != null) {
            if (candidate == -pos!!.dir && gradeOk) { close("inversão"); open(candidate) }
            else {
                val p = pos!!
                pos = p.copy(best = if (p.dir > 0) maxOf(p.best, f.s.h[i]) else minOf(p.best, f.s.l[i]),
                    worst = if (p.dir > 0) minOf(p.worst, f.s.l[i]) else maxOf(p.worst, f.s.h[i]))
            }
        } else if (gradeOk && bar >= cooldown) open(candidate)

        var rev = 0; var revWhy: List<String> = emptyList()
        if (pos != null && bar > pos!!.entryIndex) {
            val r = ReversalIntelligence.score(f, i, pos!!.dir); rev = r.first; revWhy = r.second
            val e = ExitIntelligence.risk(f, i, pos!!, tally, th, regime, rev, c); risk = e.first; riskWhy = e.second
            if (risk >= c.exitRiskOn && armed) {
                exitFired = true; armed = false
                if (c.exitEnabled) { close("saída"); cooldown = bar + c.exitCooldownBars; lastExit = bar }
            } else if (risk < c.exitRiskRearm) armed = true
        }
        // alerts hold for a few bars instead of flickering bar to bar (hysteresis)
        var lastRev = st.lastReversalAlertBar
        val revNow = pos != null && rev >= c.reversalScoreOn
        val reversalFired = revNow && bar - lastRev > REVERSAL_HOLD
        if (revNow) lastRev = bar
        val reversalActive = pos != null && bar - lastRev <= REVERSAL_HOLD

        val p = pos
        val display = when {
            p == null && bar - lastExit <= 2 -> Display.SAIA
            p != null && !c.exitEnabled && !armed -> Display.SAIA      // advisory exit active until risk < rearm
            p != null && reversalActive -> Display.REVERSAO
            p != null -> if (p.dir > 0) Display.COMPRA else Display.VENDA
            else -> Display.AGUARDANDO
        }
        val shownGrade = p?.grade ?: entry.grade
        val out = Output(
            display, p?.dir ?: 0, px, tally, wb, ws, th, regime, sideways, shownGrade, entry.score, entry.reasons,
            risk, riskWhy, rev, revWhy, p, atr, p?.stop(atr, c), p?.trail(atr, c),
            c.gradeWinRate[shownGrade], exitFired, reversalFired,
        )
        return Step(EngineStateData(p, armed, cooldown, lastExit, lastRev), out, closed)
    }
}

/**
 * Live wrapper: keeps the committed state, warms up on history, commits on closed bars
 * (or every tick in tick mode) and previews the forming bar without committing.
 */
class LiveEngine(var config: EngineConfig, val indicators: List<Indicator> = Indicators.all()) {
    var state = EngineStateData(); private set
    private var warmed = false
    private var lastCommittedBar = Long.MIN_VALUE

    /**
     * @param candles window ending with the latest candle; [lastClosed] says whether that last candle is final.
     * @return the output to display and any trades closed by committed bars.
     */
    fun update(candles: List<Candle>, lastClosed: Boolean, commitTicks: Boolean): Pair<Output, List<Trade>> =
        updateDetailed(candles, lastClosed, commitTicks).let { it.display to it.trades }

    /** Result of one live update. [committed] holds outputs of bars that changed the state (for statistics). */
    data class Update(val display: Output, val trades: List<Trade>, val committed: List<Output>)

    fun updateDetailed(candles: List<Candle>, lastClosed: Boolean, commitTicks: Boolean): Update {
        val f = Features(Series(candles), indicators)
        val times = LongArray(candles.size) { candles[it].openTime }
        val trades = ArrayList<Trade>(); val committed = ArrayList<Output>()
        val lastClosedIdx = if (lastClosed) candles.size - 1 else candles.size - 2
        if (!warmed) {
            for (i in WARMUP until lastClosedIdx) state = Decider.step(state, f, i, times, config).state
            lastCommittedBar = times[maxOf(0, lastClosedIdx - 1)] / 60_000; warmed = true
        }
        // commit any closed bars not yet committed (normally exactly one)
        var committedOut: Output? = null
        for (i in WARMUP..lastClosedIdx) {
            val bar = times[i] / 60_000
            if (bar <= lastCommittedBar) continue
            val s = Decider.step(state, f, i, times, config); state = s.state; s.closed?.let { trades += it }
            lastCommittedBar = bar; committed += s.out
            if (i == candles.size - 1) committedOut = s.out
        }
        val last = candles.size - 1
        val out = committedOut ?: run {
            // forming bar (or an already-committed closed bar): preview from committed state
            val s = Decider.step(state, f, last, times, config)
            if (commitTicks && !lastClosed) { state = s.state; s.closed?.let { trades += it }; committed += s.out }
            s.out
        }
        return Update(out, trades, committed)
    }

    companion object { const val WARMUP = 60 }
}
