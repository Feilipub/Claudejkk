package btc.engine

import kotlin.math.max

/** What the binary-options desk shows for one asset at one instant. [block] non-null = no recommendation, and why. */
class BoardView(val symbol: String, val source: String, val now: Long, val price: Double, val data: DataReport, val candles: List<Candle>, val forecasts: List<BoardForecast?>, val block: String?,
                 val secondsLeft: Int, val payout: Double, val need: Double, val lastSettled: List<BoardSettled?>, val record: List<IntArray>, val memory: Array<SpecMemory>, val neutralBody: Double, val forming: Boolean, val latencyMs: Long) {
    /** The forecast of expiry slot [h] with the recommendation removed when the data is not trustworthy. */
    fun call(h: Int) = if (block != null) 0 else forecasts.getOrNull(h)?.call ?: 0
}

/**
 * The binary desk of one asset: checks the data, runs the board of 100 specialists for every expiry and keeps the record of what
 * it said. It recommends nothing while the data is late, broken or short; it never sends an order.
 */
class BoardStation(val symbol: String, val source: String, lab: BoardLabStats, neutral: NcLogit?) {
    val engine = BoardEngine(symbol, lab.packs, neutral)
    /** Per expiry on this device: [recommendations settled, won, tied, all forecasts settled, side right]. */
    val record = List(lab.packs.size) { IntArray(5) }
    private val seen = IntArray(lab.packs.size); private val fresh = ArrayList<BoardSettled>()
    private var forecasts: List<BoardForecast?> = List(lab.packs.size) { null }

    fun update(c: List<Candle>, closed: Boolean, now: Long, connected: Boolean, stale: Boolean, latencyMs: Long, payout: Double): BoardView {
        val base = DataQuality.check(c, closed, now, connected, stale, latencyMs, Cx.L + 3); val p = ArrayList(base.problems); var g = base.grade
        var gaps = 0; for (i in max(1, c.size - Cx.L - 2) until c.size) if (c[i].openTime - c[i - 1].openTime != 60_000L) gaps++
        if (gaps > 0 && p.none { "lacuna" in it }) { p += "$gaps lacuna(s) nas velas que os especialistas leem"; g = 0 }
        if (latencyMs > 5_000) { p += "latência da fonte acima de 5 s ($latencyMs ms)"; g = 0 }
        val data = DataReport(g, p); val block = if (g == 0) p.joinToString(" · ") else null
        if (block == null) { forecasts = engine.update(c, closed, now, payout)
            for (h in record.indices) while (seen[h] < engine.settled[h]) { val s = engine.history[h].elementAtOrNull(engine.settled[h] - seen[h] - 1); seen[h]++; if (s == null) continue; fresh += s; val r = record[h]
                if (s.outcome != 0) { r[3]++; if ((s.f.up >= 0.5) == (s.outcome > 0)) r[4]++ }
                if (s.f.call != 0) { r[0]++; if (s.outcome == 0) r[2]++ else if (s.f.call == s.outcome) r[1]++ } } }
        else forecasts = List(record.size) { null }
        val last = c.lastOrNull(); val left = if (last == null) 0 else (60 - (now - last.openTime) / 1000).toInt().coerceIn(0, 60)
        val atr = if (c.size > 20) NcFeatures.atr(c, c.size - 1) else Double.NaN
        return BoardView(symbol, source, now, last?.close ?: Double.NaN, data, c, forecasts, block, left, payout, 1 / (1 + payout) + BoardEngine.MARGIN, record.indices.map { engine.history[it].firstOrNull() }, record.map { it.copyOf() }, engine.memory, NcFeatures.NEUTRAL * atr, !closed, latencyMs)
    }
    /** Forecasts settled since the last call, oldest first; the app stores them. */
    fun drain(): List<BoardSettled> { val l = fresh.toList(); fresh.clear(); return l }
}
