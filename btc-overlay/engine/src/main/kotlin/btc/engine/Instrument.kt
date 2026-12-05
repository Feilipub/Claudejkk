package btc.engine

/** Asset class: decides which specialists apply and which data sources can exist. */
enum class Market { CRIPTO, METAL }

/**
 * Per-instrument parameters. Every instrument is traded on M1 only. Values that depend on the
 * broker (spread, contract) are defaults that the live quote overrides when the broker shows them.
 */
data class Instrument(
    val symbol: String, val label: String, val market: Market,
    /** Names under which trading platforms show this instrument (suffixes such as "m" or ".a" are tolerated). */
    val aliases: List<String>,
    /** Units of the asset in one lot (1 BTC, 100 oz). */
    val contractSize: Double,
    val minLot: Double, val lotStep: Double,
    /** Typical round-trip cost in price units, used only until a real bid/ask is known. */
    val defaultCost: Double,
    /** Spread above this many price units blocks new entries. */
    val maxSpread: Double,
    /** UTC hours with the instrument's main liquidity (null = all day). */
    val activeHoursUtc: IntRange?,
    /** UTC hours in which the instrument should not be traded (rollover, thin market). */
    val blockedHoursUtc: Set<Int>,
    /** Real-time sources that can exist for this instrument. */
    val sources: Set<Source>,
) {
    fun matches(text: String): Boolean {
        val t = text.uppercase().replace("/", "").replace(" ", "")
        return aliases.any { t.startsWith(it) && t.length - it.length <= 3 }
    }
    companion object {
        val BTCUSDT = Instrument("BTCUSDT", "Bitcoin", Market.CRIPTO, listOf("BTCUSDT", "BTCUSD"), 1.0, 0.01, 0.01, 6.4, 15.0,
            null, emptySet(), setOf(Source.PRECO, Source.VOLUME, Source.FLUXO, Source.LIVRO, Source.DERIVATIVOS))
        /** Gold: price and spread come from the broker; no public volume, order book or derivatives feed is used. */
        val XAUUSD = Instrument("XAUUSD", "Ouro", Market.METAL, listOf("XAUUSD", "GOLD"), 100.0, 0.01, 0.01, 0.20, 0.50,
            7..20, setOf(21, 22), setOf(Source.PRECO))
        val all = listOf(BTCUSDT, XAUUSD)
        fun find(text: String): Instrument? = all.firstOrNull { it.matches(text) }
    }
}
