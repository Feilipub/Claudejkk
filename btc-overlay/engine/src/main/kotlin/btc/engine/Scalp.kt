package btc.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/** The three operational states of the 5.0 scalping engine. SAIA DA OPERAÇÃO is an independent alert ([ScalpSignal.exit]). */
enum class ScalpState(val label: String) { COMPRA("COMPRA"), VENDA("VENDA"), AGUARDAR("AGUARDAR") }

/** Setup quality shown to the user. INVALID = the data needed by the signal is late or incomplete. */
enum class Quality(val label: String) {
    A_PLUS("A+"), A("A"), B("B"), C("C"), INVALID("INVÁLIDO");
    companion object { fun of(g: Grade) = entries[g.ordinal] }
}

/** Three-step scale used for momentum, pressure and reversal risk. */
enum class Level(val weak: String, val risk: String) { BAIXO("FRACO", "baixo"), MODERADO("MODERADO", "moderado"), ELEVADO("FORTE", "elevado") }

/** The three scalping profiles of 5.1. */
enum class ScalpProfile(val label: String) { CONSERVADOR("Conservador"), AGRESSIVO("Agressivo"), ULTRA("Ultra agressivo") }

/** Kinds of entry the engine looks for. */
enum class Setup(val label: String) {
    CONSENSO("consenso dos indicadores"), ROMPIMENTO("rompimento antecipado"), IMPULSO("impulso de momentum"),
    RETRACAO("retração em microtendência"), REVERSAO("reversão rápida"),
}

/**
 * The 13 user-facing scalping controls (0..100 unless noted). [ScalpProfiles.config] turns them into
 * engine parameters; each profile is just a different set of defaults, so every knob really changes behaviour.
 */
data class ScalpKnobs(
    val entry: Int, val speed: Int, val momentum: Int, val breakout: Int, val microtrend: Int, val pullback: Int, val reversal: Int,
    /** Family weights in percent of the lab value. */
    val wMomentum: Int, val wVolume: Int, val wPrice: Int,
    val divergence: Int, val intrabar: Boolean, val volatility: Int,
)

object ScalpProfiles {
    fun defaults(p: ScalpProfile) = when (p) {
        ScalpProfile.CONSERVADOR -> ScalpKnobs(33, 0, 0, 0, 0, 0, 0, 100, 100, 100, 25, false, 100)
        ScalpProfile.AGRESSIVO -> ScalpKnobs(70, 60, 40, 60, 60, 50, 30, 120, 110, 110, 50, false, 80)
        ScalpProfile.ULTRA -> ScalpKnobs(90, 90, 85, 90, 80, 80, 75, 140, 120, 130, 75, true, 100)
    }

    fun config(p: ScalpProfile, k: ScalpKnobs = defaults(p)): ScalpConfig {
        val setups = HashSet<Setup>().apply { add(Setup.CONSENSO); if (k.breakout >= 40) add(Setup.ROMPIMENTO); if (k.momentum >= 50) add(Setup.IMPULSO); if (k.microtrend >= 40) add(Setup.RETRACAO); if (k.reversal >= 50) add(Setup.REVERSAO) }
        val grade = if (k.entry < 45) Grade.A_PLUS else if (k.entry < 60) Grade.A else if (k.entry < 85) Grade.B else Grade.C
        return ScalpConfig(Sensitivity.entries[minOf(grade.ordinal, 2)], trailAtr = 2.5 - 1.7 * k.speed / 100.0, maxBars = 30 - 22 * k.speed / 100, cooldownBars = if (k.speed < 50) 1 else 0,
            profile = p, setups = setups, threshold = 0.55 - 0.30 * k.entry / 100.0, agreeMin = 0.90 - 0.40 * k.divergence / 100.0, minGrade = grade,
            impulseBody = 1.6 - 1.2 * k.momentum / 100.0, breakoutBars = maxOf(3, 16 - 12 * k.breakout / 100), pullbackTol = 0.5 * k.pullback / 100.0,
            reversalStretch = 3.2 - 2.0 * k.reversal / 100.0, agreeFloor = 0.60 - 0.30 * k.divergence / 100.0, minAtrPct = 0.30 - 0.30 * k.volatility / 100.0,
            intrabar = k.intrabar, confirmSeconds = (45 - 0.4 * k.speed).toInt(), custom = k != defaults(p))
    }

