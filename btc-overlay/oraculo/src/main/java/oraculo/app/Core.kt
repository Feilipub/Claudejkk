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
import btc.engine.BoardBtc
import btc.engine.BoardGold
import btc.engine.BoardLabStats
import btc.engine.BoardSettled
import btc.engine.BoardView
import btc.engine.NcLogit
import btc.engine.NextCandleBtc
import btc.engine.NextCandleGold
import btc.engine.SpecMemory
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
    fun callColor(c: Int) = if (c > 0) UP else if (c < 0) DOWN else MUTED
    fun callLabel(c: Int) = if (c > 0) "COMPRA" else if (c < 0) "VENDA" else "—"
    fun arrow(c: Int) = if (c > 0) "▲ " else if (c < 0) "▼ " else ""
    /** Colour of a strength level (0 FRACA .. 4 EXTREMA). */
    fun levelColor(l: Int) = if (l >= 2) GOLD else if (l == 1) CYAN else MUTED
    /** The strength name of a stored confidence band. */
    fun strength(conf: String) = btc.engine.BoardForecast.STRENGTH[maxOf(0, btc.engine.BoardForecast.LEVELS.indexOf(conf))]
}

/** The two assets. Gold has no public exchange feed: the reference is PAX Gold (one token = one troy ounce in a London vault) on Binance, which follows the ounce but is not the broker's XAUUSD quote. More assets need their own lab before they can be switched on. */
object Assets {
    class Asset(val symbol: String, val feed: String, val label: String, val source: String)
    val BTC = Asset("BTCUSDT", "BTCUSDT", "BTCUSDT", "Binance BTC/USDT")
    val GOLD = Asset("XAUUSD", "PAXGUSDT", "XAUUSD", "ouro via PAXG/USDT (Binance)")
    val all = listOf(BTC, GOLD)
    fun of(symbol: String) = all.firstOrNull { it.symbol == symbol } ?: BTC
    /** The board of 100 specialists of the asset, with the lab's out-of-sample results. */
    fun lab(symbol: String): BoardLabStats = if (symbol == "BTCUSDT") BoardBtc else BoardGold
    /** Chance that the next candle is neutral (body under a tenth of the ATR): a model of its own, trained in the next-candle lab. */
    fun neutral(symbol: String): NcLogit = if (symbol == "BTCUSDT") NextCandleBtc.pack.neutral else NextCandleGold.pack.neutral
}

/** The user's settings. Nothing here is a credential: the app has none. */
class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("oraculo", Context.MODE_PRIVATE)
    var asset: String get() = p.getString("asset", "BTCUSDT") ?: "BTCUSDT"; set(v) { p.edit().putString("asset", v).apply() }
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) { p.edit().putBoolean("sound", v).apply() }
    var vibrate: Boolean get() = p.getBoolean("vibrate", true); set(v) { p.edit().putBoolean("vibrate", v).apply() }
    /** Alert on the final forecast of the chosen expiry, from [alertLevel] up. */
    var alert: Boolean get() = p.getBoolean("binAlert", true); set(v) { p.edit().putBoolean("binAlert", v).apply() }
    /** Weakest strength that still alerts: 0 every candle, 1 MÉDIA, 2 FORTE (default), 3 MUITO FORTE, 4 only EXTREMA. */
    var alertLevel: Int get() = p.getInt("alertLevel", 2).coerceIn(0, 4); set(v) { p.edit().putInt("alertLevel", v.coerceIn(0, 4)).apply() }
    /** Alerts for the asset that is not on screen too. */
    var bothAssets: Boolean get() = p.getBoolean("both", false); set(v) { p.edit().putBoolean("both", v).apply() }
    /** The broker's payout for a win, in percent of the stake. It decides which conclusions pay, not which side is concluded. */
    var payout: Int get() = p.getInt("payout", 83).coerceIn(50, 100); set(v) { p.edit().putInt("payout", v.coerceIn(50, 100)).apply() }
    /** Expiry on screen: slot of 1, 2, 3 or 5 minutes. Starts on 1 minute, the expiry whose strong conclusions hit most in the test, also with a late entry. */
    var expiry: Int get() = p.getInt("expiry", 0).coerceIn(0, 3); set(v) { p.edit().putInt("expiry", v.coerceIn(0, 3)).apply() }
    /** The floating window over other apps: its switch, its size and where it was left. */
    var window: Boolean get() = p.getBoolean("binWin", true); set(v) { p.edit().putBoolean("binWin", v).apply() }
    var windowSmall: Boolean get() = p.getBoolean("binWinSmall", false); set(v) { p.edit().putBoolean("binWinSmall", v).apply() }
    val windowX get() = p.getInt("binWinX", -1); val windowY get() = p.getInt("binWinY", -1); fun setWindowPos(x: Int, y: Int) { p.edit().putInt("binWinX", x).putInt("binWinY", y).apply() }
    /** Look of the app: index into [Ui.themes]. */
    var theme: Int get() = p.getInt("theme", 0).coerceIn(0, Ui.themes.size - 1); set(v) { p.edit().putInt("theme", v).apply() }
    var askedNotif: Boolean get() = p.getBoolean("askedNotif", false); set(v) { p.edit().putBoolean("askedNotif", v).apply() }
}

