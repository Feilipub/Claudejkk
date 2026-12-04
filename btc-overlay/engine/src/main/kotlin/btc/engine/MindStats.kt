package btc.engine

/** Placeholder until `Backtest minds` generates the real tables: no measurement, minds are information only. */
object MindStats {
    const val mindsDriveAlerts = false
    const val cost = 6.40
    val volCuts = doubleArrayOf(0.03357, 0.06444); const val trendEr = 0.1608
    val horizon = intArrayOf(3, 3, 3)
    val weights = DoubleArray(18) { 0.05 }
    val thetaOffset = DoubleArray(30)
    const val lead = 3
    val plans: Map<Int, RoomPlan> = emptyMap()
    const val prior = ""
    const val pattern = ""
}
