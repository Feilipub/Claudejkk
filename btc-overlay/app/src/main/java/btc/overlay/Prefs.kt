package btc.overlay

import android.content.Context
import android.graphics.Color
import btc.engine.AlertPrefs
import btc.engine.AlertType
import btc.engine.EngineConfig
import btc.engine.Group
import btc.engine.OracleLevel
import btc.engine.ScalpConfig
import btc.engine.ScalpKnobs
import btc.engine.ScalpProfile
import btc.engine.ScalpProfiles
import org.json.JSONObject

/** How much the main floating panel shows. */
enum class PanelMode(val label: String) { COMPACTO("Compacto"), DETALHADO("Detalhado"), PROFISSIONAL("Profissional") }

/** Colour themes of the floating windows. [decor] = how much background artwork (circuit lines, grid, glow) the theme draws, 0..1. */
enum class PanelTheme(val label: String, val surface: Int, val surface2: Int, val text: Int, val muted: Int, val accent: Int, val decor: Float) {
    /** Miami at night: purple-black glass, hot-pink neon line. The default since 7.2. */
    VICE("Miami Neon", Color.parseColor("#0D0221"), Color.parseColor("#1F0B33"), Color.parseColor("#FDF4FF"), Color.parseColor("#BBA8D8"), Color.parseColor("#FF2E97"), 1f),
    MIAMI("Noir", Color.parseColor("#070506"), Color.parseColor("#170D10"), Color.parseColor("#FAF5E6"), Color.parseColor("#B8A88A"), Color.parseColor("#D4AF37"), 1f),
    FUTURISTA("Futuro", Color.parseColor("#070D18"), Color.parseColor("#0E1A2E"), Color.parseColor("#F1F5F9"), Color.parseColor("#8DA2C0"), Color.parseColor("#F7931A"), 1f),
    NEON("Neon", Color.parseColor("#000000"), Color.parseColor("#0A0A12"), Color.parseColor("#FFFFFF"), Color.parseColor("#A1A1AA"), Color.parseColor("#39FF14"), 1f),
    AZUL("Azul", Color.parseColor("#04121F"), Color.parseColor("#082338"), Color.parseColor("#E0F2FE"), Color.parseColor("#7DD3FC"), Color.parseColor("#38BDF8"), 0.8f),
    MINIMAL("Mínimo", Color.parseColor("#0B1220"), Color.parseColor("#0B1220"), Color.parseColor("#F8FAFC"), Color.parseColor("#94A3B8"), Color.parseColor("#CBD5E1"), 0f),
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
    // run state lives in its own small file: written every few seconds, and never wiped by "restaurar padrão"
    private val run = ctx.getSharedPreferences("btc_run", Context.MODE_PRIVATE)
    // 7.0.3 made the first-run windows smaller. An install that already ran keeps what it had: sizes and positions that were never
    // changed (so never written) are written once with the old defaults, here and in the saved layouts. Only a new install or "restaurar padrão" gets the small ones.
    init { if (!p.contains("lay704")) { val e = p.edit().putBoolean("lay704", true)
        if (p.getBoolean("noir60", false)) { val old = mapOf("pw" to 280, "ph" to 250, "sw" to 330, "sh" to 520, "ow" to 280, "oh" to 200, "oy" to (438 * ctx.resources.displayMetrics.density).toInt(), "sx" to 40, "sy" to 280)
            for ((k, v) in old) if (!p.contains(k)) e.putInt(k, v)
            for (slot in 0..9) runCatching { val o = JSONObject(p.getString("layout$slot", null) ?: return@runCatching); for ((k, v) in old) if (!o.has(k)) o.put(k, v); e.putString("layout$slot", o.toString()) } }
        e.apply() } }
    // 6.0 turned the whole interface to the Miami noir look: applied once, the user can pick another theme afterwards
    // 7.2: the Miami Neon theme becomes the theme once; choosing another one afterwards sticks
    init { if (!p.getBoolean("vice72", false)) p.edit().putBoolean("vice72", true).putBoolean("noir60", true).putString("theme", PanelTheme.VICE.name).apply() }
    init { if (!p.getBoolean("noir60", false)) p.edit().putBoolean("noir60", true).putString("theme", PanelTheme.MIAMI.name).apply() }
    private fun b(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun i(k: String, d: Int) = p.getInt(k, d)
    // first-run positions and sizes in dp, small and stacked without overlap (estimated, 360 dp wide screen): rooms strip 140..243, panel 210x120 at 250, Oráculo strip 230x84 at 378, icon on the right edge
    private val dm = ctx.resources.displayMetrics; private fun dpx(d: Int) = (d * dm.density).toInt()
    private fun set(k: String, v: Any) { val e = p.edit(); when (v) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is String -> e.putString(k, v); is Long -> e.putLong(k, v) }; e.apply() }
    private inline fun <reified T : Enum<T>> en(k: String, d: T) = runCatching { enumValueOf<T>(p.getString(k, d.name)!!) }.getOrDefault(d)

