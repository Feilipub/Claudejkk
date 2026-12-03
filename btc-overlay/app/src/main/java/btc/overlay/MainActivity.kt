package btc.overlay

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import btc.engine.Indicators

/** Setup screen: overlay permission, consensus threshold, mode, start/stop. */
class MainActivity : Activity() {
    private lateinit var settings: Settings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val total = Indicators.all().size
        val thLabel = TextView(this)
        fun refreshTh() { thLabel.text = "Consenso para virar: ${(settings.threshold * 100).toInt()}% (${Math.ceil(settings.threshold * total).toInt()} de $total indicadores)" }
        refreshTh()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad); gravity = Gravity.CENTER_HORIZONTAL
            addView(TextView(context).apply { text = "BTC Sinal — consenso de $total indicadores M1"; textSize = 20f })
            addView(TextView(context).apply {
                text = "\nAVISO: no backtest de set–dez/2026 esta regra (80%) acertou ~30% das operações e perdeu dinheiro " +
                    "depois do spread. Use em conta demo. Não é recomendação de investimento.\n"
                textSize = 13f
            })
            addView(thLabel)
            addView(SeekBar(context).apply {
                max = 40; progress = ((settings.threshold - 0.55) * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { settings.threshold = 0.55 + p / 100.0; refreshTh() }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
            addView(Switch(context).apply {
                text = "Modo tick a tick (mais rápido, vira no meio da vela)"; isChecked = settings.liveTicks
                setOnCheckedChangeListener { _, c -> settings.liveTicks = c }
            })
            addView(Button(context).apply { text = "Iniciar painel flutuante"; setOnClickListener { start() } })
            addView(Button(context).apply { text = "Parar"; setOnClickListener { stopService(Intent(context, OverlayService::class.java)) } })
            addView(TextView(context).apply {
                text = "\nToque no painel: mostra/esconde detalhes · Arraste: move · Segure 1,5 s: fecha\n" +
                    "Preço: Binance BTCUSDT (pode diferir alguns dólares do BTCUSDm da corretora)."
                textSize = 12f
            })
        }
        setContentView(layout)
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
