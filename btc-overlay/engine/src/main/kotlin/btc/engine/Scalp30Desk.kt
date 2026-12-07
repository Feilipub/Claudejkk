package btc.engine

import kotlin.math.sqrt

/** One call of the desk and what happened to it. [entry] is the price [delaySec] after the call, [exit] 30 seconds later; [gross] is the move in favour, before cost. */
class S30Record(val time: Long, val dir: Int, val tier: Int, val price: Double, val delaySec: Int, val score: Double, val holdSec: Int = Scalp30.HOLD_SEC) {
    var entry = Double.NaN; var exit = Double.NaN; var gross = Double.NaN; var done = false
    /** When the user tapped "entrei" (0 = never), the price then, and the result counted from that instant. */
    var userAt = 0L; var userEntry = Double.NaN; var userGross = Double.NaN; var userDone = false
    val entryAt get() = time + delaySec * 1000L
    val exitAt get() = entryAt + holdSec * 1000L
    val userExitAt get() = userAt + holdSec * 1000L
}

/** Settled calls of one kind. A result of exactly zero is a tie and stays out of the hit rate; [gross] is the mean move in favour before cost. */
class S30Tally(val wins: Int, val losses: Int, val ties: Int, val sum: Double) {
    val n get() = wins + losses
    val all get() = wins + losses + ties
    val hit get() = if (n == 0) Double.NaN else wins.toDouble() / n
    val se get() = if (n == 0) Double.NaN else sqrt(hit * (1 - hit) / n)
    val gross get() = if (all == 0) Double.NaN else sum / all
}

/** Live record of one specialist on this device: how often its (oriented) side was right over the 30 seconds. */
class S30Live(val spec: S30Spec, val stat: S30Stat?, val wins: Int, val losses: Int) { val n get() = wins + losses; val hit get() = if (n == 0) Double.NaN else wins.toDouble() / n }

/** What the screens show. Immutable snapshot. */
class Scalp30View(val now: Long, val price: Double, val signal: Scalp30Signal?, val active: S30Record?, val nextAt: Long, val records: List<S30Record>,
    val live: S30Tally, val liveUser: S30Tally, val byTier: List<S30Tally>, val specs: List<S30Live>, val missing: Int, val ready: Boolean, val note: String,
    /** Milliseconds after the call during which "entrei" is accepted, the seconds a position is held and the minutes of one candle. */
    val enterMs: Long = 25_000, val holdSec: Int = Scalp30.HOLD_SEC, val unit: Int = 1)

/**
 * The 30-second scalp desk: keeps the last seconds, makes the specialists speak ONCE at the close of every 1-minute candle and settles the
 * call 30 seconds after the entry. It never sends an order and never changes a weight: weights come from [model]. One caller thread.
 */
class Scalp30Desk(val model: Scalp30Model?, var delaySec: Int = model?.delaySec ?: 2) {
    private val unit = model?.unit ?: 1; private val hold = model?.holdSec ?: Scalp30.HOLD_SEC; private val period = 60_000L * unit
    /** "Entrei" is accepted for 25 s on the 30-second scalp and for a minute on longer holds. */
    val enterMs = minOf(hold * 1000L * 5 / 6, 60_000L); private val keep = KEEP * unit
    private val secs = java.util.TreeMap<Long, Sec>()
    private val records = ArrayDeque<S30Record>()
    private val pendingVotes = HashMap<Long, List<S30Vote>>()
    private val specWins = HashMap<String, Int>(); private val specLosses = HashMap<String, Int>()
    private var lastMinute = 0L; private var signal: Scalp30Signal? = null; private var price = Double.NaN
    /** A new call was issued by the last [tick]; a record settled by the last [tick]. The caller alerts once. */
    var fresh: Scalp30Signal? = null; var settled: S30Record? = null

    fun onSecond(s: Sec) { if (s.c > 0) { secs[s.t] = s; price = secs.lastEntry().value.c; while (secs.size > keep) secs.pollFirstEntry() } }
    fun onPrice(p: Double) { if (p > 0) price = p }
    /** Price at the end of the second that closes at [t] (the last one before it when that second is missing and recent enough). */
    private fun priceAt(t: Long): Double { val e = secs.floorEntry(t - 1000) ?: return Double.NaN; return if (t - 1000 - e.key <= 5_000) e.value.c else Double.NaN }
    private fun have(t: Long) = secs.isNotEmpty() && secs.lastKey() + 1000 >= t

