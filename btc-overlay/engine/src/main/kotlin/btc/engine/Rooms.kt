package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * SALAS DE OPERAÇÃO: three rooms of fifty rule-based trader agents each. Every trader is one
 * fixed, published rule with its own parameters; its vote is computed from the real candles of
 * the moment and nothing else. They are agents, not people: no name or opinion of a real trader
 * is used, and a trader with no data for its rule abstains instead of guessing.
 */
class RoomCtx(cs: List<Candle>) {
    val n = min(cs.size, WINDOW)
    private val from = cs.size - n
    val o = DoubleArray(n) { cs[from + it].open }; val h = DoubleArray(n) { cs[from + it].high }; val l = DoubleArray(n) { cs[from + it].low }
    val c = DoubleArray(n) { cs[from + it].close }; val v = DoubleArray(n) { cs[from + it].volume }
    private val tb = DoubleArray(n) { cs[from + it].takerBuy }; private val perp = DoubleArray(n) { cs[from + it].perpClose }
    /** Index of the candle being read (the last one, closed or forming). */
    val i = n - 1
    val ready get() = n >= MIN_BARS
    private val emas = HashMap<Int, DoubleArray>(); private val memo = HashMap<Long, Double>()
    private inline fun m(kind: Int, p: Int, back: Int = 0, f: () -> Double): Double { val k = kind * 1_000_000L + p * 1000L + back; return memo[k] ?: f().also { memo[k] = it } }

    val atr: Double by lazy { var s = 0.0; for (k in i - 13..i) s += max(h[k] - l[k], max(abs(h[k] - c[k - 1]), abs(l[k] - c[k - 1]))); s / 14 }
    val range get() = h[i] - l[i]
    val body get() = c[i] - o[i]
    fun ema(p: Int, back: Int = 0): Double = emas.getOrPut(p) { val a = 2.0 / (p + 1); val e = DoubleArray(n); e[0] = c[0]; for (k in 1 until n) e[k] = e[k - 1] + a * (c[k] - e[k - 1]); e }[i - back]
    fun hi(p: Int, back: Int = 1) = m(1, p, back) { var x = -Double.MAX_VALUE; for (k in i - back - p + 1..i - back) x = max(x, h[k]); x }
    fun lo(p: Int, back: Int = 1) = m(2, p, back) { var x = Double.MAX_VALUE; for (k in i - back - p + 1..i - back) x = min(x, l[k]); x }
    fun sma(p: Int, back: Int = 0) = m(3, p, back) { var s = 0.0; for (k in i - back - p + 1..i - back) s += c[k]; s / p }
    fun sd(p: Int, back: Int = 0) = m(4, p, back) { val mu = sma(p, back); var s = 0.0; for (k in i - back - p + 1..i - back) s += (c[k] - mu) * (c[k] - mu); sqrt(s / p) }
    fun ret(p: Int) = c[i] - c[i - p]
    fun rsi(p: Int) = m(5, p) { var up = 0.0; var dn = 0.0; for (k in i - p + 1..i) { val d = c[k] - c[k - 1]; if (d > 0) up += d else dn -= d }; if (up + dn == 0.0) 50.0 else 100.0 * up / (up + dn) }
    fun stoch(p: Int) = m(6, p) { val a = hi(p, 0); val b = lo(p, 0); if (a == b) 50.0 else 100.0 * (c[i] - b) / (a - b) }
    /** Share of the volume of the last [p] candles bought by aggressors; NaN when the feed has no taker data. */
    fun buyShare(p: Int, back: Int = 0) = m(7, p, back) { var b = 0.0; var t = 0.0; for (k in i - back - p + 1..i - back) { b += tb[k]; t += v[k] }; if (b.isNaN() || t <= 0.0) Double.NaN else b / t }
    fun volAvg(p: Int, back: Int = 1) = m(8, p, back) { var s = 0.0; for (k in i - back - p + 1..i - back) s += v[k]; s / p }
    fun vwap(p: Int, back: Int = 0) = m(9, p, back) { var pv = 0.0; var t = 0.0; for (k in i - back - p + 1..i - back) { pv += (h[k] + l[k] + c[k]) / 3 * v[k]; t += v[k] }; if (t <= 0.0) sma(p, back) else pv / t }
    /** Least-squares slope of the close over [p] candles, in price per candle. */
    fun slope(p: Int) = m(10, p) { val mx = (p - 1) / 2.0; var my = 0.0; for (k in 0 until p) my += c[i - p + 1 + k]; my /= p
        var num = 0.0; var den = 0.0; for (k in 0 until p) { num += (k - mx) * (c[i - p + 1 + k] - my); den += (k - mx) * (k - mx) }; num / den }
    /** Kaufman efficiency ratio: net move divided by the path walked, 0..1. */
    fun er(p: Int) = m(11, p) { var path = 0.0; for (k in i - p + 1..i) path += abs(c[k] - c[k - 1]); if (path == 0.0) 0.0 else abs(c[i] - c[i - p]) / path }
    /** Run of consecutive closes in the same direction ending at the current candle (signed). */
    val run: Int by lazy { var r = 0; var k = i; val s = sgn(c[i] - c[i - 1]); if (s != 0) while (k > 0 && sgn(c[k] - c[k - 1]) == s) { r++; k-- }; r * s }
    /** Perpetual return minus spot return over [p] candles; NaN without the perpetual feed. */
    fun perpLead(p: Int) = m(12, p) { if (perp[i].isNaN() || perp[i - p].isNaN()) Double.NaN else (perp[i] - perp[i - p]) - (c[i] - c[i - p]) }

