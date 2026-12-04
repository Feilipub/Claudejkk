package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * TONY'S OFFICE: 500 M1 scalpers ("capangas") working for him. Each one is a real, different rule: one of ten families of
 * scalping logic with its own pair of parameters, so no two compute the same thing. On every closed M1 candle each one says
 * buy, sell or nothing. Every call is settled [HORIZON] candles later against the price that actually came, and a capanga's
 * weight is his own recent score: one whose calls have been losing is benched (weight zero) until his calls work again.
 *
 * This is a quantitative committee, not artificial intelligence, and its score is a record of the last candles, not a
 * forecast. Nothing here sends an order.
 */
enum class GangFamily(val label: String, val rule: String) {
    MOMENTO("Momento", "segue o deslocamento dos últimos N candles quando passa de K ATR"),
    MEDIAS("Médias", "segue a média rápida acima ou abaixo da lenta"),
    RSI("RSI", "compra o RSI no chão e vende no teto"),
    ROMPIMENTO("Rompimento", "segue o fechamento além da máxima ou mínima de N candles"),
    ARMADILHA("Armadilha", "opera contra o rompimento que falhou e deixou pavio"),
    BANDAS("Bandas", "opera a volta do preço esticado além de Z desvios da média"),
    IMPULSO("Impulso", "segue o candle de corpo grande que fecha perto do extremo"),
    PULLBACK("Pullback", "entra a favor da tendência depois de M candles de recuo"),
    FLUXO("Fluxo", "segue o lado dos agressores no volume (só com dado de agressão)"),
    FAIXA("Faixa", "posição do preço dentro da faixa de N candles"),
}

class Capanga(val id: Int, val family: GangFamily, val a: Int, val b: Double, val mode: Int) {
    val name get() = family.label.take(3).uppercase() + "-" + String.format("%03d", id + 1)
}

/** Column view of the candles with the few indicators the gang shares, computed once per candle. */
class GangFrame(cs: List<Candle>) {
    val n = cs.size
    val o = DoubleArray(n) { cs[it].open }; val h = DoubleArray(n) { cs[it].high }; val l = DoubleArray(n) { cs[it].low }; val c = DoubleArray(n) { cs[it].close }
    val v = DoubleArray(n) { cs[it].volume }; val tb = DoubleArray(n) { cs[it].takerBuy }
    val atr = DoubleArray(n).also { a -> var s = 0.0; for (i in 0 until n) { val tr = if (i == 0) h[i] - l[i] else max(h[i] - l[i], max(abs(h[i] - c[i - 1]), abs(l[i] - c[i - 1]))); s = if (i < 14) (s * i + tr) / (i + 1) else (s * 13 + tr) / 14; a[i] = s } }
    private val emas = HashMap<Int, DoubleArray>(); private val rsis = HashMap<Int, DoubleArray>()
    fun ema(p: Int) = emas.getOrPut(p) { val e = DoubleArray(n); val k = 2.0 / (p + 1); for (i in 0 until n) e[i] = if (i == 0) c[0] else e[i - 1] + k * (c[i] - e[i - 1]); e }
    fun rsi(p: Int) = rsis.getOrPut(p) { val r = DoubleArray(n) { 50.0 }; var g = 0.0; var d = 0.0; for (i in 1 until n) { val x = c[i] - c[i - 1]; val up = max(x, 0.0); val dn = max(-x, 0.0); val q = min(i, p)
        g = (g * (q - 1) + up) / q; d = (d * (q - 1) + dn) / q; r[i] = if (g + d == 0.0) 50.0 else 100.0 * g / (g + d) }; r }
    fun hi(i: Int, k: Int): Double { var m = -Double.MAX_VALUE; for (j in max(0, i - k) until i) if (h[j] > m) m = h[j]; return m }          // highest high of the k candles BEFORE i
    fun lo(i: Int, k: Int): Double { var m = Double.MAX_VALUE; for (j in max(0, i - k) until i) if (l[j] < m) m = l[j]; return m }
}

