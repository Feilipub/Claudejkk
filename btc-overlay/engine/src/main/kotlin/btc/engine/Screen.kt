package btc.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Rectangle in screen pixels. */
data class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
    val cx get() = (l + r) / 2; val cy get() = (t + b) / 2; val h get() = b - t; val w get() = r - l
    fun intersects(o: Box) = l < o.r && o.l < r && t < o.b && o.t < b
    fun contains(o: Box) = l <= o.l && t <= o.t && r >= o.r && b >= o.b
    fun union(o: Box) = Box(min(l, o.l), min(t, o.t), max(r, o.r), max(b, o.b))
}

/** One piece of text found on the screen, by OCR or by the accessibility tree ([fromTree]). */
data class ScreenText(val text: String, val box: Box, val clickable: Boolean = false, val fromTree: Boolean = false)

/** Everything read from one frame. Pixels never reach this layer: only recognised text and positions. */
data class ScreenFrame(val items: List<ScreenText>, val width: Int, val height: Int, val packageName: String?, val time: Long)

enum class Feedback { NENHUM, EXECUTADA, RECUSADA }

/**
 * What the reader understood. [issues] lists every doubt; the robot may only act on a frame
 * with no issues ([confident]). Recognition is fallible by nature, so doubt means stop and ask.
 */
data class ScreenState(
    val platform: String?, val instrument: Instrument?, val symbolText: String?, val timeframe: String?,
    val bid: Double, val ask: Double, val sellButton: Box?, val buyButton: Box?, val lots: Double,
    val position: BrokerPosition?,
    /** true only when the frame shows a place where an open position would be listed. */
    val positionVisible: Boolean,
    val feedback: Feedback, val feedbackText: String?,
    /** The frame looked like a login / payment / verification screen: it was discarded unread. */
    val sensitive: Boolean, val issues: List<String>, val time: Long,
) {
    val confident get() = !sensitive && issues.isEmpty()
    val quote get() = if (instrument != null && !bid.isNaN() && !ask.isNaN()) Quote(instrument.symbol, bid, ask, time) else null
}

/**
 * Turns recognised screen text into a trading-platform state. It never assumes where things are:
 * buttons are found by their label, prices by their position relative to that label, and the
 * click target is the box of the element that was identified in this very frame.
 */
object ScreenReader {
    private val platforms = mapOf("net.metaquotes.metatrader5" to "MetaTrader 5", "net.metaquotes.metatrader4" to "MetaTrader 4")
    private val sensitive = Regex("(?i)\\b(senha|password|passwort|palavra-passe|2fa|c[óo]digo de verifica[çc][ãa]o|verification code|authenticator|cvv|cvc|n[úu]mero do cart[ãa]o|card number|iban|cpf|pin code|codice di verifica)\\b")
    private val sellWords = setOf("SELL", "VENDER", "VENDA", "VENDI", "VENDITA"); private val buyWords = setOf("BUY", "COMPRAR", "COMPRA", "ACQUISTA")
    private val tf = Regex("(?<![A-Za-z0-9])(M1|M5|M15|M30|H1|H4|D1|W1|MN)(?![A-Za-z0-9])")
    private val number = Regex("^[0-9][0-9 .,']*$")
    private val posRx = Regex("(?i)(buy|sell|compra|venda|acquisto|vendita)\\s+([0-9]+[.,][0-9]+)")
    private val okRx = Regex("(?i)\\b(done|conclu[íi]do|executad[oa]|eseguito|order placed|filled)\\b")
    private val badRx = Regex("(?i)(requote|off quotes|not enough money|no money|market (is )?closed|mercado fechado|trade (is )?disabled|invalid (stops|volume|price)|rejected|rejeitad[oa]|recusad[oa]|sem conex[ãa]o|no connection|fundos insuficientes|timeout)")
    private val unknownRx = Regex("(?i)(timeout|no connection|sem conex[ãa]o)")

    /**
     * true = the platform's message after an order ("Timeout", "No connection") does not say what happened to it: the
     * order may have been filled. Such a message is never a refusal; the caller must treat the result as unknown.
     */
    fun outcomeUnknown(feedbackText: String?): Boolean = feedbackText != null && unknownRx.containsMatchIn(feedbackText)