    companion object { const val WINDOW = 140; const val MIN_BARS = 140; const val ABSTAIN = 9
        fun sgn(x: Double) = if (x > 0) 1 else if (x < 0) -1 else 0 }
}

/** One trader agent: a fixed rule with fixed parameters. [vote] returns +1, -1, 0 or [RoomCtx.ABSTAIN] (no data for the rule). */
class RoomTrader(val id: Int, val room: Int, val code: String, val style: String, val rule: String, private val f: (RoomCtx) -> Int) {
    fun vote(x: RoomCtx): Int = f(x)
}

data class TraderVote(val trader: RoomTrader, val dir: Int, val available: Boolean)

data class RoomView(val index: Int, val name: String, val focus: String, val votes: List<TraderVote>, val buy: Int, val sell: Int, val neutral: Int, val dir: Int) {
    val label get() = if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "NEUTRA"
}

/** What history showed for one combination of rooms ([Rooms.key]): the holding time that did best and how it did, after costs. */
data class RoomPlan(val minutes: Int, val n: Int, val win: Double, val exp: Double)

/** The whole team counted together: every trader of the rooms plus, when given, the specialists. [story] says in one line what the market is doing. */
data class TeamView(val buy: Int, val sell: Int, val dir: Int, val story: String, val target: Double) {
    val label get() = if (dir > 0) "COMPRA" else if (dir < 0) "VENDA" else "NEUTRO"
}

data class RoomsView(val time: Long, val rooms: List<RoomView>, val dir: Int, val key: Int, val plan: RoomPlan?,
                     val price: Double = Double.NaN, val atr: Double = Double.NaN,
                     /** Nearest level above / below the price: a recent high or low (20, 60, 120 candles) or a round number, at least 0.3 ATR away. */
                     val up: Double = Double.NaN, val down: Double = Double.NaN,
                     /** Up to four real levels on each side, nearest first. */
                     val levelsUp: List<Double> = emptyList(), val levelsDown: List<Double> = emptyList(),
                     /** Efficiency of the last 20 candles (0 = sideways, 1 = straight line) and their net change in percent. */
                     val efficiency: Double = Double.NaN, val changePct: Double = Double.NaN) {
    /**
     * One side wins with a lead of [Team.MIN_LEAD] votes, so the team is rarely neutral. The line of text is a
     * description of real levels and votes, not a forecast: "buscando o alvo" names the nearest level on the team's side.
     */
    fun team(extraBuy: Int = 0, extraSell: Int = 0): TeamView {
        val b = buy + extraBuy; val s = sell + extraSell
        val d = if (b - s >= Team.MIN_LEAD) 1 else if (s - b >= Team.MIN_LEAD) -1 else 0
        val rev = rooms.getOrNull(1)?.dir ?: 0
        fun px(x: Double) = if (x.isNaN()) "–" else String.format(java.util.Locale("pt", "BR"), if (x >= 1000) "%,.0f" else "%,.2f", x)
        val story = when {
            d != 0 && rev == -d -> "Sala Reversão contra a equipe · nível ${px(if (d > 0) down else up)}"
            d > 0 -> "Próximo nível acima: ${px(up)}"
            d < 0 -> "Próximo nível abaixo: ${px(down)}"
            rev != 0 -> "Sala Reversão em ${if (rev > 0) "COMPRA" else "VENDA"} · nível ${px(if (rev > 0) up else down)}"
            else -> "Sem direção entre ${px(down)} e ${px(up)}"
        }
        return TeamView(b, s, d, story, if (d > 0) up else if (d < 0) down else Double.NaN)
    }

    val buy get() = rooms.sumOf { it.buy }; val sell get() = rooms.sumOf { it.sell }
    val agree get() = rooms.count { it.dir != 0 && it.dir == dir }; val against get() = rooms.count { it.dir != 0 && it.dir == -dir }
    val summary get() = rooms.joinToString(" · ") { "${it.name} ${it.buy}×${it.sell}" }
}

