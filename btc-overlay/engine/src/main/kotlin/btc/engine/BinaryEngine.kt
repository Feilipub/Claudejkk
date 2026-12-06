package btc.engine

import kotlin.math.abs
import kotlin.math.sqrt

/** One second of the market: open time in ms, last price, volume and the part of it bought by aggressors. */
class Sec(val t: Long, val c: Double, val v: Double, val tb: Double)

/** The four families of rule the binary lab compares. Each reads only seconds that already closed. */
enum class BinFamily(val label: String, val flow: Boolean, val sign: Int, val text: String) {
    MOM("Continuação", false, 1, "segue o lado para onde o preço andou"),
    REV("Reversão", false, -1, "vai contra o lado para onde o preço andou"),
    FLOW("Fluxo", true, 1, "segue o lado para onde o preço mais vezes se mexeu"),
    ANTIFLOW("Contra o fluxo", true, -1, "vai contra o lado para onde o preço mais vezes se mexeu"),
}

/** A rule = a family and a window of [k] seconds before the close of the minute. */
data class BinRule(val family: BinFamily, val k: Int) {
    val label get() = family.label + " " + (if (k >= 60) "${k / 60} min" else "$k s")
    val text get() = family.text + " nos últimos " + (if (k >= 60) "${k / 60} minuto(s)" else "$k segundos")
    val code get() = family.name + k
    companion object { fun of(code: String): BinRule { val f = BinFamily.entries.first { code.startsWith(it.name) && code.substring(it.name.length).all(Char::isDigit) }; return BinRule(f, code.substring(f.name.length).toInt()) } }
}

/**
 * The signal for one 30-second operation, issued at the close of a 1-minute candle.
 * [dir] +1 = ACIMA (call), -1 = ABAIXO (put), 0 = no signal (no data or no movement at all to read).
 * [cell] indexes [BinaryStats.cells]: the measured hit rate of signals like this one. Nothing here is a probability forecast.
 */
class BinarySignal(val time: Long, val dir: Int, val price: Double, val cell: Int, val strength: Double, val agree: Boolean, val reasons: List<String>, val note: String) {
    val command get() = if (dir > 0) "ACIMA" else if (dir < 0) "ABAIXO" else "SEM SINAL"
}

/**
 * What the lab chose and measured for one asset. [cells]: per strength third × agreement, [n selection, hit selection, n test, hit test, ties test];
 * [all]: the same for every signal; [byDelay]: seconds between signal and entry -> [n, hit] on the test; [rules]: code -> [hit selection, hit test, n test].
 */
class BinPairStats(val primary: BinRule, val secondary: BinRule, val cut1: Double, val cut2: Double, val period: String, val selection: String,
    val cells: List<DoubleArray>, val all: DoubleArray, val byDelay: Map<Int, DoubleArray>, val rules: Map<String, DoubleArray>, val verdict: String)

/** The result of one signal once its 30 seconds passed. */
enum class BinOutcome(val label: String) { WIN("ACERTOU"), LOSS("ERROU"), TIE("EMPATE"), UNKNOWN("SEM PREÇO") }

/**
 * Signals for 30-second binary operations from 1-second price data. For currency pairs the "volume" of a second is 1 when the price changed and the "buy" part is 1 when it went up. The rule and its cuts are not chosen here:
 * they come from [BinaryStats] (one [BinPairStats] per asset), written by `BinaryLabKt` from real data. This object only applies them.
 */
object BinaryEngine {
    /** Seconds of history a signal needs. */
    const val NEED = 300
    const val EXPIRY_SEC = 30
    /** At most this many of the last [NEED] seconds may be missing from the feed. */
    const val MAX_MISSING = 30
    val KS = intArrayOf(1, 3, 5, 10, 15, 30, 60, 120, 300)
    val RULES: List<BinRule> = BinFamily.entries.flatMap { f -> KS.filter { !f.flow || it >= 5 }.map { BinRule(f, it) } }

    /** Signed value of [rule] at index [e] (the last closed second). [c] = price per second, [cv]/[cb] = cumulative volume and taker-buy volume. */
    fun value(c: DoubleArray, cv: DoubleArray, cb: DoubleArray, e: Int, rule: BinRule): Double {
        val k = rule.k; if (e - k < 0) return 0.0
        return if (rule.family.flow) { val vv = cv[e] - cv[e - k]; if (vv > 0) ((cb[e] - cb[e - k]) / vv - 0.5) * rule.family.sign else 0.0 }
        else (c[e] - c[e - k]) * rule.family.sign
    }
    /** Standard deviation of the 1-second price changes over the [NEED] seconds ending at [e]. */
    fun sigma(c: DoubleArray, e: Int): Double { val a = maxOf(1, e - NEED + 1); var s = 0.0; var q = 0.0; var n = 0
        for (i in a..e) { val d = c[i] - c[i - 1]; s += d; q += d * d; n++ }
        if (n < 2) return 0.0; val m = s / n; return sqrt(maxOf(0.0, q / n - m * m)) }
    /** How large the reading is, comparable across moments: price moves in units of what the last five minutes usually move in [k] seconds; flow as 0..1. */
    fun strength(c: DoubleArray, e: Int, rule: BinRule, value: Double): Double =
        if (rule.family.flow) abs(value) * 2 else { val s = sigma(c, e) * sqrt(rule.k.toDouble()); if (s > 0) abs(value) / s else 0.0 }
    fun sign(x: Double) = if (x > 0) 1 else if (x < 0) -1 else 0
    /** Cell of [BinaryStats.cells]: strength third (0 weak, 1 medium, 2 strong) × whether the second rule agrees. */
    fun cell(strength: Double, agree: Boolean, cut1: Double, cut2: Double) = (if (strength >= cut2) 2 else if (strength >= cut1) 1 else 0) * 2 + (if (agree) 0 else 1)

