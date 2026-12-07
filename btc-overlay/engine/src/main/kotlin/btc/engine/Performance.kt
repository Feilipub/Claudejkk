package btc.engine

/** Which side of the split a scored decision belongs to. Weights may only use [VALIDACAO] (out of sample). */
enum class Sample { TREINO, VALIDACAO }
enum class VolBucket(val label: String) { BAIXA("vol. baixa"), NORMAL("vol. normal"), ALTA("vol. alta");
    companion object { fun of(pct: Double) = if (pct.isNaN()) NORMAL else if (pct < 0.33) BAIXA else if (pct > 0.75) ALTA else NORMAL } }

/** Counters of one slice. [net] is the summed result per unit after costs, in price units. */
class Score { var n = 0; var wins = 0; var net = 0.0
    fun add(result: Double) { n++; if (result > 0) wins++; net += result }
    val hitRate get() = if (n == 0) Double.NaN else wins.toDouble() / n
    val expectancy get() = if (n == 0) Double.NaN else net / n
    /** Share of directional calls that lost after costs. */
    val falseRate get() = if (n == 0) Double.NaN else 1 - hitRate
}

/**
 * TRADER PERFORMANCE INTELLIGENCE. Scores every directional call of every specialist against what
 * the price really did [HORIZON] bars later, net of the real cost. Nothing is estimated: a call
 * is scored only when its outcome has been observed.
 */
class PerformanceBook {
    private val slices = HashMap<String, Score>()
    private fun t(key: String) = slices.getOrPut(key) { Score() }

    fun record(agent: Int, inst: Instrument, sample: Sample, hourUtc: Int, vol: VolBucket, result: Double) {
        val base = "$agent|${inst.symbol}|${sample.name}"
        t(base).add(result); t("$base|h$hourUtc").add(result); t("$base|v${vol.name}").add(result)
    }
    fun total(agent: Int, inst: Instrument, sample: Sample): Score = slices["$agent|${inst.symbol}|${sample.name}"] ?: Score()
    fun byHour(agent: Int, inst: Instrument, sample: Sample, hour: Int): Score = slices["$agent|${inst.symbol}|${sample.name}|h$hour"] ?: Score()
    fun byVol(agent: Int, inst: Instrument, sample: Sample, vol: VolBucket): Score = slices["$agent|${inst.symbol}|${sample.name}|v${vol.name}"] ?: Score()

    /** Input of [Council.weightOf]: out-of-sample hit rate and its sample size. */
    fun forWeights(agent: Int, inst: Instrument): Pair<Double, Int>? = total(agent, inst, Sample.VALIDACAO).let { if (it.n == 0) null else it.hitRate to it.n }

    /** "sem histórico" until there are enough out-of-sample calls; nobody is an expert on a handful of trades. */
    fun status(agent: Int, inst: Instrument, minDecisions: Int): String {
        val v = total(agent, inst, Sample.VALIDACAO)
        return if (v.n == 0) "sem histórico" else if (v.n < minDecisions) "amostra pequena (${v.n})" else "${(v.hitRate * 100).toInt()}% em ${v.n}"
    }

    fun serialize(): String = slices.entries.joinToString("\n") { "${it.key};${it.value.n};${it.value.wins};${it.value.net}" }
    companion object {
        /** Bars after a call at which it is scored. */
        const val HORIZON = 5
        fun parse(text: String) = PerformanceBook().also { b ->
            for (line in text.lineSequence()) { val p = line.split(';'); if (p.size != 4) continue
                b.slices[p[0]] = Score().apply { n = p[1].toIntOrNull() ?: 0; wins = p[2].toIntOrNull() ?: 0; net = p[3].toDoubleOrNull() ?: 0.0 } }
        }
    }
}
