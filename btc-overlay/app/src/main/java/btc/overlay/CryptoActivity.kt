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
    private var coin = 1; private var mode = 0; private var gen = 0; private var tf = 0
    private val tfs = listOf("1h" to "H1", "4h" to "H4", "1d" to "D1"); private var swingViews: List<RoomsView?> = listOf(null, null, null)
    private lateinit var align: TextView; private lateinit var ladder: LadderView; private lateinit var outlook: TextView
    private lateinit var coinBtn: TextView; private lateinit var scalp: Pane; private lateinit var swing: Pane
    private val pollScalp = object : Runnable { override fun run() { if (mode != 1) fetch(false); h.postDelayed(this, 2_000) } }
    private val pollSwing = object : Runnable { override fun run() { if (mode != 0) fetch(true); h.postDelayed(this, 20_000) } }

    private fun pane(title: String, stroke: Int): Pane {
        val hud = HudView(this); val story = text("", 14f, Theme.ACCENT, Theme.MEDIUM)
        val plan = text("", 14f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; val rooms = text("", 12.5f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        val c = card(stroke = stroke).apply { addView(text(title, 13f, stroke, Theme.BOLD).apply { letterSpacing = 0.12f }); addView(hud, lp(top = 6)); addView(story, lp(top = 6)); addView(plan, lp(top = 10)); addView(rooms, lp(top = 10)) }
        return Pane(c, hud, story, plan, rooms)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scalp = pane("SCALP M1 · leitura a cada 2 s", Theme.ACCENT); swing = pane("SWING TRADE · entrada, stop e saída", Color.parseColor("#38BDF8"))
        align = text("", 13f, Theme.TEXT, Theme.BOLD).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; ladder = LadderView(this); outlook = text("", 13.5f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(4).toFloat(), 1f) }
        swing.card.addView(text("TEMPO GRÁFICO DO PLANO", 11f, Color.parseColor("#38BDF8"), Theme.BOLD).apply { letterSpacing = 0.12f }, 1, lp(top = 8))
        swing.card.addView(segmented(tfs.map { it.second }, 0) { tf = it; showSwing() }, 2, lp(top = 6))
        swing.card.addView(align, 3, lp(top = 10))
        swing.card.addView(text("PARA ONDE O PREÇO ESTÁ INDO", 11f, Color.parseColor("#38BDF8"), Theme.BOLD).apply { letterSpacing = 0.12f }, lp(top = 14))
        swing.card.addView(outlook, lp(top = 6)); swing.card.addView(ladder, lp(top = 8))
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
                addView(text("O preço é o da Binance: em outra corretora ele difere um pouco e o spread é outro — confira entrada, stop e alvo no gráfico da sua corretora antes de operar. O lado é a maioria dos 150 traders das salas (vantagem de 4 votos). Medido só no Bitcoin, fora da amostra: no scalp a equipe perde em média cerca de US$ 5 por operação a 1 BTC depois do custo; no swing de 1 hora o resultado variou de −20 a +9 conforme o tempo segurado, sem vantagem demonstrada. Para as outras moedas não existe medição. Entrada, stop e saída são níveis calculados dos candles (ATR e máximas/mínimas recentes), não previsões.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6))
            }, lp(top = 14))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
        restart()
    }

    private fun restart() {
        gen++; coinBtn.text = "Moeda: ${Crypto.coins[coin].second} (${Crypto.coins[coin].first}) ▾"
        scalp.card.visibility = if (mode != 1) View.VISIBLE else View.GONE; swing.card.visibility = if (mode != 0) View.VISIBLE else View.GONE
        for (p in listOf(scalp, swing)) { p.hud.set(0, 0, 0, "CARREGANDO", ""); p.story.text = ""; p.plan.text = ""; p.rooms.text = "" }
        swingViews = listOf(null, null, null); align.text = ""; outlook.text = ""; ladder.set(Double.NaN, Double.NaN, Double.NaN, 0, emptyList(), emptyList())
        h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); h.post(pollScalp); h.post(pollSwing)
    }
    private fun px(x: Double) = if (x.isNaN()) "–" else String.format(br, if (x >= 1000) "%,.1f" else if (x >= 1) "%,.3f" else "%,.5f", x)

    private fun load(sym: String, interval: String): Pair<RoomsView?, Boolean> {
        var body: String? = null
        for (host in listOf("https://api.binance.com", "https://data-api.binance.vision")) {
            body = runCatching { (URL("$host/api/v3/klines?symbol=$sym&interval=$interval&limit=200").openConnection() as HttpURLConnection).run {
                connectTimeout = 4000; readTimeout = 4000; try { inputStream.bufferedReader().readText() } finally { disconnect() } } }.getOrNull()
            if (body != null) break
        }
        return runCatching { Rooms.evaluate(Crypto.parseKlines(body ?: "").let { if (interval == "1m") it else it.dropLast(1) }, System.currentTimeMillis(), emptyMap()) }.getOrNull() to (body == null)      // swing reads closed candles only, like the lab
    }

    private fun fetch(sw: Boolean) {
        val g = gen; val sym = Crypto.coins[coin].first; val busy = if (sw) busySwing else busyScalp
        if (!busy.compareAndSet(false, true)) return          // the last request has not come back: never queue another behind it
        io.execute { try {
            if (!sw) { val (v, off) = load(sym, "1m"); h.post { if (g == gen) show(scalp, v, false, off) } }
            else { val r = tfs.map { load(sym, it.first) }; h.post { if (g == gen) { swingViews = r.map { it.first }; offlineSwing = r.all { it.second }; showSwing() } } }
        } finally { busy.set(false) } }
    }
    private var offlineSwing = false
    /** What the lab measured for this coin and timeframe, in one honest line. */
    private fun measured(iv: String): String { val sym = Crypto.coins[coin].first; val m = btc.engine.CoinStats.table["$sym/$iv"] ?: return "\nMedição: não há para $sym neste tempo gráfico."
        return String.format(java.util.Locale("pt", "BR"), "\nMedido (%s, %s): %.0f operações, %.0f%% no lucro, média bruta %+.2f%%, líquida %+.2f%% com custo suposto de %.2f%%.%s", sym, iv, m[0], m[1] * 100, m[2], m[3], btc.engine.CoinStats.costPct, if (m[0] < 100) " Poucas operações: é ruído, não prova." else if (iv == "1d") " Verificado: no D1 o ganho veio da alta do mercado; ficar comprado pelos mesmos dias rendeu igual ou mais. Não é vantagem do sinal." else "") }
    private val busyScalp = java.util.concurrent.atomic.AtomicBoolean(false); private val busySwing = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Swing pane for the chosen timeframe, plus how the three timeframes line up. */
    private fun showSwing() {
        val v = swingViews.getOrNull(tf); show(swing, v, true, offlineSwing)
        val teams = swingViews.map { it?.team() }
        val main = teams.getOrNull(tf)?.dir ?: 0; val same = teams.count { it != null && it.dir != 0 && it.dir == main }
        align.text = tfs.indices.joinToString("   ") { k -> tfs[k].second + " " + (teams[k]?.let { if (it.dir > 0) "▲ COMPRA" else if (it.dir < 0) "▼ VENDA" else "· NEUTRO" } ?: "–") } +
            (if (main == 0) "\nSem lado no ${tfs[tf].second}." else "\n$same de 3 tempos gráficos a favor" + (if (same == 3) " — alinhados" else if (same == 1) " — só o ${tfs[tf].second}: cuidado" else "")) + measured(tfs[tf].first)
        if (v == null) { outlook.text = ""; ladder.set(Double.NaN, Double.NaN, Double.NaN, 0, emptyList(), emptyList()); return }
        val t = v.team(); val s = Crypto.swing(v, t)
        outlook.text = Crypto.outlook(v, t, s, tfs[tf].second).joinToString("\n") { "• $it" }
        ladder.set(v.price, s?.stop ?: Double.NaN, s?.target ?: Double.NaN, t.dir, v.levelsUp, v.levelsDown)
    }

    private fun show(p: Pane, v: RoomsView?, sw: Boolean, offline: Boolean) {
        if (v == null) { p.hud.set(0, 0, 0, if (offline) "SEM CONEXÃO" else "SEM DADOS", ""); p.story.text = ""; p.plan.text = "Sem leitura agora: nenhum nível é mostrado."; p.rooms.text = ""; return }
        val t = v.team(); val name = Crypto.coins[coin].second
        p.hud.set(t.dir, t.buy, t.sell, t.label, "$name ${px(v.price)} · ${t.buy}×${t.sell}")
        p.story.text = t.story
        val s = Crypto.swing(v, t)
        p.plan.text = if (!sw) (if (t.dir == 0) "Sem lado: aguarde a equipe decidir."
                else "LADO ATUAL: ${t.label} (leitura contínua, não é sinal novo) · preço ${px(v.price)}\nALVO: ${px(v.price + t.dir * RoomStats.targetAtr * v.atr)} (${RoomStats.targetAtr} ATR)\nSTOP: ${px(v.price - t.dir * RoomStats.stopAtr * v.atr)} (${RoomStats.stopAtr} ATR)\nNível real mais próximo a favor: ${px(t.target)}\nSAÍDA: no alvo, no stop, em até 5 minutos ou quando a equipe virar.")
            else if (s == null) "A equipe está sem lado neste tempo gráfico. Aguarde."
            else "ENTRADA: ${if (s.dir > 0) "COMPRA" else "VENDA"} perto de ${px(s.entry)}\nSTOP: ${px(s.stop)} (2 ATR · risco de ${px(s.risk)} por unidade)\nSAÍDA NO ALVO: ${px(s.target)} (ganho de ${px(s.reward)} por unidade)\nSAIA ANTES se a equipe virar de lado neste tempo gráfico."
        p.rooms.text = v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda" }
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); io.shutdownNow(); super.onDestroy() }
    override fun onPause() { h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); super.onPause() }
    override fun onResume() { super.onResume(); h.removeCallbacks(pollScalp); h.removeCallbacks(pollSwing); h.post(pollScalp); h.post(pollSwing) }
}
