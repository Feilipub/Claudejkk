package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * TRADER TONY SUPREME 3.0 — the twelve cores, Target Master 2.0, Exit Master and the Supreme Decision Engine.
 *
 * This layer sits ON TOP of [TraderTony]: his frame, playbooks, consensus, measured targets, management and persistence are
 * untouched. Each core is arithmetic on the same tick (candles, frame, journal, risk centre); none is a language model and
 * none draws a random number. A core reports a side, a strength (its own measurable, 0..1, never a probability), a state in
 * words and the facts behind it, and how long it took. The decision names the cores that contributed and the ones that
 * could not.
 *
 * Nothing here sends an order. Exit Master may CLOSE THE FOLLOWED OPERATION (a recommendation to leave) only when
 * [TonySupreme.exitMaster] is on, which the lab decides from the selection period.
 */

enum class SupremeCore(val label: String, val role: String) {
    MARKET("Market Intelligence", "regime, volatilidade e qualidade dos dados"),
    PRICE_ACTION("Price Action", "estrutura de topos e fundos, médias e candle"),
    MOMENTUM("Momentum Intelligence", "velocidade e aceleração do preço"),
    LIQUIDITY("Liquidity Intelligence", "volume, agressão, níveis e spread"),
    PATTERN("Pattern Recognition", "os onze detectores de oportunidade"),
    ENTRY("Entry Intelligence", "ponto, atraso e região de entrada"),
    EXIT("Exit Intelligence", "Exit Master: motivos para sair"),
    TARGET("Target Prediction", "Target Master: alvos e o que falta"),
    RISK("Risk Intelligence", "central de risco, stop e retorno/risco"),
    PSYCHOLOGY("Market Psychology", "comportamento da massa nos candles"),
    PERFORMANCE("Performance Intelligence", "resultado recente e latência"),
    STRATEGY("Strategic Decision", "a decisão final e quem contribuiu"),
}

class CoreReading(val core: SupremeCore, val available: Boolean, val dir: Int, val strength: Double, val state: String, val facts: List<String>, val micros: Long)

enum class SupremeAction(val label: String) { STRONG_BUY("STRONG BUY"), BUY("BUY"), WAIT("WAIT"), SELL("SELL"), STRONG_SELL("STRONG SELL"), EXIT("EXIT"), INVALIDATED("INVALIDATED") }

/** One target as Target Master shows it. [freq] only exists where the lab measured a table for the playbook ("modelo calibrado"); otherwise null. */
class SupremeTarget(val index: Int, val price: Double, /** Distance from the entry reference, in price units and as % of the price. */ val points: Double, val percent: Double, val rr: Double,
                    val basis: String, val condition: String, val freq: Double?, val n: Int, val hit: Boolean, val active: Boolean,
                    /** Price units still to go from the price of this tick (negative = passed) and that distance over the distance to the stop in force. */ val left: Double, val rrLeft: Double) {
    val name get() = "TARGET $index"
    val probabilityText get() = if (freq == null) "probabilidade indisponível: sem modelo calibrado" else "${TonyFmt.pct(freq)} de $n casos medidos alcançaram (contagem do passado)"
}

class TargetReport(val targets: List<SupremeTarget>, /** "operação aberta", "oportunidade em formação" or "". */ val source: String, val dir: Int, val reference: Double, val stop: Double, val updatedAt: Long, val stale: Boolean, val note: String)

class ExitAlert(val time: Long, val code: String, val title: String, val reason: String)

/** What Exit Master measured on the open operation on this tick. */
class ExitReport(val opId: Long, val momentumLoss: Boolean, val microReversal: Boolean, val nearInvalidation: Boolean, val targetApproach: Boolean,
                 /** ATR now over the ATR of the entry. */ val volChange: Double, /** Distance to the target over distance to the stop in force. */ val rrLeft: Double,
                 /** Share of the best open result already given back, 0..1. */ val giveback: Double, /** Price that would lock the entry plus the cost; NaN while the result does not cover it. */ val protectLevel: Double,
                 val status: String, val alerts: List<ExitAlert>, val fresh: List<ExitAlert>, /** Non-empty = Exit Master recommends leaving now, with the reason. */ val recommend: String)

class SupremeDecision(val action: SupremeAction, val command: String, val time: Long, val price: Double, val justification: String,
                      val stop: Double, val invalidation: List<String>, val targets: List<SupremeTarget>,
                      /** Cores that delivered a reading used by this decision, and the ones that could not. */ val contributors: List<String>, val missing: List<String>,
                      /** Microseconds from the start of the tick (from the market event when the host measured it) to this decision, and the configured limit. */ val tookMicros: Long, val deadlineMicros: Long,
                      /** Share of the data and modules available, 0..1. */ val dataQuality: Double) {
    val onTime get() = tookMicros <= deadlineMicros
}

/** Rolling latency of the decisions on this device. */
class SupremeLatency(private val size: Int = 512) {
    private val buf = LongArray(size); private var n = 0L; var late = 0L; private set
    fun add(micros: Long, deadline: Long) { buf[(n % size).toInt()] = micros; n++; if (micros > deadline) late++ }
    val count get() = n
    /** Mean, p50, p95, p99 and maximum in microseconds over the last [size] decisions; all -1 with no sample. */
    fun stats(): LongArray { val m = min(n, size.toLong()).toInt(); if (m == 0) return longArrayOf(-1, -1, -1, -1, -1); val a = buf.copyOf(m); a.sort()
        return longArrayOf(a.sum() / m, a[m / 2], a[min(m - 1, (m * 0.95).toInt())], a[min(m - 1, (m * 0.99).toInt())], a[m - 1]) }
}

class SupremeView(val time: Long, val cores: List<CoreReading>, val setups: List<SupremeSetup>, val mood: MarketMood?, val decision: SupremeDecision, val targets: TargetReport, val exit: ExitReport?,
                  val debate: DebateView?, /** Tony's side against the debate's conclusion. */ val disagreesDebate: Boolean, val latency: LongArray, val lateDecisions: Long, val decisions: Long,
                  val review: ReviewView?, /** Messages emitted by this layer on this tick. */ val messages: List<TonyMessage>, /** The operation Exit Master closed on this tick, if any. */ val closed: TonyTrade?)

