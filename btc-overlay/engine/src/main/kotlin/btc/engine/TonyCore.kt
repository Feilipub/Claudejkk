package btc.engine

import java.util.Locale
import kotlin.math.max
import kotlin.math.sqrt

/*
 * TONY CORE — everything the standalone Trader Tony application needs, with no Android and no screen of any other app.
 *
 *   market data (candles) -> specialist network (rooms, reviewers, minds, machines, Oráculo and its council)
 *                         -> risk command centre -> TraderTony (the decision) -> memory
 *
 * The host feeds candles and reads one [TonyCoreView]. Nothing here sends an order, sizes a position or raises risk.
 */

/** Limits the user sets. 0 = that limit is off. Amounts are USD per unit of the instrument (1 BTC, 1 ounce), after cost. */
data class TonyRiskConfig(
    /** Stop recommending entries for the day once the day's net result is at or below minus this. */ val dailyLoss: Double = 0.0,
    val maxOpsSession: Int = 0, /** 0 = off (the default since the Contínuo profile: the user asked for entries all the time and sets his own limit). */ val maxConsecutiveLosses: Int = 0,
    /** Largest stop distance plus cost Tony may recommend. */ val maxRiskPerOp: Double = 0.0,
    /** Largest bid-ask spread, price units. */ val maxSpread: Double = 0.0,
    /** Minutes without entries after abnormal volatility (ATR 14 above [abnormalAtrRatio] times its 100-candle mean). */ val pauseMinutes: Int = 5, val abnormalAtrRatio: Double = 2.5,
    /** The user paused Tony by hand. */ val paused: Boolean = false) {
    fun save() = listOf(dailyLoss, maxOpsSession, maxConsecutiveLosses, maxRiskPerOp, maxSpread, pauseMinutes, abnormalAtrRatio, paused).joinToString(";")
    companion object { fun parse(s: String): TonyRiskConfig? = runCatching { val p = s.split(';'); if (p.size != 8) return null
        TonyRiskConfig(p[0].toDouble(), p[1].toInt(), p[2].toInt(), p[3].toDouble(), p[4].toDouble(), p[5].toInt(), p[6].toDouble(), p[7].toBoolean()) }.getOrNull() }
}

/** What the risk centre says on one tick: [blocks] stop NEW entries (an open operation is always followed to its end), [alerts] only inform. */
class TonyRiskView(val blocks: List<String>, val alerts: List<String>, val dayNet: Double, val dayOps: Int, val sessionOps: Int, val lossStreak: Int, val pausedUntil: Long) {
    val ok get() = blocks.isEmpty()
    companion object { val NONE = TonyRiskView(emptyList(), emptyList(), 0.0, 0, 0, 0, 0L) }
}

/**
 * RISK COMMAND CENTRE. Reads the journal and the tick and says whether Tony may recommend a new entry. It can only make him
 * stricter: no profile switches it off, and it never touches an operation that is already open.
 */
class TonyRisk(var cfg: TonyRiskConfig = TonyRiskConfig()) {
    private var pausedUntil = 0L
    /** [dayStart] = the user's local midnight; [sessionStart] = when this run of the service began. [stopDist] = stop distance of the best opportunity (NaN = none). */
    fun check(journal: TonyJournal, symbol: String, cost: Double, now: Long, dayStart: Long, sessionStart: Long, spread: Double, atrRatio: Double, stopDist: Double, degraded: String?): TonyRiskView {
        val blocks = ArrayList<String>(); val alerts = ArrayList<String>()
        val known = journal.trades.filter { it.symbol == symbol && it.known }
        fun net(t: TonyTrade) = if (cost.isNaN()) t.net else t.gross - cost
        val day = known.filter { it.exitTime >= dayStart }; val dayNet = day.sumOf { net(it) }; val session = journal.trades.count { it.symbol == symbol && it.entryTime >= sessionStart }
        var streak = 0; for (k in day.indices.reversed()) { if (net(day[k]) <= 0) streak++ else break }
        if (cfg.paused) blocks += "Tony pausado por você"
        if (cfg.dailyLoss > 0 && dayNet <= -cfg.dailyLoss) blocks += "limite de perda do dia atingido (" + f(dayNet) + " de −" + f(cfg.dailyLoss) + ")"
        if (cfg.maxOpsSession > 0 && session >= cfg.maxOpsSession) blocks += "limite de $session operações da sessão atingido"
        if (cfg.maxConsecutiveLosses > 0 && streak >= cfg.maxConsecutiveLosses) blocks += "$streak perdas seguidas hoje: limite atingido"
        if (cfg.maxSpread > 0 && !spread.isNaN() && spread > cfg.maxSpread) { blocks += "spread de " + f(spread) + " acima do máximo de " + f(cfg.maxSpread); alerts += "SPREAD ELEVADO" }
        if (cfg.maxRiskPerOp > 0 && !stopDist.isNaN() && stopDist + (if (cost.isNaN()) 0.0 else cost) > cfg.maxRiskPerOp) blocks += "risco da oportunidade (" + f(stopDist + (if (cost.isNaN()) 0.0 else cost)) + ") acima do máximo por operação de " + f(cfg.maxRiskPerOp)
        if (cfg.pauseMinutes > 0 && !atrRatio.isNaN() && atrRatio > cfg.abnormalAtrRatio) { pausedUntil = max(pausedUntil, now + cfg.pauseMinutes * 60_000L); alerts += "VOLATILIDADE ANORMAL" }
        if (now < pausedUntil) blocks += "pausa de ${cfg.pauseMinutes} min depois de volatilidade anormal"
        if (degraded != null) alerts += "ESTRATÉGIA DEGRADADA"
        return TonyRiskView(blocks, alerts, dayNet, day.size, session, streak, pausedUntil)
    }
    private fun f(x: Double) = String.format(Locale("pt", "BR"), "%.2f", x)
}