object Team { const val MIN_LEAD = 4 }

object Rooms {
    const val SIZE = 50
    /** A room takes a side when one side leads by at least this many traders and is at least twice the other. */
    const val MIN_LEAD = 6
    val names = listOf("Impulso", "Reversão", "Tendência")
    val focus = listOf("rompimento, momentum e fluxo — movimentos de segundos a 1–2 minutos", "exaustão e retorno à média — contra o esticão", "direção dominante e pullbacks — movimentos de vários minutos")

    private class Style<T>(val name: String, val params: List<T>, val describe: (T) -> String, val f: (RoomCtx, T) -> Int)
    private fun <T> st(name: String, params: List<T>, describe: (T) -> String, f: (RoomCtx, T) -> Int): Style<*> = Style(name, params, describe, f)
    private fun s(x: Double) = RoomCtx.sgn(x)
    private fun flow(x: RoomCtx, p: Int, band: Double): Int { val b = x.buyShare(p); return if (b.isNaN()) RoomCtx.ABSTAIN else if (b > 0.5 + band) 1 else if (b < 0.5 - band) -1 else 0 }

    private val impulso = listOf(
        st("Rompimento de máxima/mínima", listOf(3, 5, 8, 12, 20), { "$it candles" }) { x, p -> if (x.c[x.i] > x.hi(p)) 1 else if (x.c[x.i] < x.lo(p)) -1 else 0 },
        st("Momentum", listOf(1, 2, 3, 5, 8), { "$it candles, acima de 0,5 ATR·√n" }) { x, p -> val r = x.ret(p); if (abs(r) > 0.5 * x.atr * sqrt(p.toDouble())) s(r) else 0 },
        st("Cruzamento de médias", listOf(2 to 5, 3 to 8, 5 to 13, 8 to 21, 13 to 34), { "EMA ${it.first}/${it.second}" }) { x, p -> val d = x.ema(p.first) - x.ema(p.second)
            if (d > 0 && x.c[x.i] > x.ema(p.first)) 1 else if (d < 0 && x.c[x.i] < x.ema(p.first)) -1 else 0 },
        st("Candle de força", listOf(0.6, 0.8, 1.0, 1.3, 1.6), { "corpo acima de $it ATR, fechando na ponta" }) { x, f -> val b = x.body
            if (abs(b) < f * x.atr || x.range <= 0.0) 0 else if (b > 0 && x.h[x.i] - x.c[x.i] <= 0.25 * x.range) 1 else if (b < 0 && x.c[x.i] - x.l[x.i] <= 0.25 * x.range) -1 else 0 },
        st("Fluxo agressor", listOf(1, 2, 3, 5, 8), { "$it candles, 58% de um lado e preço a favor" }) { x, p -> val f = flow(x, p, 0.08); if (f == RoomCtx.ABSTAIN) f else if (f != 0 && s(x.ret(p)) == f) f else 0 },
        st("Surto de volume", listOf(1.5, 2.0, 2.5, 3.0, 4.0), { "volume ${it}× a média de 20" }) { x, m -> if (x.v[x.i] > m * x.volAvg(20)) s(x.body) else 0 },
        st("Sequência de continuação", listOf(2, 3, 4, 5, 6), { "$it fechamentos seguidos" }) { x, p -> if (abs(x.run) in p..p + 1) s(x.run.toDouble()) else 0 },
        st("Inclinação curta", listOf(5, 8, 12, 20, 30), { "regressão de $it candles acima de 0,08 ATR por candle" }) { x, p -> val k = x.slope(p) / x.atr; if (abs(k) > 0.08) s(k) else 0 },
        st("Saída de compressão", listOf(5, 8, 12, 16, 24), { "faixa de $it candles menor que 2 ATR, rompida" }) { x, p -> val a = x.hi(p); val b = x.lo(p)
            if (a - b > 2.0 * x.atr) 0 else if (x.c[x.i] > a) 1 else if (x.c[x.i] < b) -1 else 0 },
        st("Perpétuo na frente", listOf(1, 2, 3, 5, 8), { "futuro perpétuo adiantado em $it candles" }) { x, p -> val d = x.perpLead(p); if (d.isNaN()) RoomCtx.ABSTAIN else if (abs(d) > 0.15 * x.atr) s(d) else 0 },
    )
    private val reversao = listOf(
        st("RSI no extremo", listOf(2 to 10, 3 to 15, 5 to 20, 7 to 25, 9 to 30), { "RSI(${it.first}) abaixo de ${it.second} ou acima de ${100 - it.second}" }) { x, p -> val r = x.rsi(p.first); if (r < p.second) 1 else if (r > 100 - p.second) -1 else 0 },
        st("Desvio da média", listOf(10, 15, 20, 30, 45), { "2 desvios da média de $it" }) { x, p -> val d = x.sd(p); if (d <= 0.0) 0 else { val z = (x.c[x.i] - x.sma(p)) / d; if (z < -2) 1 else if (z > 2) -1 else 0 } },
        st("Estocástico no extremo", listOf(5, 8, 14, 21, 34), { "$it candles, abaixo de 10 ou acima de 90" }) { x, p -> val k = x.stoch(p); if (k < 10) 1 else if (k > 90) -1 else 0 },
        st("Pavio de rejeição", listOf(0.5, 0.55, 0.6, 0.65, 0.7), { "pavio de ${(it * 100).toInt()}% do candle no extremo de 5" }) { x, f -> if (x.range < 0.5 * x.atr) 0 else {
            val lw = min(x.o[x.i], x.c[x.i]) - x.l[x.i]; val uw = x.h[x.i] - max(x.o[x.i], x.c[x.i])
            if (lw > f * x.range && x.l[x.i] <= x.lo(5)) 1 else if (uw > f * x.range && x.h[x.i] >= x.hi(5)) -1 else 0 } },
        st("Varredura de liquidez", listOf(5, 10, 15, 20, 30), { "fura o extremo de $it candles e volta" }) { x, p -> if (x.l[x.i] < x.lo(p) && x.c[x.i] > x.lo(p)) 1 else if (x.h[x.i] > x.hi(p) && x.c[x.i] < x.hi(p)) -1 else 0 },
        st("Sequência esgotada", listOf(4, 5, 6, 7, 8), { "$it ou mais fechamentos seguidos" }) { x, p -> if (abs(x.run) >= p) -s(x.run.toDouble()) else 0 },
        st("Distância do VWAP", listOf(15, 30, 45, 60, 90), { "VWAP de $it candles, a mais de 1,5 ATR" }) { x, p -> val d = x.c[x.i] - x.vwap(p); if (abs(d) > 1.5 * x.atr) -s(d) else 0 },
        st("Reentrada na banda", listOf(10, 14, 20, 30, 40), { "Bollinger $it: fechou fora e voltou" }) { x, p -> val mu = x.sma(p, 1); val d = 2 * x.sd(p, 1); val pc = x.c[x.i - 1]
            if (pc < mu - d && x.c[x.i] > mu - d) 1 else if (pc > mu + d && x.c[x.i] < mu + d) -1 else 0 },
        st("Divergência de fluxo", listOf(3, 5, 8, 12, 20), { "novo extremo de $it candles com agressão contrária" }) { x, p -> val f = flow(x, 1, 0.05)
            if (f == RoomCtx.ABSTAIN) f else if (x.l[x.i] < x.lo(p) && f > 0) 1 else if (x.h[x.i] > x.hi(p) && f < 0) -1 else 0 },
        st("Clímax de volume", listOf(2.5, 3.0, 3.5, 4.0, 5.0), { "volume ${it}× a média após esticão de 1 ATR" }) { x, m -> val r = x.ret(3); if (x.v[x.i] > m * x.volAvg(20) && abs(r) > x.atr * 1.5) -s(r) else 0 },
    )
    private val tendencia = listOf(
        st("Lado da média lenta", listOf(20, 30, 50, 80, 120), { "EMA $it subindo/caindo com o preço do mesmo lado" }) { x, p -> val e = x.ema(p); val up = e > x.ema(p, 5)
            if (up && x.c[x.i] > e) 1 else if (!up && x.c[x.i] < e) -1 else 0 },
        st("Pullback na média", listOf(8, 13, 21, 34, 55), { "toca a EMA $it e fecha a favor" }) { x, p -> val e = x.ema(p); val up = e > x.ema(p, 5)
            if (up && x.l[x.i] <= e && x.c[x.i] > e && x.body > 0) 1 else if (!up && x.h[x.i] >= e && x.c[x.i] < e && x.body < 0) -1 else 0 },
        st("Eficiência do movimento", listOf(10, 15, 20, 30, 45), { "$it candles, eficiência acima de 0,35" }) { x, p -> if (x.er(p) > 0.35) s(x.ret(p)) else 0 },
        st("Canal de Donchian", listOf(20, 30, 45, 60, 90), { "$it candles, terço de cima ou de baixo" }) { x, p -> val a = x.hi(p, 0); val b = x.lo(p, 0); if (a == b) 0 else { val k = (x.c[x.i] - b) / (a - b); if (k > 0.7) 1 else if (k < 0.3) -1 else 0 } },
        st("Lado do VWAP", listOf(30, 45, 60, 90, 120), { "VWAP de $it candles inclinado, preço do mesmo lado" }) { x, p -> val w = x.vwap(p); val up = w > x.vwap(p, 5)
            if (up && x.c[x.i] > w) 1 else if (!up && x.c[x.i] < w) -1 else 0 },
        st("Fluxo acumulado", listOf(10, 15, 20, 30, 45), { "$it candles, 53% de um lado e preço a favor" }) { x, p -> val f = flow(x, p, 0.03); if (f == RoomCtx.ABSTAIN) f else if (f != 0 && s(x.ret(p)) == f) f else 0 },
        st("Inclinação longa", listOf(20, 30, 45, 60, 90), { "regressão de $it candles acima de 0,04 ATR por candle" }) { x, p -> val k = x.slope(p) / x.atr; if (abs(k) > 0.04) s(k) else 0 },
        st("Diferença de médias crescendo", listOf(5 to 13, 8 to 21, 12 to 26, 15 to 35, 20 to 50), { "EMA ${it.first}/${it.second}" }) { x, p -> val d = x.ema(p.first) - x.ema(p.second); val d1 = x.ema(p.first, 1) - x.ema(p.second, 1)
            if (d > 0 && d > d1) 1 else if (d < 0 && d < d1) -1 else 0 },
        st("Continuação a favor", listOf(13, 21, 34, 55, 89), { "rompe o candle anterior a favor da EMA $it" }) { x, p -> val up = x.ema(p) > x.ema(p, 5)
            if (up && x.c[x.i] > x.h[x.i - 1]) 1 else if (!up && x.c[x.i] < x.l[x.i - 1]) -1 else 0 },
        st("Momentum longo", listOf(10, 15, 20, 30, 45), { "$it candles, acima de 0,5 ATR·√n" }) { x, p -> val r = x.ret(p); if (abs(r) > 0.5 * x.atr * sqrt(p.toDouble())) s(r) else 0 },
    )