    /** @param zones privacy zones: text inside them is dropped before anything is read. */
    fun read(frame: ScreenFrame, zones: List<Box> = emptyList(), referencePrice: Double = Double.NaN): ScreenState {
        val all = frame.items.filter { it.text.isNotBlank() && zones.none { z -> z.intersects(it.box) } }
        // text of each visual row, left to right: OCR delivers single words, phrases only exist per row
        val rows = ArrayList<Pair<Box, MutableList<ScreenText>>>()
        for (it0 in all.sortedBy { it.box.cy }) {
            val r = rows.lastOrNull()?.takeIf { kotlin.math.abs(it.first.cy - it0.box.cy) <= max(it.first.h, it0.box.h) / 2 }
            if (r == null) rows += it0.box to arrayListOf(it0) else { r.second += it0; rows[rows.size - 1] = r.first.union(it0.box) to r.second }
        }
        val lines = rows.map { r -> r.second.sortedBy { it.box.l } }
        fun textOf(l: List<ScreenText>) = l.joinToString(" ") { it.text.trim() }
        if (all.any { sensitive.containsMatchIn(it.text) } || lines.any { sensitive.containsMatchIn(textOf(it)) })
            return ScreenState(null, null, null, null, Double.NaN, Double.NaN, null, null, Double.NaN, null, false, Feedback.NENHUM, null, true, listOf("tela com dados sensíveis: leitura descartada"), frame.time)
        val issues = ArrayList<String>()
        val platform = frame.packageName?.let { platforms[it] }
        if (platform == null) issues += "plataforma não identificada" + (frame.packageName?.let { " ($it)" } ?: " (serviço de acessibilidade sem informação do app)")

        // --- symbol and timeframe ---
        val symbols = all.mapNotNull { it0 -> it0.text.split(' ', ',', '▾', '·').firstNotNullOfOrNull { w -> Instrument.find(w.filter { c -> c.isLetterOrDigit() })?.let { inst -> Triple(inst, it0, w) } } }
        val distinct = symbols.map { it.first }.distinct()
        var inst: Instrument? = null; var symbolText: String? = null; var timeframe: String? = null
        when {
            distinct.isEmpty() -> issues += "ativo não encontrado na tela"
            distinct.size > 1 -> issues += "mais de um ativo na tela (${distinct.joinToString { it.symbol }})"
            else -> {
                val top = symbols.minBy { it.second.box.t }; inst = top.first; symbolText = top.third
                val row = all.filter { abs(it.box.cy - top.second.box.cy) <= top.second.box.h && it.box.l >= top.second.box.l }.sortedBy { it.box.l }
                val found = row.flatMap { tf.findAll(it.text).map { m -> m.value }.toList() }.ifEmpty { all.filter { it.box.b < top.second.box.t }.flatMap { tf.findAll(it.text).map { m -> m.value }.toList() } }.distinct()
                when { found.isEmpty() -> issues += "timeframe não encontrado"; found.size > 1 -> issues += "timeframe ambíguo (${found.joinToString()})"; else -> timeframe = found[0] }
                if (timeframe != null && timeframe != "M1") issues += "timeframe é $timeframe, não M1"
            }
        }

        // --- one-click SELL / BUY panel ---
        fun label(words: Set<String>) = all.filter { it.text.trim().uppercase().split(' ').first() in words && it.text.trim().length <= 20 }
        val sells = label(sellWords); val buys = label(buyWords)
        var bid = Double.NaN; var ask = Double.NaN; var sellBox: Box? = null; var buyBox: Box? = null; var lots = Double.NaN
        val sell = sells.minByOrNull { it.box.t }
        val buy = sell?.let { s -> buys.filter { abs(it.box.cy - s.box.cy) <= 2 * s.box.h && it.box.l > s.box.r }.minByOrNull { it.box.l } }
        if (sell == null || buy == null) issues += "botões de compra e venda não encontrados"
        else {
            val w = buy.box.l - sell.box.l
            fun region(lbl: ScreenText, from: Int, to: Int): Pair<Double, Box> {
                val parts = all.filter { it !== lbl && it.box.cx in from..to && it.box.cy >= lbl.box.t - lbl.box.h / 2 && it.box.cy <= lbl.box.b + 4 * lbl.box.h && number.matches(it.text.trim()) }.sortedBy { it.box.l }
                val inline = lbl.text.trim().substringAfter(' ', "").trim()
                val txt = (if (number.matches(inline)) inline else "") + parts.joinToString("") { it.text.trim() }
                var box = lbl.box; for (p in parts) box = box.union(p.box)
                all.firstOrNull { it.fromTree && it.clickable && it.box.contains(lbl.box) && it.box.w < frame.width * 0.6 }?.let { box = it.box }
                return parseNumber(txt) to box
            }
            val s = region(sell, sell.box.l, sell.box.l + (0.45 * w).toInt()); val b = region(buy, buy.box.l - (0.02 * w).toInt(), frame.width)
            bid = s.first; ask = b.first; sellBox = s.second; buyBox = b.second
            lots = all.filter { it.box.cx > sell.box.l + (0.45 * w).toInt() && it.box.cx < buy.box.l && abs(it.box.cy - sell.box.cy) <= 3 * sell.box.h && number.matches(it.text.trim()) }
                .map { parseNumber(it.text.trim()) }.firstOrNull { !it.isNaN() } ?: Double.NaN
            if (bid.isNaN() || ask.isNaN()) issues += "preços de compra/venda ilegíveis"
            else {
                if (ask <= bid) issues += "preço de compra menor ou igual ao de venda"
                else if ((ask - bid) / bid > 0.005) issues += "spread lido é implausível"
                if (!referencePrice.isNaN() && abs((bid + ask) / 2 - referencePrice) / referencePrice > 0.02) issues += "preço lido não confere com a fonte de dados"
            }
            if (lots.isNaN()) issues += "volume (lote) ilegível"
        }

        // --- open position, where the platform lists one ---
        var position: BrokerPosition? = null; var posVisible = false
        for (line in lines) {
            val txt = textOf(line.filter { it !== sell && it !== buy })
            val m = posRx.find(txt) ?: continue
            val v = parseNumber(m.groupValues[2]); if (v.isNaN() || v > 100) continue
            val owner = Instrument.all.firstOrNull { i -> txt.split(' ', ',').any { w -> i.matches(w.filter { c -> c.isLetterOrDigit() }) } } ?: inst ?: continue
            if (inst != null && owner != inst) continue
            val d = if (m.groupValues[1].lowercase().let { it == "buy" || it == "compra" || it == "acquisto" }) 1 else -1
            val entry = Regex("([0-9]+[.,][0-9]+)\\s*(→|->|at|a|@)").find(txt.substringAfter(m.value))?.groupValues?.get(1)?.let { parseNumber(it) } ?: Double.NaN
            position = BrokerPosition(owner.symbol, d, v, entry); posVisible = true
        }
        if (all.any { Regex("(?i)^(balance|saldo|equity|patrim[ôo]nio|margem livre|free margin|margine libero)\\b").containsMatchIn(it.text.trim()) }) posVisible = true

        // --- order feedback ---
        val texts = lines.map { textOf(it) }
        val bad = texts.firstOrNull { badRx.containsMatchIn(it) }; val ok = texts.firstOrNull { okRx.containsMatchIn(it) }
        val fb = if (bad != null) Feedback.RECUSADA else if (ok != null) Feedback.EXECUTADA else Feedback.NENHUM
        return ScreenState(platform, inst, symbolText, timeframe, bid, ask, sellBox, buyBox, lots, position, posVisible, fb, bad ?: ok, false, issues, frame.time)
    }

