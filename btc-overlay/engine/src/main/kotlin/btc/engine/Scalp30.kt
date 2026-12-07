package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One specialist trader of the 30-second scalp desk: a single, documented reading of the last five minutes of 1-second data.
 * [read] returns a signed value at index [e] (the last second of the candle that just closed): positive = the reading points up.
 * Whether the desk FOLLOWS or FADES a specialist, and how much it weighs, is not written here: the lab measures it ([Scalp30Stats]).
 */
class S30Spec(val id: String, val name: String, val group: String, val text: String, val read: (c: DoubleArray, cv: DoubleArray, cb: DoubleArray, e: Int) -> Double)

/** What one specialist said on one candle. [dir] already includes the orientation the lab gave it; [weight] 0 = on the bench (no measured edge). */
class S30Vote(val spec: S30Spec, val raw: Int, val dir: Int, val weight: Double)

/**
 * The desk's call for the 30 seconds after a 1-minute candle closes. [dir] +1 COMPRA, -1 VENDA, 0 no call.
 * [tier] 0..2 = third of |score| (thirds fixed by the lab); it indexes the measured results, it is not a probability.
 */
class Scalp30Signal(val time: Long, val dir: Int, val price: Double, val score: Double, val tier: Int, val votes: List<S30Vote>, val note: String) {
    val command get() = if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "SEM SINAL"
    val forIt get() = votes.count { it.weight > 0 && it.dir == dir && dir != 0 }
    val against get() = votes.count { it.weight > 0 && it.dir == -dir && dir != 0 }
}

/**
 * What the lab measured for one specialist: orientation (+1 follow, -1 fade), weight (0 = bench), and its hit rate on both periods.
 * [stat] = [n selection, hit selection, n test, hit test] with the orientation applied.
 */
class S30Stat(val orient: Int, val weight: Double, val stat: DoubleArray)

/** The 30-second scalp desk: specialists, the weighted decision and the money arithmetic. Pure functions of closed seconds. */
object Scalp30 {
    const val NEED = 300
    const val HOLD_SEC = 30
    const val MAX_MISSING = 30
    private fun ret(c: DoubleArray, e: Int, k: Int) = if (e - k < 0) 0.0 else c[e] - c[e - k]
    private fun flow(cv: DoubleArray, cb: DoubleArray, e: Int, k: Int): Double { if (e - k < 0) return 0.0; val v = cv[e] - cv[e - k]; return if (v > 0) (cb[e] - cb[e - k]) / v - 0.5 else 0.0 }
    private fun label(k: Int) = if (k >= 60) "${k / 60} min" else "$k s"

