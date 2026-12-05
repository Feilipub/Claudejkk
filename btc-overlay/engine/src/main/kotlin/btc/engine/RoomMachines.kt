package btc.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * MÁQUINAS ANALÍTICAS DAS SALAS: ten named measuring instruments that the 150 traders consult. Each one is a fixed,
 * deterministic piece of arithmetic over the same closed M1 candles the rooms read ([RoomCtx]); none of them is
 * artificial intelligence, a model that learns, or a forecast. Two of them (Relógio and Memória de contexto) also show
 * counts measured by the lab on the selection period of BTCUSDT ([MachineTables]); without those tables they say
 * "não medido". Price action comes first: nine of the ten read only open, high, low, close and volume.
 */

private val QBR = Locale("pt", "BR")
private fun q1(x: Double) = String.format(QBR, "%.1f", x)
private fun q2(x: Double) = String.format(QBR, "%.2f", x)
private fun q3(x: Double) = String.format(QBR, "%.3f", x)
private fun qi(x: Int) = String.format(QBR, "%,d", x)
private fun qpc(x: Double) = String.format(QBR, "%.0f%%", x * 100)
private fun qpx(x: Double) = if (x.isNaN()) "–" else String.format(QBR, if (abs(x) >= 1000) "%,.0f" else "%,.2f", x)
private fun qn(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** What every machine shows: its name, whether it has enough candles, a side hint, a 0..1 quality and one line built from its own numbers. */
sealed class MachineReading(/** Position in [Machines.NAMES], 0..9. */ val index: Int) {
    val name: String get() = Machines.NAMES[index]
    /** False while the warm-up is insufficient or the data the machine needs does not exist; the other fields then say nothing. */
    abstract val available: Boolean
    /** True for a machine that can lean to a side; the others never give one. */
    open val directional: Boolean get() = true
    /** +1 up, -1 down, 0 no side. Always 0 for a machine that is not [directional]. */
    abstract val dir: Int
    /** 0..1: how strong or how well supported this reading is, by the machine's own definition. Not a probability. */
    abstract val quality: Double
    /** One line in Brazilian Portuguese, numbers only from this reading. */
    abstract val summary: String
    /** The few words a trader's "Consultou" line shows after the machine's name. */
    open val brief: String get() = hint
    /** ▲, ▼ or • (no side, or not a directional machine). */
    val hint: String get() = if (!available || dir == 0) "•" else if (dir > 0) "▲" else "▼"
}

/** 1. Estrutura: confirmed swing pivots, the higher-high/higher-low state, the last close beyond a pivot. */
class StructureReading internal constructor(
    /** +1 = the last two swing highs and the last two swing lows both rise (HH/HL), -1 = both fall (LH/LL), 0 = mixed or too few pivots. */ val state: Int,
    /** The most recent confirmed swing high and low; NaN when the window has none. */ val lastHigh: Double, val lastLow: Double,
    /** Side of the most recent close beyond a confirmed pivot (+1 = above a swing high), 0 = none in the window; how many candles ago; the pivot's price. */
    val breakDir: Int, val breakAge: Int, val breakLevel: Double,
    /** (close − the most recent pivot) / ATR, signed; NaN without a pivot. */ val legAtr: Double,
    /** Confirmed pivots found in the window (at most [Machines.PIVOTS] of each kind). */ val highs: Int, val lows: Int) : MachineReading(Machines.ESTRUTURA) {
    override val available get() = highs > 0 && lows > 0
    override val dir get() = if (state != 0) state else if (breakDir != 0 && breakAge <= Machines.BREAK_FRESH) breakDir else 0
    override val quality get() = if (state != 0 && breakDir == state) 1.0 else if (state != 0) 0.6 else if (dir != 0) 0.4 else 0.0
    override val summary get() = if (!available) "sem pivôs confirmados na janela" else
        (if (state > 0) "topos e fundos ascendentes" else if (state < 0) "topos e fundos descendentes" else "topos e fundos mistos") +
        (if (breakDir == 0) " · sem rompimento de pivô na janela" else " · último rompimento: para ${if (breakDir > 0) "cima" else "baixo"} de ${qpx(breakLevel)}, " + (if (breakAge == 0) "neste candle" else "há ${qn(breakAge, "candle", "candles")}")) +
        " · a ${q1(abs(legAtr))} ATR do último pivô"
}

/** One support or resistance of [LevelsReading]. */
class PriceLevel internal constructor(val price: Double, /** A round number; false = a confirmed swing pivot. */ val round: Boolean,
                                 /** Candles of the window that came within [Machines.TOUCH_ATR] ATR of it without closing beyond. */ val touches: Int,
                                 /** Candles since the pivot formed; -1 for a round number. */ val age: Int, /** Distance from the close, in ATR. */ val distAtr: Double) {
    internal val text get() = qpx(price) + " (" + (if (round) "número redondo" else "pivô de ${qn(age, "candle", "candles")}") + ", ${qn(touches, "toque", "toques")}) a ${q1(distAtr)} ATR"
}

/** 2. Níveis: the nearest resistance above and support below the close, from confirmed pivots and round numbers. */
class LevelsReading internal constructor(val above: PriceLevel, val below: PriceLevel) : MachineReading(Machines.NIVEIS) {
    override val available get() = true
    /** +1 = the close sits on a support with the resistance far, -1 = under a resistance with the support far, 0 = neither or both. */
    override val dir get() = (if (below.distAtr < Machines.NEAR_ATR) 1 else 0) - (if (above.distAtr < Machines.NEAR_ATR) 1 else 0)
    val nearest get() = if (above.distAtr < below.distAtr) above else below
    override val quality get() = min(1.0, nearest.touches / 3.0)
    override val summary get() = "resistência ${above.text} · suporte ${below.text}"
}

/** 3. Volatilidade: ATR(14) now against its own values in the window, expansion or contraction, and the range of the last candles. */
class VolatilityReading internal constructor(val atr: Double, /** ATR as a percentage of the price. */ val atrPct: Double,
    /** Share of the window's earlier ATR(14) values that are not above the current one, 0..1, and how many values that is. */ val percentile: Double, val readings: Int,
    /** ATR(5) / ATR(30). */ val ratio: Double, /** High − low of the last [Machines.RANGE_BARS] candles, in ATR. */ val rangeAtr: Double) : MachineReading(Machines.VOLATILIDADE) {
    override val available get() = readings > 0
    override val directional get() = false
    override val dir get() = 0
    /** +1 expanding, -1 contracting, 0 neither. Not a price side. */
    val regime get() = if (ratio >= Machines.EXPAND) 1 else if (ratio <= Machines.CONTRACT) -1 else 0
    /** The current ATR is among the lowest [Machines.DEAD_PCT] of the window. */
    val dead get() = percentile <= Machines.DEAD_PCT
    override val quality get() = percentile
    override val brief get() = if (dead) "parada" else if (regime > 0) "em expansão" else if (regime < 0) "em contração" else "normal"
    override val summary get() = "ATR ${qpx(atr)} (${q3(atrPct)}% do preço) · percentil ${Math.round(percentile * 100)} de ${qi(readings)} leituras da janela · " +
        (if (regime > 0) "em expansão" else if (regime < 0) "em contração" else "estável") + " (ATR5/ATR30 ${q2(ratio)}) · faixa de ${Machines.RANGE_BARS} candles: ${q1(rangeAtr)} ATR"
}

/** 4. Custo: how many round-trip costs fit in the moves a scalp can expect. The cost is whatever the caller passed. */
class CostReading internal constructor(val cost: Double, val atr: Double, /** Mean absolute close-to-close move over [Machines.MOVE_BARS] candles, last 30 cases of the window. */ val expected: Double,
    /** Distance to the level above and below ([LevelsReading]), in price. */ val up: Double, val down: Double) : MachineReading(Machines.CUSTO) {
    override val available get() = cost > 0
    override val directional get() = false
    override val dir get() = 0
    /** "Espaço": costs that fit in 1 ATR, in the expected move, and in the distance to the next level on each side. */
    val atrCosts get() = atr / cost; val expectedCosts get() = expected / cost; val upCosts get() = up / cost; val downCosts get() = down / cost
    /** A target of [Machines.TARGET_ATR] ATR does not pay the cost. */
    val noRoom get() = available && Machines.TARGET_ATR * atr <= cost
    /** Share of a [Machines.TARGET_ATR] ATR target left after the cost, 0..1. */
    override val quality get() = if (!available) 0.0 else (1 - cost / (Machines.TARGET_ATR * atr)).coerceIn(0.0, 1.0)
    override val brief get() = if (!available) "sem custo informado" else if (noRoom) "sem espaço" else "há espaço"
    override val summary get() = if (!available) "sem custo informado" else if (noRoom) "sem espaço: um alvo de ${q1(Machines.TARGET_ATR)} ATR (${qpx(Machines.TARGET_ATR * atr)}) não paga o custo de ${q2(cost)}" else
        "espaço: 1 ATR = ${q1(atrCosts)} custos · movimento médio de ${Machines.MOVE_BARS} candles = ${q1(expectedCosts)} · até o nível acima ${q1(upCosts)}, abaixo ${q1(downCosts)} (custo ${q2(cost)})"
}

/** 5. Impulso: body against range, consecutive closes, speed of the last candles and exhaustion after a climax. */
class ImpulseReading internal constructor(/** Body / range of the last candle and the mean of the last three, 0..1. */ val bodyShare: Double, val bodyShare3: Double,
    /** Consecutive closes in the same direction, signed. */ val run: Int, /** Close-to-close move of the last 3 and 5 candles, in ATR, signed. */ val speed3: Double, val speed5: Double,
    /** Side of a climax candle (body of [Machines.CLIMAX_ATR] ATR or more) followed only by small bodies, 0 = none; candles since that climax. */ val exhaustion: Int, val climaxAgo: Int) : MachineReading(Machines.IMPULSO) {
    override val available get() = true
    /** The side of the speed; after an exhausted climax, the side against it. */
    override val dir get() = if (exhaustion != 0) -exhaustion else if (abs(speed3) >= Machines.SPEED_MIN) RoomCtx.sgn(speed3) else 0
    override val quality get() = if (exhaustion != 0) 0.5 else if (dir == 0) 0.0 else min(1.0, abs(speed3) / 2) * bodyShare3
    override val summary get() = "3 candles: ${String.format(QBR, "%+.1f", speed3)} ATR · 5 candles: ${String.format(QBR, "%+.1f", speed5)} ATR · corpo ${qpc(bodyShare)} da faixa" +
        (if (abs(run) >= 2) " · ${abs(run)} fechamentos seguidos de ${if (run > 0) "alta" else "baixa"}" else "") +
        (if (exhaustion != 0) " · exaustão: clímax de ${if (exhaustion > 0) "alta" else "baixa"} há ${qn(climaxAgo, "candle", "candles")}, depois só corpos pequenos" else "")
}

/** 6. Rejeição: wick anatomy of the last candle at levels. Every side is the side the rejection points to (+1 = lows were rejected). */
class RejectionReading internal constructor(/** A wick of [Machines.PIN_WICK] of the range with a small body. */ val pin: Int,
    /** The candle traded beyond a level (20-candle extreme, pivot or round number) and closed back inside; the level. */ val failedBreak: Int, val failedLevel: Double,
    /** The previous candle's extreme was pierced and the close came back inside it. */ val sweep: Int,
    /** Lower and upper wick as shares of the range. */ val lowerWick: Double, val upperWick: Double) : MachineReading(Machines.REJEICAO) {
    override val available get() = true
    override val dir get() = if (failedBreak != 0) failedBreak else if (pin != 0) pin else sweep
    override val quality get() = if (dir == 0) 0.0 else min(1.0, (if (dir > 0) lowerWick else upperWick) * (if (failedBreak != 0) 1.5 else if (pin != 0) 1.2 else 1.0))
    override val summary get() = if (dir == 0) "sem rejeição neste candle (pavio de cima ${qpc(upperWick)}, de baixo ${qpc(lowerWick)})" else
        listOfNotNull(if (failedBreak != 0) "rompimento falho de ${qpx(failedLevel)}: negociou ${if (failedBreak > 0) "abaixo" else "acima"} e fechou de volta" else null,
            if (pin != 0) "pin bar com pavio ${if (pin > 0) "inferior de ${qpc(lowerWick)}" else "superior de ${qpc(upperWick)}"} da faixa" else null,
            if (sweep != 0) "varredura da ${if (sweep > 0) "mínima" else "máxima"} do candle anterior" else null).joinToString(" · ")
}

/** 7. Compressão: the box of narrow candles before the last one, inside bars, and the side that broke it. */
class CompressionReading internal constructor(/** Candles before the last one whose whole high–low box stays within [Machines.BOX_ATR] ATR (at most [Machines.BOX_MAX]); the box. */ val squeezeBars: Int, val boxHigh: Double, val boxLow: Double,
    /** Latest candles contained in the range of the candle before them. */ val insideBars: Int, /** Consecutive candles, ending at the last, with a range under [Machines.NARROW] of the 30-candle mean range. */ val narrowBars: Int,
    /** +1 = the last candle closed above the box, -1 = below, 0 = still inside or no box. */ val breakDir: Int) : MachineReading(Machines.COMPRESSAO) {
    override val available get() = true
    val squeezed get() = squeezeBars >= Machines.BOX_MIN
    override val dir get() = if (squeezed) breakDir else 0
    override val quality get() = if (!squeezed) 0.0 else min(1.0, squeezeBars / 20.0)
    override val summary get() = (if (!squeezed) "sem compressão (a faixa de ${Machines.BOX_MIN} candles passa de ${q1(Machines.BOX_ATR)} ATR)" else "compressão de ${squeezeBars} candles entre ${qpx(boxLow)} e ${qpx(boxHigh)} · " +
        (if (breakDir > 0) "rompida para cima neste candle" else if (breakDir < 0) "rompida para baixo neste candle" else "preço ainda dentro")) +
        (if (insideBars > 0) " · ${qn(insideBars, "inside bar", "inside bars")}" else "") + (if (narrowBars >= 2) " · $narrowBars candles estreitos seguidos" else "")
}

/** 8. Volume: the candle's volume against the median of the 20 before it, and effort against result. No order-flow is derived from candles that do not carry it. */
class VolumeReading internal constructor(val volume: Double, /** Median volume of the 20 candles before the last. */ val median: Double,
    /** |body| of the last candle in ATR, signed by its direction. */ val bodyAtr: Double,
    /** Share of the candle's volume bought by aggressors, from the feed's own taker-buy field; NaN when the candles do not carry it. */ val takerShare: Double) : MachineReading(Machines.VOLUME) {
    override val available get() = median > 0 && !volume.isNaN()
    val ratio get() = volume / median
    /** Effort over result: volume ratio per ATR of body. Infinite for a candle with no body. */
    val effort get() = if (bodyAtr == 0.0) Double.POSITIVE_INFINITY else ratio / abs(bodyAtr)
    /** Much volume, little progress. A candidate only: candles cannot show who absorbed whom. */
    val absorption get() = available && ratio >= Machines.VOL_HIGH && abs(bodyAtr) <= Machines.ABSORB_ATR
    /** The side of a candle that had both volume and progress; 0 otherwise. */
    override val dir get() = if (available && ratio >= Machines.VOL_HIGH && abs(bodyAtr) >= Machines.RESULT_ATR) RoomCtx.sgn(bodyAtr) else 0
    override val quality get() = if (!available) 0.0 else min(1.0, ratio / 3)
    override val brief get() = if (absorption) "absorção?" else hint
    override val summary get() = if (!available) "sem volume nos candles deste instrumento" else "volume ${q1(ratio)}× a mediana de 20 candles · corpo de ${q1(abs(bodyAtr))} ATR" +
        (if (absorption) " · candidato a absorção (muito volume, pouco avanço)" else if (dir != 0) " · esforço com resultado para ${if (dir > 0) "cima" else "baixo"}" else "") +
        (if (takerShare.isNaN()) " · agressão: sem dado" else " · agressão compradora ${qpc(takerShare)}")
}

/** 9. Relógio: the UTC clock of the candle and the mean candle range the lab measured for that hour. */
class ClockReading internal constructor(val hour: Int, val minute: Int, /** Whole minutes left to the full hour and to the next quarter hour once this candle closes. */ val toHour: Int, val toQuarter: Int,
    /** Mean high − low of an M1 candle in this UTC hour, % of price, selection period; NaN = not measured for this instrument. Its number of candles, and its ratio to the mean of all hours. */
    val hourRangePct: Double, val hourCandles: Int, val relative: Double, private val top: Double) : MachineReading(Machines.RELOGIO) {
    override val available get() = true
    override val directional get() = false
    override val dir get() = 0
    val measured get() = !hourRangePct.isNaN()
    /** Named by UTC hour only, a convention: 00–06 Ásia, 07–12 Europa, 13–20 América, 21–23 fim do dia. */
    val session get() = if (hour < 7) "Ásia" else if (hour < 13) "Europa" else if (hour < 21) "América" else "fim do dia"
    /** This hour's measured range against the widest hour's, 0..1; 0 when not measured. */
    override val quality get() = if (!measured || top <= 0) 0.0 else min(1.0, hourRangePct / top)
    override val brief get() = "${hour}h UTC"
    override val summary get() = String.format(QBR, "%02d:%02d UTC · sessão %s · ", hour, minute, session) + (if (toHour == 0) "fecha na hora cheia" else if (toQuarter == 0) "fecha no quarto de hora" else "$toQuarter min para o quarto de hora, $toHour para a hora cheia") +
        (if (!measured) " · faixa por hora: não medido" else " · faixa média medida nesta hora: ${q3(hourRangePct)}% por candle (${q2(relative)}× a média das 24 horas; ${qi(hourCandles)} candles)")
}

/** 10. Memória de contexto: for the current volatility bucket × structure state, how often the selection period saw the next candles move more than the cost. A count of the past. */
class MemoryReading internal constructor(/** 0 low, 1 medium, 2 high (the lab's terciles of ATR%). */ val volBucket: Int, /** [StructureReading.state]. */ val state: Int,
    /** Cases of this context in the selection period, and in how many the close [MachineTables.MEM_BARS] candles later was above / below by more than [cost]. */ val cases: Int, val up: Int, val down: Int,
    /** The lab's cost, not the caller's. */ val cost: Double, val measured: Boolean) : MachineReading(Machines.MEMORIA) {
    override val available get() = measured
    override val directional get() = false
    override val dir get() = 0
    val small get() = cases < MachineTables.MIN_CASES
    val upShare get() = if (cases == 0) Double.NaN else up.toDouble() / cases; val downShare get() = if (cases == 0) Double.NaN else down.toDouble() / cases
    /** How well the count is supported: n / (n + minimum), 0 under the minimum. */
    override val quality get() = if (!measured || small) 0.0 else cases.toDouble() / (cases + MachineTables.MIN_CASES)
    val context get() = "volatilidade " + VOL[volBucket] + " + estrutura " + (if (state > 0) "de alta" else if (state < 0) "de baixa" else "mista")
    override val brief get() = if (!measured) "não medido" else if (small) "amostra pequena" else "n ${qi(cases)}"
    override val summary get() = if (!measured) "não medido para este instrumento" else if (small) "$context: amostra pequena (n = ${qi(cases)})" else
        "$context: em ${qi(cases)} casos do período de escolha, ${MachineTables.MEM_BARS} candles depois o preço estava mais de ${q2(cost)} acima em ${q1(upShare * 100)}% e mais de ${q2(cost)} abaixo em ${q1(downShare * 100)}%"
    private companion object { val VOL = listOf("baixa", "média", "alta") }
}

/** What a machine did for one trader on one reading. */
enum class MachineEffect(val label: String) { FAVOR("a favor"), AGAINST("contra"), VETO("veto"), READING("leitura") }

/** One line of a trader's consultation: which machine, what it told and what that did to the trader's conviction. */
class MachineNote internal constructor(val machine: MachineReading, val effect: MachineEffect, /** "Estrutura ▲", "Custo: sem espaço (veto)". */ val text: String)

/** Counts measured by the lab on the selection period of BTCUSDT, read by Relógio and Memória de contexto. Never used for another instrument. */
class MachineTables(/** Terciles of ATR(14) as % of price. */ val volCuts: DoubleArray, /** Round-trip cost the memory counts were made with. */ val cost: Double,
                    /** Per UTC hour: mean (high − low) / close × 100 of an M1 candle, and its number of candles. */ val hourRange: DoubleArray, val hourCandles: IntArray,
                    /** Per volatility bucket × structure state (3 × 3, bucket-major, state −1/0/+1): cases, and those whose close [MEM_BARS] candles later was more than the cost above / below. */
                    val memCases: IntArray, val memUp: IntArray, val memDown: IntArray) {
    init { require(volCuts.size == 2 && hourRange.size == 24 && hourCandles.size == 24 && memCases.size == CELLS && memUp.size == CELLS && memDown.size == CELLS) { "machine table out of shape" } }
    internal val hourMean = hourRange.indices.filter { hourCandles[it] > 0 }.let { hs -> if (hs.isEmpty()) Double.NaN else hs.sumOf { hourRange[it] } / hs.size }
    internal val hourTop = hourRange.maxOrNull() ?: 0.0
    fun bucket(atrPct: Double) = if (atrPct >= volCuts[1]) 2 else if (atrPct >= volCuts[0]) 1 else 0

    companion object {
        const val MEM_BARS = 3; const val CELLS = 9
        /** Under this many cases Memória de contexto says "amostra pequena". */
        const val MIN_CASES = 200
        fun cell(bucket: Int, state: Int) = bucket * 3 + state + 1
        /** The tables generated by `Backtest minds`; null if they cannot be read (the two machines then say "não medido"). */
        val generated: MachineTables? by lazy { runCatching { MachineTables(MindStats.volCuts, MindStats.cost, MindStats.hourRange, MindStats.hourCandles, MindStats.memCases, MindStats.memUp, MindStats.memDown) }.getOrNull() }
    }
}

/** The ten readings of one candle. A snapshot built by [Machines.read]; texts are built only when asked for. */
class MachinesView internal constructor(val time: Long, val structure: StructureReading, val levels: LevelsReading, val volatility: VolatilityReading, val cost: CostReading, val impulse: ImpulseReading,
                                        val rejection: RejectionReading, val compression: CompressionReading, val volume: VolumeReading, val clock: ClockReading, val memory: MemoryReading) {
    /** The ten, in the order of [Machines.NAMES]. */
    val all: List<MachineReading> = listOf(structure, levels, volatility, cost, impulse, rejection, compression, volume, clock, memory)
    /** Everything a mind needs from this reading, packed ([Machines.code] and the flag readers take it apart). */
    internal val signal: Int = run { var s = 0
        for (m in 0 until Machines.DIRECTIONAL.size) { val d = all[Machines.DIRECTIONAL[m]].let { if (it.available) it.dir else 0 }; s = s or ((if (d > 0) 1 else if (d < 0) 2 else 0) shl (2 * m)) }
        if (cost.noRoom) s = s or Machines.F_NO_ROOM
        if (levels.above.distAtr < Machines.BLOCK_ATR) s = s or Machines.F_BLOCK_UP
        if (levels.below.distAtr < Machines.BLOCK_ATR) s = s or Machines.F_BLOCK_DOWN
        if (volatility.available && volatility.dead) s = s or Machines.F_DEAD
        s = s or (two(impulse.exhaustion) shl 16) or (two(if (structure.breakAge == 0) structure.breakDir else 0) shl 18) or (two(structure.state) shl 20); s }
    private fun two(d: Int) = if (d > 0) 1 else if (d < 0) 2 else 0
}

/** The ten analytical machines of the rooms. [read] computes all of them in one pass over one window of candles. */
object Machines {
    const val COUNT = 10
    const val ESTRUTURA = 0; const val NIVEIS = 1; const val VOLATILIDADE = 2; const val CUSTO = 3; const val IMPULSO = 4; const val REJEICAO = 5; const val COMPRESSAO = 6; const val VOLUME = 7; const val RELOGIO = 8; const val MEMORIA = 9
    val NAMES = listOf("Estrutura", "Níveis", "Volatilidade", "Custo", "Impulso", "Rejeição", "Compressão", "Volume", "Relógio", "Memória de contexto")
    /** What each machine measures, for the screen. */
    val WHAT = listOf("pivôs confirmados, topos e fundos, último rompimento", "suporte e resistência mais próximos, toques e idade", "ATR contra a própria janela, expansão ou contração",
        "quantos custos cabem no movimento esperado", "corpo, sequência e velocidade dos últimos candles", "pavios, rompimentos falhos e varreduras", "caixa estreita, inside bars e lado do rompimento",
        "volume contra a mediana, esforço × resultado", "hora UTC, sessão e faixa média medida por hora", "contagens medidas do contexto atual")
    /** The machines that can lean to a side, in the order of the weights a mind gives them. */
    val DIRECTIONAL = intArrayOf(ESTRUTURA, NIVEIS, IMPULSO, REJEICAO, COMPRESSAO, VOLUME)

    /** A swing needs this many lower (higher) candles on each side, so it is confirmed that many candles late. At most [PIVOTS] of each kind are kept. */
    const val PIVOT_SPAN = 2; const val PIVOTS = 6
    /** A close beyond a pivot counts as the structure's side for this many candles when the pivots themselves are mixed. */
    const val BREAK_FRESH = 10
    const val TOUCH_ATR = 0.15; const val NEAR_ATR = 0.5
    /** A level this close ahead of an entry blocks it. */
    const val BLOCK_ATR = 0.2
    const val RANGE_BARS = 10; const val EXPAND = 1.25; const val CONTRACT = 0.8; const val DEAD_PCT = 0.10
    const val TARGET_ATR = 2.0; const val MOVE_BARS = 3
    const val SPEED_MIN = 0.5; const val CLIMAX_ATR = 1.5; const val CLIMAX_LOOK = 3; const val SMALL_BODY = 0.35
    const val PIN_WICK = 0.6; const val PIN_BODY = 0.3; const val PIN_RANGE_ATR = 0.5; const val BREAK_BARS = 20
    const val BOX_ATR = 2.0; const val BOX_MIN = 6; const val BOX_MAX = 40; const val NARROW = 0.75; const val INSIDE_MAX = 5
    const val VOL_BARS = 20; const val VOL_HIGH = 1.5; const val ABSORB_ATR = 0.3; const val RESULT_ATR = 0.5

    internal const val F_NO_ROOM = 1 shl 12; internal const val F_BLOCK_UP = 1 shl 13; internal const val F_BLOCK_DOWN = 1 shl 14; internal const val F_DEAD = 1 shl 15
    private fun side(bits: Int) = if (bits == 1) 1 else if (bits == 2) -1 else 0
    /** The side of the [m]-th directional machine in a packed reading. */
    internal fun code(signal: Int, m: Int) = side((signal shr (2 * m)) and 3)
    internal fun exhaustion(signal: Int) = side((signal shr 16) and 3)
    internal fun breakNow(signal: Int) = side((signal shr 18) and 3)
    internal fun state(signal: Int) = side((signal shr 20) and 3)

    /** The machines each of the 30 trader styles consults, in the order of [Rooms.traders]' styles (ten per room). Fixed by hand from what each rule looks at; nothing here is fitted. */
    private val CONSULTS: Array<IntArray> = arrayOf(
        intArrayOf(ESTRUTURA, NIVEIS, COMPRESSAO, CUSTO), intArrayOf(IMPULSO, VOLATILIDADE, CUSTO, RELOGIO), intArrayOf(ESTRUTURA, IMPULSO, CUSTO), intArrayOf(IMPULSO, NIVEIS, VOLUME, CUSTO), intArrayOf(VOLUME, IMPULSO, CUSTO),
        intArrayOf(VOLUME, VOLATILIDADE, RELOGIO, CUSTO), intArrayOf(IMPULSO, ESTRUTURA, CUSTO), intArrayOf(ESTRUTURA, IMPULSO, VOLATILIDADE), intArrayOf(COMPRESSAO, NIVEIS, VOLATILIDADE, CUSTO), intArrayOf(IMPULSO, NIVEIS, CUSTO, RELOGIO),
        intArrayOf(REJEICAO, NIVEIS, IMPULSO), intArrayOf(REJEICAO, VOLATILIDADE, NIVEIS), intArrayOf(REJEICAO, NIVEIS, MEMORIA), intArrayOf(REJEICAO, NIVEIS, VOLUME), intArrayOf(REJEICAO, NIVEIS, ESTRUTURA),
        intArrayOf(IMPULSO, REJEICAO, MEMORIA), intArrayOf(IMPULSO, NIVEIS, VOLATILIDADE), intArrayOf(REJEICAO, COMPRESSAO, VOLATILIDADE), intArrayOf(VOLUME, REJEICAO, NIVEIS), intArrayOf(VOLUME, IMPULSO, REJEICAO),
        intArrayOf(ESTRUTURA, IMPULSO, VOLATILIDADE), intArrayOf(ESTRUTURA, NIVEIS, REJEICAO), intArrayOf(ESTRUTURA, VOLATILIDADE, CUSTO), intArrayOf(ESTRUTURA, NIVEIS, COMPRESSAO), intArrayOf(ESTRUTURA, VOLUME, RELOGIO),
        intArrayOf(VOLUME, ESTRUTURA, IMPULSO), intArrayOf(ESTRUTURA, VOLATILIDADE, MEMORIA), intArrayOf(IMPULSO, ESTRUTURA, CUSTO), intArrayOf(ESTRUTURA, IMPULSO, NIVEIS), intArrayOf(IMPULSO, VOLATILIDADE, CUSTO))
    private val MASKS = IntArray(CONSULTS.size) { g -> CONSULTS[g].fold(0) { a, m -> a or (1 shl m) } }
    /** The machines style [family] (0..29) consults. */
    fun consults(family: Int): IntArray = CONSULTS[family].copyOf()
    internal fun consultsRaw(family: Int) = CONSULTS[family]
    fun consults(family: Int, machine: Int) = MASKS[family] and (1 shl machine) != 0

    /**
     * The machine that forbids style [family] to enter on [side] now, or -1. A scalper's own refusals: no entry when a
     * [TARGET_ATR] ATR target does not pay the cost, none into a level [BLOCK_ATR] ATR ahead, none in a dead market,
     * and (outside the Reversão room) none chasing a climax that already stalled. Only machines the style consults count.
     */
    internal fun veto(family: Int, side: Int, signal: Int): Int { val k = MASKS[family]
        return if (k and (1 shl CUSTO) != 0 && signal and F_NO_ROOM != 0) CUSTO
        else if (k and (1 shl NIVEIS) != 0 && signal and (if (side > 0) F_BLOCK_UP else F_BLOCK_DOWN) != 0) NIVEIS
        else if (k and (1 shl VOLATILIDADE) != 0 && signal and F_DEAD != 0) VOLATILIDADE
        else if (k and (1 shl IMPULSO) != 0 && family / SuperRooms.ROOM_FAMILIES != 1 && exhaustion(signal) == side) IMPULSO else -1 }
    /** The words of a veto, without numbers. */
    internal fun vetoWords(machine: Int) = when (machine) { CUSTO -> "sem espaço"; NIVEIS -> "nível à frente perto demais"; VOLATILIDADE -> "mercado parado"; else -> "clímax já esgotado, não persigo" }

    /**
     * All ten machines on the last candle of [x] (closed or forming). [time] = that candle's open time (UTC epoch ms),
     * [cost] = the round-trip cost in price units, [tables] = the lab's counts for this instrument or null when it was
     * not measured. Null while there are fewer than [RoomCtx.MIN_BARS] candles or no range at all.
     */
    fun read(x: RoomCtx, time: Long, cost: Double, tables: MachineTables? = null): MachinesView? {
        if (!x.ready || x.atr <= 0.0) return null
        val i = x.i; val h = x.h; val l = x.l; val c = x.c; val o = x.o; val v = x.v; val atr = x.atr; val p = c[i]
        // ---- confirmed pivots, newest first ----
        val hp = DoubleArray(PIVOTS); val hx = IntArray(PIVOTS); val lp = DoubleArray(PIVOTS); val lx = IntArray(PIVOTS); var nh = 0; var nl = 0
        var j = i - PIVOT_SPAN
        while (j >= PIVOT_SPAN && (nh < PIVOTS || nl < PIVOTS)) {
            if (nh < PIVOTS && h[j] > h[j - 1] && h[j] > h[j - 2] && h[j] > h[j + 1] && h[j] > h[j + 2]) { hp[nh] = h[j]; hx[nh++] = j }
            if (nl < PIVOTS && l[j] < l[j - 1] && l[j] < l[j - 2] && l[j] < l[j + 1] && l[j] < l[j + 2]) { lp[nl] = l[j]; lx[nl++] = j }
            j--
        }
        // ---- 1. structure ----
        val state = if (nh < 2 || nl < 2) 0 else if (hp[0] > hp[1] && lp[0] > lp[1]) 1 else if (hp[0] < hp[1] && lp[0] < lp[1]) -1 else 0
        var bk = -1; var bd = 0; var bl = Double.NaN
        for (q in 0 until min(nh, 3)) { var k = hx[q] + PIVOT_SPAN + 1; while (k <= i && c[k] <= hp[q]) k++; if (k <= i && k > bk) { bk = k; bd = 1; bl = hp[q] } }
        for (q in 0 until min(nl, 3)) { var k = lx[q] + PIVOT_SPAN + 1; while (k <= i && c[k] >= lp[q]) k++; if (k <= i && k > bk) { bk = k; bd = -1; bl = lp[q] } }
        val lastPivot = if (nh == 0 && nl == 0) Double.NaN else if (nh > 0 && (nl == 0 || hx[0] >= lx[0])) hp[0] else lp[0]
        val structure = StructureReading(state, if (nh > 0) hp[0] else Double.NaN, if (nl > 0) lp[0] else Double.NaN, bd, if (bd == 0) -1 else i - bk, bl, (p - lastPivot) / atr, nh, nl)
        // ---- 2. levels: every pivot is a resistance while above the close and a support while below; plus the round numbers around it ----
        val step = 10.0.pow(floor(log10(p))) / 20; val roundBelow = floor(p / step) * step
        var up = roundBelow + step; var upAge = -1; var dn = roundBelow; var dnAge = -1
        for (q in 0 until nh) { val y = hp[q]; if (y > p) { if (y < up) { up = y; upAge = i - hx[q] } } else if (y > dn) { dn = y; dnAge = i - hx[q] } }
        for (q in 0 until nl) { val y = lp[q]; if (y > p) { if (y < up) { up = y; upAge = i - lx[q] } } else if (y > dn) { dn = y; dnAge = i - lx[q] } }
        val tol = TOUCH_ATR * atr; var tu = 0; var td = 0
        for (k in 0..i) { if (h[k] >= up - tol && c[k] <= up) tu++; if (l[k] <= dn + tol && c[k] >= dn) td++ }
        val levels = LevelsReading(PriceLevel(up, upAge < 0, tu, upAge, (up - p) / atr), PriceLevel(dn, dnAge < 0, td, dnAge, (p - dn) / atr))
        // ---- 3. volatility: ATR(14) of every candle of the window, by a running sum of true ranges ----
        val tr = DoubleArray(i + 1); for (k in 1..i) tr[k] = max(h[k] - l[k], max(abs(h[k] - c[k - 1]), abs(l[k] - c[k - 1])))
        var s14 = 0.0; for (k in i - 13..i) s14 += tr[k]
        var run14 = 0.0; for (k in 1..14) run14 += tr[k]
        var notAbove = 0; var seen = 0
        val edge = s14 * (1 + 1e-9)          // the running sum and the fresh one may differ in the last bit
        for (k in 15..i) { seen++; if (run14 <= edge) notAbove++; run14 += tr[k] - tr[k - 14] }
        var t5 = 0.0; var t30 = 0.0; for (k in i - 29..i) { t30 += tr[k]; if (k > i - 5) t5 += tr[k] }
        var rh = -Double.MAX_VALUE; var rl = Double.MAX_VALUE; for (k in i - RANGE_BARS + 1..i) { rh = max(rh, h[k]); rl = min(rl, l[k]) }
        val mean30 = t30 / 30
        val volatility = VolatilityReading(atr, atr / p * 100, if (seen == 0) 0.0 else notAbove.toDouble() / seen, seen, if (t30 <= 0.0) 1.0 else (t5 / 5) / mean30, (rh - rl) / atr)
        // ---- 4. cost ----
        var mv = 0.0; for (k in i - 29..i) mv += abs(c[k] - c[k - MOVE_BARS])
        val costR = CostReading(cost, atr, mv / 30, up - p, p - dn)
        // ---- 5. impulse ----
        fun body(k: Int) = c[k] - o[k]
        fun share(k: Int): Double { val r = h[k] - l[k]; return if (r <= 0.0) 0.0 else abs(body(k)) / r }
        var ex = 0; var ago = 0; var a = 1
        while (a <= CLIMAX_LOOK && ex == 0) { val b = body(i - a)
            if (abs(b) >= CLIMAX_ATR * atr) { var small = true; for (k in i - a + 1..i) if (abs(body(k)) > SMALL_BODY * abs(b)) small = false; if (small) { ex = RoomCtx.sgn(b); ago = a } }
            a++ }
        val impulse = ImpulseReading(share(i), (share(i) + share(i - 1) + share(i - 2)) / 3, x.run, (p - c[i - 3]) / atr, (p - c[i - 5]) / atr, ex, ago)
        // ---- 6. rejection ----
        val rg = h[i] - l[i]; val top = max(o[i], c[i]); val bot = min(o[i], c[i])
        val uw = if (rg <= 0.0) 0.0 else (h[i] - top) / rg; val lw = if (rg <= 0.0) 0.0 else (bot - l[i]) / rg; val bs = if (rg <= 0.0) 0.0 else (top - bot) / rg
        val pin = if (rg < PIN_RANGE_ATR * atr || bs > PIN_BODY) 0 else if (lw >= PIN_WICK) 1 else if (uw >= PIN_WICK) -1 else 0
        // a failed break: the candle opened and closed on the inner side of a level its wick crossed
        var fu = Double.NaN; var fd = Double.NaN
        fun above(y: Double) { if (fu.isNaN() && h[i] > y && top < y) fu = y }
        fun below(y: Double) { if (fd.isNaN() && l[i] < y && bot > y) fd = y }
        above(x.hi(BREAK_BARS)); for (q in 0 until nh) above(hp[q]); above((floor(top / step) + 1) * step)
        below(x.lo(BREAK_BARS)); for (q in 0 until nl) below(lp[q]); below((Math.ceil(bot / step) - 1) * step)
        val fb = if (fu.isNaN() == fd.isNaN()) 0 else if (fu.isNaN()) 1 else -1
        val sw = (if (l[i] < l[i - 1] && c[i] > l[i - 1]) 1 else 0) - (if (h[i] > h[i - 1] && c[i] < h[i - 1]) 1 else 0)
        val rejection = RejectionReading(pin, fb, if (fb > 0) fd else if (fb < 0) fu else Double.NaN, sw, lw, uw)
        // ---- 7. compression: the box of the candles before the last one ----
        var bh = h[i - 1]; var bw = l[i - 1]; var len = 1
        while (len < BOX_MAX) { val nhh = max(bh, h[i - 1 - len]); val nll = min(bw, l[i - 1 - len]); if (nhh - nll > BOX_ATR * atr) break; bh = nhh; bw = nll; len++ }
        if (bh - bw > BOX_ATR * atr) len = 0
        var ins = 0; var cnt = 1
        while (cnt <= INSIDE_MAX) { val m = i - cnt; var ok = true; for (k in m + 1..i) if (h[k] > h[m] || l[k] < l[m]) ok = false; if (ok) ins = cnt; cnt++ }
        var nar = 0; while (nar < 30 && h[i - nar] - l[i - nar] < NARROW * mean30) nar++
        val compression = CompressionReading(len, bh, bw, ins, nar, if (len < BOX_MIN) 0 else if (p > bh) 1 else if (p < bw) -1 else 0)
        // ---- 8. volume ----
        val vs = DoubleArray(VOL_BARS) { v[i - VOL_BARS + it] }; vs.sort()
        val med = (vs[VOL_BARS / 2 - 1] + vs[VOL_BARS / 2]) / 2
        val volume = VolumeReading(v[i], if (med.isNaN()) 0.0 else med, body(i) / atr, x.buyShare(1))
        // ---- 9. clock ----
        val minOfDay = ((time / 60_000) % 1440).toInt(); val hour = minOfDay / 60; val minute = minOfDay % 60
        val clock = ClockReading(hour, minute, 59 - minute, 14 - minute % 15, tables?.hourRange?.get(hour) ?: Double.NaN, tables?.hourCandles?.get(hour) ?: 0,
            if (tables == null || tables.hourMean.isNaN() || tables.hourMean <= 0) Double.NaN else tables.hourRange[hour] / tables.hourMean, tables?.hourTop ?: 0.0)
        // ---- 10. context memory ----
        val bucket = tables?.bucket(volatility.atrPct) ?: 0; val cell = MachineTables.cell(bucket, state)
        val memory = MemoryReading(bucket, state, tables?.memCases?.get(cell) ?: 0, tables?.memUp?.get(cell) ?: 0, tables?.memDown?.get(cell) ?: 0, tables?.cost ?: Double.NaN, tables != null)
        return MachinesView(time, structure, levels, volatility, costR, impulse, rejection, compression, volume, clock, memory)
    }

    /** The same on a list of candles (the last [RoomCtx.WINDOW] are read). */
    fun read(candles: List<Candle>, cost: Double, tables: MachineTables? = null): MachinesView? = if (candles.isEmpty()) null else read(RoomCtx(candles), candles.last().openTime, cost, tables)
}
