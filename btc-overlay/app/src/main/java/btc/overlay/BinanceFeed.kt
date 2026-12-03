package btc.overlay

import btc.engine.Candle
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Live 1-minute candles from Binance: REST bootstrap of recent history, then the kline
 * WebSocket (updates several times per second). Falls back across mirror hosts.
 * [onUpdate] receives a snapshot of the candles (last one may still be forming) and
 * whether the last candle just closed. Callbacks arrive on OkHttp's thread.
 */
class BinanceFeed(
    private val symbol: String,
    private val onUpdate: (candles: List<Candle>, closed: Boolean) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS).build()
    private val restHosts = listOf("https://api.binance.com", "https://api1.binance.com", "https://data-api.binance.vision")
    private val wsHosts = listOf("wss://stream.binance.com:9443", "wss://data-stream.binance.vision")
    private val candles = ArrayList<Candle>(MAX + 1)
    private var ws: WebSocket? = null
    private var wsIndex = 0
    @Volatile private var running = false

    fun start() {
        running = true
        Thread { bootstrap(); connect() }.start()
    }

    fun stop() {
        running = false; ws?.cancel(); client.dispatcher.executorService.shutdown()
    }

    private fun bootstrap() {
        for (host in restHosts) {
            try {
                val req = Request.Builder().url("$host/api/v3/klines?symbol=$symbol&interval=1m&limit=$MAX").build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val arr = JSONArray(r.body!!.string())
                    synchronized(candles) {
                        candles.clear()
                        for (i in 0 until arr.length()) {
                            val k = arr.getJSONArray(i)
                            candles += Candle(k.getLong(0), k.getString(1).toDouble(), k.getString(2).toDouble(),
                                k.getString(3).toDouble(), k.getString(4).toDouble(), k.getString(5).toDouble())
                        }
                    }
                    onStatus("Historico carregado")
                    return
                }
            } catch (e: Exception) { onStatus("Falha em $host") }
        }
    }

    private fun connect() {
        if (!running) return
        val url = "${wsHosts[wsIndex % wsHosts.size]}/ws/${symbol.lowercase()}@kline_1m"
        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = onStatus("Ao vivo")
            override fun onMessage(webSocket: WebSocket, text: String) = handle(text)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry()
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry()
        })
    }

    private fun retry() {
        if (!running) return
        onStatus("Reconectando...")
        wsIndex++
        Thread { Thread.sleep(1000); if (candles.isEmpty()) bootstrap(); connect() }.start()
    }

    private fun handle(text: String) {
        val k = JSONObject(text).optJSONObject("k") ?: return
        val c = Candle(k.getLong("t"), k.getString("o").toDouble(), k.getString("h").toDouble(),
            k.getString("l").toDouble(), k.getString("c").toDouble(), k.getString("v").toDouble())
        val closed = k.getBoolean("x")
        val snapshot: List<Candle>
        synchronized(candles) {
            if (candles.isNotEmpty() && candles.last().openTime == c.openTime) candles[candles.size - 1] = c
            else if (candles.isEmpty() || c.openTime > candles.last().openTime) candles += c
            while (candles.size > MAX) candles.removeAt(0)
            snapshot = ArrayList(candles)
        }
        if (snapshot.size >= MIN_BARS) onUpdate(snapshot, closed)
    }

    companion object {
        const val MAX = 400
        const val MIN_BARS = 60
    }
}
