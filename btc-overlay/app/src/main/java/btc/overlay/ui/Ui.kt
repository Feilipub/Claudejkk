package btc.overlay.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi

/** Small builders shared by the setup and statistics screens (same visual language as the panel). */
object Ui {
    fun Context.card(stroke: Int = Theme.STROKE, fill: Int = Theme.CARD) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(18))
        background = GradientDrawable().apply { cornerRadius = dp(20f); setColor(fill); setStroke(dpi(1), stroke) }
    }

    fun Context.text(s: String, size: Float, color: Int, face: Typeface) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = face; includeFontPadding = false; setLineSpacing(dp(2f), 1f)
    }

    fun Context.button(label: String, color: Int, textColor: Int, filled: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; typeface = Theme.BOLD; setTextColor(textColor); gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(14f); if (filled) setColor(color) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), if (color == Theme.STROKE) Theme.MUTED else color) }
        }
        foreground = getDrawable(android.R.drawable.list_selector_background)
        isClickable = true; setOnClickListener { onClick() }
    }

    /** Segmented control; [onPick] receives the selected index. */
    fun Context.segmented(labels: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        val views = ArrayList<TextView>()
        // gold for a choice: green and red are kept for buy and sell
        fun paint(sel: Int) = views.forEachIndexed { i, v ->
            v.setTextColor(if (i == sel) Color.parseColor("#1F1300") else Theme.TEXT)
            (v.background as GradientDrawable).apply { setColor(if (i == sel) Theme.ACCENT else Color.TRANSPARENT); setStroke(dpi(1), if (i == sel) Theme.ACCENT else Theme.STROKE) }
        }
        labels.forEachIndexed { i, l ->
            val v = TextView(this).apply {
                text = l; textSize = 14f; typeface = Theme.MEDIUM; gravity = Gravity.CENTER; maxLines = 1; setPadding(dpi(4), 0, dpi(4), 0)
                setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)          // a long label shrinks instead of breaking into a cut second line
                background = GradientDrawable().apply { cornerRadius = dp(12f) }
                isClickable = true; setOnClickListener { paint(i); onPick(i) }
            }
            views += v
            row.addView(v, LinearLayout.LayoutParams(0, dpi(40), 1f).apply { if (i > 0) marginStart = dpi(6) })
        }
        paint(selected); return row
    }

    fun Context.lp(top: Int = 0, h: Int = -1) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, if (h < 0) LinearLayout.LayoutParams.WRAP_CONTENT else dpi(h),
    ).apply { topMargin = dpi(top) }
}
