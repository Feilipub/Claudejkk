package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * TRADER TONY — the continuous scalping core. An independent operator: his own frame, consensus, playbooks, targets,
 * management and exits. He receives the rooms, their reviewers, the minds, the Oráculo and any other evidence as INPUTS
 * and forms his own conclusion; he never copies the Oráculo's signal and may disagree with it and with the rooms.
 *
 * He recommends and follows PRICES. He never sends an order, never sizes a position and never raises risk. One operation
 * at a time; the scanner keeps running while it is open; the next entry is evaluated on the very tick the operation closes.
 */

enum class TonyPhase { IDLE, SCANNING, ENTRY_CANDIDATE, IN_POSITION, EXIT_PENDING, TRADE_CLOSED }

enum class TonyOpState(val label: String) {
    RECEM_ABERTA("OPERAÇÃO RECÉM-ABERTA"), FAVORAVEL("OPERAÇÃO FAVORÁVEL"), DESENVOLVIMENTO("OPERAÇÃO EM DESENVOLVIMENTO"), ALVO_PROXIMO("ALVO PRÓXIMO"), ENFRAQUECENDO("MOMENTUM ENFRAQUECENDO"),
    ATUALIZADA("PROJEÇÃO ATUALIZADA"), RISCO("RISCO DE REVERSÃO"), INVALIDADA("TESE INVALIDADA"), ENCERRADA("OPERAÇÃO ENCERRADA"),
}

/**
 * The operation Tony is following: a recommendation and a simulated position derived from prices, unless the user informed a
 * real one ([real]). It keeps the configuration it was opened with ([cfg]), so a profile change only applies to the next entry.
 */
class TonyOp(val id: Long, val symbol: String, val cfg: TonyConfig, val dir: Int, val play: TonyPlaybook, val entryClass: TonyEntryClass, val regime: TonyRegime,
             /** Reference price of the entry recommendation (the price read when it was issued). */ val entry: Double, val time: Long, /** Open time of the candle the entry was read on. */ val bar: Long, val atr: Double,
             val stop0: Double, /** A close beyond this level invalidates the thesis. */ val invalidation: Double, val targets: List<TonyTarget>,
             val zoneLow: Double, val zoneHigh: Double, val barsLow: Int, val barsHigh: Int, val reversalRisk0: Level, val reason: String, val cost: Double, trace0: List<String>) {
    var stop = stop0; internal set
    /** Index in [targets] of the target in force. */
    var active = min(1, targets.size - 1); internal set
    var t1Done = false; internal set
    /** Target 3 becomes the target if target 2 is touched: armed at each closed candle with strong momentum and convergence in favour. */
    var extendArmed = false; internal set
    /** Consecutive closed candles of weakening. */
    var weak = 0; internal set
    var reduced = false; internal set
    var state = TonyOpState.RECEM_ABERTA; internal set
    var mfe = 0.0; internal set
    var mae = 0.0; internal set
    /** Open time of the last closed candle this operation was managed on. */
    var lastBar = bar; internal set
    /** True after the user informed a real position; [realEntry] is the price he gave. */
    var real = false; internal set
    var realEntry = Double.NaN; internal set
    /** Targets in force since the entry, oldest first. */
    val trail = ArrayList<Double>().apply { add(targets[min(1, targets.size - 1)].price) }
    val trace = ArrayList<String>(trace0)
    internal val said = HashSet<String>()
    val target get() = targets[min(active, targets.size - 1)]
    val stopDist get() = abs(entry - stop0)

    fun save(): String = listOf(id, symbol, cfg.save().replace(';', '^'), dir, play.name, entryClass.name, regime.name, entry, time, bar, atr, stop0, invalidation,
        targets.joinToString("~") { t -> listOf(t.index, t.price, t.dist, t.r, t.freq ?: Double.NaN, t.n, TonyFmt.clean(t.condition).replace('^', ' '), t.invalidation).joinToString("^") },
        zoneLow, zoneHigh, barsLow, barsHigh, reversalRisk0.name, TonyFmt.clean(reason), cost, trace.joinToString("~") { TonyFmt.clean(it) },
        stop, active, t1Done, extendArmed, weak, reduced, state.name, mfe, mae, lastBar, real, realEntry, trail.joinToString("~")).joinToString("|")
    companion object {
        fun parse(s: String): TonyOp? = runCatching { val p = s.split('|'); if (p.size != 35) return null
            val tg = p[13].split('~').map { val q = it.split('^'); TonyTarget(q[0].toInt(), q[1].toDouble(), q[2].toDouble(), q[3].toDouble(), q[4].toDouble().takeIf { x -> !x.isNaN() }, q[5].toInt(), q[6], q[7].toDouble()) }
            val o = TonyOp(p[0].toLong(), p[1], TonyConfig.parse(p[2].replace('^', ';')) ?: return null, p[3].toInt(), TonyPlaybook.valueOf(p[4]), TonyEntryClass.valueOf(p[5]), TonyRegime.valueOf(p[6]), p[7].toDouble(), p[8].toLong(), p[9].toLong(), p[10].toDouble(),
                p[11].toDouble(), p[12].toDouble(), tg, p[14].toDouble(), p[15].toDouble(), p[16].toInt(), p[17].toInt(), Level.valueOf(p[18]), p[19], p[20].toDouble(), if (p[21].isEmpty()) emptyList() else p[21].split('~'))
            o.stop = p[22].toDouble(); o.active = p[23].toInt().coerceIn(0, tg.size - 1); o.t1Done = p[24].toBoolean(); o.extendArmed = p[25].toBoolean(); o.weak = p[26].toInt(); o.reduced = p[27].toBoolean(); o.state = TonyOpState.valueOf(p[28])
            o.mfe = p[29].toDouble(); o.mae = p[30].toDouble(); o.lastBar = p[31].toLong(); o.real = p[32].toBoolean(); o.realEntry = p[33].toDouble(); o.trail.clear(); if (p[34].isNotEmpty()) o.trail.addAll(p[34].split('~').map { it.toDouble() }); o }.getOrNull()
    }
}

