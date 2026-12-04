package btc.overlay

import btc.engine.Broker
import btc.engine.BrokerPosition
import btc.engine.BrokerSnapshot
import btc.engine.Feedback
import btc.engine.Instrument
import btc.engine.OrderRequest
import btc.engine.OrderResult
import btc.engine.OrderState
import btc.engine.ScreenReader
import btc.engine.ScreenState
import btc.engine.ScreenText
import btc.engine.Venue
import kotlin.math.abs

/**
 * Sends an order by tapping MetaTrader's one-click BUY/SELL button, found in a frame read at
 * that very moment (never a stored coordinate). It taps once, then only reads: if the platform
 * does not show the result (or only says "timeout" / "no connection"), the answer is DESCONHECIDO
 * and the opening tap is never repeated. It refuses to
 * tap when the reading is older than [MAX_FRAME_AGE_MS], when one of this app's own windows covers
 * the button, or when an order message is already on the screen before the tap.
 *
 * Closing ([close]) walks MetaTrader 5's own screens: Trade tab, long press on the position,
 * "Close position", "Close with profit/loss". Every step re-reads the window and presses only an
 * element identified by its text in that reading; anything unexpected stops the sequence and the
 * user is told to close by hand. A close that was not confirmed is tried again from the first step
 * (at most [MAX_FAILS] attempts, [RETRY_MS] apart), each time on a new reading. It cannot place a stop on the platform: the robot's stop only
 * works while MetaTrader is in front and this app is running.
 *
 * On a real account the automatic mode is only offered after [NEED_CLOSES] closes were completed
 * and confirmed on a demo account on this very device ([closesDone]).
 */
class ScreenBroker(private val venueOf: () -> Venue, private val closesDone: () -> Int, private val onClosed: () -> Unit, private val fresh: () -> ScreenState?) : Broker {
    override val venue get() = venueOf()
    override val canClose get() = venue != Venue.REAL || closesDone() >= NEED_CLOSES
    override val cannotCloseWhy get() = "o fechamento automático ainda não foi comprovado neste aparelho: faça primeiro $NEED_CLOSES fechamentos automáticos em conta demo (feitos: ${closesDone()}). Até lá, use o Copiloto na conta real"
    private var lastCloseTry = 0L; private var closeFails = 0; private var tapped = false
    /** Position inferred from the platform's own "done" feedback when the chart does not list positions. */
    @Volatile private var believed: BrokerPosition? = null
    /** true while [believed] rests only on a platform message: the position itself was never read on the screen. */
    @Volatile private var byMessage = false
    private var gone = 0; private var goneAt = 0L
    /** The order whose result the platform never showed, and when it was tapped: its position may still appear (the tap can land late). */
    private var asked: OrderRequest? = null; private var askedAt = 0L
    /** true once this process has read a position line on the Trade tab: only then is an empty list evidence that a position is gone. */
    private var rowRead = false
    override val positionUnverified get() = byMessage
    /** The automatic close gave up: only the user can close now. */
    val mustCloseByHand get() = closeFails >= MAX_FAILS
    fun forget() { believed = null; closeFails = 0; gone = 0; byMessage = false; asked = null }
    /**
     * After a restart: the position that was saved on disk. It is believed but flagged as never read on the screen
     * ([positionUnverified]) until a frame shows it or its line is read on the Trade tab.
     */
    fun restore(p: BrokerPosition) { believed = p; byMessage = true; gone = 0; asked = null }
    /** The user pressed FECHAR: the automatic close may try again (the retry interval still applies). */
    fun userAsked() { closeFails = 0 }

    override fun snapshot(inst: Instrument): BrokerSnapshot? {
        val s = fresh() ?: return null
        val seen = s.position?.takeIf { it.symbol == inst.symbol }
        // the position of an order that got no answer shows up after all: it is believed from now on, so one frame without its label cannot settle it as closed
        val a = asked
        if (seen != null && believed == null && a != null && a.instrument == inst && a.dir == seen.dir && s.time - askedAt < ASKED_MS) { believed = seen; byMessage = false; asked = null }
        if (seen != null) { gone = 0; if (seen.dir == believed?.dir) byMessage = false }
        else if (believed != null) {
            // "Balance/Saldo" on one frame with no parsed row proves nothing (list still loading, another screen with the same word).
            // The believed position is dropped only after GONE_READS spaced readings in a row that are positively the Trade tab
            // (its own tab bar, the account line, no close dialog) and list no position of this instrument.
            val items = RobotHub.accessibility?.let { look(it) }
            val onTrade = s.positionVisible && items != null && only(items, tradeTab, bottom = true) != null && items.none { closeWith.containsMatchIn(it.text) } && positionRows(items, inst).isEmpty()
            if (!onTrade) gone = 0 else if (s.time - goneAt >= GONE_GAP_MS) { goneAt = s.time; if (++gone >= GONE_READS) { believed = null; gone = 0 } }
        }
        return BrokerSnapshot(s.platform, s.platform?.let { venue.label }, s.symbolText, s.timeframe, s.quote, seen ?: believed, 0, s.confident, s.issues, s.time)
    }

