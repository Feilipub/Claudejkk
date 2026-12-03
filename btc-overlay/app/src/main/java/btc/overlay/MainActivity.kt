package btc.overlay

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import btc.engine.Indicators
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import kotlin.math.ceil

/** Setup screen: overlay permission, consensus threshold, decision mode, start/stop. */
class MainActivity : Activity() {
    private lateinit var settings: Settings
    private val total = Indicators.all().size

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(header())
            addView(startCard(), lp(top = 22))
            addView(thresholdCard(), lp(top = 14))
            addView(modeCard(), lp(top = 14))
            addView(gesturesCard(), lp(top = 14))
            addView(warningCard(), lp(top = 14))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
    }

    // ---- sections ----

    private fun header() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(View(context).apply {
            background = getDrawable(R.drawable.ic_launcher)
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(14f))
            }
            clipToOutline = true
        }, LinearLayout.LayoutParams(dpi(52), dpi(52)))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(14), 0, 0, 0)
            addView(text("BTC Sinal", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("Consenso de $total indicadores · gráfico M1", 13f, Theme.MUTED, Theme.REGULAR))
        })
    }

    private fun startCard() = card().apply {
        addView(text("Painel flutuante", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(text("Fica por cima do MetaTrader e mostra só COMPRA ou VENDA.", 13f, Theme.MUTED, Theme.REGULAR), lp(top = 4))
        addView(button("Iniciar painel", Theme.BUY, Color.parseColor("#052E16"), filled = true) { start() }, lp(top = 16, h = 50))
        addView(button("Parar", Theme.STROKE, Theme.TEXT, filled = false) { stopService(Intent(this@MainActivity, OverlayService::class.java)) }, lp(top = 10, h = 46))
    }

    private fun thresholdCard() = card().apply {
        val value = text("", 34f, Theme.TEXT, Theme.BOLD).apply { fontFeatureSettings = Theme.TNUM }
        val sub = text("", 13f, Theme.MUTED, Theme.REGULAR)
        fun refresh() {
            value.text = "${(settings.threshold * 100).toInt()}%"
            sub.text = "${ceil(settings.threshold * total - 1e-9).toInt()} de $total indicadores precisam concordar para virar"
        }
        refresh()
        addView(text("Consenso para virar", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(value, lp(top = 6)); addView(sub)
        addView(SeekBar(context).apply {
            max = 40; progress = ((settings.threshold - 0.55) * 100 + 0.5).toInt()
            progressTintList = ColorStateList.valueOf(Theme.BUY); thumbTintList = ColorStateList.valueOf(Theme.TEXT)
            progressBackgroundTintList = ColorStateList.valueOf(Theme.STROKE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { settings.threshold = 0.55 + p / 100.0; refresh() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, lp(top = 14))
        addView(text("Reinicie o painel para aplicar.", 12f, Theme.MUTED, Theme.REGULAR), lp(top = 6))
    }

    private fun modeCard() = card().apply {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("Modo tick a tick", 16f, Theme.TEXT, Theme.MEDIUM))
                addView(text("Mais rápido: vira no meio da vela, a cada atualização de preço. Desligado: decide no fechamento de cada vela de 1 min.", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 4 }, lp(top = 4))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(context).apply {
                isChecked = settings.liveTicks
                thumbTintList = ColorStateList.valueOf(Theme.TEXT)
                trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Theme.BUY, Theme.STROKE))
                setOnCheckedChangeListener { _, c -> settings.liveTicks = c }
            })
        })
    }

    private fun gesturesCard() = card().apply {
        addView(text("Gestos no painel", 16f, Theme.TEXT, Theme.MEDIUM))
        for ((k, v) in listOf("Toque" to "compacto / detalhado", "Arrastar" to "mover", "Segurar 1,5 s" to "fechar")) {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(text(k, 13f, Theme.TEXT, Theme.MEDIUM), LinearLayout.LayoutParams(dpi(120), LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(text(v, 13f, Theme.MUTED, Theme.REGULAR))
            }, lp(top = 10))
        }
        addView(text("Preço: Binance BTCUSDT em tempo real. Pode diferir alguns dólares do BTCUSDm da sua corretora.", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }, lp(top = 14))
    }

    private fun warningCard() = card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
        addView(text("Resultado do backtest", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
        addView(text("Set–dez/2026, 93 dias, spread US$ 6,40: com consenso de 80% a regra acertou 30,5% das operações (114/dia) e terminou negativa. Use em conta demo. Não é recomendação de investimento.", 13f, Color.parseColor("#FDE68A"), Theme.REGULAR).apply { maxLines = 6 }, lp(top = 6))
    }

    // ---- building blocks ----

    private fun card(stroke: Int = Theme.STROKE, fill: Int = Theme.CARD) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(16), dpi(18), dpi(18))
        background = GradientDrawable().apply { cornerRadius = dp(20f); setColor(fill); setStroke(dpi(1), stroke) }
    }

    private fun text(s: String, size: Float, color: Int, face: android.graphics.Typeface) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = face; includeFontPadding = false
        setLineSpacing(dp(2f), 1f)
    }

    private fun button(label: String, color: Int, textColor: Int, filled: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; typeface = Theme.BOLD; setTextColor(textColor); gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            cornerRadius = dp(14f)
            if (filled) setColor(color) else { setColor(Color.TRANSPARENT); setStroke(dpi(1), color) }
        }
        foreground = getDrawable(android.R.drawable.list_selector_background)
        isClickable = true; setOnClickListener { onClick() }
    }

    private fun lp(top: Int = 0, h: Int = -1) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, if (h < 0) LinearLayout.LayoutParams.WRAP_CONTENT else dpi(h),
    ).apply { topMargin = dpi(top) }

    private fun start() {
        if (!AndroidSettings.canDrawOverlays(this)) {
            startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        stopService(Intent(this, OverlayService::class.java))
        startForegroundService(Intent(this, OverlayService::class.java))
        moveTaskToBack(true)
    }
}
