package oraculo.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import btc.engine.NcPack
import btc.engine.NcSettled
import btc.engine.NextCandleBtc
import btc.engine.NextCandleGold
import btc.engine.OracleLevel
import btc.engine.OracleTrade
import btc.engine.StationView
import java.util.Locale

/** The Oráculo's own look: near-black blue, gold for the brand, cyan for analysis, green and red for sides, yellow for attention, grey for nothing to do. */
object Ui {
    /** A theme: background, two panel tones, frame line, brand metal, accent, muted text, dim text, and the banner's sky (top, bottom) and sun. */
    class Theme(val name: String, val bg: String, val panel: String, val panel2: String, val line: String, val gold: String, val accent: String, val muted: String, val dim: String, val skyTop: String, val skyBottom: String, val sun: String)
    /** 1980s Miami, three ways: black marble with gold, the neon sunset, and the green of money. Original palettes; no film material. */
    val themes = listOf(
        Theme("Miami Noir", "#070506", "#130D0D", "#1E1414", "#5A4320", "#E3B94F", "#F2E2B6", "#B3A48F", "#7A6C5B", "#1A0507", "#8E1220", "#E3B94F"),
        Theme("Pôr do sol", "#0C0616", "#170B28", "#23113A", "#55307A", "#FFB648", "#2DE2E6", "#B7A6CF", "#7B6A96", "#2A0B4E", "#FF4D8D", "#FFC24D"),
        Theme("Esmeralda", "#030D09", "#091811", "#0E241A", "#2A5A3F", "#E6C35C", "#7FE3B0", "#9DB8A8", "#62806F", "#041F14", "#0E6B46", "#E6C35C"))
    var theme = 0; private set
    var BG = 0; var PANEL = 0; var PANEL2 = 0; var LINE = 0; var GOLD = 0; var CYAN = 0; var MUTED = 0; var DIM = 0; var SKY_TOP = 0; var SKY_BOTTOM = 0; var SUN = 0
    val INK = Color.parseColor("#F6F1E7")
    fun apply(k: Int) { theme = k.coerceIn(0, themes.size - 1); val t = themes[theme]; BG = Color.parseColor(t.bg); PANEL = Color.parseColor(t.panel); PANEL2 = Color.parseColor(t.panel2); LINE = Color.parseColor(t.line); GOLD = Color.parseColor(t.gold)
        CYAN = Color.parseColor(t.accent); MUTED = Color.parseColor(t.muted); DIM = Color.parseColor(t.dim); SKY_TOP = Color.parseColor(t.skyTop); SKY_BOTTOM = Color.parseColor(t.skyBottom); SUN = Color.parseColor(t.sun) }
    init { apply(0) }
    /** Display face for titles, commands and buttons: a bold serif, like an engraved plate. Numbers stay in the sans face for legibility. */
    val DISPLAY: Typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    fun mix(a: Int, b: Int, t: Float): Int = Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    /** Art-deco plate: a vertical sheen, a metal frame and a hairline inside it. */
    fun Context.plate(stroke: Int, fill: Int, radius: Float = 7f): android.graphics.drawable.Drawable { val outer = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(mix(fill, Color.WHITE, 0.045f), fill, mix(fill, Color.BLACK, 0.25f))).apply { cornerRadius = dp(radius); setStroke(dpi(1), stroke) }
        val inner = GradientDrawable().apply { cornerRadius = dp(radius - 2.5f); setColor(Color.TRANSPARENT); setStroke(1, (stroke and 0xFFFFFF) or (0x55 shl 24)) }
        return android.graphics.drawable.LayerDrawable(arrayOf(outer, inner)).apply { val i = dpi(3); setLayerInset(1, i, i, i, i) } }
    val UP = Color.parseColor("#22C55E"); val DOWN = Color.parseColor("#EF4444"); val WARN = Color.parseColor("#FACC15"); val EXIT = Color.parseColor("#F97316")
    val BR = Locale("pt", "BR")
    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD); val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT; const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
    fun Context.dp(v: Float) = v * resources.displayMetrics.density
    fun Context.dpi(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun Context.tv(s: CharSequence, size: Float, color: Int = INK, face: Typeface = REGULAR) = TextView(this).apply { text = s; textSize = size; setTextColor(color); typeface = face; includeFontPadding = false; setLineSpacing(dp(2f), 1f); fontFeatureSettings = "tnum" }
    fun Context.cap(s: String, color: Int = GOLD) = tv(s, 11f, color, DISPLAY).apply { letterSpacing = 0.16f }
    fun Context.card(stroke: Int = LINE, fill: Int = PANEL) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(15), dpi(13), dpi(15), dpi(15)); background = plate(stroke, fill) }
    fun Context.lp(top: Int = 0, h: Int = -1) = LinearLayout.LayoutParams(MATCH, if (h < 0) WRAP else dpi(h)).apply { topMargin = dpi(top) }
    fun Context.chip(s: String, color: Int) = tv(s, 10.5f, color, BOLD).apply { setPadding(dpi(9), dpi(4), dpi(9), dpi(4)); background = GradientDrawable().apply { cornerRadius = dp(4f); setColor((color and 0xFFFFFF) or (0x26 shl 24)); setStroke(1, (color and 0xFFFFFF) or (0x80 shl 24)) } }
    fun Context.button(label: String, color: Int, filled: Boolean, onClick: () -> Unit) = tv(label, 13.5f, if (filled) BG else color, DISPLAY).apply { gravity = Gravity.CENTER; letterSpacing = 0.08f; setPadding(dpi(12), dpi(12), dpi(12), dpi(12))
        background = if (filled) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(mix(color, Color.WHITE, 0.35f), color, mix(color, Color.BLACK, 0.3f))).apply { cornerRadius = dp(6f) } else GradientDrawable().apply { cornerRadius = dp(6f); setColor((color and 0xFFFFFF) or (0x14 shl 24)); setStroke(dpi(1), color) }; isClickable = true; setOnClickListener { onClick() } }
    /** Label on the left, value on the right; stacked when the two do not fit one line of a 360 dp screen. */
    fun Context.row(k: String, v: String, color: Int = INK) = LinearLayout(this).apply { val stacked = k.length + v.length > 42; orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(0, dpi(3), 0, dpi(3))
        if (stacked) { addView(tv(k, 12.5f, MUTED)); addView(tv(v, 12.5f, color, MEDIUM), lp(2)); return@apply }
        addView(tv(k, 12.5f, MUTED), LinearLayout.LayoutParams(0, WRAP, 1f)); addView(tv(v, 12.5f, color, MEDIUM).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dpi(10) }) }
    fun pct(x: Double, d: Int = 0) = if (x.isNaN()) "–" else String.format(BR, "%.${d}f%%", x * 100)
    fun px(x: Double, sym: String) = if (x.isNaN() || x.isInfinite()) "–" else String.format(BR, if (sym == "BTCUSDT") "%,.0f" else "%,.2f", x)
    fun sg(x: Double, sym: String) = if (x.isNaN()) "–" else String.format(BR, if (sym == "BTCUSDT") "%+,.0f" else "%+,.2f", x)
    fun dirColor(d: Int) = if (d > 0) UP else if (d < 0) DOWN else MUTED
    fun clock(t: Long): String = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date(t))
    fun hm(t: Long): String = java.text.SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(t))
    fun actionColor(a: String) = when { "COMPRA" in a -> UP; "VENDA" in a -> DOWN; a == "POSSÍVEL REVERSÃO" || a == "PROTEGER RESULTADO" -> WARN; a == "SAIR DA OPERAÇÃO" || a == "OPERAÇÃO INVALIDADA" -> EXIT; a == "MOMENTUM FORTE" -> CYAN; else -> MUTED }
}

