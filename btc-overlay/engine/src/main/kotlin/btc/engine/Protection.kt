package btc.engine

import kotlin.math.floor
import kotlin.math.min

/**
 * Mandatory risk limits. There are no defaults on purpose: until the user fills every field the
 * robot cannot send an order in any execution mode ([CapitalProtection.blocks] says so).
 * Money values are in the account currency; prices in the instrument's price units.
 */
data class RiskLimits(
    val maxRiskPerTrade: Double, val maxDailyLoss: Double, val maxTradesPerDay: Int, val maxConsecutiveLosses: Int,
    /** Largest total position, in lots. */
    val maxExposureLots: Double,
    val maxSpread: Double, val maxSlippage: Double,
    val minSecondsBetweenTrades: Int,
    /** UTC hours in which entries are allowed. */
    val allowedHoursUtc: Set<Int>,
    /** Data older than this blocks entries. */
    val staleMs: Long,
) {
    fun problems(): List<String> = buildList {
        if (maxRiskPerTrade <= 0) add("risco máximo por operação")
        if (maxDailyLoss <= 0) add("perda diária máxima")
        if (maxTradesPerDay <= 0) add("número máximo de operações")
        if (maxConsecutiveLosses <= 0) add("perdas consecutivas máximas")
        if (maxExposureLots <= 0) add("exposição máxima")
        if (maxSpread <= 0) add("spread máximo")
        if (maxSlippage < 0) add("slippage máximo")
        if (minSecondsBetweenTrades < 0) add("tempo mínimo entre operações")
        if (allowedHoursUtc.isEmpty()) add("horários permitidos")
        if (staleMs <= 0) add("limite de dados atrasados")
    }
}

/** Persistent counters of the protection engine (one per account, shared by all instruments). */
data class ProtectionState(
    val day: Long = -1, val dayPnl: Double = 0.0, val dayTrades: Int = 0, val consecutiveLosses: Int = 0,
    val lastTradeAt: Long = 0, val lastLots: Double = 0.0, val lastWasLoss: Boolean = false,
    val emergency: Boolean = false,
    /** Non-null = safe state: something essential was lost (connection, screen permission, consistency). */
    val safeReason: String? = null,
)

/**
 * CAPITAL PROTECTION ENGINE. Pure and deterministic: every method takes the time explicitly.
 * It never raises the size after a loss and has no martingale of any kind: the size comes only
 * from the fixed risk per trade and the technical stop distance, and after a loss it is
 * additionally capped at the previous size.
 */
class CapitalProtection(var limits: RiskLimits?, state: ProtectionState = ProtectionState()) {
    var state = state; private set
    private val log = ArrayList<String>()
    /** Audit trail (kept through an emergency stop). */
    fun log(): List<String> = log
    private fun note(now: Long, s: String) { log += "$now $s"; if (log.size > 500) log.removeAt(0) }

    private fun roll(now: Long) { val d = now / 86_400_000; if (d != state.day) state = state.copy(day = d, dayPnl = 0.0, dayTrades = 0) }

    /** Every reason that forbids a NEW entry right now. Empty list = allowed. Closing a position is never blocked here. */
    fun blocks(now: Long, inst: Instrument, spread: Double, dataAgeMs: Long, exposureLots: Double): List<String> {
        roll(now); val l = limits; val out = ArrayList<String>()
        if (state.emergency) out += "PARADA DE EMERGÊNCIA ativa"
        state.safeReason?.let { out += "estado seguro: $it" }
        if (l == null) { out += "limites de risco não configurados"; return out }
        l.problems().let { if (it.isNotEmpty()) { out += "limites incompletos: ${it.joinToString()}"; return out } }
        if (dataAgeMs > l.staleMs) out += "dados atrasados (${dataAgeMs} ms)"
        if (spread.isNaN()) out += "spread desconhecido" else if (spread > min(l.maxSpread, inst.maxSpread)) out += "spread ${fmt(spread)} acima do máximo"
        if (state.dayPnl <= -l.maxDailyLoss) out += "perda diária máxima atingida"
        if (state.dayTrades >= l.maxTradesPerDay) out += "número máximo de operações do dia atingido"
        if (state.consecutiveLosses >= l.maxConsecutiveLosses) out += "${state.consecutiveLosses} perdas consecutivas: pausa obrigatória"
        if (exposureLots >= l.maxExposureLots) out += "exposição máxima atingida"
        if (now - state.lastTradeAt < l.minSecondsBetweenTrades * 1000L) out += "tempo mínimo entre operações"
        val hour = ((now / 3_600_000) % 24).toInt()
        if (hour !in l.allowedHoursUtc) out += "fora do horário permitido"
        if (hour in inst.blockedHoursUtc) out += "horário bloqueado para ${inst.symbol}"
        return out
    }

