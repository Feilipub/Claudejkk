package btc.overlay

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Crypto
import btc.engine.Rooms
import btc.engine.RoomStats
import btc.engine.RoomsView
import btc.overlay.ui.HudView
import btc.overlay.ui.LadderView
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * CRIPTOMOEDAS: any listed coin read from Binance's public candles and judged by the same 150 traders.
 * The operating mode is the first choice on the screen: SCALP M1, SWING TRADE (H1) or both side by side.
 * Reading only: these coins have no calibration, and the price is Binance's, not the broker's.
 */
class CryptoActivity : Activity() {
    private class Pane(val card: LinearLayout, val hud: HudView, val story: TextView, val plan: TextView, val rooms: TextView)
    private val h = Handler(Looper.getMainLooper()); private val io = Executors.newFixedThreadPool(2); private val br = Locale("pt", "BR")
    private var coin = 0; private var mode = 0; private var gen = 0; private var tf = 0
    private val tfs = listOf("1h" to "H1", "4h" to "H4", "1d" to "D1"); private lateinit var measuredTv: TextView
    private lateinit var align: TextView; private lateinit var ladder: LadderView; private lateinit var outlook: TextView
    private lateinit var coinBtn: TextView; private lateinit var scalp: Pane; private lateinit var swing: Pane
    private val pollScalp = object : Runnable { override fun run() { if (mode != 1) fetch(false); h.postDelayed(this, 2_000) } }          // after the first load each poll asks for 3 candles only
    private val pollSwing = object : Runnable { override fun run() { if (mode != 0) fetch(true); h.postDelayed(this, 20_000) } }

    private fun pane(title: String, stroke: Int): Pane {
        val hud = HudView(this); val story = text("", 14f, Theme.ACCENT, Theme.MEDIUM)
        val plan = text("", 14f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; val rooms = text("", 12.5f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        val c = card(stroke = stroke).apply { addView(text(title, 13f, stroke, Theme.BOLD).apply { letterSpacing = 0.12f }); addView(hud, lp(top = 6)); addView(story, lp(top = 6)); addView(plan, lp(top = 10)); addView(rooms, lp(top = 10)) }
        return Pane(c, hud, story, plan, rooms)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scalp = pane("SCALP M1 · leitura a cada 2 s", Theme.ACCENT); swing = pane("SWING TRADE · lado da equipe e níveis", Color.parseColor("#D4AF37"))
        align = text("", 13f, Theme.TEXT, Theme.BOLD).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; ladder = LadderView(this); outlook = text("", 13.5f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(4).toFloat(), 1f) }
        measuredTv = text("", 12f, Color.parseColor("#FBBF24"), Theme.MEDIUM).apply { setLineSpacing(dpi(2).toFloat(), 1f) }
        // the one-look answer first: timeframe, alignment, the scale with stop and target, the plan and what was measured; the rest below
        val title = swing.card.getChildAt(0); swing.card.removeAllViews(); swing.card.addView(title)
        swing.card.addView(segmented(tfs.map { it.second }, 0) { tf = it; showSwing() }, lp(top = 8))
        swing.card.addView(align, lp(top = 8)); swing.card.addView(swing.story, lp(top = 8)); swing.card.addView(ladder, lp(top = 6)); swing.card.addView(swing.plan, lp(top = 8)); swing.card.addView(measuredTv, lp(top = 8))
        swing.card.addView(text("LEITURA DO MOVIMENTO", 11f, Color.parseColor("#D4AF37"), Theme.BOLD).apply { letterSpacing = 0.12f }, lp(top = 14))
        swing.card.addView(outlook, lp(top = 6)); swing.card.addView(swing.rooms, lp(top = 10)); swing.card.addView(swing.hud, lp(top = 8))
        coinBtn = button("", Theme.ACCENT, Theme.ACCENT, false) {
            AlertDialog.Builder(this).setTitle("Criptomoeda").setItems(Crypto.coins.map { "${it.second} (${it.first})" }.toTypedArray()) { _, k -> coin = k; restart() }.show() }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Criptomoedas", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("MODO DE OPERAÇÃO", 12f, Theme.ACCENT, Theme.BOLD).apply { letterSpacing = 0.14f }, lp(top = 14))
            addView(segmented(listOf("SCALP M1", "SWING TRADE", "OS DOIS"), 0) { mode = it; restart() }, lp(top = 8, h = 52))
            addView(coinBtn, lp(top = 10, h = 46))
            addView(scalp.card, lp(top = 14)); addView(swing.card, lp(top = 14))
            addView(card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
                addView(text("Leia antes de usar", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(text("• O preço é o da Binance: confira os níveis no gráfico da sua corretora.\n• Medido: scalp M1, swing H1 e H4 perdem depois do custo em todas as moedas; o D1 positivo não prova vantagem do sinal.\n• Níveis e lados são leitura do que já aconteceu, não previsão. Nenhuma ordem é enviada.\n• O scalp do BTC usa custo de US$ 6,40 por BTC; as outras medições supõem 0,20% de taxa: não compare uma com a outra.", 13f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }, lp(top = 4))
            }, lp(top = 14))
        }
        setContentView(ScrollView(this).apply { background = btc.overlay.ui.Miami.backdrop(context); addView(col) })
        restart()
    }

    private fun restart() {
        gen++; coinBtn.text = "Moeda: ${Crypto.coins[coin].second} (${Crypto.coins[coin].first}) ▾"
        scalp.card.visibility = if (mode != 1) View.VISIBLE else View.GONE; swing.card.visibility = if (mode != 0) View.VISIBLE else View.GONE
        for (p in listOf(scalp, swing)) { p.hud.set(0, 0, 0, "CARREGANDO", ""); p.story.text = ""; p.plan.text = ""; p.rooms.text = "" }
        swings = listOf(null, null, null); fresh = listOf(false, false, false); align.text = ""; measuredTv.text = ""; outlook.text = ""; ladder.set(Double.NaN, Double.NaN, Double.NaN, 0, emptyList(), emptyList())
        h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); h.post(pollScalp); h.post(pollSwing)
    }
    private fun px(x: Double) = if (x.isNaN()) "–" else String.format(br, if (x >= 1000) "%,.1f" else if (x >= 1) "%,.3f" else "%,.5f", x)