    /** Set at once by PAUSAR / emergency, from the thread of the tap: an entry that is waiting in the robot's queue, or still checking the screen, is not sent. Closing is never blocked. */
    @Volatile var halt = false
    override fun open(req: OrderRequest): OrderResult {
        fun no(m: String) = OrderResult(OrderState.RECUSADA, message = m)
        if (halt) return no("robô parado pelo usuário: a ordem não foi enviada")
        val acc = RobotHub.accessibility ?: return no("serviço de acessibilidade desligado")
        closeFails = 0
        val s = fresh() ?: return OrderResult(OrderState.RECUSADA, message = "tela do MetaTrader não está visível")
        if (!s.confident) return OrderResult(OrderState.RECUSADA, message = "leitura incerta: " + s.issues.joinToString())
        if (s.instrument != req.instrument || s.timeframe != "M1") return OrderResult(OrderState.RECUSADA, message = "a tela não mostra ${req.instrument.symbol} em M1")
        if (s.lots.isNaN() || abs(s.lots - req.lots) > 1e-9) return OrderResult(OrderState.RECUSADA, message = "o lote na tela (${s.lots}) é diferente do planejado (${req.lots}): ajuste o volume no MetaTrader")
        // a "done"/"rejected" text already on the screen would be taken for the answer to this order: wait until it is gone
        if (s.feedback != Feedback.NENHUM) return no("já há uma mensagem de ordem na tela (${s.feedbackText ?: "?"}): a ordem não foi enviada")
        val box = (if (req.dir > 0) s.buyButton else s.sellButton) ?: return no("botão não identificado")
        // refuse rather than guess: the button must come from a reading of this moment and must not be under one of our own windows
        val age = System.currentTimeMillis() - RobotHub.screenDataAt
        if (age > MAX_FRAME_AGE_MS) return no("a leitura da tela tem $age ms: velha demais para tocar com segurança")
        if ((listOfNotNull(RobotHub.panelBox) + RobotHub.overlayBoxes).any { it.intersects(box) }) return no("o painel do BTC Signal está por cima do botão do MetaTrader: afaste o painel")
        gone = 0; byMessage = false; asked = null
        // the element itself is pressed (node action) when the platform exposes it; the gesture is only the fallback
        if (halt) return no("robô parado pelo usuário: a ordem não foi enviada")
        if (!acc.press(box, false, strict = true)) return no("o toque não foi executado pelo Android")
        // one tap was sent; from here on we only read
        repeat(8) {
            Thread.sleep(500)
            val after = fresh() ?: return@repeat
            // "timeout" / "no connection" is not a refusal: the order may have reached the server. Unknown, so the robot stops and never sends again by itself
            if (after.feedback == Feedback.RECUSADA && ScreenReader.outcomeUnknown(after.feedbackText)) { asked = req; askedAt = System.currentTimeMillis(); return OrderResult(OrderState.DESCONHECIDO, message = "a plataforma respondeu “${after.feedbackText}”: não se sabe se a ordem entrou") }
            if (after.feedback == Feedback.RECUSADA) return OrderResult(OrderState.RECUSADA, message = after.feedbackText ?: "recusada pela plataforma")
            val p = after.position?.takeIf { it.symbol == req.instrument.symbol && it.dir == req.dir }
            if (p != null) { believed = p; byMessage = false; return OrderResult(OrderState.EXECUTADA, if (p.entryPrice.isNaN()) (if (req.dir > 0) s.ask else s.bid) else p.entryPrice) }
            if (after.feedback == Feedback.EXECUTADA) {
                val px = if (req.dir > 0) s.ask else s.bid
                // the message is all there is: the position is assumed, labelled as such and kept out of the readiness counters
                believed = BrokerPosition(req.instrument.symbol, req.dir, req.lots, px); byMessage = true
                return OrderResult(OrderState.EXECUTADA, px, "confirmada por mensagem, posição não lida")
            }
        }
        asked = req; askedAt = System.currentTimeMillis()
        return OrderResult(OrderState.DESCONHECIDO, message = "a plataforma não mostrou o resultado da ordem")
    }