class SupremeInput(val candles: List<Candle>, val now: Long, val tony: TonyView, val risk: TonyRiskView, val spread: Double, val cost: Double, val startNs: Long, val receivedNs: Long, val debate: DebateView?)

class TonySupreme(val inst: Instrument, private val tony: TraderTony, val journal: TonyJournal = tony.journal) {
    val latency = SupremeLatency(); val memory = SupremeMemory()
    /** Longest time a decision may take before it is flagged late (it is still delivered: a late flag is information, never a made-up answer). */
    @Volatile var deadlineMicros = 250_000L
    /** Exit Master may close the followed operation to protect an open profit. Set from the lab's result ([SupremeStats.exitMaster]). */
    @Volatile var exitMaster = SupremeStats.exitMaster
    private var exitOp = 0L; private val exitSaid = HashSet<String>(); private val exitLog = ArrayList<ExitAlert>(); private var weakArmed = true
    private val formSaid = LinkedHashSet<String>(); private var lastForm = 0L; private var lastBar = Long.MIN_VALUE
    private var sticky: SupremeDecision? = null; private var stickyUntil = 0L; private var lastTargets: TargetReport? = null
    private var review: ReviewView? = null; private var reviewKey = ""

    private fun c01(x: Double) = if (x.isNaN()) 0.0 else x.coerceIn(0.0, 1.0)
    private fun n(x: Double, d: Int = 2) = TonyFmt.n(x, d)
    private fun px(x: Double) = TonyFmt.px(x)
    private inline fun core(c: SupremeCore, body: () -> CoreReading?): CoreReading { val t = System.nanoTime()
        val r = try { body() } catch (e: Exception) { null }; val us = (System.nanoTime() - t) / 1000
        return if (r == null) CoreReading(c, false, 0, 0.0, "INDISPONÍVEL", emptyList(), us) else CoreReading(c, r.available, r.dir, r.strength, r.state, r.facts, us) }
    private fun rd(c: SupremeCore, dir: Int, strength: Double, state: String, facts: List<String>, available: Boolean = true) = CoreReading(c, available, dir, c01(strength), state, facts, 0)

