package btc.overlay.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import btc.engine.TonyComm
import btc.engine.TonyOpState
import btc.engine.TonyPhase
import btc.engine.TonyProfile
import btc.engine.TonyRecord
import btc.engine.TonyTarget
import btc.overlay.OverlayService
import btc.overlay.Prefs
import btc.overlay.TonyLive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

private val T_BR = Locale("pt", "BR")
private val T_GOLD = Color.parseColor("#E8C15A")
private val T_GOLD_DIM = Color.parseColor("#8A7333")
private val T_INK = Color.parseColor("#F6F1E4")
private val T_MUTED = Color.parseColor("#B9AE96")
private val T_BLACK = Color.parseColor("#070604")
private fun ta(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)
private fun TextView.tput(s: CharSequence) { if (!TextUtils.equals(text, s)) text = s }
private fun View.tshow(on: Boolean) { val v = if (on) View.VISIBLE else View.GONE; if (visibility != v) visibility = v }

/**
 * Tony's mark: a photograph of real neon tubes cut to a disc, his initial over it in the neon script, and a gold ring. The ring carries the
 * activity: it turns slowly while he reads the market and flashes when he speaks. No film, game or person is pictured.
 */
private class TonyAvatar(ctx: Context) : View(ctx) {
    private val photo: Bitmap? = Miami.photo(ctx, "tony_neon.jpg")
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Miami.script(ctx); textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private val m = Matrix(); private val box = android.graphics.RectF()
    var tint = T_GOLD; var angle = 0f; var live = false; var flash = 0f
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { val b = photo ?: return; val s = maxOf(w.toFloat() / b.width, h.toFloat() / b.height)
        m.reset(); m.setScale(s, s); m.postTranslate((w - b.width * s) / 2f, (h - b.height * s) / 2f); disc.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) } }
    override fun onDraw(c: Canvas) { val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f; val r = s * 0.44f
        if (photo == null) { disc.color = Color.parseColor("#2A0F33") }; c.drawCircle(cx, cy, r, disc)
        ink.textSize = s * 0.74f; ink.setShadowLayer(s * 0.12f, 0f, 0f, Miami.PINK); c.drawText("T", cx - s * 0.02f, cy + s * 0.25f, ink)
        ring.strokeWidth = s * 0.05f; ring.color = ta(tint, 90); c.drawCircle(cx, cy, r, ring)
        box.set(cx - r, cy - r, cx + r, cy + r); ring.color = if (live) tint else ta(tint, 120); ring.strokeWidth = s * 0.07f; if (live) c.drawArc(box, angle, 80f, false, ring)
        if (flash > 0f) { ring.color = ta(Color.WHITE, (flash * 230).toInt()); c.drawCircle(cx, cy, r, ring) } }
}

/** Strength of the move: speed of the last three candles in ATR per candle, centre = still, right = in favour. */
private class TonyStrength(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); var value = Float.NaN; var good = Theme.BUY; var bad = Theme.SELL
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val r = h / 2f; val mid = w / 2f
        p.color = ta(T_MUTED, 50); c.drawRoundRect(0f, 0f, w, h, r, r, p); if (value.isNaN()) return
        val x = mid + (value / 1.5f).coerceIn(-1f, 1f) * mid; p.color = if (value >= 0f) good else bad; c.drawRoundRect(min(mid, x), 0f, maxOf(mid, x), h, r, r, p)
        p.color = T_INK; c.drawRect(mid - 1f, 0f, mid + 1f, h, p) }
}

private class TonyGrip(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T_GOLD; strokeWidth = 1.6f * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); for (i in 1..3) { val k = i * 0.2f + 0.1f; c.drawLine(w * (1f - k), h * 0.88f, w * 0.88f, h * (1f - k), p) } }
}

/**
 * The floating window of TRADER TONY, the second operation mode. Black and gold, apart from the neon windows of the normal mode. It shows
 * only what [TonyLive] carries: his state, his last message, the operation he follows (a recommendation and a position simulated from
 * reference prices, unless the user marked a real one), the dialogue, and his own settings. It never sends an order.
 */
