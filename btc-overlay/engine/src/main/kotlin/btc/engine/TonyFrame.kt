package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * TRADER TONY — the shared per-tick frame and the market modules that fill it.
 *
 * Tony is a deterministic rule engine. Nothing here is a language model, a learned network or a random draw: every
 * field of the frame is arithmetic on the real candles of the moment, and every threshold is a named constant.
 * The frame is computed ONCE per tick and read by every module of the core (regime, momentum, patterns, consensus,
 * opportunity, entry, targets, management, exits), so no number is calculated twice.
 */

internal object TonyFmt {
    private val BR = Locale("pt", "BR")
    fun n(x: Double, d: Int = 1): String = if (x.isNaN()) "–" else String.format(BR, "%.${d}f", x)
    fun px(x: Double): String = if (x.isNaN()) "–" else String.format(BR, if (abs(x) >= 1000) "%,.0f" else "%,.2f", x)
    fun pct(x: Double): String = if (x.isNaN()) "–" else String.format(BR, "%.0f%%", x * 100)
    fun side(d: Int) = if (d > 0) "COMPRA" else if (d < 0) "VENDA" else "NEUTRO"
    /** Text safe for the one-line persistence formats: the separators are taken out. */
    fun clean(s: String) = s.replace('|', '/').replace('~', '-').replace(';', ',').replace('\n', ' ')
}

/** The nine market regimes Tony tells apart. Each one selects which playbooks may trigger. */
enum class TonyRegime(val label: String) {
    ALTA("TENDÊNCIA DE ALTA"), BAIXA("TENDÊNCIA DE BAIXA"), LATERAL("LATERAL"), CONSOLIDACAO("CONSOLIDAÇÃO"), ROMPIMENTO("ROMPIMENTO"), REVERSAO("REVERSÃO"),
    EXPANSAO("EXPANSÃO DE VOLATILIDADE"), COMPRESSAO("COMPRESSÃO DE VOLATILIDADE"), INSTAVEL("INSTÁVEL");
    /** No direction: the playbooks of the extremes apply, breakouts need confirmation. */
    val range get() = this == LATERAL || this == CONSOLIDACAO || this == COMPRESSAO
    val trend get() = this == ALTA || this == BAIXA
}

enum class TonyMomentum(val label: String) { NEUTRO("SEM MOMENTUM"), EARLY("EARLY MOMENTUM"), STRONG("STRONG MOMENTUM"), EXHAUSTION("MOMENTUM EXHAUSTION"), REVERSAL("MOMENTUM REVERSAL") }

enum class TonyEntryClass(val label: String) { EARLY("EARLY ENTRY"), PRECISION("PRECISION ENTRY"), CONFIRMED("CONFIRMED ENTRY") }

/**
 * The explicit M1 price-action patterns Tony may act on. [rule] is the exact definition, shown to the user and written in the
 * lab report; [withMove] = the entry goes with the last move (so lateness, stretch and exhaustion forbid it), false = it fades one.
 */
enum class TonyPlaybook(val label: String, val entry: TonyEntryClass, val withMove: Boolean, val rule: String) {
    CONTINUACAO("Continuação em pullback", TonyEntryClass.PRECISION, true, "regime de tendência; a mínima (máxima) dos últimos 3 candles tocou a EMA 9 sem perder a EMA 50 por mais de 0,5 ATR; o candle fecha a favor, além da EMA 9 e além do extremo do candle anterior"),
    ROMPIMENTO("Rompimento confirmado", TonyEntryClass.CONFIRMED, true, "fechamento mais de 0,1 ATR além do extremo dos 20 candles anteriores, volume de pelo menos 1,3× a média de 20 (quando há volume), pavio contra de no máximo 40% do candle; nunca em regime instável"),
    REJEICAO("Rejeição no extremo", TonyEntryClass.PRECISION, false, "regime lateral, de consolidação ou de compressão; o candle toca ou fura o extremo dos 20 candles anteriores (até 0,15 ATR de distância), fecha de volta e deixa pavio de pelo menos 50% de um candle de 0,5 ATR ou mais"),
    ACELERACAO("Aceleração inicial", TonyEntryClass.EARLY, true, "momentum no estado EARLY; regime de expansão, rompimento ou tendência do mesmo lado; corpo de pelo menos 0,4 ATR fechando no terço da ponta; volume de pelo menos 1,2× a média (quando há volume)"),
    REVERSAO("Reversão estrutural", TonyEntryClass.CONFIRMED, true, "regime de reversão; fechamento além do último pivô confirmado contra a tendência anterior, com momentum do lado novo e, quando há fluxo medido, agressão de 5 candles não contrária"),
    ARMADILHA("Falso rompimento", TonyEntryClass.PRECISION, false, "fora dos regimes laterais; o candle fura o extremo dos 20 candles anteriores, fecha de volta e deixa pavio de pelo menos 40% de um candle de 0,6 ATR ou mais; nunca contra tendência com momentum forte"),
    CONVERGENCIA("Convergência (Tony básico)", TonyEntryClass.CONFIRMED, true, "só a convergência dos grupos aparece para um lado; alvo fixo de 2 ATR e stop de 1 ATR; existe para medir o que cada módulo acrescenta"),
}