    /** Family weights of the knobs applied on top of the engine configuration. */
    fun engine(c: EngineConfig, k: ScalpKnobs): EngineConfig = c.copy(groupWeights = c.groupWeights.mapValues { (g, w) -> when (g) {
        Group.MOMENTUM -> w * k.wMomentum / 100.0; Group.VOLUME, Group.FLUXO -> w * k.wVolume / 100.0; Group.ESTRUTURA -> w * k.wPrice / 100.0
        Group.CANDLES -> w + 0.05 * maxOf(0, k.wPrice - 100) / 100.0; else -> w } })
}

/** How demanding the engine is before it calls a trade: the lowest setup grade that may open one. */
enum class Sensitivity(val label: String, val minGrade: Grade) {
    CONSERVADOR("Conservador (só A+)", Grade.A_PLUS), EQUILIBRADO("Equilibrado (A+ e A)", Grade.A), AGRESSIVO("Agressivo (A+, A e B)", Grade.B),
}

/**
 * Tunables of the scalping layer. Defaults are the values chosen by the scalping lab on training +
 * validation data (`btc-overlay/docs/scalp-lab-report.md`); the report also shows what they did out of sample.
 */
data class ScalpConfig(
    val sensitivity: Sensitivity = Sensitivity.CONSERVADOR,
    /** The move is over when the close gives back this many ATR (ATR of the entry candle) from the best close. */
    val trailAtr: Double = 2.5,
    /** A scalp is never carried longer than this many M1 candles. */
    val maxBars: Int = 30,
    /** Close on the exit-risk score of the Exit Intelligence Engine as well. */
    val riskExit: Boolean = false,
    /** Candles the SAIA DA OPERAÇÃO alert stays on screen after the exit. */
    val exitHoldBars: Int = 2,
    /** Candles without a new entry after an exit (a confirmed opposite signal is never delayed). */
    val cooldownBars: Int = 1,
    /** Entries are taken only when the market regime of the signal candle is one of these (null = any regime). */
    val regimes: Set<Regime>? = null,
    // ---- 5.1 profiles ----
    val profile: ScalpProfile = ScalpProfile.CONSERVADOR,
    /** Entry setups this configuration looks for. */
    val setups: Set<Setup> = setOf(Setup.CONSENSO),
    /** Weighted-consensus share and agreement needed by the consensus setup (null = the engine's validated values). */
    val threshold: Double? = null, val agreeMin: Double? = null,
    /** Lowest setup grade that may open a trade (null = the one of [sensitivity]). */
    val minGrade: Grade? = null,
    /** Impulse: minimum candle body in ATR. */
    val impulseBody: Double = 1.0,
    /** Early breakout: the close must clear the high / low of this many previous candles. */
    val breakoutBars: Int = 10,
    /** Pullback: how far (ATR) from the 20-period mean the candle's extreme may stay and still count as a touch. */
    val pullbackTol: Double = 0.2,
    /** Fast reversal: 5-candle move (ATR) that counts as stretched. */
    val reversalStretch: Double = 2.0,
    /** Non-consensus setups: minimum share of the side-taking indicators that must agree with the entry. */
    val agreeFloor: Double = 0.5,
    /** Skip candles whose volatility rank (0..1) is below this. */
    val minAtrPct: Double = 0.0,
    /** Live only: act inside the open candle once the setup has held for [confirmSeconds]. Cannot be backtested with M1 history. */
    val intrabar: Boolean = false, val confirmSeconds: Int = 20,
    /** The knobs were changed by hand: the profile's calibration tables no longer apply. */
    val custom: Boolean = false,
    /** Fast protective exit and its warning tier, run by [ScalpDesk] on every price update (null = off: exits exactly as before). */
    val fastExit: FastExitConfig? = null,
) {
    /** Key of this configuration's calibration tables; a hand-tuned configuration has none. */
    fun statsKey(inst: Instrument) = if (custom) "" else inst.symbol + "/" + profile.name

    /** The regime filter also demands that a directional regime points the same way as the signal. */
    fun regimeAllows(r: Regime, dir: Int): Boolean {
        val set = regimes ?: return true
        if (r !in set) return false
        return when (r) { Regime.FORTE_ALTA, Regime.ALTA_MODERADA -> dir > 0; Regime.FORTE_BAIXA, Regime.BAIXA_MODERADA -> dir < 0; else -> true }
    }
}

