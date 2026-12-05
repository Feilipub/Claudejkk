package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * TRADER TONY SUPREME 3.0 — the Supreme Scalping Engine: eleven M1 opportunity detectors and their classification.
 *
 * Every detector is a written rule on the candles of the moment ([SetupKind.rule] is the exact text shown to the user and
 * written in the lab report). A detector reports what it SEES; it does not open an operation. Entries stay with the
 * playbooks the lab enabled ([TonyPlaybook]); a detector becomes an entry only if `Backtest supreme` shows, out of sample,
 * that it pays the cost. The class of a setup (EARLY / STRONG / CONFIRMED / INVALID) is a count of independent checks,
 * never a probability.
 */

/** [withMove] = the setup goes with the last move; false = it fades one. */
enum class SetupKind(val label: String, val withMove: Boolean, val rule: String) {
    EARLY_ENTRY("Entrada antecipada", true, "momentum no estado EARLY do lado do setup, movimento com no máximo 1 ATR andado, corpo de pelo menos 0,25 ATR e estrutura não contrária"),
    ACCELERATION("Aceleração de momentum", true, "velocidade de pelo menos 0,20 ATR por candle e aceleração de pelo menos 0,15, com o último corpo maior que o anterior e a favor"),
    BREAKOUT("Rompimento", true, "fechamento mais de 0,1 ATR além do extremo dos 20 candles anteriores, pavio contra de no máximo 40% e volume de 1,3× a média quando há volume"),
    PULLBACK("Pullback", true, "EMA 9, 21 e 50 alinhadas; a mínima (máxima) dos 3 últimos candles voltou à faixa entre EMA 9 e EMA 21; fechamento de volta além da EMA 9 e do extremo do candle anterior"),
    REVERSAL("Reversão", true, "momentum no estado REVERSAL do lado novo, ou fechamento além do último pivô confirmado contra a inclinação de 30 candles"),
    MICRO_TREND("Micro tendência", true, "quatro mínimas (máximas) seguidas mais altas (baixas), os quatro fechamentos além da EMA 9 e inclinação de 8 candles de pelo menos 0,08 ATR por candle"),
    VOL_EXPANSION("Expansão de volatilidade", true, "faixa dos 12 candles anteriores de até 3,5 ATR e candle atual com 1,5 ATR ou mais de amplitude, corpo de 0,8 ATR ou mais fechando no terço da ponta"),
    VOLUME_ANOMALY("Anomalia de volume", true, "volume a 2,5 desvios ou mais acima da média de 50 candles, corpo de 0,3 ATR ou mais, agressão do mesmo lado quando há dado de agressão"),
    EXHAUSTION("Exaustão de preço", false, "sequência de 4 candles ou mais no mesmo sentido, preço a 1,5 ATR ou mais da EMA 9, RSI 7 no extremo e desaceleração ou pavio de 40% contra o movimento"),
    FAILED_BREAKOUT("Rompimento falho", false, "o candle fura o extremo dos 20 candles anteriores, fecha de volta e deixa pavio de pelo menos 40% de um candle de 0,6 ATR ou mais"),
    LIQUIDITY_SWEEP("Varredura de liquidez", false, "o pavio passa o último pivô confirmado em pelo menos 0,05 ATR e o candle fecha de volta, com pavio de 35% ou mais e volume de 1,2× a média quando há volume"),
}

enum class SetupClass(val label: String) { EARLY("EARLY OPPORTUNITY"), STRONG("STRONG OPPORTUNITY"), CONFIRMED("CONFIRMED OPPORTUNITY"), INVALID("INVALID OPPORTUNITY") }

/**
 * One opportunity seen on the candle read. [level] is the price that invalidates it; [strength] 0..1 is the detector's own
 * measurable (margin, wick, acceleration); [confirmations] of [checks] are the independent checks that agree; [against] lists
 * what disagrees or invalidates, in words.
 */
class SupremeSetup(val kind: SetupKind, val dir: Int, val cls: SetupClass, val strength: Double, val level: Double, val note: String,
                   val confirmations: Int, val checks: Int, val against: List<String>, val time: Long) {
    val key get() = "${kind.name}/$dir/$time"
    val valid get() = cls != SetupClass.INVALID
    val label get() = "${TonyFmt.side(dir)} · ${kind.label} · ${cls.label}"
    /** Order of attention: a strong opportunity is never hidden behind a weaker one. */
    val priority get() = when (cls) { SetupClass.STRONG -> 3; SetupClass.CONFIRMED -> 2; SetupClass.EARLY -> 1; SetupClass.INVALID -> 0 } * 10.0 + strength
}