    /** One tick, after [TraderTony] decided. Never throws: a core that fails is reported unavailable. */
    fun read(inp: SupremeInput): SupremeView {
        val tv = inp.tony; val f = tv.frame; val now = inp.now; val out = ArrayList<TonyMessage>(2); val cs = inp.candles; var closedTrade: TonyTrade? = null
        val cost = if (inp.cost.isNaN() || inp.cost <= 0) inst.defaultCost else inp.cost
        val spreadBad = !inp.spread.isNaN() && inp.spread > inst.maxSpread
        val mood = if (f == null) null else runCatching { SupremeScan.mood(cs, f) }.getOrNull()
        val setups = if (f == null || mood == null) emptyList() else runCatching { SupremeScan.scan(cs, f, tv.consensus, mood, spreadBad) }.getOrDefault(emptyList())
        if (f != null && f.closed && f.time > lastBar) { lastBar = f.time; runCatching { memory.onClosed(f, setups, tv.ranking.count { it.late }) } }
        // ---- Exit Master, before the cores so that its close is part of this tick's decision ----
        var exit: ExitReport? = null
        tony.op?.let { o -> if (f != null) runCatching { exit = exitMasterRead(o, f, now, cost, out) }
            val e = exit; if (e != null && e.recommend.isNotEmpty() && exitMaster && f != null && f.closed) tony.masterExit(f, e.recommend, now)?.let { (t, ms) -> closedTrade = t; out += ms } }
        val op = tony.op; val closed = closedTrade ?: tv.closed
        val targets = targetMaster(op, tv, f, now)
        // ---- the twelve cores ----
        val cores = ArrayList<CoreReading>(12)
        cores += core(SupremeCore.MARKET) { if (f == null) null else rd(SupremeCore.MARKET, f.regimeDir, if (f.regime.trend) f.er30 / 0.5 else if (f.regime == TonyRegime.INSTAVEL) 0.0 else 0.5, f.regime.label,
            listOf("ATR ${n(f.atr)} (${n(f.atrPct, 3)}% do preço)", "ATR 14 sobre a média de 100: ${n(f.atrRatio)}", "eficiência de 30 candles: ${n(f.er30)}", "qualidade dos dados: ${TonyFmt.pct(f.quality)}")) }
        cores += core(SupremeCore.PRICE_ACTION) { if (f == null) null else { val al = if (f.ema9 > f.ema21 && f.ema21 > f.ema50) 1 else if (f.ema9 < f.ema21 && f.ema21 < f.ema50) -1 else 0
            val sc = f.structure * 0.5 + al * 0.3 + (if (f.body > 0.2) 0.2 else if (f.body < -0.2) -0.2 else 0.0); val d = if (sc >= 0.3) 1 else if (sc <= -0.3) -1 else 0
            rd(SupremeCore.PRICE_ACTION, d, abs(sc), if (f.structure > 0) "TOPOS E FUNDOS ASCENDENTES" else if (f.structure < 0) "TOPOS E FUNDOS DESCENDENTES" else "ESTRUTURA SEM DIREÇÃO",
                listOf("último topo ${px(f.swingHigh)}, último fundo ${px(f.swingLow)}", "extremos de 20 candles: ${px(f.lo20)} a ${px(f.hi20)}", "médias 9/21/50 " + (if (al > 0) "alinhadas para cima" else if (al < 0) "alinhadas para baixo" else "cruzadas"),
                    "candle: corpo ${n(f.body)} ATR, pavio de cima ${TonyFmt.pct(f.wickUp)}, de baixo ${TonyFmt.pct(f.wickDown)}")) } }
        cores += core(SupremeCore.MOMENTUM) { if (f == null) null else rd(SupremeCore.MOMENTUM, f.mDir, abs(f.speed) / 0.5, f.momentum.label,
            listOf("velocidade ${n(f.speed)} ATR por candle (antes ${n(f.prevSpeed)})", "aceleração ${n(f.accel)}", "RSI 7 em ${n(f.rsi7, 0)}", "sequência de ${abs(f.run)} candle(s) de ${if (f.run >= 0) "alta" else "baixa"}", "distância da EMA 9: ${n(f.stretch9)} ATR")) }
        cores += core(SupremeCore.LIQUIDITY) { if (f == null) null else { val has = !f.relVol.isNaN() || !f.buyShare5.isNaN() || !inp.spread.isNaN(); val pr = if (f.buyShare5.isNaN()) 0.0 else f.buyShare5 - 0.5
            val sweep = setups.firstOrNull { it.kind == SetupKind.LIQUIDITY_SWEEP }
            rd(SupremeCore.LIQUIDITY, if (pr >= 0.03) 1 else if (pr <= -0.03) -1 else 0, abs(pr) / 0.15, if (!has) "SEM DADO DE VOLUME" else if (sweep != null) "VARREDURA DE LIQUIDEZ" else if (!f.relVol.isNaN() && f.relVol >= 1.5) "VOLUME ACIMA DA MÉDIA" else if (spreadBad) "SPREAD ELEVADO" else "LIQUIDEZ NORMAL",
                listOf(if (f.relVol.isNaN()) "volume: fonte sem volume" else "volume ${n(f.relVol, 1)}× a média de 20", if (f.buyShare5.isNaN()) "agressão: não medida nesta fonte" else "agressão compradora em 5 candles: ${TonyFmt.pct(f.buyShare5)}",
                    "nível acima: ${px(f.obstacle(1))}; abaixo: ${px(f.obstacle(-1))}", if (inp.spread.isNaN()) "spread: não informado pela fonte" else "spread ${n(inp.spread)} (limite ${n(inst.maxSpread)})"), has) } }
        cores += core(SupremeCore.PATTERN) { if (f == null) null else { val best = setups.firstOrNull { it.valid }
            rd(SupremeCore.PATTERN, best?.dir ?: 0, best?.strength ?: 0.0, if (best != null) best.cls.label else if (setups.isNotEmpty()) SetupClass.INVALID.label else "NENHUM PADRÃO",
                if (setups.isEmpty()) listOf("os onze detectores não viram nada neste candle") else setups.take(4).map { "${it.label}: ${it.note} (${it.confirmations} de ${it.checks} checagens)" + (if (it.against.isEmpty()) "" else "; contra: ${it.against.first()}") }) } }
        cores += core(SupremeCore.ENTRY) { if (f == null) null else { val s = tv.scanner; val p = s?.plan
            if (s == null) rd(SupremeCore.ENTRY, 0, 0.0, if (op != null) "OPERAÇÃO ABERTA: SEM NOVA ENTRADA" else "SEM PONTO DE ENTRADA", listOf("nenhum gatilho dos playbooks habilitados neste candle"))
            else rd(SupremeCore.ENTRY, s.dir, s.score, s.status.label + " · " + s.entryClass.label, listOfNotNull("${s.play.label}: ${s.reason.ifEmpty { s.trigger.note }}", "nota de qualidade ${n(s.score * 100, 0)}/100 (não é probabilidade)",
                p?.let { "referência ${px(it.ref)}, região ${px(it.regionLow)} a ${px(it.regionHigh)}" }, p?.let { "movimento já andou ${n(it.ranAtr, 1)} ATR (${TonyFmt.pct(it.lateShare)} do caminho)" }, if (op != null) "com operação aberta esta leitura só é acompanhada" else null)) } }
        cores += core(SupremeCore.EXIT) { val e = exit; if (op == null || e == null) rd(SupremeCore.EXIT, 0, 0.0, "SEM OPERAÇÃO ABERTA", listOf("Exit Master acompanha a operação do momento em que ela abre"))
            else rd(SupremeCore.EXIT, if (e.momentumLoss || e.microReversal) -op.dir else 0, (listOf(e.momentumLoss, e.microReversal, e.nearInvalidation, e.rrLeft < 0.5).count { it }) / 4.0, e.status,
                listOf("devolução do melhor resultado: ${TonyFmt.pct(e.giveback)}", "retorno/risco restante: ${n(e.rrLeft)}", "volatilidade agora sobre a da entrada: ${n(e.volChange)}",
                    "momentum " + (if (e.momentumLoss) "perdendo força" else "sustentado") + "; microestrutura " + (if (e.microReversal) "virou contra" else "sem reversão")) + e.alerts.takeLast(2).map { "${it.title}: ${it.reason}" }) }
        cores += core(SupremeCore.TARGET) { if (targets.targets.isEmpty()) rd(SupremeCore.TARGET, 0, 0.0, "SEM ALVOS", listOf(targets.note.ifEmpty { "alvos só existem com operação aberta ou oportunidade em formação" }))
            else rd(SupremeCore.TARGET, targets.dir, targets.targets.count { it.hit } / targets.targets.size.toDouble(), targets.source.uppercase(), targets.targets.map { "${it.name} ${px(it.price)}: ${n(it.points)} pontos (${n(it.percent, 3)}%), ${n(it.rr)} R" + (if (it.hit) " — atingido" else "") }) }
        cores += core(SupremeCore.RISK) { val r = inp.risk; val p = op?.let { abs(it.entry - it.stop0) } ?: tv.scanner?.plan?.stopDist
            rd(SupremeCore.RISK, 0, if (r.ok && !spreadBad) 1.0 else 0.0, if (!r.ok) "ENTRADAS BLOQUEADAS" else if (r.alerts.isNotEmpty()) r.alerts.first() else "RISCO DENTRO DOS LIMITES",
                listOfNotNull(r.blocks.firstOrNull()?.let { "bloqueio: $it" }, "resultado do dia: ${n(r.dayNet)} em ${r.dayOps} operação(ões)", "perdas seguidas hoje: ${r.lossStreak}",
                    p?.let { "distância do stop ${n(it)} (${n(it / cost, 1)}× o custo de ${n(cost)})" }, "tamanho da posição: o Tony nunca dimensiona nem aumenta risco")) }
        cores += core(SupremeCore.PSYCHOLOGY) { if (mood == null) null else rd(SupremeCore.PSYCHOLOGY, 0, when (mood.state) { "EQUILÍBRIO" -> 0.2; "INDECISÃO" -> 0.4; else -> 0.8 }, mood.state, listOf(mood.note, "rompimentos falhos em 10 candles: ${mood.traps}", "candles sem corpo nos últimos 3: ${mood.dojis}")) }
        val lat = latency.stats()
        cores += core(SupremeCore.PERFORMANCE) { val known = journal.trades.filter { it.symbol == inst.symbol && it.known }.takeLast(20); val nets = known.map { it.gross - cost }
            val reg = f?.regime; val same = if (reg == null) emptyList() else journal.trades.filter { it.symbol == inst.symbol && it.known && it.regime == reg }
            rd(SupremeCore.PERFORMANCE, 0, if (nets.isEmpty()) 0.0 else nets.count { it > 0 }.toDouble() / nets.size, if (nets.isEmpty()) "SEM HISTÓRICO NESTE APARELHO" else if (nets.average() > 0) "ÚLTIMAS OPERAÇÕES POSITIVAS" else "ÚLTIMAS OPERAÇÕES NEGATIVAS",
                listOfNotNull(if (nets.isEmpty()) "nenhuma operação encerrada com resultado conhecido" else String.format(Locale("pt", "BR"), "últimas %d: %.0f%% com lucro, %+.2f por operação depois do custo (resultado simulado por preço)", nets.size, 100.0 * nets.count { it > 0 } / nets.size, nets.average()),
                    if (reg != null && same.size >= 5) String.format(Locale("pt", "BR"), "em %s: %d operações, %+.2f por operação", reg.label.lowercase(), same.size, same.map { it.gross - cost }.average()) else null,
                    if (lat[0] < 0) "latência: ainda sem amostra" else "latência da decisão: média ${n(lat[0] / 1000.0, 1)} ms, p95 ${n(lat[2] / 1000.0, 1)} ms, p99 ${n(lat[3] / 1000.0, 1)} ms", "decisões fora do prazo de ${deadlineMicros / 1000} ms: ${latency.late} de ${latency.count}")) }
        // ---- priority: a strong opportunity in formation is said at once, not after the idle gaps ----
        if (f != null && f.closed && op == null && closed == null && tv.messages.none { it.comm == TonyComm.ENTRADA || it.comm == TonyComm.OPORTUNIDADE }) {
            val s = setups.firstOrNull { it.valid && it.cls != SetupClass.EARLY }
            if (s != null && formSaid.add(s.kind.name + "/" + s.dir + "/" + s.time / FORM_BLOCK_MS) && (s.cls == SetupClass.STRONG || now - lastForm >= FORM_GAP_MS)) { lastForm = now; while (formSaid.size > 64) formSaid.remove(formSaid.first())
                val miss = tv.scanner?.takeIf { it.dir == s.dir }?.reason?.takeIf { it.isNotEmpty() } ?: "nenhum playbook habilitado confirmou a entrada"
                out += tony.voice.say(now, inst.symbol, TonyComm.FORMACAO, "AGUARDE — OPORTUNIDADE EM FORMAÇÃO", "${s.label}: ${s.note}; ${s.confirmations} de ${s.checks} checagens a favor. Ainda não é entrada: $miss", s.dir, 0, if (s.cls == SetupClass.STRONG) 1 else 0, s.time) } }
        // ---- the decision ----
        val took = (System.nanoTime() - (if (inp.receivedNs > 0) inp.receivedNs else inp.startNs)) / 1000
        val used = cores.filter { it.available }.map { it.core.label } + SupremeCore.STRATEGY.label; val miss = cores.filter { !it.available }.map { it.core.label }
        val dec = decide(tv, f, op, closed, exit, setups, targets, cores, now, took, used, miss)
        cores += CoreReading(SupremeCore.STRATEGY, true, when (dec.action) { SupremeAction.BUY, SupremeAction.STRONG_BUY -> 1; SupremeAction.SELL, SupremeAction.STRONG_SELL -> -1; else -> 0 },
            cores.count { it.available } / 11.0, dec.action.label, listOf(dec.command, dec.justification, "núcleos que contribuíram: ${used.size} de 12" + (if (miss.isEmpty()) "" else "; indisponíveis: " + miss.joinToString(", ")),
                "tempo até a decisão: ${n(took / 1000.0, 1)} ms (prazo ${deadlineMicros / 1000} ms)" + (if (took > deadlineMicros) " — FORA DO PRAZO" else "")), 0)
        latency.add(took, deadlineMicros)
        val key = "${journal.trades.size}/${memory.settled / REVIEW_EVERY}"; if (key != reviewKey || review == null) { reviewKey = key; review = runCatching { memory.review(journal, inst.symbol, cost, f?.regime) }.getOrNull() ?: review }
        val side = op?.dir ?: tv.side
        return SupremeView(now, cores, setups, mood, dec, targets, exit, inp.debate, side != 0 && inp.debate?.conclusion == -side, lat, latency.late, latency.count, review, out, closedTrade)
    }