/** One pattern seen on the candle being read. [stopRef] is the structural level that invalidates it; [quality] 0..1 is the pattern's own measurable (wick, margin, body), not a probability. */
class TonyTrigger(val play: TonyPlaybook, val dir: Int, val stopRef: Double, val quality: Double, val note: String)

/** One external source of evidence plugged in by the caller (room machines, Oráculo interpreters...). It is listed in the decision trace; it only weighs in the consensus when [TonyConfig.evidenceWeight] says so, and a [veto] always blocks entries. */
data class TonyEvidence(val name: String, /** -1, 0 or +1. */ val dir: Int, /** 0..1. */ val quality: Double, val veto: Boolean = false, val note: String = "")

/** Minds of one room by side: ready to act and already in an idea. Counts only, so Tony does not depend on the minds' internals. */
data class TonyMindRoom(val name: String, val readyBuy: Int, val readySell: Int, val ideaBuy: Int, val ideaSell: Int)
data class TonyMinds(val rooms: List<TonyMindRoom>) { val buy get() = rooms.sumOf { it.readyBuy + it.ideaBuy }; val sell get() = rooms.sumOf { it.readySell + it.ideaSell } }

/** State of the data feed as the caller measured it. */
data class TonyHealth(val connected: Boolean = true, val stale: Boolean = false, /** Age of the last market update, ms. */ val ageMs: Long = 0) { val ok get() = connected && !stale }

/**
 * Everything Tony receives on one tick: an immutable snapshot the caller fills. [candles] are M1, oldest first; for
 * [TraderTony.step] the last one is the candle that just CLOSED, for [TraderTony.peek] it is the one still forming.
 */
data class TonyInputs(
    val candles: List<Candle>, /** Wall clock, epoch ms. */ val now: Long, val price: Double = candles.lastOrNull()?.close ?: Double.NaN,
    /** The Super Salas reading of the same candles (traders, reviewers, families); null = not available. */ val superView: SuperView? = null,
    /** The plain rooms; used when [superView] is null. */ val rooms: RoomsView? = null,
    val minds: TonyMinds? = null, val oracle: OracleView? = null, val evidence: List<TonyEvidence> = emptyList(),
    val health: TonyHealth = TonyHealth(),
    /** Round-trip cost per unit; NaN = the instrument's default. */ val cost: Double = Double.NaN,
    /** Current bid-ask spread in price units; NaN = not known (then no spread rule applies). */ val spread: Double = Double.NaN,
    /** Highest and lowest trade since the previous tick; NaN = only [price] is known. */ val high: Double = Double.NaN, val low: Double = Double.NaN,
    /** `System.nanoTime()` when the market event reached the app; 0 = not measured. */ val receivedNs: Long = 0)