    /**
     * The signal at [minuteEnd] (ms, a minute boundary) from [secs], the seconds received so far in any order. Seconds after the boundary are ignored,
     * so a late call cannot read the future; a second with no trade repeats the last price, as on the exchange.
     */
    fun signal(secs: List<Sec>, minuteEnd: Long, st: BinPairStats): BinarySignal = signal(secs, minuteEnd, st.primary, st.secondary, st.cut1, st.cut2)
    fun signal(secs: List<Sec>, minuteEnd: Long, primary: BinRule, secondary: BinRule, cut1: Double, cut2: Double): BinarySignal {
        val n = NEED + 1; val c = DoubleArray(n) { Double.NaN }; val v = DoubleArray(n); val b = DoubleArray(n); val first = minuteEnd - n * 1000L; var have = 0
        for (s in secs) { val i = ((s.t - first) / 1000).toInt(); if (s.t >= first && i in 0 until n && s.t % 1000 == 0L && s.c > 0) { if (c[i].isNaN()) have++; c[i] = s.c; v[i] = s.v; b[i] = s.tb } }
        if (n - have > MAX_MISSING || c[n - 1].isNaN() && c[n - 2].isNaN()) return BinarySignal(minuteEnd, 0, c[n - 1], -1, 0.0, false, emptyList(), "dados insuficientes: ${n - have} de $n segundos faltando")
        var lastSeen = Double.NaN; for (i in 0 until n) { if (c[i].isNaN()) c[i] = lastSeen else lastSeen = c[i] }
        var f = n - 1; while (f >= 0 && !c[f].isNaN()) f--; if (f >= 0) { val fill = c[f + 1]; for (i in 0..f) c[i] = fill }
        val cv = DoubleArray(n); val cb = DoubleArray(n); var sv = 0.0; var sb = 0.0; for (i in 0 until n) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
        val e = n - 1; val pv = value(c, cv, cb, e, primary); val qv = value(c, cv, cb, e, secondary); var dir = sign(pv); val st = strength(c, e, primary, pv)
        val reasons = ArrayList<String>(); val agree = dir != 0 && sign(qv) == dir
        fun say(r: BinRule, x: Double): String { val raw = x * r.family.sign
            return r.label + ": " + (if (r.family.flow) "${TonyFmt.n((raw + 0.5) * 100, 0)}% das mudanças de preço foram para cima" else "preço andou ${String.format(java.util.Locale("pt", "BR"), "%+.2f", raw)}") + " → " + (if (sign(x) > 0) "ACIMA" else if (sign(x) < 0) "ABAIXO" else "sem lado") }
        reasons += say(primary, pv); reasons += say(secondary, qv) + (if (dir != 0) (if (agree) " (confirma)" else " (não confirma)") else "")
        var note = ""
        if (dir == 0) { dir = sign(qv); if (dir != 0) note = "regra principal sem leitura; lado da segunda regra" }
        // a price that stood still in the rule's window still moved before it: the same family on longer windows gives a side, marked as the weakest reading
        if (dir == 0 && !primary.family.flow) for (k in KS) if (k > primary.k) { val x = value(c, cv, cb, e, BinRule(primary.family, k)); if (x != 0.0) { dir = sign(x); val r = BinRule(primary.family, k); reasons += say(r, x) + " (janela maior: leitura fraca)"; note = "preço parado na janela da regra; lado pela janela de ${r.label.substringAfter(' ')}"; break } }
        if (dir == 0) note = "preço parado há 5 minutos: nada para ler"
        return BinarySignal(minuteEnd, dir, c[e], if (dir == 0) -1 else cell(st, agree, cut1, cut2), st, agree, reasons, note)
    }
    /** Result of an operation in direction [dir] entered at [entry] and closed at [exit]. An equal price is a tie, reported apart. */
    fun outcome(dir: Int, entry: Double, exit: Double): BinOutcome = if (entry.isNaN() || exit.isNaN() || dir == 0) BinOutcome.UNKNOWN else if (exit == entry) BinOutcome.TIE else if ((exit - entry) * dir > 0) BinOutcome.WIN else BinOutcome.LOSS
    /** Whether the currency market is open at [t] (ms, UTC): it closes on Friday at 22:00 UTC and reopens on Sunday at 22:00 UTC. Outside it brokers quote only their own OTC prices. */
    fun fxOpen(t: Long): Boolean { val day = ((t / 86_400_000L) + 4) % 7; val hour = (t % 86_400_000L) / 3_600_000L   // 0 = Sunday
        return when (day.toInt()) { 6 -> false; 5 -> hour < 22; 0 -> hour >= 22; else -> true } }
    /** Hit rate needed to break even at [payout] (0.85 = 85%), ties refunded. */
    fun breakEven(payout: Double) = 1.0 / (1.0 + payout)
    /** Expected result per 1 unit staked at hit rate [hit] and [payout]. */
    fun expectancy(hit: Double, payout: Double) = hit * payout - (1 - hit)
}
