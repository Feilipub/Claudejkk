package btc.overlay

import btc.engine.Broker
import btc.engine.BrokerPosition
import btc.engine.BrokerSnapshot
import btc.engine.Feedback
import btc.engine.Instrument
import btc.engine.OrderRequest
import btc.engine.OrderResult
import btc.engine.OrderState
import btc.engine.ScreenState
import btc.engine.Venue
import kotlin.math.abs

/**
 * Sends an order by tapping MetaTrader's one-click BUY/SELL button, found in a frame read at
 * that very moment (never a stored coordinate). It taps once, then only reads: if the platform
 * does not show the result, the answer is DESCONHECIDO and nothing is tapped again.
 * It cannot close positions or set stops on the platform, so it is limited to the Copiloto mode.
 */
class ScreenBroker(private val venueOf: () -> Venue, private val fresh: () -> ScreenState?) : Broker {
    override val venue get() = venueOf()
    override val canClose get() = false
    /** Position inferred from the platform's own "done" feedback when the chart does not list positions. */
    @Volatile private var believed: BrokerPosition? = null
    fun forget() { believed = null }

    override fun snapshot(inst: Instrument): BrokerSnapshot? {
        val s = fresh() ?: return null
        val seen = s.position?.takeIf { it.symbol == inst.symbol }
        if (seen == null && s.positionVisible) believed = null
        return BrokerSnapshot(s.platform, s.platform?.let { venue.label }, s.symbolText, s.timeframe, s.quote, seen ?: believed, 0, s.confident, s.issues, s.time)
    }

    override fun open(req: OrderRequest): OrderResult {
        val acc = RobotHub.accessibility ?: return OrderResult(OrderState.RECUSADA, message = "serviço de acessibilidade desligado")
        val s = fresh() ?: return OrderResult(OrderState.RECUSADA, message = "tela do MetaTrader não está visível")
        if (!s.confident) return OrderResult(OrderState.RECUSADA, message = "leitura incerta: " + s.issues.joinToString())
        if (s.instrument != req.instrument || s.timeframe != "M1") return OrderResult(OrderState.RECUSADA, message = "a tela não mostra ${req.instrument.symbol} em M1")
        if (s.lots.isNaN() || abs(s.lots - req.lots) > 1e-9) return OrderResult(OrderState.RECUSADA, message = "o lote na tela (${s.lots}) é diferente do planejado (${req.lots}): ajuste o volume no MetaTrader")
        val box = (if (req.dir > 0) s.buyButton else s.sellButton) ?: return OrderResult(OrderState.RECUSADA, message = "botão não identificado")
        if (!acc.tap(box)) return OrderResult(OrderState.RECUSADA, message = "o toque não foi executado pelo Android")
        // one tap was sent; from here on we only read
        repeat(8) {
            Thread.sleep(500)
            val after = fresh() ?: return@repeat
            if (after.feedback == Feedback.RECUSADA) return OrderResult(OrderState.RECUSADA, message = after.feedbackText ?: "recusada pela plataforma")
            val p = after.position?.takeIf { it.symbol == req.instrument.symbol && it.dir == req.dir }
            if (p != null) { believed = p; return OrderResult(OrderState.EXECUTADA, if (p.entryPrice.isNaN()) (if (req.dir > 0) s.ask else s.bid) else p.entryPrice) }
            if (after.feedback == Feedback.EXECUTADA) {
                val px = if (req.dir > 0) s.ask else s.bid
                believed = BrokerPosition(req.instrument.symbol, req.dir, req.lots, px); return OrderResult(OrderState.EXECUTADA, px, after.feedbackText ?: "")
            }
        }
        return OrderResult(OrderState.DESCONHECIDO, message = "a plataforma não mostrou o resultado da ordem")
    }

    override fun close(inst: Instrument) = OrderResult(OrderState.RECUSADA, message = "feche a posição manualmente no MetaTrader")
    override fun cancelPending() = false
}
