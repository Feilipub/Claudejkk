package btc.overlay

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.RoomStats
import btc.engine.Rooms
import btc.engine.RoomsDesk
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import java.util.Locale

/** SALAS DE OPERAÇÃO: the three rooms, their fifty traders each, every rule and every live vote. */
class RoomsActivity : Activity() {
    private val h = Handler(Looper.getMainLooper()); private val br = Locale("pt", "BR")
    private lateinit var status: TextView; private lateinit var roomHead: TextView; private lateinit var list: LinearLayout
    private val voteViews = ArrayList<TextView>(); private var room = 0
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        status = text("", 14f, Theme.TEXT, Theme.MEDIUM).apply { setLineSpacing(dpi(3).toFloat(), 1f) }
        roomHead = text("", 13f, Theme.TEXT, Theme.MEDIUM); list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(text("Salas de operação", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("Três salas com 50 traders cada. Cada trader é um agente com uma regra fixa e parâmetros próprios; o voto dele é calculado dos candles reais do momento. São agentes de regras, não pessoas: nenhum nome ou opinião de trader real é usado. Quando a regra não tem dados, o trader se abstém.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
            addView(card().apply {
                addView(text("Agora (${prefs.symbol})", 15f, Theme.TEXT, Theme.MEDIUM)); addView(status, lp(top = 8))
                addView(button(if (prefs.roomsVisible) "Esconder a faixa flutuante das salas" else "Mostrar a faixa flutuante das salas", Theme.ACCENT, Theme.ACCENT, false) {
                    prefs.roomsVisible = !prefs.roomsVisible
                    if (LiveState.running) startService(Intent(this@RoomsActivity, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)); recreate() }, lp(top = 12, h = 44))
            }, lp(top = 14))
            addView(card(stroke = android.graphics.Color.parseColor("#78350F"), fill = android.graphics.Color.parseColor("#1C1408")).apply {
                addView(text("O que o laboratório mediu", 15f, android.graphics.Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(text("BTCUSDT M1 real, teste fora da amostra (fev–dez 2026), custo de US$ 6,40 por operação a 1 BTC: os alertas das salas acertaram 36% depois do custo e perderam em média US$ 5,16 por operação (cerca de 5 centavos no lote 0,01). Antes do custo o resultado médio foi de +US$ 1,24: existe um pequeno sinal, menor que o spread. A duração de cada alerta (1, 2 ou 5 minutos) é a que foi menos ruim no histórico daquela combinação de salas. A leitura do candle em formação não foi medida. As salas informam; não garantem resultado.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6))
            }, lp(top = 14))
            addView(card().apply {
                addView(text("Traders", 15f, Theme.TEXT, Theme.MEDIUM))
                addView(segmented(Rooms.names.map { "Sala $it" }, 0) { room = it; build() }, lp(top = 10))
                addView(roomHead, lp(top = 10)); addView(list, lp(top = 6))
            }, lp(top = 14))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
        build()
    }

    private fun build() {
        list.removeAllViews(); voteViews.clear()
        for (t in Rooms.traders.filter { it.room == room }) {
            val st = RoomStats.traders[t.id]
            val measured = if (st == null) "sem medição" else String.format(br, "acerto medido %.1f%% em %,d chamadas", st.second * 100, st.first)
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(7), 0, dpi(7))
                addView(text("${t.code} · ${t.style}\n${t.rule} · $measured", 12f, Theme.MUTED, Theme.REGULAR), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val v = text("–", 12f, Theme.MUTED, Theme.BOLD).apply { minWidth = dpi(74); gravity = android.view.Gravity.END }
                voteViews += v; addView(v)
            })
        }
        refresh()
    }

    private fun refresh() {
        val live = LiveState.rooms[Prefs(this).symbol]; val v = live?.view?.takeIf { System.currentTimeMillis() - it.time < 15_000 }
        if (v == null) { status.text = if (LiveState.running) "Aguardando dados: as salas precisam de 140 candles de M1." else "A central está parada. Inicie a central para ver as salas ao vivo."
            roomHead.text = Rooms.focus[room]; voteViews.forEach { it.text = "–"; it.setTextColor(Theme.MUTED) }; return }
        val op = live.op
        val line = if (op != null) (if (op.dir > 0) "COMPRA" else "VENDA") + " — " + RoomsDesk.label(op.minutes) + " · faltam " + ((op.end - System.currentTimeMillis()) / 1000).coerceAtLeast(0) + " s"
            else if (v.dir == 0) "AGUARDE: salas sem lado definido" else "Lado " + (if (v.dir > 0) "COMPRA" else "VENDA") + " mantido, sem novo sinal"
        status.text = line + "\n" + v.rooms.joinToString("\n") { "Sala ${it.name}: ${it.label} · ${it.buy} compra, ${it.sell} venda, ${it.neutral} neutros, ${50 - it.buy - it.sell - it.neutral} sem dados" } +
            (live.last?.let { "\nÚltimo alerta: ${it.text} (${it.why})" } ?: "")
        val r = v.rooms[room]; roomHead.text = "Sala ${r.name}: ${r.focus}"
        r.votes.forEachIndexed { k, t -> val tv = voteViews.getOrNull(k) ?: return@forEachIndexed
            tv.text = if (!t.available) "SEM DADOS" else if (t.dir > 0) "COMPRA" else if (t.dir < 0) "VENDA" else "NEUTRO"
            tv.setTextColor(if (!t.available) Theme.MUTED else if (t.dir > 0) Theme.BUY else if (t.dir < 0) Theme.SELL else Theme.TEXT) }
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { h.removeCallbacks(tick); super.onPause() }
}
