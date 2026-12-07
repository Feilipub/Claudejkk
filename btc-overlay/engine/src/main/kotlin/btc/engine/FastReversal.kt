package btc.engine

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * One definition of "fast reversal" on 1-second prices: the price ran one way for [trendSec] seconds (at least [RUN] times the normal
 * move for that time) and in the last [w] seconds came back at least [k] times the normal move for [w] seconds. With [flow], the
 * aggressive volume of those [w] seconds must also be on the side of the comeback.
 */
class RevRule(val trendSec: Int, val w: Int, val k: Double, val flow: Boolean) {
    val code get() = "$trendSec/$w/$k/${if (flow) 1 else 0}"
    val text get() = "depois de ${trendSec / 60} min andando para um lado, o preço devolve em $w s pelo menos ${if (k % 1.0 == 0.0) k.toInt().toString() else k.toString()}× o movimento normal desse tempo" + (if (flow) ", com a agressão a mercado do mesmo lado da devolução" else "")
    companion object { fun of(s: String): RevRule? = runCatching { val p = s.split('/'); RevRule(p[0].toInt(), p[1].toInt(), p[2].toDouble(), p[3] == "1") }.getOrNull() }
}

/** A fast reversal seen at [time]. [dir] = the side of the comeback (-1 = price turning DOWN after a rise); [move] = how much it came back in [seconds]; [run] = the move it is undoing. */
class RevAlert(val time: Long, val dir: Int, val price: Double, val move: Double, val seconds: Int, val run: Double)

/**
 * What the lab measured for the chosen rule, on the test period. [after]: seconds after the alert -> [share of alerts with the price further
 * in the reversal's direction, mean move in that direction]. [vsClose]: mean distance, in the reversal's direction, between the alert price and
 * the close of the 1-minute candle in progress (what a reader of closed candles sees later), and the mean seconds until that close.
 */
class RevModel(val rule: RevRule, val period: String, val selection: String, val n: Int, val perDay: Double, val after: Map<Int, DoubleArray>, val vsClose: DoubleArray, val verdict: String)

/** Detection — not prediction — of a fast move against the recent run. Pure function of closed seconds. */
object FastReversal {
    const val NEED = 330; const val RUN = 1.0; const val COOLDOWN_SEC = 45
    /** The reversal's side at index [e] of the 1-second closes [c] (cumulative volume [cv], cumulative taker-buy volume [cb]); 0 = none. */
    fun check(c: DoubleArray, cv: DoubleArray, cb: DoubleArray, e: Int, r: RevRule, sigma: Double = Scalp30.sigma(c, e)): Int {
        if (e - r.w - r.trendSec < 0 || sigma <= 0) return 0
        val run = c[e - r.w] - c[e - r.w - r.trendSec]; val back = c[e] - c[e - r.w]
        if (run == 0.0 || back * run >= 0 || abs(run) < RUN * sigma * sqrt(r.trendSec.toDouble()) || abs(back) < r.k * sigma * sqrt(r.w.toDouble())) return 0
        if (r.flow) { val vol = cv[e] - cv[e - r.w]; val buy = cb[e] - cb[e - r.w]; if (vol <= 0) return 0; val share = buy / vol; if (if (back > 0) share < 0.55 else share > 0.45) return 0 }
        return if (back > 0) 1 else -1
    }
}

/**
 * Live watcher: feed it every closed second; [onSecond] returns an alert when the rule fires (at most one per [FastReversal.COOLDOWN_SEC] and side).
 * It warns that the move is happening NOW; whether it continues is what [RevModel] reports, not a promise.
 */
class ReversalWatch(val model: RevModel?) {
    private val secs = java.util.TreeMap<Long, Sec>(); private var lastUp = 0L; private var lastDown = 0L
    fun onSecond(s: Sec): RevAlert? { val m = model ?: return null; if (!(s.c > 0) || s.t % 1000 != 0L) return null
        val newest = secs.isEmpty() || s.t > secs.lastKey(); secs[s.t] = s; while (secs.size > 700) secs.pollFirstEntry(); if (!newest) return null
        val n = FastReversal.NEED + 1; val first = s.t - (n - 1) * 1000L; val c = DoubleArray(n) { Double.NaN }; val v = DoubleArray(n); val b = DoubleArray(n); var have = 0
        for ((t, x) in secs.tailMap(first, true)) { val i = ((t - first) / 1000).toInt(); if (i in 0 until n) { c[i] = x.c; v[i] = x.v; b[i] = x.tb; have++ } }
        if (n - have > 30) return null
        var seen = Double.NaN; for (i in 0 until n) { if (c[i].isNaN()) c[i] = seen else seen = c[i] }; var f = n - 1; while (f >= 0 && !c[f].isNaN()) f--; if (f >= 0) { val fill = c[f + 1]; for (i in 0..f) c[i] = fill }
        val cv = DoubleArray(n); val cb = DoubleArray(n); var sv = 0.0; var sb = 0.0; for (i in 0 until n) { sv += v[i]; sb += b[i]; cv[i] = sv; cb[i] = sb }
        val e = n - 1; val dir = FastReversal.check(c, cv, cb, e, m.rule); if (dir == 0) return null
        if (dir > 0) { if (s.t - lastUp < FastReversal.COOLDOWN_SEC * 1000L) return null; lastUp = s.t } else { if (s.t - lastDown < FastReversal.COOLDOWN_SEC * 1000L) return null; lastDown = s.t }
        return RevAlert(s.t + 1000, dir, c[e], abs(c[e] - c[e - m.rule.w]), m.rule.w, abs(c[e - m.rule.w] - c[e - m.rule.w - m.rule.trendSec]))
    }
}