/** What the candles say about the crowd, as counts. A reading of behaviour, not of intention. */
class MarketMood(val state: String, /** Failed breaks of the 10-candle extreme in the last 10 candles. */ val traps: Int, /** Candles with a body under 30% of the range among the last 3. */ val dojis: Int,
                 /** +1 buying climax, -1 selling climax, 0 none: a candle of 2 ATR or more with volume 2 deviations above its mean (range alone when there is no volume). */ val climax: Int,
                 /** Bodies shrinking for 3 candles inside a run of 5 or more: late chasers. */ val chasing: Boolean, val note: String)

object SupremeScan {
    const val VOL_Z = 2.5; const val TRAP_COUNT = 2
    private fun c01(x: Double) = if (x.isNaN()) 0.0 else x.coerceIn(0.0, 1.0)
    private fun n(x: Double, d: Int = 2) = TonyFmt.n(x, d)
    private fun px(x: Double) = TonyFmt.px(x)

    /** Z-score of the last candle's volume against the 50 before it; NaN when there is no volume. */
    fun volumeZ(cs: List<Candle>): Double { val i = cs.size - 1; if (i < 51) return Double.NaN; var s = 0.0; var q = 0.0
        for (k in i - 50 until i) s += cs[k].volume; val m = s / 50; if (!(m > 0)) return Double.NaN
        for (k in i - 50 until i) q += (cs[k].volume - m) * (cs[k].volume - m); val sd = sqrt(q / 50); return if (sd > 0) (cs[i].volume - m) / sd else Double.NaN }

    fun mood(cs: List<Candle>, f: TonyFrame): MarketMood { val i = cs.size - 1; val a = f.atr
        var traps = 0
        for (k in max(11, i - 9)..i) { var hh = -Double.MAX_VALUE; var ll = Double.MAX_VALUE; for (j in k - 10 until k) { hh = max(hh, cs[j].high); ll = min(ll, cs[j].low) }
            if ((cs[k].high > hh && cs[k].close < hh) || (cs[k].low < ll && cs[k].close > ll)) traps++ }
        var dojis = 0; for (k in max(0, i - 2)..i) { val rg = cs[k].high - cs[k].low; if (rg > 0 && abs(cs[k].close - cs[k].open) < 0.3 * rg) dojis++ }
        val z = volumeZ(cs); val big = f.range >= 2.0 && (z.isNaN() || z >= 2.0)
        val climax = if (big && f.body > 0.8) 1 else if (big && f.body < -0.8) -1 else 0
        val b0 = abs(cs[i].close - cs[i].open); val b1 = abs(cs[i - 1].close - cs[i - 1].open); val b2 = abs(cs[i - 2].close - cs[i - 2].open)
        val chasing = abs(f.run) >= 5 && b0 < b1 && b1 < b2
        val state = when { climax > 0 -> "EUFORIA"; climax < 0 -> "PÂNICO"; traps >= TRAP_COUNT -> "ARMADILHAS"; chasing -> "PERSEGUIÇÃO"; dojis >= 2 -> "INDECISÃO"; else -> "EQUILÍBRIO" }
        val note = when (state) { "EUFORIA" -> "candle de ${n(f.range, 1)} ATR de alta" + (if (z.isNaN()) "" else " com volume ${n(z, 1)} desvios acima da média") + ": quem compra aqui compra de quem está saindo"
            "PÂNICO" -> "candle de ${n(f.range, 1)} ATR de baixa" + (if (z.isNaN()) "" else " com volume ${n(z, 1)} desvios acima da média") + ": venda forçada costuma devolver parte"
            "ARMADILHAS" -> "$traps rompimentos falharam nos últimos 10 candles: o mercado está punindo quem rompe"
            "PERSEGUIÇÃO" -> "sequência de ${abs(f.run)} candles com corpos diminuindo: quem entra agora entra atrasado"
            "INDECISÃO" -> "$dojis dos 3 últimos candles sem corpo: ninguém no comando"; else -> "sem sinal de extremo de comportamento nos últimos candles" }
        return MarketMood(state, traps, dojis, climax, chasing, note) }