    val SPECS: List<S30Spec> = buildList {
        for (k in intArrayOf(1, 3, 5, 10, 15, 30, 60, 120, 300)) add(S30Spec("MOM$k", "Impulso ${label(k)}", "Impulso", "para onde o preço andou nos últimos ${label(k)}") { c, _, _, e -> ret(c, e, k) })
        for (k in intArrayOf(5, 10, 15, 30, 60, 120, 300)) add(S30Spec("FLOW$k", "Fluxo ${label(k)}", "Fluxo", "quem agrediu mais (compra × venda a mercado) nos últimos ${label(k)}") { _, cv, cb, e -> flow(cv, cb, e, k) })
        for (k in intArrayOf(5, 15, 30)) add(S30Spec("ACC$k", "Aceleração ${label(k)}", "Aceleração", "o movimento dos últimos ${label(k)} menos o dos ${label(k)} anteriores") { c, _, _, e -> if (e - 2 * k < 0) 0.0 else (c[e] - c[e - k]) - (c[e - k] - c[e - 2 * k]) })
        for (k in intArrayOf(10, 30)) add(S30Spec("VOL$k", "Estouro de volume ${label(k)}", "Volume", "lado do preço quando o volume dos últimos ${label(k)} passa de 2× o normal dos 5 minutos") { c, cv, _, e ->
            if (e - NEED < 0) 0.0 else { val v = cv[e] - cv[e - k]; val base = (cv[e] - cv[e - NEED]) * k / NEED; if (base > 0 && v > 2 * base) ret(c, e, k) else 0.0 } })
        for (k in intArrayOf(10, 30)) add(S30Spec("ABS$k", "Absorção ${label(k)}", "Volume", "agressão forte de um lado nos últimos ${label(k)} sem o preço andar para esse lado") { c, cv, cb, e ->
            val f = flow(cv, cb, e, k); val r = ret(c, e, k); if (abs(f) > 0.15 && r * f <= 0) f else 0.0 })
        for (k in intArrayOf(60, 300)) add(S30Spec("RNG$k", "Posição na faixa ${label(k)}", "Faixa", "onde o preço está entre a mínima e a máxima dos últimos ${label(k)} (acima do meio = positivo)") { c, _, _, e ->
            if (e - k < 0) 0.0 else { var hi = c[e]; var lo = c[e]; for (i in e - k..e) { hi = max(hi, c[i]); lo = min(lo, c[i]) }; if (hi > lo) (c[e] - lo) / (hi - lo) - 0.5 else 0.0 } })
        for (k in intArrayOf(60, 300)) add(S30Spec("VWAP$k", "Distância do preço médio ${label(k)}", "Faixa", "preço atual menos o preço médio ponderado por volume dos últimos ${label(k)}") { c, cv, _, e ->
            if (e - k < 0) 0.0 else { var pv = 0.0; var v = 0.0; for (i in e - k + 1..e) { val x = cv[i] - cv[i - 1]; pv += c[i] * x; v += x }; if (v > 0) c[e] - pv / v else 0.0 } })
        add(S30Spec("BODY", "Corpo do candle", "Candle M1", "candle de 1 minuto que acabou de fechar: fechamento menos abertura") { c, _, _, e -> ret(c, e, 60) * (if (e - 60 >= 0) 1 else 0) })
        add(S30Spec("WICK", "Pavio do candle", "Candle M1", "rejeição no candle que fechou: pavio de baixo maior que o de cima = positivo") { c, _, _, e ->
            if (e - 60 < 0) 0.0 else { var hi = c[e - 60]; var lo = c[e - 60]; for (i in e - 60..e) { hi = max(hi, c[i]); lo = min(lo, c[i]) }; val top = max(c[e], c[e - 60]); val bot = min(c[e], c[e - 60]); (bot - lo) - (hi - top) } })
        add(S30Spec("SEQ3", "Sequência de 3 candles", "Candle M1", "três candles de 1 minuto seguidos para o mesmo lado") { c, _, _, e ->
            if (e - 180 < 0) 0.0 else { val a = c[e] - c[e - 60]; val b = c[e - 60] - c[e - 120]; val d = c[e - 120] - c[e - 180]; if (a > 0 && b > 0 && d > 0) a + b + d else if (a < 0 && b < 0 && d < 0) a + b + d else 0.0 } })
        add(S30Spec("ENG", "Engolfo", "Candle M1", "o candle que fechou anda mais que o anterior e para o lado contrário") { c, _, _, e ->
            if (e - 120 < 0) 0.0 else { val a = c[e] - c[e - 60]; val b = c[e - 60] - c[e - 120]; if (a * b < 0 && abs(a) > abs(b)) a else 0.0 } })
        add(S30Spec("LAST10", "Fechamento do candle", "Candle M1", "os últimos 10 segundos do candle contra o resto dele: fechou acelerando ou devolvendo") { c, _, _, e ->
            if (e - 60 < 0) 0.0 else { val last = c[e] - c[e - 10]; val rest = c[e - 10] - c[e - 60]; if (last * rest < 0) last else 0.0 } })
        add(S30Spec("SPIKE", "Esticão", "Faixa", "movimento dos últimos 15 segundos maior que 3× o normal dos 5 minutos") { c, _, _, e ->
            val r = ret(c, e, 15); val s = sigma(c, e) * sqrt(15.0); if (s > 0 && abs(r) > 3 * s) r else 0.0 })
    }
    val BY_ID: Map<String, S30Spec> = SPECS.associateBy { it.id }

    /** Standard deviation of the 1-second price changes over the [NEED] seconds ending at [e]. */
    fun sigma(c: DoubleArray, e: Int): Double { val a = max(1, e - NEED + 1); var s = 0.0; var q = 0.0; var n = 0
        for (i in a..e) { val d = c[i] - c[i - 1]; s += d; q += d * d; n++ }
        if (n < 2) return 0.0; val m = s / n; return sqrt(max(0.0, q / n - m * m)) }
    fun sign(x: Double) = if (x > 0) 1 else if (x < 0) -1 else 0

