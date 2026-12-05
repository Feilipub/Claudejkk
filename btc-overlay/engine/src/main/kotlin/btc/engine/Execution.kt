package btc.engine

import kotlin.math.abs

/** OBSERVADOR never sends orders; COPILOTO asks the user for each one; AUTÔNOMO sends inside the risk limits. */
enum class Mode(val label: String) { OBSERVADOR("Observador"), COPILOTO("Copiloto"), AUTONOMO("Autônomo") }

/** Where orders go. PAPER is internal simulation with real prices. DEMO / REAL go to the trading platform. */
enum class Venue(val label: String) { PAPER("Paper trading"), DEMO("Conta demo"), REAL("Conta real") }

data class Quote(val symbol: String, val bid: Double, val ask: Double, val time: Long) { val spread get() = ask - bid; val mid get() = (bid + ask) / 2 }

data class BrokerPosition(val symbol: String, val dir: Int, val lots: Double, val entryPrice: Double)

/** What the platform shows right now. [confident] false = something could not be read with certainty. */
data class BrokerSnapshot(
    val platform: String?, val account: String?, val symbol: String?, val timeframe: String?, val quote: Quote?,
    val position: BrokerPosition?, val pendingOrders: Int, val confident: Boolean, val issues: List<String>, val time: Long,
)

data class OrderRequest(val id: String, val instrument: Instrument, val dir: Int, val lots: Double, val refPrice: Double, val stop: Double, val target: Double, val createdAt: Long)

enum class OrderState { EXECUTADA, RECUSADA, DESCONHECIDO }
data class OrderResult(val state: OrderState, val price: Double = Double.NaN, val message: String = "")

/** A trading venue. Implementations: [PaperBroker] here; the screen/accessibility broker in the Android app. */
interface Broker {
    val venue: Venue
    /** false = this venue cannot close a position by itself, so it can never run unattended. */
    val canClose: Boolean get() = true
    /** Shown when automatic execution is refused because of [canClose]. */
    val cannotCloseWhy: String get() = "esta integração não consegue fechar posições sozinha: use o modo Copiloto"
    /** true = the current/last position was only inferred from a platform message and never read back on the screen. */
    val positionUnverified: Boolean get() = false
    /** Current, freshly read state; null = could not be read at all. */
    fun snapshot(inst: Instrument): BrokerSnapshot?
    fun open(req: OrderRequest): OrderResult
    fun close(inst: Instrument): OrderResult
    /** Cancels pending orders where the platform allows it; false = could not. */
    fun cancelPending(): Boolean
}

/** A closed simulated or real trade, costs included ([pnl] in account currency). */
data class Fill(val symbol: String, val dir: Int, val lots: Double, val entry: Double, val exit: Double, val entryTime: Long, val exitTime: Long, val pnl: Double, val reason: String, val venue: Venue)

/**
 * PAPER TRADING broker: no order ever leaves the device. Fills use the real bid/ask of the moment
 * (buy at ask, sell at bid), so the spread is paid like on the real account. Nothing here is
 * presented as a real order: every fill carries [Venue.PAPER].
 */
class PaperBroker : Broker {
    override val venue = Venue.PAPER
    private val quotes = HashMap<String, Quote>(); private val positions = HashMap<String, BrokerPosition>()
    private val opened = HashMap<String, Long>()
    val fills = ArrayList<Fill>()
    /** Test hooks: force the next open() result / make the snapshot unreadable (communication failure). */
    var nextOpen: OrderResult? = null; var offline = false; var hideNextFill = false

