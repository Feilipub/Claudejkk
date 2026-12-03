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

    /**
     * Where the price is heading on one timeframe, in plain lines built only from the reading: side and size of the vote,
     * how straight the last 20 candles were, distance to the target in percent and in ATR, and a pace estimate
     * (distance divided by the net progress per candle of the last 20). The pace is arithmetic, not a forecast.
     */
    fun outlook(v: RoomsView, team: TeamView, plan: SwingPlan?, candleLabel: String): List<String> {
        val out = ArrayList<String>(); val tot = (team.buy + team.sell).coerceAtLeast(1); val lead = Math.abs(team.buy - team.sell) * 100 / tot
        val eff = v.efficiency
        out += "Direção: ${team.label} · vantagem de $lead% dos votos (${team.buy}×${team.sell})"
        if (!eff.isNaN()) out += "Movimento dos últimos 20 candles: ${String.format(java.util.Locale.US, "%+.2f", v.changePct)}% · " + (if (eff >= 0.45) "direto (tendência limpa)" else if (eff >= 0.25) "com idas e vindas" else "lateral, sem direção clara")
        if (plan != null && v.atr > 0) { val dist = plan.reward; val pct = dist / v.price * 100; val pace = eff * v.atr
            out += "Até o alvo: ${String.format(java.util.Locale.US, "%.2f", pct)}% (${String.format(java.util.Locale.US, "%.1f", dist / v.atr)} ATR) · relação ganho/risco ${String.format(java.util.Locale.US, "%.1f", plan.reward / plan.risk)}"
            if (pace > 0) out += "No ritmo dos últimos 20 candles: cerca de ${Math.ceil(dist / pace).toInt()} candles de $candleLabel (estimativa aritmética)" }
        out += "1 ATR para cada lado: ${fmt(v.price - v.atr)} a ${fmt(v.price + v.atr)} (tamanho médio de um candle, não é probabilidade)"
        return out
    }
    fun fmt(x: Double) = if (x.isNaN()) "–" else String.format(java.util.Locale("pt", "BR"), if (x >= 1000) "%,.1f" else if (x >= 1) "%,.3f" else "%,.5f", x)

    /** Stop two ATR away; target at the nearest real level beyond two ATR, or three ATR when there is none. null = team without a side. */
    fun swing(v: RoomsView, team: TeamView = v.team()): SwingPlan? {
        if (team.dir == 0 || v.atr.isNaN() || v.price.isNaN()) return null
        val d = team.dir
        val target = (if (d > 0) v.levelsUp else v.levelsDown).firstOrNull { (it - v.price) * d >= 2 * v.atr } ?: (v.price + d * 3 * v.atr)
        return SwingPlan(d, v.price, v.price - d * 2 * v.atr, target, 2 * v.atr, (target - v.price) * d)
    }
}
