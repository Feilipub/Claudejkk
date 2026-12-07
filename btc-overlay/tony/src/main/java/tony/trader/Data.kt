package tony.trader

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import btc.engine.Quote
import btc.engine.TonyComm
import btc.engine.TonyCoreView
import btc.engine.TonyMessage
import btc.engine.TonyRiskConfig
import btc.engine.TonyTrade
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Events the user can switch on and off one by one. */
enum class TonyAlert(val label: String, val defaultOn: Boolean = true) {
    COMPRA("Compra"), VENDA("Venda"), SAIDA("Saída"), ALVO_PROXIMO("Alvo próximo"), ALVO_ALCANCADO("Alvo alcançado"), MOMENTUM("Momentum enfraquecendo"), REVERSAO("Risco de reversão"),
    OPORTUNIDADE("Nova oportunidade"), CONEXAO("Conexão perdida"), DADOS("Dados desatualizados"), RISCO("Risco elevado (central de risco)"),
}

/** Everything Tony's app stores as settings. Its own file: nothing of any other app is read. */
class TonyPrefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("tony", Context.MODE_PRIVATE)
    private fun b(k: String, d: Boolean) = p.getBoolean(k, d); private fun i(k: String, d: Int) = p.getInt(k, d); private fun s(k: String, d: String) = p.getString(k, d) ?: d
    private fun set(k: String, v: Any) { val e = p.edit(); when (v) { is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v); is String -> e.putString(k, v); is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v) }; e.apply() }

    var asset: String get() = s("asset", "BTCUSDT"); set(v) = set("asset", v)
    /** 0 = Moderado, 1 = Agressivo. */
    var profile: Int get() = i("profile", 1); set(v) = set("profile", v)
    /** 0 discreto, 1 normal, 2 intenso. */
    var intensity: Int get() = i("intensity", 1); set(v) = set("intensity", v)
    var sound: Boolean get() = b("sound", true); set(v) = set("sound", v)
    var vibrate: Boolean get() = b("vibrate", true); set(v) = set("vibrate", v)
    /** 0 = bip, 1 = pip, 2 = grave. */
    var soundStyle: Int get() = i("soundStyle", 0); set(v) = set("soundStyle", v)
    var volume: Int get() = i("volume", 90); set(v) = set("volume", v)
    fun alertOn(a: TonyAlert) = b("al_" + a.name, a.defaultOn)
    fun setAlert(a: TonyAlert, on: Boolean) = set("al_" + a.name, on)
    /** Quiet hours, local time, 0..23; equal = none. Exits and data warnings of an open operation still sound. */
    var quietFrom: Int get() = i("quietFrom", 0); set(v) = set("quietFrom", v)
    var quietTo: Int get() = i("quietTo", 0); set(v) = set("quietTo", v)
    /** The same kind of alert is not repeated within this many seconds. */
    var antiRepeat: Int get() = i("antiRepeat", 20); set(v) = set("antiRepeat", v)
    /** Round-trip cost per 1 BTC charged to every result. */
    var costBtc: Float get() = p.getFloat("costBtc", 6.4f); set(v) = set("costBtc", v)
    var costGold: Float get() = p.getFloat("costGold", 0.3f); set(v) = set("costGold", v)
    var risk: TonyRiskConfig get() = TonyRiskConfig.parse(s("risk", "")) ?: TonyRiskConfig(); set(v) = set("risk", v.save())
    // ---- XAUUSD source, chosen by the user: an HTTPS address that answers JSON with the broker's bid and ask. Stored only on this device ----
    var goldUrl: String get() = s("goldUrl", ""); set(v) = set("goldUrl", v)
    /** Optional header, "Name: value", for sources that take a key in a header. */
    var goldHeader: String get() = s("goldHeader", ""); set(v) = set("goldHeader", v)
    var goldBid: String get() = s("goldBid", "bid"); set(v) = set("goldBid", v)
    var goldAsk: String get() = s("goldAsk", "ask"); set(v) = set("goldAsk", v)
    // ---- service state ----
    /** The user switched Tony on and has not switched him off: after a kill by the system the app says so instead of pretending to analyse. */
    var wanted: Boolean get() = b("wanted", false); set(v) = set("wanted", v)
    var alive: Long get() = p.getLong("alive", 0L); set(v) = set("alive", v)
    fun state(sym: String) = s("state_$sym", ""); fun saveState(sym: String, v: String) { p.edit().putString("state_$sym", v).commit() }
    fun journal(sym: String) = s("journal_$sym", ""); fun saveJournal(sym: String, v: String) = set("journal_$sym", v)
    var memory: String get() = s("memory", ""); set(v) = set("memory", v)
    // ---- SUPREME 3.0: the review memory and the specialists' memory, per asset; the decision deadline in milliseconds ----
    fun supreme(sym: String) = s("supreme_$sym", ""); fun saveSupreme(sym: String, v: String) = set("supreme_$sym", v)
    fun specialists(sym: String) = s("specialists_$sym", ""); fun saveSpecialists(sym: String, v: String) = set("specialists_$sym", v)
    var deadlineMs: Int get() = i("deadlineMs", 250); set(v) = set("deadlineMs", v)
    // ---- floating window ----
    var floatOn: Boolean get() = b("floatOn", true); set(v) = set("floatOn", v)
    var floatX: Int get() = i("floatX", 24); set(v) = set("floatX", v)
    var floatY: Int get() = i("floatY", 260); set(v) = set("floatY", v)
    /** 0 small, 1 medium, 2 large. */
    var floatSize: Int get() = i("floatSize", 1); set(v) = set("floatSize", v)
    var floatMin: Boolean get() = b("floatMin", false); set(v) = set("floatMin", v)
    var askedNotif: Boolean get() = b("askedNotif", false); set(v) = set("askedNotif", v)
}

