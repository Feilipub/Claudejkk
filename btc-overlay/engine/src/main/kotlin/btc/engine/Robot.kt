package btc.engine

import kotlin.math.max
import kotlin.math.min

enum class RobotState(val label: String) {
    ANALISANDO("ANALISANDO"), AGUARDANDO("AGUARDANDO OPORTUNIDADE"), PREPARANDO("PREPARANDO ENTRADA"), EXECUTANDO("EXECUTANDO"),
    POSICAO_ABERTA("POSIÇÃO ABERTA"), MONITORANDO("MONITORANDO"), SAIA("SAIA DA OPERAÇÃO"), PAUSADO("PAUSADO")
}

/** Entry plan derived from the council's decision: technical stop and target, size from the risk limit. */
data class Plan(val dir: Int, val entry: Double, val stop: Double, val target: Double, val lots: Double, val risk: Double, val reward: Double, val cost: Double)

/**
 * What the robot writes to disk about its position, so a kill or a restart cannot orphan it. [confirmed] false = only
 * the intent: the order was about to be sent and no result was seen ([entry] is then the reference price).
 * A saved position is a claim about the past, never proof that the position still exists.
 */
data class SavedPosition(val symbol: String, val venue: Venue, val dir: Int, val lots: Double, val entry: Double,
                         val entryTime: Long, val entryBar: Long, val stop: Double, val target: Double, val confirmed: Boolean)