/** The two assets. Gold has no public exchange feed: the reference is PAX Gold (one token = one troy ounce in a London vault) on Binance, which follows the ounce but is not the broker's XAUUSD quote. */
object Assets {
    class Asset(val symbol: String, val feed: String, val label: String, val source: String, val unit: String)
    val BTC = Asset("BTCUSDT", "BTCUSDT", "BTCUSDT", "Binance BTC/USDT", "1 BTC")
    val GOLD = Asset("XAUUSD", "PAXGUSDT", "XAUUSD", "ouro via PAXG/USDT (Binance)", "1 onça")
    val all = listOf(BTC, GOLD)
    fun of(symbol: String) = all.firstOrNull { it.symbol == symbol } ?: BTC
    fun pack(symbol: String): NcPack = if (symbol == "BTCUSDT") NextCandleBtc.pack else NextCandleGold.pack
}

/** The user's settings. Nothing here is a credential: the app has none. Each brain has its own switches. */
class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("oraculo", Context.MODE_PRIVATE)
    var asset: String get() = p.getString("asset", "BTCUSDT") ?: "BTCUSDT"; set(v) { p.edit().putString("asset", v).apply() }
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) { p.edit().putBoolean("sound", v).apply() }
    var vibrate: Boolean get() = p.getBoolean("vibrate", true); set(v) { p.edit().putBoolean("vibrate", v).apply() }
    /** Scalping brain: alerts on and how early the entry is taken. */
    var scalpAlert: Boolean get() = p.getBoolean("scalpAlert", true); set(v) { p.edit().putBoolean("scalpAlert", v).apply() }
    var level: Int get() = p.getInt("level", OracleLevel.AGRESSIVO.ordinal).coerceIn(0, OracleLevel.entries.size - 1); set(v) { p.edit().putInt("level", v).apply() }
    /** Next-candle brain: alert on the final forecast, and only from this confidence up (0 any, 1 moderate, 2 high). */
    var nextAlert: Boolean get() = p.getBoolean("nextAlert", false); set(v) { p.edit().putBoolean("nextAlert", v).apply() }
    var nextMinConf: Int get() = p.getInt("nextConf", 2).coerceIn(0, 2); set(v) { p.edit().putInt("nextConf", v).apply() }
    /** Alerts for the asset that is not on screen too. */
    var bothAssets: Boolean get() = p.getBoolean("both", false); set(v) { p.edit().putBoolean("both", v).apply() }
    /** Round-trip cost (spread + commission) per unit, in tenths of the price unit for BTC and hundredths for gold. */
    var costBtc: Int get() = p.getInt("costBtc", 64).coerceIn(0, 500); set(v) { p.edit().putInt("costBtc", v).apply() }
    var costGold: Int get() = p.getInt("costGold", 20).coerceIn(0, 500); set(v) { p.edit().putInt("costGold", v).apply() }
    fun cost(symbol: String) = if (symbol == "BTCUSDT") costBtc / 10.0 else costGold / 100.0
    /** Floating windows over other apps: 0 = scalping, 1 = next candle. Each keeps its switch, its size and where it was left. */
    fun window(k: Int) = p.getBoolean("win$k", true); fun setWindow(k: Int, v: Boolean) { p.edit().putBoolean("win$k", v).apply() }
    fun windowSmall(k: Int) = p.getBoolean("winSmall$k", false); fun setWindowSmall(k: Int, v: Boolean) { p.edit().putBoolean("winSmall$k", v).apply() }
    fun windowX(k: Int) = p.getInt("winX$k", -1); fun windowY(k: Int) = p.getInt("winY$k", -1); fun setWindowPos(k: Int, x: Int, y: Int) { p.edit().putInt("winX$k", x).putInt("winY$k", y).apply() }
    /** Scalping engine in use: 0 = guided by the next-candle forecast (the one with the better measured result), 1 = the classic Oráculo desk. */
    var scalpEngine: Int get() = p.getInt("scalpEngine", 0).coerceIn(0, 1); set(v) { p.edit().putInt("scalpEngine", v).apply() }
    /** Look of the app: index into [Ui.themes]. */
    var theme: Int get() = p.getInt("theme", 0).coerceIn(0, Ui.themes.size - 1); set(v) { p.edit().putInt("theme", v).apply() }
    var askedNotif: Boolean get() = p.getBoolean("askedNotif", false); set(v) { p.edit().putBoolean("askedNotif", v).apply() }
}

