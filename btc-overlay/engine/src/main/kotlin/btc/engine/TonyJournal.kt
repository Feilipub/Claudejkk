package btc.engine

import kotlin.math.max

/** How an operation of Tony ended. The first five are the exits of the specification; the rest are honest labels for what is not a market exit. */
enum class TonyExit(val label: String, val text: String) {
    TARGET("TARGET EXIT", "alvo alcançado"), PROTECTIVE("PROTECTIVE EXIT", "stop atingido"), MOMENTUM("MOMENTUM EXIT", "momentum acabou antes do alvo"),
    INVALIDATION("INVALIDATION EXIT", "tese invalidada"), TIME("TIME EXIT", "tempo da ideia encerrado"), COST("COST EXIT", "operação parada: o que resta não paga o custo de esperar"),
    MASTER("EXIT MASTER", "saída recomendada para proteger o lucro"), USER("SAÍDA INFORMADA", "saída informada pelo usuário"), OFFLINE("ENCERRADA OFFLINE", "encerrada enquanto o app estava fechado"), NO_DATA("SEM DADOS", "acompanhamento encerrado sem dados"),
}

/**
 * One recommended operation, closed. Every price is a reference read from the market, not an execution, unless the user
 * informed a real position ([realEntry], [realExit]); [simulated] says which. [estimated] = the exit was reconstructed from candles
 * after a restart; [known] = false means no result is claimed at all (no data), and such a trade enters no statistic.
 */
data class TonyTrade(
    val id: Long, val symbol: String, val profile: TonyProfile, val dir: Int, val play: TonyPlaybook, val entryClass: TonyEntryClass, val regime: TonyRegime,
    val entryTime: Long, val exitTime: Long, /** Reference price of the entry recommendation. */ val entry: Double,
    /** Targets as first projected (NaN = that target did not exist), the target in force at the end, the first and the last stop. */
    val t1: Double, val t2: Double, val t3: Double, val finalTarget: Double, val stop0: Double, val stopFinal: Double,
    val exit: Double, val kind: TonyExit, val entryReason: String, val exitReason: String,
    val simulated: Boolean, val realEntry: Double, val realExit: Double, val estimated: Boolean, val known: Boolean,
    /** Estimated round-trip cost per unit charged to the result. */ val cost: Double, val bars: Int,
    /** Largest move in favour and against while open, in price units, from candle extremes. */ val mfe: Double, val mae: Double, val atr: Double,
    /** Decision trace: opportunity, data used, sources, evidence for and against, playbook, reasons, result. */ val trace: List<String>) {
    /** True only when the user informed both real prices. */
    val real get() = !simulated && !realEntry.isNaN() && !realExit.isNaN()
    /** Result per unit before cost: from the informed real prices when both exist, else from the reference prices. NaN when not [known]. */
    val gross get() = if (!known) Double.NaN else if (real) (realExit - realEntry) * dir else (exit - entry) * dir
    val net get() = gross - cost
    /** The words that must go with the result wherever it is shown. */
    val resultLabel get() = if (!known) "resultado desconhecido" else if (real) "resultado REAL informado pelo usuário" else "resultado SIMULADO por preço de referência" + (if (estimated) " (estimado: " + TonyExit.OFFLINE.text + ")" else "")
    fun save(): String = listOf(id, symbol, profile.name, dir, play.name, entryClass.name, regime.name, entryTime, exitTime, entry, t1, t2, t3, finalTarget, stop0, stopFinal, exit, kind.name, TonyFmt.clean(entryReason), TonyFmt.clean(exitReason),
        simulated, realEntry, realExit, estimated, known, cost, bars, mfe, mae, atr, trace.joinToString("~") { TonyFmt.clean(it) }).joinToString("|")
    companion object {
        fun parse(s: String): TonyTrade? = runCatching { val p = s.split('|'); if (p.size != 31) return null
            TonyTrade(p[0].toLong(), p[1], TonyProfile.valueOf(p[2]), p[3].toInt(), TonyPlaybook.valueOf(p[4]), TonyEntryClass.valueOf(p[5]), TonyRegime.valueOf(p[6]), p[7].toLong(), p[8].toLong(), p[9].toDouble(), p[10].toDouble(), p[11].toDouble(), p[12].toDouble(),
                p[13].toDouble(), p[14].toDouble(), p[15].toDouble(), p[16].toDouble(), TonyExit.valueOf(p[17]), p[18], p[19], p[20].toBoolean(), p[21].toDouble(), p[22].toDouble(), p[23].toBoolean(), p[24].toBoolean(), p[25].toDouble(), p[26].toInt(),
                p[27].toDouble(), p[28].toDouble(), p[29].toDouble(), if (p[30].isEmpty()) emptyList() else p[30].split('~')) }.getOrNull()
    }
}

/**
 * History of Tony's closed operations and the counters of what he analysed, per asset and profile. Plain text in, plain text
 * out ([save], [restore]): no Android and no library. Keeps the newest [CAP] operations.
 */