    /** The 150 traders, room by room. Built once; the rules never change at run time. */
    val traders: List<RoomTrader> = listOf(impulso, reversao, tendencia).flatMapIndexed { room, styles ->
        var k = 0
        styles.flatMap { st -> @Suppress("UNCHECKED_CAST") val sty = st as Style<Any>
            sty.params.map { p -> k++; RoomTrader(room * SIZE + k, room, "${names[room][0]}-${k.toString().padStart(2, '0')}", sty.name, sty.describe(p)) { x -> sty.f(x, p) } } }
    }

    /** Key of a combination of rooms relative to the overall side: base-3 digits, 2 = with, 1 = neutral, 0 = against. */
    fun key(dirs: List<Int>, dir: Int): Int = dirs.foldIndexed(0) { k, a, d -> a + (d * dir + 1) * intArrayOf(1, 3, 9)[k] }

    fun evaluate(candles: List<Candle>, time: Long, plans: Map<Int, RoomPlan> = RoomStats.plans): RoomsView? = evaluate(RoomCtx(candles), time, plans)

    /** The same reading on a context the caller already built, so the Super Salas reviewers share its memoized indicators instead of computing them twice. */
    fun evaluate(x: RoomCtx, time: Long, plans: Map<Int, RoomPlan> = RoomStats.plans): RoomsView? {
        if (!x.ready || x.atr <= 0.0) return null
        val rooms = (0 until 3).map { r ->
            val votes = traders.subList(r * SIZE, (r + 1) * SIZE).map { t -> val d = t.vote(x); TraderVote(t, if (d == RoomCtx.ABSTAIN) 0 else d, d != RoomCtx.ABSTAIN) }
            val b = votes.count { it.dir > 0 }; val se = votes.count { it.dir < 0 }
            val dir = if (b - se >= MIN_LEAD && b >= 2 * se) 1 else if (se - b >= MIN_LEAD && se >= 2 * b) -1 else 0
            RoomView(r, names[r], focus[r], votes, b, se, votes.count { it.available && it.dir == 0 }, dir)
        }
        val dir = RoomCtx.sgn(rooms.sumOf { it.dir }.toDouble())
        val k = if (dir == 0) -1 else key(rooms.map { it.dir }, dir)
        val p = x.c[x.i]; val gap = 0.3 * x.atr; val step = Math.pow(10.0, Math.floor(Math.log10(p))) / 20
        fun distinct(l: List<Double>): List<Double> { val o = ArrayList<Double>(); for (v in l) if (o.none { Math.abs(it - v) < gap }) o += v; return o.take(4) }
        val ups = distinct(listOf(x.hi(20), x.hi(60), x.hi(120), (Math.floor(p / step) + 1) * step, (Math.floor(p / step) + 2) * step).filter { it > p + gap }.sorted())
        val downs = distinct(listOf(x.lo(20), x.lo(60), x.lo(120), (Math.ceil(p / step) - 1) * step, (Math.ceil(p / step) - 2) * step).filter { it < p - gap }.sortedDescending())
        return RoomsView(time, rooms, dir, k, plans[k], p, x.atr, ups.firstOrNull() ?: Double.NaN, downs.firstOrNull() ?: Double.NaN, ups, downs, x.er(20), x.ret(20) / x.c[x.i - 20] * 100)
    }
}