class CapangaView(val name: String, val family: GangFamily, val dir: Int, val score: Double, val calls: Int)
class GangFamilyView(val family: GangFamily, val buy: Int, val sell: Int, val active: Int, val score: Double)
class OfficeView(val time: Long, /** +1 buy, -1 sell, 0 no side. */ val dir: Int, val buy: Int, val sell: Int, val neutral: Int, val buyWeight: Double, val sellWeight: Double,
                 /** Capangas whose own recent score is positive (they carry weight). */ val active: Int, val benched: Int, val families: List<GangFamilyView>, val top: List<CapangaView>,
                 /** Candles replayed so far to build the scores. */ val scored: Int, /** True while the weights come from too few settled calls: the side is the plain majority. */ val warming: Boolean) {
    val total get() = buy + sell + neutral
    val summary get() = "escritório: $buy compram, $sell vendem, $neutral calados; peso ${TonyFmt.n(buyWeight, 1)} compra × ${TonyFmt.n(sellWeight, 1)} venda; $active com placar positivo, $benched no banco"
}

class TonyOffice {
    /** What docs/office-lab.md measured (BTCUSDT M1, 90 days, cost US$ 6.40): shown wherever the Contínuo profile is offered. */
    object Measured { const val PER_DAY = 300; const val NET_BEST = -3.69; const val NET_WORST = -4.77
        const val TEXT = "Medido em 90 dias de BTCUSDT M1: cerca de 300 entradas por dia e perda de 3,7 a 4,8 por operação depois do custo de 6,40. Operar CONTRA o escritório deu resultado parecido (−3,2 a −3,9): o escritório não mostrou vantagem sobre o acaso; ele entrega frequência, não lucro." }
    val gang: List<Capanga> = build()
    private val score = DoubleArray(SIZE); private val calls = IntArray(SIZE)
    private val pending = ArrayDeque<Triple<ByteArray, Double, Double>>()          // votes, close, atr of the last HORIZON closed candles
    private var lastTime = 0L; private var scored = 0
    @Volatile var view: OfficeView? = null; private set

    companion object {
        const val SIZE = 500; const val HORIZON = 3; const val MIN_CALLS = 8; const val WINDOW = 320; const val WARM = 70; private const val ALPHA = 1.0 / 40
        private fun build(): List<Capanga> { val g = ArrayList<Capanga>(SIZE); fun add(f: GangFamily, a: Int, b: Double, m: Int = 0) { g += Capanga(g.size, f, a, b, m) }
            for (a in intArrayOf(1, 2, 3, 4, 5, 6, 8, 10, 12, 15)) for (b in doubleArrayOf(0.1, 0.25, 0.5, 0.8, 1.2)) add(GangFamily.MOMENTO, a, b)
            for (a in intArrayOf(3, 5, 8, 10, 13)) for (b in doubleArrayOf(2.0, 2.5, 3.0, 4.0, 5.0)) for (m in 0..1) add(GangFamily.MEDIAS, a, b, m)
            for (a in intArrayOf(3, 5, 7, 9, 14)) for (b in doubleArrayOf(10.0, 15.0, 20.0, 25.0, 30.0)) for (m in 0..1) add(GangFamily.RSI, a, b, m)
            for (a in intArrayOf(5, 8, 10, 15, 20, 30, 40, 50, 60, 90)) for (b in doubleArrayOf(0.0, 0.1, 0.2, 0.35, 0.5)) add(GangFamily.ROMPIMENTO, a, b)
            for (a in intArrayOf(5, 8, 10, 15, 20, 30, 40, 50, 60, 90)) for (b in doubleArrayOf(0.3, 0.4, 0.5, 0.6, 0.7)) add(GangFamily.ARMADILHA, a, b)
            for (a in intArrayOf(10, 15, 20, 30, 40)) for (b in doubleArrayOf(1.5, 1.8, 2.0, 2.3, 2.6)) for (m in 0..1) add(GangFamily.BANDAS, a, b, m)
            for (a in intArrayOf(60, 70, 80, 90, 95)) for (b in doubleArrayOf(0.6, 0.8, 1.0, 1.3, 1.6)) for (m in 0..1) add(GangFamily.IMPULSO, a, b, m)
            for (a in intArrayOf(10, 20, 30, 50, 80)) for (b in doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0)) for (m in 0..1) add(GangFamily.PULLBACK, a, b, m)
            for (a in intArrayOf(1, 2, 3, 5, 8)) for (b in doubleArrayOf(0.55, 0.6, 0.65, 0.7, 0.75)) for (m in 0..1) add(GangFamily.FLUXO, a, b, m)
            for (a in intArrayOf(8, 14, 20, 30, 50)) for (b in doubleArrayOf(0.1, 0.15, 0.2, 0.25, 0.3)) for (m in 0..1) add(GangFamily.FAIXA, a, b, m)
            check(g.size == SIZE); return g }

