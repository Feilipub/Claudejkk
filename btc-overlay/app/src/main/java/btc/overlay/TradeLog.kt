package btc.overlay

import android.content.Context
import btc.engine.Trade
import java.io.File

/**
 * Append-only log of simulated trades and alerts (CSV in app storage). Everything here is a
 * simulation from prices; nothing is a realised result.
 */
class TradeLog(ctx: Context) {
    private val file = File(ctx.filesDir, "signals.csv")

    data class Event(val type: String, val time: Long, val a: String = "")
    data class Row(val trade: Trade?, val event: Event?)

    @Synchronized fun trade(t: Trade) = append(
        "T,${t.entryTime},${t.exitTime},${t.dir},${t.entryPrice},${t.exitPrice},${t.pnlNet},${t.bars},${t.grade.name},${t.regime.name},${t.reason},${t.mfe},${t.mae}")

    /** type: ENTRY, EXIT_ALERT, REVERSAL */
    @Synchronized fun event(type: String, time: Long, info: String = "") = append("E,$type,$time,${info.replace(',', ' ')}")

    private fun append(line: String) {
        file.appendText(line + "\n")
        if (file.length() > 2_000_000) {                     // keep the most recent ~30 days of lines
            val keep = file.readLines().takeLast(20_000); file.writeText(keep.joinToString("\n", postfix = "\n"))
        }
    }

    @Synchronized fun read(since: Long): Pair<List<Trade>, List<Event>> {
        if (!file.exists()) return emptyList<Trade>() to emptyList()
        val trades = ArrayList<Trade>(); val events = ArrayList<Event>()
        for (l in file.readLines()) {
            val f = l.split(',')
            try {
                if (f[0] == "T" && f[2].toLong() >= since) trades += Trade(f[3].toInt(), f[1].toLong(), f[2].toLong(), f[4].toDouble(), f[5].toDouble(),
                    f[6].toDouble(), f[7].toInt(), btc.engine.Grade.valueOf(f[8]), btc.engine.Regime.valueOf(f[9]), f[10], f[11].toDouble(), f[12].toDouble())
                if (f[0] == "E" && f[2].toLong() >= since) events += Event(f[1], f[2].toLong(), f.getOrElse(3) { "" })
            } catch (_: Exception) { }
        }
        return trades to events
    }

    fun clear() { file.delete() }
}
