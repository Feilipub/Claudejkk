package oraculo.app

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import btc.engine.NcStage
import btc.engine.Opportunity
import btc.engine.StationView
import oraculo.app.Ui.dp
import oraculo.app.Ui.dpi
import oraculo.app.Ui.lp
import oraculo.app.Ui.tv
import kotlin.math.abs

/**
 * The two floating windows that stay over the broker's app: one per engine (0 = Supreme Scalping, 1 = Next Candle). Each can be
 * dragged, shrunk to one line, switched between the two assets and closed. They only show what the engines published to [Hub];
 * they need the "display over other apps" permission, which the user grants by hand in the system settings.
 */
class Floats(private val ctx: Context, private val prefs: Prefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val roots = arrayOfNulls<Root>(2); private val params = arrayOfNulls<WindowManager.LayoutParams>(2)

    /** A container that lets its buttons take taps and turns any drag into a move of the whole window. */
    class Root(c: Context, private val onMove: (Int, Int) -> Unit, private val onDrop: () -> Unit, private val onTap: () -> Unit) : LinearLayout(c) {
        private var x0 = 0f; private var y0 = 0f; private var lx = 0f; private var ly = 0f; private var moving = false; private val slop = ViewConfiguration.get(c).scaledTouchSlop
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean { when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; lx = x0; ly = y0; moving = false }
            MotionEvent.ACTION_MOVE -> if (abs(e.rawX - x0) > slop || abs(e.rawY - y0) > slop) { moving = true; return true } }; return false }
        override fun onTouchEvent(e: MotionEvent): Boolean { when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; lx = x0; ly = y0; moving = false }
            MotionEvent.ACTION_MOVE -> { if (!moving && (abs(e.rawX - x0) > slop || abs(e.rawY - y0) > slop)) moving = true
                if (moving) { onMove((e.rawX - lx).toInt(), (e.rawY - ly).toInt()); lx = e.rawX; ly = e.rawY } }
            MotionEvent.ACTION_UP -> if (moving) onDrop() else onTap()
            MotionEvent.ACTION_CANCEL -> if (moving) onDrop() }; return true }
    }

    fun allowed() = Settings.canDrawOverlays(ctx)

    /** Opens or closes each window to match the settings; called when the engines start and whenever a setting changes. */
    fun sync() { for (k in 0..1) { val want = prefs.window(k) && allowed()
        if (want && roots[k] == null) open(k) else if (!want && roots[k] != null) shut(k) }; update() }

    private fun open(k: Int) { val m = ctx.resources.displayMetrics
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START
            x = prefs.windowX(k).let { if (it < 0) ctx.dpi(8) else it }.coerceIn(0, m.widthPixels - ctx.dpi(60)); y = prefs.windowY(k).let { if (it < 0) ctx.dpi(90 + k * 190) else it }.coerceIn(0, m.heightPixels - ctx.dpi(60)) }
        val r = Root(ctx, { dx, dy -> p.x = (p.x + dx).coerceIn(0, m.widthPixels - ctx.dpi(60)); p.y = (p.y + dy).coerceIn(0, m.heightPixels - ctx.dpi(60)); runCatching { wm.updateViewLayout(roots[k], p) } },
            { prefs.setWindowPos(k, p.x, p.y) }, { runCatching { ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("screen", k + 1)) } })
        if (runCatching { wm.addView(r, p) }.isSuccess) { roots[k] = r; params[k] = p } }
    private fun shut(k: Int) { roots[k]?.let { runCatching { wm.removeView(it) } }; roots[k] = null; params[k] = null }
    fun close() { for (k in 0..1) shut(k) }

    /** Redraws the open windows from the last published state. Runs on the main thread. */
    fun update() { for (k in 0..1) { val r = roots[k] ?: continue; fill(ctx, r, k, prefs, Hub.views[prefs.asset], Hub.running,
        onAsset = { prefs.asset = if (prefs.asset == "BTCUSDT") "XAUUSD" else "BTCUSDT"; update() }, onSmall = { prefs.setWindowSmall(k, !prefs.windowSmall(k)); update() }, onClose = { prefs.setWindow(k, false); shut(k) }) } }

    companion object {
        val titles = listOf("SCALPING", "NEXT CANDLE")
        /** Builds the content of window [k] inside [root]. Pure layout over the published view, so it can be rendered without a device. */
        fun fill(c: Context, root: LinearLayout, k: Int, prefs: Prefs, v: StationView?, running: Boolean, onAsset: () -> Unit, onSmall: () -> Unit, onClose: () -> Unit) { with(c) {
            val sym = prefs.asset; val small = prefs.windowSmall(k); val accent = if (k == 0) Ui.GOLD else Ui.CYAN
            val f = v?.next; val s = v?.signal
            val edge = if (v == null) Ui.LINE else if (k == 0) Ui.actionColor(s!!.action) else if (f != null) Ui.dirColor(f.call) else Ui.LINE
            root.removeAllViews(); root.orientation = LinearLayout.VERTICAL; root.setPadding(dpi(10), dpi(7), dpi(8), dpi(if (small) 7 else 9))
            root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf((Ui.PANEL2 and 0xFFFFFF) or (0xF2 shl 24), (Ui.BG and 0xFFFFFF) or (0xF2 shl 24))).apply { cornerRadius = dp(7f); setStroke(dpi(1), if (edge == Ui.LINE) Ui.GOLD else edge) }
            fun key(t: String, color: Int, on: () -> Unit) = tv(t, 12f, color, Ui.BOLD).apply { gravity = Gravity.CENTER; minWidth = dpi(30); setPadding(dpi(7), dpi(5), dpi(7), dpi(5)); isClickable = true; setOnClickListener { on() }
                background = GradientDrawable().apply { cornerRadius = dp(8f); setColor((color and 0xFFFFFF) or (0x24 shl 24)) } }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(tv(if (small && k == 1) "NEXT" else titles[k], 10f, Ui.GOLD, Ui.DISPLAY).apply { letterSpacing = 0.12f; maxLines = 1 }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(key(if (sym == "BTCUSDT") "BTC" else "OURO", Ui.INK, onAsset), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(8) })
                addView(key(if (small) "+" else "–", Ui.MUTED, onSmall), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(4) })
                addView(key("×", Ui.MUTED, onClose), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(4) }) }
            root.addView(head, LinearLayout.LayoutParams(dpi(if (small) 176 else 204), Ui.WRAP))
            fun line(t: CharSequence, size: Float, color: Int, bold: Boolean = false, top: Int = 3, max: Int = 1) = root.addView(tv(t, size, color, if (bold) Ui.BOLD else Ui.REGULAR).apply { maxLines = max; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(dpi(if (small) 176 else 204), Ui.WRAP).apply { topMargin = dpi(top) })
            if (v == null) { line(if (running) "conectando…" else "motores desligados", 12f, Ui.MUTED, true, 5); return }
            if (k == 0) { s!!
                root.addView(tv(s.action, if (small) 14f else 17f, Ui.actionColor(s.action), Ui.DISPLAY).apply { maxLines = 2 }, LinearLayout.LayoutParams(dpi(if (small) 176 else 204), Ui.WRAP).apply { topMargin = dpi(5) })
                if (small) { line(Ui.px(v.price, sym) + " · score " + s.score, 10.5f, Ui.INK); return }
                line(Ui.px(v.price, sym) + " · score " + s.score + (if (v.forming) " · vela aberta" else ""), 11f, Ui.INK)
                if (v.opportunity != Opportunity.NONE) line(v.opportunity.label, 9.5f, if (v.opportunity == Opportunity.INVALID) Ui.EXIT else Ui.CYAN, true)
                if (v.guided != null) { if (s.dir != 0) { line("entrada " + Ui.px(v.guided!!.entry, sym) + " · " + Ui.sg(v.guided!!.pnl, sym), 11f, if (v.guided!!.pnl >= 0) Ui.UP else Ui.DOWN, true, 5); line("sai quando os modelos virarem", 10f, Ui.MUTED) } }
                else if (s.dir != 0) { if (!s.stop.isNaN()) line("stop " + Ui.px(s.stop, sym), 11f, Ui.EXIT, true, 5)
                    if (s.targets.isNotEmpty()) line("alvos " + s.targets.joinToString(" · ") { Ui.px(it.price, sym) }, 11f, Ui.UP, true) else line("sem espaço para alvo", 10.5f, Ui.MUTED)
                    if (s.timeText.isNotEmpty()) line("tempo " + s.timeText, 10f, Ui.MUTED) }
                if (s.reason.isNotEmpty()) line(s.reason, 10f, Ui.MUTED, false, 5, 2)
                line("reversão ${v.reversalScore} · ${v.reversalBand}", 10f, if (v.reversalScore >= 70) Ui.WARN else Ui.DIM, false, 4)
            } else {
                if (f == null) { line("sem previsão", 13f, Ui.WARN, true, 5); if (!small) line(v.nextNote, 10f, Ui.MUTED, false, 3, 3); return }
                val left = ((f.target - v.time) / 1000).coerceIn(0, 60)
                line("PRÓXIMA: " + f.callLabel, if (small) 14f else 17f, Ui.dirColor(f.call), true, 5)
                line("C ${Ui.pct(f.up)} · V ${Ui.pct(f.down)} · N ${Ui.pct(f.neutral)}", if (small) 10.5f else 11.5f, Ui.INK, true)
                if (small) return
                line("confiança " + f.confidence.lowercase() + (if (f.uncertain) " · modelos divergem" else ""), 10.5f, when (f.confidence) { "MUITO ALTA", "ALTA" -> Ui.GOLD; "MODERADA" -> Ui.CYAN; else -> Ui.MUTED }, true, 5)
                line(when (f.stage) { NcStage.FINAL -> "final"; NcStage.LIVE -> "ao vivo"; else -> "antecipada" } + " · abre " + Ui.hm(f.target) + " em ${left}s", 10.5f, Ui.MUTED)
                line("corpo provável " + Ui.px(f.bodyLow, sym) + " a " + Ui.px(f.bodyHigh, sym), 10f, Ui.MUTED)
                if (v.quality.grade < 2) line("dados " + v.quality.label.lowercase(), 10f, Ui.WARN, true)
                line("previsão, não confirmação", 9.5f, Ui.DIM, false, 4)
            }
        } }
    }
}
