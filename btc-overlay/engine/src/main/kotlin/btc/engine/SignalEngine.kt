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
    /** Entered after the move had already run (late entry). */
    val late: Boolean = false,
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

/** M1 temporal state of a new entry signal. Only CONFIRMADO changes the position. */
enum class Phase(val label: String) {
    NENHUM(""), EM_FORMACAO("SINAL EM FORMAÇÃO"), CONFIRMADO("CONFIRMADO NO FECHAMENTO"), INVALIDADO("INVALIDADO"),
}

/** How the consensus evolved inside the forming candle. Net = weighted buy share - weighted sell share. */
data class IntraBar(
    val startNet: Double, val minNet: Double, val maxNet: Double, val nowNet: Double, val samples: Int,
    /** Projected volume / trade count of the forming minute versus the average of the previous 5 (NaN if unknown). */
    val volumePace: Double, val tradePace: Double,
)

/** One line of the detailed 86-indicator panel. */
data class IndicatorRow(
    val name: String, val group: Group, val source: Source, val isNew: Boolean, val liveOnly: Boolean,
    val value: Double, val vote: Int, val weight: Double,
    /** Real data present for this bar. */
    val available: Boolean,
    /** Counted in the consensus (false when unavailable or excluded by configuration). */
    val counted: Boolean,
    /** Open time (ms) of the last bar for which the indicator had data, 0 if never. */
    val lastUpdate: Long,
)

/** Everything the UI and the statistics need about one bar. */
data class Output(
    val display: Display,
    val positionDir: Int,
    val price: Double,
    /** Raw tally over the available indicators. */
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
    // ---- 3.0 ----
    val consensus: ConsensusView,
    val checks: List<Check>,
    /** Exit level 1: risk between attention and exit thresholds while in a position. */
    val attention: Boolean,
    /** Direction this bar would open/flip to if it closed now (0 = none). */
    val signalDir: Int,
    /** A position was opened or flipped on this bar. */
    val entered: Boolean,
    /** Minimum agreement among the indicators that took a side (from the configuration). */
    val agreeMin: Double,
    val phase: Phase = Phase.NENHUM,
    val phaseDir: Int = 0,
    val intraBar: IntraBar? = null,
    val rows: List<IndicatorRow>? = null,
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
        /** Bars since [x]; "never" (the MIN_VALUE sentinel) is infinitely long ago, not an overflowed negative. */
        fun since(x: Long) = if (x == Long.MIN_VALUE) Long.MAX_VALUE else bar - x
        val sideways = SidewaysDetector.score(f, i, c)
        val regime = RegimeEngine.classify(f, i, c, sideways)
        val v = ConsensusEngine.view(f, i, c, regime)
        val tally = Tally(v.buy, v.sell, v.available)
        val wb = v.weightedBuy; val ws = v.weightedSell
        val th = minOf(0.99, c.threshold + if (sideways >= c.sidewaysScoreOn) c.sidewaysThresholdBoost else 0.0)
        val candidate = when {
            v.quality < c.minQuality -> 0
            wb >= th && v.agreeBuy >= c.agreeMin -> 1
            ws >= th && v.agreeSell >= c.agreeMin -> -1
            else -> 0
        }
        val minGrade = if (regime == Regime.INSTAVEL && c.minGrade.ordinal > Grade.A.ordinal) Grade.A else c.minGrade
        val evalDir = if (candidate != 0) candidate else if (wb >= ws) 1 else -1
        val entry = EntryConfirmation.evaluate(f, i, evalDir, v, sideways, regime, c)
        val gradeOk = candidate != 0 && entry.grade.ordinal <= minGrade.ordinal

        var pos = st.pos; var armed = st.exitArmed; var cooldown = st.cooldownUntil; var lastExit = st.lastExitBar
        var closed: Trade? = null; var exitFired = false; var entered = false

        fun close(reason: String) {
            val p = pos!!
            closed = Trade(p.dir, p.entryTime, times[i], p.entryPrice, px, p.pnl(px, c.costUsd), (bar - p.entryIndex).toInt(),
                p.grade, p.regime, reason, p.mfe(), p.mae(), p.late)
            pos = null
        }
        fun open(dir: Int) {
            pos = PositionInfo(dir, px, times[i], bar, entry.grade, regime, px, px, entry.late); armed = true; entered = true
        }

        val signalDir = when {
            !gradeOk -> 0
            st.pos != null -> if (candidate == -st.pos.dir) candidate else 0
            bar >= cooldown -> candidate
            else -> 0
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
            val e = ExitIntelligence.risk(f, i, pos!!, v, th, regime, rev, bar, c); risk = e.first; riskWhy = e.second
            if (risk >= c.exitRiskOn && armed) {
                exitFired = true; armed = false
                if (c.exitEnabled) { close("saída"); cooldown = bar + c.exitCooldownBars; lastExit = bar }
            } else if (risk < c.exitRiskRearm) armed = true
        }
        // alerts hold for a few bars instead of flickering bar to bar (hysteresis)
        var lastRev = st.lastReversalAlertBar
        val revNow = pos != null && rev >= c.reversalScoreOn
        val reversalFired = revNow && since(lastRev) > REVERSAL_HOLD
        if (revNow) lastRev = bar
        val reversalActive = pos != null && since(lastRev) <= REVERSAL_HOLD

        val p = pos
        val display = when {
            p == null && since(lastExit) <= 2 -> Display.SAIA
            p != null && !c.exitEnabled && !armed -> Display.SAIA      // advisory exit active until risk < rearm
            p != null && reversalActive -> Display.REVERSAO
            p != null -> if (p.dir > 0) Display.COMPRA else Display.VENDA
            else -> Display.AGUARDANDO
        }
        val shownGrade = p?.grade ?: entry.grade
        val attention = p != null && display != Display.SAIA && risk >= c.attentionRiskOn && risk < c.exitRiskOn
        val out = Output(
            display, p?.dir ?: 0, px, tally, wb, ws, th, regime, sideways, shownGrade, entry.score, entry.reasons,
            risk, riskWhy, rev, revWhy, p, atr, p?.stop(atr, c), p?.trail(atr, c),
            c.gradeWinRate[shownGrade], exitFired, reversalFired,
            v, entry.checks, attention, signalDir, entered, c.agreeMin,
        )
        return Step(EngineStateData(p, armed, cooldown, lastExit, lastRev), out, closed)
    }
}