/** The scalp being followed (virtual: derived from prices, never a real fill). */
data class ScalpPos(val dir: Int, val entry: Double, val entryTime: Long, val entryBar: Long, val atr0: Double, val best: Double, val quality: Quality, val bucket: Int, val regime: Regime = Regime.LATERAL, val setup: Setup = Setup.CONSENSO)

/** A finished virtual scalp. [pnlNet] is in price units per 1 unit of the instrument, after the round-trip cost. */
data class ScalpTrade(val dir: Int, val entryTime: Long, val exitTime: Long, val entry: Double, val exit: Double, val pnlNet: Double,
                      val bars: Int, val quality: Quality, val reason: String, val bucket: Int, val regime: Regime, val setup: Setup = Setup.CONSENSO) {
    val win get() = pnlNet > 0
}

data class ScalpStateData(val pos: ScalpPos? = null, val lastExitBar: Long = Long.MIN_VALUE, val lastExitWhy: String = "", val cooldownUntil: Long = Long.MIN_VALUE,
                          /** After a fast exit: no new entry on side [blockDir] up to and including candle [blockUntil] (the evidence that opened the operation is still on the screen). */
                          val blockDir: Int = 0, val blockUntil: Long = Long.MIN_VALUE) {
    /** A new entry on side [dir] at candle [bar] would repeat the operation a fast exit has just closed. */
    fun blocks(dir: Int, bar: Long) = dir != 0 && dir == blockDir && bar <= blockUntil
}

/** One family of indicators seen from the signal's direction. */
data class FamilyView(val group: Group, /** Mean vote toward the signal direction, -1..1. */ val toward: Double, val available: Int, val total: Int)

/** Everything the panels show about one instrument at one moment. Every number comes from real data of that moment. */
data class ScalpSignal(
    val symbol: String, val state: ScalpState,
    /** Direction being formed inside the open candle and not yet confirmed at a close (0 = none). */
    val early: Int,
    /** SAIA DA OPERAÇÃO: the scalp that was being followed lost its justification. */
    val exit: Boolean, val exitWhy: String,
    /** The followed scalp is losing strength (first exit level). */
    val attention: Boolean, val reversal: Boolean,
    val price: Double, val time: Long,
    /** Direction the numbers below refer to: the followed scalp, else the forming signal, else the dominant side. */
    val dir: Int,
    /** 0..100 description of how strong the evidence is. It is not a probability. */
    val strength: Int,
    /** Out-of-sample share of past signals of this quality that ended with profit after costs; null = never measured. */
    val confidence: Double?, val confidenceN: Int,
    val quality: Quality,
    val momentum: Level, val pressure: Level?, val pressureSide: Int,
    val pros: List<String>, val cons: List<String>, val families: List<FamilyView>,
    val reason: String, val validity: String,
    /** Share of the indicators that had real data, 0..100, and what is missing. */
    val dataQuality: Int, val dataProblems: List<String>,
    val latencyMicros: Long,
    val duration: DurationEstimate?,
    val risk: Int, val riskWhy: List<String>,
    val regime: Regime, val atr: Double,
    val pos: ScalpPos?, val ageBars: Int,
    /** Non-empty = signals are blocked and why (late data, missing history). */
    val blocked: String = "",
    /** Warning tier of the fast exit: the followed operation is giving back (empty = no warning). Information, not a command. */
    val fastWarn: String = "",
) {
    val favor get() = pros.size
    val against get() = cons.size
    /** Gross result of the followed scalp in price units. */
    val pnl get() = pos?.let { (price - it.entry) * it.dir } ?: 0.0
}

