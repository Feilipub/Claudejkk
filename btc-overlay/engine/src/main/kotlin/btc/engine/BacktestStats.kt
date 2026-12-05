package btc.engine

/** Out-of-sample accuracy of each specialist in the council backtest (BTCUSDT, 2026-07..12, call scored 5 candles later). Generated from docs/council-backtest-report.md. */
object BacktestStats {
    /** agent id -> (directional calls, gross hit rate, hit rate after the US$ 6.40 cost). Absent = never had data in the backtest. */
    val test: Map<Int, Triple<Int, Double, Double>> = mapOf(
        1 to Triple(140048, 0.475, 0.416),
        2 to Triple(125043, 0.488, 0.430),
        3 to Triple(152806, 0.490, 0.431),
        4 to Triple(99989, 0.505, 0.452),
        5 to Triple(95401, 0.490, 0.431),
        6 to Triple(13067, 0.518, 0.465),
        7 to Triple(79646, 0.480, 0.424),
        8 to Triple(71135, 0.469, 0.418),
        9 to Triple(62196, 0.476, 0.409),
        11 to Triple(83891, 0.535, 0.475),
    )
}