/**
 * TONY MEMORY. What his own journal on this device says, as counts. It OBSERVES and never changes a parameter by itself: any
 * adaptation has to go through the lab (selection period, test period, versioned stats file) before it ships. [degraded] is the
 * monitor: the live expectancy against the lab's record.
 */
object TonyMemory {
    const val MIN_GROUP = 8; const val MIN_DEGRADED = 30
    class Group(val label: String, val n: Int, val hit: Double, val net: Double, /** Stopped or invalidated within two candles. */ val falseSignals: Int)
    private fun groups(ts: List<TonyTrade>, cost: Double, key: (TonyTrade) -> String): List<Group> = ts.groupBy(key).map { (k, v) -> val nets = v.map { if (cost.isNaN()) it.net else it.gross - cost }
        Group(k, v.size, nets.count { it > 0 }.toDouble() / v.size, nets.average(), v.count { (it.kind == TonyExit.PROTECTIVE || it.kind == TonyExit.INVALIDATION) && it.bars <= 2 }) }.sortedByDescending { it.n }
    fun byPlaybook(j: TonyJournal, symbol: String, cost: Double = Double.NaN) = groups(j.trades.filter { it.symbol == symbol && it.known }, cost) { it.play.label }
    fun byRegime(j: TonyJournal, symbol: String, cost: Double = Double.NaN) = groups(j.trades.filter { it.symbol == symbol && it.known }, cost) { it.regime.label }
    /** Sentences about what the journal shows, only for groups with at least [MIN_GROUP] operations. Counts of this device, not laws of the market. */
    fun observations(j: TonyJournal, symbol: String, cost: Double = Double.NaN): List<String> { val out = ArrayList<String>(); val br = Locale("pt", "BR")
        val plays = byPlaybook(j, symbol, cost).filter { it.n >= MIN_GROUP }; val regs = byRegime(j, symbol, cost).filter { it.n >= MIN_GROUP }
        plays.maxByOrNull { it.net }?.let { out += String.format(br, "%s é o playbook com melhor resultado neste aparelho: %d operações, %.0f%% com lucro, %+.2f por operação.", it.label, it.n, it.hit * 100, it.net) }
        plays.filter { it.falseSignals * 2 >= it.n }.forEach { out += String.format(br, "%s está produzindo muitos falsos sinais: %d de %d operações pararam em até 2 candles.", it.label, it.falseSignals, it.n) }
        regs.maxByOrNull { it.net }?.let { out += String.format(br, "O melhor regime até aqui é %s: %d operações, %+.2f por operação.", it.label, it.n, it.net) }
        regs.minByOrNull { it.net }?.takeIf { regs.size > 1 && it.net < 0 }?.let { out += String.format(br, "O pior regime até aqui é %s: %d operações, %+.2f por operação.", it.label, it.n, it.net) }
        return out }
    /** Non-null when the live expectancy of [profile] is below the lab's record by more than two combined standard errors, with at least [MIN_DEGRADED] operations. */
    fun degraded(j: TonyJournal, symbol: String, profile: TonyProfile, cost: Double = Double.NaN): String? { val rec = TonyRecord.of(symbol, profile) ?: return null
        val nets = j.trades.filter { it.symbol == symbol && it.profile == profile && it.known }.map { if (cost.isNaN()) it.net else it.gross - cost }; if (nets.size < MIN_DEGRADED) return null
        val m = nets.average(); val se = sqrt(nets.sumOf { (it - m) * (it - m) } / (nets.size - 1) / nets.size)
        return if (m < rec.net - 2 * sqrt(se * se + rec.netSe * rec.netSe)) String.format(Locale("pt", "BR"), "Neste aparelho o perfil %s rende %+.2f por operação em %d operações, abaixo dos %+.2f medidos no laboratório por mais que a margem de erro.", profile.label, m, nets.size, rec.net) else null }
}