    // ---- general ----
    var intro: Boolean get() = b("intro", true); set(v) = set("intro", v)
    /** Instrument shown on the main panel. */
    var symbol: String get() = p.getString("symbol5", "BTCUSDT")!!; set(v) = set("symbol5", v)
    var execEnabled: Boolean get() = b("exec", false); set(v) = set("exec", v)

    // ---- engine ----
    var profile: ScalpProfile get() = en("prof", ScalpProfile.CONSERVADOR); set(v) = set("prof", v.name)
    /** The 13 scalping controls of a profile: the profile's defaults unless the user changed them. */
    fun knobs(pr: ScalpProfile): ScalpKnobs { val d = ScalpProfiles.defaults(pr); fun k(n: String, dv: Int) = i("k_${pr.name}_$n", dv)
        return ScalpKnobs(k("entry", d.entry), k("speed", d.speed), k("momentum", d.momentum), k("breakout", d.breakout), k("microtrend", d.microtrend), k("pullback", d.pullback), k("reversal", d.reversal),
            k("wMomentum", d.wMomentum), k("wVolume", d.wVolume), k("wPrice", d.wPrice), k("divergence", d.divergence), b("k_${pr.name}_intrabar", d.intrabar), k("volatility", d.volatility)) }
    fun setKnob(pr: ScalpProfile, name: String, v: Int) = set("k_${pr.name}_$name", v)
    fun setIntrabar(pr: ScalpProfile, v: Boolean) = set("k_${pr.name}_intrabar", v)
    fun resetKnobs(pr: ScalpProfile) { val e = p.edit(); for (k in p.all.keys) if (k.startsWith("k_${pr.name}_")) e.remove(k); e.apply() }
    var liveOnly: Boolean get() = b("useLiveOnly", EngineConfig().useLiveOnly); set(v) = set("useLiveOnly", v)
    /** Family weight multiplier in percent (100 = lab value, 0 = family ignored). */
    fun familyWeight(g: Group) = i("fw_" + g.name, 100)
    fun setFamilyWeight(g: Group, v: Int) = set("fw_" + g.name, v)
    fun scalpConfig() = ScalpProfiles.config(profile, knobs(profile)).copy(fastExit = btc.engine.PanelExit.config(profile, fastExit, fastWarn))
    /** Fast exit of the panel (closes the followed operation inside the candle) and its warning tier. Defaults are the lab's verdict for the profile; both off = the exits of before. */
    /** Calculated exit of the rooms by indicators (band target and giveback lock). */
    var roomsCalcExit: Boolean get() = b("roomsCalcExit", true); set(v) = set("roomsCalcExit", v)
    var fastExit: Boolean get() = b("fastExit", btc.engine.PanelExit.status(profile) == 2); set(v) = set("fastExit", v)
    var fastWarn: Boolean get() = b("fastWarn", btc.engine.PanelExitStats.warnOn[profile.name] == true); set(v) = set("fastWarn", v)
    fun engineConfig(): EngineConfig { val d = EngineConfig()
        return ScalpProfiles.engine(d.copy(useLiveOnly = liveOnly, groupWeights = d.groupWeights.mapValues { it.value * familyWeight(it.key) / 100.0 }), knobs(profile)) }
    fun resetSizes() { val e = p.edit(); for (k in listOf("pw", "ph", "sw", "sh", "pmin", "smin", "px", "py", "sx", "sy", "ix", "iy", "ox", "oy", "ow", "oh", "omin", "rx", "ry", "rmin")) e.remove(k); e.apply() }