    override fun close(inst: Instrument): OrderResult {
        fun no(m: String) = OrderResult(OrderState.RECUSADA, message = m)
        if (!canClose) return no("feche a posição manualmente no MetaTrader")
        val now = System.currentTimeMillis()
        if (closeFails >= MAX_FAILS) return no("o fechamento automático falhou $closeFails vezes: FECHE A POSIÇÃO MANUALMENTE no MetaTrader")
        if (now - lastCloseTry < RETRY_MS) return no("aguardando para tentar o fechamento de novo")
        lastCloseTry = now; tapped = false
        val r = runCatching { closeOnScreen(inst) }.getOrElse { no("erro ao fechar: ${it.message}") }
        // only the platform's own confirmation of a position that was really read counts toward the demo requirement;
        // only an attempt that touched the screen counts as a failure (a refusal such as "MetaTrader is not in front" does not)
        if (r.state == OrderState.EXECUTADA) { closeFails = 0; believed = null; gone = 0; if (r.message.startsWith("confirmada") && !byMessage) onClosed() } else if (tapped) closeFails++
        return r
    }

    /** Texts of the MetaTrader window right now; null when it is not in front or a password field is on screen. */
    private fun look(acc: RobotAccessibilityService): List<ScreenText>? = acc.texts()?.second?.takeIf { l -> l.none { it.text == "password" } }

