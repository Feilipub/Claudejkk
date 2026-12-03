package btc.engine

import kotlin.math.sin

/** Deterministic synthetic candle factories (no randomness). */
object Fixtures {
    const val T0 = 1_780_000_000_000L - (1_780_000_000_000L % 60_000)
    const val BASE = 60_000.0

    fun fromCloses(closes: List<Double>, vol: (Int) -> Double = { 10.0 }) = closes.mapIndexed { i, c ->
        val o = if (i == 0) c else closes[i - 1]
        Candle(T0 + i * 60_000L, o, maxOf(o, c) + 2, minOf(o, c) - 2, c, vol(i))
    }

    fun trend(n: Int, step: Double, start: Double = BASE) = fromCloses(List(n) { start + it * step })

    /** Uptrend then a sharp, persistent drop: exercises exits and flips. */
    fun upThenCrash(up: Int = 250, down: Int = 80) =
        fromCloses(List(up) { BASE + it * 6.0 } + List(down) { BASE + up * 6.0 - (it + 1) * 25.0 })

    /** Uptrend that fades in a choppy decline: deterioration before any opposite consensus. */
    fun upThenChoppyFade(up: Int = 250, down: Int = 90) =
        fromCloses(List(up) { BASE + it * 6.0 } + List(down) { BASE + up * 6.0 - it * 4.0 + (if (it % 2 == 0) 9.0 else -9.0) })

    /** Strong trend followed by a tight range: compression + whipsaws + weak ADX. */
    fun trendThenRange() = fromCloses(List(300) { BASE + it * 15.0 } + List(150) { BASE + 4500 + (it % 6 - 3) * 2.0 })

    /** Wavy market used for no-look-ahead checks. */
    fun wave(n: Int) = fromCloses(List(n) { BASE + 300 * sin(it / 17.0) + 120 * sin(it / 5.0) + it * 0.5 }) { 5.0 + (it % 13) }
}