    // ---- main panel ----
    var mode: PanelMode get() = en("mode", PanelMode.DETALHADO); set(v) = set("mode", v.name)
    var theme: PanelTheme get() = en("theme", PanelTheme.VICE); set(v) = set("theme", v.name)
    var colors: SignalColors get() = en("colors", SignalColors.CLASSICO); set(v) = set("colors", v.name)
    var panelX: Int get() = i("px", dpx(8)); set(v) = set("px", v)
    var panelY: Int get() = i("py", dpx(250)); set(v) = set("py", v)
    /** Size in dp of the main window (free resize). */
    var panelWidth: Int get() = i("pw", 210); set(v) = set("pw", v)
    var panelHeight: Int get() = i("ph", 120); set(v) = set("ph", v)
    var panelMin: Boolean get() = b("pmin", false); set(v) = set("pmin", v)
    /** Size in dp of the specialists window. */
    var specWidth: Int get() = i("sw", 280); set(v) = set("sw", v)
    var specHeight: Int get() = i("sh", 340); set(v) = set("sh", v)
    var specMin: Boolean get() = b("smin", false); set(v) = set("smin", v)
    /** Animation intensity: 0 = off, 1 = subtle, 2 = normal, 3 = intense. */
    var animLevel: Int get() = i("anim", 2); set(v) = set("anim", v)
    /** Auxiliary charts (sparkline, mini candles, momentum wave, gauges). */
    var showCharts: Boolean get() = b("charts", true); set(v) = set("charts", v)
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
    var iconX: Int get() = i("ix", (dm.widthPixels - dpx(64)).coerceAtLeast(0)); set(v) = set("ix", v)
    // first positions start below MetaTrader's toolbar and its SELL / lot / BUY strip (about 130 dp from the top on the user's device screenshot)
    var iconY: Int get() = i("iy", dpx(140)); set(v) = set("iy", v)
    /** Diameter in dp, 36..80. */
    var iconSize: Int get() = i("isz", 52); set(v) = set("isz", v)
    var iconAlpha: Int get() = i("ia", 92); set(v) = set("ia", v)
    var iconTap: TapAction get() = en("itap", TapAction.ESPECIALISTAS); set(v) = set("itap", v.name)
    var specX: Int get() = i("sx", dpx(8)); set(v) = set("sx", v)
    var specY: Int get() = i("sy", dpx(140)); set(v) = set("sy", v)
    /** Show each specialist's duration history in the expanded row. */
    // ---- Oráculo window ----
    /** Aggressiveness of the Oráculo's entries (detection only, never position size). */
    var oracleLevel: OracleLevel get() = en("olevel", OracleLevel.AGRESSIVO).let { if (it == OracleLevel.REFERENCIA) OracleLevel.AGRESSIVO else it }; set(v) = set("olevel", v.name)
    fun oracleMemory(sym: String) = p.getString("omem_" + sym, "") ?: ""
    fun saveOracleMemory(sym: String, s: String) = set("omem_" + sym, s)
    var oracleVisible: Boolean get() = b("ovis", true); set(v) = set("ovis", v)