/** In-process state shared by the service (writer) and the screens (readers). Each published view is immutable. */
object Hub {
    @Volatile var running = false
    @Volatile var views: Map<String, BoardView> = emptyMap()
    @Volatile var conn: Map<String, String> = emptyMap()
    @Volatile var service: OracleService? = null
    /** Cycle counters: updates received and last compute time in microseconds, per asset. */
    val updates = java.util.concurrent.ConcurrentHashMap<String, Long>(); val computeMicros = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile var startedAt = 0L
    fun clear() { running = false; views = emptyMap(); conn = emptyMap(); service = null; updates.clear(); computeMicros.clear() }
}

class BinRow(val symbol: String, val target: Long, val expiry: Int, val made: Long, val stage: String, val up: Double, val raw: Double, val call: Int, val conf: String, val quality: Int, val agree: Int, val regime: String, val payout: Double, val outcome: Int, val open: Double, val close: Double, val source: String)
class LogRow(val time: Long, val symbol: String, val kind: String, val text: String)

/** The app's own database: every settled forecast (frozen as it was when the candle opened), each specialist's memory and the audit log. */
class Store(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "oraculo.db", null, 2) {
    private fun tables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS bin(symbol TEXT, target INTEGER, expiry INTEGER, made INTEGER, stage TEXT, up REAL, raw REAL, call INTEGER, conf TEXT, quality INTEGER, agree INTEGER, regime TEXT, payout REAL, outcome INTEGER, open REAL, close REAL, source TEXT, PRIMARY KEY(symbol, target, expiry))")
        db.execSQL("CREATE TABLE IF NOT EXISTS mem(symbol TEXT, spec INTEGER, n INTEGER, hits INTEGER, n0 INTEGER, n1 INTEGER, n2 INTEGER, h0 INTEGER, h1 INTEGER, h2 INTEGER, PRIMARY KEY(symbol, spec))")
        db.execSQL("CREATE TABLE IF NOT EXISTS log(time INTEGER, symbol TEXT, kind TEXT, text TEXT)") }
    override fun onCreate(db: SQLiteDatabase) = tables(db)
    /** From the scalping versions: the old tables are removed (the scalping record has no meaning here) and the new ones created. */
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) { for (t in listOf("pred", "trade", "sig")) runCatching { db.execSQL("DROP TABLE IF EXISTS $t") }; tables(db) }
    fun addBin(s: BoardSettled, payout: Double, source: String) { runCatching { val f = s.f; writableDatabase.insertWithOnConflict("bin", null, ContentValues().apply { put("symbol", f.symbol); put("target", f.target); put("expiry", f.expiry); put("made", f.made); put("stage", f.stage.name); put("up", f.up); put("raw", f.raw)
        put("call", f.call); put("conf", f.confidence); put("quality", f.quality); put("agree", f.agreement); put("regime", f.regime); put("payout", payout); put("outcome", s.outcome); put("open", s.open); put("close", s.close); put("source", source) }, SQLiteDatabase.CONFLICT_REPLACE) } }
    fun bins(symbol: String, limit: Int = 6000): List<BinRow> = runCatching { val l = ArrayList<BinRow>(); readableDatabase.rawQuery("SELECT symbol,target,expiry,made,stage,up,raw,call,conf,quality,agree,regime,payout,outcome,open,close,source FROM bin WHERE symbol=? ORDER BY target DESC LIMIT $limit", arrayOf(symbol)).use { c ->
        while (c.moveToNext()) l += BinRow(c.getString(0), c.getLong(1), c.getInt(2), c.getLong(3), c.getString(4), c.getDouble(5), c.getDouble(6), c.getInt(7), c.getString(8), c.getInt(9), c.getInt(10), c.getString(11), c.getDouble(12), c.getInt(13), c.getDouble(14), c.getDouble(15), c.getString(16)) }; l }.getOrDefault(emptyList())
    fun saveMem(symbol: String, m: Array<SpecMemory>) { runCatching { val db = writableDatabase; db.beginTransaction(); try { for ((k, x) in m.withIndex()) { if (x.n == 0) continue
        db.insertWithOnConflict("mem", null, ContentValues().apply { put("symbol", symbol); put("spec", k); put("n", x.n); put("hits", x.hits); for (g in 0..2) { put("n$g", x.rn[g]); put("h$g", x.rh[g]) } }, SQLiteDatabase.CONFLICT_REPLACE) }; db.setTransactionSuccessful() } finally { db.endTransaction() } } }
    fun loadMem(symbol: String, m: Array<SpecMemory>) { runCatching { readableDatabase.rawQuery("SELECT spec,n,hits,n0,n1,n2,h0,h1,h2 FROM mem WHERE symbol=?", arrayOf(symbol)).use { c ->
        while (c.moveToNext()) { val k = c.getInt(0); if (k in m.indices) m[k].restore(c.getInt(1), c.getInt(2), intArrayOf(c.getInt(3), c.getInt(4), c.getInt(5)), intArrayOf(c.getInt(6), c.getInt(7), c.getInt(8))) } } } }
    fun addLog(time: Long, symbol: String, kind: String, text: String) { runCatching { writableDatabase.insert("log", null, ContentValues().apply { put("time", time); put("symbol", symbol); put("kind", kind); put("text", text) }); writableDatabase.execSQL("DELETE FROM log WHERE rowid NOT IN (SELECT rowid FROM log ORDER BY time DESC LIMIT 500)") } }
    fun logs(limit: Int = 60): List<LogRow> = runCatching { val l = ArrayList<LogRow>(); readableDatabase.rawQuery("SELECT time,symbol,kind,text FROM log ORDER BY time DESC LIMIT $limit", null).use { c -> while (c.moveToNext()) l += LogRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)) }; l }.getOrDefault(emptyList())
    fun clear(table: String, symbol: String) { runCatching { writableDatabase.delete(table, "symbol=?", arrayOf(symbol)) } }
}