        /** What capanga [k] says on closed candle [i]: +1, -1 or 0. Only candles up to [i] are read. */
        fun vote(k: Capanga, f: GangFrame, i: Int): Int { val a = k.a; val b = k.b; val atr = f.atr[i]; if (atr <= 0.0 || i < 2) return 0; val c = f.c[i]
            when (k.family) {
                GangFamily.MOMENTO -> { if (i < a) return 0; val x = (c - f.c[i - a]) / atr; val th = b * sqrt(a.toDouble()); return if (x > th) 1 else if (x < -th) -1 else 0 }
                GangFamily.MEDIAS -> { val fa = f.ema(a)[i]; val sl = f.ema((a * b).toInt())[i]; val d = if (fa > sl) 1 else if (fa < sl) -1 else 0; return if (k.mode == 0) d else if ((c - fa) * d > 0) d else 0 }
                GangFamily.RSI -> { val r = f.rsi(a); return if (k.mode == 0) (if (r[i] < b) 1 else if (r[i] > 100 - b) -1 else 0) else (if (r[i - 1] < b && r[i] > r[i - 1]) 1 else if (r[i - 1] > 100 - b && r[i] < r[i - 1]) -1 else 0) }
                GangFamily.ROMPIMENTO -> { if (i < a) return 0; return if (c > f.hi(i, a) + b * atr) 1 else if (c < f.lo(i, a) - b * atr) -1 else 0 }
                GangFamily.ARMADILHA -> { if (i < a) return 0; val rg = f.h[i] - f.l[i]; if (rg <= 0) return 0; val ph = f.hi(i, a); val pl = f.lo(i, a)
                    return if (f.h[i] > ph && c < ph && (f.h[i] - max(c, f.o[i])) / rg >= b) -1 else if (f.l[i] < pl && c > pl && (min(c, f.o[i]) - f.l[i]) / rg >= b) 1 else 0 }
                GangFamily.BANDAS -> { if (i < a) return 0; var s = 0.0; var q = 0.0; for (j in i - a + 1..i) s += f.c[j]; val m = s / a; for (j in i - a + 1..i) q += (f.c[j] - m) * (f.c[j] - m); val sd = sqrt(q / a); if (sd <= 0) return 0
                    val z = (c - m) / sd; if (k.mode == 0) return if (z > b) -1 else if (z < -b) 1 else 0
                    val zp = (f.c[i - 1] - m) / sd; return if (zp > b && z < zp) -1 else if (zp < -b && z > zp) 1 else 0 }
                GangFamily.IMPULSO -> { val rg = f.h[i] - f.l[i]; if (rg <= 0) return 0; val body = c - f.o[i]; if (abs(body) < b * atr) return 0; val pos = (c - f.l[i]) / rg; val d = if (body > 0 && pos >= a / 100.0) 1 else if (body < 0 && pos <= 1 - a / 100.0) -1 else 0
                    if (d == 0 || k.mode == 0) return d; if (i < 20) return 0; var s = 0.0; for (j in i - 20 until i) s += f.v[j]; return if (f.v[i] > s / 20) d else 0 }
                GangFamily.PULLBACK -> { val m = b.toInt(); if (i < m + 2) return 0; val e = f.ema(a); val d = if (e[i] > e[i - 3.coerceAtMost(i)] && c > e[i]) 1 else if (e[i] < e[i - 3.coerceAtMost(i)] && c < e[i]) -1 else 0; if (d == 0) return 0
                    if ((c - f.c[i - 1]) * d <= 0) return 0; for (j in 1..m) if ((f.c[i - j] - f.c[i - j - 1]) * d >= 0) return 0
                    return if (k.mode == 0) d else { val fast = f.ema(5); var touched = false; for (j in 1..m) if ((if (d > 0) f.l[i - j] <= fast[i - j] else f.h[i - j] >= fast[i - j])) touched = true; if (touched) d else 0 } }
                GangFamily.FLUXO -> { if (i < a) return 0; var t = 0.0; var vv = 0.0; for (j in i - a + 1..i) { if (f.tb[j].isNaN()) return 0; t += f.tb[j]; vv += f.v[j] }; if (vv <= 0) return 0; val sh = t / vv
                    val d = if (sh >= b) 1 else if (sh <= 1 - b) -1 else 0; return if (k.mode == 0) d else if ((c - f.c[i - a]) * d > 0) d else 0 }
                GangFamily.FAIXA -> { if (i < a) return 0; val hh = max(f.hi(i, a), f.h[i]); val ll = min(f.lo(i, a), f.l[i]); if (hh <= ll) return 0; val p = (c - ll) / (hh - ll)
                    return if (k.mode == 0) (if (p >= 1 - b && c > f.c[i - 1]) 1 else if (p <= b && c < f.c[i - 1]) -1 else 0) else (if (p <= b && c > f.c[i - 1]) 1 else if (p >= 1 - b && c < f.c[i - 1]) -1 else 0) }
            }
        }
    }

    fun reset() { score.fill(0.0); calls.fill(0); pending.clear(); lastTime = 0; scored = 0; view = null }

    /** [closed]: closed M1 candles, oldest first. Candles already seen are skipped; a gap in time restarts the scores. Returns the office's reading of the last one. */
    fun onClosed(closed: List<Candle>): OfficeView? { if (closed.size < WARM) return view
        val lastT = closed.last().openTime; if (lastT <= lastTime) return view
        var from = closed.indexOfLast { it.openTime <= lastTime } + 1
        if (lastTime == 0L || from == 0 || closed[from].openTime - lastTime > 60_000L) { reset(); val start = max(WARM, closed.size - 900); if (closed.size - 1 > start) { val f = GangFrame(closed.subList(max(0, start - WINDOW), closed.size)); val off = start - max(0, start - WINDOW); for (i in off until f.n - 1) settle(f, i, false, 0L) }; from = closed.size - 1 }
        var out: OfficeView? = null
        for (i in from until closed.size) { val f = GangFrame(if (i + 1 > WINDOW) closed.subList(i + 1 - WINDOW, i + 1) else closed.subList(0, i + 1)); out = settle(f, f.n - 1, true, closed[i].openTime) }
        lastTime = lastT; view = out; return out }

    /** Settles the calls made [HORIZON] candles ago against candle [i], takes the new votes and (when [make]) builds the view. */
    private fun settle(f: GangFrame, i: Int, make: Boolean, time: Long): OfficeView? {
        if (pending.size == HORIZON) { val (pv, pc, pa) = pending.removeFirst(); val mv = (f.c[i] - pc) / pa
            for (k in 0 until SIZE) { val d = pv[k].toInt(); if (d != 0) { score[k] += ALPHA * (mv * d - score[k]); calls[k]++ } } }
        val votes = ByteArray(SIZE); for (k in 0 until SIZE) votes[k] = vote(gang[k], f, i).toByte()
        pending.addLast(Triple(votes, f.c[i], f.atr[i])); scored++
        if (!make) return null
        var buy = 0; var sell = 0; var bw = 0.0; var sw = 0.0; var active = 0; var benched = 0
        val fb = IntArray(GangFamily.entries.size); val fs = IntArray(GangFamily.entries.size); val fa = IntArray(GangFamily.entries.size); val fsc = DoubleArray(GangFamily.entries.size)
        for (k in 0 until SIZE) { val d = votes[k].toInt(); val w = if (calls[k] >= MIN_CALLS && score[k] > 0) score[k] else 0.0; val fi = gang[k].family.ordinal
            if (calls[k] >= MIN_CALLS) { if (w > 0) { active++; fa[fi]++ } else benched++ }; fsc[fi] += score[k] / 50
            if (d > 0) { buy++; fb[fi]++; bw += w } else if (d < 0) { sell++; fs[fi]++; sw += w } }
        val warming = active < 20
        val dir = if (!warming && bw != sw && bw + sw > 0) (if (bw > sw) 1 else -1) else if (buy != sell) (if (buy > sell) 1 else -1) else 0
        val top = (0 until SIZE).filter { votes[it].toInt() != 0 && calls[it] >= MIN_CALLS }.sortedByDescending { score[it] }.take(8).map { CapangaView(gang[it].name, gang[it].family, votes[it].toInt(), score[it], calls[it]) }
        return OfficeView(time, dir, buy, sell, SIZE - buy - sell, bw, sw, active, benched, GangFamily.entries.map { GangFamilyView(it, fb[it.ordinal], fs[it.ordinal], fa[it.ordinal], fsc[it.ordinal]) }, top, scored, warming) }
}