    // ---- Trader Tony: the second, exclusive operation mode. Its settings, window and state are its own; the normal mode's are never touched by it ----
    /** true = MODO 2, operating with Trader Tony: the normal windows stop commanding and Tony is the only voice. */
    var tonyMode: Boolean get() = b("tmode", false); set(v) = set("tmode", v)
    var tonyAsset: String get() = p.getString("tasset", "BTCUSDT") ?: "BTCUSDT"; set(v) = set("tasset", v)
    /** 0 = Moderado, 1 = Agressivo. */
    var tonyProfile: Int get() = i("tprof", 1); set(v) = set("tprof", v)
    var tonySound: Boolean get() = b("tsnd", true); set(v) = set("tsnd", v)
    var tonyVibrate: Boolean get() = b("tvib", true); set(v) = set("tvib", v)
    /** How much Tony talks: 0 = only commands, 1 = normal, 2 = everything. */
    var tonyIntensity: Int get() = i("tint", 1); set(v) = set("tint", v)
    var tonyShowPrices: Boolean get() = b("tsp", true); set(v) = set("tsp", v)
    var tonyShowTargets: Boolean get() = b("tst", true); set(v) = set("tst", v)
    var tonyShowStats: Boolean get() = b("tss", true); set(v) = set("tss", v)
    var tonyX: Int get() = i("tx", dpx(8)); set(v) = set("tx", v)
    var tonyY: Int get() = i("ty", dpx(140)); set(v) = set("ty", v)
    var tonyWidth: Int get() = i("tw", 300); set(v) = set("tw", v)
    var tonyHeight: Int get() = i("th", 330); set(v) = set("th", v)
    var tonyMin: Boolean get() = b("tmin", false); set(v) = set("tmin", v)
    var tonyAlpha: Int get() = i("ta", 96); set(v) = set("ta", v)
    /** Tony's saved state per asset (open operation, session): written at once on every change, read back after a restart. */
    fun tonyState(sym: String) = tony.getString("state_" + sym, "") ?: ""
    fun saveTonyState(sym: String, s: String) { tony.edit().putString("state_" + sym, s).commit() }
    /** Tony's journal per asset: every closed operation, newest last. */
    fun tonyJournal(sym: String) = tony.getString("journal_" + sym, "") ?: ""
    fun saveTonyJournal(sym: String, s: String) { tony.edit().putString("journal_" + sym, s).apply() }
    var roomsVisible: Boolean get() = b("rvis", true); set(v) = set("rvis", v)
    /** Open operation of the rooms, kept across a restart ("" = none). */
    var roomOp: String get() = run.getString("rop", "") ?: ""; set(v) { run.edit().putString("rop", v).commit() }
    /** True while the panel is supposed to be running, and the last moment it was seen alive: how an unexpected kill is noticed. */
    var runFlag: Boolean get() = run.getBoolean("runflag", false); set(v) { run.edit().putBoolean("runflag", v).apply() }
    /** The stop was already announced by a notification (the card on the main screen stays until the user acts). */
    var killNotified: Boolean get() = run.getBoolean("knot", false); set(v) { run.edit().putBoolean("knot", v).apply() }
    var alive: Long get() = run.getLong("alive", 0L); set(v) { run.edit().putLong("alive", v).apply() }
    /** Super Salas on: assistant reviewers, weighted report and audit are computed and shown. Off = nothing of it is computed and every screen shows the plain rooms (the way back). */
    var superRooms: Boolean get() = b("super", true); set(v) = set("super", v)
    /** Opt-in: the rooms' alerts follow the weighted consensus of the Super Salas instead of the plain rooms. Off by default: the lab could not separate the two. */
    var superAlerts: Boolean get() = b("superAlerts", false); set(v) = set("superAlerts", v)
    // the device layer of the reviewers' memory has its own file: up to a few KB, written at most once a minute, and not rewritten with every other preference
    private val sup by lazy { ctx.getSharedPreferences("btc_super", Context.MODE_PRIVATE) }
    private val tony by lazy { ctx.getSharedPreferences("btc_tony", Context.MODE_PRIVATE) }
    /** What this device saw of each trader per context, as written by `TraderMemory.save` ("" = nothing yet). Shown and audited only; no vote or weight reads it. */
    var superMemory: String get() = sup.getString("live", "") ?: ""; set(v) { sup.edit().putString("live", v).apply() }
    var roomsMin: Boolean get() = b("rmin", true); set(v) = set("rmin", v)
    var roomsX: Int get() = i("rx", dpx(8)); set(v) = set("rx", v)
    var roomsY: Int get() = i("ry", dpx(140)); set(v) = set("ry", v)
    var oracleX: Int get() = i("ox", dpx(8)); set(v) = set("ox", v)
    var oracleY: Int get() = i("oy", dpx(378)); set(v) = set("oy", v)
    var oracleWidth: Int get() = i("ow", 230); set(v) = set("ow", v)
    var oracleHeight: Int get() = i("oh", 84); set(v) = set("oh", v)
    var oracleMin: Boolean get() = b("omin", false); set(v) = set("omin", v)
    var oracleAlpha: Int get() = i("oa", 94); set(v) = set("oa", v)
    var specDurations: Boolean get() = b("sdur", true); set(v) = set("sdur", v)

