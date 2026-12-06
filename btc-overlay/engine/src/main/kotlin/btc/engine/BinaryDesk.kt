package btc.engine

import kotlin.math.sqrt

/** One issued signal and what happened to it. Prices are the feed's; [entry] is the price [delaySec] after the signal, [exit] 30 seconds later. */
class BinRecord(val time: Long, val dir: Int, val cell: Int, val price: Double, val delaySec: Int) {
    var entry = Double.NaN; var exit = Double.NaN; var outcome: BinOutcome? = null
    /** When the user tapped "entrei" (0 = never) and the result counted from that instant. */
    var userAt = 0L; var userEntry = Double.NaN; var userExit = Double.NaN; var userOutcome: BinOutcome? = null
    val entryAt get() = time + delaySec * 1000L
    val expiryAt get() = entryAt + BinaryEngine.EXPIRY_SEC * 1000L
}

/** Wins, losses and ties of a set of settled signals. Ties are outside the hit rate. */
class BinTally(val wins: Int, val losses: Int, val ties: Int) {
    val n get() = wins + losses
    val hit get() = if (n == 0) Double.NaN else wins.toDouble() / n
    /** Standard error of [hit]: with few signals the hit rate says little. */
    val se get() = if (n == 0) Double.NaN else sqrt(hit * (1 - hit) / n)
}

/** What the screens show. Immutable snapshot. */
class BinaryView(val now: Long, val price: Double, val signal: BinarySignal?, val active: BinRecord?, val nextAt: Long, val records: List<BinRecord>, val live: BinTally, val liveUser: BinTally, val byCell: List<BinTally>, val seconds: Int, val missing: Int, val ready: Boolean, val note: String, val marketClosed: Boolean = false)

/**
 * The desk of the 30-second signals: keeps the last seconds, issues ONE signal at the close of every 1-minute candle and settles it when its
 * 30 seconds are over. It never sends an order and never changes the rule: the rule comes from [stats]. Not thread-safe: one caller thread.
 */
class BinaryDesk(val stats: BinPairStats?, var delaySec: Int = BinaryStats.delaySec, /** A currency pair: no signal while the currency market is closed. */ val fxHours: Boolean = false) {
    private val secs = java.util.TreeMap<Long, Sec>()
    private val records = ArrayDeque<BinRecord>()
    private var lastMinute = 0L; private var signal: BinarySignal? = null; private var price = Double.NaN
    /** A new signal was issued by the last [tick] (the caller alerts once and clears it). */
    var fresh: BinarySignal? = null
    /** A record settled by the last [tick]. */
    var settled: BinRecord? = null

    fun onSecond(s: Sec) { if (s.c > 0) { secs[s.t] = s; price = secs.lastEntry().value.c; while (secs.size > KEEP) secs.pollFirstEntry() } }
    fun onPrice(p: Double) { if (p > 0) price = p }
    /** Price at the end of the second that closes at [t] (the last known one before it when that second had no trade and is recent enough). */
    private fun priceAt(t: Long): Double { val e = secs.floorEntry(t - 1000) ?: return Double.NaN; return if (t - 1000 - e.key <= 5_000) e.value.c else Double.NaN }
    private fun have(t: Long) = secs.isNotEmpty() && secs.lastKey() + 1000 >= t

