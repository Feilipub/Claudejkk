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
import btc.engine.Board
import btc.engine.BoardView
import btc.engine.NcStage
import oraculo.app.Ui.dp
import oraculo.app.Ui.dpi
import oraculo.app.Ui.lp
import oraculo.app.Ui.tv
import kotlin.math.abs

/**
 * The floating window that stays over the broker's app: the recommendation of the expiry on screen, the chance it rests on, what the
 * payout requires and how long until the candle opens. It can be dragged, shrunk to two lines, switched between the assets and the
 * expiries, and closed. It only shows what the engines published to [Hub]; it needs the "display over other apps" permission, which
 * the user grants by hand in the system settings.
 */
class Floats(private val ctx: Context, private val prefs: Prefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var root: Root? = null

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

    /** Opens or closes the window to match the settings; called when the engines start and whenever a setting changes. */
    fun sync() { val want = prefs.window && allowed(); if (want && root == null) open() else if (!want && root != null) close(); update() }

    private fun open() { val m = ctx.resources.displayMetrics
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START
            x = prefs.windowX.let { if (it < 0) ctx.dpi(8) else it }.coerceIn(0, m.widthPixels - ctx.dpi(60)); y = prefs.windowY.let { if (it < 0) ctx.dpi(90) else it }.coerceIn(0, m.heightPixels - ctx.dpi(60)) }
        val r = Root(ctx, { dx, dy -> p.x = (p.x + dx).coerceIn(0, m.widthPixels - ctx.dpi(60)); p.y = (p.y + dy).coerceIn(0, m.heightPixels - ctx.dpi(60)); runCatching { wm.updateViewLayout(root, p) } },
            { prefs.setWindowPos(p.x, p.y) }, { runCatching { ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } })
        if (runCatching { wm.addView(r, p) }.isSuccess) root = r }
    fun close() { root?.let { runCatching { wm.removeView(it) } }; root = null }

    /** Redraws the window from the last published state. Runs on the main thread. */
    fun update() { val r = root ?: return; fill(ctx, r, prefs, Hub.views[prefs.asset], Hub.running,
        onAsset = { prefs.asset = if (prefs.asset == "BTCUSDT") "XAUUSD" else "BTCUSDT"; update() }, onExpiry = { prefs.expiry = (prefs.expiry + 1) % Board.HORIZONS; update() },
        onSmall = { prefs.windowSmall = !prefs.windowSmall; update() }, onClose = { prefs.window = false; close() }) }

    companion object {
        /** Builds the content of the window inside [root]. Pure layout over the published view, so it can be rendered without a device. */
        fun fill(c: Context, root: LinearLayout, prefs: Prefs, v: BoardView?, running: Boolean, onAsset: () -> Unit, onExpiry: () -> Unit, onSmall: () -> Unit, onClose: () -> Unit) { with(c) {
            val sym = prefs.asset; val small = prefs.windowSmall; val h = prefs.expiry; val f = v?.forecasts?.getOrNull(h); val side = v?.side(h) ?: 0; val wd = dpi(if (small) 178 else 214)
            val edge = if (v == null) Ui.GOLD else if (v.block != null) Ui.WARN else if (side != 0) Ui.callColor(side) else Ui.GOLD; val strong = side != 0 && f != null && f.level >= 2
            root.removeAllViews(); root.orientation = LinearLayout.VERTICAL; root.setPadding(dpi(10), dpi(7), dpi(8), dpi(if (small) 7 else 9))
            root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf((Ui.PANEL2 and 0xFFFFFF) or (0xF2 shl 24), (Ui.BG and 0xFFFFFF) or (0xF2 shl 24))).apply { cornerRadius = dp(7f); setStroke(dpi(if (strong) 3 else if (side != 0) 2 else 1), edge) }
            fun key(t: String, color: Int, on: () -> Unit) = tv(t, 12f, color, Ui.BOLD).apply { gravity = Gravity.CENTER; minWidth = dpi(30); setPadding(dpi(7), dpi(5), dpi(7), dpi(5)); isClickable = true; setOnClickListener { on() }
                background = GradientDrawable().apply { cornerRadius = dp(8f); setColor((color and 0xFFFFFF) or (0x24 shl 24)) } }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(tv(if (small) "" else "ORÁCULO", 10f, Ui.GOLD, Ui.DISPLAY).apply { letterSpacing = 0.12f; maxLines = 1 }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(key(if (sym == "BTCUSDT") "BTC" else "OURO", Ui.INK, onAsset)); addView(key("${Board.EXPIRY[h]}m", Ui.CYAN, onExpiry), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(4) })
                addView(key(if (small) "+" else "–", Ui.MUTED, onSmall), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(4) })
                addView(key("×", Ui.MUTED, onClose), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { leftMargin = dpi(4) }) }
            root.addView(head, LinearLayout.LayoutParams(wd, Ui.WRAP))
            fun line(t: CharSequence, size: Float, color: Int, bold: Boolean = false, top: Int = 3, max: Int = 1) = root.addView(tv(t, size, color, if (bold) Ui.BOLD else Ui.REGULAR).apply { maxLines = max; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(wd, Ui.WRAP).apply { topMargin = dpi(top) })
            if (v == null) { line(if (running) "conectando…" else "motores desligados", 12f, Ui.MUTED, true, 5); return }
            if (v.block != null) { line("BLOQUEADO", if (small) 14f else 17f, Ui.WARN, true, 5); line(v.block!!, 10f, Ui.MUTED, false, 3, if (small) 1 else 3); return }
            if (f == null) { line("sem previsão ainda", 13f, Ui.MUTED, true, 5); return }
            // the conclusion is always one of the two sides; its strength and what that strength hit in the test grade it
            val bd = Assets.lab(sym).hz.getOrNull(h)?.bands?.getOrNull(f.level); val hit = bd?.takeIf { it[0] > 0 }?.let { it[1] / it[0] }; val be = 1 / (1 + v.payout)
            root.addView(tv(Ui.arrow(side) + f.callLabel, if (small) 17f else 22f, Ui.callColor(side), Ui.DISPLAY).apply { maxLines = 1 }, LinearLayout.LayoutParams(wd, Ui.WRAP).apply { topMargin = dpi(5) })
            line((if (f.expiry == 1) "vela ${f.candleLabel}" else "${if (side > 0) "acima" else "abaixo"} em ${f.expiry} min") + " · força ${f.strength}", if (small) 10.5f else 12f, if (f.level >= 2) Ui.GOLD else Ui.INK, true)
            if (small) { line("abre em ${v.secondsLeft}s" + (hit?.let { " · teste " + Ui.pct(it, 1) } ?: ""), 10f, Ui.MUTED); return }
            if (hit != null) line("acerto medido ${Ui.pct(hit, 1)} · equilíbrio ${Ui.pct(be, 1)}", 10.5f, if (hit > be) Ui.GOLD else Ui.MUTED, hit > be, 5)
            line(when (f.stage) { NcStage.FINAL -> "PREVISÃO FINAL"; NcStage.LIVE -> "ao vivo"; else -> "antecipada" } + " · abre " + Ui.hm(f.target) + " em ${v.secondsLeft}s", 10.5f, if (f.stage == NcStage.FINAL) Ui.CYAN else Ui.MUTED, f.stage == NcStage.FINAL)
            line("${f.inFavour} de ${f.active} especialistas a favor · ${f.deptsInFavour} de 4 dept.", 10f, Ui.MUTED)
            v.lastSettled.getOrNull(h)?.let { s -> line("anterior: " + s.f.callLabel.lowercase() + " · veio " + (if (s.outcome > 0) "verde" else if (s.outcome < 0) "vermelha" else "empate") + (if (s.outcome == 0) "" else if (s.f.side == s.outcome) " ✓" else " ✗"), 10f, if (s.outcome == 0) Ui.MUTED else if (s.f.side == s.outcome) Ui.UP else Ui.DOWN) }
            line("previsão sobre velas da Binance · não é ordem", 9.5f, Ui.DIM, false, 4)
        } }
    }
}
