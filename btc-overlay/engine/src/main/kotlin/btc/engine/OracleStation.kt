package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Class of the opportunity the SUPREME SCALPING engine sees right now. */
enum class Opportunity(val label: String) { NONE("SEM OPORTUNIDADE"), EARLY("OPORTUNIDADE INICIAL"), ACTIVE("OPORTUNIDADE ATIVA"), HIGH("OPORTUNIDADE DE ALTA QUALIDADE"), INVALID("OPORTUNIDADE INVÁLIDA") }

/** Something the continuous scan found on the chart: [dir] its side (0 = no side), [fact] the observed number, [forming] = read on the candle still open. */
class ScalpEvent(val name: String, val dir: Int, val fact: String, val forming: Boolean)

/** The thirteen detectors of the continuous scan. Each is one written rule over real candles; none is a signal by itself. */
object ScalpEvents {
    private fun n1(x: Double) = String.format(java.util.Locale("pt", "BR"), "%.1f", x)
    fun detect(f: Features, i: Int, forming: Boolean, v: OracleView?, rev: ReversalRead?): List<ScalpEvent> {
        val e = ArrayList<ScalpEvent>(); if (i < 30) return e; val a = f.atr[i]; if (a.isNaN() || a <= 0) return e
        val s = f.s; val c = f.close; fun add(n: String, d: Int, fact: String) { e += ScalpEvent(n, d, fact, forming) }
        if (v != null && v.forming != 0) add("Entrada antecipada", v.forming, "leitura mantida há ${v.heldSeconds}s de ${v.needSeconds}s")
        val body = (c[i] - s.o[i]) / a; val m0 = f.macdHist[i]; val m1 = f.macdHist[i - 1]; val m2 = f.macdHist[i - 2]
        if (abs(body) >= 0.6 && (m0 - m1) * body > 0 && (m1 - m2) * body > 0) add("Aceleração do momentum", if (body > 0) 1 else -1, "corpo de ${n1(abs(body))} ATR com o MACD acelerando há 2 velas")
        val sl = (f.ema20[i] - f.ema20[i - 5]) / a; if (abs(sl) >= 0.3 && (c[i] - f.ema20[i]) * sl > 0) add("Microtendência", if (sl > 0) 1 else -1, "média de 20 andou ${n1(abs(sl))} ATR em 5 velas e o preço está do mesmo lado")
        if (rev != null && rev.stage != ReversalStage.NONE) add("Reversão", rev.dir, "${rev.stage.label.lowercase()}: ${rev.count} grupos de evidência contra a ${if (rev.trend > 0) "alta" else "baixa"}")
        val sh = f.swingHigh[i]; val sw = f.swingLow[i]
        if (!sh.isNaN() && c[i] > sh && c[i - 1] <= sh) add("Rompimento", 1, "fechou acima do último topo confirmado") else if (!sw.isNaN() && c[i] < sw && c[i - 1] >= sw) add("Rompimento", -1, "fechou abaixo do último fundo confirmado")
        val tr = if (f.ema20[i] > f.ema50[i]) 1 else -1; var far = 0.0; for (k in i - 5 until i) far = max(far, (c[k] - f.ema20[k]) * tr / a)
        if (far >= 1.0 && abs(c[i] - f.ema20[i]) <= 0.3 * a) add("Pullback", tr, "voltou à média de 20 depois de se afastar ${n1(far)} ATR a favor da tendência")
        if (f.fakeout[i] != 0) add("Rompimento falho", f.fakeout[i], "passou do extremo anterior e fechou de volta")
        if (!sh.isNaN() && s.h[i] - sh >= 0.15 * a && c[i] < sh && f.relVol[i] >= 1.3) add("Varredura de liquidez", -1, "pavio ${n1((s.h[i] - sh) / a)} ATR acima do topo, fechou abaixo, volume ${n1(f.relVol[i])}×")
        else if (!sw.isNaN() && sw - s.l[i] >= 0.15 * a && c[i] > sw && f.relVol[i] >= 1.3) add("Varredura de liquidez", 1, "pavio ${n1((sw - s.l[i]) / a)} ATR abaixo do fundo, fechou acima, volume ${n1(f.relVol[i])}×")
        val rsi = f.rsi[i]; val st = (c[i] - f.ema20[i]) / a
        if (!rsi.isNaN() && (rsi >= 75 || st >= 3.0)) add("Exaustão do preço", -1, "RSI ${rsi.roundToInt()}, ${n1(st)} ATR acima da média") else if (!rsi.isNaN() && (rsi <= 25 || st <= -3.0)) add("Exaustão do preço", 1, "RSI ${rsi.roundToInt()}, ${n1(-st)} ATR abaixo da média")
        val pa = f.atr[i - 1]; if (!pa.isNaN() && pa > 0 && s.h[i] - s.l[i] >= 1.8 * pa) add("Expansão de volatilidade", 0, "vela de ${n1((s.h[i] - s.l[i]) / pa)} ATR")
        if (f.relVol[i] >= 2.5) add("Anomalia de volume", if (body > 0) 1 else if (body < 0) -1 else 0, "volume ${n1(f.relVol[i])}× a média")
        if (f.structure[i] != 0 && f.structure[i] == tr && (c[i] - c[i - 1]) * tr > 0 && (c[i - 1] - c[i - 2]) * tr > 0) add("Continuação direcional", tr, "estrutura e médias do mesmo lado, 2 velas seguidas a favor")
        add("Estrutura de curto prazo", f.structure[i], if (f.structure[i] > 0) "topos e fundos ascendentes" else if (f.structure[i] < 0) "topos e fundos descendentes" else "sem sequência definida de topos e fundos")
        return e
    }
}