class RobotOutput(
    val instrument: Instrument, val state: RobotState, val decision: Decision?, val plan: Plan?,
    val position: PositionInfo?, val positionLots: Double, val positionPnl: Double, val stop: Double, val target: Double,
    val exec: ExecOutcome?, val blocks: List<String>, val price: Double, val spread: Double,
    val dataAgeMs: Long, val connected: Boolean, val message: String, val time: Long, val decisionMicros: Long,
    val mode: Mode, val venue: Venue, val autoEnabled: Boolean,
    /** true = assisted execution is switched off: the open position is still watched, no new entry is made. */
    val entriesOff: Boolean = false,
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

    /**
     * Called when the position on disk has to change: the order about to be sent (confirmed = false), the confirmed
     * position, or null when nothing is left to protect. Never per tick.
     */
    var journal: (SavedPosition?) -> Unit = {}
    /** true = assisted execution is switched off: an open position keeps its stop and target, but no entry is planned, asked or sent. */
    var entriesOff = false
    /** true while the position came from disk after a restart and the platform has not shown it again. */
    var recovering = false; private set

    init { exec.onSend = { r -> journal(SavedPosition(r.instrument.symbol, exec.broker.venue, r.dir, r.lots, r.refPrice, r.createdAt, r.createdAt / 60_000, r.stop, r.target, false)) } }

    /**
     * After a restart: takes back what was on disk WITHOUT assuming it is still true. The robot stays paused with AUTO
     * off and entries blocked. A confirmed position gets its stop and target back and waits in the safe state
     * [CapitalProtection.RECOVERED] until the platform shows it again (or shows that it is gone: unknown result).
     * A mere intent becomes an unconfirmed order again. Returns false when [sv] is not this robot's.
     */
    fun recover(sv: SavedPosition, now: Long): Boolean {
        if (sv.symbol != instrument.symbol || sv.dir == 0 || pos != null) return false
        paused = true; exec.disableAuto()
        if (!sv.confirmed) { exec.restoreUnconfirmed(OrderRequest("${sv.symbol}-reinicio-${sv.entryTime}", instrument, sv.dir, sv.lots, sv.entry, sv.stop, sv.target, sv.entryTime), now); return true }
        pos = PositionInfo(sv.dir, sv.entry, sv.entryTime, sv.entryBar, Grade.A, Regime.LATERAL, sv.entry, sv.entry); posLots = sv.lots; stop = sv.stop; target = sv.target
        recovering = true; exitAsked = false; attention = false
        exec.protection.enterSafeState(now, CapitalProtection.RECOVERED); return true
    }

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
        if (recovering && message.isEmpty()) message = CapitalProtection.RECOVERED          // the user cleared the safe state, the platform still has not shown the position
        val q = quote; val c2 = pos
        val pnl = if (c2 != null && q != null) ((if (c2.dir > 0) q.bid else q.ask) - c2.entryPrice) * c2.dir * posLots * instrument.contractSize else Double.NaN
        return RobotOutput(instrument, state, decision, if (pos == null) plan else null, pos, posLots, pnl, stop, target, outcome, blocks,
            quote?.mid ?: candles.lastOrNull()?.close ?: Double.NaN, quote?.spread ?: Double.NaN, dataAgeMs, connected, message, now, decision?.micros ?: 0,
            exec.mode, exec.broker.venue, exec.autoEnabled, entriesOff)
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
        // assisted execution is off and the robot only still runs to look after a position: it must never plan, ask or send a new entry
        if (entriesOff) return "Execução assistida desligada: nenhuma nova entrada"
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
        if (o.status == ExecStatus.EXECUTADA) open(req, o.price, time, bar, regime) else if (o.status == ExecStatus.RECUSADA) journal(null)      // refused = it went to the broker and no order exists: the written intent goes
        return o.message
    }

    /** COPILOTO: the user approved the pending order. */
    fun approve(now: Long, dataAgeMs: Long): ExecOutcome {
        if (entriesOff) { exec.reject(); return ExecOutcome(ExecStatus.BLOQUEADA, message = "Execução assistida desligada: nenhuma nova entrada").also { outcome = it } }
        val o = exec.approve(now, dataAgeMs); outcome = o
        // the position is built from the request that was really sent, never from [plan]: a later candle may have replaced the plan meanwhile
        val rq = o.request
        if (o.status == ExecStatus.EXECUTADA && rq != null) open(rq, o.price, now, now / 60_000, Regime.LATERAL) else if (o.status == ExecStatus.RECUSADA) journal(null)
        return o
    }

    /** FECHAR POSIÇÃO. */
    fun closeByUser(now: Long): String = closeNow("fechada pelo usuário", now) ?: "sem posição"

    /** The user closed the position by hand on the platform (venues the robot cannot close on). */
    fun markClosed(quote: Quote?, now: Long): String {
        val c = pos ?: return "sem posição"
        // no quote = no price: the entry price is never used as a stand-in (that would invent a zero result). A restored
        // position that was never seen again left at an unknown time: its result is unknown whatever the quote says now.
        settle(c, quote?.let { if (c.dir > 0) it.bid else it.ask } ?: Double.NaN, "fechada manualmente (resultado aproximado pela cotação)", now, unknown = recovering)
        return "posição registrada como fechada"
    }

    private fun open(req: OrderRequest, price: Double, time: Long, bar: Long, regime: Regime) {
        val shift = price - req.refPrice                  // keep the stop distance relative to the real fill
        pos = PositionInfo(req.dir, price, time, bar, Grade.A, regime, price, price); posLots = req.lots; stop = req.stop + shift; target = req.target + shift
        exitAsked = false; attention = false; save()
    }

    /** Writes the confirmed position with its real fill and shifted stop and target. */
    private fun save() { val c = pos ?: return; journal(SavedPosition(instrument.symbol, exec.broker.venue, c.dir, posLots, c.entryPrice, c.entryTime, c.entryIndex, stop, target, true)) }

    private fun closeNow(reason: String, now: Long): String? {
        val c = pos ?: return null
        val o = if (exec.broker is PaperBroker) exec.broker.close(instrument, reason).let { r -> if (r.state == OrderState.EXECUTADA) ExecOutcome(ExecStatus.EXECUTADA, price = r.price) else ExecOutcome(ExecStatus.RECUSADA, message = r.message) } else exec.close(instrument, now)
        if (o.status != ExecStatus.EXECUTADA) {
            closeFailed = true
            // an automatic close that failed must never be retried in silence: stop the automation and block new entries until the user looks
            if (exec.broker !is PaperBroker && exec.autoEnabled) { exec.disableAuto(); exec.protection.enterSafeState(now, "fechamento automático falhou") }
            return "fechamento ($reason) falhou: ${o.message}"
        }
        // a restored position that the platform never showed again and that is not in its list now: it left at an unknown moment, so today's quote says nothing about its result
        settle(c, o.price, reason, now, unknown = recovering && exec.broker.positionUnverified); return "posição fechada: $reason"
    }

    /** [unknown] = when and at what price the position left is not known: no price is used, not even the current quote. */
    private fun settle(c: PositionInfo, exit: Double, reason: String, now: Long, unknown: Boolean = false) {
        // the platform did not give the exit price: use the last known quote and say the result is approximate
        var px = if (unknown) Double.NaN else exit; var why = reason
        if (px.isNaN() && !unknown) { px = lastQuote?.let { if (c.dir > 0) it.bid else it.ask } ?: Double.NaN; if (!px.isNaN() && "aproximad" !in why) why += " (resultado aproximado pela cotação)" }
        val unread = exec.broker.positionUnverified
        if (unread && !unknown) why += " (abertura confirmada por mensagem, posição não lida)"
        // the restored position is over, one way or the other: its own safe state goes (an unknown result sets a new one just below)
        if (recovering) { recovering = false; if (exec.protection.state.safeReason == CapitalProtection.RECOVERED) exec.protection.leaveSafeState(now) }
        val pnl = (px - c.entryPrice) * c.dir * posLots * instrument.contractSize
        if (pnl.isNaN()) {
            // no price at all: the result is unknown. It must never reach the daily loss or the loss streak as NaN
            // (NaN compares false against every limit), so entries stay blocked until the user checks the platform.
            closed += Fill(instrument.symbol, c.dir, posLots, c.entryPrice, Double.NaN, c.entryTime, now, Double.NaN, "$why (resultado desconhecido: " + (if (unknown) "não se sabe quando nem a que preço a posição saiu" else "sem preço de saída") + ")", exec.broker.venue)
            exec.protection.onCloseUnknown(now); exec.disableAuto(); exec.protection.enterSafeState(now, "resultado da última operação desconhecido: confira a plataforma")
        } else {
            closed += Fill(instrument.symbol, c.dir, posLots, c.entryPrice, px, c.entryTime, now, pnl, why, exec.broker.venue)
            exec.protection.onClose(now, pnl)
            // a trade whose opening was never read back on the platform is not evidence for the readiness counters
            if (!unread) exec.readiness = when (exec.broker.venue) { Venue.PAPER -> exec.readiness.copy(paperTrades = exec.readiness.paperTrades + 1); Venue.DEMO -> exec.readiness.copy(demoTrades = exec.readiness.demoTrades + 1); else -> exec.readiness }
        }
        pos = null; posLots = 0.0; stop = Double.NaN; target = Double.NaN; exitAsked = false; attention = false; closeFailed = false
        journal(null)
    }

    /** The broker is the truth about the position: adopt what it shows, notice what disappeared. */
    private fun syncPosition(snap: BrokerSnapshot?, quote: Quote?, now: Long) {
        if (snap == null || !snap.confident) return
        val bp = snap.position; val c = pos; val u = exec.unconfirmedRequest
        if (c == null && bp != null && u != null && u.instrument == instrument && bp.dir == u.dir && now - u.createdAt < ADOPT_MS) {
            // the tap of the unconfirmed order landed late: the position is real and has no stop. It is taken over with the
            // order's own stop and target, moved by the real fill. AUTO stays off and the safe state stays until the user looks.
            val px = if (!bp.entryPrice.isNaN()) bp.entryPrice else u.refPrice; val shift = px - u.refPrice
            pos = PositionInfo(u.dir, px, now, now / 60_000, Grade.A, Regime.LATERAL, px, px); posLots = u.lots; stop = u.stop + shift; target = u.target + shift
            exitAsked = false; attention = false; exec.adopt(now, u.lots); save()
        } else if (c != null && bp == null && exec.broker !is PaperBroker) {
            if (recovering) settle(c, Double.NaN, "posição restaurada após reinício e não reencontrada no MetaTrader", now, unknown = true)
            else {
                // no quote = no price here: settle() falls back to the last quote it saw, or books the result as unknown. Never the entry price.
                val px = quote?.let { if (c.dir > 0) it.bid else it.ask } ?: Double.NaN
                settle(c, px, "fechada fora do robô (resultado aproximado pela cotação)", now)
                // a position that vanished without the robot closing it is never settled in silence with the automation still armed
                if (exec.autoEnabled) { exec.disableAuto(); exec.protection.enterSafeState(now, "a posição sumiu da plataforma sem o robô fechar: confira a plataforma") }
            }
        } else if (c != null && bp != null && bp.dir != c.dir) {
            exec.protection.enterSafeState(now, "posição na plataforma diferente da registrada"); exec.disableAuto()
        } else if (recovering && bp != null && !exec.broker.positionUnverified) {
            // the platform itself shows the restored position again: it is confirmed. Only the safe state the restart set is lifted.
            recovering = false; if (exec.protection.state.safeReason == CapitalProtection.RECOVERED) exec.protection.leaveSafeState(now)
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

    private companion object { /** A position of the unconfirmed order's side is only taken over this soon after the order: later it could be anything. */ const val ADOPT_MS = 60_000L }
}
