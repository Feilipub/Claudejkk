package btc.overlay

import btc.engine.ConnStatus
import btc.engine.Output
import btc.engine.RoomAlert
import btc.engine.RoomOp
import btc.engine.RoomsView
import btc.engine.ScalpSignal
import btc.engine.SourceStatus
import btc.engine.SpecialistPanel

/** Operation rooms of one symbol: the reading, the instruction being followed and the last alert. */
class RoomsLive(val view: RoomsView?, val op: RoomOp?, val last: RoomAlert?, val team: btc.engine.TeamView? = null, val score: String = "", /** The last FECHE, kept apart so an entry in the same update does not hide it. */ val closed: RoomAlert? = null)

/** Latest engine output, shared in-process between the overlay service and the screens. */
object LiveState {
    @Volatile var out: Output? = null
    @Volatile var conn: ConnStatus? = null
    @Volatile var sources: SourceStatus? = null
    @Volatile var stale: Boolean = true
    /** Wall-clock time of the last computation (0 = the panel is not running). */
    @Volatile var updatedAt: Long = 0
    /** 5.0: scalping signal and specialists panel per instrument symbol. */
    val signals = java.util.concurrent.ConcurrentHashMap<String, ScalpSignal>()
    val panels = java.util.concurrent.ConcurrentHashMap<String, SpecialistPanel>()
    val rooms = java.util.concurrent.ConcurrentHashMap<String, RoomsLive>()
    @Volatile var running = false
    /** Broker price minus Binance price for BTC (US$), from MetaTrader's screen reading; NaN while it is not being read. Levels are computed on Binance and the broker can be far from it. */
    @Volatile var brokerOffset = Double.NaN; @Volatile var brokerOffsetAt = 0L
    /** [brokerOffset] while it is fresh (30 s), else NaN. */
    fun offset(now: Long) = if (now - brokerOffsetAt < 30_000) brokerOffset else Double.NaN
    fun clear() { out = null; conn = null; sources = null; stale = true; updatedAt = 0; signals.clear(); panels.clear(); rooms.clear(); running = false }
}