    /**
     * Runs the eleven detectors on the last candle of [cs] and classifies what they found. [f] is Tony's frame of the same candle,
     * [cons] his consensus (may be unavailable), [mood] the crowd reading, [spreadBad] = the spread is above the instrument's limit.
     * Sorted by [SupremeSetup.priority], best first.
     */
    fun scan(cs: List<Candle>, f: TonyFrame, cons: TonyConsensus, mood: MarketMood, spreadBad: Boolean = false): List<SupremeSetup> {
        val i = cs.size - 1; if (i < 60 || !(f.atr > 0)) return emptyList()
        val a = f.atr; val c = f.price; val out = ArrayList<SupremeSetup>(4); val hasVol = !f.relVol.isNaN(); val z = volumeZ(cs)
        fun add(kind: SetupKind, d: Int, strength: Double, level: Double, note: String) { out += classify(kind, d, c01(strength), level, note, f, cons, mood, spreadBad) }
        for (d in intArrayOf(1, -1)) {
            val ext = if (d > 0) f.hi20 else f.lo20; val opp = if (d > 0) f.lo20 else f.hi20
            val wickFor = if (d > 0) f.wickDown else f.wickUp; val wickAgainst = if (d > 0) f.wickUp else f.wickDown
            val pull = if (d > 0) f.low3 else f.high3; val prevExt = if (d > 0) f.prevHigh else f.prevLow; val far = if (d > 0) f.low else f.high
            val b0 = (cs[i].close - cs[i].open) * d; val b1 = (cs[i - 1].close - cs[i - 1].open) * d
            // 1. early entry
            if (f.momentum == TonyMomentum.EARLY && f.mDir == d && f.ran(d) <= 1.0 && f.body * d >= 0.25 && f.structure != -d)
                add(SetupKind.EARLY_ENTRY, d, c01(f.accel * d / 0.3) * 0.5 + c01(1 - f.ran(d) / 1.5) * 0.5, if (d > 0) min(cs[i].low, cs[i - 1].low) else max(cs[i].high, cs[i - 1].high), "aceleração de ${n(f.accel * d)} ATR por candle com só ${n(f.ran(d), 1)} ATR andado")
            // 2. momentum acceleration
            if (f.speed * d >= 0.20 && f.accel * d >= 0.15 && b0 > 0 && b0 > abs(b1))
                add(SetupKind.ACCELERATION, d, c01(f.accel * d / 0.4) * 0.5 + c01(f.speed * d / 0.5) * 0.5, pull, "velocidade ${n(f.speed * d)} e aceleração ${n(f.accel * d)} ATR por candle, corpo crescendo")
            // 3. breakout
            if (!ext.isNaN() && (c - ext) * d > 0.1 * a && wickAgainst <= 0.4 && (!hasVol || f.relVol >= 1.3))
                add(SetupKind.BREAKOUT, d, c01((c - ext) * d / a / 0.5) * 0.5 + (if (hasVol) c01(f.relVol / 2) * 0.5 else 0.25), ext, "fechamento ${n((c - ext) * d / a, 1)} ATR além de ${px(ext)}" + (if (hasVol) ", volume ${n(f.relVol, 1)}× a média" else ""))
            // 4. pullback
            if ((f.ema9 - f.ema21) * d > 0 && (f.ema21 - f.ema50) * d > 0 && (pull - f.ema9) * d <= 0.1 * a && (pull - f.ema21) * d >= -0.3 * a && (c - f.ema9) * d > 0 && (c - prevExt) * d > 0 && b0 > 0)
                add(SetupKind.PULLBACK, d, c01((c - prevExt) * d / a / 0.3) * 0.5 + c01(f.er30 / 0.5) * 0.5, pull, "recuo até ${px(pull)} entre a EMA 9 e a EMA 21 e fechamento de volta a favor")
            // 5. reversal
            val pivot = if (d > 0) f.swingHigh else f.swingLow
            if ((f.momentum == TonyMomentum.REVERSAL && f.mDir == d) || (!pivot.isNaN() && (c - pivot) * d > 0 && f.slope30 * d <= -0.04 && b0 > 0))
                add(SetupKind.REVERSAL, d, c01(abs(f.speed) / 0.4), pull, if (f.momentum == TonyMomentum.REVERSAL && f.mDir == d) "velocidade virou de ${n(f.prevSpeed)} para ${n(f.speed)} ATR por candle" else "fechamento além do pivô ${px(pivot)} contra a inclinação de 30 candles")
            // 6. micro trend
            run { var ok = true; for (k in i - 3..i) { val cur = if (d > 0) cs[k].low else cs[k].high; val prev = if (d > 0) cs[k - 1].low else cs[k - 1].high; if ((cur - prev) * d <= 0) ok = false }
                if (ok && f.slope8 * d >= 0.08) { var above = true; var e = cs[i - 60].close; for (k in i - 59..i) { e += 0.2 * (cs[k].close - e); if (k >= i - 3 && (cs[k].close - e) * d <= 0) above = false }
                    if (above) add(SetupKind.MICRO_TREND, d, c01(f.slope8 * d / 0.25), if (d > 0) cs[i - 1].low else cs[i - 1].high, "4 ${if (d > 0) "mínimas mais altas" else "máximas mais baixas"} seguidas, inclinação de ${n(f.slope8 * d)} ATR por candle") } }
            // 7. volatility expansion
            run { var hh = -Double.MAX_VALUE; var ll = Double.MAX_VALUE; for (k in i - 12 until i) { hh = max(hh, cs[k].high); ll = min(ll, cs[k].low) }
                val rg = cs[i].high - cs[i].low; val tip = if (rg > 0) (if (d > 0) (cs[i].high - c) else (c - cs[i].low)) / rg else 1.0
                if (hh - ll <= 3.5 * a && f.range >= 1.5 && f.body * d >= 0.8 && tip <= 1.0 / 3)
                    add(SetupKind.VOL_EXPANSION, d, c01(f.range / 3) * 0.6 + c01(1 - (hh - ll) / a / 3.5) * 0.4, (cs[i].high + cs[i].low) / 2, "candle de ${n(f.range, 1)} ATR saindo de uma faixa de ${n((hh - ll) / a, 1)} ATR") }
            // 8. volume anomaly
            if (!z.isNaN() && z >= VOL_Z && f.body * d >= 0.3 && (f.buyShare1.isNaN() || (f.buyShare1 - 0.5) * d >= 0.05))
                add(SetupKind.VOLUME_ANOMALY, d, c01(z / 5) * 0.6 + c01(f.body * d) * 0.4, far, "volume ${n(z, 1)} desvios acima da média de 50 candles" + (if (f.buyShare1.isNaN()) "" else ", ${TonyFmt.pct(f.buyShare1)} de agressão compradora"))
            // 9. price exhaustion (the setup fades a move in the direction -d)
            run { val m = -d; val ext7 = if (m > 0) f.rsi7 >= 80 else f.rsi7 <= 20
                if (f.run * m >= 4 && f.stretch9 * m >= 1.5 && ext7 && (f.accel * m <= -0.1 || (if (m > 0) f.wickUp else f.wickDown) >= 0.4))
                    add(SetupKind.EXHAUSTION, d, c01(f.stretch9 * m / 3) * 0.5 + c01((if (m > 0) f.wickUp else f.wickDown) / 0.6) * 0.5, if (m > 0) f.high3 else f.low3, "sequência de ${abs(f.run)} candles, ${n(f.stretch9 * m, 1)} ATR da EMA 9, RSI 7 em ${n(f.rsi7, 0)}") }
            // 10. failed breakout (the buy is at the low that was pierced)
            if (!opp.isNaN() && (far - opp) * d < 0 && (c - opp) * d > 0 && wickFor >= 0.4 && f.range >= 0.6)
                add(SetupKind.FAILED_BREAKOUT, d, c01(wickFor / 0.6), far, "furou ${px(opp)} e fechou de volta: pavio de ${TonyFmt.pct(wickFor)} do candle")
            // 11. liquidity sweep of the last confirmed pivot
            run { val pv = if (d > 0) f.swingLow else f.swingHigh
                if (!pv.isNaN() && (far - pv) * d <= -0.05 * a && (c - pv) * d > 0 && wickFor >= 0.35 && (!hasVol || f.relVol >= 1.2) && !(!opp.isNaN() && (far - opp) * d < 0))
                    add(SetupKind.LIQUIDITY_SWEEP, d, c01(wickFor / 0.6) * 0.6 + (if (hasVol) c01(f.relVol / 2) * 0.4 else 0.2), far, "pavio passou o pivô ${px(pv)} em ${n(abs(far - pv) / a)} ATR e o candle fechou de volta") }
        }
        out.sortByDescending { it.priority }; return out
    }