/** In-process state shared by the service (writer) and the screens (readers). Each published view is immutable. */
object Hub {
    @Volatile var running = false
    @Volatile var views: Map<String, StationView> = emptyMap()
    @Volatile var conn: Map<String, String> = emptyMap()
    @Volatile var service: OracleService? = null
    /** Cycle counters for the Intelligence Center: updates received, decisions computed, last compute time in microseconds, per asset. */
    val updates = java.util.concurrent.ConcurrentHashMap<String, Long>(); val computeMicros = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile var startedAt = 0L
    fun clear() { running = false; views = emptyMap(); conn = emptyMap(); service = null; updates.clear(); computeMicros.clear() }
}

class PredRow(val symbol: String, val target: Long, val stage: String, val up: Double, val down: Double, val neutral: Double, val call: Int, val conf: String, val diverge: Boolean, val outcome: Int, val open: Double, val close: Double, val vol: String, val prev: Int)
class TradeRow(val symbol: String, val dir: Int, val entryTime: Long, val exitTime: Long, val entry: Double, val exit: Double, val net: Double, val bars: Int, val why: String, val level: String)
class SignalRow(val time: Long, val symbol: String, val action: String, val text: String, val price: Double)

/** The app's database: settled forecasts, the scalping brain's virtual operations and the signals issued. One table per brain. */
class Store(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "oraculo.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE pred(symbol TEXT, target INTEGER, stage TEXT, up REAL, down REAL, neutral REAL, call INTEGER, conf TEXT, diverge INTEGER, outcome INTEGER, open REAL, close REAL, vol TEXT, prev INTEGER, PRIMARY KEY(symbol, target))")
        db.execSQL("CREATE TABLE trade(symbol TEXT, dir INTEGER, entryTime INTEGER, exitTime INTEGER, entry REAL, exit REAL, net REAL, bars INTEGER, why TEXT, level TEXT)")
        db.execSQL("CREATE TABLE sig(time INTEGER, symbol TEXT, action TEXT, text TEXT, price REAL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
    /** [prev] = what the candle before the predicted one did (the persistence benchmark). */
    fun addPred(s: NcSettled, prev: Int) { runCatching { val f = s.f; writableDatabase.insertWithOnConflict("pred", null, ContentValues().apply { put("symbol", f.symbol); put("target", f.target); put("stage", f.stage.name); put("up", f.up); put("down", f.down); put("neutral", f.neutral)
        put("call", f.call); put("conf", f.confidence); put("diverge", if (f.uncertain) 1 else 0); put("outcome", s.outcome); put("open", s.open); put("close", s.close); put("vol", f.volatility); put("prev", prev) }, SQLiteDatabase.CONFLICT_REPLACE) } }
    fun addTrade(symbol: String, t: OracleTrade) { runCatching { writableDatabase.insert("trade", null, ContentValues().apply { put("symbol", symbol); put("dir", t.dir); put("entryTime", t.entryTime); put("exitTime", t.exitTime); put("entry", t.entry); put("exit", t.exit); put("net", t.net); put("bars", t.bars); put("why", t.why); put("level", t.level.label) }) } }
    fun addSignal(time: Long, symbol: String, action: String, text: String, price: Double) { runCatching { writableDatabase.insert("sig", null, ContentValues().apply { put("time", time); put("symbol", symbol); put("action", action); put("text", text); put("price", price) }) } }
    fun preds(symbol: String, limit: Int = 5000): List<PredRow> = runCatching { val l = ArrayList<PredRow>(); readableDatabase.rawQuery("SELECT symbol,target,stage,up,down,neutral,call,conf,diverge,outcome,open,close,vol,prev FROM pred WHERE symbol=? ORDER BY target DESC LIMIT $limit", arrayOf(symbol)).use { c ->
        while (c.moveToNext()) l += PredRow(c.getString(0), c.getLong(1), c.getString(2), c.getDouble(3), c.getDouble(4), c.getDouble(5), c.getInt(6), c.getString(7), c.getInt(8) == 1, c.getInt(9), c.getDouble(10), c.getDouble(11), c.getString(12), c.getInt(13)) }; l }.getOrDefault(emptyList())
    fun trades(symbol: String, limit: Int = 2000): List<TradeRow> = runCatching { val l = ArrayList<TradeRow>(); readableDatabase.rawQuery("SELECT symbol,dir,entryTime,exitTime,entry,exit,net,bars,why,level FROM trade WHERE symbol=? ORDER BY exitTime DESC LIMIT $limit", arrayOf(symbol)).use { c ->
        while (c.moveToNext()) l += TradeRow(c.getString(0), c.getInt(1), c.getLong(2), c.getLong(3), c.getDouble(4), c.getDouble(5), c.getDouble(6), c.getInt(7), c.getString(8), c.getString(9)) }; l }.getOrDefault(emptyList())
    fun signals(symbol: String, limit: Int = 200): List<SignalRow> = runCatching { val l = ArrayList<SignalRow>(); readableDatabase.rawQuery("SELECT time,symbol,action,text,price FROM sig WHERE symbol=? ORDER BY time DESC LIMIT $limit", arrayOf(symbol)).use { c ->
        while (c.moveToNext()) l += SignalRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getDouble(4)) }; l }.getOrDefault(emptyList())
    fun clear(table: String, symbol: String) { runCatching { writableDatabase.delete(table, "symbol=?", arrayOf(symbol)) } }
}