    // ---------------------------------------------------------------- Target Master 2.0
    private fun basis(t: TonyTarget, play: TonyPlaybook) = if (t.freq != null) "distância que ${TonyFmt.pct(t.freq)} de ${t.n} gatilhos medidos de ${play.label.lowercase()} alcançaram antes do stop" else t.condition
    private fun targetMaster(op: TonyOp?, tv: TonyView, f: TonyFrame?, now: Long): TargetReport {
        if (op != null) { val d = op.dir; val p = f?.price ?: Double.NaN; val risk = if (p.isNaN()) Double.NaN else (p - op.stop) * d
            if (f == null) { val prev = lastTargets; return TargetReport(prev?.targets ?: emptyList(), "operação aberta", d, op.entry, op.stop, prev?.updatedAt ?: op.time, true, "sem dados: alvos congelados na última leitura, nenhum preço é inventado") }
            val lv = if (d > 0) f.up else f.down
            val ts = op.targets.map { t -> val left = (t.price - p) * d; val ob = lv.firstOrNull { (it - p) * d > 0 && (t.price - it) * d > 0.3 * f.atr }
                val cond = t.condition + (if (ob != null && left > 0) "; nível em ${px(ob)} no caminho" else "") + (if (f.mDir == -d && left > 0) "; momentum contra neste candle" else "")
                SupremeTarget(t.index, t.price, t.dist, t.dist / op.entry * 100, t.r, basis(t, op.play), cond, t.freq, t.n, op.mfe >= t.dist || left <= 0, t.index == op.target.index, left, if (risk > 0) left / risk else Double.NaN) }
            return TargetReport(ts, "operação aberta", d, op.entry, op.stop, f.time, false, "alvo em vigor: ${op.target.name.lowercase()} em ${px(op.target.price)}" + (if (op.trail.size > 1) " (${op.trail.size - 1} revisão(ões) desde a entrada)" else "")).also { lastTargets = it } }
        lastTargets = null
        val s = tv.scanner; val pl = s?.plan
        if (s == null || pl == null || s.status == TonyOppStatus.DESCARTADA || f == null) return TargetReport(emptyList(), "", 0, Double.NaN, Double.NaN, now, false, "")
        val ts = pl.targets.map { t -> SupremeTarget(t.index, t.price, t.dist, t.dist / pl.ref * 100, t.r, basis(t, s.play), t.condition, t.freq, t.n, false, t.index == pl.main.index, (t.price - f.price) * s.dir, if (pl.stopDist > 0) (t.price - f.price) * s.dir / pl.stopDist else Double.NaN) }
        return TargetReport(ts, "oportunidade em formação", s.dir, pl.ref, pl.stop, f.time, false, "projeção da oportunidade em observação; só vale se virar entrada")
    }

