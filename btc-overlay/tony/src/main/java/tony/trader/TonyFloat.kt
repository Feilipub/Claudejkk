package tony.trader

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import btc.engine.TonyComm
import btc.engine.TonyPhase
import btc.engine.TonyProfile
import tony.trader.Kit.dp
import tony.trader.Kit.dpi
import tony.trader.Kit.lp
import tony.trader.Kit.tv
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

/**
 * Tony's own floating window: stays over the broker's app with the command, the price and the levels of the open operation.
 * It belongs to this application alone and needs the "display over other apps" permission, which only the user can grant.
 * Drag by the header; "–" shrinks it to a pill and a tap on the pill opens it again; "⤢" changes the size; "↗" opens the app.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class TonyFloat(private val ctx: Context, private val prefs: TonyPrefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
    private var attached = false; private var angle = 0f; private var built = -1
    private val hms = SimpleDateFormat("HH:mm:ss", Kit.BR)
    private val widths = intArrayOf(200, 250, 310)
    // views of the open layout
    private lateinit var avatar: TonyAvatar; private lateinit var status: TextView; private lateinit var band: TextView; private lateinit var price: TextView
    private lateinit var grid: LinearLayout; private lateinit var say: TextView; private lateinit var why: TextView; private lateinit var enter: TextView; private lateinit var exit: TextView; private lateinit var pill: TextView

    companion object { fun allowed(ctx: Context) = Settings.canDrawOverlays(ctx) }

    fun show() { if (attached || !allowed(ctx)) return
        params.x = prefs.floatX.coerceAtLeast(0); params.y = prefs.floatY.coerceAtLeast(0); build()
        runCatching { wm.addView(root, params); attached = true }; update() }
    fun hide() { if (!attached) return; runCatching { wm.removeView(root) }; attached = false }
    val showing get() = attached

    private fun drag(v: View, onTap: (() -> Unit)?) { val slop = ViewConfiguration.get(ctx).scaledTouchSlop; var x0 = 0f; var y0 = 0f; var px = 0; var py = 0; var moved = false
        v.setOnTouchListener { _, e -> when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; px = params.x; py = params.y; moved = false }
            MotionEvent.ACTION_MOVE -> { val dx = e.rawX - x0; val dy = e.rawY - y0; if (moved || abs(dx) > slop || abs(dy) > slop) { moved = true
                val m = ctx.resources.displayMetrics; params.x = (px + dx.toInt()).coerceIn(0, (m.widthPixels - root.width).coerceAtLeast(0)); params.y = (py + dy.toInt()).coerceIn(0, (m.heightPixels - root.height).coerceAtLeast(0))
                if (attached) runCatching { wm.updateViewLayout(root, params) } } }
            MotionEvent.ACTION_UP -> { if (moved) { prefs.floatX = params.x; prefs.floatY = params.y } else onTap?.invoke() }
        }; true } }
    private fun icon(s: String, onClick: () -> Unit) = ctx.tv(s, 15f, Kit.GOLD, Kit.BOLD).apply { gravity = Gravity.CENTER; isClickable = true; setOnClickListener { onClick() } }
    private fun relayout() { build(); if (attached) runCatching { wm.updateViewLayout(root, params) }; update() }

    private fun build() { val min = prefs.floatMin; val key = if (min) 9 else prefs.floatSize.coerceIn(0, 2); if (key == built) return; built = key; root.removeAllViews()
        if (min) { root.background = null
            pill = ctx.tv("TONY", 12f, Kit.INK, Kit.BOLD).apply { setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(14), ctx.dpi(8)); maxLines = 1; background = GradientDrawable().apply { cornerRadius = ctx.dp(20f); setColor(Kit.a(Kit.BLACK, 235)); setStroke(ctx.dpi(1), Kit.GOLD) } }
            drag(pill) { prefs.floatMin = false; relayout() }; root.addView(pill); return }
        val w = ctx.dpi(widths[key]); val small = key == 0
        root.background = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(Kit.a(Kit.BLACK, 240)); setStroke(ctx.dpi(1), Kit.GOLD_DIM) }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(8), ctx.dpi(6), ctx.dpi(2), ctx.dpi(4)) }
        avatar = TonyAvatar(ctx); head.addView(avatar, LinearLayout.LayoutParams(ctx.dpi(30), ctx.dpi(30)))
        head.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL
            addView(ctx.tv("TRADER TONY", 12.5f, Kit.GOLD, Kit.deco(ctx)).apply { maxLines = 1 })
            status = ctx.tv("", 9f, Kit.MUTED, Kit.BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }; addView(status) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dpi(7) })
        val b = ctx.dpi(30)
        head.addView(icon("⤢") { prefs.floatSize = (prefs.floatSize + 1) % 3; relayout() }, LinearLayout.LayoutParams(b, b))
        head.addView(icon("↗") { runCatching { ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } }, LinearLayout.LayoutParams(b, b))
        head.addView(icon("–") { prefs.floatMin = true; relayout() }, LinearLayout.LayoutParams(b, b))
        drag(head, null); root.addView(head, LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT))
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(10), 0, ctx.dpi(10), ctx.dpi(10)) }
        band = ctx.tv("", if (small) 15f else 18f, Kit.INK, Kit.BOLD).apply { gravity = Gravity.CENTER; setPadding(0, ctx.dpi(6), 0, ctx.dpi(6)); background = GradientDrawable().apply { cornerRadius = ctx.dp(9f) } }; body.addView(band, ctx.lp(2))
        price = ctx.tv("", if (small) 13f else 15f, Kit.INK, Kit.BOLD).apply { fontFeatureSettings = "tnum"; gravity = Gravity.CENTER }; body.addView(price, ctx.lp(6))
        grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }; body.addView(grid, ctx.lp(4))
        say = ctx.tv("", 11.5f, Kit.GOLD).apply { setTypeface(typeface, Typeface.ITALIC); maxLines = if (small) 2 else 3; ellipsize = android.text.TextUtils.TruncateAt.END }; body.addView(say, ctx.lp(6))
        why = ctx.tv("", 10.5f, Kit.MUTED).apply { maxLines = if (small) 2 else 4; ellipsize = android.text.TextUtils.TruncateAt.END }; body.addView(why, ctx.lp(3))
        val acts = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun act(label: String, color: Int, entered: Boolean) = ctx.tv(label, 11f, color, Kit.BOLD).apply { gravity = Gravity.CENTER; background = GradientDrawable().apply { cornerRadius = ctx.dp(9f); setStroke(ctx.dpi(1), color); setColor(Color.TRANSPARENT) }; isClickable = true
            setOnClickListener { val s = TonyHub.service; val p = TonyHub.view?.price ?: Double.NaN
                if (s == null || p.isNaN()) toast("Sem leitura agora") else s.markReal(entered, p) { ok -> toast(if (!ok) "Nada para marcar agora" else (if (entered) "Entrada" else "Saída") + " real marcada a " + Kit.px(p, prefs.asset == "BTCUSDT") + " (preço de referência; ajuste pelo aplicativo se o da corretora foi outro)") } } }
        enter = act("ENTREI", Kit.GOLD, true); exit = act("SAÍ", Kit.SELL, false)
        acts.addView(enter, LinearLayout.LayoutParams(0, ctx.dpi(32), 1f)); acts.addView(exit, LinearLayout.LayoutParams(0, ctx.dpi(32), 1f).apply { marginStart = ctx.dpi(6) }); body.addView(acts, ctx.lp(8))
        root.addView(body, LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
    private fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    private fun line(k: String, v: String, color: Int = Kit.INK) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL
        addView(ctx.tv(k, 11.5f, Kit.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(ctx.tv(v, 11.5f, color, Kit.BOLD).apply { fontFeatureSettings = "tnum" }) }

    /** Called once a second on the main thread: redraws from [TonyHub]. With Tony stopped it says so. */
    fun update() { if (!attached && built < 0) return; val running = TonyHub.running; val v = TonyHub.view?.takeIf { running && it.symbol == prefs.asset }; val st = if (running) TonyHub.status else TonyStatus.PARADO
        val btc = prefs.asset == "BTCUSDT"; val t = v?.tony; val op = t?.op; val bad = st == TonyStatus.INSTAVEL || st == TonyStatus.PARADO
        val (word, color) = when { st == TonyStatus.PARADO -> "TONY PARADO" to Kit.RED; op != null -> (Kit.side(op.dir) + (if (bad) " · SEM DADOS" else "")) to (if (op.dir > 0) Kit.BUY else Kit.SELL); bad -> "SEM DADOS" to Kit.WARN
            st == TonyStatus.PAUSADO -> "PAUSADO" to Kit.MUTED; t?.phase == TonyPhase.ENTRY_CANDIDATE -> "AVALIANDO ENTRADA" to Kit.GOLD; else -> "AGUARDANDO" to Kit.GOLD }
        if (prefs.floatMin) { if (!::pill.isInitialized) return; pill.text = "TONY · " + word + (if (op != null) "  " + Kit.sg(op.pnl, if (btc) 0 else 2) else ""); pill.setTextColor(color); (pill.background as GradientDrawable).setStroke(ctx.dpi(1), color); return }
        if (!::band.isInitialized) return
        angle = (angle + 24f) % 360f; avatar.angle = angle; avatar.live = running && !bad; avatar.tint = color; avatar.invalidate()
        status.text = prefs.asset + " · M1 · " + TonyProfile.entries[prefs.profile.coerceIn(0, 2)].label + " · " + st.label
        band.text = word; band.setTextColor(color); (band.background as GradientDrawable).apply { setColor(Kit.a(color, 36)); setStroke(ctx.dpi(1), Kit.a(color, 150)) }
        price.text = if (v == null) "–" else Kit.px(v.price, btc)
        grid.removeAllViews()
        if (op != null) { val o = op.op; val d0 = if (btc) 0 else 2; val secs = ((System.currentTimeMillis() - o.time) / 1000).coerceAtLeast(0)
            grid.addView(line("Entrada", Kit.px(op.entry, btc)), ctx.lp(3)); grid.addView(line("Stop", Kit.px(op.stop, btc), Kit.SELL), ctx.lp(3))
            o.targets.forEachIndexed { k, tg -> grid.addView(line("Alvo ${k + 1}" + (if (o.active == k) " ◄" else ""), Kit.px(tg.price, btc), if (o.active == k) Kit.GOLD else Kit.MUTED), ctx.lp(3)) }
            grid.addView(line("Resultado bruto", Kit.sg(op.pnl, d0), if (op.pnl >= 0) Kit.BUY else Kit.SELL), ctx.lp(3)); grid.addView(line("Falta p/ alvo · tempo", Kit.n(op.distanceToTarget, d0) + " · " + String.format("%d:%02d", secs / 60, secs % 60)), ctx.lp(3))
            grid.addView(line("Estado", op.state.label), ctx.lp(3)) }
        v?.office?.let { o -> grid.addView(line("Escritório (500)", (if (o.dir == 0) "sem lado" else Kit.side(o.dir)) + " ${o.buy}×${o.sell}", if (o.dir > 0) Kit.BUY else if (o.dir < 0) Kit.SELL else Kit.MUTED), ctx.lp(3)) }
        if (op == null) t?.scanner?.let { sc -> grid.addView(ctx.tv(sc.label, 11.5f, if (sc.dir > 0) Kit.BUY else Kit.SELL, Kit.BOLD), ctx.lp(3)) }
        val m = v?.talk?.lastOrNull { !(v.blocked.isEmpty() && it.comm == TonyComm.DADOS) }
        val note = if (!running) "Abra o aplicativo e ligue o Tony." else v?.blocked.orEmpty().ifEmpty { TonyHub.feedNote }
        if (note.isNotEmpty()) { say.text = ""; say.visibility = View.GONE; why.text = note.replaceFirstChar { it.uppercase() }; why.setTextColor(Kit.WARN) }
        else { why.setTextColor(Kit.MUTED); if (m == null) { say.visibility = View.GONE; why.text = "Lendo o mercado. Sem oportunidade que passe nos critérios." }
            else { say.visibility = if (m.line.isEmpty()) View.GONE else View.VISIBLE; say.text = "“" + m.line + "”"; why.text = hms.format(Date(m.time)) + " · " + m.command + (if (m.reason.isEmpty()) "" else " — " + m.reason) } }
        val canExit = op?.op?.real == true || (op == null && t?.closed?.let { !it.simulated && it.realExit.isNaN() } == true)
        enter.visibility = if (op != null && !op.op.real) View.VISIBLE else View.GONE; exit.visibility = if (canExit) View.VISIBLE else View.GONE; (enter.parent as View).visibility = if (enter.visibility == View.VISIBLE || canExit) View.VISIBLE else View.GONE
    }
}
