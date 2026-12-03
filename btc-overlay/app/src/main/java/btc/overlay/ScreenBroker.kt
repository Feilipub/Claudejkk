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
import btc.engine.ScreenText
import btc.engine.Venue
import kotlin.math.abs

/**
 * Sends an order by tapping MetaTrader's one-click BUY/SELL button, found in a frame read at
 * that very moment (never a stored coordinate). It taps once, then only reads: if the platform
 * does not show the result, the answer is DESCONHECIDO and nothing is tapped again.
 *
 * Closing ([close]) walks MetaTrader 5's own screens: Trade tab, long press on the position,
 * "Close position", "Close with profit/loss". Every step re-reads the window and presses only an
 * element identified by its text in that reading; anything unexpected stops the sequence and the
 * user is told to close by hand. It cannot place a stop on the platform: the robot's stop only
 * works while MetaTrader is in front and this app is running.
 *
 * On a real account the automatic mode is only offered after [NEED_CLOSES] closes were completed
 * and confirmed on a demo account on this very device ([closesDone]).
 */
class ScreenBroker(private val venueOf: () -> Venue, private val closesDone: () -> Int, private val onClosed: () -> Unit, private val fresh: () -> ScreenState?) : Broker {
    override val venue get() = venueOf()
    override val canClose get() = venue != Venue.REAL || closesDone() >= NEED_CLOSES
    override val cannotCloseWhy get() = "o fechamento automático ainda não foi comprovado neste aparelho: faça primeiro $NEED_CLOSES fechamentos automáticos em conta demo (feitos: ${closesDone()}). Até lá, use o Copiloto na conta real"
    private var lastCloseTry = 0L; private var closeFails = 0
    /** Position inferred from the platform's own "done" feedback when the chart does not list positions. */
    @Volatile private var believed: BrokerPosition? = null
    fun forget() { believed = null; closeFails = 0 }

    override fun snapshot(inst: Instrument): BrokerSnapshot? {
        val s = fresh() ?: return null
        val seen = s.position?.takeIf { it.symbol == inst.symbol }
        if (seen == null && s.positionVisible) believed = null
        return BrokerSnapshot(s.platform, s.platform?.let { venue.label }, s.symbolText, s.timeframe, s.quote, seen ?: believed, 0, s.confident, s.issues, s.time)
    }

