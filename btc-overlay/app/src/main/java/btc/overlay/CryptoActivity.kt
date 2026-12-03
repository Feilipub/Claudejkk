package btc.overlay

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.Crypto
import btc.engine.Rooms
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
 * CRIPTOMOEDAS: any listed coin read from Binance's public candles and judged by the same 150 traders,
 * in two modes — scalp on M1 and swing trade on H1 (entry, stop and exit). Reading only: these coins
 * have no calibration, and the price is Binance's, not the broker's.
 */
class CryptoActivity : Activity() {
    private val h = Handler(Looper.getMainLooper()); private val io = Executors.newSingleThreadExecutor(); private val br = Locale("pt", "BR")
    private var coin = 1; private var swing = false; private var gen = 0
    private lateinit var coinBtn: TextView; private lateinit var big: TextView; private lateinit var story: TextView; private lateinit var plan: TextView; private lateinit var rooms: TextView
    private val poll = object : Runnable { override fun run() { fetch(); h.postDelayed(this, if (swing) 20_000 else 2_000) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        big = text("Carregando…", 22f, Theme.TEXT, Theme.BOLD); story = text("", 14f, Theme.ACCENT, Theme.MEDIUM)
        plan = text("", 14f, Theme.TEXT, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }; rooms = text("", 13f, Theme.MUTED, Theme.REGULAR).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        coinBtn = button("", Theme.ACCENT, Theme.ACCENT, false) {
            AlertDialog.Builder(this).setTitle("Criptomoeda").setItems(Crypto.coins.map { "${it.second} (${it.first})" }.toTypedArray()) { _, k -> coin = k; restart() }.show() }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Criptomoedas", 24f, Theme.TEXT, Theme.BOLD))
            addView(coinBtn, lp(top = 14, h = 46))
            addView(segmented(listOf("Scalp (M1)", "Swing trade (H1)"), 0) { swing = it == 1; restart() }, lp(top = 10))
            addView(card().apply { addView(big); addView(story, lp(top = 8)); addView(plan, lp(top = 10)); addView(rooms, lp(top = 10)) }, lp(top = 14))
            addView(card(stroke = android.graphics.Color.parseColor("#78350F"), fill = android.graphics.Color.parseColor("#1C1408")).apply {
                addView(text("Leia antes de usar", 15f, android.graphics.Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(text("O preço é o da Binance, não o da sua corretora. O lado é a maioria dos 150 traders das salas (vantagem de 4 votos). Medido só no Bitcoin, fora da amostra: no scalp a equipe tem lado em 93% do tempo e perde em média US$ 5 por operação a 1 BTC depois do custo; no swing de 1 hora o resultado variou de −20 a +9 conforme o tempo segurado, ou seja, sem vantagem demonstrada. Para as outras moedas não existe medição nenhuma. Entrada, stop e saída são níveis calculados dos candles (ATR e máximas/mínimas recentes), não previsões.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6))
            }, lp(top = 14))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
        restart()
    }

    private fun restart() { gen++; coinBtn.text = "Moeda: ${Crypto.coins[coin].second} (${Crypto.coins[coin].first}) ▾"; big.text = "Carregando…"; story.text = ""; plan.text = ""; rooms.text = ""; h.removeCallbacks(poll); h.post(poll) }
    private fun px(x: Double) = if (x.isNaN()) "–" else String.format(br, if (x >= 1000) "%,.1f" else if (x >= 1) "%,.3f" else "%,.5f", x)

    private fun fetch() {
        val g = gen; val sym = Crypto.coins[coin].first; val sw = swing
        io.execute {
            var body: String? = null
            for (host in listOf("https://api.binance.com", "https://data-api.binance.vision")) {
                body = runCatching { (URL("$host/api/v3/klines?symbol=$sym&interval=${if (sw) "1h" else "1m"}&limit=200").openConnection() as HttpURLConnection).run {
                    connectTimeout = 4000; readTimeout = 4000; try { inputStream.bufferedReader().readText() } finally { disconnect() } } }.getOrNull()
                if (body != null) break
            }
            val cs = body?.let { Crypto.parseKlines(it) } ?: emptyList()
            val v = runCatching { Rooms.evaluate(cs, System.currentTimeMillis(), emptyMap()) }.getOrNull()
            h.post { if (g != gen) return@post
                if (v == null) { big.text = if (body == null) "Sem conexão com a Binance" else "Dados insuficientes"; big.setTextColor(Theme.MUTED); return@post }
                val t = v.team()
                big.text = "${Crypto.coins[coin].second} ${px(v.price)}\n${t.label} · ${t.buy} × ${t.sell}"
                big.setTextColor(if (t.dir > 0) Theme.BUY else if (t.dir < 0) Theme.SELL else Theme.TEXT)
                story.text = t.story
                val s = Crypto.swing(v, t)
                plan.text = if (!sw) (if (t.dir == 0) "Sem lado: aguarde." else "Scalp: lado ${t.label}. Nível mais próximo a favor: ${px(t.target)}. Saia se a equipe virar.")
                    else if (s == null) "Swing: a equipe está sem lado. Aguarde."
                    else "Swing ${if (s.dir > 0) "COMPRA" else "VENDA"}\nEntrada: ${px(s.entry)}\nStop: ${px(s.stop)} (2 ATR, risco de ${px(s.risk)} por unidade)\nSaída no alvo: ${px(s.target)} (ganho de ${px(s.reward)} por unidade)\nSaia antes se a equipe virar de lado."
                rooms.text = v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda" }
            }
        }
    }

    override fun onDestroy() { h.removeCallbacks(poll); io.shutdownNow(); super.onDestroy() }
    override fun onPause() { h.removeCallbacks(poll); super.onPause() }
    override fun onResume() { super.onResume(); h.removeCallbacks(poll); h.post(poll) }
}