    /** [now] = the exchange's time. Issues the call of the minute that just closed (once), settles what expired. */
    fun tick(now: Long): Scalp30View {
        fresh = null; settled = null; val minute = now / period * period
        // the last second of the minute arrives a moment after the boundary: wait for it, but never more than GRACE_MS
        if (minute > lastMinute && model != null && (have(minute) || now - minute >= GRACE_MS)) {
            if (lastMinute == 0L && now - minute > LATE_MS) lastMinute = minute          // started in the middle of a minute: the first call is the next close
            else { lastMinute = minute; val s = Scalp30.signal(secs.values, minute, model); signal = s; fresh = s
                if (s.dir != 0) { records.addLast(S30Record(minute, s.dir, s.tier, s.price, delaySec, s.score, hold)); pendingVotes[minute] = s.votes; while (records.size > MAX_RECORDS) records.removeFirst() } }
        }
        for (r in records) {
            if (!r.done && have(r.exitAt)) { r.entry = priceAt(r.entryAt); r.exit = priceAt(r.exitAt); r.gross = if (r.entry.isNaN() || r.exit.isNaN()) Double.NaN else Scalp30.gross(r.dir, r.entry, r.exit); r.done = true; settled = r
                // every specialist that spoke is scored on the same 30 seconds, by its own oriented side
                val move = r.exit - r.entry; pendingVotes.remove(r.time)?.let { vs -> if (!move.isNaN() && move != 0.0) for (v in vs) if (v.dir != 0) { val m = if (v.dir * move > 0) specWins else specLosses; m[v.spec.id] = (m[v.spec.id] ?: 0) + 1 } } }
            else if (!r.done && now - r.exitAt > 20_000) { r.done = true; settled = r; pendingVotes.remove(r.time) }
            if (r.userAt != 0L && !r.userDone) { if (have(r.userExitAt)) { val x = priceAt(r.userExitAt); r.userGross = if (x.isNaN()) Double.NaN else Scalp30.gross(r.dir, r.userEntry, x); r.userDone = true } else if (now - r.userExitAt > 20_000) r.userDone = true }
        }
        return view(now)
    }
    /** The user says they entered the current call now: the result is then also counted from this instant. False when there is nothing to enter. */
    fun userEntered(now: Long): Boolean { val r = records.lastOrNull() ?: return false; if (r.userAt != 0L || now - r.time > enterMs || price.isNaN()) return false; r.userAt = now; r.userEntry = price; return true }

    private fun tally(rs: List<S30Record>, user: Boolean): S30Tally { var w = 0; var l = 0; var t = 0; var sum = 0.0
        for (r in rs) { val g = if (user) r.userGross else r.gross; val d = if (user) r.userDone else r.done; if (!d || g.isNaN()) continue; if (g > 0) w++ else if (g < 0) l++ else t++; sum += g }; return S30Tally(w, l, t, sum) }
    fun view(now: Long): Scalp30View { val list = records.toList(); val want = (Scalp30.NEED + 1) * unit; val first = now - want * 1000L; val got = secs.tailMap(first, true).size
        val active = list.lastOrNull()?.takeIf { !it.done && now < it.exitAt + 2_000 }
        return Scalp30View(now, price, signal, active, now / period * period + period, list.asReversed(), tally(list, false), tally(list.filter { it.userAt != 0L }, true), (0 until 3).map { t -> tally(list.filter { it.tier == t }, false) },
            Scalp30.SPECS.map { S30Live(it, model?.specs?.get(it.id), specWins[it.id] ?: 0, specLosses[it.id] ?: 0) }, (want - got).coerceAtLeast(0), model != null && got >= want - Scalp30.MAX_MISSING * unit,
            if (model == null) "o laboratório ainda não mediu este ativo: sem pesos, sem sinal" else "", enterMs, hold, unit) }

    /** Records and the specialists' live counts; the seconds are not saved (the feed refills them). */
    fun save(): String = buildString { append("S30|").append(Scalp30.SPECS.joinToString(",") { "${it.id}:${specWins[it.id] ?: 0}:${specLosses[it.id] ?: 0}" }).append('\n')
        for (r in records) append(listOf(r.time, r.dir, r.tier, r.price, r.delaySec, r.score, r.entry, r.exit, r.gross, r.done, r.userAt, r.userEntry, r.userGross, r.userDone).joinToString(";")).append('\n') }
    fun restore(s: String) { records.clear(); specWins.clear(); specLosses.clear(); pendingVotes.clear()
        for (l in s.lineSequence()) { if (l.startsWith("S30|")) { for (p in l.substring(4).split(',')) { val q = p.split(':'); if (q.size == 3 && q[0] in Scalp30.BY_ID) runCatching { specWins[q[0]] = q[1].toInt(); specLosses[q[0]] = q[2].toInt() } }; continue }
            val p = l.split(';'); if (p.size < 14) continue
            runCatching { val r = S30Record(p[0].toLong(), p[1].toInt(), p[2].toInt(), p[3].toDouble(), p[4].toInt(), p[5].toDouble(), hold); r.entry = p[6].toDouble(); r.exit = p[7].toDouble(); r.gross = p[8].toDouble(); r.done = true
                r.userAt = p[10].toLong(); r.userEntry = p[11].toDouble(); r.userGross = p[12].toDouble(); r.userDone = r.userAt != 0L; records.addLast(r) } }
        lastMinute = 0L }
    fun clearHistory() { records.clear(); specWins.clear(); specLosses.clear(); pendingVotes.clear() }
    companion object { const val KEEP = 900; const val MAX_RECORDS = 3000; const val GRACE_MS = 1500L; const val LATE_MS = 5_000L }
}