    // ---------------------------------------------------------------- Exit Master
    private fun exitMasterRead(o: TonyOp, f: TonyFrame, now: Long, cost: Double, out: MutableList<TonyMessage>): ExitReport {
        if (o.id != exitOp) { exitOp = o.id; exitSaid.clear(); exitLog.clear(); weakArmed = true }
        val d = o.dir; val p = f.price; val pnl = (p - o.entry) * d; val risk = (p - o.stop) * d; val left = (o.target.price - p) * d
        val rrLeft = if (risk > 0) left / risk else 0.0; val mfe = max(o.mfe, pnl); val give = if (mfe > 0) ((mfe - pnl) / mfe).coerceIn(0.0, 1.0) else 0.0
        val momLoss = (f.mDir == d && f.momentum == TonyMomentum.EXHAUSTION) || f.mDir == -d || (f.accel * d <= -ACCEL_LOSS && f.speed * d < 0.1)
        val prevOpp = if (d > 0) f.prevLow else f.prevHigh
        val micro = f.closed && f.body * d <= -MICRO_BODY && (p - prevOpp) * d < 0 && (f.buyShare1.isNaN() || (f.buyShare1 - 0.5) * d <= 0)
        val nearInv = (p - o.invalidation) * d <= NEAR_INV * f.atr; val total = abs(o.target.price - o.entry); val approach = total > 0 && left <= 0.25 * total && left > 0
        val vol = if (o.atr > 0) f.atr / o.atr else 1.0; val t1 = o.targets[0].dist
        val protect = mfe >= PROTECT_MFE * t1 && give >= PROTECT_GIVE && pnl > o.cost
        val fresh = ArrayList<ExitAlert>(2)
        fun alert(code: String, comm: TonyComm, title: String, why: String, ctx: Int = 0) { if (!exitSaid.add(code)) return; val a = ExitAlert(now, code, title, why); fresh += a; exitLog += a
            o.trace += "Exit Master — $title: $why"; out += tony.voice.say(now, inst.symbol, comm, title, why, d, o.id, ctx) }
        for ((k, t) in o.targets.withIndex()) if (o.mfe >= t.dist) alert("T${k + 1}", TonyComm.ALVO_ATINGIDO, "ALVO ${k + 1} ATINGIDO", "o preço tocou ${px(t.price)} (${n(t.dist)} pontos, ${n(t.r)} R); alvo em vigor ${px(o.target.price)}, stop em ${px(o.stop)}")
        if (f.closed) {
            if (momLoss && weakArmed && pnl > -risk.coerceAtLeast(0.0)) { weakArmed = false; exitSaid.remove("MOM")
                alert("MOM", TonyComm.MOMENTUM, "MOMENTUM ENFRAQUECENDO", (if (f.mDir == -d) "velocidade de ${n(abs(f.speed))} ATR por candle contra a operação" else "aceleração de ${n(f.accel * d)} ATR por candle e velocidade de ${n(f.speed * d)}") + "; resultado pelo preço ${n(pnl)}") }
            else if (!momLoss && f.mDir == d) weakArmed = true
            if (protect) alert("PROT", TonyComm.PROTEGER, "PROTEJA O LUCRO", "o melhor resultado foi ${n(mfe)} e ${TonyFmt.pct(give)} já voltou; resultado agora ${n(pnl)}. Nível que protege a entrada mais o custo: ${px(o.entry + d * o.cost)}")
            else if (give < PROTECT_GIVE / 2) exitSaid.remove("PROT")
        }
        val rec = if (f.closed && pnl > o.cost && mfe >= PROTECT_MFE * t1 && give >= MASTER_GIVE && (f.mDir == -d || (f.mDir == d && f.momentum == TonyMomentum.EXHAUSTION) || micro))
            "lucro aberto de ${n(pnl)} depois de chegar a ${n(mfe)}: ${TonyFmt.pct(give)} devolvido com " + (if (micro) "candle de ${n(abs(f.body))} ATR fechando além do candle anterior" else if (f.mDir == -d) "velocidade de ${n(abs(f.speed))} ATR por candle contra" else "momentum esgotando") else ""
        val status = when { rec.isNotEmpty() -> "SAÍDA RECOMENDADA"; protect -> "PROTEJA O LUCRO"; nearInv -> "PERTO DA INVALIDAÇÃO"; momLoss -> "MOMENTUM ENFRAQUECENDO"; approach -> "ALVO PRÓXIMO"; else -> "OPERAÇÃO SAUDÁVEL" }
        return ExitReport(o.id, momLoss, micro, nearInv, approach, vol, rrLeft, give, if (pnl > o.cost) o.entry + d * o.cost else Double.NaN, status, exitLog.toList(), fresh, rec)
    }