/** Reliability of the candles in use. Grade 2 = good, 1 = usable with a warning, 0 = forecasts suspended. */
class DataReport(val grade: Int, val problems: List<String>) { val label get() = when (grade) { 2 -> "BOA"; 1 -> "REGULAR"; else -> "INSUFICIENTE" } }
object DataQuality {
    fun check(c: List<Candle>, closed: Boolean, now: Long, connected: Boolean, stale: Boolean, latencyMs: Long, need: Int = NcFeatures.WINDOW + 2): DataReport {
        val p = ArrayList<String>(); var g = 2
        if (!connected) { p += "sem conexão com a fonte de preços"; g = 0 }
        if (stale) { p += "dados atrasados: a fonte parou de enviar"; g = 0 }
        if (c.size < need) { p += "histórico insuficiente: ${c.size} de $need velas"; g = 0 }
        val from = max(1, c.size - NcFeatures.WINDOW - 2); var gaps = 0; var bad = 0; var flat = 0
        for (i in from until c.size) { val k = c[i]; if (k.openTime - c[i - 1].openTime != 60_000L) gaps++
            if (!(k.high >= max(k.open, k.close) && k.low <= min(k.open, k.close) && k.low > 0) || k.open.isNaN() || k.close.isNaN()) bad++; if (k.high == k.low) flat++ }
        if (gaps > 0) { p += "$gaps lacuna(s) nas últimas velas"; g = 0 }
        if (bad > 0) { p += "$bad vela(s) com OHLC inconsistente"; g = 0 }
        if (flat > NcFeatures.WINDOW / 3) { p += "$flat velas sem negociação: mercado parado ou fonte sem liquidez"; g = min(g, 1) }
        if (c.isNotEmpty()) { val age = now - c.last().openTime; if (age > 150_000L || age < -5_000L) { p += "relógio fora de sincronia com a fonte (${age / 1000}s)"; g = 0 } }
        if (latencyMs > 2500) { p += "latência de $latencyMs ms"; g = min(g, 1) }
        return DataReport(g, p)
    }
}

/** Bands of the reversal score. The score counts evidence groups; it is not a chance. */
object ReversalScore { fun band(s: Int) = if (s >= 85) "evidência muito elevada" else if (s >= 70) "forte evidência" else if (s >= 50) "reversão em desenvolvimento" else if (s >= 30) "atenção" else "reversão pouco provável" }