    // candles kept per "SYMBOL/interval": 200 once, then only the last 3 are asked for and merged
    private val hist = java.util.concurrent.ConcurrentHashMap<String, List<btc.engine.Candle>>()
    private fun get(sym: String, interval: String, limit: Int): List<btc.engine.Candle>? {
        for (host in listOf("https://api.binance.com", "https://data-api.binance.vision")) {
            val body = runCatching { (URL("$host/api/v3/klines?symbol=$sym&interval=$interval&limit=$limit").openConnection() as HttpURLConnection).run {
                connectTimeout = 3000; readTimeout = 3000; try { inputStream.bufferedReader().use { it.readText() } } catch (e: Exception) { disconnect(); throw e } } }.getOrNull() ?: continue          // closing the stream lets the connection be reused by the next poll
            val cs = Crypto.parseKlines(body); if (cs.isNotEmpty()) return cs
        }
        return null
    }
    /** All candles of the pair including the forming one, or null without connection. */
    private fun candles(sym: String, interval: String): List<btc.engine.Candle>? {
        val key = "$sym/$interval"; val old = hist[key]
        if (old != null && old.size >= 200) { val tail = get(sym, interval, 3) ?: return null
            if (tail.first().openTime <= old.last().openTime) { val m = (old.filter { it.openTime < tail.first().openTime } + tail).takeLast(264); hist[key] = m; return m } }
        val full = get(sym, interval, 264) ?: return null; hist[key] = full; return full          // 264 = 140 of reading window + 60 of plan + margin: a 60-candle-old turn is still found
    }

    /** One swing timeframe: the lab-faithful state (computed once per closed candle) and the live price. */
    private class Swing(val st: Crypto.SwingState?, val live: Double, val hi: Double, val lo: Double, val closeAt: Long, val key: Long)
    private val swingMemo = java.util.concurrent.ConcurrentHashMap<String, Swing>()
    private fun loadSwing(sym: String, interval: String): Swing? {
        val cs = candles(sym, interval) ?: return null; if (cs.size < 2) return null
        val closed = cs.dropLast(1); val k = closed.last().openTime; val old = swingMemo["$sym/$interval"]
        val st = if (old != null && old.key == k) old.st else runCatching { Crypto.swingState(closed) }.getOrNull()          // swing reads closed candles only, like the lab
        return Swing(st, cs.last().close, cs.last().high, cs.last().low, cs.last().openTime, k).also { swingMemo["$sym/$interval"] = it }
    }