    override fun open(req: OrderRequest): OrderResult {
        val acc = RobotHub.accessibility ?: return OrderResult(OrderState.RECUSADA, message = "serviço de acessibilidade desligado")
        closeFails = 0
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

    override fun close(inst: Instrument): OrderResult {
        fun no(m: String) = OrderResult(OrderState.RECUSADA, message = m)
        if (!canClose) return no("feche a posição manualmente no MetaTrader")
        val now = System.currentTimeMillis()
        if (closeFails >= MAX_FAILS) return no("o fechamento automático falhou $closeFails vezes: FECHE A POSIÇÃO MANUALMENTE no MetaTrader")
        if (now - lastCloseTry < RETRY_MS) return no("aguardando para tentar o fechamento de novo")
        lastCloseTry = now
        val r = runCatching { closeOnScreen(inst) }.getOrElse { no("erro ao fechar: ${it.message}") }
        if (r.state == OrderState.EXECUTADA) { closeFails = 0; believed = null; if (r.message.startsWith("confirmada")) onClosed() } else closeFails++        // only the platform's own confirmation counts toward the demo requirement
        return r
    }

    /** Texts of the MetaTrader window right now; null when it is not in front or a password field is on screen. */
    private fun look(acc: RobotAccessibilityService): List<ScreenText>? = acc.texts()?.second?.takeIf { l -> l.none { it.text == "password" } }

    private fun closeOnScreen(inst: Instrument): OrderResult {
        fun no(m: String) = OrderResult(OrderState.RECUSADA, message = "$m: feche manualmente no MetaTrader")
        val acc = RobotHub.accessibility ?: return no("serviço de acessibilidade desligado")
        val start = fresh()
        val want = (start?.position?.takeIf { it.symbol == inst.symbol } ?: believed)?.dir ?: 0
        val px = start?.let { if (want > 0) it.bid else it.ask } ?: Double.NaN
        var items = look(acc) ?: return no("o MetaTrader não está na frente")
        var rows = positionRows(items, inst)
        if (rows.isEmpty()) {                                   // not on the Trade tab: go there by its label
            val nav = only(items, tradeTab, bottom = true) ?: return no("aba Negociação não identificada")
            if (!acc.press(nav.box, false)) return no("o toque na aba Negociação não foi executado")
            Thread.sleep(900)
            items = look(acc) ?: return no("o MetaTrader saiu da frente")
            rows = positionRows(items, inst)
        }
        if (rows.isEmpty()) return leave(acc, no("posição de ${inst.symbol} não encontrada na aba Negociação"))
        if (rows.size > 1) return leave(acc, no("há ${rows.size} posições de ${inst.symbol}: o robô só fecha quando existe exatamente uma"))
        val row = rows[0]
        if (want != 0 && row.second != want) return leave(acc, no("a posição na tela é ${if (row.second > 0) "compra" else "venda"}, diferente da registrada"))
        if (!acc.press(row.first.box, true)) return leave(acc, no("o toque longo na posição não foi executado"))
        Thread.sleep(800)
        items = look(acc) ?: return no("o MetaTrader saiu da frente")
        val menu = only(items, closeItem)
        if (menu == null) { acc.back(); return leave(acc, no("opção “Fechar posição” não identificada")) }
        if (!acc.press(menu.box, false)) { acc.back(); return leave(acc, no("o toque em “Fechar posição” não foi executado")) }
        Thread.sleep(1000)
        items = look(acc) ?: return no("o MetaTrader saiu da frente")
        val confirm = only(items, closeWith)
        if (confirm == null || items.none { inst.matches(it.text.substringBefore(',').trim()) || it.text.uppercase().contains(inst.symbol.take(6)) }) {
            acc.back(); return leave(acc, no("botão “Fechar com lucro/prejuízo” de ${inst.symbol} não identificado")) }
        if (!acc.press(confirm.box, false)) { acc.back(); return leave(acc, no("o toque de confirmação não foi executado")) }
        // the closing tap was sent once; from here on we only read
        var result: OrderResult? = null; var empty = 0
        for (k in 0 until 10) {
            Thread.sleep(500)
            val after = look(acc) ?: continue
            val bad = after.firstOrNull { badRx.containsMatchIn(it.text) }
            if (bad != null) { result = OrderResult(OrderState.RECUSADA, message = "a plataforma recusou o fechamento (${bad.text}): feche manualmente no MetaTrader"); break }
            val listed = only(after, tradeTab, bottom = true) != null && after.none { closeWith.containsMatchIn(it.text) }
            val said = after.any { okRx.containsMatchIn(it.text) }
            empty = if (listed && positionRows(after, inst).isEmpty()) empty + 1 else 0
            // the platform's own "done", or the position missing from the list in three readings in a row (one empty reading can be a list still loading)
            if (said || empty >= 3) { result = OrderResult(OrderState.EXECUTADA, px, (if (said) "confirmada pela plataforma" else "posição sumiu da lista") + " (preço aproximado pela cotação)"); break }
        }
        return leave(acc, result ?: OrderResult(OrderState.DESCONHECIDO, message = "a plataforma não mostrou o resultado do fechamento"))
    }

    /** Back to the chart, by the tab's label; one BACK first when a result screen hides the tabs. Never changes [r]. */
    private fun leave(acc: RobotAccessibilityService, r: OrderResult): OrderResult {
        runCatching {
            var items = look(acc) ?: return r
            var tab = only(items, chartTab, bottom = true)
            if (tab == null && only(items, tradeTab, bottom = true) == null) { acc.back(); Thread.sleep(700); items = look(acc) ?: return r; tab = only(items, chartTab, bottom = true) }
            if (tab != null) { acc.press(tab.box, false); Thread.sleep(900) }
        }
        return r
    }

    /** The single element whose whole text matches [rx]; null when there is none or more than one. */
    private fun only(items: List<ScreenText>, rx: Regex, bottom: Boolean = false): ScreenText? {
        val floor = (items.maxOfOrNull { it.box.b } ?: 0) * 0.8
        return items.filter { rx.matches(it.text.trim()) && (!bottom || it.box.cy >= floor) }.singleOrNull()
    }

    /** Position lines of [inst] ("BTCUSDm, buy 0.01", or symbol and side in neighbouring texts of the same line) with their side. */
    private fun positionRows(items: List<ScreenText>, inst: Instrument): List<Pair<ScreenText, Int>> = items.mapNotNull { t ->
        val m = sideRx.find(t.text) ?: return@mapNotNull null
        val head = t.text.substring(0, m.range.first).trim().trimEnd(',').trim()
        val sym = if (head.isNotEmpty()) inst.matches(head)
            else items.any { o -> o !== t && o.box.r <= t.box.l + 4 && o.box.cy in t.box.t..t.box.b && inst.matches(o.text.trim().trimEnd(',')) }
        if (!sym) null else t to (if (m.groupValues[1].lowercase().let { it.startsWith("b") || it.startsWith("c") || it.startsWith("a") }) 1 else -1)
    }

    override fun cancelPending() = false

    companion object {
        const val NEED_CLOSES = 3; private const val MAX_FAILS = 3; private const val RETRY_MS = 15_000L
        private val sideRx = Regex("(?i)\\b(buy|sell|compra|venda|acquisto|vendita)\\s+[0-9]+[.,][0-9]+")
        private val tradeTab = Regex("(?i)(trade|negocia[çc][ãa]o|negociar|negocia[çc][õo]es|trading)")
        private val chartTab = Regex("(?i)(charts?|gr[áa]ficos?|grafici)")
        private val closeItem = Regex("(?i)(close position|fechar (a )?posi[çc][ãa]o|encerrar posi[çc][ãa]o|chiudi posizione)")
        private val closeWith = Regex("(?i)(close with (profit|loss)|fechar com (lucro|perda|preju[íi]zo)|chiudi con (profitto|perdita)).*")
        private val okRx = Regex("(?i)\\b(done|conclu[íi]do|executad[oa]|eseguito)\\b")
        private val badRx = Regex("(?i)(requote|off quotes|market (is )?closed|mercado fechado|trade (is )?disabled|rejected|rejeitad[oa]|recusad[oa]|sem conex[ãa]o|no connection|timeout)")
    }
}