/** The operational message in force, with everything a signal must carry. Prices are the reference source's. */
class SupremeSignal(val time: Long, val symbol: String, val action: String, val dir: Int, val price: Double, val score: Int, val reason: String, val stop: Double, val targets: List<TargetLevel>, val timeText: String, val invalidation: String)

/** State of the forecast-guided scalp for the screen: the open operation (dir 0 = none), its result so far and the session's record. */
class GuidedView(val dir: Int, val entry: Double, val entryTime: Long, val bars: Int, val pnl: Double, val ops: Int, val wins: Int, val net: Double, val lastWhy: String, val edge: Double, val need: Double, val rule: Int, val minAtr: Double,
                 /** Chance of the long model for the upper barrier (NaN = the rule has no long model), the distance from one half it must reach, and the maximum hold in candles. */
                 val long: Double, val longNeed: Double, val maxBars: Int)

/**
 * The rule of the forecast-guided scalp, as measured in the next-candle lab (report, sections 9 and 11). [need] = distance of the
 * next-candle chance from one half that opens an operation; [rule] = exit: 0 the forecast turns, 1 an opposite forecast of moderate
 * confidence, 2 the forecast AND the long model turn; [confirm] = the long model that must point the same side by at least [confirmNeed].
 */
class GuideRule(val need: Double, val rule: Int, val minAtr: Double, val maxBars: Int, val confirm: NcTrees? = null, val confirmNeed: Double = 0.0)

/**
 * FORECAST-GUIDED SCALP. When a candle closes and the forecast of the next one is strong enough (and the long model agrees, when the
 * rule has one), it enters at the open of that candle; at every close it applies the exit of the rule; it leaves at the close, at most
 * [GuideRule.maxBars] candles later. One operation at a time, one [cost] per operation. It only reads closed candles.
 */
class GuidedScalp(private val pack: NcPack, val rule: GuideRule, var cost: Double) {
    private var dir = 0; private var entry = 0.0; private var entryTime = 0L; private var bars = 0; private var lastDone = Long.MIN_VALUE
    private var ops = 0; private var wins = 0; private var net = 0.0; private var lastWhy = ""; private var edge = 0.0; private var long = Double.NaN
    private val out = ArrayList<OracleTrade>()
    /** 1 = an operation was opened at this close, -1 = one was closed, 0 = nothing changed. */
    var event = 0; private set
    /** [c] closed candles only, the last one just closed; [f] the forecast of the candle that opens next (null = no forecast: an open operation is closed). */
    fun onClose(c: List<Candle>, f: NcForecast?, level: OracleLevel) { val k = c.last(); event = 0; if (k.openTime <= lastDone) return
        val gap = lastDone != Long.MIN_VALUE && k.openTime - lastDone != 60_000L; lastDone = k.openTime
        val p = if (f == null) Double.NaN else f.up / (f.up + f.down); val side = if (p.isNaN()) 0 else if (p > 0.5) 1 else -1; edge = if (p.isNaN()) 0.0 else abs(p - 0.5)
        long = if (f == null || rule.confirm == null || f.x.isEmpty()) Double.NaN else rule.confirm.p(f.x)
        if (dir != 0) { bars++; val flipA = side != dir; val flipB = long.isNaN() || (long - 0.5) * dir < 0
            val leave = when { f == null || gap -> "SEM PREVISÃO"; bars >= rule.maxBars -> "TEMPO"; rule.rule == 0 && flipA -> "PREVISAO"; rule.rule == 1 && flipA && edge >= pack.confMid -> "PREVISAO"; rule.rule == 2 && flipA && flipB -> "PREVISAO"; else -> "" }
            if (leave.isNotEmpty()) { val n = dir * (k.close - entry) - cost; ops++; if (n > 0) wins++; net += n; lastWhy = leave
                out += OracleTrade(dir, entryTime, k.openTime + 60_000L, entry, k.close, n, bars, leave, 0, level, "GUIADO"); dir = 0; event = -1 } }
        val agrees = rule.confirm == null || (!long.isNaN() && (long - 0.5) * side > 0 && abs(long - 0.5) >= rule.confirmNeed)
        if (dir == 0 && event == 0 && f != null && pack.trained && edge >= rule.need && agrees && NcFeatures.atr(c, c.size - 1) >= rule.minAtr) { dir = side; entry = k.close; entryTime = k.openTime + 60_000L; bars = 0; event = 1 } }
    fun view(price: Double) = GuidedView(dir, entry, entryTime, bars, if (dir == 0) 0.0 else dir * (price - entry), ops, wins, net, lastWhy, edge, rule.need, rule.rule, rule.minAtr, long, rule.confirmNeed, rule.maxBars)
    fun drain(): List<OracleTrade> { val l = out.toList(); out.clear(); return l }
}

