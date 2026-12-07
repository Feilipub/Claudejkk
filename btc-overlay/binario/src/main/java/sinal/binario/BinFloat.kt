package sinal.binario

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import sinal.binario.Ui.dp
import sinal.binario.Ui.dpi
import sinal.binario.Ui.tv
import kotlin.math.abs

/**
 * The app's own small window over the broker's app: the side of the current signal and the seconds left. It needs the
 * "display over other apps" permission, which only the user can grant. Drag to move; tap to open the app.
 */
@SuppressLint("ClickableViewAccessibility")
class BinFloat(private val ctx: Context, private val prefs: BinPrefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val side = ctx.tv("—", 17f, Ui.INK, Ui.BOLD); private val sub = ctx.tv("", 11f, Ui.MUTED, Ui.MEDIUM).apply { fontFeatureSettings = "tnum" }
    private val bg = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(Ui.PANEL); setStroke(ctx.dpi(2), Ui.LINE) }
    private val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(12), ctx.dpi(8)); background = bg; addView(side); addView(sub) }
    private val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = prefs.floatX; y = prefs.floatY }
    private var shown = false

    init { val slop = ViewConfiguration.get(ctx).scaledTouchSlop; var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        root.setOnTouchListener { _, e -> when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = params.x; oy = params.y; moved = false }
            MotionEvent.ACTION_MOVE -> { if (abs(e.rawX - sx) > slop || abs(e.rawY - sy) > slop) moved = true; if (moved) { params.x = ox + (e.rawX - sx).toInt(); params.y = oy + (e.rawY - sy).toInt(); runCatching { wm.updateViewLayout(root, params) } } }
            MotionEvent.ACTION_UP -> { if (moved) { prefs.floatX = params.x; prefs.floatY = params.y } else runCatching { ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } } }; true } }
    fun show() { if (shown) return; runCatching { wm.addView(root, params); shown = true }; update() }
    fun hide() { if (!shown) return; runCatching { wm.removeView(root) }; shown = false }
    fun update() { val v = BinHub.view; val s = v?.signal
        if (v == null || !BinHub.connected) { side.text = "SEM CONEXÃO"; side.setTextColor(Ui.WARN); sub.text = ""; bg.setStroke(ctx.dpi(2), Ui.WARN); return }
        if (v.marketClosed) { side.text = "FECHADO"; side.setTextColor(Ui.MUTED); sub.text = "câmbio abre dom. 19h"; bg.setStroke(ctx.dpi(2), Ui.LINE); return }
        val a = v.active; val left = ((v.nextAt - v.now) / 1000).coerceAtLeast(0)
        if (a != null) { val op = ((a.expiryAt - v.now) / 1000).coerceAtLeast(0); side.text = Ui.arrow(a.dir); side.setTextColor(Ui.dirColor(a.dir)); bg.setStroke(ctx.dpi(2), Ui.dirColor(a.dir)); sub.text = "expira em ${op}s · próximo ${left}s" }
        else { side.text = if (s == null || s.dir == 0) "AGUARDE" else Ui.arrow(s.dir); side.setTextColor(if (s == null || s.dir == 0) Ui.MUTED else Ui.dirColor(s.dir)); bg.setStroke(ctx.dpi(2), Ui.LINE); sub.text = "próximo sinal em ${left}s" } }
}
