package btc.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import kotlin.math.abs

/**
 * Mode 3's window over MetaTrader: the side of the minute's call, the seconds left to get out and to the next call, and an ENTREI
 * button. Small on purpose: it must not cover the chart. Drag the top to move; tap it to open the Scalp 30s screen.
 */
@SuppressLint("ClickableViewAccessibility")
class Scalp30Float(private val ctx: Context, private val prefs: S30Prefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private fun tv(size: Float, color: Int, bold: Boolean) = TextView(ctx).apply { textSize = size; setTextColor(color); typeface = if (bold) Theme.BOLD else Theme.MEDIUM; includeFontPadding = false; gravity = Gravity.CENTER; fontFeatureSettings = Theme.TNUM; maxLines = 1 }
    private val side = tv(18f, Theme.TEXT, true); private val clock = tv(13f, Theme.TEXT, true); private val sub = tv(10.5f, Theme.MUTED, false)
    private val enter = tv(12f, Color.parseColor("#1F1300"), true).apply { text = "ENTREI"; setPadding(ctx.dpi(10), ctx.dpi(6), ctx.dpi(10), ctx.dpi(6)); background = GradientDrawable().apply { cornerRadius = ctx.dp(9f); setColor(Theme.ACCENT) }
        setOnClickListener { S30Hub.service?.userEntered { ok -> text = if (ok) "ANOTADO" else "ENTREI" } } }
    private val bg = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(Color.parseColor("#F00D0221")); setStroke(ctx.dpi(2), Theme.STROKE) }
    private val head = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; addView(side, LinearLayout.LayoutParams(-2, -2)); addView(clock, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dpi(3) }); addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dpi(2) }) }
    private val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(12), ctx.dpi(8)); background = bg; minimumWidth = ctx.dpi(132)
        addView(head, LinearLayout.LayoutParams(-2, -2)); addView(enter, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dpi(6) }) }
    private val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = prefs.floatX; y = prefs.floatY }
    private var shown = false; private var lastCall = 0L

    init { val slop = ViewConfiguration.get(ctx).scaledTouchSlop; var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        head.setOnTouchListener { _, e -> when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = params.x; oy = params.y; moved = false }
            MotionEvent.ACTION_MOVE -> { if (abs(e.rawX - sx) > slop || abs(e.rawY - sy) > slop) moved = true; if (moved) { params.x = ox + (e.rawX - sx).toInt(); params.y = oy + (e.rawY - sy).toInt(); runCatching { wm.updateViewLayout(root, params) } } }
            MotionEvent.ACTION_UP -> { if (moved) { prefs.floatX = params.x; prefs.floatY = params.y } else runCatching { ctx.startActivity(Intent(ctx, Scalp30Activity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } } }; true } }
    fun show() { if (shown) return; runCatching { wm.addView(root, params); shown = true }; update() }
    fun hide() { if (!shown) return; runCatching { wm.removeView(root) }; shown = false }

    private fun paint(color: Int) { side.setTextColor(color); bg.setStroke(ctx.dpi(2), color) }
    fun update() { val v = S30Hub.view
        if (v == null || !S30Hub.connected) { side.text = "SEM PREÇO"; paint(Theme.REVERSAL); clock.text = ""; sub.text = "sem conexão, sem sinal"; enter.visibility = android.view.View.GONE; return }
        val a = v.active; val next = ((v.nextAt - v.now) / 1000).coerceAtLeast(0); val s = v.signal
        if (a != null) { if (a.time != lastCall) { lastCall = a.time; enter.text = "ENTREI" }
            val left = ((a.exitAt - v.now) / 1000).coerceAtLeast(0); val c = if (a.dir > 0) Theme.BUY else Theme.SELL
            side.text = S30Hub.arrow(a.dir); paint(c); clock.text = if (left > 0) "saia em " + S30Hub.left(left) else "SAIA AGORA"; clock.setTextColor(if (left <= 5) Theme.EXIT else Theme.TEXT)
            sub.text = "força ${S30Hub.tier(a.tier)} · próx. ${S30Hub.left(next)}"; enter.visibility = if (a.userAt == 0L && v.now - a.time <= v.enterMs) android.view.View.VISIBLE else android.view.View.GONE }
        else { enter.visibility = android.view.View.GONE; clock.setTextColor(Theme.TEXT)
            if (!v.ready) { side.text = "CARREGANDO"; paint(Theme.MUTED); clock.text = ""; sub.text = "últimos minutos de preço" }
            else { side.text = if (s != null && s.dir == 0 && v.now - s.time < v.holdSec * 1000L) "SEM SINAL" else "FORA"; paint(Theme.MUTED); clock.text = "sinal em " + S30Hub.left(next); sub.text = "no fechamento do candle" } } }
}