/** One tick of the whole core, immutable, for any screen to draw. */
class TonyCoreView(val symbol: String, val time: Long, val price: Double, /** The last candles, oldest first, the last one forming unless [closed]. */ val candles: List<Candle>, val closed: Boolean,
                   val tony: TonyView?, val rooms: RoomsView?, val superView: SuperView?, val minds: MindsView?, val oracle: OracleView?, val risk: TonyRiskView,
                   /** Why Tony is not reading the market; empty = reading. */ val blocked: String, /** The dialogue, oldest first. */ val talk: List<TonyMessage>, /** Messages emitted on THIS tick only: deliver each once. */ val said: List<TonyMessage>, val stats: TonyStatsLive, val degraded: String?,
                   /** Speed and acceleration of the last three candles in ATR per candle, signed by the operation's side when one is open. */ val speed: Double, val accel: Double,
                   /** Microseconds the whole tick took on this device. */ val micros: Long, /** The office of 500 scalpers on the last closed candle; null while it warms up. */ val office: OfficeView? = null,
                   /** SUPREME 3.0: the twelve cores, the decision, Target Master, Exit Master and the debate; null while Tony has no reading. */ val supreme: SupremeView? = null, /** The Market Intelligence Center's report on the data itself. */ val market: MarketReport? = null,
                   /** The operation closed on this tick by Tony's own rules or by Exit Master. */ val closedTrade: TonyTrade? = null,
                   /** Modules answered from the last closed candle because the previous decision overran its deadline; empty = everything was computed on this tick. */ val cached: List<String> = emptyList())

/**
 * The pipeline. One instance per instrument. [onCandles] is called by the host's market-data centre on its analysis thread with the
 * M1 candles (the last one closed when [closed], else forming). The specialist network runs first and is handed to Tony as inputs;
 * the risk centre's blocks reach him as a veto. A failing provider is skipped and named, it never stops Tony.
 */
class TonyCore(val inst: Instrument, profile: TonyProfile, val journal: TonyJournal = TonyJournal(), intensity: TonyIntensity = TonyIntensity.NORMAL, private val clock: () -> Long = System::currentTimeMillis) {
    val tony = TraderTony(inst, profile, journal = journal, voice = TonyVoice(intensity))
    val risk = TonyRisk()
    /** Round-trip cost per unit the results are charged with; NaN = the instrument's default. */
    @Volatile var cost = Double.NaN
    private val btc = inst == Instrument.BTCUSDT
    private val engineCfg = ScalpProfiles.engine(EngineConfig(), ScalpProfiles.defaults(ScalpProfile.AGRESSIVO))
    private val desk = ScalpDesk(inst, engineCfg, ScalpProfiles.config(ScalpProfile.AGRESSIVO))
    private val oracle = OracleDesk(inst, clock = clock, council = OracleCouncil(inst)) { engineCfg }
    // gold has no measured tables: neutral models, and the screens say so
    private val minds: TraderMinds? by lazy { runCatching { if (btc) TraderMinds() else TraderMinds(MindsModel.neutral(inst.defaultCost)) }.getOrNull() }
    val memory: TraderMemory? by lazy { if (!btc) null else runCatching { TraderMemory(SuperModel.generated.prior) }.getOrNull() }
    private var superSeen = Long.MIN_VALUE; private var stepBar = Long.MIN_VALUE; private var mindsTried = Long.MIN_VALUE
    /** SUPREME 3.0. */
    val supreme = TonySupreme(inst, tony); val specialists = SpecialistDesk(); val center = MarketCenter(inst)
    private var lastSup: SupremeView? = null; private var lastOut: TonyCoreView? = null; private var lastFinger = ""; private var lastAt = 0L; private var overran = false
    private var keepSv: SuperView? = null; private var keepMv: MindsView? = null; private var debateBar = Long.MIN_VALUE
    /** Forming-candle updates answered from the previous decision because nothing in the market changed. */
    var cacheHits = 0L; private set
    private val talk = ArrayList<TonyMessage>(); private var last: TonyView? = null
    val sessionStart = clock()
    /** Providers that failed on the last tick. */
    var down: List<String> = emptyList(); private set