    /** "53 539.67", "53539,67", "2,345.60" -> number; NaN when it is not clearly a price. */
    fun parseNumber(raw: String): Double {
        var t = raw.replace(" ", "").replace("'", "")
        if (t.isEmpty()) return Double.NaN
        val dot = t.lastIndexOf('.'); val comma = t.lastIndexOf(',')
        t = when {
            dot >= 0 && comma >= 0 -> if (dot > comma) t.replace(",", "") else t.replace(".", "").replace(',', '.')
            comma >= 0 -> if (t.count { it == ',' } == 1 && t.length - comma - 1 != 3) t.replace(',', '.') else t.replace(",", "")
            else -> if (t.count { it == '.' } > 1) return Double.NaN else t
        }
        return t.toDoubleOrNull() ?: Double.NaN
    }
}

/** Builds M1 candles from quotes read from the broker (used for XAUUSD, which has no public feed here). Volume is unknown. */
class QuoteCandles(private val keep: Int = 600) {
    private val done = ArrayList<Candle>(); private var cur: Candle? = null
    fun onQuote(q: Quote) {
        val t = q.time - q.time % 60_000; val p = q.mid; val c = cur
        if (c == null || t > c.openTime) { if (c != null) { done += c; if (done.size > keep) done.removeAt(0) }; cur = Candle(t, p, p, p, p, Double.NaN) }
        else if (t == c.openTime) cur = c.copy(high = max(c.high, p), low = min(c.low, p), close = p)
    }
    /** Closed candles plus the forming one. A gap of missing minutes is kept as a gap, never filled with invented bars. */
    fun candles(): List<Candle> = done + listOfNotNull(cur)
    /** Closed candles in the last unbroken run of consecutive minutes. */
    fun contiguous(): Int { var n = 0; for (k in done.size - 1 downTo 0) { if (k < done.size - 1 && done[k + 1].openTime - done[k].openTime != 60_000L) break; n++ }; return n }
    fun reset() { done.clear(); cur = null }
}