    fun onQuote(q: Quote) { quotes[q.symbol] = q }
    override fun snapshot(inst: Instrument): BrokerSnapshot? {
        if (offline) return null
        val q = quotes[inst.symbol]
        return BrokerSnapshot("Paper", "PAPER", inst.symbol, "M1", q, positions[inst.symbol], 0, q != null, if (q == null) listOf("sem cotação") else emptyList(), q?.time ?: 0)
    }
    override fun open(req: OrderRequest): OrderResult {
        nextOpen?.let { r -> nextOpen = null; if (r.state == OrderState.DESCONHECIDO && !hideNextFill) fill(req); hideNextFill = false; if (r.state != OrderState.EXECUTADA) return r }
        if (offline) return OrderResult(OrderState.DESCONHECIDO, message = "sem comunicação")
        if (positions.containsKey(req.instrument.symbol)) return OrderResult(OrderState.RECUSADA, message = "já existe posição")
        val px = fill(req) ?: return OrderResult(OrderState.RECUSADA, message = "sem cotação")
        return OrderResult(OrderState.EXECUTADA, px)
    }
    private fun fill(req: OrderRequest): Double? {
        val q = quotes[req.instrument.symbol] ?: return null
        val px = if (req.dir > 0) q.ask else q.bid
        positions[req.instrument.symbol] = BrokerPosition(req.instrument.symbol, req.dir, req.lots, px); opened[req.instrument.symbol] = q.time
        return px
    }
    override fun close(inst: Instrument): OrderResult = close(inst, "fechamento")
    fun close(inst: Instrument, reason: String): OrderResult {
        if (offline) return OrderResult(OrderState.DESCONHECIDO, message = "sem comunicação")
        val p = positions[inst.symbol] ?: return OrderResult(OrderState.RECUSADA, message = "sem posição")
        val q = quotes[inst.symbol] ?: return OrderResult(OrderState.RECUSADA, message = "sem cotação")
        val px = if (p.dir > 0) q.bid else q.ask
        positions.remove(inst.symbol)
        fills += Fill(inst.symbol, p.dir, p.lots, p.entryPrice, px, opened[inst.symbol] ?: 0, q.time, (px - p.entryPrice) * p.dir * p.lots * inst.contractSize, reason, venue)
        return OrderResult(OrderState.EXECUTADA, px)
    }
    override fun cancelPending() = true
}

/** One of the ten pre-order validations. */
data class Validation(val name: String, val ok: Boolean, val note: String)

/**
 * What the user has explicitly switched on, plus how much the robot has already been observed.
 * By the owner's decision (2026-12-03) the paper -> demo -> real sequence is a recommendation,
 * not a lock: a venue only needs the user's explicit activation. The counters are still kept
 * and shown, so the user knows how little evidence there is.
 */
data class Readiness(val paperTrades: Int = 0, val demoTrades: Int = 0, val realEnabledByUser: Boolean = false, val demoEnabledByUser: Boolean = false) {
    companion object { const val MIN_PAPER = 30; const val MIN_DEMO = 20 }
    fun allows(v: Venue): String? = when (v) {
        Venue.PAPER -> null
        Venue.DEMO -> if (!demoEnabledByUser) "conta demo não ativada pelo usuário" else null
        Venue.REAL -> if (!realEnabledByUser) "conta real não ativada explicitamente pelo usuário" else null
    }
    /** Advice shown before activating [v]; null when the recommended practice run is complete. */
    fun advice(v: Venue): String? = when {
        v == Venue.PAPER -> null
        paperTrades < MIN_PAPER -> "o robô só fechou $paperTrades de $MIN_PAPER operações recomendadas em paper trading"
        v == Venue.REAL && demoTrades < MIN_DEMO -> "o robô só fechou $demoTrades de $MIN_DEMO operações recomendadas em conta demo"
        else -> null
    }
}

enum class ExecStatus { NADA, AGUARDANDO_APROVACAO, EXECUTADA, RECUSADA, BLOQUEADA, SEM_CONFIRMACAO }
data class ExecOutcome(val status: ExecStatus, val validations: List<Validation> = emptyList(), val message: String = "", val price: Double = Double.NaN, val request: OrderRequest? = null)

/**
 * AUTONOMOUS EXECUTION ENGINE. It is the only component allowed to call [Broker.open]. Every order
 * passes the ten validations against a fresh broker snapshot, is sent at most once, and is
 * confirmed by reading the position back from the broker. With no confirmation it does NOT retry:
 * it enters the safe state and waits for the user.
 */
