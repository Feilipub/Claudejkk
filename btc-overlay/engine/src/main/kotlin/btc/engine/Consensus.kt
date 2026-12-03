package btc.engine

enum class Signal { NEUTRO, COMPRA, VENDA }

/** Vote tally for one bar. */
data class Tally(val buy: Int, val sell: Int, val total: Int) {
    val buyPct get() = if (total == 0) 0.0 else buy.toDouble() / total
    val sellPct get() = if (total == 0) 0.0 else sell.toDouble() / total
}

/**
 * Consensus state machine. The signal only changes when at least [threshold] of all
 * indicators vote for the opposite side; otherwise the current position is held.
 * Before the first consensus the state is [Signal.NEUTRO].
 */
class Consensus(
    val threshold: Double = 0.80,
    val indicators: List<Indicator> = Indicators.original(),
) {
    @Volatile var signal: Signal = Signal.NEUTRO
        private set

    /** Votes of every indicator at the last bar of [candles], in [indicators] order. */
    fun lastVotes(candles: List<Candle>): IntArray {
        val s = Series(candles)
        return IntArray(indicators.size) { indicators[it].votes(s).last() }
    }

    fun tally(votes: IntArray) = Tally(votes.count { it > 0 }, votes.count { it < 0 }, votes.size)

    /** Applies one bar's tally and returns the (possibly unchanged) signal. */
    fun update(t: Tally): Signal {
        signal = next(signal, t, threshold)
        return signal
    }

    /** Evaluates what the signal would be for [t] without changing state (for live, un-closed bars). */
    fun peek(t: Tally): Signal = next(signal, t, threshold)

    companion object {
        fun next(current: Signal, t: Tally, threshold: Double): Signal = when {
            t.buyPct >= threshold && current != Signal.COMPRA -> Signal.COMPRA
            t.sellPct >= threshold && current != Signal.VENDA -> Signal.VENDA
            else -> current
        }

        /** Votes matrix [indicator][bar] for a whole history, used by the backtest. */
        fun voteMatrix(candles: List<Candle>, indicators: List<Indicator>): Array<IntArray> {
            val s = Series(candles); return Array(indicators.size) { indicators[it].votes(s) }
        }
    }
}