/** What the other engines said on this tick, reduced to what Tony's consensus reads. Built by [of]; the lab builds it from its arrays. */
class TonySources(
    /** Side of each of the 30 room families (styles) after the reviewers: votes a reviewer disagreed with do not count. */ val fam: ByteArray,
    val hasRooms: Boolean, val roomsDir: Int, val superDir: Int,
    /** Side of the Oráculo's weighted consensus; [ABSENT] = no Oráculo reading. */ val oracleDir: Int,
    /** Side of the operation the Oráculo is following (0 = none). Reported only: Tony never copies it. */ val oracleOp: Int = 0,
    val mindsBuy: Int = -1, val mindsSell: Int = -1, val evidence: List<TonyEvidence> = emptyList()) {
    companion object {
        const val ABSENT = 2
        val NONE = TonySources(ByteArray(SuperRooms.FAMILIES), false, 0, 0, ABSENT)
        /** A family's side from its five variants: buys minus sells among the votes that survive, at least [SuperRooms.FAMILY_MIN_NET]. */
        fun families(sv: SuperView): ByteArray { val out = ByteArray(SuperRooms.FAMILIES)
            for (r in sv.rooms) for (fm in 0 until SuperRooms.ROOM_FAMILIES) { var net = 0
                for (k in 0 until SuperRooms.VARIANTS) { val p = r.pairs[fm * SuperRooms.VARIANTS + k]; if (p.available && p.dir != 0 && p.verdict == Verdict.AGREE) net += p.dir }
                out[r.index * SuperRooms.ROOM_FAMILIES + fm] = (if (net >= SuperRooms.FAMILY_MIN_NET) 1 else if (-net >= SuperRooms.FAMILY_MIN_NET) -1 else 0).toByte() }
            return out }
        /** The same from the plain rooms, where no reviewer exists: every vote counts. */
        fun families(rv: RoomsView): ByteArray { val out = ByteArray(SuperRooms.FAMILIES)
            for (r in rv.rooms) { if (r.votes.size < Rooms.SIZE) continue
                for (fm in 0 until SuperRooms.ROOM_FAMILIES) { var net = 0; for (k in 0 until SuperRooms.VARIANTS) { val v = r.votes[fm * SuperRooms.VARIANTS + k]; if (v.available) net += v.dir }
                    out[r.index * SuperRooms.ROOM_FAMILIES + fm] = (if (net >= SuperRooms.FAMILY_MIN_NET) 1 else if (-net >= SuperRooms.FAMILY_MIN_NET) -1 else 0).toByte() } }
            return out }
        fun of(inp: TonyInputs): TonySources { val sv = inp.superView; val rv = inp.rooms; val o = inp.oracle
            return TonySources(if (sv != null) families(sv) else if (rv != null) families(rv) else ByteArray(SuperRooms.FAMILIES), sv != null || rv != null, sv?.base?.dir ?: rv?.dir ?: 0, sv?.dir ?: rv?.dir ?: 0,
                o?.consensus?.dir ?: ABSENT, o?.op?.dir ?: 0, inp.minds?.buy ?: -1, inp.minds?.sell ?: -1, inp.evidence) }
    }
}

/** Volume-weighted average price of the current UTC day, from the candles' own volume. Fed one closed candle at a time. */
class TonySession {
    private var day = Long.MIN_VALUE; private var pv = 0.0; private var vol = 0.0; private var last = Long.MIN_VALUE
    fun add(c: Candle) { if (c.openTime <= last) return; last = c.openTime; val d = c.openTime / 86_400_000L; if (d != day) { day = d; pv = 0.0; vol = 0.0 }
        if (c.volume > 0) { pv += (c.high + c.low + c.close) / 3 * c.volume; vol += c.volume } }
    /** NaN while the day has no volume (instruments without a volume feed never get one). */
    val vwap get() = if (vol > 0) pv / vol else Double.NaN
    val lastTime get() = last
}

/**
 * Runs each module of a tick under a guard: an exception marks the module "indisponível" for the tick and the core decides with
 * the rest; a module that overruns its time budget [TRIP] ticks in a row is skipped for the next [SKIP] ticks, so a slow module
 * cannot stall the decisions. A budget of 0 switches the time rule off (the lab does, so that its results do not depend on the machine).
 */
class TonyGuard(private val budgetMicros: Long, private val probe: ((String) -> Unit)? = null) {
    val micros = LongArray(NAMES.size); val failed = BooleanArray(NAMES.size)
    private val overruns = IntArray(NAMES.size); private val skip = IntArray(NAMES.size)
    fun run(k: Int, body: () -> Unit) {
        if (skip[k] > 0) { skip[k]--; failed[k] = true; micros[k] = 0; return }
        val t = System.nanoTime()
        try { probe?.invoke(NAMES[k]); body(); failed[k] = false } catch (e: Exception) { failed[k] = true }
        val us = (System.nanoTime() - t) / 1000; micros[k] = us
        if (budgetMicros > 0 && us > budgetMicros) { if (++overruns[k] >= TRIP) { skip[k] = SKIP; overruns[k] = 0 } } else overruns[k] = 0
    }
    /** Names of the modules that did not deliver on the last tick. */
    fun down(): List<String> = NAMES.indices.filter { failed[it] }.map { NAMES[it] }
    companion object {
        const val MARKET = 0; const val STRUCTURE = 1; const val MOMENTUM = 2; const val VOLUME = 3; const val REGIME = 4; const val PATTERNS = 5; const val CONSENSUS = 6; const val OPPORTUNITY = 7; const val MANAGEMENT = 8
        val NAMES = arrayOf("mercado", "estrutura", "momentum", "volume e liquidez", "regime", "padrões", "consenso", "oportunidades", "gestão")
        const val TRIP = 3; const val SKIP = 30
    }
}

