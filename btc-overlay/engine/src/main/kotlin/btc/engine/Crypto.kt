package btc.engine

/** Other cryptocurrencies read straight from Binance's public candles, and the swing-trade plan of the team. */
object Crypto {
    val coins = listOf("BTCUSDT" to "Bitcoin", "ETHUSDT" to "Ethereum", "SOLUSDT" to "Solana", "BNBUSDT" to "BNB", "XRPUSDT" to "XRP", "BCHUSDT" to "Bitcoin Cash", "LTCUSDT" to "Litecoin", "DOGEUSDT" to "Dogecoin")

    /** Parses the body of Binance's `/api/v3/klines`. Rows that do not parse are dropped; an error body gives an empty list. */
    fun parseKlines(json: String): List<Candle> = json.trim().removePrefix("[[").removeSuffix("]]").split("],[").mapNotNull { row ->
        val p = row.split(',').map { it.trim().trim('"') }
        runCatching { Candle(p[0].toLong(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[8].toDouble(), p[9].toDouble()) }.getOrNull()
    }

    /** Where the team would enter, where it is wrong and where it would leave. Levels come from the candles; nothing here is a forecast. */
    data class SwingPlan(val dir: Int, val entry: Double, val stop: Double, val target: Double, val risk: Double, val reward: Double)

    /** Stop two ATR away; target at the nearest real level beyond two ATR, or three ATR when there is none. null = team without a side. */
    fun swing(v: RoomsView, team: TeamView = v.team()): SwingPlan? {
        if (team.dir == 0 || v.atr.isNaN() || v.price.isNaN()) return null
        val d = team.dir; val level = if (d > 0) v.up else v.down
        val target = if (!level.isNaN() && (level - v.price) * d >= 2 * v.atr) level else v.price + d * 3 * v.atr
        return SwingPlan(d, v.price, v.price - d * 2 * v.atr, target, 2 * v.atr, (target - v.price) * d)
    }
}