    private fun closeOnScreen(inst: Instrument): OrderResult {
        fun no(m: String) = OrderResult(OrderState.RECUSADA, message = "$m: feche manualmente no MetaTrader")
        val acc0 = RobotHub.accessibility ?: return no("serviço de acessibilidade desligado")
        // every press of this sequence goes through here, so close() knows whether the screen was touched
        val acc = object { fun press(b: btc.engine.Box, long: Boolean) = acc0.press(b, long).also { if (it) tapped = true } }
        fun see() = look(acc0)
        fun quit(r: OrderResult) = leave(acc0, r)
        val start = fresh()
        val want = (start?.position?.takeIf { it.symbol == inst.symbol } ?: believed)?.dir ?: 0
        val px = start?.let { if (want > 0) it.bid else it.ask } ?: Double.NaN
        var items = see() ?: return no("o MetaTrader não está na frente")
        var rows = positionRows(items, inst)
        if (rows.isEmpty()) {                                   // not on the Trade tab: go there by its label
            val nav = only(items, tradeTab, bottom = true) ?: return no("aba Negociação não identificada")
            if (!acc.press(nav.box, false)) return no("o toque na aba Negociação não foi executado")
            Thread.sleep(900)
            items = see() ?: return no("o MetaTrader saiu da frente")
            rows = positionRows(items, inst)
        }
        if (rows.isEmpty()) {
            // An earlier closing tap may have landed after its answer was given up on: the position is then really gone and no
            // retry can ever find it. That is only accepted when this is positively the Trade tab, it lists no position of
            // this instrument in three readings in a row, and a position line has been read here before (the list is readable).
            var empty = if (rowRead && emptyTrade(items, inst)) 1 else 0
            while (empty in 1 until GONE_READS) { Thread.sleep(GONE_GAP_MS); val again = see(); empty = if (again != null && emptyTrade(again, inst)) empty + 1 else 0 }
            // the text does not start with "confirmada": this never counts toward the demo requirement
            if (empty >= GONE_READS) return quit(OrderResult(OrderState.EXECUTADA, px, "posição sumiu da lista (preço aproximado pela cotação)"))
            return quit(no("posição de ${inst.symbol} não encontrada na aba Negociação"))
        }
        rowRead = true
        if (rows.size > 1) return quit(no("há ${rows.size} posições de ${inst.symbol}: o robô só fecha quando existe exatamente uma"))
        val row = rows[0]
        if (want != 0 && row.second != want) return quit(no("a posição na tela é ${if (row.second > 0) "compra" else "venda"}, diferente da registrada"))
        byMessage = false                                       // the position has now been read on the platform itself
        if (!acc.press(row.first.box, true)) return quit(no("o toque longo na posição não foi executado"))
        Thread.sleep(800)
        items = see() ?: return no("o MetaTrader saiu da frente")
        val menu = only(items, closeItem)
        // no BACK here: when the long press did not land this is still the plain Trade tab, and BACK there could send MetaTrader
        // to the background and blind the robot. leave() sends one BACK only when it sees neither tab.
        if (menu == null) return quit(no("opção “Fechar posição” não identificada"))
        if (!acc.press(menu.box, false)) return quit(no("o toque em “Fechar posição” não foi executado"))
        Thread.sleep(1000)
        items = see() ?: return no("o MetaTrader saiu da frente")
        val confirm = only(items, closeWith)
        if (confirm == null || items.none { inst.matches(it.text.substringBefore(',').trim()) || it.text.uppercase().contains(inst.symbol.take(6)) }) {
            return quit(no("botão “Fechar com lucro/prejuízo” de ${inst.symbol} não identificado")) }
        if (!acc.press(confirm.box, false)) return quit(no("o toque de confirmação não foi executado"))
        // the closing tap was sent once; from here on we only read
        var result: OrderResult? = null; var empty = 0
        for (k in 0 until 10) {
            Thread.sleep(500)
            val after = see() ?: continue
            val bad = after.firstOrNull { badRx.containsMatchIn(it.text) }
            // "timeout" / "no connection" does not say whether the position was closed: unknown, never "refused"
            if (bad != null && ScreenReader.outcomeUnknown(bad.text)) { result = OrderResult(OrderState.DESCONHECIDO, message = "a plataforma respondeu “${bad.text}”: não se sabe se a posição foi fechada"); break }
            if (bad != null) { result = OrderResult(OrderState.RECUSADA, message = "a plataforma recusou o fechamento (${bad.text}): feche manualmente no MetaTrader"); break }
            val listed = only(after, tradeTab, bottom = true) != null && after.none { closeWith.containsMatchIn(it.text) }
            // a "done"-like word only counts once the close screen itself is gone
            val said = after.any { okRx.containsMatchIn(it.text) } && after.none { closeWith.containsMatchIn(it.text) }
            empty = if (listed && positionRows(after, inst).isEmpty()) empty + 1 else 0
            // the platform's own "done", or the position missing from the list in three readings in a row (one empty reading can be a list still loading)
            if (said || empty >= 3) { result = OrderResult(OrderState.EXECUTADA, px, (if (said) "confirmada pela plataforma" else "posição sumiu da lista") + " (preço aproximado pela cotação)"); break }
        }
        return quit(result ?: OrderResult(OrderState.DESCONHECIDO, message = "a plataforma não mostrou o resultado do fechamento"))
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

    /** true only when [items] are positively the Trade tab (its tab, the account line, no close dialog) and list no position of [inst]. */
    private fun emptyTrade(items: List<ScreenText>, inst: Instrument) = only(items, tradeTab, bottom = true) != null && items.any { accountRx.containsMatchIn(it.text.trim()) } &&
        items.none { closeWith.containsMatchIn(it.text) } && positionRows(items, inst).isEmpty()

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
        const val NEED_CLOSES = 3
        /** Close attempts that touched the screen before the robot gives up and asks the user to close by hand; and the wait between two attempts. */
        const val MAX_FAILS = 3; const val RETRY_MS = 15_000L
        /** An order button is only tapped when it was read at most this long ago. */
        private const val MAX_FRAME_AGE_MS = 1_500L
        private const val GONE_READS = 3; private const val GONE_GAP_MS = 700L
        /** How long after an unanswered order its position is still recognised when it appears (same window as the robot's own take-over). */
        private const val ASKED_MS = 60_000L
        /** The account line that only the Trade tab shows (same words the screen reader uses for "a position would be listed here"). */
        private val accountRx = Regex("(?i)^(balance|saldo|equity|patrim[ôo]nio|margem livre|free margin|margine libero)\\b")
        private val sideRx = Regex("(?i)\\b(buy|sell|compra|venda|acquisto|vendita)\\s+[0-9]+[.,][0-9]+")
        private val tradeTab = Regex("(?i)(trade|negocia[çc][ãa]o|negociar|negocia[çc][õo]es|trading)")
        private val chartTab = Regex("(?i)(charts?|gr[áa]ficos?|grafici)")
        private val closeItem = Regex("(?i)(close position|fechar (a )?posi[çc][ãa]o|encerrar posi[çc][ãa]o|chiudi posizione)")
        private val closeWith = Regex("(?i)(close with (profit|loss)|fechar com (lucro|perda|preju[íi]zo)|chiudi con (profitto|perdita)).*")
        private val okRx = Regex("(?i)\\b(done|conclu[íi]do|executad[oa]|eseguito)\\b")
        private val badRx = Regex("(?i)(requote|off quotes|market (is )?closed|mercado fechado|trade (is )?disabled|rejected|rejeitad[oa]|recusad[oa]|sem conex[ãa]o|no connection|timeout)")
    }
}
