package btc.overlay.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.Signal
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** What the floating panel displays; built by the service on every update. */
data class PanelState(
    val signal: Signal,
    val votes: IntArray,
    val threshold: Double,
    val price: Double?,
    val secondsToClose: Int,
    val forming: Signal?,
    val status: String?,
)

/** The floating glass card: badge + signal word, price, per-indicator gauge, countdown. */
class OverlayPanel(ctx: Context, private val symbol: String) : LinearLayout(ctx) {
    private val card = GradientDrawable().apply { cornerRadius = ctx.dp(22f); setColor(Theme.SURFACE) }
    private val badge = SignalBadge(ctx)
    private val title = text(22f, Theme.TEXT, Theme.BOLD).apply { letterSpacing = 0.04f }
    private val subtitle = text(12f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM }
    private val ring = CountdownRing(ctx)
    private val gauge = VoteGauge(ctx)
    private val buyCount = text(12f, Theme.BUY, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }
    private val sellCount = text(12f, Theme.SELL, Theme.MEDIUM).apply { fontFeatureSettings = Theme.TNUM }
    private val pct = text(12f, Theme.MUTED, Theme.REGULAR).apply { fontFeatureSettings = Theme.TNUM; gravity = Gravity.END }
    private val hint = text(11f, Theme.MUTED, Theme.MEDIUM)
    private val details = LinearLayout(ctx).apply { orientation = VERTICAL }
    private var shown = Signal.NEUTRO
    private var tint = Theme.IDLE
    private val priceFmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale("pt", "BR")))

    var compact = false
        set(v) { field = v; details.visibility = if (v) GONE else VISIBLE; ring.visibility = if (v) GONE else VISIBLE; subtitle.visibility = if (v) GONE else VISIBLE }

    init {
        orientation = VERTICAL; background = card; elevation = ctx.dp(12f)
        setPadding(ctx.dpi(14), ctx.dpi(12), ctx.dpi(14), ctx.dpi(12))

        val words = LinearLayout(ctx).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL
            addView(title); addView(subtitle)
        }
        val header = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(badge, LayoutParams(ctx.dpi(48), ctx.dpi(48)))
            addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dpi(10) })
            addView(ring, LayoutParams(ctx.dpi(34), ctx.dpi(34)).apply { marginStart = ctx.dpi(8) })
        }
        val counts = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(buyCount); addView(sellCount, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(10) })
            addView(pct, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        details.addView(FrameLayout(ctx).apply { addView(gauge, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ctx.dpi(8))) },
            LayoutParams(LayoutParams.MATCH_PARENT, ctx.dpi(12)).apply { topMargin = ctx.dpi(12) })
        details.addView(counts, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(6) })
        details.addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })

        addView(header); addView(details)
        apply(PanelState(Signal.NEUTRO, IntArray(0), 0.8, null, 60, null, "Conectando…"))
    }

    private fun text(size: Float, color: Int, face: android.graphics.Typeface) = TextView(context).apply {
        textSize = size; setTextColor(color); typeface = face; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
    }

    private fun colorOf(s: Signal) = when (s) { Signal.COMPRA -> Theme.BUY; Signal.VENDA -> Theme.SELL; Signal.NEUTRO -> Theme.IDLE }

    fun apply(st: PanelState) {
        if (st.signal != shown) { animateTint(colorOf(st.signal)); shown = st.signal }
        badge.signal = st.signal
        title.text = when (st.signal) { Signal.COMPRA -> "COMPRA"; Signal.VENDA -> "VENDA"; Signal.NEUTRO -> "AGUARDE" }
        subtitle.text = st.price?.let { "$symbol  ·  ${priceFmt.format(it)}" } ?: symbol

        ring.progress = st.secondsToClose / 60f
        ring.label = "${st.secondsToClose}"
        ring.color = if (st.secondsToClose <= 5) Theme.ACCENT else Theme.MUTED

        val buy = st.votes.count { it > 0 }; val sell = st.votes.count { it < 0 }; val n = st.votes.size
        gauge.set(st.votes, st.threshold)
        buyCount.text = "▲ $buy"; sellCount.text = "▼ $sell"
        val lead = if (n == 0) 0 else maxOf(buy, sell) * 100 / n
        pct.text = if (n == 0) "" else "$lead% · alvo ${(st.threshold * 100).toInt()}%"

        hint.text = when {
            st.status != null -> st.status
            st.forming != null && st.forming != st.signal && st.forming != Signal.NEUTRO -> "Virando para ${st.forming.name} no fechamento"
            else -> "Mantendo ${st.signal.name.lowercase()} · $n indicadores M1"
        }
        hint.setTextColor(if (st.forming != null && st.forming != st.signal && st.status == null) colorOf(st.forming) else Theme.MUTED)
    }

    private fun animateTint(to: Int) {
        ValueAnimator.ofObject(ArgbEvaluator(), tint, to).apply {
            duration = 350
            addUpdateListener {
                tint = it.animatedValue as Int
                badge.color = tint
                card.setStroke(context.dpi(1), Color.argb(150, Color.red(tint), Color.green(tint), Color.blue(tint)))
                title.setTextColor(Theme.TEXT)
            }
            start()
        }
    }
}
