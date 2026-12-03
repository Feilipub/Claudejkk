package btc.overlay

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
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
import android.widget.Toast
import btc.engine.EngineConfig
import btc.engine.Grade
import btc.engine.Indicators
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import btc.overlay.ui.Ui.button
import btc.overlay.ui.Ui.card
import btc.overlay.ui.Ui.lp
import btc.overlay.ui.Ui.segmented
import btc.overlay.ui.Ui.text
import kotlin.math.ceil

/** Setup screen: start/stop, consensus, minimum grade, exit behaviour, alerts, statistics. */
class MainActivity : Activity() {
    private lateinit var settings: Settings
    private val total = Indicators.all().size
    private val validated = EngineConfig()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        build()
    }

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(20), dpi(28), dpi(20), dpi(28))
            addView(header())
            addView(startCard(), lp(top = 22))
            addView(thresholdCard(), lp(top = 14))
            addView(gradeCard(), lp(top = 14))
            addView(exitCard(), lp(top = 14))
            addView(switchCard("Modo tick a tick", "Mais rápido: decide a cada atualização de preço, no meio da vela. Desligado: decide no fechamento de cada vela de 1 min (padrão, igual ao backtest).", settings.liveTicks) { settings.liveTicks = it }, lp(top = 14))
            addView(alertsCard(), lp(top = 14))
            addView(button("Restaurar padrão validado", Theme.STROKE, Theme.TEXT, filled = false) {
                settings.resetToValidated(); Toast.makeText(this@MainActivity, "Padrão validado restaurado. Reinicie o painel.", Toast.LENGTH_SHORT).show(); build()
            }, lp(top = 14, h = 46))
            addView(gesturesCard(), lp(top = 14))
            addView(warningCard(), lp(top = 14))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(col) })
    }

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
            addView(text("BTC Sinal 2.0", 24f, Theme.TEXT, Theme.BOLD))
            addView(text("Inteligência de scalping BTCUSDT · M1", 13f, Theme.MUTED, Theme.REGULAR))
        })
    }

    private fun startCard() = card().apply {
        addView(text("Painel flutuante", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(text("Fica por cima do MetaTrader: COMPRA, VENDA, SAIA DA OPERAÇÃO, POSSÍVEL REVERSÃO ou AGUARDANDO.", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }, lp(top = 4))
        addView(button("Iniciar painel", Theme.BUY, Color.parseColor("#052E16"), filled = true) { start() }, lp(top = 16, h = 50))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(button("Parar", Theme.STROKE, Theme.TEXT, filled = false) { stopService(Intent(this@MainActivity, OverlayService::class.java)) },
                LinearLayout.LayoutParams(0, dpi(46), 1f))
            addView(button("Estatísticas", Theme.STROKE, Theme.TEXT, filled = false) { startActivity(Intent(this@MainActivity, StatsActivity::class.java)) },
                LinearLayout.LayoutParams(0, dpi(46), 1f).apply { marginStart = dpi(10) })
        }, lp(top = 10))
    }

    private fun thresholdCard() = card().apply {
        val value = text("", 34f, Theme.TEXT, Theme.BOLD).apply { fontFeatureSettings = Theme.TNUM }
        val sub = text("", 13f, Theme.MUTED, Theme.REGULAR)
        fun refresh() {
            value.text = "${(settings.threshold * 100).toInt()}%"
            sub.text = "${ceil(settings.threshold * total - 1e-9).toInt()} de $total indicadores e o mesmo peso ponderado por grupo · validado: ${(validated.threshold * 100).toInt()}%"
        }
        refresh()
        addView(text("Consenso para entrar ou inverter", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(value, lp(top = 6)); addView(sub)
        addView(SeekBar(context).apply {
            max = 40; progress = ((settings.threshold - 0.55) * 100 + 0.5).toInt()
            progressTintList = ColorStateList.valueOf(Theme.BUY); thumbTintList = ColorStateList.valueOf(Theme.TEXT)
            progressBackgroundTintList = ColorStateList.valueOf(Theme.STROKE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) { settings.threshold = 0.55 + p / 100.0; refresh() } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, lp(top = 14))
        addView(text("Em mercado lateral o alvo sobe 5 pontos automaticamente. Reinicie o painel para aplicar.", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }, lp(top = 6))
    }

    private fun gradeCard() = card().apply {
        addView(text("Nota mínima para entrar", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(text("A nota avalia tendência, força, volume, volatilidade, distância das médias, suportes/resistências e rompimentos falsos. Validado: ${validated.minGrade.label}.", 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 4 }, lp(top = 4))
        val grades = Grade.entries
        addView(segmented(grades.map { it.label }, grades.indexOf(settings.minGrade)) { settings.minGrade = grades[it] }, lp(top = 12))
    }

    private fun exitCard() = switchCard(
        "Fechar posição no alerta SAIA",
        "Ligado: a posição virtual é encerrada quando o risco passa de 75. Desligado (validado): o alerta aparece e você decide. O alerta nunca inverte a posição.",
        settings.exitClosesPosition,
    ) { settings.exitClosesPosition = it }

    private fun alertsCard() = card().apply {
        addView(text("Alertas", 16f, Theme.TEXT, Theme.MEDIUM))
        addView(toggleRow("Vibração", settings.vibrate) { settings.vibrate = it }, lp(top = 10))
        addView(toggleRow("Som", settings.sound) { settings.sound = it }, lp(top = 6))
    }

    private fun switchCard(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) = card().apply {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 16f, Theme.TEXT, Theme.MEDIUM))
                addView(text(desc, 13f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 5 }, lp(top = 4))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(switch(checked, onChange))
        })
    }

    private fun toggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(text(label, 14f, Theme.TEXT, Theme.REGULAR), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(switch(checked, onChange))
    }

    private fun switch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        thumbTintList = ColorStateList.valueOf(Theme.TEXT)
        trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Theme.BUY, Theme.STROKE))
        setOnCheckedChangeListener { _, c -> onChange(c) }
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
        addView(text("Preço: Binance BTCUSDT em tempo real. Pode diferir alguns dólares do BTCUSDm da sua corretora. O app nunca envia ordens.", 12f, Theme.MUTED, Theme.REGULAR).apply { maxLines = 3 }, lp(top = 14))
    }

    private fun warningCard() = card(stroke = Color.parseColor("#78350F"), fill = Color.parseColor("#1C1408")).apply {
        addView(text("Resultado do backtest", 15f, Color.parseColor("#FBBF24"), Theme.MEDIUM))
        addView(text("Teste fora da amostra (jul–dez/2026, custo US$ 6,40): a configuração validada acertou 36,5% e perdeu US$ 45 mil por 1 BTC; nenhuma configuração foi lucrativa. Consenso não é probabilidade de acerto. Use em conta demo.", 13f, Color.parseColor("#FDE68A"), Theme.REGULAR).apply { maxLines = 7 }, lp(top = 6))
    }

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