    fun setProfile(p: TonyProfile) { if (tony.profile != p) tony.setProfile(p) }
    fun save(): String = tony.save()
    fun restore(s: String): Boolean = s.isNotEmpty() && tony.restore(s)
    fun restoreTalk(ms: List<TonyMessage>) { talk.clear(); talk.addAll(ms.takeLast(TALK)) }

    /**
     * One market update. [dayStart] = the user's local midnight (for the daily limits). [spread] NaN = unknown. [high]/[low] = extremes
     * traded since the previous call (NaN = only the candles are known). Returns the view and the messages Tony emitted on this tick.
     */
    fun onCandles(candles: List<Candle>, closed: Boolean, health: TonyHealth, dayStart: Long, spread: Double = Double.NaN, high: Double = Double.NaN, low: Double = Double.NaN, receivedNs: Long = 0, blocked: String = ""): TonyCoreView {
        val t0 = System.nanoTime(); val now = clock(); val lc = candles.lastOrNull(); val failed = ArrayList<String>(); val c = if (cost.isNaN()) inst.defaultCost else cost
        val ok = health.ok && lc != null
        // ---- smart cache: a forming-candle update with the same prices, health and limits within a second changes no decision ----
        val finger = if (closed || lc == null) "" else "${lc.openTime}/${lc.close}/${lc.high}/${lc.low}/${candles.size}/${health.ok}/$high/$low/$spread/$blocked/${tony.profile}/${risk.cfg.hashCode()}"
        val prev = lastOut
        if (finger.isNotEmpty() && finger == lastFinger && prev != null && now - lastAt < CACHE_MS && now >= lastAt) { cacheHits++
            return TonyCoreView(prev.symbol, now, prev.price, prev.candles, false, prev.tony, prev.rooms, prev.superView, prev.minds, prev.oracle, prev.risk, prev.blocked, prev.talk, emptyList(), prev.stats, prev.degraded, prev.speed, prev.accel, (System.nanoTime() - t0) / 1000, prev.office, prev.supreme, prev.market, null, prev.cached) }
        lastFinger = finger; lastAt = now
        // ---- smart timeout: after a decision that overran its deadline, the two heaviest readers answer from the last closed candle until the next one closes ----
        val reuse = !closed && overran; val cached = if (reuse) listOf("revisores das salas", "mentes") else emptyList()
        // ---- specialist network: providers of intelligence, none of them commands ----
        val rooms = if (!ok) null else runCatching { if (btc) Rooms.evaluate(candles, now) else Rooms.evaluate(candles, now, emptyMap()) }.onFailure { failed += "salas" }.getOrNull()
        val sv = if (!ok || !btc) null else if (reuse) keepSv else memory?.let { mem -> runCatching { SuperRooms.evaluate(candles, lc!!.openTime, memory = mem, closed = closed)?.also { v ->
            if (closed && lc.openTime > superSeen) { superSeen = lc.openTime; mem.observe(v, lc.close) } } }.onFailure { failed += "revisores" }.getOrNull() }
        val mv = if (!ok) null else if (reuse) keepMv else minds?.let { m -> runCatching { m.cost = c
            val done = if (closed) candles else candles.subList(0, max(0, candles.size - 1)); val dl = done.lastOrNull()
            if (dl != null && dl.openTime > (m.last?.time ?: Long.MIN_VALUE) && dl.openTime != mindsTried) { mindsTried = dl.openTime; val p = m.last
                if (done.size < RoomCtx.MIN_BARS) m.reset() else if (p != null && dl.openTime == p.time + TraderMinds.BAR_MS) m.step(done) else m.replay(done) }
            if (closed) m.last?.takeIf { it.time == lc!!.openTime } else if (candles.size < RoomCtx.MIN_BARS) null else m.peek(candles) }.onFailure { failed += "mentes" }.getOrNull() }
        if (closed) { keepSv = sv; keepMv = mv }
        var panel: SpecialistPanel? = null
        val ov = if (!ok) null else runCatching { oracle.cost = c
            val up = desk.update(candles, closed, spread, !health.ok, emptyList(), nowMs = now); panel = up.panel
            oracle.update(up.signal, up.panel, up.features, OracleInput(closed, now, rooms = rooms, high = high, low = low)).first.also { oracle.drainTrades() } }.onFailure { failed += "Oráculo" }.getOrNull()
        // ---- evidence in Tony's shape ----
        val ev = ArrayList<TonyEvidence>()
        mv?.machines?.all?.forEach { m -> if (m.available) ev += TonyEvidence("Máquina " + m.name, if (m.directional) m.dir else 0, 0.5) }
        ov?.council?.let { cv -> cv.interpreters.forEach { n -> ev += TonyEvidence(n.who.label, if (n.stance == CouncilStance.FAVOR) cv.side else if (n.stance == CouncilStance.CONTRA) -cv.side else 0, 0.5, false, n.text) } }
        // ---- the 50 specialists: memory, assistants and debate on every closed candle; the conclusion is evidence, never a command ----
        val pn = panel
        if (ok && closed && pn != null && lc!!.openTime > debateBar) { debateBar = lc.openTime; runCatching { TonyFrame.build(candles, true, TonySources.NONE, rooms, Double.NaN)?.let { specialists.onClosed(pn, it) } }.onFailure { failed += "debate dos especialistas" } }
        val debate = specialists.view
        if (debate != null && lc != null && lc.openTime - debate.time <= 120_000L) ev += TonyEvidence("Debate dos 50 especialistas", debate.conclusion, debate.quality, false, debate.conclusionText)
        // ---- risk command centre: its blocks reach Tony as a veto on NEW entries ----
        val degraded = runCatching { TonyMemory.degraded(journal, inst.symbol, tony.profile, cost) }.getOrNull()
        val rv = runCatching { risk.check(journal, inst.symbol, cost, now, dayStart, sessionStart, spread, last?.frame?.atrRatio ?: Double.NaN, last?.scanner?.plan?.stopDist ?: Double.NaN, degraded) }.getOrDefault(TonyRiskView.NONE)
        if (!rv.ok) ev += TonyEvidence("Central de risco", 0, 1.0, true, rv.blocks.first())
        // ---- Tony ----
        val inp = TonyInputs(candles, now, superView = sv, rooms = rooms, minds = mv?.let { v -> TonyMinds(v.rooms.map { r -> TonyMindRoom(r.name, r.buy, r.sell, 0, 0) }) }, oracle = ov, evidence = ev, health = health, cost = cost, spread = spread, high = high, low = low, receivedNs = receivedNs)
        val tv = runCatching { if (closed) { if (lc != null && lc.openTime <= stepBar) last else { if (lc != null) stepBar = lc.openTime; tony.step(inp) } } else tony.peek(inp) }.onFailure { failed += "Tony" }.getOrNull()
        val fresh = tv != null && tv !== last
        if (fresh) { talk.addAll(tv!!.messages); while (talk.size > TALK) talk.removeAt(0) }
        last = tv ?: last
        // ---- SUPREME 3.0: cores, Target Master, Exit Master and the decision, on the tick Tony just decided ----
        val market = runCatching { center.update(candles, health, spread, now) }.getOrNull()
        val sup = if (!fresh) lastSup else runCatching { supreme.read(SupremeInput(candles, now, tv!!, rv, spread, cost, t0, receivedNs, debate)) }.onFailure { failed += "SUPREME" }.getOrNull()
        if (fresh && sup != null) { talk.addAll(sup.messages); while (talk.size > TALK) talk.removeAt(0) }
        lastSup = sup ?: lastSup; down = failed
        val said = if (!fresh) emptyList() else tv!!.messages + (sup?.messages ?: emptyList())
        val f = tv?.frame; val d = tony.op?.dir ?: tv?.side ?: 0; val sg = if (d != 0) d else 1; val micros = (System.nanoTime() - t0) / 1000
        if (!closed) overran = micros > supreme.deadlineMicros else overran = false
        return TonyCoreView(inst.symbol, now, lc?.close ?: Double.NaN, candles.takeLast(CHART), closed, tv, rooms, sv, mv, ov, rv,
            blocked.ifEmpty { if ("Tony" in failed) "erro de análise no Tony" else tv?.health ?: "sem leitura" }, ArrayList(talk), said, TonyStatsLive.of(journal, cost, inst.symbol, null), degraded,
            if (f == null) Double.NaN else f.speed * sg, if (f == null) Double.NaN else f.accel * sg, micros, tony.office.view, sup, market, if (fresh) (sup?.closed ?: tv?.closed) else null, cached).also { lastOut = it }
    }
    companion object { const val TALK = 60; const val CHART = 90; const val CACHE_MS = 1000L }
}