class StationView(val symbol: String, val source: String, val time: Long, val price: Double, val forming: Boolean, val quality: DataReport, val scalp: OracleView?, val opportunity: Opportunity, val signal: SupremeSignal,
                  val events: List<ScalpEvent>, val reversalScore: Int, val reversalBand: String, val next: NcForecast?, val nextNote: String, val candles: List<Candle>, val latencyMs: Long,
                  /** The forecast-guided scalp; null when the classic engine is the one in use. */
                  val guided: GuidedView? = null)

/**
 * One asset of the standalone Oráculo: the continuous scalping brain ([OracleDesk] with the 4.0 intelligence layer and the event scan)
 * and the next-candle brain ([NextCandle]) over the same candles. The two keep separate state, history and statistics.
 */
class OracleStation(val inst: Instrument, val source: String, pack: NcPack, level: OracleLevel = OracleLevel.AGRESSIVO, private val cfg: EngineConfig = EngineConfig(),
                    /** The rule of the forecast-guided scalp, from the lab; null = the pack has none and only the classic engine runs. */
                    guide: GuideRule? = null, clock: () -> Long = System::currentTimeMillis) {
    val guided: GuidedScalp? = guide?.takeIf { pack.trained }?.let { GuidedScalp(pack, it, 0.0) }
    /** True = the operational message comes from the forecast-guided scalp; false = from the classic Oráculo desk. Both keep running and recording. */
    var useGuided = guided != null
    private var gAt = 0L; private var gExitAt = 0L
    private val sp = ScalpProfile.AGRESSIVO
    private val desk = ScalpDesk(inst, cfg, ScalpProfiles.config(sp, ScalpProfiles.defaults(sp)))
    val oracle = OracleDesk(inst, level, clock) { cfg }
    val next = NextCandle(pack)
    private var warmed = false; private var exitAt = 0L; private var exitStop = false; private var entryAt = 0L; private var lastOp: OracleOp? = null
    var view: StationView? = null; private set

    fun update(candles: List<Candle>, closed: Boolean, now: Long, connected: Boolean, stale: Boolean, latencyMs: Long): Pair<StationView, List<OracleMessage>> {
        val q = DataQuality.check(candles, closed, now, connected, stale, latencyMs); val px = candles.lastOrNull()?.close ?: Double.NaN
        if (!warmed && candles.size > NcFeatures.WINDOW + 2) { warmed = true; runCatching { next.warm(candles.subList(0, candles.size - 1)) } }
        var ov: OracleView? = null; var said: List<OracleMessage> = emptyList(); var events: List<ScalpEvent> = emptyList(); var f: Features? = null
        if (candles.size >= ScalpDesk.MIN_CANDLES) runCatching {
            val up = desk.update(candles, closed, stale = q.grade == 0, problems = q.problems, nowMs = now, priceMs = now); f = up.features
            val r = oracle.update(up.signal, up.panel, up.features, OracleInput(closed, now, feedLatencyMs = latencyMs, high = candles.last().high.takeIf { !closed } ?: Double.NaN, low = candles.last().low.takeIf { !closed } ?: Double.NaN)); ov = r.first; said = r.second }
        val v = ov; val rev = v?.intel?.reversal
        f?.let { ff -> runCatching { events = ScalpEvents.detect(ff, ff.n - 1, !closed, v, rev) } }
        val nc = if (q.grade == 0) null else runCatching { next.update(candles, closed, now) }.getOrNull()
        val note = if (q.grade == 0) "Previsão suspensa: " + q.problems.joinToString("; ") else if (nc == null) "Aguardando ${NcFeatures.WINDOW + 2} velas" else nc.note
        // ---- the forecast-guided scalp reads each closed candle once ----
        val g = guided; if (g != null && candles.size > NcFeatures.WINDOW + 2) runCatching { val done = if (closed) candles else candles.subList(0, candles.size - 1)
            val fc = if (q.grade == 0) null else if (closed) nc else next.forecast(done, done.size - 1, 1.0, done.last().openTime + 60_000L, now, NcStage.FINAL)
            g.cost = oracle.cost; g.onClose(done, fc, oracle.level); if (g.event > 0) gAt = now else if (g.event < 0) gExitAt = now }
        val gv = g?.view(px)
        // ---- the operational message ----
        val o = v?.op; if (o != null && o !== lastOp && o.time != lastOp?.time) entryAt = now
        if (o == null && lastOp != null) { exitAt = now; exitStop = said.any { it.state == OracleState.INVALIDADA } }; lastOp = o
        val x = v?.intel; val dir = o?.dir ?: v?.forming ?: 0; val t1 = x?.targets?.firstOrNull(); val score = x?.scores?.opportunity ?: 0
        val revAgainst = rev != null && o != null && rev.dir == -o.dir && rev.stage.ordinal >= ReversalStage.DEVELOPING.ordinal
        val action = when {
            q.grade == 0 -> "AGUARDAR"
            o != null && now - entryAt < 20_000 -> if (o.dir > 0) "ENTRAR NA COMPRA" else "ENTRAR NA VENDA"
            o != null && revAgainst -> "POSSÍVEL REVERSÃO"
            o != null && t1 != null && v.opPnl >= t1.dist -> "PROTEGER RESULTADO"
            o != null && v.momentum == "FORTE" -> "MOMENTUM FORTE"
            o != null -> if (o.dir > 0) "MANTER A COMPRA" else "MANTER A VENDA"
            now - exitAt < 30_000 -> if (exitStop) "OPERAÇÃO INVALIDADA" else "SAIR DA OPERAÇÃO"
            else -> "AGUARDAR" }
        val opp = when {
            v == null || q.grade == 0 -> Opportunity.NONE
            v.state == OracleState.INVALIDADA || v.state == OracleState.BLOQUEADA || now - exitAt < 30_000 && exitStop -> Opportunity.INVALID
            (o != null || x?.signal == SignalStage.STRONG) && score >= HIGH_SCORE && !revAgainst -> Opportunity.HIGH
            o != null || x?.signal == SignalStage.STRONG || x?.signal == SignalStage.CONFIRMED -> Opportunity.ACTIVE
            x?.signal == SignalStage.EARLY || x?.signal == SignalStage.DEVELOPING -> Opportunity.EARLY
            else -> Opportunity.NONE }
        val t2 = x?.targets?.getOrNull(1)?.time
        val sig = SupremeSignal(now, inst.symbol, action, dir, px, score, v?.commandMessage?.text ?: v?.headline?.text ?: (if (q.grade == 0) q.problems.joinToString("; ") else "analisando"),
            o?.stop ?: x?.scenarios?.firstOrNull()?.invalidation ?: Double.NaN, x?.targets ?: emptyList(), if (t2 != null) "${t2.fast} a ${t2.slow} min (provável ${t2.likely})" else "não medido",
            if (o != null) "preço no stop, leitura virar contra ou alvo não alcançado no tempo do motor" else if (dir != 0) "a leitura perder o lado antes da confirmação" else "—")
        val rs = rev?.score ?: 0
        if (useGuided && gv != null && g != null) { val fcall = nc
            val ga = when { q.grade == 0 -> "AGUARDAR"; gv.dir != 0 && now - gAt < 20_000 -> if (gv.dir > 0) "ENTRAR NA COMPRA" else "ENTRAR NA VENDA"
                gv.dir != 0 && fcall != null && fcall.call == -gv.dir && fcall.stage != NcStage.EARLY -> "POSSÍVEL REVERSÃO"
                gv.dir != 0 -> if (gv.dir > 0) "MANTER A COMPRA" else "MANTER A VENDA"; now - gExitAt < 30_000 && gExitAt > 0 -> "SAIR DA OPERAÇÃO"; else -> "AGUARDAR" }
            val pct = { e: Double -> String.format(java.util.Locale("pt", "BR"), "%.1f%%", 100 * (0.5 + e)) }
            val why = when { q.grade == 0 -> q.problems.joinToString("; ")
                gv.dir != 0 -> "Previsão de ${if (gv.dir > 0) "compra" else "venda"} forte na entrada. Fica enquanto ${when (gv.rule) { 0 -> "a previsão da vela seguinte mantiver o lado"; 1 -> "a previsão não virar com confiança moderada"; else -> "pelo menos um dos dois modelos mantiver o lado" }}; ${gv.bars} de ${gv.maxBars} velas."
                now - gExitAt < 30_000 && gExitAt > 0 -> if (gv.lastWhy == "TEMPO") "Limite de ${gv.maxBars} velas." else if (gv.lastWhy == "PREVISAO") (if (gv.rule == 2) "Os dois modelos viraram de lado." else "A previsão da vela seguinte virou de lado.") else "Sem previsão confiável: operação encerrada."
                else -> "Previsão em ${pct(gv.edge)} para o lado mais provável; a entrada exige ${pct(gv.need)}" + (if (!gv.long.isNaN()) "; modelo longo em ${pct(abs(gv.long - 0.5))}, exige ${pct(gv.longNeed)} no mesmo lado" else "") + (if (gv.minAtr > 0) " e ATR de pelo menos ${String.format(java.util.Locale.US, "%.2f", gv.minAtr)}" else "") + "." }
            val gs = SupremeSignal(now, inst.symbol, ga, gv.dir, px, (100 * (gv.edge / gv.need).coerceIn(0.0, 1.0)).toInt(), why, Double.NaN, emptyList(), "até a previsão virar, no máximo ${gv.maxBars} min",
                if (gv.dir != 0) (if (gv.rule == 2) "os dois modelos virarem de lado" else "a previsão da vela seguinte virar de lado") else "—")
            val gopp = if (q.grade == 0) Opportunity.NONE else if (gv.dir != 0) (if (fcall != null && fcall.call == -gv.dir) Opportunity.INVALID else Opportunity.ACTIVE) else if (gv.edge >= gv.need * 0.8) Opportunity.EARLY else Opportunity.NONE
            val sv = StationView(inst.symbol, source, now, px, !closed, q, v, gopp, gs, events, rs, ReversalScore.band(rs), nc, note, candles.takeLast(90), latencyMs, gv); view = sv
            return sv to said }
        val sv = StationView(inst.symbol, source, now, px, !closed, q, v, opp, sig, events, rs, ReversalScore.band(rs), nc, note, candles.takeLast(90), latencyMs); view = sv
        return sv to said
    }
    /** Closed virtual operations of the engine in use (the other engine's are discarded so the history stays one engine's at a time). */
    fun drainTrades(): List<OracleTrade> { val a = oracle.drainTrades(); val b = guided?.drain() ?: emptyList(); return if (useGuided) b else a }
    companion object {
        /** Opportunity score from which an opportunity is called HIGH QUALITY: the cut of the top band of real operations in the 4.0 lab's validation. */
        const val HIGH_SCORE = 68
    }
}
