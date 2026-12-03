package btc.overlay

import android.content.Context
import android.graphics.Color
import btc.engine.AlertPrefs
import btc.engine.AlertType
import btc.engine.EngineConfig
import btc.engine.Group
import btc.engine.ScalpConfig
import btc.engine.Sensitivity
import org.json.JSONObject

/** How much the main floating panel shows. */
enum class PanelMode(val label: String) { COMPACTO("Compacto"), DETALHADO("Detalhado"), PROFISSIONAL("Profissional") }

/** Colour themes of the floating windows: surface, text, muted text. */
enum class PanelTheme(val label: String, val surface: Int, val text: Int, val muted: Int) {
    ESCURO("Escuro", Color.parseColor("#0B1220"), Color.parseColor("#F8FAFC"), Color.parseColor("#94A3B8")),
    PRETO("Preto", Color.parseColor("#000000"), Color.parseColor("#FFFFFF"), Color.parseColor("#9CA3AF")),
    TERMINAL("Terminal", Color.parseColor("#06141B"), Color.parseColor("#D1FAE5"), Color.parseColor("#5EEAD4")),
    CLARO("Claro", Color.parseColor("#F8FAFC"), Color.parseColor("#0F172A"), Color.parseColor("#475569")),
}

/** Buy / sell colour pairs. */
enum class SignalColors(val label: String, val buy: Int, val sell: Int) {
    CLASSICO("Verde / vermelho", Color.parseColor("#22C55E"), Color.parseColor("#EF4444")),
    AZUL("Azul / laranja", Color.parseColor("#38BDF8"), Color.parseColor("#FB923C")),
    CIANO("Ciano / magenta", Color.parseColor("#2DD4BF"), Color.parseColor("#E879F9")),
}

/** What a tap on a floating element does. */
enum class TapAction(val label: String) { ALTERNAR("Alternar tamanho"), ESPECIALISTAS("Abrir especialistas"), INDICADORES("Abrir indicadores"), CONFIGURAR("Abrir configurações"), NADA("Nada") }