/** Statistics of the settled forecasts on this device (the live record, apart from the lab's). */
class PredStats(rows: List<PredRow>) {
    val n = rows.size; val conf = Array(3) { IntArray(3) }; var brier = 0.0; var logloss = 0.0; var dirN = 0; var dirHit = 0; var perN = 0; var perHit = 0
    init { for (r in rows) { conf[r.outcome + 1][r.call + 1]++
        brier += sq(r.up - (if (r.outcome > 0) 1 else 0)) + sq(r.down - (if (r.outcome < 0) 1 else 0)) + sq(r.neutral - (if (r.outcome == 0) 1 else 0))
        logloss -= Math.log((if (r.outcome > 0) r.up else if (r.outcome < 0) r.down else r.neutral).coerceIn(1e-6, 1.0))
        if (r.call != 0 && r.outcome != 0) { dirN++; if (r.call == r.outcome) dirHit++ }; if (r.prev != 0 && r.outcome != 0) { perN++; if (r.prev == r.outcome) perHit++ } }
        if (n > 0) { brier /= n; logloss /= n } }
    private fun sq(x: Double) = x * x
    val accuracy get() = if (n == 0) Double.NaN else (0..2).sumOf { conf[it][it] }.toDouble() / n
    fun recall(c: Int) = conf[c].sum().let { if (it == 0) Double.NaN else conf[c][c].toDouble() / it }
    fun precision(c: Int) = (0..2).sumOf { conf[it][c] }.let { if (it == 0) Double.NaN else conf[c][c].toDouble() / it }
    fun f1(c: Int): Double { val p = precision(c); val r = recall(c); return if (p.isNaN() || r.isNaN() || p + r == 0.0) Double.NaN else 2 * p * r / (p + r) }
    val balanced get() = (0..2).map { recall(it) }.filter { !it.isNaN() }.let { if (it.isEmpty()) Double.NaN else it.average() }
    val dirAcc get() = if (dirN == 0) Double.NaN else dirHit.toDouble() / dirN
    val dirSe get() = if (dirN == 0) Double.NaN else Math.sqrt(dirAcc * (1 - dirAcc) / dirN)
    val persistence get() = if (perN == 0) Double.NaN else perHit.toDouble() / perN
    companion object { fun slice(rows: List<PredRow>, key: (PredRow) -> String): List<Pair<String, PredStats>> = rows.groupBy(key).toSortedMap().map { it.key to PredStats(it.value) } }
}

