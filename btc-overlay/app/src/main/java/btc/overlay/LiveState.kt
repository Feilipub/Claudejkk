package btc.overlay

import btc.engine.ConnStatus
import btc.engine.Output
import btc.engine.ScalpSignal
import btc.engine.SourceStatus
import btc.engine.SpecialistPanel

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
    @Volatile var running = false
    fun clear() { out = null; conn = null; sources = null; stale = true; updatedAt = 0; signals.clear(); panels.clear(); running = false }
}