    /** The weighted call at index [e]: every specialist with a measured edge speaks with its weight; the others are heard and listed with weight 0. */
    fun decide(c: DoubleArray, cv: DoubleArray, cb: DoubleArray, e: Int, stats: Map<String, S30Stat>): Pair<Double, List<S30Vote>> { var score = 0.0; val votes = ArrayList<S30Vote>(SPECS.size)
        for (s in SPECS) { val raw = sign(s.read(c, cv, cb, e)); val st = stats[s.id]; val dir = raw * (st?.orient ?: 1); val w = st?.weight ?: 0.0; score += dir * w; votes += S30Vote(s, raw, dir, w) }
        return Pair(score, votes) }
    fun tier(score: Double, cut1: Double, cut2: Double) = if (abs(score) >= cut2) 2 else if (abs(score) >= cut1) 1 else 0

    /**
     * The call at [minuteEnd] (ms, a minute boundary) from [secs], the seconds received so far in any order. Seconds after the boundary are ignored,
     * so a late call cannot read the future; a second with no trade repeats the last price and has no volume.
     */
    fun signal(secs: Collection<Sec>, minuteEnd: Long, st: Scalp30Model): Scalp30Signal {
        val n = NEED + 1; val u = st.unit * 1000L; val c = DoubleArray(n) { Double.NaN }; val v = DoubleArray(n); val b = DoubleArray(n); val first = minuteEnd - n * u; var have = 0; val at = LongArray(n)
        for (s in secs) { if (s.t < first || s.t >= minuteEnd || s.t % 1000 != 0L || !(s.c > 0)) continue; val i = ((s.t - first) / u).toInt(); if (i in 0 until n) { if (c[i].isNaN()) have++; if (s.t >= at[i]) { c[i] = s.c; at[i] = s.t }; v[i] += s.v; b[i] += s.tb } }
        if (n - have > MAX_MISSING || (c[n - 1].isNaN() && c[n - 2].isNaN())) return Scalp30Signal(minuteEnd, 0, Double.NaN, 0.0, 0, emptyList(), "dados insuficientes: ${n - have} de $n segundos faltando")
        var seen = Double.NaN; for (i in 0 until n) { if (c[i].isNaN()) c[i] = seen else seen = c[i] }
        var f = n - 1; while (f >= 0 && !c[f].isNaN()) f--; if (f >= 0) { val fill = c[f + 1]; for (i in 0..f) c[i] = fill }
        val cv = DoubleArray(n); val cb = DoubleArray(n); var sv = 0.0; var sb = 0.0; for (i in 0 until n) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
        val (score, votes) = decide(c, cv, cb, n - 1, st.specs); val dir = sign(score)
        return Scalp30Signal(minuteEnd, dir, c[n - 1], score, tier(score, st.cut1, st.cut2), votes, if (dir != 0) "" else if (votes.none { it.weight > 0 }) "nenhum especialista tem vantagem medida: sem lado" else "especialistas com peso empatados ou sem leitura neste candle")
    }
    /** Result in price units of a [dir] position opened at [entry] and closed at [exit], before cost. */
    fun gross(dir: Int, entry: Double, exit: Double) = (exit - entry) * dir
}

/**
 * What the lab chose and measured for the desk on one asset. [tiers]: per third of |score| and [all]:
 * [n selection, hit selection, gross selection, n test, hit test, gross test] (gross = mean price move in favour, before cost).
 * [byDelay]: seconds between the call and the entry -> [hit, gross] on the test. [cost] = round-trip cost assumed, same unit as the price.
 */
class Scalp30Model(val specs: Map<String, S30Stat>, val cut1: Double, val cut2: Double, val period: String, val selection: String, val cost: Double, val delaySec: Int,
    val tiers: List<DoubleArray>, val all: DoubleArray, val byDelay: Map<Int, DoubleArray>, val meanAbsMove: Double, val headCount: DoubleArray, val verdict: String,
    /** Seconds per bar: every reading window is that many times longer, and the desk speaks once per [unit]-minute candle. [holdSec] = seconds from entry to exit. */
    val unit: Int = 1, val holdSec: Int = Scalp30.HOLD_SEC) {
    val candleMs get() = 60_000L * unit
}
