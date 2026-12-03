package btc.overlay

import btc.engine.Box
import btc.engine.ExecOutcome
import btc.engine.PerformanceBook
import btc.engine.RobotOutput
import btc.engine.ScreenState
import btc.engine.ScreenText

/** Commands the screens send to the running robot (executed on the robot's own thread). */
interface RobotController {
    fun start(); fun pause()
    /** Returns null when automatic execution was switched on, otherwise why it was refused. */
    fun setAuto(on: Boolean, done: (String?) -> Unit)
    fun approve(done: (ExecOutcome) -> Unit); fun reject()
    fun closePosition(done: (String) -> Unit)
    fun emergency(done: (List<String>) -> Unit); fun clearEmergency()
    fun reconcile(); fun reload()
}

/** In-process meeting point of the overlay service, the capture service, the accessibility service and the screens. */
object RobotHub {
    @Volatile var output: RobotOutput? = null
    @Volatile var controller: RobotController? = null
    @Volatile var perf: PerformanceBook = PerformanceBook()
    /** Last reading of the trading platform's screen and when it was taken. */
    @Volatile var screen: ScreenState? = null
    @Volatile var screenAt: Long = 0
    @Volatile var accessibility: RobotAccessibilityService? = null
    @Volatile var captureActive = false
    /** Text recognised in the last captured frame (never the image itself). */
    @Volatile var ocr: List<ScreenText> = emptyList()
    @Volatile var ocrAt: Long = 0
    /** Where our own floating panel is, so it is blacked out before OCR and never read as part of the platform. */
    @Volatile var panelBox: Box? = null
    @Volatile var lastMessage: String = ""
    fun clear() { output = null; controller = null; screen = null; screenAt = 0; panelBox = null }
}