/** Statistics of settled forecasts on this device. Every forecast concludes a side; a "call" here = one whose chance also covered the payout in force. */
class BinStats(rows: List<BinRow>) {
    val n = rows.size; var calls = 0; var wins = 0; var ties = 0; var units = 0.0; var dirN = 0; var dirHit = 0; var brier = 0.0; var logloss = 0.0
    init { for (r in rows) { if (r.outcome != 0) { dirN++; if ((r.up >= 0.5) == (r.outcome > 0)) dirHit++; val y = if (r.outcome > 0) 1.0 else 0.0; brier += (r.up - y) * (r.up - y); logloss -= Math.log((if (r.outcome > 0) r.up else 1 - r.up).coerceIn(1e-6, 1.0)) }
        if (r.call != 0) { calls++; if (r.outcome == 0) ties++ else if (r.call == r.outcome) { wins++; units += r.payout } else units -= 1.0 } }
        if (dirN > 0) { brier /= dirN; logloss /= dirN } }
    val decided get() = calls - ties
    val hit get() = if (decided == 0) Double.NaN else wins.toDouble() / decided
    val hitSe get() = if (decided == 0) Double.NaN else Math.sqrt(hit * (1 - hit) / decided)
    /** Result per unit staked, over the forecasts that covered the payout, at the payout each one was made with. */
    val perCall get() = if (calls == 0) Double.NaN else units / calls
    val dirAcc get() = if (dirN == 0) Double.NaN else dirHit.toDouble() / dirN
    val dirSe get() = if (dirN == 0) Double.NaN else Math.sqrt(dirAcc * (1 - dirAcc) / dirN)
}