/** The open operation with the numbers of this tick. Distances and the result are differences of PRICES, not of a broker position. */
class TonyOpView(val op: TonyOp, val price: Double, val bars: Int, /** Momentum of the tick in words, and its numbers in ATR per candle. */ val momentum: TonyMomentum, val momentumFor: Boolean, val speed: Double, val accel: Double,
                 /** ATR now, in price units. */ val volatility: Double, val reversalRisk: Level) {
    val entry get() = op.entry; val dir get() = op.dir; val state get() = op.state
    val initialTarget get() = op.trail.first(); val target get() = op.target.price; val stop get() = op.stop; val invalidation get() = op.invalidation
    val zoneLow get() = op.zoneLow; val zoneHigh get() = op.zoneHigh
    /** Price units still to go; negative = already beyond the target. */
    val distanceToTarget get() = (op.target.price - price) * op.dir
    /** Open result per unit before cost, from the price. */
    val pnl get() = (price - op.entry) * op.dir
    /** Measured share of past similar triggers that reached the target in force before the stop; null = "probabilidade indisponível". */
    val probability get() = op.target.freq
    val probabilityText get() = op.target.freqText
    /** Candles past similar triggers took to reach 1 R and 2 R (0 = not measured). */
    val estimatedBarsLow get() = op.barsLow; val estimatedBarsHigh get() = op.barsHigh
    val label get() = if (op.real) "posição REAL informada pelo usuário" else "posição SIMULADA por preço de referência"
}

/** Per-stage times of one tick, so the app can show real latency. Microseconds; -1 = not measured. */
class TonyTiming(val receivedNs: Long, /** Building the frame (market modules). */ val frameMicros: Long, /** Consensus, opportunity ranking and management. */ val modulesMicros: Long,
                 /** The whole tick inside Tony. */ val totalMicros: Long, /** From the market event reaching the app to the decision being ready. */ val sinceReceivedMicros: Long, val perModuleMicros: LongArray)

class TonyView(val symbol: String, val time: Long, val phase: TonyPhase, val profile: TonyProfile, /** -1, 0, +1: side of the open operation, else of the best opportunity. */ val side: Int,
               val op: TonyOpView?, /** The best thing the scanner sees right now: while an operation is open this is the NEXT opportunity being watched, and it is never recommended until the operation closes. */ val scanner: TonyOpportunity?,
               val ranking: List<TonyOpportunity>, /** Messages emitted on this tick, oldest first. */ val messages: List<TonyMessage>,
               val regime: TonyRegime?, val momentum: TonyMomentum?, val consensus: TonyConsensus, val disagreesOracle: Boolean, val disagreesRooms: Boolean,
               /** Data state in words; empty = healthy. */ val health: String, /** Modules that did not deliver on this tick. */ val modulesDown: List<String>, val timing: TonyTiming, val frame: TonyFrame?,
               /** The operation closed on this tick, if any. */ val closed: TonyTrade?)