/**
 * Structured local store: every message Tony said, every closed operation and the service's log, queryable by time. The journal text in
 * the preferences is what the engine restores from; this database is the audit trail and survives a journal reset.
 */
class TonyDb(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "tony.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE message(time INTEGER, symbol TEXT, comm TEXT, command TEXT, line TEXT, reason TEXT, dir INTEGER, op INTEGER)")
        db.execSQL("CREATE TABLE trade(id INTEGER, symbol TEXT, profile TEXT, dir INTEGER, entry_time INTEGER, exit_time INTEGER, net REAL, known INTEGER, simulated INTEGER, raw TEXT, PRIMARY KEY(id, symbol))")
        db.execSQL("CREATE TABLE event(time INTEGER, type TEXT, detail TEXT)")
        db.execSQL("CREATE INDEX message_time ON message(time)"); db.execSQL("CREATE INDEX event_time ON event(time)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
    fun message(m: TonyMessage) = runCatching { writableDatabase.insert("message", null, ContentValues().apply { put("time", m.time); put("symbol", m.symbol); put("comm", m.comm.name); put("command", m.command); put("line", m.line); put("reason", m.reason); put("dir", m.dir); put("op", m.opId) }) }
    fun trade(t: TonyTrade) = runCatching { writableDatabase.insertWithOnConflict("trade", null, ContentValues().apply { put("id", t.id); put("symbol", t.symbol); put("profile", t.profile.name); put("dir", t.dir); put("entry_time", t.entryTime); put("exit_time", t.exitTime)
        put("net", if (t.known) t.net else 0.0); put("known", if (t.known) 1 else 0); put("simulated", if (t.simulated) 1 else 0); put("raw", t.save()) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun event(type: String, detail: String, time: Long = System.currentTimeMillis()) = runCatching { writableDatabase.insert("event", null, ContentValues().apply { put("time", time); put("type", type); put("detail", detail.take(600)) })
        if (time % 50 == 0L) writableDatabase.execSQL("DELETE FROM event WHERE time < ?", arrayOf(time - 14 * 86_400_000L)) }
    /** The last [n] messages of [symbol], oldest first. */
    fun messages(symbol: String, n: Int): List<TonyMessage> = runCatching { val out = ArrayList<TonyMessage>()
        readableDatabase.rawQuery("SELECT time, comm, command, line, reason, dir, op FROM message WHERE symbol = ? ORDER BY time DESC LIMIT ?", arrayOf(symbol, n.toString())).use { c ->
            while (c.moveToNext()) { val comm = runCatching { TonyComm.valueOf(c.getString(1)) }.getOrNull() ?: continue; val cmd = c.getString(2); val line = c.getString(3); val reason = c.getString(4)
                out += TonyMessage(c.getLong(0), symbol, comm, cmd, line, reason, c.getInt(5), c.getLong(6), listOf("$cmd.", line, reason).filter { it.isNotEmpty() }.joinToString(" ")) } }
        out.reversed() }.getOrDefault(emptyList())
    fun events(n: Int): List<Triple<Long, String, String>> = runCatching { val out = ArrayList<Triple<Long, String, String>>()
        readableDatabase.rawQuery("SELECT time, type, detail FROM event ORDER BY time DESC LIMIT ?", arrayOf(n.toString())).use { c -> while (c.moveToNext()) out += Triple(c.getLong(0), c.getString(1), c.getString(2)) }; out }.getOrDefault(emptyList())
    fun counts(): Pair<Int, Int> { fun n(t: String): Int = runCatching { readableDatabase.rawQuery("SELECT COUNT(*) FROM " + t, null).use { c -> c.moveToFirst(); c.getInt(0) } }.getOrDefault(0)
        return Pair(n("message"), n("trade")) }
}

/**
 * XAUUSD prices from the source the user configured: an HTTPS address answering a JSON object in which [bidKey] and [askKey] (dotted paths
 * allowed, e.g. "data.bid") hold the broker's bid and ask. Nothing is assumed about any provider and no price of another asset is ever
 * used in its place: with no address, or with an answer that cannot be read, there is simply no gold quote and Tony does not enter.
 */
class GoldSource(private val url: String, private val header: String, private val bidKey: String, private val askKey: String) {
    @Volatile var error = if (url.isBlank()) "fonte do XAUUSD não configurada" else "aguardando a primeira cotação"; private set
    @Volatile var latencyMs = -1L; private set
    val configured get() = url.startsWith("https://")
    private fun dig(o: JSONObject, path: String): Double { var cur: Any = o; for (k in path.split('.')) cur = (cur as? JSONObject)?.opt(k) ?: return Double.NaN
        return when (cur) { is Number -> cur.toDouble(); is String -> cur.toDoubleOrNull() ?: Double.NaN; else -> Double.NaN } }
    /** One request (call from a worker thread). Null when there is no usable quote; [error] then says why. */
    fun poll(now: Long): Quote? {
        if (!configured) { error = if (url.isBlank()) "fonte do XAUUSD não configurada" else "o endereço da fonte precisa começar com https://"; return null }
        return runCatching { val t0 = System.nanoTime(); val c = URL(url).openConnection() as HttpURLConnection; c.connectTimeout = 4000; c.readTimeout = 4000; c.setRequestProperty("Accept", "application/json")
            header.split(':', limit = 2).takeIf { it.size == 2 && it[0].isNotBlank() }?.let { c.setRequestProperty(it[0].trim(), it[1].trim()) }
            try { if (c.responseCode != 200) { error = "a fonte respondeu HTTP ${c.responseCode}"; return null }
                val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() }); val bid = dig(o, bidKey); val ask = dig(o, askKey)
                if (!(bid > 0) || !(ask > 0) || ask < bid || ask > bid * 1.02) { error = "a resposta não tem bid e ask válidos nos campos \"$bidKey\" e \"$askKey\""; return null }
                latencyMs = (System.nanoTime() - t0) / 1_000_000; error = ""; Quote("XAUUSD", bid, ask, now) } finally { c.disconnect() } }.getOrElse { error = "sem resposta da fonte: " + (it.message ?: it.javaClass.simpleName); null }
    }
}

/** What Tony is doing, as the user must be told. Never ANALISANDO while the service is stopped. */
enum class TonyStatus(val label: String) { PARADO("PARADO"), ONLINE("ONLINE"), ANALISANDO("ANALISANDO"), AGUARDANDO("AGUARDANDO OPORTUNIDADE"), ACOMPANHANDO("ACOMPANHANDO OPERAÇÃO"), INSTAVEL("CONEXÃO INSTÁVEL"), PAUSADO("PAUSADO") }

/** In-process state shared by the service (writer, analysis thread) and the screens (readers). Each published view is immutable. */
object TonyHub {
    @Volatile var running = false
    @Volatile var view: TonyCoreView? = null
    @Volatile var status = TonyStatus.PARADO
    /** Feed figures for the screens: reconnects, ms from the exchange event to the app (-1 unknown), source name, last error. */
    @Volatile var reconnects = 0; @Volatile var latencyMs = -1L; @Volatile var source = ""; @Volatile var feedNote = ""
    @Volatile var down: List<String> = emptyList()
    @Volatile var service: TonyService? = null
    fun clear() { running = false; view = null; status = TonyStatus.PARADO; service = null; feedNote = ""; down = emptyList() }
}