class ExecutionEngine(val broker: Broker, val protection: CapitalProtection, var mode: Mode = Mode.OBSERVADOR,
                      var readiness: Readiness = Readiness(), private val expectedAccount: String? = null,
                      /** How many times the position is re-read after an order before giving up. */
                      private val confirmReads: Int = 3, private val approvalTtlMs: Long = 20_000) {
    /** AUTÔNOMO only acts while this is on; the user switches it explicitly and an emergency stop switches it off. */
    var autoEnabled = false; private set
    var pending: OrderRequest? = null; private set
    private val sent = HashSet<String>()
    private var unconfirmed: OrderRequest? = null
    /** An order was sent and the platform never confirmed it: the user has to check ([reconcile]). */
    val hasUnconfirmed get() = unconfirmed != null
    /** The order that was sent and never confirmed, with its own stop and target (null = none). */
    val unconfirmedRequest get() = unconfirmed
    /**
     * Called with the request immediately BEFORE it goes to the broker, so the intent can be written to disk first:
     * the memory of this object dies with the process, and an order whose tap landed must be findable after a restart.
     */
    var onSend: ((OrderRequest) -> Unit)? = null

    fun enableAuto(now: Long): String? {
        if (mode != Mode.AUTONOMO) return "selecione o modo Autônomo"
        val l = protection.limits ?: return "configure os limites de risco"
        l.problems().let { if (it.isNotEmpty()) return "limites incompletos: ${it.joinToString()}" }
        readiness.allows(broker.venue)?.let { return it }
        if (!broker.canClose) return broker.cannotCloseWhy
        if (protection.state.emergency) return "emergência ativa"
        autoEnabled = true; return null
    }
    fun disableAuto() { autoEnabled = false }

    /** The ten pre-order validations, against what the broker shows at this moment. */
    fun validate(req: OrderRequest, snap: BrokerSnapshot?, now: Long, dataAgeMs: Long): List<Validation> {
        val i = req.instrument; val q = snap?.quote; val l = protection.limits
        val exposure = snap?.position?.lots ?: 0.0
        val stopDist = abs(req.refPrice - req.stop)
        val risk = stopDist * req.lots * i.contractSize
        val blocks = protection.blocks(now, i, q?.spread ?: Double.NaN, dataAgeMs, exposure)
        return listOf(
            Validation("Plataforma", snap != null && snap.platform != null && snap.confident, if (snap == null) "não foi possível ler a plataforma" else snap.issues.joinToString().ifEmpty { snap.platform ?: "não identificada" }),
            Validation("Conta", snap?.account != null && (expectedAccount == null || snap.account == expectedAccount), snap?.account ?: "não identificada"),
            Validation("Ativo", snap?.symbol != null && i.matches(snap.symbol), snap?.symbol ?: "não identificado"),
            Validation("Timeframe M1", snap?.timeframe == "M1", snap?.timeframe ?: "não identificado"),
            Validation("Direção", req.dir != 0 && (req.stop - req.refPrice) * req.dir < 0 && (req.target - req.refPrice) * req.dir > 0, if (req.dir > 0) "COMPRA" else if (req.dir < 0) "VENDA" else "indefinida"),
            Validation("Volume", req.lots + 1e-12 >= i.minLot && l != null && req.lots + exposure <= l.maxExposureLots + 1e-9, "${req.lots} lote(s)"),
            Validation("Spread", q != null && l != null && q.spread <= minOf(l.maxSpread, i.maxSpread) && abs((if (req.dir > 0) q.ask else q.bid) - req.refPrice) <= l.maxSlippage + q.spread, q?.let { fmt(it.spread) } ?: "desconhecido"),
            Validation("Stop técnico", stopDist > 0 && !stopDist.isNaN(), fmt(req.stop)),
            Validation("Limite de risco", l != null && risk <= l.maxRiskPerTrade * 1.0001 && blocks.isEmpty(), if (blocks.isNotEmpty()) blocks.joinToString("; ") else "risco ${fmt(risk)}"),
            Validation("Sem ordem duplicada", req.id !in sent && unconfirmed == null && snap?.position == null && (snap?.pendingOrders ?: 1) == 0,
                if (snap?.position != null) "já existe posição" else if (unconfirmed != null) "há ordem sem confirmação" else if (req.id in sent) "ordem já enviada" else "ok"),
        )
    }

    /** Called with the council's entry plan. Depending on the mode it does nothing, asks, or executes. */
    fun onPlan(req: OrderRequest, now: Long, dataAgeMs: Long): ExecOutcome {
        if (mode == Mode.OBSERVADOR) return ExecOutcome(ExecStatus.NADA, message = "modo Observador: nenhuma ordem é enviada", request = req)
        val v = validate(req, broker.snapshot(req.instrument), now, dataAgeMs)
        if (v.any { !it.ok }) return ExecOutcome(ExecStatus.BLOQUEADA, v, v.first { !it.ok }.let { "${it.name}: ${it.note}" }, request = req)
        if (mode == Mode.COPILOTO || !autoEnabled) { pending = req; return ExecOutcome(ExecStatus.AGUARDANDO_APROVACAO, v, if (mode == Mode.COPILOTO) "aguardando sua aprovação" else "execução automática desativada: aprove manualmente", request = req) }
        return send(req, now, dataAgeMs)
    }

    /** The user approved the pending order (Copiloto). Validations run again: the market moved meanwhile. */
    fun approve(now: Long, dataAgeMs: Long): ExecOutcome {
        val req = pending ?: return ExecOutcome(ExecStatus.NADA, message = "nada a aprovar")
        pending = null
        if (now - req.createdAt > approvalTtlMs) return ExecOutcome(ExecStatus.BLOQUEADA, message = "aprovação expirou: o sinal ficou velho", request = req)
        return send(req, now, dataAgeMs)
    }
    fun reject() { pending = null }
    /** Drops a pending approval that is too old. */
    fun expire(now: Long) { pending?.let { if (now - it.createdAt > approvalTtlMs) pending = null } }

    private fun send(req: OrderRequest, now: Long, dataAgeMs: Long): ExecOutcome {
        readiness.allows(broker.venue)?.let { return ExecOutcome(ExecStatus.BLOQUEADA, message = it, request = req) }
        val v = validate(req, broker.snapshot(req.instrument), now, dataAgeMs)
        if (v.any { !it.ok }) return ExecOutcome(ExecStatus.BLOQUEADA, v, v.first { !it.ok }.let { "${it.name}: ${it.note}" }, request = req)
        sent += req.id                                    // marked before sending: no path in this process sends the same id twice
        onSend?.invoke(req)                               // [sent] dies with the process: only this written intent survives a kill between the tap and the confirmation
        val r = broker.open(req)
        if (r.state == OrderState.RECUSADA) return ExecOutcome(ExecStatus.RECUSADA, v, "ordem recusada: ${r.message}", request = req)
        // confirm through the broker, whatever the click/API said
        var seen: BrokerPosition? = null
        for (k in 0 until confirmReads) { seen = broker.snapshot(req.instrument)?.position; if (seen != null) break }
        if (seen != null && seen.dir == req.dir) {
            protection.onOpen(now, seen.lots)
            return ExecOutcome(ExecStatus.EXECUTADA, v, if (broker.positionUnverified) "confirmada por mensagem, posição não lida" else "posição confirmada pela plataforma",
                // a position listed without its entry price must not reach the robot as NaN (stop and target would never trigger)
                if (!seen.entryPrice.isNaN()) seen.entryPrice else if (!r.price.isNaN()) r.price else req.refPrice, req)
        }
        unconfirmed = req; autoEnabled = false
        protection.enterSafeState(now, if (seen != null) "posição diferente da ordem enviada" else "ordem enviada sem confirmação da plataforma")
        return ExecOutcome(ExecStatus.SEM_CONFIRMACAO, v, "sem confirmação: a ordem NÃO será repetida. Confira a plataforma.", request = req)
    }

    /** Closes the position (FECHAR POSIÇÃO / Exit Specialist in autonomous mode). Confirmed by reading back. */
    fun close(inst: Instrument, now: Long): ExecOutcome {
        val r = broker.close(inst)
        if (r.state == OrderState.RECUSADA) return ExecOutcome(ExecStatus.RECUSADA, message = r.message)
        val snap = broker.snapshot(inst)
        // the read-back only counts when the screen was read with certainty: a doubtful frame showing no position proves nothing
        if (snap == null || !snap.confident || snap.position != null) { protection.enterSafeState(now, "fechamento sem confirmação"); return ExecOutcome(ExecStatus.SEM_CONFIRMACAO, message = "fechamento não confirmado: confira a plataforma") }
        return ExecOutcome(ExecStatus.EXECUTADA, message = "posição fechada", price = r.price)
    }

    /** The user checked the platform and tells the robot what is really there; clears the unconfirmed order. */
    fun reconcile(now: Long) { unconfirmed = null; protection.leaveSafeState(now) }

    /**
     * The platform now shows the position of the unconfirmed order (the tap landed late) and the robot took it over:
     * the order is no longer unconfirmed and the trade is counted. The safe state and AUTO off are kept: the user still has to look.
     */
    fun adopt(now: Long, lots: Double) { unconfirmed = null; protection.onOpen(now, lots) }

    /**
     * After a restart: an order had been sent and the process died before any confirmation. Nothing is assumed about
     * its result: it is unconfirmed again, AUTO is off and entries are blocked until the user checks ([reconcile]).
     */
    fun restoreUnconfirmed(req: OrderRequest, now: Long) {
        unconfirmed = req; sent += req.id; autoEnabled = false; pending = null
        protection.enterSafeState(now, CapitalProtection.UNCONFIRMED_BEFORE_RESTART)
    }

    /** EMERGÊNCIA / STOP ALL. Returns what was done, for the log shown to the user. */
    fun emergency(now: Long, inst: Instrument?, closePositions: Boolean): List<String> {
        val done = ArrayList<String>()
        protection.emergencyStop(now); done += "novas entradas bloqueadas"
        autoEnabled = false; pending = null; done += "execução automática desativada"
        done += if (broker.cancelPending()) "ordens pendentes canceladas" else "não foi possível cancelar ordens pendentes: confira a plataforma"
        if (closePositions && inst != null && broker.snapshot(inst)?.position != null) done += "fechamento: " + close(inst, now).message
        return done
    }

    private fun fmt(x: Double) = String.format(java.util.Locale.US, "%.2f", x)
}