    // ---------------------------------------------------------------- Supreme Decision Engine
    private fun decide(tv: TonyView, f: TonyFrame?, op: TonyOp?, closed: TonyTrade?, exit: ExitReport?, setups: List<SupremeSetup>, targets: TargetReport, cores: List<CoreReading>, now: Long, took: Long, used: List<String>, miss: List<String>): SupremeDecision {
        val q = f?.quality ?: 0.0; val price = f?.price ?: Double.NaN
        fun make(a: SupremeAction, cmd: String, why: String, stop: Double = Double.NaN, inv: List<String> = emptyList(), tg: List<SupremeTarget> = targets.targets) = SupremeDecision(a, cmd, now, price, why, stop, inv, tg, used, miss, took, deadlineMicros, q)
        if (closed != null) { val invd = closed.kind == TonyExit.INVALIDATION
            val d = make(if (invd) SupremeAction.INVALIDATED else SupremeAction.EXIT, if (invd) "OPERAÇÃO INVALIDADA" else if (closed.kind == TonyExit.TARGET || closed.kind == TonyExit.USER) "OPERAÇÃO ENCERRADA" else "SAIA DA OPERAÇÃO",
                "${closed.kind.text}: ${closed.exitReason}. ${closed.resultLabel}" + (if (closed.known) ": ${n(closed.net)} depois do custo" else ""), closed.stopFinal, emptyList(), emptyList())
            sticky = d; stickyUntil = now + STICKY_MS; return d }
        if (op != null) { sticky = null; val d = op.dir
            if (op.trace.none { it.startsWith(CLASS_TAG) }) { val dirs = cores.filter { it.available && it.core in DIRECTIONAL }
                val strong = dirs.size >= 4 && dirs.count { it.dir == d } >= 4 && op.target.r >= 2.0 && cores.firstOrNull { it.core == SupremeCore.RISK }?.strength == 1.0
                op.trace += CLASS_TAG + (if (strong) "STRONG" else "NORMAL") + " — núcleos a favor: " + dirs.filter { it.dir == d }.joinToString(", ") { it.core.label }.ifEmpty { "nenhum" } + "; contra: " + dirs.filter { it.dir == -d }.joinToString(", ") { it.core.label }.ifEmpty { "nenhum" } }
            val strong = op.trace.any { it.startsWith(CLASS_TAG + "STRONG") }
            val act = if (d > 0) (if (strong) SupremeAction.STRONG_BUY else SupremeAction.BUY) else (if (strong) SupremeAction.STRONG_SELL else SupremeAction.SELL)
            val fresh = op.state == TonyOpState.RECEM_ABERTA
            val cmd = if (exit != null && (exit.momentumLoss || exit.microReversal) && !fresh) "ATENÇÃO — PERDA DE MOMENTUM" else if (fresh) "ENTRE NA ${TonyFmt.side(d)}" else "OPERAÇÃO DE ${TonyFmt.side(d)} EM ANDAMENTO"
            return make(act, cmd, op.reason + (if (exit != null && !fresh) ". Exit Master: ${exit.status.lowercase()}" else ""), op.stop,
                listOf("fechamento de candle além de ${px(op.invalidation)}", "stop em ${px(op.stop)}", "convergência virar com momentum contra", "tempo de ${op.cfg.horizon} candles")) }
        sticky?.let { if (now < stickyUntil) return SupremeDecision(it.action, it.command, it.time, price, it.justification, it.stop, it.invalidation, emptyList(), used, miss, took, deadlineMicros, q) }; sticky = null
        if (f == null) return make(SupremeAction.WAIT, "SEM LEITURA — NENHUMA ENTRADA", tv.health.ifEmpty { "sem dados suficientes para ler o mercado" })
        val s = tv.scanner?.takeIf { it.status != TonyOppStatus.DESCARTADA }; val best = setups.firstOrNull { it.valid }
        if (s != null) return make(SupremeAction.WAIT, "AGUARDE — OPORTUNIDADE EM FORMAÇÃO", "${s.label}: ${s.reason.ifEmpty { s.trigger.note }}", s.plan?.stop ?: Double.NaN, listOfNotNull(s.plan?.let { "fechamento além de ${px(it.invalidation)}" }))
        if (best != null) return make(SupremeAction.WAIT, "AGUARDE — OPORTUNIDADE EM FORMAÇÃO", "${best.label}: ${best.note}; ${best.confirmations} de ${best.checks} checagens. Nenhum playbook habilitado confirmou a entrada", best.level, listOf("preço além de ${px(best.level)}"))
        val bad = setups.firstOrNull()
        return make(SupremeAction.WAIT, "AGUARDE — SEM OPORTUNIDADE VÁLIDA", if (bad != null) "${bad.label}: ${bad.against.firstOrNull() ?: "invalidada"}" else "${f.regime.label.lowercase()}, ${f.momentum.label}: nenhum dos onze detectores viu oportunidade neste candle")
    }

    /** Memory of this layer as text (the specialists' memory is saved apart by [SpecialistDesk.save]). */
    fun save(): String = memory.save()
    fun restore(s: String): Boolean = memory.restore(s)

    companion object {
        const val ACCEL_LOSS = 0.15; const val MICRO_BODY = 0.4; const val NEAR_INV = 0.25; const val PROTECT_MFE = 0.75; const val PROTECT_GIVE = 0.4; const val MASTER_GIVE = 0.5
        const val FORM_GAP_MS = 2 * 60_000L; const val FORM_BLOCK_MS = 5 * 60_000L; const val STICKY_MS = 60_000L; const val REVIEW_EVERY = 30
        const val CLASS_TAG = "classe SUPREME: "
        val DIRECTIONAL = setOf(SupremeCore.MARKET, SupremeCore.PRICE_ACTION, SupremeCore.MOMENTUM, SupremeCore.LIQUIDITY, SupremeCore.PATTERN)
    }
}

// ---------------------------------------------------------------- Tony Memory: what was seen, what happened next, and the review

class ReviewView(val time: Long, /** Setups settled so far. */ val sample: Int, val findings: List<String>, /** Changes the review would test. NEVER applied here: each one has to go through the lab first. */ val proposals: List<String>)

/**
 * Every setup the detectors see on a closed candle is settled [HORIZON] candles later against the price that came, in ATR and
 * before any cost: this is what the opportunity was worth as a direction, not the result of an operation. The review reads
 * these counts and the journal and writes findings and PROPOSALS; it changes no parameter.
 */