/**
 * One tick of the market as Tony's modules see it. Filled by [build]; read-only for everybody else. Distances called "ATR" are
 * in units of [atr] (ATR 14 of the candle read); a "side" is +1 buy, -1 sell, 0 none.
 */
class TonyFrame {
    // ---- market intelligence ----
    /** Open time of the candle read and whether it had closed. */
    @JvmField var time = 0L; @JvmField var closed = true
    @JvmField var price = 0.0; @JvmField var open = 0.0; @JvmField var high = 0.0; @JvmField var low = 0.0; @JvmField var prevHigh = 0.0; @JvmField var prevLow = 0.0
    @JvmField var atr = 0.0
    /** ATR as % of the price, and its bucket by the Super Salas cuts (0 low, 1 medium, 2 high). */
    @JvmField var atrPct = 0.0; @JvmField var volCtx = 0
    /** ATR 14 divided by the mean true range of 100 candles: above 1 volatility is expanding, below 1 compressing. */
    @JvmField var atrRatio = 1.0
    /** Kaufman efficiency of 30 candles and least-squares slopes of 8 and 30 candles in ATR per candle. */
    @JvmField var er30 = 0.0; @JvmField var slope8 = 0.0; @JvmField var slope30 = 0.0
    @JvmField var ema9 = 0.0; @JvmField var ema21 = 0.0; @JvmField var ema50 = 0.0
    /** Change of the EMA 50 over 10 candles, in ATR. */
    @JvmField var ema50Drift = 0.0
    /** Body of the candle in ATR (signed), its range in ATR, and the upper and lower wick as a share of the range. */
    @JvmField var body = 0.0; @JvmField var range = 0.0; @JvmField var wickUp = 0.0; @JvmField var wickDown = 0.0
    /** Large bodies that alternated direction in the last 6 candles. */
    @JvmField var whips = 0
    // ---- structure ----
    /** Highest high and lowest low of the 20 candles before this one, and the range of the last 12. */
    @JvmField var hi20 = Double.NaN; @JvmField var lo20 = Double.NaN; @JvmField var range12 = Double.NaN
    /** Last two confirmed pivots on each side (fractal of 2 candles each side); NaN when not found in 60 candles. */
    @JvmField var swingHigh = Double.NaN; @JvmField var swingLow = Double.NaN; @JvmField var prevSwingHigh = Double.NaN; @JvmField var prevSwingLow = Double.NaN
    /** +1 higher highs and higher lows, -1 lower highs and lower lows, 0 anything else. */
    @JvmField var structure = 0
    /** Lowest low and highest high of the last 3 candles (the pullback of a continuation). */
    @JvmField var low3 = 0.0; @JvmField var high3 = 0.0
    /** Real levels above and below the price, nearest first: recent extremes, round numbers, pivots and the session VWAP, at least 0.3 ATR away and apart. */
    @JvmField var up: DoubleArray = EMPTY; @JvmField var down: DoubleArray = EMPTY
    /** Side of a breakout of the prior 20-candle extreme within the last 3 candles that is still held (0 = none), and whether the range it left was tight. */
    @JvmField var breakDir = 0; @JvmField var breakTight = false
    // ---- momentum and acceleration ----
    /** Mean move of the last 3 candles in ATR per candle, the same 3 candles earlier, and their difference. */
    @JvmField var speed = 0.0; @JvmField var prevSpeed = 0.0; @JvmField var accel = 0.0
    @JvmField var run = 0; @JvmField var rsi7 = 50.0
    /** Distance of the price from the EMA 9 in ATR (signed). */
    @JvmField var stretch9 = 0.0
    /** How far the price already travelled from the opposite extreme of the last 5 candles, in ATR, for a buy and for a sell. */
    @JvmField var ranUp = 0.0; @JvmField var ranDown = 0.0
    @JvmField var momentum = TonyMomentum.NEUTRO; @JvmField var mDir = 0
    // ---- liquidity and volume (NaN = the feed has no such field) ----
    /** Volume of the candle over the mean of the 20 before it. */
    @JvmField var relVol = Double.NaN
    /** Share of the volume bought by aggressors in 1 and in 5 candles. */
    @JvmField var buyShare1 = Double.NaN; @JvmField var buyShare5 = Double.NaN
    /** Perpetual minus spot move over 3 candles, in ATR. */
    @JvmField var perpLead = Double.NaN
    @JvmField var vwap = Double.NaN
    // ---- regime and patterns ----
    @JvmField var regime = TonyRegime.LATERAL; @JvmField var regimeDir = 0
    @JvmField var triggers: Array<TonyTrigger> = NO_TRIGGERS
    // ---- sources and health ----
    @JvmField var src: TonySources = TonySources.NONE
    /** Share of the data and modules this tick could use, 0..1. */
    @JvmField var quality = 1.0

