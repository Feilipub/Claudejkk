package btc.engine

import kotlin.math.max
import kotlin.math.min

enum class RobotState(val label: String) {
    ANALISANDO("ANALISANDO"), AGUARDANDO("AGUARDANDO OPORTUNIDADE"), PREPARANDO("PREPARANDO ENTRADA"), EXECUTANDO("EXECUTANDO"),
    POSICAO_ABERTA("POSIÇÃO ABERTA"), MONITORANDO("MONITORANDO"), SAIA("SAIA DA OPERAÇÃO"), PAUSADO("PAUSADO")
}

/** Entry plan derived from the council's decision: technical stop and target, size from the risk limit. */
data class Plan(val dir: Int, val entry: Double, val stop: Double, val target: Double, val lots: Double, val risk: Double, val reward: Double, val cost: Double)

class RobotOutput(
    val instrument: Instrument, val state: RobotState, val decision: Decision?, val plan: Plan?,
    val position: PositionInfo?, val positionLots: Double, val positionPnl: Double, val stop: Double, val target: Double,
    val exec: ExecOutcome?, val blocks: List<String>, val price: Double, val spread: Double,
    val dataAgeMs: Long, val connected: Boolean, val message: String, val time: Long, val decisionMicros: Long,
    val mode: Mode, val venue: Venue, val autoEnabled: Boolean,
)

/**
 * The robot for one instrument, M1 only. Decisions are taken once per closed candle (no repaint);
 * between candles it only watches the open position against its stop and target.
 * It holds no market data of its own: candles and quotes are given on every call.
 */