/** Statistics of the scalping brain's virtual operations on this device, after the cost in use. */
class TradeStats(rows: List<TradeRow>) {
    val n = rows.size; val wins = rows.count { it.net > 0 }; val net = rows.sumOf { it.net }
    val hit get() = if (n == 0) Double.NaN else wins.toDouble() / n; val expectancy get() = if (n == 0) Double.NaN else net / n
    val pf: Double; val drawdown: Double; val targets = rows.count { it.why == "ALVO" }; val stops = rows.count { it.why == "STOP" }
    init { val g = rows.filter { it.net > 0 }.sumOf { it.net }; val l = -rows.filter { it.net < 0 }.sumOf { it.net }; pf = if (l == 0.0) Double.NaN else g / l
        var eq = 0.0; var peak = 0.0; var dd = 0.0; for (r in rows.asReversed()) { eq += r.net; peak = maxOf(peak, eq); dd = maxOf(dd, peak - eq) }; drawdown = dd }
}

/** The lab's out-of-sample statistics of the next-candle pack of one asset, read from the generated object. */
class NcLab(val period: String, val useful: Boolean, val divergenceHurts: Boolean, val dirAcc: Double, val dirSe: Double, val dirN: Int, val bench: Double, val gross: Double, val cost: Double, val confusion: List<IntArray>, val calibration: List<DoubleArray>,
            val lines: List<Pair<String, String>>, val byConfidence: List<String>, val byDivergence: List<String>, val byRegime: List<String>, val byHour: List<String>, val byModel: List<String>, val byHorizon: List<String>, val byPay: List<String>, val byRide: List<String>, val ridePays: Boolean, val rideRule: DoubleArray, val byBarrier: List<String>, val byDuo: List<String>, val duoPays: Boolean, val duoRule: DoubleArray, val longModel: btc.engine.NcTrees?) {
    /** The rule the guided scalp runs: the two-model one when the lab trained it, else the forecast-only one. */
    fun guide(pack: NcPack): btc.engine.GuideRule = if (duoRule.isNotEmpty() && longModel != null) btc.engine.GuideRule(pack.confHigh, if (duoRule[2] > 0) 2 else 0, 0.0, if (duoRule[2] > 0) duoRule[0].toInt() else 30, longModel, duoRule[1]) else btc.engine.GuideRule(rideRule[0], rideRule[1].toInt(), rideRule[2], 30)
    /** [net per operation, operations, candles held, share won] of that rule on the test, and whether it stayed above the cost. */
    val guideStats: DoubleArray get() = if (duoRule.isNotEmpty() && longModel != null) duoRule.copyOfRange(3, 7) else rideRule.copyOfRange(3, 7)
    val guidePays: Boolean get() = if (duoRule.isNotEmpty() && longModel != null) duoPays else ridePays
    companion object { fun of(symbol: String) = if (symbol == "BTCUSDT") NextCandleBtc.run { NcLab(period, useful, divergenceHurts, dirAcc, dirSe, dirN, bench, grossPerCall, cost, confusion, calibration, lines, byConfidence, byDivergence, byRegime, byHour, byModel, byHorizon, byPay, byRide, ridePays, rideRule, byBarrier, byDuo, duoPays, duoRule, barrierModel) }
        else NextCandleGold.run { NcLab(period, useful, divergenceHurts, dirAcc, dirSe, dirN, bench, grossPerCall, cost, confusion, calibration, lines, byConfidence, byDivergence, byRegime, byHour, byModel, byHorizon, byPay, byRide, ridePays, rideRule, byBarrier, byDuo, duoPays, duoRule, barrierModel) } }
}