    // ---- alerts ----
    fun alertOn(t: AlertType) = b("al_" + t.name, t in AlertPrefs().enabled)
    fun setAlert(t: AlertType, on: Boolean) = set("al_" + t.name, on)
    var alertTopOnly: Boolean get() = b("alTop", false); set(v) = set("alTop", v)
    var alertBtc: Boolean get() = b("alBtc", true); set(v) = set("alBtc", v)
    var alertGold: Boolean get() = b("alGold", true); set(v) = set("alGold", v)
    var alertRepeatSec: Int get() = i("alRep", 60); set(v) = set("alRep", v)
    /** The Oráculo says its entry, exit and warning sentences aloud with the phone's own speech engine. */
    var oracleVoice: Boolean get() = b("ovoice", true); set(v) = set("ovoice", v)
    /** Sound and vibration of the rooms' entries and FECHE; the strip keeps showing them. */
    /** The user's own cost of one round trip at 1 BTC (spread + commission), USD. Only used to show results; no rule reads it. */
    /** BTC spread read from MetaTrader by UTC hour: 24 entries "sum:count", in US$ per 1 BTC. Only what was really read; empty hours stay empty. */
    var spreadHours: String get() = p.getString("spreadhours", "") ?: ""; set(v) { p.edit().putString("spreadhours", v).apply() }
    var costBtc: Float get() = p.getFloat("costbtc", 6.4f); set(v) { p.edit().putFloat("costbtc", v).apply() }
    var askedNotif: Boolean get() = b("asknotif", false); set(v) = set("asknotif", v)
    var roomsAlerts: Boolean get() = b("ralerts", true); set(v) = set("ralerts", v)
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
    private val layoutKeys = listOf("ovis", "ox", "oy", "ow", "oh", "omin", "oa", "pmin", "smin", "sdur", "mode", "theme", "colors", "px", "py", "pw", "ph", "sw", "sh", "anim", "charts", "pa", "ts", "horiz", "pvis", "ptap", "sPrice", "sStr", "sInd", "sCnt", "sConn", "sDur",
        "ivis", "ix", "iy", "isz", "ia", "itap", "sx", "sy")
    fun hasLayout(slot: Int) = p.contains("layout$slot")
    fun saveLayout(slot: Int) { val o = JSONObject(); val all = p.all; for (k in layoutKeys) all[k]?.let { o.put(k, it) }
        // sizes and positions are saved as they are now, even when never changed: a later change of the defaults must not move a saved layout
        for ((k, v) in mapOf("pw" to panelWidth, "ph" to panelHeight, "px" to panelX, "py" to panelY, "ow" to oracleWidth, "oh" to oracleHeight, "ox" to oracleX, "oy" to oracleY, "sw" to specWidth, "sh" to specHeight, "sx" to specX, "sy" to specY, "ix" to iconX, "iy" to iconY)) if (!o.has(k)) o.put(k, v)
        set("layout$slot", o.toString()) }
    fun loadLayout(slot: Int): Boolean {
        val o = runCatching { JSONObject(p.getString("layout$slot", null) ?: return false) }.getOrNull() ?: return false
        val e = p.edit(); for (k in layoutKeys) e.remove(k)
        for (k in o.keys()) when (val v = o.get(k)) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is String -> e.putString(k, v) }
        e.apply(); return true
    }

    companion object { const val PANEL_W = 280; const val PANEL_H = 250; const val SPEC_W = 330; const val SPEC_H = 520; const val ORACLE_W = 280; const val ORACLE_H = 200 }

    /** Back to the defaults (saved layouts and the trade history are kept). */
    fun restoreDefaults() { val e = p.edit(); for (k in p.all.keys) if (!k.startsWith("layout") && k != "noir60" && k != "lay704" && k != "intro_ver") e.remove(k); e.putBoolean("intro", true).apply() }
}
