package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * CALCULATED EXIT of the rooms: instead of only waiting for the target, the stop or the clock, the open operation is read against
 * indicators on every update and closed when they say the move is over. Which rules are on is chosen by the lab ([RoomExitStats]).
 * [giveArm]/[giveBack] and [cutShare] are in ATR of the entry and in share of the stop distance; 0 switches a rule off.
 */
data class RoomExitConfig(val momentum: Boolean = false, val giveArm: Double = 0.0, val giveBack: Double = 0.0, val cutShare: Double = 0.0, val band: Boolean = false, val stall: Boolean = false) {
    val any get() = momentum || giveArm > 0 || cutShare > 0 || band || stall
    fun save() = listOf(momentum, giveArm, giveBack, cutShare, band, stall).joinToString(";")
    companion object { val OFF = RoomExitConfig()
        fun parse(s: String): RoomExitConfig? = runCatching { val p = s.split(';'); RoomExitConfig(p[0].toBoolean(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toBoolean(), p[5].toBoolean()) }.getOrNull() }
}

/** What the indicators say about the open operation right now. */
class RoomExitView(/** Non-empty = leave now, and this is why. */ val exit: String, /** "ALVO_CALC", "MOMENTO", "DEVOLUCAO", "CORTE", "PARADO" or "". */ val kind: String,
                   /** Where the indicators put the exit: the nearer of the fixed target and the band; NaN = not available. */ val calcTarget: Double,
                   /** Seconds until [calcTarget] at the present speed, capped by the clock; -1 = moving away or stopped. */ val etaSec: Int,
                   /** -1..+1: indicators against / for the operation. */ val pressure: Double, val note: String, /** Price at which the giveback rule fires; NaN = not armed. */ val trail: Double)

object RoomExit {
    const val MIN_BARS = 24
    /** Chosen by RoomExitLab on the selection period (docs/room-exit-lab.md): the calculated target at the band and the giveback lock. The momentum and early-cut rules made the result worse and stay off. */
    val SHIPPED = RoomExitConfig(momentum = false, giveArm = 0.4, giveBack = 0.2, cutShare = 0.0, band = true, stall = false)
    const val MEASURED = "Saída calculada, medida em 180 dias de BTCUSDT M1 (teste nos últimos 60): de −3,59 para −3,12 por operação depois do custo, acerto de 39% para 42%, duração média de 2,1 para 1,6 min. Melhora, mas as salas continuam sem pagar o custo."
    /** [closed]: closed M1 candles, oldest first. [peak]: best favourable distance in price since the entry. [hiFav]: best favourable price since the last update (for the calculated target). */
    fun read(closed: List<Candle>, op: RoomOp, price: Double, now: Long, peak: Double, cfg: RoomExitConfig, hiFav: Double = price): RoomExitView? {
        val n = closed.size; if (n < MIN_BARS || price.isNaN()) return null; val d = op.dir
        val a = if (op.atr.isNaN() || op.atr <= 0) return null else op.atr
        var e3 = closed[n - MIN_BARS].close; var e9 = e3; var e3p = e3; val k3 = 0.5; val k9 = 0.2
        var g = 0.0; var l = 0.0
        for (i in n - MIN_BARS + 1 until n) { val c = closed[i].close; e3p = e3; e3 += k3 * (c - e3); e9 += k9 * (c - e9); val x = c - closed[i - 1].close; g = (g * 6 + max(x, 0.0)) / 7; l = (l * 6 + max(-x, 0.0)) / 7 }
        val rsi = if (g + l == 0.0) 50.0 else 100 * g / (g + l)
        var s = 0.0; for (i in n - 20 until n) s += closed[i].close; val m = s / 20; var q = 0.0; for (i in n - 20 until n) q += (closed[i].close - m) * (closed[i].close - m); val sd = sqrt(q / 20)
        val band = m + d * 2 * sd; val last = closed[n - 1]; val slope = (e3 - e3p) * d / a
        val fav = (price - op.entry) * d; val stopDist = if (op.stop.isNaN()) a else abs(op.entry - op.stop)
        // ---- where: the nearer of the fixed target and the band, never closer than 0.4 ATR from the entry ----
        val cands = ArrayList<Double>(2); if (!op.target.isNaN()) cands += op.target; if ((band - op.entry) * d >= 0.4 * a) cands += band
        val calc = if (cands.isEmpty()) Double.NaN else if (d > 0) cands.min() else cands.max()
        val left = ((op.end - now) / 1000).toInt().coerceAtLeast(0)
        val dist = if (calc.isNaN()) Double.NaN else (calc - price) * d
        val eta = if (dist.isNaN()) -1 else if (dist <= 0) 0 else if (slope <= 0.02) -1 else min(left, (dist / (slope * a) * 60).toInt())
        val pressure = ((if ((price - e9) * d > 0) 0.35 else -0.35) + (slope * 2).coerceIn(-0.35, 0.35) + ((rsi - 50) * d / 50 * 0.3)).coerceIn(-1.0, 1.0)
        val trail = if (cfg.giveArm > 0 && peak >= cfg.giveArm * a) op.entry + d * (peak - cfg.giveBack * a) else Double.NaN
        val afterEntry = last.openTime + 60_000 > op.start          // the last closed candle ended after the entry: it is news for this operation
        var why = ""; var kind = ""
        fun n1(x: Double) = String.format(java.util.Locale("pt", "BR"), "%.1f", x)
        if (cfg.band && !calc.isNaN() && calc != op.target && (hiFav - calc) * d >= 0) { kind = "ALVO_CALC"; why = "ALVO CALCULADO atingido: banda de 2 desvios da média de 20" }
        else if (!trail.isNaN() && (price - trail) * d <= 0) { kind = "DEVOLUCAO"; why = "devolveu ${n1(cfg.giveBack)} ATR depois de andar ${n1(peak / a)} ATR a favor: lucro protegido" }
        else if (cfg.cutShare > 0 && fav <= -cfg.cutShare * stopDist && (if (d > 0) rsi < 40 else rsi > 60) && (price - e9) * d < 0) { kind = "CORTE"; why = "corte antes do stop: ${n1(-fav / stopDist * 100)}% do caminho até o stop com RSI e média contra" }
        else if (cfg.momentum && afterEntry && (last.close - last.open) * d <= -0.5 * a && (last.close - e9) * d < 0 && slope < 0) { kind = "MOMENTO"; why = "momento virou: candle de ${n1(abs(last.close - last.open) / a)} ATR contra, abaixo da média".replace("abaixo", if (d > 0) "abaixo" else "acima") }
        else if (cfg.stall && now - op.start >= (op.end - op.start) / 2 && abs(fav) < 0.15 * a && peak < 0.3 * a) { kind = "PARADO"; why = "metade do tempo e o preço não andou" }
        val note = (if (pressure >= 0.3) "indicadores a favor" else if (pressure <= -0.3) "indicadores CONTRA" else "indicadores neutros") + " · RSI ${rsi.toInt()}"
        return RoomExitView(why, kind, calc, eta, pressure, note, trail)
    }
}