    fun ran(dir: Int) = if (dir > 0) ranUp else ranDown
    /** Nearest level on the side of [dir]; NaN when none is known. */
    fun obstacle(dir: Int) = (if (dir > 0) up else down).firstOrNull() ?: Double.NaN
    /** Aggressor pressure on the side of [dir] over 5 candles, -0.5..0.5; NaN when not measurable. */
    fun pressure(dir: Int) = if (buyShare5.isNaN()) Double.NaN else (buyShare5 - 0.5) * dir

    companion object {
        private val EMPTY = DoubleArray(0); private val NO_TRIGGERS = emptyArray<TonyTrigger>()
        /** Candles [build] needs. */
        const val CANDLES = RoomCtx.WINDOW
        // momentum
        const val SPEED_MIN = 0.12; const val SPEED_STRONG = 0.35; const val SPEED_TURN = 0.25; const val ACCEL_EARLY = 0.12; const val ACCEL_FADE = 0.15; const val QUIET = 0.15; const val EARLY_RAN = 1.5
        const val RUN_LONG = 4; const val STRETCH_EXT = 1.5; const val RSI_EXT = 80.0; const val WICK_EXT = 0.4
        // regime
        const val WHIP_BODY = 0.7; const val WHIPS = 3; const val ATR_WILD = 3.0; const val ATR_EXPAND = 1.5; const val ATR_COMPRESS = 0.65; const val TIGHT_RANGE = 5.0; const val NARROW12 = 3.0
        const val TREND_ER = 0.30; const val TREND_SLOPE = 0.04; const val DRIFT = 0.5
        // patterns
        const val BREAK_MARGIN = 0.1; const val BREAK_VOL = 1.3; const val BREAK_WICK = 0.4; const val REJECT_WICK = 0.5; const val REJECT_RANGE = 0.5; const val REJECT_NEAR = 0.15
        const val ACCEL_BODY = 0.4; const val ACCEL_VOL = 1.2; const val TRAP_WICK = 0.4; const val TRAP_RANGE = 0.6; const val PULL_EMA50 = 0.5; const val LEVEL_GAP = 0.3

        private inline fun g(guard: TonyGuard?, k: Int, crossinline body: () -> Unit): Boolean = if (guard == null) { body(); true } else { guard.run(k) { body() }; !guard.failed[k] }
        private fun c01(x: Double) = if (x.isNaN()) 0.0 else x.coerceIn(0.0, 1.0)

        /**
         * Builds the frame of the last candle of [candles] ([CANDLES] or more; fewer gives null). [rv] lends its real levels so they are
         * not found twice; without it the plain rooms are read here. Returns null when the market numbers themselves cannot be computed.
         */
        fun build(candles: List<Candle>, closed: Boolean, src: TonySources, rv: RoomsView?, vwap: Double, guard: TonyGuard? = null): TonyFrame? {
            if (candles.size < RoomCtx.MIN_BARS) return null
            val x = try { RoomCtx(candles) } catch (e: Exception) { return null }
            if (!x.ready || !(x.atr > 0.0)) return null
            val f = TonyFrame(); val i = x.i; val a = x.atr; val c = x.c[i]
            f.time = candles[candles.size - 1].openTime; f.closed = closed; f.src = src; f.vwap = vwap
            if (!g(guard, TonyGuard.MARKET) {
                f.price = c; f.open = x.o[i]; f.high = x.h[i]; f.low = x.l[i]; f.prevHigh = x.h[i - 1]; f.prevLow = x.l[i - 1]; f.atr = a; f.atrPct = a / c * 100
                f.volCtx = if (f.atrPct >= SuperRoomStats.volCuts[1]) 2 else if (f.atrPct >= SuperRoomStats.volCuts[0]) 1 else 0
                var tr = 0.0; for (k in i - 99..i) tr += max(x.h[k] - x.l[k], max(abs(x.h[k] - x.c[k - 1]), abs(x.l[k] - x.c[k - 1])))
                f.atrRatio = if (tr > 0) a / (tr / 100) else 1.0
                f.er30 = x.er(30); f.slope8 = x.slope(8) / a; f.slope30 = x.slope(30) / a; f.ema9 = x.ema(9); f.ema21 = x.ema(21); f.ema50 = x.ema(50); f.ema50Drift = (x.ema(50) - x.ema(50, 10)) / a
                val rg = x.h[i] - x.l[i]; f.body = (c - x.o[i]) / a; f.range = rg / a
                f.wickUp = if (rg > 0) (x.h[i] - max(x.o[i], c)) / rg else 0.0; f.wickDown = if (rg > 0) (min(x.o[i], c) - x.l[i]) / rg else 0.0
                var w = 0; for (k in i - 4..i) { val b1 = x.c[k] - x.o[k]; val b0 = x.c[k - 1] - x.o[k - 1]; if (b1 * b0 < 0 && abs(b1) >= WHIP_BODY * a && abs(b0) >= WHIP_BODY * a) w++ }; f.whips = w
            }) return null
            g(guard, TonyGuard.STRUCTURE) {
                f.hi20 = x.hi(20); f.lo20 = x.lo(20); f.range12 = (x.hi(12, 0) - x.lo(12, 0)) / a
                f.low3 = min(x.l[i], min(x.l[i - 1], x.l[i - 2])); f.high3 = max(x.h[i], max(x.h[i - 1], x.h[i - 2]))
                var nh = 0; var nl = 0; var j = i - 2
                while (j >= i - 60 && (nh < 2 || nl < 2)) {
                    if (nh < 2 && x.h[j] > x.h[j - 1] && x.h[j] > x.h[j - 2] && x.h[j] > x.h[j + 1] && x.h[j] > x.h[j + 2]) { if (nh == 0) f.swingHigh = x.h[j] else f.prevSwingHigh = x.h[j]; nh++ }
                    if (nl < 2 && x.l[j] < x.l[j - 1] && x.l[j] < x.l[j - 2] && x.l[j] < x.l[j + 1] && x.l[j] < x.l[j + 2]) { if (nl == 0) f.swingLow = x.l[j] else f.prevSwingLow = x.l[j]; nl++ }
                    j-- }
                f.structure = if (nh == 2 && nl == 2) { if (f.swingHigh > f.prevSwingHigh && f.swingLow > f.prevSwingLow) 1 else if (f.swingHigh < f.prevSwingHigh && f.swingLow < f.prevSwingLow) -1 else 0 } else 0
                for (b in 0..2) { val top = x.hi(20, b + 1); val bot = x.lo(20, b + 1)
                    if (x.c[i - b] > top && c > top) { f.breakDir = 1; f.breakTight = top - bot <= TIGHT_RANGE * a; break }
                    if (x.c[i - b] < bot && c < bot) { f.breakDir = -1; f.breakTight = top - bot <= TIGHT_RANGE * a; break } }
                val base = rv ?: Rooms.evaluate(x, f.time, emptyMap()); val gap = LEVEL_GAP * a
                fun merge(own: List<Double>, extra: DoubleArray, up: Boolean): DoubleArray { val all = ArrayList<Double>(own.size + extra.size); all.addAll(own)
                    for (v in extra) if (!v.isNaN() && (if (up) v > c + gap else v < c - gap)) all += v
                    if (up) all.sort() else all.sortDescending()
                    val o = ArrayList<Double>(5); for (v in all) if (o.size < 5 && o.none { abs(it - v) < gap }) o += v
                    return DoubleArray(o.size) { o[it] } }
                val extra = doubleArrayOf(f.swingHigh, f.prevSwingHigh, f.swingLow, f.prevSwingLow, vwap)
                f.up = merge(base?.levelsUp ?: emptyList(), extra, true); f.down = merge(base?.levelsDown ?: emptyList(), extra, false)
            }
            g(guard, TonyGuard.MOMENTUM) {
                f.speed = (c - x.c[i - 3]) / (3 * a); f.prevSpeed = (x.c[i - 3] - x.c[i - 6]) / (3 * a); f.accel = f.speed - f.prevSpeed; f.run = x.run; f.rsi7 = x.rsi(7); f.stretch9 = (c - x.ema(9)) / a
                var lo5 = x.l[i]; var hi5 = x.h[i]; for (k in i - 4 until i) { lo5 = min(lo5, x.l[k]); hi5 = max(hi5, x.h[k]) }
                f.ranUp = (c - lo5) / a; f.ranDown = (hi5 - c) / a
                val d = if (f.speed >= SPEED_MIN) 1 else if (f.speed <= -SPEED_MIN) -1 else 0; f.mDir = d
                val sp = abs(f.speed); val acc = f.accel * d
                // an extreme RSI alone never marks exhaustion: the move must be decelerating AND extended (long run, far from the mean, rejected, or RSI at the edge)
                val extended = abs(f.run) >= RUN_LONG || f.stretch9 * d >= STRETCH_EXT || (if (d > 0) f.wickUp else f.wickDown) >= WICK_EXT || (if (d > 0) f.rsi7 >= RSI_EXT else f.rsi7 <= 100 - RSI_EXT)
                f.momentum = when {
                    d == 0 -> TonyMomentum.NEUTRO
                    sp >= SPEED_TURN && f.prevSpeed * d <= -SPEED_TURN -> TonyMomentum.REVERSAL
                    sp >= 0.2 && acc <= -ACCEL_FADE && extended -> TonyMomentum.EXHAUSTION
                    sp >= SPEED_STRONG && acc > -0.1 -> TonyMomentum.STRONG
                    sp < SPEED_STRONG && acc >= ACCEL_EARLY && abs(f.prevSpeed) < QUIET && f.ran(d) <= EARLY_RAN -> TonyMomentum.EARLY
                    else -> TonyMomentum.NEUTRO }
            }
            g(guard, TonyGuard.VOLUME) {
                val va = x.volAvg(20); f.relVol = if (va > 0) x.v[i] / va else Double.NaN
                f.buyShare1 = x.buyShare(1); f.buyShare5 = x.buyShare(5); val pl = x.perpLead(3); f.perpLead = if (pl.isNaN()) Double.NaN else pl / a
            }
            val structOk = guard == null || !guard.failed[TonyGuard.STRUCTURE]; val momOk = guard == null || !guard.failed[TonyGuard.MOMENTUM]
            val regimeOk = g(guard, TonyGuard.REGIME) {
                val trendUp = f.er30 >= TREND_ER && f.slope30 >= TREND_SLOPE && c > f.ema50; val trendDown = f.er30 >= TREND_ER && f.slope30 <= -TREND_SLOPE && c < f.ema50
                val revDown = (f.momentum == TonyMomentum.REVERSAL && f.mDir < 0 && f.slope30 >= TREND_SLOPE) || (!f.swingLow.isNaN() && c < f.swingLow && f.slope30 >= TREND_SLOPE)
                val revUp = (f.momentum == TonyMomentum.REVERSAL && f.mDir > 0 && f.slope30 <= -TREND_SLOPE) || (!f.swingHigh.isNaN() && c > f.swingHigh && f.slope30 <= -TREND_SLOPE)
                when {
                    !structOk || !momOk -> { f.regime = TonyRegime.INSTAVEL; f.regimeDir = 0 }
                    f.whips >= WHIPS || f.atrRatio >= ATR_WILD -> { f.regime = TonyRegime.INSTAVEL; f.regimeDir = 0 }
                    f.breakDir != 0 && f.breakTight -> { f.regime = TonyRegime.ROMPIMENTO; f.regimeDir = f.breakDir }
                    revDown || revUp -> { f.regime = TonyRegime.REVERSAO; f.regimeDir = if (revUp) 1 else -1 }
                    f.atrRatio >= ATR_EXPAND -> { f.regime = TonyRegime.EXPANSAO; f.regimeDir = f.mDir }
                    f.atrRatio <= ATR_COMPRESS && f.range12 <= NARROW12 -> { f.regime = TonyRegime.COMPRESSAO; f.regimeDir = 0 }
                    trendUp -> { f.regime = TonyRegime.ALTA; f.regimeDir = 1 }
                    trendDown -> { f.regime = TonyRegime.BAIXA; f.regimeDir = -1 }
                    abs(f.ema50Drift) >= DRIFT -> { f.regime = TonyRegime.CONSOLIDACAO; f.regimeDir = 0 }
                    else -> { f.regime = TonyRegime.LATERAL; f.regimeDir = 0 }
                }
            }
            if (!regimeOk) { f.regime = TonyRegime.INSTAVEL; f.regimeDir = 0 }
            g(guard, TonyGuard.PATTERNS) {
                if (!structOk || !momOk) return@g
                val out = ArrayList<TonyTrigger>(2); val hasVol = !f.relVol.isNaN(); val rg = f.regime
                fun n(x: Double, k: Int = 1) = TonyFmt.n(x, k)
                fun px(x: Double) = TonyFmt.px(x)
                for (d in intArrayOf(1, -1)) {
                    val ext = if (d > 0) f.hi20 else f.lo20; val opp = if (d > 0) f.lo20 else f.hi20
                    val wickFor = if (d > 0) f.wickDown else f.wickUp; val wickAgainst = if (d > 0) f.wickUp else f.wickDown
                    val pull = if (d > 0) f.low3 else f.high3; val prevExt = if (d > 0) f.prevHigh else f.prevLow
                    // 1. continuation after a pullback, with the trend
                    if (rg.trend && f.regimeDir == d && (pull - f.ema9) * d <= 0.1 * a && (pull - f.ema50) * d >= -PULL_EMA50 * a && (c - f.ema9) * d > 0 && (c - prevExt) * d > 0 && f.body * d > 0)
                        out += TonyTrigger(TonyPlaybook.CONTINUACAO, d, pull, c01((c - prevExt) * d / a / 0.3) * 0.5 + c01(f.er30 / 0.5) * 0.5, "pullback até ${px(pull)} na EMA 9 e fechamento a favor em ${f.regime.label.lowercase()} (eficiência ${n(f.er30, 2)})")
                    // 2. confirmed breakout
                    if (rg != TonyRegime.INSTAVEL && (c - ext) * d > BREAK_MARGIN * a && (!hasVol || f.relVol >= BREAK_VOL) && wickAgainst <= BREAK_WICK)
                        out += TonyTrigger(TonyPlaybook.ROMPIMENTO, d, ext, c01((c - ext) * d / a / 0.5) * 0.5 + (if (hasVol) c01(f.relVol / 2) * 0.5 else 0.25), "fechamento ${n((c - ext) * d / a)} ATR além de ${px(ext)}" + (if (hasVol) ", volume ${n(f.relVol)}× a média" else ", volume não disponível"))
                    // 3. rejection at the extreme of a range (the buy is at the low)
                    val far = if (d > 0) f.low else f.high
                    if (rg.range && (far - opp) * d <= REJECT_NEAR * a && (c - opp) * d > 0 && wickFor >= REJECT_WICK && f.range >= REJECT_RANGE)
                        out += TonyTrigger(TonyPlaybook.REJEICAO, d, far, c01(wickFor), "rejeição em ${px(opp)}: pavio de ${TonyFmt.pct(wickFor)} do candle em regime ${f.regime.label.lowercase()}")
                    // 4. early acceleration
                    if (f.momentum == TonyMomentum.EARLY && f.mDir == d && (rg == TonyRegime.EXPANSAO || (rg == TonyRegime.ROMPIMENTO && f.regimeDir == d) || (rg.trend && f.regimeDir == d)) && f.body * d >= ACCEL_BODY && wickAgainst <= 0.3 && (!hasVol || f.relVol >= ACCEL_VOL))
                        out += TonyTrigger(TonyPlaybook.ACELERACAO, d, if (d > 0) f.low else f.high, c01(f.accel * d / 0.3) * 0.5 + c01(f.body * d) * 0.5, "aceleração de ${n(f.accel * d, 2)} ATR por candle saindo de mercado parado, corpo de ${n(f.body * d)} ATR")
                    // 5. structural reversal
                    val pivot = if (d > 0) f.swingHigh else f.swingLow; val flow = f.pressure(d)
                    if (rg == TonyRegime.REVERSAO && f.regimeDir == d && !pivot.isNaN() && (c - pivot) * d > 0 && f.mDir == d && f.momentum != TonyMomentum.EXHAUSTION && (flow.isNaN() || flow >= 0.0))
                        out += TonyTrigger(TonyPlaybook.REVERSAO, d, if (d > 0) f.low3 else f.high3, c01(abs(f.speed) / 0.4), "fechamento além do pivô ${px(pivot)} contra a tendência anterior" + (if (flow.isNaN()) "" else ", agressão de 5 candles em ${TonyFmt.pct(f.buyShare5)} de compra"))
                    // 6. failed breakout (the sell is at the high that was pierced)
                    if (!rg.range && rg != TonyRegime.INSTAVEL && (far - opp) * d < 0 && (c - opp) * d > 0 && wickFor >= TRAP_WICK && f.range >= TRAP_RANGE && !(rg.trend && f.regimeDir == -d && f.momentum == TonyMomentum.STRONG))
                        out += TonyTrigger(TonyPlaybook.ARMADILHA, d, far, c01(wickFor / 0.6), "furou ${px(opp)} e fechou de volta: pavio de ${TonyFmt.pct(wickFor)} do candle")
                }
                if (out.isNotEmpty()) f.triggers = out.toTypedArray()
            }
            var have = 0; var of = 0
            fun q(ok: Boolean) { of++; if (ok) have++ }
            q(!f.relVol.isNaN()); q(!f.buyShare5.isNaN()); q(!f.perpLead.isNaN()); q(src.hasRooms); q(src.oracleDir != TonySources.ABSENT); q(structOk); q(momOk); q(regimeOk)
            f.quality = have.toDouble() / of
            return f
        }
    }
}