    /**
     * Position size in lots for a stop [stopDistance] price units away. 0 = the minimum lot would
     * already risk more than allowed (the trade must not happen).
     */
    fun size(inst: Instrument, stopDistance: Double, exposureLots: Double = 0.0): Double {
        val l = limits ?: return 0.0
        if (stopDistance <= 0 || stopDistance.isNaN()) return 0.0
        var lots = l.maxRiskPerTrade / (stopDistance * inst.contractSize)
        lots = min(lots, l.maxExposureLots - exposureLots)
        if (state.lastWasLoss && state.lastLots > 0) lots = min(lots, state.lastLots)      // never bigger after a loss
        lots = floor(lots / inst.lotStep + 1e-9) * inst.lotStep
        return if (lots + 1e-12 < inst.minLot) 0.0 else lots
    }

    fun onOpen(now: Long, lots: Double) { roll(now); state = state.copy(dayTrades = state.dayTrades + 1, lastTradeAt = now, lastLots = lots); note(now, "abriu $lots lote(s)") }

    /** [pnl] is the real result in account currency, costs included. */
    fun onClose(now: Long, pnl: Double) {
        if (pnl.isNaN()) { onCloseUnknown(now); return }
        roll(now)
        state = state.copy(dayPnl = state.dayPnl + pnl, consecutiveLosses = if (pnl < 0) state.consecutiveLosses + 1 else 0, lastWasLoss = pnl < 0, lastTradeAt = now)
        note(now, "fechou com ${fmt(pnl)}")
    }

    /** A trade closed with an unknown result: the day's result and the loss streak are left untouched (never fed with NaN, never reset). */
    fun onCloseUnknown(now: Long) { roll(now); state = state.copy(lastTradeAt = now); note(now, "fechou com resultado desconhecido") }

    /** EMERGÊNCIA / STOP ALL: blocks entries until the user clears it by hand. */
    fun emergencyStop(now: Long, why: String = "acionada pelo usuário") { state = state.copy(emergency = true); note(now, "EMERGÊNCIA: $why") }
    fun clearEmergency(now: Long) { state = state.copy(emergency = false); note(now, "emergência liberada pelo usuário") }
    /**
     * The first reason is kept: a later one never overwrites it. The only exception is [CONNECTION_LOST], the one
     * reason that clears itself, which gives way to any other so that a reconnection cannot erase a real problem.
     */
    fun enterSafeState(now: Long, reason: String) {
        val cur = state.safeReason
        if (cur == null || (cur == CONNECTION_LOST && reason != CONNECTION_LOST)) { note(now, "estado seguro: $reason"); state = state.copy(safeReason = reason) }
        else if (cur != reason) note(now, "estado seguro mantido ($cur); também: $reason")
    }
    fun leaveSafeState(now: Long) { if (state.safeReason != null) note(now, "estado seguro encerrado"); state = state.copy(safeReason = null) }
    /** The user acknowledges the consecutive-loss pause. */
    fun resetLossStreak(now: Long) { state = state.copy(consecutiveLosses = 0); note(now, "sequência de perdas zerada pelo usuário") }

    private fun fmt(x: Double) = String.format(java.util.Locale.US, "%.2f", x)

    companion object {
        /** The only safe-state reason that a reconnection may clear by itself. */
        const val CONNECTION_LOST = "conexão perdida"
        /** Set when a saved position is restored after a restart; cleared only when the platform shows that position again (or by the user). */
        const val RECOVERED = "posição restaurada após reinício: ainda NÃO confirmada no MetaTrader"
        /** An order was sent before a restart and its result was never seen: only the user can clear it (CONFERI). */
        const val UNCONFIRMED_BEFORE_RESTART = "ordem enviada antes do reinício, sem confirmação: confira o MetaTrader"
    }
}
