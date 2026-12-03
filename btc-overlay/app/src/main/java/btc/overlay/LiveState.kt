package btc.overlay

import btc.engine.ConnStatus
import btc.engine.Output
import btc.engine.SourceStatus

/** Latest engine output, shared in-process between the overlay service and the detail screen. */
object LiveState {
    @Volatile var out: Output? = null
    @Volatile var conn: ConnStatus? = null
    @Volatile var sources: SourceStatus? = null
    @Volatile var stale: Boolean = true
    /** Wall-clock time of the last computation (0 = the panel is not running). */
    @Volatile var updatedAt: Long = 0
    fun clear() { out = null; conn = null; sources = null; stale = true; updatedAt = 0 }
}
