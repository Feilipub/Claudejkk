package btc.engine

/** Manual check of [SecondFeed] against the real exchange: prints what arrives for some seconds. Args: symbol, seconds, "mid" or "trade". */
fun main(args: Array<String>) {
    val sym = args.getOrElse(0) { "EURUSDT" }; val secs = args.getOrElse(1) { "30" }.toInt(); val mid = args.getOrElse(2) { "mid" } == "mid"; var n = 0; var changed = 0; var first = 0L; var last = 0L; var gaps = 0
    val f = SecondFeed(sym, { s -> synchronized(sym) { n++; if (s.v > 0) changed++; if (first == 0L || s.t < first) first = s.t; if (last != 0L && s.t - last != 1000L && s.t > last) gaps++; if (s.t > last) last = s.t } }, mid = mid)
    f.start(); val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < secs * 1000L) { Thread.sleep(5000); println("connected=${f.connected} synced=${f.synced} offset=${f.clockOffset}ms note='${f.note}' seconds=$n changed=$changed gaps=$gaps spread=${f.spread} latency=${f.latencyMs} lagOfLastSecond=${if (last == 0L) -1 else f.now() - last - 1000}ms") }
    f.stop(); println("DONE seconds=$n span=${(last - first) / 1000 + 1} changed=$changed gaps=$gaps reconnects=${f.reconnects}"); System.exit(0)
}