    private fun fetch(sw: Boolean) {
        val g = gen; val sym = Crypto.coins[coin].first; val busy = if (sw) busySwing else busyScalp
        if (isDestroyed || isFinishing) return
        if (!busy.compareAndSet(false, true)) return          // the last request has not come back: never queue another behind it
        try { io.execute { try {
            if (!sw) { val cs = candles(sym, "1m"); val v = cs?.let { runCatching { Rooms.evaluate(it, System.currentTimeMillis(), emptyMap()) }.getOrNull() }; h.post { if (g == gen && !isDestroyed) show(scalp, v, cs == null) } }
            else { val r = tfs.map { loadSwing(sym, it.first) }; h.post { if (g == gen && !isDestroyed) { swings = tfs.indices.map { k -> r[k] ?: swings[k] }; fresh = r.map { it != null }; showSwing() } } }
        } finally { busy.set(false); if (g != gen && !isDestroyed) h.post { fetch(sw) } } } } catch (_: java.util.concurrent.RejectedExecutionException) { busy.set(false) }          // the coin changed while this was in flight: ask again at once
    }
    private var swings: List<Swing?> = listOf(null, null, null); private var fresh = listOf(false, false, false)
    private val busyScalp = java.util.concurrent.atomic.AtomicBoolean(false); private val busySwing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val hm = java.text.SimpleDateFormat("dd/MM HH:mm", Locale.US)
    private fun pct(a: Double, b: Double) = String.format(br, "%+.2f%%", (a - b) / b * 100)

    /** What the lab measured for this coin and timeframe, in one short honest line. */
    private fun measured(iv: String): String { val sym = Crypto.coins[coin].first; val name = mapOf("1m" to "M1", "1h" to "H1", "4h" to "H4", "1d" to "D1")[iv] ?: iv
        val m = btc.engine.CoinStats.table["$sym/$iv"] ?: return "Medição: não há para $sym em $name."
        return String.format(br, "Medido em %s: %.0f operações, %.0f%% no lucro, média líquida %+.2f%% por operação (custo suposto de %.2f%%)", name, m[0], m[1] * 100, m[3], btc.engine.CoinStats.costPct) +
            (if (iv == "1m") " · segurando 2 candles, sem alvo nem stop, amostra de poucas semanas. O alvo e o stop acima não foram medidos."
             else String.format(br, " · %.0f%% das operações saíram no alvo, %.0f%% no stop, o resto na virada ou em %d candles.", m[4] * 100, m[5] * 100, Crypto.MAX_HOLD)) +
            (if (m[0] < 100) " Poucas operações: ruído." else "") + (if (iv == "1d") " No D1 o saldo positivo não prova vantagem do sinal: ficar comprado pelos mesmos dias rendeu igual ou mais na maioria das moedas." else "") }

    /** Swing pane for the chosen timeframe: the plan anchored on the turn, the live price against it, and how the timeframes line up. */
    private fun showSwing() {
        val sw = swings.getOrNull(tf); val st = sw?.st; val name = tfs[tf].second
        val dirs = swings.map { it?.st?.team?.dir }; val loaded = dirs.count { it != null }; val main = st?.team?.dir ?: 0; val same = dirs.count { it != null && it != 0 && it == main }
        align.text = tfs.indices.joinToString("   ") { k -> tfs[k].second + " " + (dirs[k]?.let { if (it > 0) "▲ COMPRA" else if (it < 0) "▼ VENDA" else "· NEUTRO" } ?: "sem dados") + (if (dirs[k] != null && !fresh[k]) "*" else "") } +
            (if (main == 0) "" else "\n$same de $loaded do mesmo lado (o alinhamento não foi medido)") + (if (fresh.contains(false) && loaded > 0) "\n* leitura anterior: a última consulta falhou" else "")
        measuredTv.text = measured(tfs[tf].first)
        if (sw == null || st == null) { swing.hud.set(0, 0, 0, if (sw == null) "SEM CONEXÃO" else "SEM DADOS", ""); swing.story.text = ""; swing.plan.text = "Sem leitura agora: nenhum nível é mostrado."; swing.rooms.text = ""
            outlook.text = ""; ladder.set(Double.NaN, Double.NaN, Double.NaN, 0, emptyList(), emptyList()); return }
        val v = st.view; val t = st.team; val pl = st.plan; val live = sw.live; val coinName = Crypto.coins[coin].second; val side = if (t.dir > 0) "COMPRA" else "VENDA"
        swing.hud.set(t.dir, t.buy, t.sell, t.label, "$coinName ${px(live)} · ${t.buy}×${t.sell}")
        swing.story.text = "Preço agora: ${px(live)} · último fechamento de $name: ${px(v.price)} (${hm.format(java.util.Date(sw.closeAt))})"
        val since = "virada no fechamento de ${hm.format(java.util.Date(st.anchorTime))}, há ${st.age} candles"
        // the lab stops on the candle's extreme, stop first: the forming candle is read the same way
        val touchStop = pl != null && st.status == "ABERTA" && (if (pl.dir > 0) sw.lo <= pl.stop else sw.hi >= pl.stop)
        val touchTarget = pl != null && st.status == "ABERTA" && !touchStop && (if (pl.dir > 0) sw.hi >= pl.target else sw.lo <= pl.target)
        swing.plan.text = when {
            st.status == "SEM_LADO" -> "A equipe está sem lado em $name. Sem plano."
            st.status == "FORA" || pl == null -> "LADO: $side há mais de ${st.age} candles. A virada está fora da janela: não há plano medido para mostrar."
            st.status == "STOP" -> "LADO: $side ($since).\nO plano dessa virada JÁ TERMINOU: o stop em ${px(pl.stop)} foi atingido.\nPlano novo só na próxima virada da equipe."
            st.status == "ALVO" -> "LADO: $side ($since).\nO plano dessa virada JÁ TERMINOU: o alvo em ${px(pl.target)} foi atingido.\nPlano novo só na próxima virada da equipe."
            st.status == "TEMPO" -> "LADO: $side ($since).\nO plano dessa virada JÁ TERMINOU: passou dos ${Crypto.MAX_HOLD} candles medidos.\nPlano novo só na próxima virada da equipe."
            touchStop -> "LADO: $side ($since).\nO candle em formação JÁ TOCOU O STOP (${px(pl.stop)}): pelo critério medido este plano terminou no stop."
            touchTarget -> "LADO: $side ($since).\nO candle em formação JÁ TOCOU O ALVO (${px(pl.target)}): pelo critério medido este plano terminou."
            else -> "LADO: $side ($since)\nENTRADA DA VIRADA: ${px(pl.entry)} · preço agora ${pct(live, pl.entry)} dela\nSTOP: ${px(pl.stop)} (${pct(pl.stop, live)} do preço agora)\nALVO: ${px(pl.target)} (${pct(pl.target, live)} do preço agora)\nSAÍDA: no stop, no alvo, quando a equipe virar ou em ${Crypto.MAX_HOLD} candles (faltam ${(Crypto.MAX_HOLD - st.age).coerceAtLeast(0)})."
        }
        swing.rooms.text = v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda" }
        val open = st.status == "ABERTA" && pl != null && !touchStop && !touchTarget
        outlook.text = Crypto.outlook(v, t, if (open) pl else null, name, Crypto.MAX_HOLD - st.age).joinToString("\n") { "• $it" }
        val near = if (open) pl!!.target else Double.NaN
        ladder.set(live, if (open) pl!!.stop else Double.NaN, near, t.dir, v.levelsUp.filter { near.isNaN() || Math.abs(it - near) > 0.1 * v.atr }, v.levelsDown.filter { near.isNaN() || Math.abs(it - near) > 0.1 * v.atr })
    }