class TonyJournal {
    private val list = ArrayList<TonyTrade>()
    /** "SYMBOL/PROFILE" -> [opportunities analysed, entries issued]. */
    private val counters = HashMap<String, IntArray>()
    val trades: List<TonyTrade> get() = list
    fun add(t: TonyTrade) { list += t; while (list.size > CAP) list.removeAt(0) }
    fun count(symbol: String, profile: TonyProfile, analysed: Int, entries: Int) { if (analysed == 0 && entries == 0) return; val c = counters.getOrPut("$symbol/${profile.name}") { IntArray(2) }; c[0] += analysed; c[1] += entries }
    fun analysed(symbol: String?, profile: TonyProfile?) = sum(symbol, profile, 0)
    fun entries(symbol: String?, profile: TonyProfile?) = sum(symbol, profile, 1)
    private fun sum(symbol: String?, profile: TonyProfile?, k: Int) = counters.entries.filter { (key, _) -> val p = key.split('/'); (symbol == null || p[0] == symbol) && (profile == null || p[1] == profile.name) }.sumOf { it.value[k] }
    /** Replaces the last operation (used when the user informs a real exit after the close). */
    internal fun replaceLast(t: TonyTrade) { if (list.isNotEmpty()) list[list.size - 1] = t }
    fun clear() { list.clear(); counters.clear() }

    fun save(): String = counters.entries.joinToString(";") { "${it.key}=${it.value[0]},${it.value[1]}" } + "\n" + list.joinToString("\n") { it.save() }
    /** Puts back a journal written by [save]. Lines that do not parse are skipped; returns false when the text is not a journal at all. */
    fun restore(s: String): Boolean { val lines = s.split('\n'); if (lines.isEmpty()) return false
        val cs = HashMap<String, IntArray>()
        if (lines[0].isNotBlank()) for (e in lines[0].split(';')) { val kv = e.split('='); if (kv.size != 2) return false; val v = kv[1].split(',').mapNotNull { it.toIntOrNull() }; if (v.size != 2) return false; cs[kv[0]] = v.toIntArray() }
        val ts = lines.drop(1).filter { it.isNotBlank() }.mapNotNull { TonyTrade.parse(it) }
        counters.clear(); counters.putAll(cs); list.clear(); list.addAll(ts); return true }
    companion object { const val CAP = 500 }
}

/**
 * Statistics of the operations in a journal, after the estimated cost. Operations with an unknown result are counted apart and
 * enter no average. A simulated result is a price difference between two recommendations, not money earned.
 */
data class TonyStatsLive(val analysed: Int, val entries: Int, val closed: Int, /** Closed with no known result (no data): excluded from everything below. */ val unknown: Int,
                         /** Of the closed ones with a known result: how many are real positions informed by the user. */ val real: Int,
                         /** Share in profit after cost; NaN with no operation. */ val hitRate: Double, val profitFactor: Double, val expectancy: Double, val net: Double, val maxDrawdown: Double, val meanMinutes: Double) {
    companion object {
        /** [cost] replaces each trade's own estimated cost when given (NaN = keep the trade's). Filters: null = all. */
        fun of(j: TonyJournal, cost: Double = Double.NaN, symbol: String? = null, profile: TonyProfile? = null): TonyStatsLive {
            val all = j.trades.filter { (symbol == null || it.symbol == symbol) && (profile == null || it.profile == profile) }; val t = all.filter { it.known }
            var eq = 0.0; var peak = 0.0; var dd = 0.0; var gw = 0.0; var gl = 0.0; var wins = 0
            for (x in t) { val n = if (cost.isNaN()) x.net else x.gross - cost; eq += n; peak = max(peak, eq); dd = max(dd, peak - eq); if (n > 0) { gw += n; wins++ } else gl -= n }
            return TonyStatsLive(j.analysed(symbol, profile), j.entries(symbol, profile), all.size, all.size - t.size, t.count { it.real }, if (t.isEmpty()) Double.NaN else wins.toDouble() / t.size,
                if (gl == 0.0) Double.NaN else gw / gl, if (t.isEmpty()) Double.NaN else eq / t.size, eq, dd, if (t.isEmpty()) Double.NaN else t.sumOf { (it.exitTime - it.entryTime) / 60_000.0 } / t.size)
        }
        fun byProfile(j: TonyJournal, cost: Double = Double.NaN): Map<TonyProfile, TonyStatsLive> = TonyProfile.entries.associateWith { of(j, cost, null, it) }
        fun byAsset(j: TonyJournal, cost: Double = Double.NaN): Map<String, TonyStatsLive> = j.trades.map { it.symbol }.distinct().associateWith { of(j, cost, it, null) }
    }
}

/**
 * What the lab measured for one profile on the test period, for the app to show beside Tony: a count of the past, never a promise.
 * Null for every instrument but BTCUSDT ("não medido").
 */
data class TonyRecord(val ops: Int, val perDay: Double, /** USD per operation at 1 BTC after cost, its day-block standard error, and before cost. */ val net: Double, val netSe: Double, val gross: Double,
                      val hit: Double, val profitFactor: Double, val maxDrawdown: Double, val meanMinutes: Double, val netPerDay: Double,
                      /** The same net with every stop paid at the close of the candle that touched it. */ val netStopAtClose: Double, val paysCost: Boolean, val period: String) {
    companion object {
        const val LABEL = "simulação em candles fechados, período de teste, entrada na abertura do candle seguinte"
        fun of(symbol: String, profile: TonyProfile): TonyRecord? = if (symbol != Instrument.BTCUSDT.symbol) null else TonyStats.record[profile.statsKey]?.takeIf { it.size >= 11 }?.let {
            TonyRecord(it[0].toInt(), it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8], it[9], it[10], it[2] > 2 * it[3] && it[10] > 0,TonyStats.testFrom + " a " + TonyStats.testTo) }
    }
}
