package btc.engine

/** Shared helpers for the 4.0 tests. */
object RF {
    val limits = RiskLimits(maxRiskPerTrade = 50.0, maxDailyLoss = 150.0, maxTradesPerDay = 10, maxConsecutiveLosses = 3, maxExposureLots = 1.0,
        maxSpread = 10.0, maxSlippage = 20.0, minSecondsBetweenTrades = 60, allowedHoursUtc = (0..23).toSet(), staleMs = 5_000)
    /** A time at 12:00 UTC so that hour filters are deterministic. */
    const val NOON = 1_780_012_800_000L - (1_780_012_800_000L % 86_400_000) + 12 * 3_600_000L

    fun ctx(cs: List<Candle>, inst: Instrument = Instrument.BTCUSDT, position: PositionInfo? = null, spread: Double = 2.0,
            blocks: List<String> = emptyList(), stale: Boolean = false, at: Int = cs.size - 1): AgentContext {
        val c = EngineConfig(); val ind = Indicators.all()
        val f = Features(Series(cs), ind, excluded = ind.filter { it.source !in inst.sources }.map { it.name }.toSet())
        val sw = SidewaysDetector.score(f, at, c); val rg = RegimeEngine.classify(f, at, c, sw)
        return AgentContext(f, at, cs[at].openTime, ConsensusEngine.view(f, at, c, rg), rg, sw, inst, c, position, cs[at].openTime / 60_000, spread, stale, blocks)
    }
    fun report(agent: Int, stance: Stance, strength: Double = 1.0, veto: Boolean = false, attention: Boolean = false) =
        Report(agent, stance, strength, listOf("teste"), listOf("teste"), 0, 0, veto, attention)

    /** Broker double whose screen can be scripted. */
    class FakeBroker(override val venue: Venue = Venue.DEMO) : Broker {
        var snap: BrokerSnapshot? = null; var opens = 0; var closes = 0; var result = OrderResult(OrderState.EXECUTADA, 100.0)
        /** What the platform shows after an order is sent (null = nothing changes: no confirmation). */
        var afterOpen: BrokerPosition? = null; var cancelOk = true
        /** What close() answers, and whether the screen is read with certainty afterwards. */
        var closeResult = OrderResult(OrderState.EXECUTADA, 100.0); var confidentAfterClose = true
        /** true = the position this broker reports was never read on the screen (inferred from a message, or restored from disk). */
        var unverified = false
        override val positionUnverified get() = unverified
        override fun snapshot(inst: Instrument) = snap
        override fun open(req: OrderRequest): OrderResult { opens++; if (result.state != OrderState.RECUSADA) afterOpen?.let { p -> snap = snap?.copy(position = p) }; return result }
        override fun close(inst: Instrument): OrderResult { closes++; snap = snap?.copy(position = null, confident = confidentAfterClose); return closeResult }
        override fun cancelPending() = cancelOk
    }
    fun snapshot(inst: Instrument = Instrument.BTCUSDT, bid: Double = 60_000.0, ask: Double = 60_002.0, tf: String? = "M1", symbol: String? = inst.symbol + "m",
                 platform: String? = "MetaTrader 5", position: BrokerPosition? = null, confident: Boolean = true, pending: Int = 0) =
        BrokerSnapshot(platform, "12345", symbol, tf, Quote(inst.symbol, bid, ask, NOON), position, pending, confident, emptyList(), NOON)
    fun request(id: String = "o1", inst: Instrument = Instrument.BTCUSDT, dir: Int = 1, lots: Double = 0.05, price: Double = 60_002.0, dist: Double = 100.0, at: Long = NOON) =
        OrderRequest(id, inst, dir, lots, price, price - dir * dist, price + dir * 1.5 * dist, at)

    /** Text layout of the MetaTrader 5 Android chart with the one-click panel, shifted by ([dx], [dy]). */
    fun mt5(dx: Int = 0, dy: Int = 0, symbol: String = "BTCUSDm", tf: String = "M1", sell: List<String> = listOf("53539.", "67"), buy: List<String> = listOf("53546.", "07"),
            lots: String = "0.07", pkg: String? = "net.metaquotes.metatrader5", extra: List<ScreenText> = emptyList()): ScreenFrame {
        fun t(s: String, l: Int, tp: Int, r: Int, b: Int) = ScreenText(s, Box(l + dx, tp + dy, r + dx, b + dy))
        val items = arrayListOf(t("M1", 640, 190, 690, 230), t("SELL", 58, 292, 110, 312), t("BUY", 720, 292, 765, 312), t(lots, 478, 312, 545, 345),
            t("$symbol ▾ $tf", 58, 400, 260, 430), t("Bitcoin vs US Dollar", 58, 435, 310, 465), t("53606.03 53665.60 53529.87 53539.67", 58, 470, 595, 500),
            t("54000.59", 806, 385, 935, 415), t("53905.79", 806, 452, 935, 482), t("Quotazioni", 78, 1840, 228, 1875), t("Grafico", 282, 1840, 384, 1875))
        var x = 105; for ((k, p) in sell.withIndex()) { val w = if (k == 0) 95 else 52; items += t(p, x, 310, x + w, 350 - k * 0 ); x += w }
        x = 768; for ((k, p) in buy.withIndex()) { val w = if (k == 0) 95 else 52; items += t(p, x, 310, x + w, 350); x += w }
        return ScreenFrame(items + extra, 1080, 2340, pkg, NOON)
    }
}
