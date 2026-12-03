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
    fun outlook(v: RoomsView, team: TeamView, plan: SwingPlan?, candleLabel: String, left: Int = MAX_HOLD): List<String> {
        val out = ArrayList<String>(); val br = java.util.Locale("pt", "BR"); val eff = v.efficiency
        out += "Direção: ${team.label} · vantagem de ${Math.abs(team.buy - team.sell)} votos em 150 (${team.buy}×${team.sell})"
        if (!eff.isNaN()) out += "Movimento dos últimos 20 candles: ${String.format(br, "%+.2f", v.changePct)}% · " + (if (eff >= 0.45) "direto (tendência limpa)" else if (eff >= 0.25) "com idas e vindas" else "lateral, sem direção clara")
        if (plan != null && v.atr > 0) { val dist = (plan.target - v.price) * plan.dir; val riskNow = (v.price - plan.stop) * plan.dir          // measured from the last close, not from the old entry
            if (dist > 0 && riskNow > 0) {
                val pace = Math.abs(v.changePct) / 100 * v.price / 20          // net progress per candle over the last 20
                out += "Do último fechamento até o alvo: ${String.format(br, "%.2f", dist / v.price * 100)}% (${String.format(br, "%.1f", dist / v.atr)} ATR) · até o stop: ${String.format(br, "%.2f", riskNow / v.price * 100)}% · ganho/risco agora ${String.format(br, "%.1f", dist / riskNow)}"
                if (v.changePct * plan.dir <= 0) out += "Os últimos 20 candles andaram contra o lado da equipe."
                else if (pace > 0) { val n = Math.ceil(dist / pace).toInt(); out += "No ritmo dos últimos 20 candles: cerca de $n candles de $candleLabel (conta aritmética, não é previsão)" + (if (n > left) ", além dos ${left.coerceAtLeast(0)} candles que restam do plano medido" else "") } } }
        out += "1 ATR para cada lado: ${fmt(v.price - v.atr)} a ${fmt(v.price + v.atr)} (tamanho médio de um candle, não é probabilidade)"
        return out
    }
    fun fmt(x: Double) = if (x.isNaN()) "–" else String.format(java.util.Locale("pt", "BR"), if (x >= 1000) "%,.1f" else if (x >= 1) "%,.3f" else "%,.5f", x)

    /** The lab leaves a swing after this many candles. */
    const val MAX_HOLD = 60

    /**
     * The swing as the lab trades it: the plan is fixed on the candle where the team's side turned and is then followed
     * candle by candle (stop first, target, [MAX_HOLD] candles). [status]: ABERTA, STOP, ALVO, TEMPO (that plan is over),
     * FORA (the turn is older than the candles at hand: no plan) or SEM_LADO.
     */
    data class SwingState(val view: RoomsView, val team: TeamView, val plan: SwingPlan?, val age: Int, val anchorTime: Long, val status: String)

    /** [closed] = closed candles only, oldest first. null = not enough candles. */
    fun swingState(closed: List<Candle>): SwingState? {
        val n = closed.size; val w = RoomCtx.WINDOW; if (n < w) return null
        fun at(end: Int) = Rooms.evaluate(closed.subList(end - w, end), closed[end - 1].openTime, emptyMap())
        val v = at(n) ?: return null; val team = v.team(); val side = team.dir
        if (side == 0) return SwingState(v, team, null, 0, 0, "SEM_LADO")
        var first = n; var firstView = v; var found = false; var end = n - 1
        while (end >= w) { val pv = at(end) ?: break; val d = pv.team().dir
            if (d == -side) { found = true; break }
            if (d == side) { first = end; firstView = pv }
            end-- }
        if (!found) return SwingState(v, team, null, n - first, closed[first - 1].openTime, "FORA")
        val plan = swing(firstView, firstView.team()) ?: return SwingState(v, team, null, n - first, closed[first - 1].openTime, "FORA")
        var status = "ABERTA"
        for (j in first until n) { val c = closed[j]
            if (if (side > 0) c.low <= plan.stop else c.high >= plan.stop) { status = "STOP"; break }
            if (if (side > 0) c.high >= plan.target else c.low <= plan.target) { status = "ALVO"; break }
            if (j - (first - 1) >= MAX_HOLD) { status = "TEMPO"; break } }
        return SwingState(v, team, plan, n - first, closed[first - 1].openTime, status)
    }

    /** Stop two ATR away; target at the nearest real level beyond two ATR, or three ATR when there is none. null = team without a side. */
    fun swing(v: RoomsView, team: TeamView = v.team()): SwingPlan? {
        if (team.dir == 0 || v.atr.isNaN() || v.price.isNaN()) return null
        val d = team.dir
        val target = (if (d > 0) v.levelsUp else v.levelsDown).firstOrNull { (it - v.price) * d >= 2 * v.atr } ?: (v.price + d * 3 * v.atr)
        return SwingPlan(d, v.price, v.price - d * 2 * v.atr, target, 2 * v.atr, (target - v.price) * d)
    }
}