/** SCALPING ENGINE: one pure step per candle, shared by the app, the paper log and the lab. */
object ScalpEngine {
    class Step(val state: ScalpStateData, val signal: ScalpSignal?, val closed: ScalpTrade?, val opened: Boolean, val trigger: Int)

    /**
     * @param detail false = only the state machine (the lab runs millions of candles); true = also the full [ScalpSignal].
     * @param commit false = the candle is still open: nothing is opened or closed, the step only previews.
     */
    fun step(st: ScalpStateData, f: Features, i: Int, times: LongArray, c: EngineConfig, sc: ScalpConfig, inst: Instrument,
             detail: Boolean = true, commit: Boolean = true, closeOnly: Boolean = false): Step {
        val t0 = System.nanoTime()
        val bar = times[i] / 60_000; val px = f.close[i]; val atr = f.atr[i]
        val sideways = SidewaysDetector.score(f, i, c)
        val regime = RegimeEngine.classify(f, i, c, sideways)
        val v = ConsensusEngine.view(f, i, c, regime)
        val tg = trigger(f, i, v, sideways, regime, c, sc); val trigger = tg.dir
        var pos = st.pos; var lastExit = st.lastExitBar; var exitWhy = st.lastExitWhy; var cooldown = st.cooldownUntil
        var closed: ScalpTrade? = null; var opened = false
        var risk = 0; var riskWhy: List<String> = emptyList(); var rev = 0; var closeWhy: String? = null
        val th = minOf(0.99, c.threshold + if (sideways >= c.sidewaysScoreOn) c.sidewaysThresholdBoost else 0.0)
        if (pos != null) {
            val p0 = pos
            val p = if ((px - p0.best) * p0.dir > 0) p0.copy(best = px) else p0
            val age = (bar - p.entryBar).toInt()
            // the trail also guards the entry candle itself (an intrabar entry lives through the rest of that candle)
            val trail = (p.best - px) * p.dir >= sc.trailAtr * p.atr0
            if (age == 0 && trail) closeWhy = "o preço devolveu ${fmt1(sc.trailAtr)} ATR desde o melhor ponto"
            if (age > 0) {
                rev = ReversalIntelligence.score(f, i, p.dir).first
                val pi = PositionInfo(p.dir, p.entry, p.entryTime, p.entryBar, Grade.entries[minOf(p.quality.ordinal, 3)], regime, p.best, p.entry)
                val e = ExitIntelligence.risk(f, i, pi, v, th, regime, rev, bar, c); risk = e.first; riskWhy = e.second
                closeWhy = when {
                    trigger == -p.dir -> "sinal contrário confirmado"
                    trail -> "o preço devolveu ${fmt1(sc.trailAtr)} ATR desde o melhor ponto"
                    sc.riskExit && risk >= c.exitRiskOn -> "a operação perdeu a justificativa: " + riskWhy.take(3).joinToString(", ")
                    age >= sc.maxBars -> "tempo máximo de ${sc.maxBars} candles"
                    else -> null
                }
            }
            pos = p
            if (closeWhy != null && commit) {
                closed = ScalpTrade(p.dir, p.entryTime, times[i], p.entry, px, (px - p.entry) * p.dir - inst.defaultCost, age, p.quality, closeWhy, p.bucket, p.regime, p.setup)
                pos = null; lastExit = bar; exitWhy = closeWhy; cooldown = bar + sc.cooldownBars
            }
        }
        val canOpen = pos == null && trigger != 0 && atr > 0 && (bar > cooldown || closed?.dir == -trigger) && !(closeOnly && closed != null) && !st.blocks(trigger, bar)
        if (canOpen && commit) {
            pos = ScalpPos(trigger, px, times[i], bar, atr, px, Quality.of(tg.grade), DurationModel.bucket(f, i, c), regime, tg.setup); opened = true
        }
        val next = if (commit) st.copy(pos = pos, lastExitBar = lastExit, lastExitWhy = exitWhy, cooldownUntil = cooldown) else st
        if (!detail) return Step(next, null, closed, opened, trigger)

        // ---- the full description of this moment ----
        val shown = if (commit) pos else st.pos
        val early = if (!commit && st.pos == null && trigger != 0 && bar > st.cooldownUntil && !st.blocks(trigger, bar)) trigger else if (!commit && st.pos != null && trigger == -st.pos.dir) trigger else 0
        val dir = shown?.dir ?: if (early != 0) early else if (v.dominant != 0) v.dominant else 1
        val entry = EntryConfirmation.evaluate(f, i, dir, v, sideways, regime, c)
        val with = if (dir > 0) v.weightedBuy else v.weightedSell; val agree = if (dir > 0) v.agreeBuy else v.agreeSell
        val strength = (100 * (0.4 * minOf(1.0, with / 0.6) + 0.2 * agree + 0.4 * entry.score / 100.0)).roundToInt().coerceIn(0, 100)
        val pros = ArrayList<String>(); val cons = ArrayList<String>()
        for (k in f.indicators.indices) if (f.avail[k][i]) { val vt = f.votes[k][i].toInt(); if (vt == dir) pros += f.indicators[k].name else if (vt == -dir) cons += f.indicators[k].name }
        val families = Group.entries.map { FamilyView(it, v.toward(it, dir), v.groupAvail[it.ordinal], v.groupTotal[it.ordinal]) }
        val mom = abs(v.groupMean(Group.MOMENTUM).orZero()).let { if (it >= 0.6) Level.ELEVADO else if (it >= 0.3) Level.MODERADO else Level.BAIXO }
        val flow = v.groupMean(Group.FLUXO)
        val pressure = if (!v.has(Group.FLUXO)) null else abs(flow).let { if (it >= 0.5) Level.ELEVADO else if (it >= 0.2) Level.MODERADO else Level.BAIXO }
        val quality = shown?.quality ?: Quality.of(entry.grade)
        val stat = ScalpStats.quality[sc.statsKey(inst)]?.get(quality)
        val exitOn = shown == null && lastExit != Long.MIN_VALUE && bar - (if (commit) lastExit else st.lastExitBar) <= sc.exitHoldBars
        val sig = ScalpSignal(
            inst.symbol, if (shown == null) ScalpState.AGUARDAR else if (shown.dir > 0) ScalpState.COMPRA else ScalpState.VENDA,
            early, exitOn || (!commit && closeWhy != null), if (exitOn) exitWhy else closeWhy ?: "",
            shown != null && closeWhy == null && risk >= c.attentionRiskOn, shown != null && rev >= c.reversalScoreOn,
            px, times[i], dir, strength, stat?.second, stat?.first ?: 0, quality, mom, pressure, if (flow.orZero() >= 0) 1 else -1,
            pros, cons, families, reason(f, i, dir, families, shown != null || early != 0 || trigger != 0, entry, shown?.setup ?: tg.setup.takeIf { trigger != 0 }),
            if (shown != null) "válido enquanto o preço não devolver ${fmt1(sc.trailAtr)} ATR (${fmt1(sc.trailAtr * shown.atr0)}) desde o melhor ponto e não surgir sinal contrário"
            else "o sinal só vale depois de confirmado no fechamento do candle M1",
            if (v.total == 0) 0 else 100 * v.available / v.total, emptyList(), (System.nanoTime() - t0) / 1000,
            DurationModel.estimate(sc.statsKey(inst), shown?.bucket ?: DurationModel.bucket(f, i, c), shown?.let { (bar - it.entryBar).toInt() } ?: 0, risk, f, i, c),
            risk, riskWhy, regime, atr, shown, shown?.let { (bar - it.entryBar).toInt() } ?: 0,
        )
        return Step(next, sig, closed, opened, trigger)
    }