/**
 * Every 5.0 preference, persisted in SharedPreferences so it survives closing the app.
 * Engine defaults come from the lab-validated [ScalpConfig] / [EngineConfig].
 */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("btc_overlay", Context.MODE_PRIVATE)
    private fun b(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun i(k: String, d: Int) = p.getInt(k, d)
    private fun set(k: String, v: Any) { val e = p.edit(); when (v) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is String -> e.putString(k, v); is Long -> e.putLong(k, v) }; e.apply() }
    private inline fun <reified T : Enum<T>> en(k: String, d: T) = runCatching { enumValueOf<T>(p.getString(k, d.name)!!) }.getOrDefault(d)

    // ---- general ----
    var intro: Boolean get() = b("intro", true); set(v) = set("intro", v)
    /** Instrument shown on the main panel. */
    var symbol: String get() = p.getString("symbol5", "BTCUSDT")!!; set(v) = set("symbol5", v)
    var execEnabled: Boolean get() = b("exec", false); set(v) = set("exec", v)

    // ---- engine ----
    var sensitivity: Sensitivity get() = en("sens", ScalpConfig().sensitivity); set(v) = set("sens", v.name)
    var liveOnly: Boolean get() = b("useLiveOnly", EngineConfig().useLiveOnly); set(v) = set("useLiveOnly", v)
    /** Family weight multiplier in percent (100 = lab value, 0 = family ignored). */
    fun familyWeight(g: Group) = i("fw_" + g.name, 100)
    fun setFamilyWeight(g: Group, v: Int) = set("fw_" + g.name, v)
    fun scalpConfig() = ScalpConfig().copy(sensitivity = sensitivity)
    fun engineConfig(): EngineConfig { val d = EngineConfig()
        return d.copy(useLiveOnly = liveOnly, groupWeights = d.groupWeights.mapValues { it.value * familyWeight(it.key) / 100.0 }) }

    // ---- main panel ----
    var mode: PanelMode get() = en("mode", PanelMode.DETALHADO); set(v) = set("mode", v.name)
    var theme: PanelTheme get() = en("theme", PanelTheme.ESCURO); set(v) = set("theme", v.name)
    var colors: SignalColors get() = en("colors", SignalColors.CLASSICO); set(v) = set("colors", v.name)
    var panelX: Int get() = i("px", 24); set(v) = set("px", v)
    var panelY: Int get() = i("py", 360); set(v) = set("py", v)
    /** Width in dp of the detailed / professional panel. */
    var panelWidth: Int get() = i("pw", 272); set(v) = set("pw", v)
    /** Opacity 30..100. */
    var panelAlpha: Int get() = i("pa", 96); set(v) = set("pa", v)
    /** Text size in percent, 80..150. */
    var textScale: Int get() = i("ts", 100); set(v) = set("ts", v)
    var horizontal: Boolean get() = b("horiz", true); set(v) = set("horiz", v)
    var panelVisible: Boolean get() = b("pvis", true); set(v) = set("pvis", v)
    var panelTap: TapAction get() = en("ptap", TapAction.ALTERNAR); set(v) = set("ptap", v.name)
    var showPrice: Boolean get() = b("sPrice", true); set(v) = set("sPrice", v)
    var showStrength: Boolean get() = b("sStr", true); set(v) = set("sStr", v)
    var showIndicators: Boolean get() = b("sInd", true); set(v) = set("sInd", v)
    var showCountdown: Boolean get() = b("sCnt", true); set(v) = set("sCnt", v)
    var showConnection: Boolean get() = b("sConn", true); set(v) = set("sConn", v)
    var showDuration: Boolean get() = b("sDur", true); set(v) = set("sDur", v)

    // ---- specialists icon and window ----
    var iconVisible: Boolean get() = b("ivis", true); set(v) = set("ivis", v)
    var iconX: Int get() = i("ix", 24); set(v) = set("ix", v)
    var iconY: Int get() = i("iy", 200); set(v) = set("iy", v)
    /** Diameter in dp, 36..80. */
    var iconSize: Int get() = i("isz", 52); set(v) = set("isz", v)
    var iconAlpha: Int get() = i("ia", 92); set(v) = set("ia", v)
    var iconTap: TapAction get() = en("itap", TapAction.ESPECIALISTAS); set(v) = set("itap", v.name)
    var specX: Int get() = i("sx", 40); set(v) = set("sx", v)
    var specY: Int get() = i("sy", 280); set(v) = set("sy", v)
    /** Show each specialist's duration history in the expanded row. */
    var specDurations: Boolean get() = b("sdur", true); set(v) = set("sdur", v)

    // ---- alerts ----
    fun alertOn(t: AlertType) = b("al_" + t.name, t in AlertPrefs().enabled)
    fun setAlert(t: AlertType, on: Boolean) = set("al_" + t.name, on)
    var alertTopOnly: Boolean get() = b("alTop", false); set(v) = set("alTop", v)
    var alertBtc: Boolean get() = b("alBtc", true); set(v) = set("alBtc", v)
    var alertGold: Boolean get() = b("alGold", true); set(v) = set("alGold", v)
    var alertRepeatSec: Int get() = i("alRep", 60); set(v) = set("alRep", v)
    var sound: Boolean get() = b("sound", true); set(v) = set("sound", v)
    /** 0 = short beeps, 1 = double tones, 2 = soft acknowledgement tones. */
    var soundStyle: Int get() = i("sStyle", 0); set(v) = set("sStyle", v)
    var soundVolume: Int get() = i("sVol", 90); set(v) = set("sVol", v)
    var vibrate: Boolean get() = b("vibrate", true); set(v) = set("vibrate", v)
    /** Vibration strength 1..255. */
    var vibrateStrength: Int get() = i("vStr", 200); set(v) = set("vStr", v)
    fun alertPrefs() = AlertPrefs(AlertType.entries.filter { alertOn(it) }.toSet(), alertTopOnly,
        setOfNotNull("BTCUSDT".takeIf { alertBtc }, "XAUUSD".takeIf { alertGold }), alertRepeatSec * 1000L)

    // ---- saved layouts ----
    private val layoutKeys = listOf("mode", "theme", "colors", "px", "py", "pw", "pa", "ts", "horiz", "pvis", "ptap", "sPrice", "sStr", "sInd", "sCnt", "sConn", "sDur",
        "ivis", "ix", "iy", "isz", "ia", "itap", "sx", "sy")
    fun hasLayout(slot: Int) = p.contains("layout$slot")
    fun saveLayout(slot: Int) { val o = JSONObject(); val all = p.all; for (k in layoutKeys) all[k]?.let { o.put(k, it) }; set("layout$slot", o.toString()) }
    fun loadLayout(slot: Int): Boolean {
        val o = runCatching { JSONObject(p.getString("layout$slot", null) ?: return false) }.getOrNull() ?: return false
        val e = p.edit(); for (k in layoutKeys) e.remove(k)
        for (k in o.keys()) when (val v = o.get(k)) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is String -> e.putString(k, v) }
        e.apply(); return true
    }

    /** Back to the defaults (saved layouts and the trade history are kept). */
    fun restoreDefaults() { val e = p.edit(); for (k in p.all.keys) if (!k.startsWith("layout")) e.remove(k); e.putBoolean("intro", true).apply() }
}
