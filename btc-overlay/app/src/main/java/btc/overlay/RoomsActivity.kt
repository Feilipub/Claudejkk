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
import btc.overlay.ui.HudView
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
    private fun br(x: Double) = String.format(Locale("pt", "BR"), "%+.2f", x).replace("-", "−").replace("+", "+US$ ").replace("−", "−US$ ")
    private val h = Handler(Looper.getMainLooper()); private val br = Locale("pt", "BR")
    private lateinit var status: TextView; private lateinit var roomHead: TextView; private lateinit var list: LinearLayout
    private val voteViews = ArrayList<TextView>(); private var room = 0; private lateinit var hud: HudView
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
            hud = HudView(this@RoomsActivity)
            addView(card().apply {
                addView(text("Agora (${prefs.symbol})", 15f, Theme.TEXT, Theme.MEDIUM)); addView(hud, lp(top = 6)); addView(status, lp(top = 8))
                addView(button(if (prefs.roomsVisible) "Esconder a faixa flutuante das salas" else "Mostrar a faixa flutuante das salas", Theme.ACCENT, Theme.ACCENT, false) {
                    prefs.roomsVisible = !prefs.roomsVisible
                    if (LiveState.running) startService(Intent(this@RoomsActivity, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)); recreate() }, lp(top = 12, h = 44))
            }, lp(top = 14))
            addView(card(stroke = android.graphics.Color.parseColor("#78350F"), fill = android.graphics.Color.parseColor("#1C1408")).apply {
                addView(text("O que o laboratório mediu", 15f, android.graphics.Color.parseColor("#FBBF24"), Theme.MEDIUM))
                addView(text("BTCUSDT M1 real, teste fora da amostra (fev–dez 2026), custo de US$ 6,40 por operação a 1 BTC: os alertas das salas acertaram " + Math.round(RoomStats.deskWin * 100) + "% depois do custo e tiveram em média " + br(RoomStats.deskGross - RoomStats.cost) + " por operação com alvo de 2 ATR, stop de 1 ATR e sem fechar na virada das salas (US$ 5,16 na primeira versão; cerca de 4 centavos no lote 0,01). Antes do custo o resultado médio foi de " + br(RoomStats.deskGross) + ": existe um pequeno sinal, menor que o spread, e ele depende de sair exatamente no stop. Saindo no fechamento do candle que tocou o stop, o resultado antes do custo cai para " + br(RoomStats.deskGrossStopClose) + "; contando só os casos em que esse fechamento é pior, para " + br(RoomStats.deskGrossStopWorse) + ". São cenários, não limites: a saída real pode ser pior. Por hora do dia o bruto ficou entre " + br(RoomStats.hourLow) + " e " + br(RoomStats.hourHigh) + "; nenhuma hora paga US$ 6,40. Seguindo todos os alertas, " + Math.round(RoomStats.lossDays * 100) + "% dos dias do teste fecharam no prejuízo; em mercado parado o alvo fica menor que o custo e toda operação perde. Com o seu custo de US$ " + String.format(java.util.Locale("pt", "BR"), "%.2f", Prefs(this@RoomsActivity).costBtc) + " (Configurações › Avisos), o resultado médio com stop exato seria " + br(RoomStats.deskGross - Prefs(this@RoomsActivity).costBtc) + " por operação. A duração de cada alerta (1, 2 ou 5 minutos) é a que foi menos ruim no histórico daquela combinação de salas. A leitura do candle em formação não foi medida. As salas informam; não garantem resultado.", 13f, Theme.TEXT, Theme.REGULAR), lp(top = 6))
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
            val measured = if (st == null) "sem medição" else String.format(br, "lucro depois do custo em %.1f%% de %,d chamadas (segurando 2 min, teste)", st.second * 100, st.first)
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
        if (v == null) { status.text = if (live?.op != null) (if (live.op.dir > 0) "COMPRA" else "VENDA") + " · DADOS ATRASADOS · gerencie pela corretora" else if (LiveState.running) "Aguardando dados: as salas precisam de 140 candles de M1." else "A central está parada. Inicie a central para ver as salas ao vivo."
            roomHead.text = Rooms.focus[room]; voteViews.forEach { it.text = "–"; it.setTextColor(Theme.MUTED) }; hud.set(0, 0, 0, "AGUARDANDO", ""); return }
        val op = live.op
        (live.team ?: v.team()).let { hud.set(it.dir, it.buy, it.sell, it.label, "${it.buy} × ${it.sell}") }
        val line = if (op != null) (if (op.dir > 0) "COMPRA" else "VENDA") + " — " + RoomsDesk.label(op.minutes) + " · faltam " + ((op.end - System.currentTimeMillis()) / 1000).coerceAtLeast(0) + " s"
            else if (v.dir == 0) "AGUARDE: salas sem lado definido" else (if (v.plan == null) "SEM INSTRUÇÃO: combinação sem histórico medido" else "SEM ENTRADA NOVA: salas seguem em " + (if (v.dir > 0) "COMPRA" else "VENDA"))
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