    /** What [trigger] found on one candle. */
    class Trig(val dir: Int, val setup: Setup, val grade: Grade)
    private val NONE = Trig(0, Setup.CONSENSO, Grade.C)

    /**
     * Entry trigger of candle [i] for the configuration [sc], using data up to [i] only. Setups are tried
     * in a fixed order; two setups pointing in opposite directions on the same candle cancel out.
     */
    fun trigger(f: Features, i: Int, v: ConsensusView, sideways: Int, regime: Regime, c: EngineConfig, sc: ScalpConfig): Trig {
        val atr = f.atr[i]; if (atr.isNaN() || atr <= 0 || i < 20) return NONE
        if (sc.minAtrPct > 0 && f.atrPct[i].orZero() < sc.minAtrPct) return NONE
        val minGrade = sc.minGrade ?: sc.sensitivity.minGrade
        var dir = 0; var setup = Setup.CONSENSO
        fun take(d: Int, s: Setup): Boolean { if (d == 0) return true; if (dir == 0) { dir = d; setup = s; return true }; return d == dir }
        val o = f.s.o[i]; val h = f.s.h[i]; val l = f.s.l[i]; val px = f.close[i]; val range = h - l
        if (Setup.CONSENSO in sc.setups) {
            val cc = if (sc.threshold == null && sc.agreeMin == null && c.minGrade == minGrade) c else c.copy(threshold = sc.threshold ?: c.threshold, agreeMin = sc.agreeMin ?: c.agreeMin, minGrade = minGrade)
            take(EngineSignal.of(f, i, v, sideways, regime, cc), Setup.CONSENSO)
        }
        if (Setup.ROMPIMENTO in sc.setups && i > sc.breakoutBars) {
            var hi = -Double.MAX_VALUE; var lo = Double.MAX_VALUE
            var hiP = -Double.MAX_VALUE; var loP = Double.MAX_VALUE       // the same range without the previous candle
            for (k in i - sc.breakoutBars until i) { if (f.s.h[k] > hi) hi = f.s.h[k]; if (f.s.l[k] < lo) lo = f.s.l[k]
                if (k < i - 1) { if (f.s.h[k] > hiP) hiP = f.s.h[k]; if (f.s.l[k] < loP) loP = f.s.l[k] } }
            // fresh: the previous candle had not closed outside the range yet, and this candle closes near its own extreme
            val d = if (px > hi && f.close[i - 1] <= hiP && px - l >= 0.7 * range) 1 else if (px < lo && f.close[i - 1] >= loP && h - px >= 0.7 * range) -1 else 0
            if (!take(d, Setup.ROMPIMENTO)) return NONE
        }
        if (Setup.IMPULSO in sc.setups) {
            val body = (px - o) / atr; val rv = f.relVol[i]
            val d = if (kotlin.math.abs(body) >= sc.impulseBody && (rv.isNaN() || rv >= 1.0)) (if (body > 0 && px - l >= 0.7 * range) 1 else if (body < 0 && h - px >= 0.7 * range) -1 else 0) else 0
            if (!take(if (d != 0 && f.voteOf(f.idx("EMA 3/8"), i) == -d) 0 else d, Setup.IMPULSO)) return NONE
        }
        if (Setup.RETRACAO in sc.setups) {
            val up = f.ema20[i] > f.ema20[i - 3] && px > f.ema50[i]; val down = f.ema20[i] < f.ema20[i - 3] && px < f.ema50[i]
            // a retracement needs a candle against the drift first
            val d = if (up && f.close[i - 1] < f.s.o[i - 1] && l <= f.ema20[i] + sc.pullbackTol * atr && px > o && px > f.ema20[i]) 1
                else if (down && f.close[i - 1] > f.s.o[i - 1] && h >= f.ema20[i] - sc.pullbackTol * atr && px < o && px < f.ema20[i]) -1 else 0
            if (!take(d, Setup.RETRACAO)) return NONE
        }
        if (Setup.REVERSAO in sc.setups) {
            val m = f.move5[i]; val sig = if (f.rejection[i] != 0) f.rejection[i] else if (f.fakeout[i - 1] == 0) f.fakeout[i] else 0   // only the candle that closes back inside
            val d = if (sig > 0 && m <= -sc.reversalStretch) 1 else if (sig < 0 && m >= sc.reversalStretch) -1 else 0
            if (!take(d, Setup.REVERSAO)) return NONE
        }
        if (dir == 0 || !sc.regimeAllows(regime, dir)) return NONE
        val e = EntryConfirmation.evaluate(f, i, dir, v, sideways, regime, c)
        if (setup != Setup.CONSENSO) {
            if (e.grade.ordinal > minGrade.ordinal) return NONE
            if ((if (dir > 0) v.agreeBuy else v.agreeSell) < sc.agreeFloor) return NONE
        }
        return Trig(dir, setup, e.grade)
    }