    /** The class of one detection: a count of independent checks. Nothing here is fitted; the lab reports what each class was worth. */
    fun classify(kind: SetupKind, d: Int, strength: Double, level: Double, note: String, f: TonyFrame, cons: TonyConsensus, mood: MarketMood, spreadBad: Boolean): SupremeSetup {
        val a = f.atr; val c = f.price; val against = ArrayList<String>(3); var conf = 0; var checks = 0; var invalid = false
        fun check(ok: Boolean, bad: String) { checks++; if (ok) conf++ else against += bad }
        // hard invalidations
        if ((c - level) * d <= 0) { invalid = true; against += "preço já além da invalidação ${px(level)}" }
        if ((c - level) * d > 2.5 * a) { invalid = true; against += "invalidação a ${n((c - level) * d / a, 1)} ATR: risco grande demais para um scalp" }
        if (f.quality < 0.5) { invalid = true; against += "qualidade dos dados em ${TonyFmt.pct(f.quality)}" }
        if (spreadBad) { invalid = true; against += "spread acima do limite do ativo" }
        if (kind.withMove) {
            if (f.regime == TonyRegime.INSTAVEL) { invalid = true; against += "regime instável" }
            if (f.mDir == -d && f.momentum == TonyMomentum.REVERSAL) { invalid = true; against += "momentum virou contra" }
            if (f.mDir == d && f.momentum == TonyMomentum.EXHAUSTION) { invalid = true; against += "momentum esgotando" }
        } else if (f.mDir == -d && f.momentum == TonyMomentum.STRONG && kind != SetupKind.EXHAUSTION) { invalid = true; against += "contra momentum forte" }
        // independent checks
        if (kind.withMove) check(f.mDir == d, "momentum não está a favor") else check(!(f.mDir == -d && f.momentum == TonyMomentum.STRONG), "momentum forte contra")
        check(f.structure == d || (!kind.withMove && f.regime.range), if (f.structure == -d) "estrutura de topos e fundos contrária" else "estrutura sem direção")
        check(f.regimeDir == d || (!kind.withMove && f.regime.range), if (f.regimeDir == -d) "regime contrário (${f.regime.label.lowercase()})" else "regime sem direção (${f.regime.label.lowercase()})")
        val pr = f.pressure(d); if (!pr.isNaN()) check(pr >= 0.03, "agressão de 5 candles não confirma (${TonyFmt.pct(f.buyShare5)} de compra)")
        if (!f.relVol.isNaN()) check(f.relVol >= 1.2, "volume de ${n(f.relVol, 1)}× a média")
        if (cons.available) check(cons.dir == d, if (cons.dir == -d) "convergência das salas no lado oposto" else "salas sem convergência")
        val ob = f.obstacle(d); check(ob.isNaN() || abs(ob - c) >= a, "nível a ${n(abs(ob - c) / a, 1)} ATR no caminho")
        // the crowd reading weighs on the kinds it speaks about
        if (mood.traps >= TRAP_COUNT && kind == SetupKind.BREAKOUT) against += "${mood.traps} rompimentos falharam nos últimos 10 candles"
        if (mood.chasing && kind.withMove && f.run * d > 0) against += "corpos diminuindo na sequência: entrada atrasada"
        if (mood.climax == d && kind.withMove) against += "candle de clímax a favor: risco de devolução"
        val cls = when { invalid -> SetupClass.INVALID
            f.closed && conf >= 4 && against.size <= 1 && conf * 3 >= checks * 2 -> SetupClass.STRONG
            f.closed && conf >= 3 -> SetupClass.CONFIRMED
            else -> SetupClass.EARLY }
        return SupremeSetup(kind, d, cls, strength, level, note, conf, checks, against, f.time)
    }
}