class Robot(val instrument: Instrument, var config: EngineConfig, val council: Council, val exec: ExecutionEngine,
            val perf: PerformanceBook? = null) {
    private val targetR get() = council.config.targetR
    var paused = true
    private val indicators = Indicators.all()
    private val excluded = indicators.filter { it.source !in instrument.sources }.map { it.name }.toSet()
    private var lastBar = Long.MIN_VALUE
    private var decision: Decision? = null; private var plan: Plan? = null; private var outcome: ExecOutcome? = null
    private var pos: PositionInfo? = null; private var posLots = 0.0; private var stop = Double.NaN; private var target = Double.NaN
    private var exitAsked = false; private var attention = false
    /** Last quote seen by [update]: the fallback exit price when the platform does not give one. */
    private var lastQuote: Quote? = null
    /** true while the last attempt to close the open position did not succeed (cleared when the position is settled). */
    var closeFailed = false; private set
    private class Call(val bar: Long, val price: Double, val dirs: List<Pair<Int, Int>>, val hour: Int, val vol: VolBucket)
    private val calls = ArrayDeque<Call>()
    /** Trades closed by this robot, real result included (for statistics and the readiness gate). */
    val closed = ArrayList<Fill>()

    val position get() = pos

    fun update(candles: List<Candle>, lastClosed: Boolean, quote: Quote?, now: Long, dataAgeMs: Long, connected: Boolean = true): RobotOutput {
        val p = exec.protection; var message = ""
        if (quote != null && !quote.bid.isNaN() && !quote.ask.isNaN()) lastQuote = quote
        // only the safe state that the lost connection itself set is cleared by the reconnection; any other reason waits for the user
        if (!connected) p.enterSafeState(now, CapitalProtection.CONNECTION_LOST) else if (p.state.safeReason == CapitalProtection.CONNECTION_LOST) p.leaveSafeState(now)
        exec.expire(now)
        val snap = exec.broker.snapshot(instrument)
        syncPosition(snap, quote, now)
        val cur = pos
        // ---- between candles: technical stop / target on the live quote ----
        if (cur != null && quote != null) {
            val px = if (cur.dir > 0) quote.bid else quote.ask
            pos = cur.copy(best = if (cur.dir > 0) max(cur.best, px) else min(cur.best, px), worst = if (cur.dir > 0) min(cur.worst, px) else max(cur.worst, px))
            val hitStop = (px - stop) * cur.dir <= 0; val hitTarget = (px - target) * cur.dir >= 0
            if (hitStop || hitTarget) closeNow(if (hitStop) "stop técnico" else "alvo técnico", now)?.let { message = it }
        }
        val last = if (lastClosed) candles.size - 1 else candles.size - 2
        val warm = last >= LiveEngine.WARMUP + 20
        if (warm && candles[last].openTime / 60_000 != lastBar && !paused) {
            lastBar = candles[last].openTime / 60_000
            message = onClosedBar(candles.subList(0, last + 1), quote, now, dataAgeMs).ifEmpty { message }
        }
        val blocks = p.blocks(now, instrument, quote?.spread ?: Double.NaN, dataAgeMs, posLots)
        val state = when {
            paused || p.state.emergency -> RobotState.PAUSADO
            pos != null && exitAsked -> RobotState.SAIA
            pos != null && attention -> RobotState.MONITORANDO
            pos != null -> RobotState.POSICAO_ABERTA
            !warm -> RobotState.ANALISANDO
            exec.pending != null -> RobotState.PREPARANDO
            outcome?.status == ExecStatus.EXECUTADA -> RobotState.EXECUTANDO
            else -> RobotState.AGUARDANDO
        }
        if (!warm && message.isEmpty()) message = "aquecendo: ${max(0, last + 1)}/${LiveEngine.WARMUP + 21} velas M1"
        if (p.state.emergency) message = "PARADA DE EMERGÊNCIA" else p.state.safeReason?.let { message = "estado seguro: $it" }
        val q = quote; val c2 = pos
        val pnl = if (c2 != null && q != null) ((if (c2.dir > 0) q.bid else q.ask) - c2.entryPrice) * c2.dir * posLots * instrument.contractSize else Double.NaN
        return RobotOutput(instrument, state, decision, if (pos == null) plan else null, pos, posLots, pnl, stop, target, outcome, blocks,
            quote?.mid ?: candles.lastOrNull()?.close ?: Double.NaN, quote?.spread ?: Double.NaN, dataAgeMs, connected, message, now, decision?.micros ?: 0,
            exec.mode, exec.broker.venue, exec.autoEnabled)
    }

    private fun onClosedBar(closedCandles: List<Candle>, quote: Quote?, now: Long, dataAgeMs: Long): String {
        val f = Features(Series(closedCandles), indicators, keepValues = false, useLiveOnly = config.useLiveOnly, excluded = config.disabled + excluded)
        val i = closedCandles.size - 1; val time = closedCandles[i].openTime; val bar = time / 60_000
        val sideways = SidewaysDetector.score(f, i, config); val regime = RegimeEngine.classify(f, i, config, sideways)
        val view = ConsensusEngine.view(f, i, config, regime)
        val spread = quote?.spread ?: Double.NaN
        val blocks = if (pos != null) emptyList() else exec.protection.blocks(now, instrument, spread, dataAgeMs, posLots)
        val ctx = AgentContext(f, i, time, view, regime, sideways, instrument, config, pos, bar, spread, dataAgeMs > config.staleMs, blocks, EngineSignal.of(f, i, view, sideways, regime, config))
        val d = council.meet(ctx); decision = d; outcome = null; plan = null
        score(f, i, bar, time, d)
        attention = d.attention; exitAsked = d.action == Action.SAIR
        if (d.action == Action.SAIR) return when {
            exec.mode == Mode.AUTONOMO && exec.autoEnabled -> closeNow("Exit Specialist", now) ?: ""
            else -> "SAIA DA OPERAÇÃO: " + (d.reports.firstOrNull { it.agent == Agents.EXIT }?.reasons?.take(2)?.joinToString() ?: "")
        }
        if (d.dir == 0 || pos != null) return d.master.reasons.firstOrNull() ?: ""
        val atr = f.atr[i]; val entry = if (quote == null) f.close[i] else if (d.dir > 0) quote.ask else quote.bid
        val dist = council.config.stopAtr * atr
        val lots = exec.protection.size(instrument, dist, posLots)
        val cost = (if (spread.isNaN()) instrument.defaultCost else spread)
        val pl = Plan(d.dir, entry, entry - d.dir * dist, entry + d.dir * targetR * dist, lots, dist * lots * instrument.contractSize,
            (targetR * dist - cost) * lots * instrument.contractSize, cost * lots * instrument.contractSize)
        plan = pl
        if (lots <= 0 && exec.mode != Mode.OBSERVADOR) { outcome = ExecOutcome(ExecStatus.BLOQUEADA, message = "o lote mínimo arriscaria mais que o limite por operação"); return outcome!!.message }
        val req = OrderRequest("${instrument.symbol}-$bar", instrument, d.dir, lots, entry, pl.stop, pl.target, now)
        val o = exec.onPlan(req, now, dataAgeMs); outcome = o
        if (o.status == ExecStatus.EXECUTADA) open(d.dir, o.price, lots, pl, time, bar, regime)
        return o.message
    }

    /** COPILOTO: the user approved the pending order. */
    fun approve(now: Long, dataAgeMs: Long): ExecOutcome {
        val pl = plan; val o = exec.approve(now, dataAgeMs); outcome = o
        if (o.status == ExecStatus.EXECUTADA && pl != null) open(pl.dir, o.price, pl.lots, pl, now, now / 60_000, Regime.LATERAL)
        return o
    }

    /** FECHAR POSIÇÃO. */
    fun closeByUser(now: Long): String = closeNow("fechada pelo usuário", now) ?: "sem posição"

    /** The user closed the position by hand on the platform (venues the robot cannot close on). */
    fun markClosed(quote: Quote?, now: Long): String {
        val c = pos ?: return "sem posição"
        settle(c, quote?.let { if (c.dir > 0) it.bid else it.ask } ?: c.entryPrice, "fechada manualmente (resultado aproximado pela cotação)", now)
        return "posição registrada como fechada"
    }

    private fun open(dir: Int, price: Double, lots: Double, pl: Plan, time: Long, bar: Long, regime: Regime) {
        val shift = price - pl.entry                      // keep the stop distance relative to the real fill
        pos = PositionInfo(dir, price, time, bar, Grade.A, regime, price, price); posLots = lots; stop = pl.stop + shift; target = pl.target + shift
        exitAsked = false; attention = false
    }

    private fun closeNow(reason: String, now: Long): String? {
        val c = pos ?: return null
        val o = if (exec.broker is PaperBroker) exec.broker.close(instrument, reason).let { r -> if (r.state == OrderState.EXECUTADA) ExecOutcome(ExecStatus.EXECUTADA, price = r.price) else ExecOutcome(ExecStatus.RECUSADA, message = r.message) } else exec.close(instrument, now)
        if (o.status != ExecStatus.EXECUTADA) {
            closeFailed = true
            // an automatic close that failed must never be retried in silence: stop the automation and block new entries until the user looks
            if (exec.broker !is PaperBroker && exec.autoEnabled) { exec.disableAuto(); exec.protection.enterSafeState(now, "fechamento automático falhou") }
            return "fechamento ($reason) falhou: ${o.message}"
        }
        settle(c, o.price, reason, now); return "posição fechada: $reason"
    }

    private fun settle(c: PositionInfo, exit: Double, reason: String, now: Long) {
        // the platform did not give the exit price: use the last known quote and say the result is approximate
        var px = exit; var why = reason
        if (px.isNaN()) { px = lastQuote?.let { if (c.dir > 0) it.bid else it.ask } ?: Double.NaN; if (!px.isNaN() && "aproximad" !in why) why += " (resultado aproximado pela cotação)" }
        val unread = exec.broker.positionUnverified
        if (unread) why += " (abertura confirmada por mensagem, posição não lida)"
        val pnl = (px - c.entryPrice) * c.dir * posLots * instrument.contractSize
        if (pnl.isNaN()) {
            // no price at all: the result is unknown. It must never reach the daily loss or the loss streak as NaN
            // (NaN compares false against every limit), so entries stay blocked until the user checks the platform.
            closed += Fill(instrument.symbol, c.dir, posLots, c.entryPrice, Double.NaN, c.entryTime, now, Double.NaN, "$why (resultado desconhecido: sem preço de saída)", exec.broker.venue)
            exec.protection.onCloseUnknown(now); exec.disableAuto(); exec.protection.enterSafeState(now, "resultado da última operação desconhecido: confira a plataforma")
        } else {
            closed += Fill(instrument.symbol, c.dir, posLots, c.entryPrice, px, c.entryTime, now, pnl, why, exec.broker.venue)
            exec.protection.onClose(now, pnl)
            // a trade whose opening was never read back on the platform is not evidence for the readiness counters
            if (!unread) exec.readiness = when (exec.broker.venue) { Venue.PAPER -> exec.readiness.copy(paperTrades = exec.readiness.paperTrades + 1); Venue.DEMO -> exec.readiness.copy(demoTrades = exec.readiness.demoTrades + 1); else -> exec.readiness }
        }
        pos = null; posLots = 0.0; stop = Double.NaN; target = Double.NaN; exitAsked = false; attention = false; closeFailed = false
    }

    /** The broker is the truth about the position: adopt what it shows, notice what disappeared. */
    private fun syncPosition(snap: BrokerSnapshot?, quote: Quote?, now: Long) {
        if (snap == null || !snap.confident) return
        val bp = snap.position; val c = pos
        if (c != null && bp == null && exec.broker !is PaperBroker) {
            val px = quote?.let { if (c.dir > 0) it.bid else it.ask } ?: c.entryPrice
            settle(c, px, "fechada fora do robô (resultado aproximado pela cotação)", now)
            // a position that vanished without the robot closing it is never settled in silence with the automation still armed
            if (exec.autoEnabled) { exec.disableAuto(); exec.protection.enterSafeState(now, "a posição sumiu da plataforma sem o robô fechar: confira a plataforma") }
        } else if (c != null && bp != null && bp.dir != c.dir) {
            exec.protection.enterSafeState(now, "posição na plataforma diferente da registrada"); exec.disableAuto()
        }
    }

    /** Scores every specialist's directional call from [PerformanceBook.HORIZON] bars ago against the real move, net of cost. */
    private fun score(f: Features, i: Int, bar: Long, time: Long, d: Decision) {
        val book = perf ?: return
        calls += Call(bar, f.close[i], d.reports.filter { it.dir != 0 && it.agent != Agents.MASTER }.map { it.agent to it.dir }, ((time / 3_600_000) % 24).toInt(), VolBucket.of(f.atrPct[i]))
        while (calls.isNotEmpty() && calls.first().bar <= bar - PerformanceBook.HORIZON) {
            val c = calls.removeFirst(); if (c.bar != bar - PerformanceBook.HORIZON) continue      // a gap: outcome not observed, not scored
            for ((agent, dir) in c.dirs) book.record(agent, instrument, Sample.VALIDACAO, c.hour, c.vol, dir * (f.close[i] - c.price) - instrument.defaultCost)
        }
    }
}