    private fun reason(f: Features, i: Int, dir: Int, fam: List<FamilyView>, active: Boolean, e: EntryConfirmation.Result, setup: Setup?): String {
        val kind = if (setup != null && setup != Setup.CONSENSO) setup.label else when {
            f.voteOf(f.idx("Qualidade de Rompimento"), i) == dir -> "rompimento"
            f.fakeout[i] == dir -> "falso rompimento contra o lado oposto"
            f.rejection[i] == dir -> "rejeição com pavio longo"
            f.structure[i] == dir -> "continuação da estrutura"
            else -> "consenso dos indicadores"
        }
        val forIt = fam.filter { it.available > 0 && it.toward >= 0.3 }.sortedByDescending { it.toward }.take(3).map { it.group.label.lowercase() }
        val againstIt = fam.filter { it.available > 0 && it.toward <= -0.3 }.sortedBy { it.toward }.take(2).map { it.group.label.lowercase() }
        val sb = StringBuilder(if (active) kind else "sem configuração: " + (e.reasons.take(2).joinToString(", ").ifEmpty { "consenso insuficiente" }))
        if (forIt.isNotEmpty()) sb.append("; a favor: ").append(forIt.joinToString(", "))
        if (againstIt.isNotEmpty()) sb.append("; contra: ").append(againstIt.joinToString(", "))
        return sb.toString()
    }

