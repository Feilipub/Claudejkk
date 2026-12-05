package btc.engine

/**
 * What `Backtest supreme` decided and measured for the SUPREME 3.0 layer. This file is the DEFAULT written by hand before the
 * lab ran: nothing measured, Exit Master only advises. The lab replaces it.
 */
object SupremeStats {
    const val generated = false
    /** Exit Master may close the followed operation (profit protection). True only if the selection period showed it does not worsen the result. */
    const val exitMaster = false
    const val period = ""
    /** One line per finding of the lab, for the Performance Lab panel. */
    val summary: List<String> = emptyList()
    /** "PROFILE" -> [ops, per day, net per op, standard error, hit, profit factor, max drawdown] on the test period, version 2 (before) and 3 (SUPREME). */
    val before: Map<String, DoubleArray> = emptyMap()
    val after: Map<String, DoubleArray> = emptyMap()
    /** "KIND/CLASS" -> [cases, mean move in ATR after 5 candles, share in favour, net per unit after cost as a standalone entry] on the test period. */
    val setups: Map<String, DoubleArray> = emptyMap()
    /** Verdict in words: did the update improve the measured result or only change what is shown. */
    const val verdict = "não medido"
}