    /** [now] = the exchange's time. Issues the signal of the minute that just closed (once), settles what expired. */
    fun tick(now: Long): BinaryView {
        fresh = null; settled = null; val minute = now / 60_000 * 60_000
        // the last second of the minute arrives a moment after the boundary: wait for it, but never more than GRACE_MS
        val closed = fxHours && !BinaryEngine.fxOpen(now)
        if (closed) { lastMinute = minute; signal = null }
        else if (minute > lastMinute && stats != null && (have(minute) || now - minute >= GRACE_MS)) {
            if (lastMinute == 0L && now - minute > LATE_MS) lastMinute = minute // started in the middle of a minute: the first signal is the next close
            else { lastMinute = minute; val s = BinaryEngine.signal(secs.values.toList(), minute, stats); signal = s; fresh = s
                if (s.dir != 0) { records.addLast(BinRecord(minute, s.dir, s.cell, s.price, delaySec)); while (records.size > MAX_RECORDS) records.removeFirst() } }
        }
        for (r in records) {
            if (r.outcome == null && have(r.expiryAt)) { r.entry = priceAt(r.entryAt); r.exit = priceAt(r.expiryAt); r.outcome = BinaryEngine.outcome(r.dir, r.entry, r.exit); settled = r }
            else if (r.outcome == null && now - r.expiryAt > 20_000) { r.outcome = BinOutcome.UNKNOWN; settled = r }
            if (r.userAt != 0L && r.userOutcome == null) { val x = r.userAt + BinaryEngine.EXPIRY_SEC * 1000L
                if (have(x)) { r.userExit = priceAt(x); r.userOutcome = BinaryEngine.outcome(r.dir, r.userEntry, r.userExit) } else if (now - x > 20_000) r.userOutcome = BinOutcome.UNKNOWN }
        }
        return view(now)
    }
    /** The user says they entered the current signal now: the result is then also counted from this instant. False when there is nothing to enter. */
    fun userEntered(now: Long): Boolean { val r = records.lastOrNull() ?: return false; if (r.userAt != 0L || now - r.time > 25_000 || price.isNaN()) return false; r.userAt = now; r.userEntry = price; return true }

    private fun tally(rs: List<BinRecord>, user: Boolean): BinTally { var w = 0; var l = 0; var t = 0
        for (r in rs) when (if (user) r.userOutcome else r.outcome) { BinOutcome.WIN -> w++; BinOutcome.LOSS -> l++; BinOutcome.TIE -> t++; else -> {} }; return BinTally(w, l, t) }
    fun view(now: Long): BinaryView { val list = records.toList(); val first = now - (BinaryEngine.NEED + 1) * 1000L; val got = secs.tailMap(first, true).size
        val active = list.lastOrNull()?.takeIf { it.outcome == null && now < it.expiryAt + 2_000 }
        return BinaryView(now, price, signal, active, now / 60_000 * 60_000 + 60_000, list.asReversed(), tally(list, false), tally(list.filter { it.userAt != 0L }, true), (0 until 6).map { c -> tally(list.filter { it.cell == c }, false) },
            secs.size, (BinaryEngine.NEED + 1 - got).coerceAtLeast(0), stats != null && got >= BinaryEngine.NEED + 1 - BinaryEngine.MAX_MISSING, if (stats == null) "este ativo não foi medido pelo laboratório: sem regra, sem sinal" else "", fxHours && !BinaryEngine.fxOpen(now)) }

    /** One line per record; the seconds are not saved (the feed refills them). */
    fun save(): String = records.joinToString("\n") { r -> listOf(r.time, r.dir, r.cell, r.price, r.delaySec, r.entry, r.exit, r.outcome?.name ?: "", r.userAt, r.userEntry, r.userExit, r.userOutcome?.name ?: "").joinToString(";") }
    fun restore(s: String) { records.clear()
        for (l in s.lineSequence()) { val p = l.split(';'); if (p.size < 12) continue
            runCatching { val r = BinRecord(p[0].toLong(), p[1].toInt(), p[2].toInt(), p[3].toDouble(), p[4].toInt()); r.entry = p[5].toDouble(); r.exit = p[6].toDouble(); r.outcome = p[7].takeIf { it.isNotEmpty() }?.let { BinOutcome.valueOf(it) } ?: BinOutcome.UNKNOWN
                r.userAt = p[8].toLong(); r.userEntry = p[9].toDouble(); r.userExit = p[10].toDouble(); r.userOutcome = p[11].takeIf { it.isNotEmpty() }?.let { BinOutcome.valueOf(it) } ?: (if (r.userAt != 0L) BinOutcome.UNKNOWN else null); records.addLast(r) } }
        lastMinute = 0L }
    fun clearHistory() { records.clear() }
    companion object { const val KEEP = 900; const val MAX_RECORDS = 2000; const val GRACE_MS = 1500L; const val LATE_MS = 5_000L }
}