    private fun show(p: Pane, v: RoomsView?, offline: Boolean) {
        if (v == null) { p.hud.set(0, 0, 0, if (offline) "SEM CONEXÃO" else "SEM DADOS", ""); p.story.text = ""; p.plan.text = "Sem leitura agora: nenhum nível é mostrado."; p.rooms.text = ""; return }
        val t = v.team(); val name = Crypto.coins[coin].second
        p.hud.set(t.dir, t.buy, t.sell, t.label, "$name ${px(v.price)} · ${t.buy}×${t.sell}")
        p.story.text = t.story
        p.plan.text = (if (t.dir == 0) "Sem lado: aguarde a equipe decidir."
                else "LADO ATUAL: ${t.label} (leitura contínua, não é sinal novo) · preço ${px(v.price)}\nALVO: ${px(v.price + t.dir * RoomStats.targetAtr * v.atr)} (${RoomStats.targetAtr} ATR)\nSTOP: ${px(v.price - t.dir * RoomStats.stopAtr * v.atr)} (${RoomStats.stopAtr} ATR)\nNível real mais próximo a favor: ${px(t.target)}\nSAÍDA: no alvo, no stop, em até 5 minutos ou quando a equipe virar.") +
            "\n" + (if (Crypto.coins[coin].first == "BTCUSDT") "Medido (teste, candle fechado, custo de US$ 6,40 por BTC): este plano, entrando quando a equipe muda de lado, teve " + String.format(java.util.Locale("pt", "BR"), "%+.2f", RoomStats.teamNet) + " por operação a 1 BTC, com " + Math.round(RoomStats.teamWin * 100) + "% no lucro (antes do custo: " + String.format(java.util.Locale("pt", "BR"), "%+.2f", RoomStats.teamNet + RoomStats.cost) + "). Com o seu custo de US$ " + String.format(java.util.Locale("pt", "BR"), "%.2f: %+.2f", Prefs(this).costBtc, RoomStats.teamNet + RoomStats.cost - Prefs(this).costBtc) + " (alvo e stop sem derrapagem). A leitura do candle em formação, que esta tela faz, não foi medida." else measured("1m"))
        p.rooms.text = v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda" }
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); io.shutdownNow(); super.onDestroy() }
    override fun onPause() { h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); super.onPause() }
    override fun onResume() { super.onResume(); h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); h.post(pollScalp); h.post(pollSwing) }
}