    internal fun fmt1(x: Double) = String.format(java.util.Locale.US, "%.2f", x).trimEnd('0').trimEnd('.')

    /** Outcome of the trailing rule from candle [i] in direction [d]: (candles held, exit close). Used by the lab to measure durations. */
    fun trailOutcome(f: Features, i: Int, d: Int, trailAtr: Double, maxBars: Int): Pair<Int, Double> {
        val a = f.atr[i]; var best = f.close[i]; val n = f.close.size
        var k = 1
        while (k <= maxBars && i + k < n) {
            val px = f.close[i + k]
            if ((px - best) * d > 0) best = px
            if ((best - px) * d >= trailAtr * a) return k to px
            k++
        }
        val last = minOf(i + maxBars, n - 1)
        return (last - i) to f.close[last]
    }
}

/** How long similar signals lasted in the past, as candle ranges. Never a promise that the price keeps going. */
data class DurationEstimate(
    /** Most likely range (25th to 75th percentile) and expected range (10th to 90th), in M1 candles still to go. */
    val likelyLo: Int, val likelyHi: Int, val lo: Int, val hi: Int,
    val reversalRisk: Level, val why: String, val samples: Int,
) {
    val likely get() = range(likelyLo, likelyHi)
    val expected get() = range(lo, hi)
    private fun range(a: Int, b: Int) = if (b >= DurationModel.MAX) (if (a >= DurationModel.MAX) "acima de ${DurationModel.MAX - 1} candles" else "$a–${DurationModel.MAX}+ candles") else if (a == b) "$a candle" + (if (a > 1) "s" else "") else "$a–$b candles"
}