class TonyWindow(ctx: Context, private val prefs: Prefs) : FrameLayout(ctx), FloatWindow {
    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val refreshers = ArrayList<() -> Unit>(); private var opOpen = false
    override var onMinimize: (() -> Unit)? = null
    override var onCycleSize: (() -> Unit)? = null
    /** A setting of Tony changed in the window. */
    var onSettings: (() -> Unit)? = null
    var onHistory: (() -> Unit)? = null
    /** The user says he really entered (true) or left (false) the operation. */
    var onReal: ((Boolean) -> Unit)? = null

    private val avatar = TonyAvatar(ctx)
    private val nameTv = tv(13f, T_GOLD, Miami.deco(ctx)).apply { text = "TRADER TONY"; letterSpacing = 0.08f; maxLines = 1 }
    private val subTv = tv(10f, T_MUTED, Theme.MEDIUM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val pillTv = tv(12f, T_INK, Theme.BOLD).apply { maxLines = 1 }
    private val liveTv = tv(12f, Theme.BUY, Theme.BOLD).apply { maxLines = 1 }
    private val bandTv = tv(14f, T_BLACK, Theme.BOLD).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(dpi(8), dpi(5), dpi(8), dpi(5)); letterSpacing = 0.04f
        setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
    private val bandBg = GradientDrawable().apply { cornerRadius = dp(8f) }
    private val msgTv = tv(12.5f, T_INK, Theme.REGULAR).apply { setLineSpacing(dp(2f), 1f) }
    private val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val cells = Array(9) { tv(10f, T_MUTED, Theme.MEDIUM) to tv(13f, T_INK, Theme.BOLD).apply { fontFeatureSettings = Theme.TNUM; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP) } }
    private val detailTv = tv(11f, T_MUTED, Theme.REGULAR).apply { setLineSpacing(dp(2f), 1f) }
    private val strengthCap = tv(10f, T_MUTED, Theme.MEDIUM); private val strength = TonyStrength(ctx)
    private val scanTv = tv(11f, T_MUTED, Theme.REGULAR).apply { setLineSpacing(dp(2f), 1f) }
    private val sourcesTv = tv(11f, T_MUTED, Theme.REGULAR).apply { setLineSpacing(dp(2f), 1f) }
    private val realRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val enteredBtn = chip("ENTREI DE VERDADE") { onReal?.invoke(true) }; private val leftBtn = chip("SAÍ DE VERDADE") { onReal?.invoke(false) }
    private val statsTv = tv(11f, T_INK, Theme.REGULAR).apply { setLineSpacing(dp(2f), 1f) }
    private val talkCap = cap("DIÁLOGO"); private val talkTv = tv(11f, T_MUTED, Theme.REGULAR).apply { setLineSpacing(dp(3f), 1f) }
    private val recordTv = tv(10.5f, Color.parseColor("#FBBF24"), Theme.MEDIUM).apply { setLineSpacing(dp(2f), 1f) }
    private val footTv = tv(10f, T_GOLD_DIM, Theme.MEDIUM).apply { text = "Tony recomenda · você executa no MetaTrader · nunca envia ordens" }
    private val settings = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dpi(14)); overScrollMode = View.OVER_SCROLL_NEVER }
    private val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val titles = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    override val handle: View get() = header
    override val grip: View = TonyGrip(ctx)
    private val hhmmss = SimpleDateFormat("HH:mm:ss", T_BR)
    private val main = Handler(Looper.getMainLooper()); private var lastMsgAt = 0L; private var flashUntil = 0L; private var hasData = false
    private val loop = object : Runnable { override fun run() { val now = System.currentTimeMillis(); avatar.angle = (avatar.angle + 9f) % 360f; avatar.flash = ((flashUntil - now) / 1200f).coerceIn(0f, 1f); avatar.live = hasData; avatar.invalidate(); main.postDelayed(this, 110) } }

    override var minimized = false
        set(v) { field = v; for (x in listOf<View>(titles, liveTv, buttons, bandTv, msgTv, scroll, grip)) x.tshow(!v); pillTv.tshow(v); setPadding(dpi(if (v) 6 else 10), dpi(if (v) 5 else 8), dpi(if (v) 10 else 10), dpi(if (v) 5 else 6)) }

    init {
        background = GradientDrawable().apply { cornerRadius = dp(14f); colors = intArrayOf(Color.parseColor("#F5120E06"), Color.parseColor("#F5050403")); orientation = GradientDrawable.Orientation.TOP_BOTTOM; setStroke(dpi(1) + 1, T_GOLD) }
        alpha = prefs.tonyAlpha.coerceIn(40, 100) / 100f
        titles.addView(nameTv); titles.addView(subTv)
        for ((g, f) in listOf<Pair<String, () -> Unit>>("⚙" to { settings.tshow(settings.visibility != View.VISIBLE); if (settings.visibility == View.VISIBLE) scroll.scrollTo(0, 0) }, "☰" to { onHistory?.invoke() }, "⤢" to { onCycleSize?.invoke() }, "–" to { onMinimize?.invoke() }))
            buttons.addView(tv(16f, T_GOLD, Theme.BOLD).apply { text = g; gravity = Gravity.CENTER; isClickable = true; setOnClickListener { f() } }, LinearLayout.LayoutParams(dpi(27), dpi(32)))
        header.addView(avatar, LinearLayout.LayoutParams(dpi(36), dpi(36)))
        header.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dpi(8) })
        header.addView(pillTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8) })
        header.addView(liveTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dpi(4) })
        header.addView(buttons)
        bandTv.background = bandBg
        col.addView(header); col.addView(bandTv, lp(6)); col.addView(msgTv, lp(6))
        // three columns of label over value
        for (r in 0 until 3) grid.addView(LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL
            for (k in 0 until 3) addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(cells[r * 3 + k].first); addView(cells[r * 3 + k].second) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }, lp(if (r == 0) 0 else 6))
        realRow.addView(enteredBtn, LinearLayout.LayoutParams(0, dpi(32), 1f)); realRow.addView(leftBtn, LinearLayout.LayoutParams(0, dpi(32), 1f).apply { marginStart = dpi(6) })
        buildSettings()
        body.addView(settings); body.addView(grid, lp(6)); body.addView(detailTv, lp(6)); body.addView(realRow, lp(8))
        body.addView(strengthCap, lp(8)); body.addView(strength, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(6)).apply { topMargin = dpi(3) })
        body.addView(scanTv, lp(8)); body.addView(sourcesTv, lp(6)); body.addView(statsTv, lp(8)); body.addView(talkCap, lp(10)); body.addView(talkTv, lp(3)); body.addView(recordTv, lp(10)); body.addView(footTv, lp(6))
        scroll.addView(body); col.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dpi(4) })
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(grip, LayoutParams(dpi(26), dpi(26), Gravity.BOTTOM or Gravity.END))
        minimized = false; set(null, false, Double.NaN)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); main.removeCallbacks(loop); main.post(loop) }
    override fun onDetachedFromWindow() { main.removeCallbacksAndMessages(null); super.onDetachedFromWindow() }

    private fun tv(size: Float, color: Int, face: Typeface) = TextView(context).apply { textSize = size; setTextColor(color); typeface = face; includeFontPadding = false }
    private fun cap(s: String) = tv(10f, T_GOLD, Theme.BOLD).apply { text = s; letterSpacing = 0.12f }
    private fun lp(top: Int) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(top) }
    private fun chip(label: String, onTap: () -> Unit) = tv(11f, T_GOLD, Theme.BOLD).apply { text = label; gravity = Gravity.CENTER; maxLines = 1; setPadding(dpi(8), 0, dpi(8), 0)
        background = GradientDrawable().apply { cornerRadius = dp(9f); setColor(Color.parseColor("#22E8C15A")); setStroke(dpi(1), T_GOLD_DIM) }; isClickable = true; setOnClickListener { onTap() } }

    // ---- Tony's own settings, in his window. They are his alone: nothing of the normal mode is read or written here ----
    private fun option(label: String, value: () -> String, onTap: () -> Unit): View = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(tv(11.5f, T_INK, Theme.MEDIUM).apply { text = label }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val c = chip(value()) {}; c.setOnClickListener { onTap(); refreshers.forEach { it() }; onSettings?.invoke() }; refreshers += { c.tput(value()) }
        addView(c, LinearLayout.LayoutParams(dpi(118), dpi(30))) }
    private fun onOff(b: Boolean) = if (b) "LIGADO" else "DESLIGADO"
    private fun buildSettings() { val s = settings
        s.addView(cap("CONFIGURAÇÕES DO TONY"))
        s.addView(option("Ativo", { prefs.tonyAsset + (if (opOpen) " (em operação)" else "") }) { if (!opOpen) prefs.tonyAsset = if (prefs.tonyAsset == "BTCUSDT") "XAUUSD" else "BTCUSDT" }, lp(6))
        s.addView(option("Perfil", { TonyProfile.entries[prefs.tonyProfile.coerceIn(0, 2)].label.uppercase() }) { prefs.tonyProfile = (prefs.tonyProfile.coerceIn(0, 2) + 1) % 3 }, lp(5))
        s.addView(option("Som", { onOff(prefs.tonySound) }) { prefs.tonySound = !prefs.tonySound }, lp(5))
        s.addView(option("Vibração", { onOff(prefs.tonyVibrate) }) { prefs.tonyVibrate = !prefs.tonyVibrate }, lp(5))
        s.addView(option("Intensidade das falas", { listOf("DISCRETO", "NORMAL", "INTENSO")[prefs.tonyIntensity.coerceIn(0, 2)] }) { prefs.tonyIntensity = (prefs.tonyIntensity + 1) % 3 }, lp(5))
        s.addView(option("Mostrar preços", { onOff(prefs.tonyShowPrices) }) { prefs.tonyShowPrices = !prefs.tonyShowPrices }, lp(5))
        s.addView(option("Mostrar alvos", { onOff(prefs.tonyShowTargets) }) { prefs.tonyShowTargets = !prefs.tonyShowTargets }, lp(5))
        s.addView(option("Mostrar estatísticas", { onOff(prefs.tonyShowStats) }) { prefs.tonyShowStats = !prefs.tonyShowStats }, lp(5))
        s.addView(option("Transparência", { "${prefs.tonyAlpha}%" }) { prefs.tonyAlpha = if (prefs.tonyAlpha <= 60) 100 else prefs.tonyAlpha - 10; alpha = prefs.tonyAlpha / 100f }, lp(5))
        s.addView(option("Histórico e desempenho", { "ABRIR" }) { onHistory?.invoke() }, lp(5))
        s.addView(option("Trader Tony", { "DESATIVAR" }) { prefs.tonyMode = false; runCatching { context.startService(Intent(context, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD)) } }, lp(5))
        s.addView(tv(10.5f, T_MUTED, Theme.REGULAR).apply { text = "Trocar o perfil no meio de uma operação não muda a operação aberta: ela segue com os parâmetros com que foi aberta. O ativo só troca sem operação aberta. Desativar volta ao modo normal; nada do Tony é apagado."; setLineSpacing(dp(2f), 1f) }, lp(6))
        s.addView(View(context).apply { setBackgroundColor(T_GOLD_DIM) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(1)).apply { topMargin = dpi(8); bottomMargin = dpi(4) })
    }

    private fun px(x: Double, btc: Boolean) = if (x.isNaN() || x.isInfinite()) "–" else String.format(T_BR, if (btc) "%,.0f" else "%,.2f", x)
    private fun sg(x: Double, btc: Boolean) = if (x.isNaN() || x.isInfinite()) "–" else String.format(T_BR, if (btc) "%+,.0f" else "%+,.2f", x)
    private fun n1(x: Double) = if (x.isNaN()) "–" else String.format(T_BR, "%.1f", x)
    private fun cell(i: Int, label: String, value: String, color: Int = T_INK) { cells[i].first.tput(label); cells[i].second.tput(value); cells[i].second.setTextColor(color) }
    private fun target(t: TonyTarget?, btc: Boolean, off: Double, active: Boolean, done: Boolean): String = if (t == null) "–" else (if (done) "✓ " else if (active) "● " else "") + px(t.price + off, btc)

    /**
     * Draws [live]. [reconnecting] = the feed is reconnecting. [offset] = broker minus Binance when MetaTrader is being read (NaN otherwise):
     * prices are then shown as the broker's, and the header says which price is on the screen.
     */
    fun set(live: TonyLive?, reconnecting: Boolean, offset: Double) {
        val sym = prefs.tonyAsset; val btc = sym == "BTCUSDT"; val prof = TonyProfile.entries[prefs.tonyProfile.coerceIn(0, 2)]
        val v = live?.view; val op = v?.op; val off = if (offset.isNaN()) 0.0 else offset; val now = System.currentTimeMillis()
        val blocked = live?.blocked.orEmpty().ifEmpty { if (live == null) "aguardando os primeiros dados do mercado" else if (reconnecting) "reconectando" else "" }
        hasData = live != null && blocked.isEmpty(); opOpen = op != null
        subTv.tput(prof.label + " · " + sym + " · M1 · " + (if (!btc) "corretora" else if (offset.isNaN()) "Binance" else "MT5"))
        liveTv.tput("●"); liveTv.setTextColor(if (hasData) Theme.BUY else Theme.SELL)
        // band: what Tony is doing, in one line
        val side = if (op != null) (if (op.dir > 0) "COMPRA" else "VENDA") else ""
        val (band, color) = when {
            v == null || (!hasData && op == null) -> "SEM LEITURA DO MERCADO" to Theme.IDLE
            op != null -> (side + " · " + op.state.label) to (if (op.state == TonyOpState.RISCO || op.state == TonyOpState.ENFRAQUECENDO) Theme.REVERSAL else if (op.state == TonyOpState.INVALIDADA) Theme.EXIT else if (op.dir > 0) Theme.BUY else Theme.SELL)
            v.phase == TonyPhase.ENTRY_CANDIDATE -> ("OPORTUNIDADE · " + (if (v.side > 0) "COMPRA" else if (v.side < 0) "VENDA" else "")) to T_GOLD
            v.phase == TonyPhase.TRADE_CLOSED || v.phase == TonyPhase.EXIT_PENDING -> "OPERAÇÃO ENCERRADA · PROCURANDO A PRÓXIMA" to T_GOLD
            else -> "ANALISANDO O MERCADO" to T_GOLD_DIM }
        bandTv.tput(band); bandBg.setColor(color); bandTv.setTextColor(if (color == T_GOLD_DIM || color == Theme.IDLE) T_INK else T_BLACK); avatar.tint = if (op != null) color else T_GOLD
        pillTv.tput(if (op != null) side + " " + px(op.entry + off, btc) + " · " + sg(op.pnl, btc) else if (!hasData) "TONY · sem leitura" else if (v?.phase == TonyPhase.ENTRY_CANDIDATE) "TONY · oportunidade" else "TONY · analisando"); pillTv.setTextColor(if (op != null) color else T_GOLD)
        // main message: the last thing he said, command first
        // a "no data" message is only the headline while there is no data: once the market is being read again the last real message comes back
        val last = live?.talk?.lastOrNull { !(hasData && it.comm == TonyComm.DADOS) }
        if (last != null && last.time != lastMsgAt) { lastMsgAt = last.time; flashUntil = now + 1200; msgTv.alpha = 0.2f; msgTv.animate().alpha(1f).setDuration(350).start() }
        msgTv.tput(when { blocked.isNotEmpty() && op == null -> SpannableStringBuilder(blocked.replaceFirstChar { it.uppercase() } + ".").also { it.setSpan(ForegroundColorSpan(Color.parseColor("#FBBF24")), 0, it.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            last == null -> SpannableStringBuilder("Tony está lendo o mercado e ainda não viu entrada que passe nos critérios. " + (when (prof) { TonyProfile.MODERADO -> "No perfil Moderado isso foi cerca de 1 entrada por dia no teste."; TonyProfile.AGRESSIVO -> "No perfil Agressivo foram cerca de 13 entradas por dia no teste."; else -> "No perfil Contínuo ele entra sempre que o escritório de 500 capangas tem um lado (cerca de 300 por dia no teste); os primeiros 70 candles são de aquecimento." } + " Para entradas o tempo todo, escolha o perfil Contínuo em ⚙.")).also { it.setSpan(ForegroundColorSpan(T_MUTED), 0, it.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            else -> SpannableStringBuilder().also { b -> val c0 = b.length; b.append(last.command + "."); b.setSpan(StyleSpan(Typeface.BOLD), c0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (last.line.isNotEmpty()) { val l0 = b.length; b.append(" " + last.line); b.setSpan(ForegroundColorSpan(T_GOLD), l0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); b.setSpan(StyleSpan(Typeface.ITALIC), l0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                if (last.reason.isNotEmpty()) { val r0 = b.length; b.append("\n" + last.reason); b.setSpan(ForegroundColorSpan(T_MUTED), r0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                if (blocked.isNotEmpty()) { val w0 = b.length; b.append("\nAtenção: $blocked. Gerencie pela corretora."); b.setSpan(ForegroundColorSpan(Color.parseColor("#FBBF24")), w0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } } })
        // the operation
        val prices = prefs.tonyShowPrices; val targets = prefs.tonyShowTargets
        grid.tshow(op != null && (prices || targets)); detailTv.tshow(op != null); realRow.tshow(op != null || v?.closed != null)
        if (op != null) { val o = op.op; val tg = o.targets; val secs = ((now - o.time) / 1000).coerceAtLeast(0)
            cell(0, "Agora", if (prices) px(op.price + off, btc) else "oculto"); cell(1, "Entrada", if (prices) px(op.entry + off, btc) else "oculto"); cell(2, "Stop", if (prices) px(op.stop + off, btc) else "oculto", Theme.SELL)
            for (k in 0 until 3) { val t = tg.getOrNull(k); cell(3 + k, if (t == null) "Alvo ${k + 1}" else "Alvo ${k + 1} · ${n1(t.r)} R", if (targets) target(t, btc, off, o.active == k, k == 0 && o.t1Done) else "oculto", if (o.active == k) T_GOLD else T_INK) }
            cell(6, "Resultado bruto", sg(op.pnl, btc), if (op.pnl >= 0) Theme.BUY else Theme.SELL); cell(7, "Tempo", String.format(Locale.US, "%d:%02d", secs / 60, secs % 60)); cell(8, "Falta p/ alvo", if (targets) px(op.distanceToTarget, btc) else "oculto")
            val b = StringBuilder()
            b.append(op.label.replaceFirstChar { it.uppercase() }).append('.')
            if (o.real) b.append(" Entrada informada: ").append(px(o.realEntry, btc)).append('.')
            if (targets) { b.append("\nAlvo em vigor: ").append(o.target.name).append(' ').append(px(o.target.price + off, btc)).append(" · ").append(op.probabilityText).append('.')
                if (!op.zoneLow.isNaN() && !op.zoneHigh.isNaN()) b.append("\nZona de alcance provável: ").append(px(op.zoneLow + off, btc)).append(" a ").append(px(op.zoneHigh + off, btc)).append(" (metade central dos casos medidos).")
                if (op.target != op.initialTarget) b.append("\nAlvo inicial ").append(px(op.initialTarget + off, btc)).append(", atualizado para ").append(px(op.target + off, btc)).append('.') }
            if (prices) b.append("\nInvalidação: fechamento além de ").append(px(op.invalidation + off, btc)).append('.')
            if (op.estimatedBarsHigh > 0) b.append("\nDuração estimada: ").append(op.estimatedBarsLow).append(" a ").append(op.estimatedBarsHigh).append(" candles (medianas do passado), ").append(op.bars).append(" decorridos.")
            b.append("\nMomentum: ").append(op.momentum.label).append(if (op.momentumFor) ", a favor" else ", contra").append(" · risco de reversão ").append(op.reversalRisk.risk).append(" · volatilidade (ATR) ").append(px(op.volatility, btc)).append('.')
            b.append("\nCusto estimado de ida e volta: ").append(n1(o.cost)).append(" por unidade, ainda não descontado do resultado acima.")
            detailTv.tput(b) }
        enteredBtn.tshow(op != null && !op.op.real); leftBtn.tshow(op?.op?.real == true || (op == null && v?.closed?.let { !it.simulated && it.realExit.isNaN() } == true))
        // strength of the move
        val sp = live?.speed ?: Double.NaN; strength.value = sp.toFloat(); strength.invalidate()
        strengthCap.tput(if (sp.isNaN()) "FORÇA DO MOVIMENTO · sem leitura" else "FORÇA DO MOVIMENTO · " + String.format(T_BR, "%+.2f", sp) + " ATR por candle" + (if (op != null) " a favor da operação" else "") + " · aceleração " + String.format(T_BR, "%+.2f", live?.accel ?: Double.NaN))
        // the scanner: what he watches next. While an operation is open it is never recommended
        val sc = v?.scanner
        scanTv.tshow(v != null)
        if (v != null) scanTv.tput((if (op != null) "PRÓXIMA NO RADAR (não é recomendação enquanto a atual estiver aberta): " else "RADAR: ") +
            (if (sc == null) "nenhuma oportunidade que passe nos critérios agora." else sc.label + " · nota de qualidade " + String.format(T_BR, "%.0f", sc.score * 100) + "/100 (não é chance de acerto). " + sc.reason) +
            "\nRegime: " + (v.regime?.label ?: "–") + " · " + (v.momentum?.label ?: "–") + ".")
        // sources: what the rest of the app says, and where Tony disagrees
        val cs = v?.consensus
        sourcesTv.tshow(cs != null)
        if (cs != null && v != null) { fun d(x: Int) = if (x > 0) "compra" else if (x < 0) "venda" else "neutro"
            sourcesTv.tput("FONTES: " + (if (!cs.available) "sem leitura das salas" else "salas ${d(cs.roomsDir)} · consenso revisado ${d(cs.superDir)} · ${cs.buyN} grupos na compra, ${cs.sellN} na venda") +
                " · Oráculo " + (if (cs.oracleDir == 2) "sem leitura" else d(cs.oracleDir)) + (if (cs.mindsBuy >= 0) " · mentes ${cs.mindsBuy} compra / ${cs.mindsSell} venda" else "") + "." +
                (if (v.disagreesOracle) " Tony discorda do Oráculo." else "") + (if (v.disagreesRooms) " Tony discorda das salas." else "") + (if (cs.veto.isNotEmpty()) " Veto: ${cs.veto}." else "") +
                (if (v.modulesDown.isNotEmpty()) " Módulos sem resposta neste instante: " + v.modulesDown.joinToString(", ") + "." else "")) }
        // statistics of his journal for this asset
        val st = live?.stats
        statsTv.tshow(prefs.tonyShowStats)
        statsTv.tput(if (st == null || st.closed == 0) "HISTÓRICO NESTE APARELHO: nenhuma operação encerrada ainda." + (if (st != null) " Oportunidades analisadas: ${st.analysed} · entradas: ${st.entries}." else "") else
            "HISTÓRICO NESTE APARELHO (" + (if (st.real > 0) "${st.real} reais informadas, o resto simulado" else "simulado por preço de referência") + ", com custo): ${st.closed - st.unknown} op. · " +
                (if (st.hitRate.isNaN()) "–" else String.format(T_BR, "%.0f%%", st.hitRate * 100)) + " com lucro · líquido " + sg(st.net, btc) + " por unidade · por op. " + sg(st.expectancy, false) +
                (if (st.unknown > 0) " · ${st.unknown} sem resultado conhecido, fora da soma" else "") + ". Analisadas: ${st.analysed} · entradas: ${st.entries}.")
        // dialogue, newest first
        val talk = live?.talk.orEmpty(); talkCap.tshow(talk.size > 1); talkTv.tshow(talk.size > 1)
        if (talk.size > 1) talkTv.tput(talk.asReversed().drop(1).take(12).joinToString("\n") { m -> hhmmss.format(Date(m.time)) + "  " + m.comm.label + " — " + m.command + (if (m.line.isNotEmpty()) ". " + m.line else "") })
        // what the lab measured, beside him, always
        val rec = TonyRecord.of(sym, prof)
        recordTv.tput(if (rec == null) "MEDIDO: $sym não foi medido em laboratório. Aqui o Tony usa um modelo neutro e não mostra frequência de alvo." else
            "MEDIDO EM TESTE (${prof.label}, ${rec.period}): ${rec.ops} operações, ${n1(rec.perDay)} por dia · " + String.format(T_BR, "%.0f%%", rec.hit * 100) + " com lucro · " + String.format(T_BR, "%+.2f ± %.2f", rec.net, rec.netSe) + " por operação depois do custo de US$ 6,40 (" + String.format(T_BR, "%+.2f", rec.gross) + " antes)." +
                (if (rec.paysCost) "" else " Não paga o custo: não há evidência de que o Tony dê lucro.") + " Com o stop pago no fechamento do candle: " + String.format(T_BR, "%+.2f", rec.netStopAtClose) + ".")
        refreshers.forEach { it() }
    }
}