/**
 * Live wrapper: keeps the committed state, warms up on history, commits on closed bars
 * (or every tick in tick mode) and previews the forming bar without committing.
 * Decisions are taken at the M1 close; the forming candle only produces previews
 * ([Phase.EM_FORMACAO]) and real-time risk, so a confirmed signal never repaints.
 */
class LiveEngine(var config: EngineConfig, val indicators: List<Indicator> = Indicators.all()) {
    var state = EngineStateData(); private set
    private var warmed = false
    private var lastCommittedBar = Long.MIN_VALUE
    // temporal intelligence
    private var formingBar = Long.MIN_VALUE; private var formingSeen = 0
    private var resolved = Phase.NENHUM; private var resolvedDir = 0; private var resolvedBar = Long.MIN_VALUE
    private var ibBar = Long.MIN_VALUE; private var ibStart = 0.0; private var ibMin = 0.0; private var ibMax = 0.0; private var ibN = 0

    fun update(candles: List<Candle>, lastClosed: Boolean, commitTicks: Boolean): Pair<Output, List<Trade>> =
        updateDetailed(candles, lastClosed, commitTicks).let { it.display to it.trades }

    /** Result of one live update. [committed] holds outputs of bars that changed the state (for statistics). */
    data class Update(val display: Output, val trades: List<Trade>, val committed: List<Output>)

    /**
     * @param candles window ending with the latest candle; [lastClosed] says whether that last candle is final.
     * @param nowMs wall-clock time, used only to project the forming candle's volume pace (0 = unknown).
     */
    fun updateDetailed(candles: List<Candle>, lastClosed: Boolean, commitTicks: Boolean, nowMs: Long = 0, pre: Features? = null): Update {
        val f = pre ?: Features(Series(candles), indicators, keepValues = true, useLiveOnly = config.useLiveOnly, excluded = config.disabled)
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
            // the close resolves whatever was forming during this bar
            val wasForming = if (formingBar == bar) formingSeen else 0
            resolved = if (s.out.entered) Phase.CONFIRMADO else if (wasForming != 0) Phase.INVALIDADO else Phase.NENHUM
            resolvedDir = if (s.out.entered) s.out.positionDir else wasForming; resolvedBar = bar
            if (i == candles.size - 1) committedOut = s.out
        }
        val last = candles.size - 1; val bar = times[last] / 60_000
        var out = committedOut ?: run {
            // forming bar (or an already-committed closed bar): preview from committed state
            val s = Decider.step(state, f, last, times, config)
            if (commitTicks && !lastClosed) { state = s.state; s.closed?.let { trades += it }; committed += s.out }
            s.out
        }
        // ---- temporal M1 intelligence ----
        var phase = Phase.NENHUM; var phaseDir = 0
        if (!lastClosed) {
            if (formingBar != bar) { formingBar = bar; formingSeen = 0 }
            if (out.signalDir != 0) { formingSeen = out.signalDir; phase = Phase.EM_FORMACAO; phaseDir = out.signalDir }
            else if (formingSeen != 0) { phase = Phase.INVALIDADO; phaseDir = formingSeen }
        }
        if (phase == Phase.NENHUM && resolved != Phase.NENHUM && bar - resolvedBar <= 1) { phase = resolved; phaseDir = resolvedDir }
        val net = out.weightedBuy - out.weightedSell
        if (ibBar != bar) { ibBar = bar; ibStart = net; ibMin = net; ibMax = net; ibN = 0 }
        ibMin = minOf(ibMin, net); ibMax = maxOf(ibMax, net); ibN++
        val frac = if (lastClosed || nowMs <= 0) Double.NaN else ((nowMs - times[last]) / 60_000.0).coerceIn(0.05, 1.0)
        fun pace(x: DoubleArray): Double {
            if (frac.isNaN() || last < 5) return Double.NaN
            var s = 0.0; for (k in last - 5 until last) s += x[k]
            return if (s.isNaN() || s == 0.0) Double.NaN else x[last] / frac / (s / 5)
        }
        out = out.copy(phase = phase, phaseDir = phaseDir,
            intraBar = IntraBar(ibStart, ibMin, ibMax, net, ibN, pace(f.s.v), pace(f.s.trades)), rows = rows(f, last, times, out.consensus))
        return Update(out, trades, committed)
    }

    private fun rows(f: Features, i: Int, times: LongArray, v: ConsensusView): List<IndicatorRow> = indicators.mapIndexed { k, ind ->
        var lu = 0L; var j = i
        while (j >= 0) { if (f.hasData[k][j]) { lu = times[j]; break }; j-- }
        IndicatorRow(ind.name, ind.group, ind.source, ind.isNew, ind.liveOnly, f.values!![k][i], f.votes[k][i].toInt(), v.weights[k],
            f.hasData[k][i], f.avail[k][i], lu)
    }

    companion object { const val WARMUP = 60 }
}