/**
 * Statistical duration model. Signals are grouped by trend strength (ADX), volatility (ATR percentile) and
 * relative volume; for each group the lab stored how many candles past signals lasted under the trailing
 * rule of [ScalpConfig]. An estimate is the percentile range of that history, conditioned on the candles
 * already elapsed. No history for the instrument or too few samples = no estimate.
 */
object DurationModel {
    const val MAX = 30
    const val MIN_SAMPLES = 200

    fun bucket(f: Features, i: Int, c: EngineConfig): Int {
        val adx = f.adx[i]; val t = if (adx.isNaN() || adx < c.adxLow) 0 else if (adx < c.adxStrong) 1 else 2
        val vol = if (f.atrPct[i].orZero() >= 0.5) 1 else 0
        val rv = if (f.relVol[i].orZero() >= 1.0) 1 else 0
        return t * 4 + vol * 2 + rv
    }

    fun describe(bucket: Int) = listOf("tendência fraca", "tendência moderada", "tendência forte")[bucket / 4] + ", " +
        (if (bucket / 2 % 2 == 1) "volatilidade alta" else "volatilidade baixa") + ", " + (if (bucket % 2 == 1) "volume acima da média" else "volume abaixo da média")

    /** Percentile [q] of the histogram [h] (index 0 = 1 candle) restricted to durations longer than [age], as candles still to go. */
    fun remaining(h: IntArray, age: Int, q: Double): Int {
        var total = 0; for (k in age until h.size) total += h[k]
        if (total == 0) return 0
        var acc = 0; val target = q * total
        for (k in age until h.size) { acc += h[k]; if (acc >= target) return k + 1 - age }
        return h.size - age
    }

    fun estimate(key: String, bucket: Int, age: Int, risk: Int, f: Features, i: Int, c: EngineConfig): DurationEstimate? {
        val h = ScalpStats.duration[key]?.get(bucket) ?: return null
        var n = 0; for (k in minOf(age, h.size) until h.size) n += h[k]
        if (n < MIN_SAMPLES) return null
        val a = minOf(age, h.size - 1)
        val base = ScalpStats.adverse[key]?.get(bucket) ?: return null
        val all = ScalpStats.adverseAll[key] ?: base
        var level = if (base >= all + 0.02) Level.ELEVADO else if (base <= all - 0.02) Level.BAIXO else Level.MODERADO
        if (risk >= c.exitRiskOn) level = Level.ELEVADO else if (risk >= c.attentionRiskOn && level == Level.BAIXO) level = Level.MODERADO
        val why = describe(bucket) + (if (age > 0) "; já decorridos $age candles" else "") + (if (risk >= c.attentionRiskOn) "; risco atual da operação $risk/100" else "") +
            String.format(java.util.Locale.US, "; %d sinais semelhantes no histórico, %.0f%% terminaram no prejuízo", n, base * 100)
        return DurationEstimate(remaining(h, a, 0.25), remaining(h, a, 0.75), remaining(h, a, 0.10), remaining(h, a, 0.90), level, why, n)
    }
}
