package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * TRADER TONY — the decision modules that read the frame: consensus ("super brain"), opportunity discovery,
 * entry precision and price targets. All of it is arithmetic on the frame and on tables measured by the lab
 * ([TonyModel], generated into [TonyStats]). A frequency shown to the user is always a count of the past with
 * its number of cases; where there is no table the field is null and the text says so.
 */

/**
 * CONTINUO exists at the user's request for entries all the time: with no operation open it takes the side of Tony's office of 500
 * scalpers ([TonyOffice]) on every closed candle, fixed 2 ATR target, 1 ATR stop, 30 candles. Measured in docs/office-lab.md
 * (about 300 entries a day, a loss of about the cost per operation); it has no row in [TonyStats].
 */
enum class TonyProfile(val label: String, val statsKey: String) { MODERADO("Moderado", "MODERADO"), AGRESSIVO("Agressivo", "AGRESSIVO"), CONTINUO("Contínuo", "ESCRITORIO") }

/**
 * Every threshold of one profile, in one value: the generated defaults live in [TonyStats] and [of] reads them, so the behaviour
 * of a release can be audited and restored. An operation keeps the configuration it was opened with.
 */
data class TonyConfig(
    val profile: TonyProfile,
    /** Playbooks this profile may enter on; the lab enables them on the selection period. */ val playbooks: Set<TonyPlaybook>,
    /** Lowest quality score (0..1, not a probability) of an entry. */ val minScore: Double,
    /** Weighted groups the entry's side must lead by, and the largest share of the active weight that may stand against it. */ val minLead: Double, val maxContra: Double,
    /** Lowest reward to risk of target 1 and of the main target. */ val minR1: Double, val minR2: Double,
    /** Target 1 must be at least this many times the round-trip cost away. */ val costMult: Double,
    /** Entry forbidden when the move already covered this share of the way from its start to the main target. */ val lateShare: Double,
    /** A trigger candle with a range above this many ATR is not chased. */ val extAtr: Double,
    /** Distance from the EMA 9, in ATR, above which a with-move entry risks an immediate pullback. */ val stretchMax: Double,
    /** Stop distance limits in ATR and the buffer beyond the structural level. */ val minStopAtr: Double, val maxStopAtr: Double, val stopBuffer: Double,
    /** Candles after which an operation is closed by time; chosen on the selection period. */ val horizon: Int,
    /** After target 1 the stop moves to the entry plus the cost. */ val protectAtT1: Boolean,
    /** Close a flat operation after half the horizon when momentum is no longer in its favour. */ val costExit: Boolean,
    /** Closed candles a candidate must survive before the entry (0 = enter on the trigger candle). */ val confirmBars: Int,
    /** Consecutive closed candles of weakening that close the operation. */ val exitConfirmBars: Int,
    /** After a loss, candles without a new entry on the same side; and the losing streak from which only CONFIRMED entries are taken (0 = off). Both set by the lab only where the selection data showed the need. */ val cooldownBars: Int, val lossStreakLimit: Int,
    /** EARLY entries allowed; entries inside the forming candle allowed (only when the lab validated them); seconds an intrabar trigger must hold. */ val allowEarly: Boolean, val intrabarEntries: Boolean, val holdSeconds: Int,
    /** May enter in the INSTÁVEL regime (with a higher score). */ val allowUnstable: Boolean,
    /** Tony básico: convergence-only entries with a fixed 2 ATR target and 1 ATR stop. */ val basic: Boolean = false,
    /** Module switches for the lab's ablations; all true in the app. [fixedTargets] replaces the measured targets by 2 ATR / 1 ATR. */ val useConsensus: Boolean = true, val usePrecision: Boolean = true, val useManagement: Boolean = true, val fixedTargets: Boolean = false,
    /** Weight of the minds' cluster and of each external evidence in the consensus. 0 = listed in the trace only: neither was measured by the lab. */ val mindsWeight: Double = 0.0, val evidenceWeight: Double = 0.0,
    /** Time budget of one module in microseconds (0 = no time rule). */ val moduleBudgetMicros: Long = 20_000,
) {
    /** One line of text; [parse] reads it back. */
    fun save(): String = listOf(profile.name, playbooks.joinToString(",") { it.name }, minScore, minLead, maxContra, minR1, minR2, costMult, lateShare, extAtr, stretchMax, minStopAtr, maxStopAtr, stopBuffer, horizon, protectAtT1, costExit, confirmBars,
        exitConfirmBars, cooldownBars, lossStreakLimit, allowEarly, intrabarEntries, holdSeconds, allowUnstable, basic, useConsensus, usePrecision, useManagement, fixedTargets, mindsWeight, evidenceWeight, moduleBudgetMicros).joinToString(";")

    companion object {
        fun parse(s: String): TonyConfig? = runCatching { val p = s.split(';'); if (p.size != 33) return null
            TonyConfig(TonyProfile.valueOf(p[0]), if (p[1].isEmpty()) emptySet() else p[1].split(',').map { TonyPlaybook.valueOf(it) }.toSet(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[6].toDouble(), p[7].toDouble(), p[8].toDouble(), p[9].toDouble(), p[10].toDouble(),
                p[11].toDouble(), p[12].toDouble(), p[13].toDouble(), p[14].toInt(), p[15].toBoolean(), p[16].toBoolean(), p[17].toInt(), p[18].toInt(), p[19].toInt(), p[20].toInt(), p[21].toBoolean(), p[22].toBoolean(), p[23].toInt(), p[24].toBoolean(), p[25].toBoolean(),
                p[26].toBoolean(), p[27].toBoolean(), p[28].toBoolean(), p[29].toBoolean(), p[30].toDouble(), p[31].toDouble(), p[32].toLong()) }.getOrNull()

        private val ALL = setOf(TonyPlaybook.CONTINUACAO, TonyPlaybook.ROMPIMENTO, TonyPlaybook.REJEICAO, TonyPlaybook.ACELERACAO, TonyPlaybook.REVERSAO, TonyPlaybook.ARMADILHA)
        /**
         * The design of each profile BEFORE the lab: what "Moderado" and "Agressivo" mean, written as numbers. The lab starts from here
         * and chooses, on the selection period only, the playbooks, the score, the lead and the horizon.
         */
        fun base(profile: TonyProfile): TonyConfig = if (profile == TonyProfile.MODERADO)
            TonyConfig(profile, ALL - TonyPlaybook.ACELERACAO, 0.60, 3.0, 0.30, 1.0, 1.8, 3.0, 0.50, 2.5, 1.8, 0.6, 1.5, 0.25, 20, true, true, 0, 2, 0, 0, false, false, 0, false)
        else TonyConfig(profile, ALL, 0.50, 1.5, 0.45, 0.8, 1.5, 2.0, 0.60, 3.0, 2.5, 0.6, 1.8, 0.25, 20, true, true, 0, 1, 0, 0, true, false, 10, true)
        /** Tony básico, the internal reference: nothing but the convergence, a fixed 2 ATR target and 1 ATR stop, 30 candles of time. */
        val BASIC = base(TonyProfile.AGRESSIVO).copy(playbooks = setOf(TonyPlaybook.CONVERGENCIA), basic = true, useConsensus = false, usePrecision = false, useManagement = false, fixedTargets = true, horizon = 30, protectAtT1 = false, costExit = false)
        /** The configuration generated by the lab for [profile]; the design base when the generated text is missing or damaged. */
        fun of(profile: TonyProfile): TonyConfig = if (profile == TonyProfile.CONTINUO) (TonyStats.config["BASICO"]?.let { parse(it) } ?: BASIC).copy(profile = TonyProfile.CONTINUO, allowUnstable = true, cooldownBars = 0, lossStreakLimit = 0) else TonyStats.config[profile.name]?.let { parse(it) } ?: base(profile)
    }
}

/**
 * What the lab counted for one playbook in one volatility bucket, over EVERY trigger of the playbook on the selection period
 * (accepted or not), entry at the trigger's close and the stop of the entry rules: [reach] is the share of them whose price
 * travelled k × 0.25 R in favour before touching the stop, within [TonyModel.STUDY_BARS] candles (R = the stop distance).
 */
class TonyCell(val n: Int, val reach: DoubleArray, /** Median candles the ones that got there took to reach 1 R and 2 R. */ val bars1: Double, val bars2: Double,
               /** Quartiles of the favourable excursion before the stop, in R. */ val q25: Double, val q50: Double, val q75: Double) {
    /** Measured share that reached [r] R before the stop; NaN beyond the measured grid. */
    fun reachAt(r: Double): Double { if (r <= 0) return 1.0; val k = r / STEP - 1; if (k > reach.size - 1) return Double.NaN
        if (k < 0) return 1 + (reach[0] - 1) * (r / STEP); val lo = k.toInt(); if (lo >= reach.size - 1) return reach[reach.size - 1]; return reach[lo] + (reach[lo + 1] - reach[lo]) * (k - lo) }
    /** Smallest distance in R that at most the share [p] of the cases reached; NaN when the grid never falls that low. */
    fun rAt(p: Double): Double { var prevR = 0.0; var prevS = 1.0
        for (k in reach.indices) { val r = (k + 1) * STEP; val s = reach[k]; if (s <= p) return if (prevS == s) r else prevR + (r - prevR) * (prevS - p) / (prevS - s); prevR = r; prevS = s }
        return Double.NaN }
    fun save(): String = "$n;" + reach.joinToString(",") { String.format(Locale.US, "%.4f", it) } + ";" + listOf(bars1, bars2, q25, q50, q75).joinToString(",") { String.format(Locale.US, "%.3f", it) }
    companion object { const val STEP = 0.25; const val POINTS = 24
        fun parse(s: String): TonyCell? = runCatching { val p = s.split(';'); val r = p[1].split(',').map { it.toDouble() }.toDoubleArray(); val o = p[2].split(',').map { it.toDouble() }
            if (r.size != POINTS || o.size != 5) null else TonyCell(p[0].toInt(), r, o[0], o[1], o[2], o[3], o[4]) }.getOrNull() }
}

/** Everything measured that Tony's decisions read: the contextual weights of the consensus and the excursion tables. Generated for BTCUSDT; [neutral] for an instrument that was not measured. */
class TonyModel(
    /** Cluster × regime weight, 0..2 ([TonyBrain.CLUSTERS] × 9): how much the cluster's side was worth in that regime on the selection period. */ val clusterW: DoubleArray,
    /** Playbook × volatility bucket (index 3 = every bucket together) -> its table; absent = too few cases. */ val cells: Map<String, TonyCell>,
    val measured: Boolean) {
    init { require(clusterW.size == TonyBrain.CLUSTERS * TonyRegime.entries.size) }
    /** The table of [play] in volatility bucket [vol], else the playbook's table over every bucket; null = not measured ("probabilidade indisponível"). */
    fun cell(play: TonyPlaybook, vol: Int): TonyCell? = cells["${play.name}/$vol"]?.takeIf { it.n >= MIN_CELL } ?: cells["${play.name}/3"]?.takeIf { it.n >= MIN_CELL }
    companion object {
        const val MIN_CELL = 300; const val STUDY_BARS = 30
        fun neutral() = TonyModel(DoubleArray(TonyBrain.CLUSTERS * TonyRegime.entries.size) { 1.0 }, emptyMap(), false)
        /** The model written by `Backtest tony`. Damaged text gives the neutral model, never a made-up one. */
        val generated: TonyModel by lazy { runCatching { val w = TonyStats.clusterW.split(',').map { it.toDouble() }.toDoubleArray()
            TonyModel(w, TonyStats.cells.mapNotNull { (k, v) -> TonyCell.parse(v)?.let { k to it } }.toMap(), TonyStats.generated) }.getOrElse { neutral() } }
        /** BTCUSDT was measured; every other instrument gets the neutral model and no frequencies. */
        fun of(inst: Instrument): TonyModel = if (inst.symbol == Instrument.BTCUSDT.symbol) generated else neutral()
    }
}

/**
 * Tony's own count of who agrees. A CLUSTER is one independent voice: each of the 30 room styles (its five parameter variants are
 * one opinion, after the reviewers took out the votes they disagree with) and the Oráculo as a single voice among them. Each
 * cluster weighs what its side was worth in the current regime on the selection period, times the share the Super Salas lab gave
 * it for being a near-copy of another style. Unanimity is never required and no single source decides.
 */
class TonyConsensus(val available: Boolean, val dir: Int, val buyW: Double, val sellW: Double, val buyN: Int, val sellN: Int,
                    val roomsDir: Int, val superDir: Int, val oracleDir: Int, val oracleOp: Int, val mindsBuy: Int, val mindsSell: Int,
                    /** Non-empty = an external source vetoed entries, and its note. */ val veto: String, val extra: List<TonyEvidence>) {
    val lead get() = buyW - sellW
    fun leadFor(d: Int) = (buyW - sellW) * d
    /** Share of the active weight standing against side [d]. */
    fun contra(d: Int): Double { val t = buyW + sellW; return if (t <= 0) 0.0 else (if (d > 0) sellW else buyW) / t }
    fun share(d: Int): Double { val t = buyW + sellW; return if (t <= 0) 0.0 else (if (d > 0) buyW else sellW) / t }
    /** The real split, as one sentence. */
    fun split(d: Int): String = if (!available) "sem leitura das salas" else "${if (d >= 0) buyN else sellN} grupos a favor (peso ${TonyFmt.n(if (d >= 0) buyW else sellW)}) e ${if (d >= 0) sellN else buyN} contra (peso ${TonyFmt.n(if (d >= 0) sellW else buyW)})"
    /** Tony's side [d] against the Oráculo's and against the rooms' collective side. */
    fun disagreesOracle(d: Int) = d != 0 && oracleDir == -d
    fun disagreesRooms(d: Int) = d != 0 && superDir == -d
    companion object { val NONE = TonyConsensus(false, 0, 0.0, 0.0, 0, 0, 0, 0, TonySources.ABSENT, 0, -1, -1, "", emptyList()) }
}

enum class TonyOppStatus(val label: String) { ANTECIPADA("ANTECIPADA"), CONFIRMADA("CONFIRMADA"), OBSERVACAO("EM OBSERVAÇÃO"), DESCARTADA("DESCARTADA") }

/**
 * One of the three targets of a plan. A conditional projection, never a promise: [freq] is the measured share of past similar
 * triggers (selection period) that travelled this far before the stop, with [n] cases; null = "probabilidade indisponível".
 */
data class TonyTarget(val index: Int, val price: Double, val dist: Double, /** Reward to risk against the plan's stop. */ val r: Double, val freq: Double?, val n: Int, val condition: String, val invalidation: Double) {
    val name get() = NAMES[index - 1]
    val freqText get() = if (freq == null) UNAVAILABLE else "${TonyFmt.pct(freq)} de $n casos medidos (contagem do passado, período de escolha)"
    companion object { val NAMES = listOf("ALVO PRÓXIMO", "ALVO PRINCIPAL", "ALVO ESTENDIDO"); const val UNAVAILABLE = "probabilidade indisponível" }
}

/** Entry precision for one opportunity: where, against what, how far, how late. Prices are references read from the market, never executions. */
class TonyPlan(val ref: Double, val regionLow: Double, val regionHigh: Double, val stop: Double, val invalidation: Double, val stopDist: Double, val targets: List<TonyTarget>,
               /** Middle half of the favourable excursion of past similar triggers, as prices; NaN = not measured. */ val zoneLow: Double, val zoneHigh: Double,
               /** Candles past similar triggers took to reach 1 R and 2 R (0 = not measured). */ val barsLow: Int, val barsHigh: Int,
               val reversalRisk: Level, /** ATR the move already ran and the share of the way to the main target that is. */ val ranAtr: Double, val lateShare: Double,
               /** Distance from the EMA 9 in ATR on the entry's side: the risk of an immediate pullback. */ val pullbackAtr: Double,
               /** Round-trip cost and the slippage scenario (next candle's open) are the lab's; this is the cost the plan was checked against. */ val cost: Double) {
    val main get() = targets[min(1, targets.size - 1)]
    val rr get() = main.r
}

class TonyOpportunity(val trigger: TonyTrigger, val time: Long, val status: TonyOppStatus, /** Mean of the available [parts], 0..1. A quality score, not a probability. */ val score: Double,
                      /** Structure, momentum, context, room, reward to risk, data, cost, measured frequency, reversal risk, consensus; NaN = not available. */ val parts: DoubleArray,
                      val plan: TonyPlan?, val reason: String, /** Discarded because the point had already passed. */ val late: Boolean) {
    val dir get() = trigger.dir; val play get() = trigger.play
    val entryClass get() = trigger.play.entry
    val eligible get() = status == TonyOppStatus.CONFIRMADA || status == TonyOppStatus.ANTECIPADA
    val key get() = "${trigger.play.name}/${trigger.dir}/$time"
    val label get() = "${TonyFmt.side(dir)} ${status.label} · ${play.label}"
    companion object { val PARTS = listOf("estrutura", "momentum", "contexto", "espaço até o alvo", "retorno/risco", "qualidade dos dados", "custo", "frequência medida", "risco de reversão", "consenso") }
}

object TonyBrain {
    const val CLUSTERS = 31; const val ORACLE = 30
    /** Tony takes a side when it leads by this many weighted groups and is at least [RATIO] times the other. */
    const val LEAD = 2.0; const val RATIO = 1.5
    /** Reach shares that define the three targets: about one case in two, one in three, one in five. */
    val TARGET_SHARES = doubleArrayOf(0.50, 0.33, 0.20)
    /** An obstacle between this share of the way and the target pulls the target to just before it. */
    const val SNAP_FROM = 0.5; const val SNAP_BEFORE = 0.1
    const val MINDS_NET = 6

    fun consensus(f: TonyFrame, model: TonyModel, cfg: TonyConfig): TonyConsensus {
        val s = f.src; val rg = f.regime.ordinal; val nr = TonyRegime.entries.size
        var bw = 0.0; var sw = 0.0; var bn = 0; var sn = 0
        fun add(d: Int, w: Double) { if (d > 0 && w > 0) { bw += w; bn++ } else if (d < 0 && w > 0) { sw += w; sn++ } }
        if (s.hasRooms) for (k in 0 until SuperRooms.FAMILIES) add(s.fam[k].toInt(), model.clusterW[k * nr + rg] * SuperRoomStats.corr[k])
        if (s.oracleDir != TonySources.ABSENT) add(s.oracleDir, model.clusterW[ORACLE * nr + rg])
        if (cfg.mindsWeight > 0 && s.mindsBuy >= 0) add(if (s.mindsBuy - s.mindsSell >= MINDS_NET) 1 else if (s.mindsSell - s.mindsBuy >= MINDS_NET) -1 else 0, cfg.mindsWeight)
        var veto = ""
        for (e in s.evidence) { if (e.veto && veto.isEmpty()) veto = e.name + (if (e.note.isEmpty()) "" else ": " + e.note); if (cfg.evidenceWeight > 0) add(e.dir, cfg.evidenceWeight * e.quality.coerceIn(0.0, 1.0)) }
        val dir = if (bw - sw >= LEAD && bw >= RATIO * sw) 1 else if (sw - bw >= LEAD && sw >= RATIO * bw) -1 else 0
        return TonyConsensus(s.hasRooms || s.oracleDir != TonySources.ABSENT, dir, bw, sw, bn, sn, s.roomsDir, s.superDir, s.oracleDir, s.oracleOp, s.mindsBuy, s.mindsSell, veto, s.evidence)
    }

    /** Stop of [tr] read at [f]: beyond the structural level by the buffer, never closer than the profile's minimum. Returns the stop price. */
    fun stopOf(f: TonyFrame, tr: TonyTrigger, cfg: TonyConfig): Double { val d = tr.dir; val a = f.atr
        if (cfg.fixedTargets) return f.price - d * a
        val s = tr.stopRef - d * cfg.stopBuffer * a; return if ((f.price - s) * d < cfg.minStopAtr * a) f.price - d * cfg.minStopAtr * a else s }

    /** The level a CLOSE beyond which kills the thesis: the structural level, or the stop itself when the stop had to be set farther than the structure. */
    fun invalidationOf(tr: TonyTrigger, stop: Double): Double = if ((tr.stopRef - stop) * tr.dir > 0 && tr.play != TonyPlaybook.CONVERGENCIA) tr.stopRef else stop

    private fun c01(x: Double) = if (x.isNaN()) Double.NaN else x.coerceIn(0.0, 1.0)

    /** The three targets of a plan. Measured cell: distances where the reach share falls to [TARGET_SHARES], pulled in front of an obstacle. No cell: the next real levels, with no frequency. */
    fun targets(f: TonyFrame, tr: TonyTrigger, stop: Double, cell: TonyCell?, cfg: TonyConfig): List<TonyTarget> {
        val d = tr.dir; val a = f.atr; val ref = f.price; val sd = (ref - stop) * d; val out = ArrayList<TonyTarget>(3); val inv = invalidationOf(tr, stop); val lv = if (d > 0) f.up else f.down
        val conds = listOf("vale enquanto o preço não fechar além de ${TonyFmt.px(inv)}", "pede momentum a favor e convergência de ${TonyFmt.side(d).lowercase()}", "só com momentum forte e sem nível no caminho")
        if (cfg.fixedTargets) return listOf(TonyTarget(1, ref + d * 2 * a, 2 * a, 2 * a / sd, null, 0, "alvo fixo de 2 ATR (Tony básico)", inv))
        if (cell != null) {
            val strong = (f.momentum == TonyMomentum.STRONG || f.momentum == TonyMomentum.EARLY) && f.mDir == d && (f.regime.trend || f.regime == TonyRegime.EXPANSAO || f.regime == TonyRegime.ROMPIMENTO)
            var last = 0.0
            for (k in 0..2) { val r = cell.rAt(TARGET_SHARES[k]); if (r.isNaN()) break; if (k == 2 && !strong) break
                var dist = r * sd
                val ob = lv.firstOrNull { abs(it - ref) > SNAP_FROM * dist && abs(it - ref) <= dist }
                if (ob != null) { if (k == 2) break; dist = abs(ob - ref) - SNAP_BEFORE * a }
                if (dist <= last + 0.1 * a) continue
                val fr = cell.reachAt(dist / sd); out += TonyTarget(k + 1, ref + d * dist, dist, dist / sd, if (fr.isNaN()) null else fr, cell.n, conds[k], inv); last = dist }
            if (out.isNotEmpty()) return out
        }
        var last = 0.0
        for (k in 0..2) { val p = lv.getOrNull(k) ?: break; val dist = abs(p - ref) - SNAP_BEFORE * a; if (dist <= last + 0.1 * a) continue
            out += TonyTarget(out.size + 1, ref + d * dist, dist, dist / sd, null, 0, "nível real seguinte (${TonyFmt.px(p)}); sem histórico medido para projetar", inv); last = dist }
        if (out.isEmpty()) for (k in 1..2) out += TonyTarget(k, ref + d * k * sd, k * sd, k.toDouble(), null, 0, "alvo técnico de $k × o risco; sem nível nem histórico medido", inv)
        return out
    }

    /**
     * Opportunity discovery and entry precision for one trigger: builds the plan, applies the prohibitions (a hard one discards, a
     * soft one keeps the opportunity under observation) and scores what is left. [f] may be a later candle than the trigger's: the
     * plan is always made from the price of [f], so an opportunity that waited is judged again where the price is now.
     */
    fun assess(f: TonyFrame, tr: TonyTrigger, cons: TonyConsensus, cfg: TonyConfig, model: TonyModel, cost: Double, trigTime: Long = f.time): TonyOpportunity {
        val d = tr.dir; val a = f.atr; val ref = f.price
        fun n(x: Double, k: Int = 1) = TonyFmt.n(x, k)
        fun px(x: Double) = TonyFmt.px(x)
        val stop = stopOf(f, tr, cfg); val sd = (ref - stop) * d
        val cell = if (cfg.fixedTargets) null else model.cell(tr.play, f.volCtx)
        val parts = DoubleArray(10) { Double.NaN }
        fun opp(st: TonyOppStatus, why: String, plan: TonyPlan? = null, late: Boolean = false): TonyOpportunity { var s = 0.0; var m = 0; for (p in parts) if (!p.isNaN()) { s += p; m++ }
            return TonyOpportunity(tr, trigTime, st, if (m == 0) 0.0 else s / m, parts, plan, why, late) }
        if (tr.play !in cfg.playbooks) return opp(TonyOppStatus.DESCARTADA, "playbook ${tr.play.label} não habilitado pelo laboratório para o perfil ${cfg.profile.label}")
        if (tr.play.entry == TonyEntryClass.EARLY && !cfg.allowEarly) return opp(TonyOppStatus.DESCARTADA, "entrada antecipada não permitida no perfil ${cfg.profile.label}")
        if (sd <= 0) return opp(TonyOppStatus.DESCARTADA, "o preço já está além da invalidação ${px(tr.stopRef)}")
        if (sd > cfg.maxStopAtr * a) return opp(TonyOppStatus.DESCARTADA, "invalidação a ${n(sd / a)} ATR: risco grande demais para um scalp")
        if (sd < 2 * cost) return opp(TonyOppStatus.DESCARTADA, "stop de US$ ${n(sd, 2)} ficaria dentro do custo de US$ ${n(cost, 2)}")
        val tg = targets(f, tr, stop, cell, cfg); val t1 = tg[0]; val main = tg[min(1, tg.size - 1)]
        val ran = f.ran(d); val late = ran / (ran + main.dist / a)
        val risks = (if (f.stretch9 * d >= 1.2) 1 else 0) + (if (cons.contra(d) >= 0.3) 1 else 0) + (if ((f.momentum == TonyMomentum.EXHAUSTION && f.mDir == d) || (f.momentum == TonyMomentum.REVERSAL && f.mDir == -d)) 1 else 0) +
            (if (f.structure == -d) 1 else 0) + (if ((if (d > 0) f.rsi7 >= 85 else f.rsi7 <= 15) && f.momentum != TonyMomentum.STRONG) 1 else 0)
        val risk = if (risks == 0) Level.BAIXO else if (risks == 1) Level.MODERADO else Level.ELEVADO
        val plan = TonyPlan(ref, ref - 0.15 * a, ref + 0.15 * a, stop, invalidationOf(tr, stop), sd, tg, if (cell == null) Double.NaN else ref + d * cell.q25 * sd, if (cell == null) Double.NaN else ref + d * cell.q75 * sd,
            cell?.bars1?.let { Math.round(it).toInt() } ?: 0, cell?.bars2?.let { Math.round(it).toInt() } ?: 0, risk, ran, late, f.stretch9 * d, cost)
        // ---- the score: ten measurable parts, each 0..1 ----
        val ob = f.obstacle(d)
        parts[0] = tr.quality
        parts[1] = if (tr.play.withMove) (when { f.mDir == d && f.momentum == TonyMomentum.STRONG -> 1.0; f.mDir == d && f.momentum == TonyMomentum.EARLY -> 0.8; f.mDir == d && f.momentum == TonyMomentum.EXHAUSTION -> 0.2; f.mDir == -d -> 0.1; else -> 0.5 })
            else (when { f.mDir == -d && f.momentum == TonyMomentum.EXHAUSTION -> 0.9; f.mDir == -d && f.momentum == TonyMomentum.STRONG -> 0.2; f.mDir == d -> 0.7; else -> 0.5 })
        parts[2] = if (f.regime == TonyRegime.INSTAVEL) 0.2 else if (f.regimeDir == d || (!tr.play.withMove && f.regime.range)) 1.0 else if (f.regimeDir == -d && tr.play.withMove) 0.3 else 0.6
        parts[3] = if (ob.isNaN()) 1.0 else c01(abs(ob - ref) / main.dist)
        parts[4] = c01(main.r / 3)
        parts[5] = f.quality
        parts[6] = c01(t1.dist / (5 * cost))
        parts[7] = t1.freq ?: Double.NaN
        parts[8] = 1.0 - risks.coerceAtMost(3) / 3.0
        parts[9] = if (cons.available) cons.share(d) else Double.NaN
        // ---- prohibitions: a missed point never becomes a late entry ----
        if (cfg.usePrecision) {
            if (t1.r < cfg.minR1) return opp(TonyOppStatus.DESCARTADA, "alvo próximo demais para o risco: ${n(t1.r, 2)} R contra o mínimo de ${n(cfg.minR1, 2)}", plan)
            if (main.r < cfg.minR2) return opp(TonyOppStatus.DESCARTADA, "retorno/risco de ${n(main.r, 2)} abaixo do mínimo de ${n(cfg.minR2, 2)}", plan)
            if (t1.dist < cfg.costMult * cost) return opp(TonyOppStatus.DESCARTADA, "alvo a US$ ${n(t1.dist, 2)} não paga ${n(cfg.costMult, 0)} vezes o custo", plan)
            if (late >= cfg.lateShare) return opp(TonyOppStatus.DESCARTADA, "entrada atrasada: o movimento já andou ${n(ran)} ATR (${n(ran * a / cost)} vezes o custo), ${TonyFmt.pct(late)} do caminho até o alvo", plan, true)
            if (tr.play.withMove) {
                if (f.range >= cfg.extAtr) return opp(TonyOppStatus.DESCARTADA, "candle esticado de ${n(f.range)} ATR: não persigo", plan, true)
                if (f.momentum == TonyMomentum.EXHAUSTION && f.mDir == d) return opp(TonyOppStatus.DESCARTADA, "momentum esgotando: aceleração de ${n(f.accel * d, 2)} ATR por candle contra o movimento", plan)
                if (f.stretch9 * d >= cfg.stretchMax) return opp(TonyOppStatus.DESCARTADA, "preço esticado ${n(f.stretch9 * d)} ATR da EMA 9: risco de recuo imediato", plan, true)
            }
        }
        if (f.regime == TonyRegime.INSTAVEL && !cfg.allowUnstable) return opp(TonyOppStatus.DESCARTADA, "mercado instável: entradas suspensas no perfil ${cfg.profile.label}", plan)
        if (cons.veto.isNotEmpty()) return opp(TonyOppStatus.OBSERVACAO, "veto de ${cons.veto}", plan)
        if (cfg.useConsensus) {
            if (!cons.available) return opp(TonyOppStatus.OBSERVACAO, "sem leitura das salas nem do Oráculo: não confirmo sozinho", plan)
            if (cons.leadFor(d) < cfg.minLead) return opp(TonyOppStatus.OBSERVACAO, "convergência insuficiente: vantagem de ${n(cons.leadFor(d))} grupos, preciso de ${n(cfg.minLead)} (${cons.split(d)})", plan)
            if (cons.contra(d) > cfg.maxContra) return opp(TonyOppStatus.OBSERVACAO, "contradição alta: ${TonyFmt.pct(cons.contra(d))} do peso contra (${cons.split(d)})", plan)
        }
        val o = opp(TonyOppStatus.CONFIRMADA, "", plan); val need = cfg.minScore + (if (f.regime == TonyRegime.INSTAVEL) 0.1 else 0.0)
        if (cfg.usePrecision && o.score < need) return opp(TonyOppStatus.OBSERVACAO, "nota de qualidade ${n(o.score, 2)} abaixo de ${n(need, 2)}", plan)
        val why = "${tr.play.label}: ${tr.note}; ${cons.split(d)}; ${f.regime.label.lowercase()}, ${f.momentum.label}"
        return opp(if (tr.play.entry == TonyEntryClass.EARLY) TonyOppStatus.ANTECIPADA else TonyOppStatus.CONFIRMADA, why, plan)
    }

    /** Every trigger of the frame assessed and ranked: entries first, then what is being watched, then what was discarded; best score first inside each class. */
    fun discover(f: TonyFrame, cons: TonyConsensus, cfg: TonyConfig, model: TonyModel, cost: Double): List<TonyOpportunity> {
        if (f.triggers.isEmpty()) return emptyList()
        val l = ArrayList<TonyOpportunity>(f.triggers.size); for (t in f.triggers) l += assess(f, t, cons, cfg, model, cost)
        l.sortWith(compareBy<TonyOpportunity> { if (it.eligible) 0 else if (it.status == TonyOppStatus.OBSERVACAO) 1 else 2 }.thenByDescending { it.score }); return l
    }

    /** Tony básico's only trigger: the convergence itself, when it appears for a side. */
    fun convergence(f: TonyFrame, cons: TonyConsensus): TonyTrigger? = if (cons.dir == 0) null else TonyTrigger(TonyPlaybook.CONVERGENCIA, cons.dir, f.price - cons.dir * f.atr, cons.share(cons.dir), "convergência apareceu para ${TonyFmt.side(cons.dir).lowercase()}")
}