enum class RoomAlertKind { ENTRADA, FECHE }

/** One alert of the rooms. [text] is the whole instruction, ready to show. */
data class RoomAlert(val time: Long, val kind: RoomAlertKind, val dir: Int, val minutes: Int, val text: String, val why: String,
                     /** Entry taken with volatility above the level where history did best ([RoomStats.strongAtr]). */
                     val strong: Boolean = false)

data class RoomOp(val dir: Int, val entry: Double, val start: Long, val minutes: Int, val plan: RoomPlan,
                  /** Exit levels in price; NaN = this operation only leaves by the clock or by the rooms turning. */
                  val target: Double = Double.NaN, val stop: Double = Double.NaN, val atr: Double = Double.NaN, val strong: Boolean = false) {
    val end get() = start + minutes * 60_000L
}

data class RoomTrade(val dir: Int, val entry: Double, val exit: Double, val start: Long, val end: Long, val minutes: Int, val why: String, val atr: Double = Double.NaN)

/**
 * Turns the rooms' reading into instructions with a clock: "COMPRA — SCALP RÁPIDO (1 MIN)",
 * "FAÇA 2 MINUTOS DE SCALP", "SCALP LONGO — 5 MINUTOS" and "FECHE A OPERAÇÃO". The holding time is
 * the one that did best in history for that combination of rooms ([RoomPlan]); a combination never
 * measured gives no instruction. One instruction per change of side: a standing reading is not repeated.
 */
