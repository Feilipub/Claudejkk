package btc.overlay.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.text

/** Small form rows shared by the settings screens. */
object Form {
    fun Context.toggle(label: String, checked: Boolean, desc: String = "", onChange: (Boolean) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL
            addView(text(label, 14f, Theme.TEXT, Theme.REGULAR))
            if (desc.isNotEmpty()) addView(text(desc, 12f, Theme.MUTED, Theme.REGULAR)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Switch(context).apply {
            isChecked = checked; thumbTintList = ColorStateList.valueOf(Theme.TEXT)
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Theme.BUY, Theme.STROKE))
            setOnCheckedChangeListener { _, c -> onChange(c) } })
    }

    /** Slider from [min] to [max] in steps of [step]; [fmt] prints the current value next to the label. */
    fun Context.slider(label: String, min: Int, max: Int, value: Int, step: Int = 1, fmt: (Int) -> String = { "$it" }, onChange: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val title = text("$label: ${fmt(value)}", 14f, Theme.TEXT, Theme.REGULAR); addView(title)
        addView(SeekBar(context).apply {
            this.max = (max - min) / step; progress = ((value - min) / step).coerceIn(0, this.max)
            progressTintList = ColorStateList.valueOf(Theme.ACCENT); thumbTintList = ColorStateList.valueOf(Theme.ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) { val v = min + p * step; title.text = "$label: ${fmt(v)}"; onChange(v) } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {} })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpi(36)))
    }
}
