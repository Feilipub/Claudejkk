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
class RoomsLive(val view: RoomsView?, val op: RoomOp?, val last: RoomAlert?, val team: btc.engine.TeamView? = null, val score: String = "", /** The last FECHE, kept apart so an entry in the same update does not hide it. */ val closed: RoomAlert? = null, /** The indicators' reading of the open operation (calculated exit). */ val exit: btc.engine.RoomExitView? = null)

/**
 * Super Salas of one symbol (BTCUSDT only; other instruments have no history and get none). Built whole by the analysis thread and never
 * changed after it is published. The texts of [view] (each pair's review, the evidence and the objections of a room) are computed on first
 * use and are NOT thread-safe: only the main thread may ask for them. [memory] and [audit] keep being written by the analysis thread; a
 * screen may read single counters from them, never iterate or write.
 */
class SuperLive(val view: btc.engine.SuperView, /** Wall-clock time of this publication. */ val at: Long, /** Duration of the last full evaluation on this device, in microseconds. */ val evalMicros: Long,
                /** The feed was late when this was published: [view] is the last reading, not the market now. */ val stale: Boolean,
                val findings: List<btc.engine.AuditFinding>, /** Closed candles the audit holds from this session (at most its window). */ val readings: Int,
                val memory: btc.engine.TraderMemory, val audit: btc.engine.SuperAudit, /** The rooms' alerts are being fed with the weighted consensus (opt-in). */ val alerts: Boolean)

/**
 * Trader minds of one symbol: the 150 traders as small state machines (thesis, conviction, trigger, invalidation, pause), with the ten
 * analytical machines they consult ([machines]: measuring instruments on the same candles, not artificial intelligence). INFORMATION ONLY:
 * nothing of it feeds an alert while [alerts] is false, and this version has no path that would. Built whole by the analysis thread and never
 * changed after it is published; [view] is a snapshot whose texts are built on demand from its own numbers, so any thread may read it.
 */
class MindsLive(val view: btc.engine.MindsView, /** Wall-clock time of this publication. */ val at: Long,
                /** The data was late when this was published: [view] is the last reading, not the market now. */ val stale: Boolean,
                /** Measured on real history for this instrument (BTCUSDT); false = a neutral model with nothing calibrated (XAUUSD was not measured). */ val measured: Boolean,
                /** The lab's switch, [btc.engine.MindStats.mindsDriveAlerts], as generated. */ val alerts: Boolean = btc.engine.MindStats.mindsDriveAlerts) {
    /** True = the reading of a closed candle (committed); false = a tentative reading of the forming candle, which the lab did not measure. */
    val closed get() = view.closed
    /** The ten analytical machines read on the same candle as [view]. For an instrument that is not [measured], Relógio and Memória de contexto carry no measured table and say so. */
    val machines: btc.engine.MachinesView get() = view.machines
}

/**
 * Trader Tony on the asset he is operating. Built whole by the analysis thread; [talk] is a copy, newest last. Everything he shows is a
 * recommendation about prices and a position SIMULATED from reference prices, unless the user informed a real one; he never sends an order.
 */
class TonyLive(val symbol: String, val view: btc.engine.TonyView?, /** Wall-clock time of this publication. */ val at: Long, val price: Double, val talk: List<btc.engine.TonyMessage>,
               /** This session's journal figures for the asset, at the user's cost for BTCUSDT. */ val stats: btc.engine.TonyStatsLive?,
               /** Speed and acceleration of the last three candles in ATR per candle, on the side of the operation (or of the move when there is none); NaN = no reading. */ val speed: Double, val accel: Double,
               /** Why Tony is not reading the market (data late, collecting candles, error); empty = reading. */ val blocked: String)

/** Latest engine output, shared in-process between the overlay service and the screens. */
object LiveState {
    /** true while the service runs in Trader Tony mode: the screens of the normal mode say so. */
    @Volatile var tonyMode = false
    @Volatile var tony: TonyLive? = null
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
    /** Super Salas per symbol; absent when the feature is off, not measured for the instrument, or there is no reading yet. */
    val superRooms = java.util.concurrent.ConcurrentHashMap<String, SuperLive>()
    /** Trader minds per symbol (information only); absent until there are enough candles, or after repeated errors in this session. */
    val minds = java.util.concurrent.ConcurrentHashMap<String, MindsLive>()
    @Volatile var running = false
    /** The Super Salas switched themselves off after repeated errors in this session (reset when the engines are rebuilt). */
    @Volatile var superOff = false
    /** Broker price minus Binance price for BTC (US$), from MetaTrader's screen reading; NaN while it is not being read. Levels are computed on Binance and the broker can be far from it. */
    @Volatile var brokerOffset = Double.NaN; @Volatile var brokerOffsetAt = 0L
    /** [brokerOffset] while it is fresh (30 s), else NaN. */
    fun offset(now: Long) = if (now - brokerOffsetAt < 30_000) brokerOffset else Double.NaN
    fun clear() { out = null; conn = null; sources = null; stale = true; updatedAt = 0; signals.clear(); panels.clear(); rooms.clear(); superRooms.clear(); minds.clear(); tony = null; tonyMode = false; running = false }
}