class SupremeMemory {
    private class Open(val kind: Int, val cls: Int, val dir: Int, val price: Double, val atr: Double, val regime: Int, var age: Int)
    private val kn = SetupKind.entries.size; private val cn = SetupClass.entries.size; private val rn = TonyRegime.entries.size
    private val n = IntArray(kn * cn); private val sum = DoubleArray(kn * cn); private val win = IntArray(kn * cn); private val bad = IntArray(kn * cn)
    private val rN = IntArray(kn * rn); private val rSum = DoubleArray(kn * rn)
    private val open = ArrayList<Open>(); private val seen = LinkedHashSet<String>()
    var settled = 0; private set
    /** Opportunities the entry rules discarded for being late. */
    var late = 0; private set

    fun onClosed(f: TonyFrame, setups: List<SupremeSetup>, lateNow: Int) {
        val it = open.iterator()
        while (it.hasNext()) { val o = it.next(); if (++o.age < HORIZON) continue; it.remove(); val mv = (f.price - o.price) * o.dir / o.atr; val k = o.kind * cn + o.cls
            n[k]++; sum[k] += mv; if (mv > 0) win[k]++; if (mv <= -0.5) bad[k]++; rN[o.kind * rn + o.regime]++; rSum[o.kind * rn + o.regime] += mv; settled++ }
        for (s in setups) { val key = s.kind.name + "/" + s.dir + "/" + s.time; if (!seen.add(key)) continue; open += Open(s.kind.ordinal, s.cls.ordinal, s.dir, f.price, f.atr, f.regime.ordinal, 0) }
        while (seen.size > 200) seen.remove(seen.first()); late += lateNow
    }
    fun count(kind: SetupKind, cls: SetupClass) = n[kind.ordinal * cn + cls.ordinal]
    fun mean(kind: SetupKind, cls: SetupClass): Double { val k = kind.ordinal * cn + cls.ordinal; return if (n[k] == 0) Double.NaN else sum[k] / n[k] }

    fun review(journal: TonyJournal, symbol: String, cost: Double, regime: TonyRegime?): ReviewView { val br = Locale("pt", "BR"); val fs = ArrayList<String>(); val ps = ArrayList<String>()
        for (kd in SetupKind.entries) { var tn = 0; var ts = 0.0; var tw = 0; var tb = 0; for (c in 0 until cn) if (c != SetupClass.INVALID.ordinal) { val k = kd.ordinal * cn + c; tn += n[k]; ts += sum[k]; tw += win[k]; tb += bad[k] }
            if (tn < MIN) continue
            fs += String.format(br, "%s: %d vistos, %.0f%% andaram a favor em %d candles, média de %+.2f ATR (direção, antes de custo).", kd.label, tn, 100.0 * tw / tn, HORIZON, ts / tn)
            if (kd == SetupKind.BREAKOUT && tb * 3 >= tn) fs += String.format(br, "Rompimentos falsos: %d de %d voltaram 0,5 ATR ou mais contra em %d candles.", tb, tn, HORIZON)
            val inv = kd.ordinal * cn + SetupClass.INVALID.ordinal; if (n[inv] >= MIN && sum[inv] / n[inv] > ts / tn) fs += String.format(br, "%s: os casos marcados INVALID andaram melhor (%+.2f ATR) que os válidos (%+.2f): a régua de invalidação deste detector merece teste.", kd.label, sum[inv] / n[inv], ts / tn)
            if (regime != null) { val k = kd.ordinal * rn + regime.ordinal; if (rN[k] >= MIN) fs += String.format(br, "%s em %s: %d vistos, média de %+.2f ATR.", kd.label, regime.label.lowercase(), rN[k], rSum[k] / rN[k]) } }
        val ts = journal.trades.filter { it.symbol == symbol && it.known }
        if (late > 0) fs += "Entradas atrasadas recusadas até aqui: $late oportunidade(s) descartadas porque o movimento já tinha andado."
        val quick = ts.count { (it.kind == TonyExit.PROTECTIVE || it.kind == TonyExit.INVALIDATION) && it.bars <= 2 }
        if (ts.size >= 8) fs += String.format(br, "Operações paradas em até 2 candles: %d de %d (entrada no ponto errado ou tarde).", quick, ts.size)
        val groups = ts.groupBy { it.play to it.regime }.filter { it.value.size >= 5 }.map { (k, v) -> Triple(k, v.size, v.map { it.gross - cost }.average()) }
        groups.minByOrNull { it.third }?.takeIf { it.third < 0 }?.let { (k, m, e) -> fs += String.format(br, "Condição que mais antecede operação ruim: %s em %s, %d operações, %+.2f por operação.", k.first.label, k.second.label.lowercase(), m, e)
            ps += String.format(br, "Testar no laboratório: desabilitar %s em %s (neste aparelho: %d operações, %+.2f por operação).", k.first.label, k.second.label.lowercase(), m, e) }
        groups.maxByOrNull { it.third }?.takeIf { it.third > 0 }?.let { (k, m, e) -> fs += String.format(br, "Melhor condição neste aparelho: %s em %s, %d operações, %+.2f por operação.", k.first.label, k.second.label.lowercase(), m, e) }
        if (ts.size >= 8 && quick * 2 >= ts.size) ps += "Testar no laboratório: exigir 1 candle de confirmação antes da entrada (metade das operações parou em até 2 candles)."
        if (fs.isEmpty()) fs += "Ainda sem amostra: a revisão precisa de pelo menos $MIN setups liquidados por detector ou 8 operações encerradas."
        if (ps.isNotEmpty()) ps += "Nenhuma dessas mudanças é aplicada sozinha: parâmetros só mudam depois de teste histórico no laboratório e de uma nova versão."
        return ReviewView(System.currentTimeMillis(), settled, fs, ps) }

    fun save(): String = listOf("SUPMEM1", settled, late, n.joinToString(","), sum.joinToString(",") { String.format(Locale.US, "%.4f", it) }, win.joinToString(","), bad.joinToString(","), rN.joinToString(","), rSum.joinToString(",") { String.format(Locale.US, "%.4f", it) }).joinToString("|")
    fun restore(s: String): Boolean = runCatching { val p = s.split('|'); if (p.size != 9 || p[0] != "SUPMEM1") return false
        val a = p[3].split(',').map { it.toInt() }; val b = p[4].split(',').map { it.toDouble() }; val c = p[5].split(',').map { it.toInt() }; val d = p[6].split(',').map { it.toInt() }; val e = p[7].split(',').map { it.toInt() }; val g = p[8].split(',').map { it.toDouble() }
        if (a.size != n.size || b.size != n.size || c.size != n.size || d.size != n.size || e.size != rN.size || g.size != rN.size) return false
        settled = p[1].toInt(); late = p[2].toInt(); for (k in n.indices) { n[k] = a[k]; sum[k] = b[k]; win[k] = c[k]; bad[k] = d[k] }; for (k in rN.indices) { rN[k] = e[k]; rSum[k] = g[k] }; open.clear(); seen.clear(); true }.getOrDefault(false)
    companion object { const val HORIZON = 5; const val MIN = 20 }
}