class TraderTony(val inst: Instrument, profile: TonyProfile, val model: TonyModel = TonyModel.of(inst), config: TonyConfig? = null,
                 val journal: TonyJournal = TonyJournal(), val voice: TonyVoice = TonyVoice(),
                 /** Test hook: called with the name of each guarded module before it runs. */ probe: ((String) -> Unit)? = null) {
    var profile = profile; private set
    /** Configuration of the NEXT entries. */
    var config = config ?: TonyConfig.of(profile); private set
    var op: TonyOp? = null; private set
    var phase = TonyPhase.IDLE; private set
    private val guard = TonyGuard(this.config.moduleBudgetMicros, probe); private val session = TonySession()
    private var candidate: TonyOpportunity? = null; private var candSince = 0L; private var candIntrabar = false
    private var lastKey = ""; private var lastOpBar = Long.MIN_VALUE; private var lastStepBar = Long.MIN_VALUE; private var lastPeekBar = Long.MIN_VALUE
    private var lossDir = 0; private var lossBar = Long.MIN_VALUE; private var lossStreak = 0; private var winStreak = 0; private var lastConsDir = 0
    private var restored = false; private var noDataSince = 0L; private var blindSaid = false; private var started = 0L; private var lastEligible = 0L
    private val lastSay = LongArray(TonyComm.entries.size) { Long.MIN_VALUE / 2 }; private var watchKey = ""; private var watchDir = 0; private var progressState: TonyOpState? = null

    /** Changes the profile. An open operation keeps being managed with the parameters it was opened with; the new ones apply to the next entries. */
    fun setProfile(p: TonyProfile, cfg: TonyConfig = TonyConfig.of(p)) { profile = p; config = cfg; candidate = null }

    /** The user says he really took the open operation at [entryPrice]. From here on it is labelled a real position; Tony still only follows prices. */
    fun markReal(entryPrice: Double): Boolean { val o = op ?: return false; if (!(entryPrice > 0)) return false; o.real = true; o.realEntry = entryPrice; o.trace += "posição real informada pelo usuário a ${TonyFmt.px(entryPrice)}"; return true }
    /** The user says he left at [price]: closes the open operation as his own exit, or completes the last closed one that was real. */
    fun markRealExit(price: Double, now: Long): Boolean { if (!(price > 0)) return false
        val o = op
        if (o != null) { if (!o.real) return false; close(o, price, TonyExit.USER, "saída informada pelo usuário a ${TonyFmt.px(price)}", now, null, false, true, ArrayList(), price); return true }
        val t = journal.trades.lastOrNull() ?: return false; if (t.simulated || !t.realExit.isNaN()) return false
        journal.replaceLast(t.copy(realExit = price, trace = t.trace + "saída real informada pelo usuário a ${TonyFmt.px(price)}")); return true }

    /**
     * SUPREME 3.0 — Exit Master recommends leaving the open operation on the closed candle [f], for the recorded reason [why]. The close
     * goes through the same path as every other exit (journal, trace, streaks). Returns the trade and the messages, or null with nothing open.
     */
    fun masterExit(f: TonyFrame, why: String, now: Long): Pair<TonyTrade, List<TonyMessage>>? { val o = op ?: return null; if (!f.closed || f.time <= o.bar) return null
        val out = ArrayList<TonyMessage>(1); val t = close(o, f.price, TonyExit.MASTER, why, now, f, false, true, out); phase = TonyPhase.TRADE_CLOSED; return t to out }

    // ---------------------------------------------------------------- persistence
    /** The whole state as two lines of text: enough to resume an open operation after the app is closed. The journal is saved apart ([TonyJournal.save]). */
    fun save(): String = listOf("TONY1", inst.symbol, profile.name, config.save().replace(';', '^'), lastKey, lastOpBar, lastStepBar, lossDir, lossBar, lossStreak, winStreak, lastConsDir, started, lastEligible).joinToString("|") + "\n" + (op?.save() ?: "")
    /**
     * Puts back a state written by [save]. An open operation comes back as it was; the next [step] or [peek] reconciles it against the
     * candles that happened meanwhile. Text of another instrument, or damaged text, is refused and nothing changes.
     */
    fun restore(s: String): Boolean { val lines = s.split('\n'); val p = lines[0].split('|'); if (p.size != 14 || p[0] != "TONY1" || p[1] != inst.symbol) return false
        return runCatching { val prof = TonyProfile.valueOf(p[2]); val cfg = TonyConfig.parse(p[3].replace('^', ';')) ?: return false
            val o = lines.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { TonyOp.parse(it) ?: return false }
            profile = prof; config = cfg; lastKey = p[4]; lastOpBar = p[5].toLong(); lastStepBar = p[6].toLong(); lossDir = p[7].toInt(); lossBar = p[8].toLong(); lossStreak = p[9].toInt(); winStreak = p[10].toInt(); lastConsDir = p[11].toInt()
            started = p[12].toLong(); lastEligible = p[13].toLong(); op = o; candidate = null; restored = o != null; phase = if (o != null) TonyPhase.IN_POSITION else TonyPhase.SCANNING; true }.getOrDefault(false) }

    // ---------------------------------------------------------------- the loop
    /** One CLOSED M1 candle (the last of [TonyInputs.candles]). Decides exits, management and entries. */
    fun step(inp: TonyInputs): TonyView = tick(inp, true)
    /** The candle still FORMING (the last of [TonyInputs.candles]). Exits by stop or target touch for every profile; entries only where the profile allows them inside the candle. */
    fun peek(inp: TonyInputs): TonyView = tick(inp, false)

    /** Tony's office of 500 M1 scalpers. It reads every closed candle; the Contínuo profile takes its side as the entry trigger. */
    val office = TonyOffice()
    private fun tick(inp: TonyInputs, closed: Boolean): TonyView {
        if (inp.health.ok) runCatching { office.onClosed(if (closed) inp.candles else inp.candles.subList(0, max(0, inp.candles.size - 1))) }
        val t0 = System.nanoTime(); val cost = if (inp.cost.isNaN() || inp.cost <= 0) inst.defaultCost else inp.cost; val cs = inp.candles
        if (!inp.health.ok || cs.size < TonyFrame.CANDLES) return advance(null, inp.now, inp.health, cost, receivedNs = inp.receivedNs, startNs = t0)
        val pre = ArrayList<TonyMessage>(1); val offline = if (restored) reconcile(cs, closed, inp.now, pre) else null
        for (k in 0 until cs.size - (if (closed) 0 else 1)) session.add(cs[k])
        val f = TonyFrame.build(cs, closed, TonySources.of(inp), inp.superView?.base ?: inp.rooms, session.vwap, guard)
        val peeked = closed && f != null && lastPeekBar == f.time
        val px = inp.price.takeIf { !it.isNaN() } ?: f?.price ?: Double.NaN
        val hi = if (closed && !peeked) f?.high ?: px else if (inp.high.isNaN()) px else max(px, inp.high); val lo = if (closed && !peeked) f?.low ?: px else if (inp.low.isNaN()) px else min(px, inp.low)
        if (!closed && f != null) lastPeekBar = f.time
        return advance(f, inp.now, inp.health, cost, hi, lo, inp.spread, inp.receivedNs, t0, peeked, pre, offline)
    }

    /**
     * The core on a frame already built (the lab calls this directly; the app goes through [step] and [peek]). [hi] and [lo] are
     * the extremes traded since the previous tick: the stop is always checked before the target. A null frame or unhealthy data
     * means no decision: no entry, and an open operation keeps its levels and never gets an invented exit price.
     */
    fun advance(f: TonyFrame?, now: Long, health: TonyHealth = TonyHealth(), cost: Double = inst.defaultCost, hi: Double = f?.high ?: Double.NaN, lo: Double = f?.low ?: Double.NaN,
                spread: Double = Double.NaN, receivedNs: Long = 0, startNs: Long = System.nanoTime(), peeked: Boolean = false, pre: MutableList<TonyMessage>? = null, offline: TonyTrade? = null): TonyView {
        val out: MutableList<TonyMessage> = pre ?: ArrayList(2); val tFrame = System.nanoTime(); var closedTrade = offline
        if (started == 0L) started = now
        if (f == null || !health.ok) {
            val why = if (!health.connected) "sem conexão com o mercado" else if (health.stale) "dados atrasados" + (if (health.ageMs > 0) " há ${health.ageMs / 1000} s" else "") else "candles insuficientes para ler o mercado"
            val o = op
            if (o != null) { if (noDataSince == 0L) noDataSince = now
                if (!blindSaid) { blindSaid = true; out += voice.say(now, inst.symbol, TonyComm.DADOS, "DADOS ATRASADOS — OPERAÇÃO SEM ACOMPANHAMENTO", "$why: os níveis continuam os mesmos (alvo ${TonyFmt.px(o.target.price)}, stop ${TonyFmt.px(o.stop)}) e nenhum preço de saída é inventado", o.dir, o.id) }
                if (now - noDataSince >= NO_DATA_MS) closedTrade = close(o, Double.NaN, TonyExit.NO_DATA, "$why por ${NO_DATA_MS / 1000} s: acompanhamento encerrado, resultado desconhecido", now, null, false, false, out)
            } else { phase = TonyPhase.IDLE; candidate = null
                if (!blindSaid) { blindSaid = true; out += voice.say(now, inst.symbol, TonyComm.DADOS, "SEM LEITURA — NENHUMA ENTRADA", why, 0, 0, seed = now) } }
            return view(null, now, TonyConsensus.NONE, emptyList(), out, why, receivedNs, startNs, tFrame, closedTrade)
        }
        noDataSince = 0; blindSaid = false
        if (f.closed && f.time <= lastStepBar) return view(f, now, TonyConsensus.NONE, emptyList(), out, "", receivedNs, startNs, tFrame, closedTrade)          // the same closed candle twice: nothing is decided again
        var cons = TonyConsensus.NONE
        guard.run(TonyGuard.CONSENSUS) { cons = TonyBrain.consensus(f, model, config) }
        // ---- the open operation: price exits first (stop before target), then the thesis on a closed candle ----
        op?.let { o -> if (!f.closed || f.time > o.bar || peeked) priceExit(o, hi, lo, f, now, out)?.let { closedTrade = it } }
        op?.let { o -> if (f.closed && f.time > o.bar) { var t: TonyTrade? = null; guard.run(TonyGuard.MANAGEMENT) { t = manage(o, f, cons, now, out) }; t?.let { closedTrade = it }
            if (op != null && guard.failed[TonyGuard.MANAGEMENT]) { o.lastBar = f.time; if (((f.time - o.bar) / 60_000).toInt() >= o.cfg.horizon) closedTrade = close(o, f.price, TonyExit.TIME, "tempo de ${o.cfg.horizon} candles encerrado", now, f, false, true, out) } } }
        // ---- the scanner never stops: also while an operation is open ----
        var ranking: List<TonyOpportunity> = emptyList(); val cfg = config
        guard.run(TonyGuard.OPPORTUNITY) {
            ranking = if (cfg.basic) { val ov = office.view?.takeIf { cfg.profile == TonyProfile.CONTINUO && it.time == f.time }
                // Contínuo: flat and the office has a side on this closed candle -> that is the trigger, every candle. Without the office (not warmed up) the lab's convergence rule applies.
                val tr = if (ov != null) (if (f.closed && ov.dir != 0) TonyTrigger(TonyPlaybook.CONVERGENCIA, ov.dir, f.price - ov.dir * f.atr, if (ov.buyWeight + ov.sellWeight > 0) (if (ov.dir > 0) ov.buyWeight else ov.sellWeight) / (ov.buyWeight + ov.sellWeight) else 0.5, ov.summary) else null)
                    else if (f.closed && cons.dir != 0 && cons.dir != lastConsDir) TonyBrain.convergence(f, cons) else null; if (tr == null) emptyList() else listOf(TonyBrain.assess(f, tr, cons, cfg, model, cost)) }
                else TonyBrain.discover(f, cons, cfg, model, cost) }
        if (f.closed) { lastConsDir = cons.dir; if (ranking.isNotEmpty()) journal.count(inst.symbol, profile, ranking.size, 0) }
        // ---- entry: only with no operation open, only on healthy data ----
        val wasOpen = closedTrade != null
        if (op == null) ranking = decide(f, cons, ranking, cfg, cost, spread, now, out)
        if (ranking.any { it.eligible }) lastEligible = now
        // ---- what to say when nothing is open ----
        val o = op
        if (o == null) {
            val top = ranking.firstOrNull()
            if (wasOpen) { val ctx = if (winStreak >= 3) 2 else if (lossStreak >= 3) 3 else if (top != null && top.status != TonyOppStatus.DESCARTADA) 1 else 0
                out += voice.say(now, inst.symbol, TonyComm.PROXIMA, if (ctx == 1) "PRÓXIMA OPORTUNIDADE NA MIRA" else "PROCURANDO A PRÓXIMA OPORTUNIDADE",
                    if (ctx == 1) "${top!!.label}: ${top.reason.ifEmpty { top.trigger.note }}" else if (ctx == 2) "$winStreak operações seguidas com resultado simulado positivo" else if (ctx == 3) "$lossStreak operações seguidas com resultado simulado negativo" else "scanner ativo em ${f.regime.label.lowercase()}", top?.dir ?: 0, 0, ctx, now); lastSay[TonyComm.ANALISANDO.ordinal] = now }
            else if (f.closed) idleTalk(f, ranking, now, out)
            phase = if (wasOpen) TonyPhase.TRADE_CLOSED else if (candidate != null) TonyPhase.ENTRY_CANDIDATE else TonyPhase.SCANNING
        } else { phase = if (o.weak > 0) TonyPhase.EXIT_PENDING else TonyPhase.IN_POSITION
            if (!cons.disagreesOracle(o.dir)) o.said.remove("oraculo")
            else if (f.closed && o.said.add("oraculo")) out += voice.say(now, inst.symbol, TonyComm.DISCORDA, "TONY DISCORDA DO ORÁCULO", "o Oráculo aponta ${TonyFmt.side(cons.oracleDir).lowercase()} e a minha operação é de ${TonyFmt.side(o.dir).lowercase()}: ${cons.split(o.dir)}", o.dir, o.id) }
        if (f.closed) lastStepBar = f.time
        return view(f, now, cons, ranking, out, "", receivedNs, startNs, tFrame, closedTrade)
    }

    private fun view(f: TonyFrame?, now: Long, cons: TonyConsensus, ranking: List<TonyOpportunity>, out: List<TonyMessage>, health: String, receivedNs: Long, startNs: Long, tFrame: Long, closedTrade: TonyTrade?): TonyView {
        val o = op; val end = System.nanoTime(); val mm = guard.micros
        val ov = if (o == null) null else { val px = f?.price ?: Double.NaN
            val risk = if (f == null) o.reversalRisk0 else if (o.weak > 0 || (f.momentum == TonyMomentum.REVERSAL && f.mDir == -o.dir)) Level.ELEVADO else if (f.mDir == -o.dir || cons.contra(o.dir) >= 0.3) Level.MODERADO else Level.BAIXO
            TonyOpView(o, px, if (f == null) ((o.lastBar - o.bar) / 60_000).toInt() else max(0, ((f.time - o.bar) / 60_000).toInt()), f?.momentum ?: TonyMomentum.NEUTRO, f != null && f.mDir == o.dir, (f?.speed ?: 0.0) * o.dir, (f?.accel ?: 0.0) * o.dir, f?.atr ?: o.atr, risk) }
        val top = ranking.firstOrNull { it.status != TonyOppStatus.DESCARTADA } ?: candidate
        val side = o?.dir ?: top?.dir ?: 0
        return TonyView(inst.symbol, now, phase, profile, side, ov, top, ranking, out, f?.regime, f?.momentum, cons, cons.disagreesOracle(side), cons.disagreesRooms(side), health, guard.down(),
            TonyTiming(receivedNs, (tFrame - startNs) / 1000, mm[TonyGuard.CONSENSUS] + mm[TonyGuard.OPPORTUNITY] + mm[TonyGuard.MANAGEMENT], (end - startNs) / 1000, if (receivedNs > 0) (end - receivedNs) / 1000 else -1, mm.copyOf()), f, closedTrade)
    }

    // ---------------------------------------------------------------- risk and execution quality
    /** Why [o] must not be entered now, or "" when nothing forbids it. These are rules about the SEQUENCE of operations, not about the market. */
    private fun riskBlock(o: TonyOpportunity, f: TonyFrame, cfg: TonyConfig, spread: Double): String = when {
        o.key == lastKey -> "sinal já emitido para este gatilho"
        o.time <= lastOpBar -> "mesma evidência da operação anterior: preciso de um gatilho novo"
        !spread.isNaN() && spread > inst.maxSpread -> "spread de ${TonyFmt.n(spread, 2)} acima do limite de ${TonyFmt.n(inst.maxSpread, 2)}"
        cfg.cooldownBars > 0 && o.dir == lossDir && (f.time - lossBar) / 60_000 < cfg.cooldownBars -> "pausa de ${cfg.cooldownBars} candles depois de uma perda no mesmo lado"
        cfg.lossStreakLimit > 0 && lossStreak >= cfg.lossStreakLimit && o.entryClass != TonyEntryClass.CONFIRMED -> "$lossStreak perdas seguidas: só entrada confirmada"
        else -> "" }

    private fun watching(o: TonyOpportunity, why: String) = TonyOpportunity(o.trigger, o.time, TonyOppStatus.OBSERVACAO, o.score, o.parts, o.plan, why, false)

    /** Entry precision in time: confirmation over closed candles, holding inside a forming one, and the refusal of a point that already passed. Returns the ranking as it stands after the decision. */
    private fun decide(f: TonyFrame, cons: TonyConsensus, ranking0: List<TonyOpportunity>, cfg: TonyConfig, cost: Double, spread: Double, now: Long, out: MutableList<TonyMessage>): List<TonyOpportunity> {
        var ranking = ranking0
        val elig = ranking.filter { it.eligible }
        // never a buy and a sell at once: two valid opposite readings cancel each other
        if (elig.any { it.dir > 0 } && elig.any { it.dir < 0 }) { candidate = null; return ranking.map { if (it.eligible) watching(it, "sinais contraditórios: compra e venda válidas ao mesmo tempo") else it } }
        var best = elig.firstOrNull()
        if (best != null) { val block = riskBlock(best, f, cfg, spread); if (block.isNotEmpty()) { val b = best; ranking = ranking.map { if (it === b) watching(it, block) else it }; best = null } }
        val cand = candidate
        if (f.closed) {
            if (cand != null && candIntrabar) candidate = null
            else if (cand != null) {
                // a candidate waiting for confirmation is judged again where the price is NOW
                val re = TonyBrain.assess(f, cand.trigger, cons, cfg, model, cost, cand.time); val p = cand.plan!!; val moved = (f.price - p.ref) * cand.dir
                candidate = null
                if (re.eligible && moved >= -0.5 * p.stopDist && riskBlock(re, f, cfg, spread).isEmpty()) { enter(re, f, cons, cost, now, out); return ranking }
                if (re.late || moved > 0.5 * p.stopDist) passed(re, now, out)
            }
            if (op == null && best != null) {
                if (cfg.confirmBars <= 0) enter(best, f, cons, cost, now, out)
                else { candidate = best; candSince = now; candIntrabar = false
                    out += voice.say(now, inst.symbol, TonyComm.OPORTUNIDADE, "OPORTUNIDADE IDENTIFICADA — ${TonyFmt.side(best.dir)}", "${best.reason}; aguardo ${cfg.confirmBars} candle de confirmação", best.dir, 0, seed = f.time); lastSay[TonyComm.OPORTUNIDADE.ordinal] = now }
            }
        } else if (best != null && cfg.intrabarEntries && best.entryClass == TonyEntryClass.EARLY) {
            if (cand == null || cand.key != best.key) { candidate = best; candSince = now; candIntrabar = true }
            else if (now - candSince >= cfg.holdSeconds * 1000L) { candidate = null; enter(best, f, cons, cost, now, out) }
        } else { if (cand != null && candIntrabar) candidate = null
            if (best != null) { val b = best; ranking = ranking.map { if (it === b) watching(it, "aguardando o fechamento do candle") else it } } }
        return ranking
    }

    private fun passed(o: TonyOpportunity, now: Long, out: MutableList<TonyMessage>) { if (now - lastSay[TonyComm.PASSOU.ordinal] < PASSED_GAP_MS) return; lastSay[TonyComm.PASSOU.ordinal] = now
        out += voice.say(now, inst.symbol, TonyComm.PASSOU, "ENTRADA PERDIDA — NÃO PERSIGA", o.reason.ifEmpty { "o preço saiu da região de entrada de ${o.play.label.lowercase()}" }, o.dir, 0, seed = o.time) }

    private fun idleTalk(f: TonyFrame, ranking: List<TonyOpportunity>, now: Long, out: MutableList<TonyMessage>) {
        val top = ranking.firstOrNull()
        if (top != null && top.late) { watchDir = 0; passed(top, now, out); return }
        if (top != null && top.status == TonyOppStatus.OBSERVACAO) { watchDir = top.dir
            if (candidate == null && top.key != watchKey && now - lastSay[TonyComm.OPORTUNIDADE.ordinal] >= WATCH_GAP_MS) { watchKey = top.key; lastSay[TonyComm.OPORTUNIDADE.ordinal] = now
                out += voice.say(now, inst.symbol, TonyComm.OPORTUNIDADE, "OPORTUNIDADE EM OBSERVAÇÃO — ${TonyFmt.side(top.dir)}", "${top.play.label}: ${top.trigger.note}. Ainda não: ${top.reason}", top.dir, 0, seed = f.time) }
            return }
        if (top == null) watchDir = 0
        if (candidate != null || now - lastSay[TonyComm.ANALISANDO.ordinal] < IDLE_GAP_MS) return
        lastSay[TonyComm.ANALISANDO.ordinal] = now
        val dry = now - max(started, lastEligible) >= DRY_MS; val unstable = f.regime == TonyRegime.INSTAVEL
        out += if (dry) voice.say(now, inst.symbol, TonyComm.SEM_OPORTUNIDADE, "SEM OPORTUNIDADE — FIQUE DE FORA", "nenhuma oportunidade passou nas regras nos últimos ${DRY_MS / 60_000} minutos; regime ${f.regime.label.lowercase()}", 0, 0, seed = now)
            else voice.say(now, inst.symbol, TonyComm.ANALISANDO, "ANALISANDO — AGUARDE", "regime ${f.regime.label.lowercase()}, ${f.momentum.label}, ATR de ${TonyFmt.n(f.atr, 2)}", 0, 0, if (unstable) 1 else 0, now)
    }

    private fun enter(o: TonyOpportunity, f: TonyFrame, cons: TonyConsensus, cost: Double, now: Long, out: MutableList<TonyMessage>) {
        val p = o.plan ?: return; val d = o.dir
        fun px(x: Double) = TonyFmt.px(x)
        val main = p.main
        val trace = ArrayList<String>(10)
        trace += "oportunidade: ${o.label}, nota de qualidade ${TonyFmt.n(o.score, 2)} (não é probabilidade)"
        trace += "playbook: ${o.play.label} — ${o.play.rule}"
        trace += "dados usados: candle M1 de ${java.time.Instant.ofEpochMilli(f.time)}" + (if (f.closed) " (fechado)" else " (em formação)") + ", preço ${px(f.price)}, ATR ${TonyFmt.n(f.atr, 2)}, regime ${f.regime.label}, ${f.momentum.label} (velocidade ${TonyFmt.n(f.speed, 2)}, aceleração ${TonyFmt.n(f.accel, 2)} ATR por candle), qualidade dos dados ${TonyFmt.pct(f.quality)}"
        trace += "fontes consultadas: " + listOfNotNull(if (f.src.hasRooms) "30 famílias das salas depois dos assistentes (salas em ${TonyFmt.side(cons.superDir)})" else "salas indisponíveis", if (cons.oracleDir == TonySources.ABSENT) "Oráculo indisponível" else "Oráculo em ${TonyFmt.side(cons.oracleDir)}",
            if (cons.mindsBuy >= 0) "mentes ${cons.mindsBuy} compra × ${cons.mindsSell} venda (peso ${TonyFmt.n(config.mindsWeight)}: não medido)" else null, if (cons.extra.isEmpty()) null else cons.extra.joinToString(", ") { "${it.name} ${TonyFmt.side(it.dir)}" } + " (peso ${TonyFmt.n(config.evidenceWeight)})").joinToString("; ")
        trace += "a favor: ${o.trigger.note}; ${cons.split(d)}"
        trace += "contra: " + listOfNotNull(if (cons.disagreesOracle(d)) "Oráculo no lado oposto" else null, if (cons.disagreesRooms(d)) "salas no lado oposto" else null, if (p.reversalRisk != Level.BAIXO) "risco de reversão ${p.reversalRisk.risk}" else null,
            "movimento já andou ${TonyFmt.n(p.ranAtr)} ATR (${TonyFmt.pct(p.lateShare)} do caminho)").joinToString("; ")
        trace += "entrada: referência ${px(p.ref)} (região ${px(p.regionLow)} a ${px(p.regionHigh)}), ${o.entryClass.label}; stop ${px(p.stop)}, invalidação por fechamento além de ${px(p.invalidation)}; custo estimado ${TonyFmt.n(cost, 2)}"
        for (t in p.targets) trace += "${t.name}: ${px(t.price)} (${TonyFmt.n(t.r, 2)} R) — ${t.freqText}; ${t.condition}"
        trace += "saídas previstas: alvo, stop, tese invalidada, momentum acabando por ${config.exitConfirmBars} candle(s), tempo de ${config.horizon} candles"
        val n = TonyOp(now, inst.symbol, config, d, o.play, o.entryClass, f.regime, p.ref, now, f.time, f.atr, p.stop, p.invalidation, p.targets, p.zoneLow, p.zoneHigh, p.barsLow, p.barsHigh, p.reversalRisk, o.reason, cost, trace)
        if (cons.disagreesOracle(d)) n.said += "oraculo"
        op = n; candidate = null; lastKey = o.key; lastOpBar = f.time; progressState = null; journal.count(inst.symbol, profile, 0, 1); watchDir = 0
        val ctx = if (cons.disagreesOracle(d)) 1 else if (o.entryClass == TonyEntryClass.EARLY) 2 else 0
        out += voice.say(now, inst.symbol, TonyComm.ENTRADA, "ENTRE NA ${TonyFmt.side(d)} — ${inst.symbol}",
            "${o.reason}. Referência ${px(p.ref)}, ${main.name.lowercase()} ${px(main.price)} (${TonyFmt.n(main.r, 2)} R; ${main.freqText}), stop ${px(p.stop)}" + (if (cons.disagreesOracle(d)) ". Tony discorda do Oráculo, que aponta ${TonyFmt.side(cons.oracleDir).lowercase()}" else ""), d, n.id, ctx)
    }

    // ---------------------------------------------------------------- trade management and exits
    /** Stop first, then targets, on the extremes traded since the last tick. Returns the trade when the operation closed. */
    private fun priceExit(o: TonyOp, hi: Double, lo: Double, f: TonyFrame, now: Long, out: MutableList<TonyMessage>): TonyTrade? {
        if (hi.isNaN() || lo.isNaN()) return null
        val d = o.dir; val adverse = if (d > 0) lo else hi; val fav = if (d > 0) hi else lo
        o.mae = max(o.mae, (o.entry - adverse) * d); o.mfe = max(o.mfe, (fav - o.entry) * d)
        if ((adverse - o.stop) * d <= 0) return close(o, o.stop, TonyExit.PROTECTIVE, if (o.stop == o.stop0) "stop técnico ${TonyFmt.px(o.stop)} atingido" else "stop protegido ${TonyFmt.px(o.stop)} atingido", now, f, false, true, out)
        if (!o.t1Done && o.active > 0 && (fav - o.targets[0].price) * d >= 0) { o.t1Done = true
            if (o.cfg.protectAtT1 && o.cfg.useManagement) { val be = o.entry + d * o.cost; if ((be - o.stop) * d > 0) { o.stop = be; o.state = TonyOpState.ATUALIZADA
                out += voice.say(now, inst.symbol, TonyComm.ALVO_ATUALIZADO, "ALVO 1 ALCANÇADO — STOP PROTEGIDO", "preço tocou ${TonyFmt.px(o.targets[0].price)}; stop movido para ${TonyFmt.px(be)} (entrada mais o custo); alvo em vigor ${TonyFmt.px(o.target.price)}", d, o.id, 2) } } }
        if ((fav - o.target.price) * d >= 0) {
            if (o.active == 1 && o.targets.size == 3 && o.extendArmed && o.cfg.useManagement) { o.active = 2; o.extendArmed = false; val s = o.targets[0].price; if ((s - o.stop) * d > 0) o.stop = s; o.trail += o.target.price; o.state = TonyOpState.ATUALIZADA; o.said.remove("near")
                out += voice.say(now, inst.symbol, TonyComm.ALVO_ATUALIZADO, "ALVO ATUALIZADO — ${TonyFmt.px(o.target.price)}", "alvo principal tocado com momentum forte e convergência a favor no último candle fechado; novo alvo ${TonyFmt.px(o.target.price)} (${o.target.freqText}), stop em ${TonyFmt.px(o.stop)}", d, o.id, 0)
                return null }
            return close(o, o.target.price, TonyExit.TARGET, "${o.target.name.lowercase()} ${TonyFmt.px(o.target.price)} alcançado", now, f, false, true, out)
        }
        return null
    }

    /** The thesis on a closed candle: invalidation, weakening, cost, time; then the state of the operation and, rarely, a word about it. */
    private fun manage(o: TonyOp, f: TonyFrame, cons: TonyConsensus, now: Long, out: MutableList<TonyMessage>): TonyTrade? {
        val d = o.dir; val c = o.cfg; val bars = ((f.time - o.bar) / 60_000).toInt(); val pnl = (f.price - o.entry) * d
        fun px(x: Double) = TonyFmt.px(x)
        o.lastBar = f.time
        if (!c.useManagement) return if (bars >= c.horizon) close(o, f.price, TonyExit.TIME, "tempo de ${c.horizon} candles encerrado", now, f, false, true, out) else null
        o.extendArmed = o.targets.size == 3 && f.momentum == TonyMomentum.STRONG && f.mDir == d && cons.dir == d
        if ((f.price - o.invalidation) * d < 0) return close(o, f.price, TonyExit.INVALIDATION, "fechou em ${px(f.price)}, além da invalidação ${px(o.invalidation)}", now, f, false, true, out)
        if (cons.dir == -d && cons.leadFor(-d) >= c.minLead && f.mDir == -d && (f.momentum == TonyMomentum.STRONG || f.momentum == TonyMomentum.REVERSAL || f.momentum == TonyMomentum.EARLY))
            return close(o, f.price, TonyExit.INVALIDATION, "convergência virou para ${TonyFmt.side(-d).lowercase()} (${cons.split(-d)}) com ${f.momentum.label} contra", now, f, false, true, out)
        val momAgainst = (f.momentum == TonyMomentum.EXHAUSTION && f.mDir == d) || (f.mDir == -d && abs(f.speed) >= 0.2)
        // a pullback with the convergence still behind the operation is normal and closes nothing
        if (momAgainst && cons.leadFor(d) < c.minLead / 2) { o.weak++
            val why = (if (f.mDir == d) "momentum esgotando (aceleração ${TonyFmt.n(f.accel * d, 2)} ATR por candle)" else "velocidade de ${TonyFmt.n(abs(f.speed), 2)} ATR por candle contra a operação") + " e convergência em ${TonyFmt.n(cons.leadFor(d))} (${cons.split(d)})"
            if (o.weak >= c.exitConfirmBars) return close(o, f.price, TonyExit.MOMENTUM, "$why por ${o.weak} candle(s)", now, f, false, true, out)
            o.state = TonyOpState.RISCO
            if (o.active == 1 && !o.t1Done) { o.active = 0; o.reduced = true; o.trail += o.target.price
                out += voice.say(now, inst.symbol, TonyComm.ALVO_ATUALIZADO, "ALVO ATUALIZADO — ${px(o.target.price)}", "$why; projeção reduzida para o ${o.target.name.lowercase()}", d, o.id, 1) }
            else out += voice.say(now, inst.symbol, TonyComm.RISCO, "ATENÇÃO — RISCO DE REVERSÃO", "$why; mais um candle assim e a saída é agora", d, o.id)
            return null }
        if (o.weak > 0) { o.weak = 0
            if (o.reduced && f.momentum == TonyMomentum.STRONG && f.mDir == d && o.targets.size > 1) { o.active = 1; o.reduced = false; o.trail += o.target.price; o.state = TonyOpState.ATUALIZADA
                out += voice.say(now, inst.symbol, TonyComm.ALVO_ATUALIZADO, "ALVO ATUALIZADO — ${px(o.target.price)}", "momentum forte de volta a favor (${TonyFmt.n(abs(f.speed), 2)} ATR por candle); alvo principal restaurado", d, o.id, 3) } }
        if (c.costExit && bars >= max(2, c.horizon / 2) && abs(pnl) <= o.cost && f.mDir != d)
            return close(o, f.price, TonyExit.COST, "depois de $bars candles o resultado está em ${TonyFmt.n(pnl, 2)}, dentro do custo de ${TonyFmt.n(o.cost, 2)}, e o momentum não está a favor", now, f, false, true, out)
        if (bars >= c.horizon) return close(o, f.price, TonyExit.TIME, "tempo de ${c.horizon} candles encerrado sem alvo nem stop", now, f, false, true, out)
        val total = abs(o.target.price - o.entry); val left = (o.target.price - f.price) * d
        val st = if (total > 0 && left <= 0.25 * total) TonyOpState.ALVO_PROXIMO else if (pnl >= 0.5 * o.targets[0].dist) TonyOpState.FAVORAVEL else TonyOpState.DESENVOLVIMENTO
        o.state = st
        if (st == TonyOpState.ALVO_PROXIMO) { if (o.said.add("near")) out += voice.say(now, inst.symbol, TonyComm.ALVO_PROXIMO, "ALVO PRÓXIMO — MANTENHA", "faltam ${TonyFmt.n(left, 2)} até ${px(o.target.price)}", d, o.id) }
        else if (st != progressState && now - lastSay[TonyComm.ANDAMENTO.ordinal] >= PROGRESS_GAP_MS) { progressState = st; lastSay[TonyComm.ANDAMENTO.ordinal] = now
            val ctx = if (st == TonyOpState.FAVORAVEL && f.mDir == d) 0 else if (pnl < 0) 1 else 2
            out += voice.say(now, inst.symbol, TonyComm.ANDAMENTO, "MANTENHA A OPERAÇÃO", "resultado pelo preço ${TonyFmt.n(pnl, 2)} em $bars candle(s); ${cons.split(d)}; alvo ${px(o.target.price)}, stop ${px(o.stop)}", d, o.id, ctx) }
        return null
    }

    private fun close(o: TonyOp, price: Double, kind: TonyExit, why: String, now: Long, f: TonyFrame?, estimated: Boolean, known: Boolean, out: MutableList<TonyMessage>, realExit: Double = Double.NaN): TonyTrade {
        val t = TonyTrade(o.id, o.symbol, o.cfg.profile, o.dir, o.play, o.entryClass, o.regime, o.time, now, o.entry, o.targets[0].price, o.targets.getOrNull(1)?.price ?: Double.NaN, o.targets.getOrNull(2)?.price ?: Double.NaN, o.target.price, o.stop0, o.stop,
            price, kind, o.reason, why, !o.real, o.realEntry, realExit, estimated, known, o.cost, if (f != null) max(0, ((f.time - o.bar) / 60_000).toInt()) else ((o.lastBar - o.bar) / 60_000).toInt(), o.mfe, o.mae, o.atr, emptyList())
        val result = if (!known) "resultado desconhecido: nenhum preço é inventado" else "${t.resultLabel}: ${TonyFmt.n(t.gross, 2)} antes do custo, ${TonyFmt.n(t.net, 2)} depois do custo estimado de ${TonyFmt.n(o.cost, 2)} por unidade"
        o.trace += "saída: ${kind.label} — $why"; o.trace += "resultado: $result"
        val done = t.copy(trace = o.trace.toList()); journal.add(done)
        o.state = if (kind == TonyExit.INVALIDATION) TonyOpState.INVALIDADA else TonyOpState.ENCERRADA
        if (known) { if (done.net > 0) { winStreak++; lossStreak = 0 } else { lossStreak++; winStreak = 0; lossDir = o.dir; lossBar = f?.time ?: o.lastBar } }
        op = null; candidate = null; progressState = null
        val ctx = when (kind) { TonyExit.PROTECTIVE -> 0; TonyExit.INVALIDATION -> 1; TonyExit.MOMENTUM -> 2; TonyExit.TIME, TonyExit.COST -> 3; else -> 4 }
        out += if (kind == TonyExit.TARGET) voice.say(now, inst.symbol, TonyComm.ALVO_ALCANCADO, "ALVO ALCANÇADO — OPERAÇÃO ENCERRADA", "$why. $result", o.dir, o.id)
            else voice.say(now, inst.symbol, TonyComm.SAIDA, if (kind == TonyExit.NO_DATA || kind == TonyExit.OFFLINE || kind == TonyExit.USER) "OPERAÇÃO ENCERRADA" else if (kind == TonyExit.MASTER) "SAÍDA RECOMENDADA — SAIA DA OPERAÇÃO" else "SAIA DA OPERAÇÃO", "${kind.text}: $why. $result", o.dir, o.id, ctx)
        return done
    }

    /**
     * After a restart with an operation open: walks the candles that closed while the app was away. A stop or a target crossed in
     * them closes the operation there, labelled as closed while the app was closed and with the result marked as estimated; when
     * the candles in between are missing nothing is claimed. Thesis exits are not replayed: only prices and the time limit.
     */
    private fun reconcile(cs: List<Candle>, closed: Boolean, now: Long, out: MutableList<TonyMessage>): TonyTrade? {
        restored = false; val o = op ?: return null
        val later = cs.filter { it.openTime > o.lastBar }; if (later.isEmpty()) return null
        if (later.first().openTime > o.lastBar + 60_000L) return close(o, Double.NaN, TonyExit.OFFLINE, "faltam candles entre ${java.time.Instant.ofEpochMilli(o.lastBar)} e ${java.time.Instant.ofEpochMilli(later.first().openTime)}: resultado desconhecido", now, null, true, false, out)
        // the newest closed candle is left to the normal step; a forming one is included, since its range also happened while away
        val walk = if (closed) later.dropLast(1) else later
        for (c in walk) { val d = o.dir; val adverse = if (d > 0) c.low else c.high; val fav = if (d > 0) c.high else c.low
            o.mae = max(o.mae, (o.entry - adverse) * d); o.mfe = max(o.mfe, (fav - o.entry) * d)
            val at = java.time.Instant.ofEpochMilli(c.openTime).toString()
            if ((adverse - o.stop) * d <= 0) return close(o, o.stop, TonyExit.OFFLINE, "stop ${TonyFmt.px(o.stop)} cruzado no candle de $at", now, null, true, true, out)
            if ((fav - o.target.price) * d >= 0) return close(o, o.target.price, TonyExit.OFFLINE, "alvo ${TonyFmt.px(o.target.price)} cruzado no candle de $at", now, null, true, true, out)
            if (c !== cs.last()) { o.lastBar = c.openTime; if ((c.openTime - o.bar) / 60_000 >= o.cfg.horizon) return close(o, c.close, TonyExit.OFFLINE, "tempo de ${o.cfg.horizon} candles encerrado no candle de $at", now, null, true, true, out) } }
        return null
    }

    companion object {
        /** An operation blind for this long is dropped with an unknown result. */
        const val NO_DATA_MS = 120_000L
        /** Rate limits of the voice: idle talk, a watched opportunity, progress of an open operation, a missed entry. */
        const val IDLE_GAP_MS = 15 * 60_000L; const val WATCH_GAP_MS = 3 * 60_000L; const val PROGRESS_GAP_MS = 5 * 60_000L; const val PASSED_GAP_MS = 5 * 60_000L
        /** Without one valid opportunity for this long the idle word becomes "sem oportunidade". */
        const val DRY_MS = 30 * 60_000L
    }
}