class RoomsDesk(private val holdMs: Long = 3000, /** The opposite side must stand this long before an early FECHE (avoids closing on a flicker). */ private val flipMs: Long = holdMs,
                /** Target and stop distance in ATR, chosen by the lab; 0 = no price exit. */
                private val targetAtr: Double = RoomStats.targetAtr, private val stopAtr: Double = RoomStats.stopAtr, private val strongAtr: Double = RoomStats.strongAtr,
                /** Close early when the rooms turn to the other side; and allow a new entry on the same side after a close. Both chosen by the lab. */
                private val flipExit: Boolean = RoomStats.flipExit, private val rearm: Boolean = RoomStats.rearm,
                /** Calculated exit by indicators ([RoomExit]); the rules that are on come from the lab. */
                @Volatile var exitCfg: RoomExitConfig = RoomExitConfig.OFF) {
    /** Best favourable distance of the open operation, in price. Not kept across a restart: it starts again from where the price is. */
    private var peak = 0.0
    /** The indicators' reading of the open operation on the last update; null with none open or too few candles. */
    @Volatile var exitView: RoomExitView? = null; private set
    @Volatile var op: RoomOp? = null; private set
    private var lastDir = 0; private var seenDir = 0; private var seenSince = 0L
    val trades = ArrayList<RoomTrade>()

    fun reset() { op = null; lastDir = 0; seenDir = 0; seenSince = 0; trades.clear() }

    /** The open operation as text, so the app can keep it across a restart ("" = none). */
    fun save(): String = op?.let { o -> listOf(o.dir, o.entry, o.start, o.minutes, o.plan.minutes, o.plan.n, o.plan.win, o.plan.exp, o.target, o.stop, o.atr, o.strong).joinToString(";") } ?: ""
    /** Puts back an operation written by [save]. One whose time already ran out is still restored, so the next update announces the FECHE. Bad text is ignored. */
    fun restore(s: String): Boolean = runCatching { val p = s.split(';'); if (p.size != 12) return false
        op = RoomOp(p[0].toInt(), p[1].toDouble(), p[2].toLong(), p[3].toInt(), RoomPlan(p[4].toInt(), p[5].toInt(), p[6].toDouble(), p[7].toDouble()), p[8].toDouble(), p[9].toDouble(), p[10].toDouble(), p[11].toBoolean())
        lastDir = op!!.dir; restored = true; true }.getOrDefault(false)
    /** True from [restore] until the first update with a reading: the caller must pass the extremes since the operation started, not just the price. */
    var restored = false; private set

    /** [high] and [low] are the extremes since the last call (the lab passes the candle's; live they are the price itself). */
    fun update(v: RoomsView?, price: Double, now: Long, high: Double = price, low: Double = price, blind: Boolean = true, /** Closed M1 candles for the calculated exit; null = that exit is not evaluated. */ closed: List<Candle>? = null): List<RoomAlert> {
        if (op == null) exitView = null
        if (v == null) {                                    // no reading (feed late or down): the clock still runs, so the time exit is never lost
            val c = op ?: return emptyList(); if (now < c.end) return emptyList()
            val was = restored; restored = false          // closed without a known price (app was closed, or no data): recorded apart, so no scoreboard sums a made-up result
            trades += RoomTrade(c.dir, c.entry, price, c.start, now, c.minutes, if (was || blind) NO_PRICE else "TEMPO", c.atr); op = null
            // [blind] only chooses the words: the clock closed it with the feed alive (false) or without data (true)
            return listOf(RoomAlert(now, RoomAlertKind.FECHE, c.dir, c.minutes, "FECHE A OPERAÇÃO", if (was) "tempo encerrado com o aplicativo fechado · resultado desconhecido: confira na corretora"
                else if (blind) "tempo encerrado · SEM DADOS: confira o preço na corretora" else "tempo do scalp de ${c.minutes} min encerrado"))
        }
        if (v.dir != seenDir) { seenDir = v.dir; seenSince = now }
        val steady = now - seenSince >= holdMs
        val out = ArrayList<RoomAlert>(2)
        val cur = op
        if (cur != null && restored && now >= cur.end) {          // the time ran out while the app was closed: what happened in between is not known, so no target or stop is claimed
            restored = false; out += RoomAlert(now, RoomAlertKind.FECHE, cur.dir, cur.minutes, "FECHE A OPERAÇÃO", "tempo encerrado com o aplicativo fechado · resultado desconhecido: confira na corretora")
            trades += RoomTrade(cur.dir, cur.entry, price, cur.start, now, cur.minutes, NO_PRICE, cur.atr); op = null
        } else if (cur != null) {
            restored = false
            val flipped = flipExit && v.dir == -cur.dir && now - seenSince >= flipMs
            val hitStop = !cur.stop.isNaN() && (if (cur.dir > 0) low <= cur.stop else high >= cur.stop)          // the stop is checked first: when both are inside one candle the loss counts
            val hitTarget = !hitStop && !cur.target.isNaN() && (if (cur.dir > 0) high >= cur.target else low <= cur.target)
            val best = if (cur.dir > 0) high else low; peak = max(peak, (best - cur.entry) * cur.dir)
            val ev = if (closed == null) null else RoomExit.read(closed, cur, price, now, peak, exitCfg, best); exitView = ev
            val calc = !hitStop && !hitTarget && ev != null && ev.exit.isNotEmpty()
            if (calc && now < cur.end && !flipped) {
                out += RoomAlert(now, RoomAlertKind.FECHE, cur.dir, cur.minutes, "FECHE A OPERAÇÃO", "SAÍDA CALCULADA · " + ev!!.exit)
                trades += RoomTrade(cur.dir, cur.entry, if (ev.kind == "ALVO_CALC") ev.calcTarget else price, cur.start, now, cur.minutes, ev.kind, cur.atr); op = null; exitView = null
                if (rearm) lastDir = 0
            } else
            if (hitStop || hitTarget || now >= cur.end || flipped) {
                val why = if (hitStop) "stop técnico atingido" + (if (!cur.atr.isNaN() && (cur.stop - price) * cur.dir > 0.5 * cur.atr) " · o preço já passou do stop" else "") else if (hitTarget) "ALVO ATINGIDO" else if (flipped) "as salas viraram para ${if (v.dir > 0) "COMPRA" else "VENDA"}" else "tempo do scalp de ${cur.minutes} min encerrado"
                out += RoomAlert(now, RoomAlertKind.FECHE, cur.dir, cur.minutes, "FECHE A OPERAÇÃO", why)
                trades += RoomTrade(cur.dir, cur.entry, if (hitStop) cur.stop else if (hitTarget) cur.target else price, cur.start, now, cur.minutes,
                    if (hitStop) "STOP" else if (hitTarget) "ALVO" else if (flipped) "VIRADA" else "TEMPO", cur.atr); op = null
                if (rearm && !flipped) lastDir = 0
            }
        }
        if (steady && v.dir == 0) lastDir = 0
        val plan = v.plan
        if (op == null && steady && v.dir != 0 && v.dir != lastDir && plan != null) {
            val a = v.atr; val levels = !a.isNaN() && targetAtr > 0 && stopAtr > 0; val strong = !a.isNaN() && strongAtr > 0 && a >= strongAtr
            lastDir = v.dir; peak = 0.0; op = RoomOp(v.dir, price, now, plan.minutes, plan, if (levels) price + v.dir * targetAtr * a else Double.NaN, if (levels) price - v.dir * stopAtr * a else Double.NaN, a, strong)
            out += RoomAlert(now, RoomAlertKind.ENTRADA, v.dir, plan.minutes, (if (v.dir > 0) "COMPRA" else "VENDA") + " — " + label(plan.minutes),
                "${v.agree} de 3 salas a favor" + (if (v.against > 0) ", ${v.against} contra" else "") + " · ${v.summary}", strong)
        }
        return out
    }

    companion object {
        /** [RoomTrade.why] of an operation closed by the clock with no trustworthy price. */
        const val NO_PRICE = "SEM_PRECO"
        fun label(minutes: Int) = when (minutes) { 1 -> "SCALP RÁPIDO (1 MIN)"; 2 -> "FAÇA 2 MINUTOS DE SCALP"; else -> "SCALP LONGO — $minutes MINUTOS" }
    }
}