// ---------------------------------------------------------------- Market Intelligence Center

class MarketEvent(val time: Long, val type: String, val text: String)

class MarketReport(val symbol: String, val connected: Boolean, val stale: Boolean, val ageMs: Long, val candles: Int, /** Minutes missing inside the candle history held. */ val gaps: Int,
                   /** Seconds between the clock and the open of the last candle (a forming candle older than two minutes means prices and clock are out of step). */ val candleAgeSec: Long,
                   val spread: Double, val spreadMean: Double, val spreadMax: Double, val spreadLimit: Double, val anomalies: List<String>, /** Share of the checks that passed, 0..1. */ val quality: Double,
                   val events: List<MarketEvent>, /** Contract facts of the instrument, as configured. */ val contract: String) {
    val ok get() = connected && !stale && anomalies.isEmpty() && gaps == 0
}

/**
 * Watches the data itself: connection, staleness, gaps in the M1 history, clock against candle, spread and price anomalies, and
 * keeps a log of what changed. It reports what the host measured; a source is "connected" only when the host says its feed is alive.
 */
class MarketCenter(val inst: Instrument) {
    private val log = ArrayDeque<MarketEvent>(); private var wasConn = true; private var wasStale = false; private var lastGaps = 0; private var lastAnom = ""; private var wasWide = false
    private var spSum = 0.0; private var spN = 0; private var spMax = Double.NaN; private var first = true
    private fun ev(now: Long, type: String, text: String) { log.addLast(MarketEvent(now, type, text)); while (log.size > 80) log.removeFirst() }

    fun update(candles: List<Candle>, health: TonyHealth, spread: Double, now: Long): MarketReport {
        if (first) { first = false; ev(now, "INÍCIO", "monitoramento de ${inst.symbol} iniciado") }
        var gaps = 0; val anomalies = ArrayList<String>(2); val m = candles.size
        for (k in max(1, m - 300) until m) { val dt = candles[k].openTime - candles[k - 1].openTime; if (dt > 60_000L) gaps += ((dt / 60_000L) - 1).toInt() else if (dt <= 0) anomalies += "candles fora de ordem em ${java.time.Instant.ofEpochMilli(candles[k].openTime)}" }
        if (m >= 16) { var tr = 0.0; for (k in m - 15 until m - 1) tr += max(candles[k].high - candles[k].low, abs(candles[k].close - candles[k - 1].close)); val atr = tr / 14; val l = candles[m - 1]; val pv = candles[m - 2]
            if (atr > 0 && abs(l.close - pv.close) > 6 * atr) anomalies += "salto de ${TonyFmt.n(abs(l.close - pv.close) / atr, 1)} ATR em um candle"
            if (!(l.close > 0) || l.high < max(l.open, l.close) || l.low > min(l.open, l.close)) anomalies += "candle inconsistente (máxima, mínima ou preço inválido)"
            var flat = 0; for (k in m - 1 downTo max(0, m - 6)) if (candles[k].high == candles[k].low) flat++ else break
            if (flat >= 5) anomalies += "$flat candles seguidos sem variação: cotação possivelmente congelada" }
        val age = if (m == 0) -1L else (now - candles[m - 1].openTime) / 1000
        if (age > 180) anomalies += "último candle aberto há $age s: preço e relógio fora de sincronia"
        if (!spread.isNaN() && spread >= 0) { spSum += spread; spN++; spMax = if (spMax.isNaN()) spread else max(spMax, spread) }
        val wide = !spread.isNaN() && spread > inst.maxSpread
        if (health.connected != wasConn) { ev(now, if (health.connected) "RECONECTADO" else "CONEXÃO PERDIDA", if (health.connected) "a fonte voltou a entregar dados" else "a fonte parou de responder; reconexão automática em andamento"); wasConn = health.connected }
        if (health.stale != wasStale) { ev(now, if (health.stale) "DADOS ATRASADOS" else "DADOS EM DIA", if (health.stale) "última atualização há ${health.ageMs / 1000} s" else "atualizações voltaram ao normal"); wasStale = health.stale }
        if (gaps != lastGaps) { if (gaps > lastGaps) ev(now, "LACUNA", "$gaps minuto(s) faltando no histórico M1 em memória"); lastGaps = gaps }
        val an = anomalies.joinToString("; "); val anKey = an.replace(Regex("[0-9.,]+"), "#") // the same anomaly with a different number is still the same event
        if (anKey != lastAnom) { if (an.isNotEmpty()) ev(now, "ANOMALIA", an); lastAnom = anKey }
        if (wide != wasWide) { ev(now, if (wide) "SPREAD ELEVADO" else "SPREAD NORMAL", "spread de ${TonyFmt.n(spread, 2)} (limite ${TonyFmt.n(inst.maxSpread, 2)})"); wasWide = wide }
        var ok = 0; var of = 0
        fun q(b: Boolean) { of++; if (b) ok++ }
        q(health.connected); q(!health.stale); q(gaps == 0); q(anomalies.isEmpty()); q(m >= ScalpDesk.MIN_CANDLES); if (!spread.isNaN()) q(!wide)
        return MarketReport(inst.symbol, health.connected, health.stale, health.ageMs, m, gaps, age, spread, if (spN == 0) Double.NaN else spSum / spN, spMax, inst.maxSpread, anomalies, ok.toDouble() / of, log.toList(),
            "contrato de ${TonyFmt.n(inst.contractSize, 0)} unidade(s) por lote, lote mínimo ${TonyFmt.n(inst.minLot, 2)}, custo padrão de ida e volta ${TonyFmt.n(inst.defaultCost, 2)} por unidade" + (if (inst.market == Market.METAL) "; cotação, spread e contrato do ouro variam por corretora: confira na sua" else ""))
    }
}
