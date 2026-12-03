package btc.engine

import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max

/** Summary of Oráculo operations. Money is USD per 1 BTC after costs. */
internal class OracleMetrics(val t: List<OracleTrade>, days: Double, extra: Double = 0.0) {
    val n = t.size; val perDay = if (days > 0) n / days else 0.0
    private val pnl = t.map { it.net - extra }
    val hit = if (n == 0) 0.0 else pnl.count { it > 0 }.toDouble() / n
    val net = pnl.sum(); val exp = if (n == 0) 0.0 else net / n
    val pf = pnl.filter { it < 0 }.sum().let { gl -> if (gl == 0.0) 0.0 else pnl.filter { it > 0 }.sum() / -gl }
    val dd: Double; val streak: Int
    init { var eq = 0.0; var peak = 0.0; var m = 0.0; var s = 0; var ms = 0; for (x in pnl) { eq += x; peak = max(peak, eq); m = max(m, peak - eq); if (x <= 0) { s++; ms = max(ms, s) } else s = 0 }; dd = m; streak = ms }
    private fun share(k: String) = if (n == 0) 0.0 else 100.0 * t.count { it.why == k } / n
    fun row(name: String) = String.format(Locale.US, "| %s | %d | %.1f | %.1f%% | %.2f | %.2f | %.0f | %.0f | %d | %.0f%% | %.0f%% | %.0f%% | %.0f%% | %.1f |", name, n, perDay, hit * 100, pf, exp, net, dd, streak,
        share("ALVO"), share("STOP"), share("REVERSAO"), share("TEMPO"), if (n == 0) 0.0 else t.sumOf { it.bars }.toDouble() / n)
    companion object { const val HEAD = "| Operações | Por dia | Acerto líquido | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Maior sequência de perdas | Saiu no alvo | Saiu no stop | Saiu por reversão | Saiu por tempo | Candles médios |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|---|" }
}

/**
 * Section 9 of the scalping lab: the 5.3 rapid decision engine replayed on closed M1 candles, level by level,
 * against the 5.2 reference. Each candle is one tick with its real high and low (the stop is checked first).
 */
internal fun oracleSupreme(f: Features, times: LongArray, spec: Array<ByteArray>, core: ByteArray, bucket: ByteArray, cfg: EngineConfig, inst: Instrument,
                           valA: Int, testA: Int, n: Int, cost: Double, ctxTable: Map<Int, DoubleArray>, roomsDir: (Int) -> Int, out: (String) -> Unit): Triple<Boolean, Map<OracleLevel, DoubleArray>, BooleanArray> {
    out(""); out("## 9. Oráculo Supreme (5.3): motor de decisão rápida, por nível de agressividade")
    out(""); out("Cada operação começa no comando ENTRE NO SCALP e termina no SAIA DO SCALP: alvo projetado (mediana histórica da condição), stop técnico de ${Oracle.INVALID_ATR} ATR, leitura virando para o lado oposto ou ${Oracle.HORIZON} candles sem chegar ao alvo. Custo de US\$ $cost por operação. Nesta seção cada candle fechado é uma leitura (máxima e mínima reais, stop conferido antes do alvo), então a espera intravela não aparece aqui: ela é medida na seção 10 com dados de 1 segundo.")
    fun run(lv: OracleLevel, a: Int, b: Int, weightOf: ((Int, Int) -> Double)? = null, wise: BooleanArray = booleanArrayOf(false, false, false)): Triple<List<OracleTrade>, Int, Int> {
        val desk = OracleDesk(inst, lv, wisdom = OracleWisdom(wise[0], wise[1], wise[2])) { cfg }; val all = ArrayList<OracleTrade>(); var cmds = 0; var warns = 0
        for (i in a until b) { if (f.atr[i].isNaN()) continue; val ctx = bucket[i].toInt() / 4
            val c = Oracle.consensus(lv.activeOnly, -1, weightOf?.let { w -> { id: Int -> w(id, ctx) } }) { id -> spec[id - 1][i].toInt() }
            val msgs = desk.step(OracleTick(times[i], times[i] / 60_000, f.close[i], f.s.h[i], f.s.l[i], true, f.atr[i], c, core[i].toInt(), rooms = { roomsDir(i) })) { d, strong -> Oracle.project(inst.symbol, f, i, d, strong, cfg) }
            cmds += msgs.count { it.command != OracleCommand.NENHUM }; warns += msgs.count { it.command == OracleCommand.ATENCAO }; all += desk.drainTrades() }
        return Triple(all, cmds, warns)
    }
    fun days(a: Int, b: Int) = (b - a) / 1440.0
    val levelStats = HashMap<OracleLevel, DoubleArray>()
    for ((nm, a, b) in listOf(Triple("Validação 2026-S1", valA, testA), Triple("Teste 2026-S2 (fora da amostra)", testA, n))) {
        out(""); out("### $nm"); out(""); out("| Nível " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
        for (lv in OracleLevel.entries) { val (tr, cmds, warns) = run(lv, a, b); out(OracleMetrics(tr, days(a, b)).row(lv.label))
            if (b == n) { OracleMetrics(tr, days(a, b)).let { levelStats[lv] = doubleArrayOf(it.perDay, it.hit, it.pf, it.exp) }; out(OracleMetrics(tr, days(a, b), 2.0).row(lv.label + " · custo +US\$ 2")); out(OracleMetrics(tr, days(a, b), -cost).row(lv.label + " · antes do custo"))
                out(String.format(Locale.US, "| ↳ carga de mensagens | %.1f comandos por dia, %.2f ATENÇÃO por operação | | | | | | | | | | | | |", cmds / days(a, b), if (tr.isEmpty()) 0.0 else warns.toDouble() / tr.size)) } }
    }
    out(""); out("### Por tipo de detecção (teste)")
    out(""); out("Consenso = a média ponderada passou do limiar do nível; leitura rápida = só as famílias rápidas (momentum, rompimento, fluxo, continuação, price action); motor principal = gatilho do motor de sinais.")
    out(""); out("| Nível · detecção " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
    for (lv in OracleLevel.entries) { val tr = run(lv, testA, n).first; for (k in listOf("CONSENSO" to "consenso", "RAPIDA" to "leitura rápida", "MOTOR" to "motor principal")) { val x = tr.filter { it.kind == k.first }; if (x.isNotEmpty()) out(OracleMetrics(x, days(testA, n)).row(lv.label + " · " + k.second)) } }
    // ---- how late is the entry after an impulse candle? ----
    out(""); out("### Atraso depois de um candle de impulso (teste)")
    out(""); out("Impulso = candle com corpo de pelo menos 0,8 ATR depois de três candles de corpo menor que 0,5 ATR. Conta-se em quantos candles o nível deu a entrada para o lado do impulso (0 = no fechamento do próprio candle) e quantos impulsos ficaram sem entrada em 5 candles.")
    out(""); out("| Nível | Impulsos | Entrada no próprio candle | Em até 2 candles | Sem entrada em 5 candles | Atraso médio (candles) |"); out("|---|---|---|---|---|---|")
    for (lv in OracleLevel.entries) {
        val entryBar = HashMap<Long, Int>(); for (t in run(lv, testA, n).first) entryBar[t.entryTime / 60_000] = t.dir
        var imp = 0; var same = 0; var two = 0; var none = 0; var lag = 0.0
        for (i in testA + 5 until n - 6) { val a = f.atr[i]; if (a.isNaN() || a <= 0) continue; val body = (f.close[i] - f.s.o[i]) / a; if (abs(body) < 0.8) continue
            if ((1..3).any { abs(f.close[i - it] - f.s.o[i - it]) / a >= 0.5 }) continue
            imp++; val d = if (body > 0) 1 else -1; val k = (0..5).firstOrNull { entryBar[times[i + it] / 60_000] == d }
            if (k == null) none++ else { lag += k; if (k == 0) same++; if (k <= 2) two++ } }
        out(String.format(Locale.US, "| %s | %d | %.1f%% | %.1f%% | %.1f%% | %.2f |", lv.label, imp, 100.0 * same / max(1, imp), 100.0 * two / max(1, imp), 100.0 * none / max(1, imp), if (imp == none) 0.0 else lag / (imp - none)))
    }
    // ---- per-context weights: chosen on validation, shown on test ----
    out(""); out("### Pesos por contexto (especialização dinâmica)")
    out(""); out("Peso de cada especialista medido no treino separadamente em tendência fraca, moderada e forte (mesmo limite 0,6–1,4). Só é ligado no aplicativo se melhorar a expectativa na validação em pelo menos US\$ 0,10 por operação (diferenças menores são ruído); o teste mostra o que aconteceu fora da amostra.")
    out(""); out("| Nível · pesos " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
    fun w(id: Int, ctx: Int) = ctxTable[id]?.getOrNull(ctx)?.takeIf { it > 0 }?.let { (it / 0.35).coerceIn(0.6, 1.4) } ?: Oracle.weight(id)
    val lv = OracleLevel.AGRESSIVO
    val vs = OracleMetrics(run(lv, valA, testA).first, days(valA, testA)); val vc = OracleMetrics(run(lv, valA, testA, ::w).first, days(valA, testA))
    out(vs.row("Validação · fixos")); out(vc.row("Validação · por contexto"))
    out(OracleMetrics(run(lv, testA, n).first, days(testA, n)).row("Teste · fixos")); out(OracleMetrics(run(lv, testA, n, ::w).first, days(testA, n)).row("Teste · por contexto"))
    val use = vc.exp - vs.exp >= 0.10           // a real difference, not rounding noise: at least US$ 0.10 per operation
    out(""); out(if (use) "Na validação os pesos por contexto foram melhores por margem real: ficam LIGADOS no aplicativo." else "Na validação os pesos por contexto não foram melhores que os fixos por margem real: ficam DESLIGADOS no aplicativo (a tabela é mantida só para consulta).")
    // ---- the Oráculo's own rules: each one chosen on validation, shown on test ----
    out(""); out("### Núcleo do Oráculo: regras próprias de veto")
    out(""); out("Três regras sobre o próprio comportamento, sem olhar o futuro: (1) não entrar contra o lado das três salas; (2) não entrar depois de ${OracleWisdom.CHOP} entradas em 10 minutos (serrote); (3) não repetir o lado depois de ${OracleWisdom.STREAK} perdas seguidas nele. Cada regra só é ligada no aplicativo se melhorar a expectativa na validação em pelo menos US\$ 0,10 por operação; o teste mostra o que aconteceu depois.")
    out(""); out("| Agressivo · regra " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
    val names = listOf("contra as salas", "serrote", "perdas seguidas"); val wise = BooleanArray(3)
    out(vs.row("Validação · sem regras")); val ts = OracleMetrics(run(lv, testA, n).first, days(testA, n)); out(ts.row("Teste · sem regras"))
    for (k in 0..2) { val one = BooleanArray(3) { it == k }
        val v1 = OracleMetrics(run(lv, valA, testA, null, one).first, days(valA, testA)); val t1 = OracleMetrics(run(lv, testA, n, null, one).first, days(testA, n))
        out(v1.row("Validação · " + names[k])); out(t1.row("Teste · " + names[k])); wise[k] = v1.exp - vs.exp >= 0.10 }
    if (wise.any { it }) out(OracleMetrics(run(lv, testA, n, null, wise).first, days(testA, n)).row("Teste · regras ligadas juntas"))
    out(""); out("Ligadas no aplicativo: " + (names.filterIndexed { k, _ -> wise[k] }.joinToString(", ").ifEmpty { "nenhuma (nenhuma melhorou a validação por margem real)" }) + ". As outras continuam só como comentário do Oráculo, sem vetar entrada.")
    return Triple(use, levelStats, wise)
}

/**
 * RAPID LAB: `rapid <m1.csv> <seconds.csv> <report.md> [cost]`. Replays the live pipeline inside the candle with real
 * 1-second data: every 10 s the forming M1 candle is rebuilt, the indicators and the 40 specialists are recomputed
 * on it and the Oráculo decides, exactly as the app does. The period is the last days of the test half (out of sample).
 */
fun rapidLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(4)?.toDouble() ?: 6.4
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val idxOf = HashMap<Long, Int>(); for (i in candles.indices) idxOf[candles[i].openTime] = i
    // seconds grouped by minute
    class Sec(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Double, val trades: Double, val tb: Double)
    val byMin = java.util.TreeMap<Long, ArrayList<Sec>>()
    File(args[2]).bufferedReader().lineSequence().drop(1).forEach { line -> val p = line.split(','); val t = p[0].toLong()
        byMin.getOrPut(t / 60_000 * 60_000) { ArrayList() } += Sec(t, p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[6].toDouble(), p[7].toDouble()) }
    val minutes = byMin.keys.filter { (idxOf[it] ?: 0) >= 400 && byMin[it]!!.size >= 50 }
    val steps = intArrayOf(10, 20, 30, 40, 50, 60); val nT = minutes.size * steps.size
    class Snap(val time: Long, val bar: Long, val price: Double, val high: Double, val low: Double, val closed: Boolean, val atr: Double, val dirs: ByteArray, val core: Int, val ctx: Int, val second: Int, val proj: Array<Projection?>)
    val snaps = arrayOfNulls<Snap>(nT); val ind = Indicators.all(); val sc = ScalpConfig()
    println("rapid: ${minutes.size} minutos, $nT leituras")
    IntStream.range(0, nT).parallel().forEach { k ->
        val m = minutes[k / steps.size]; val s = steps[k % steps.size]; val j = idxOf.getValue(m); val secs = byMin.getValue(m)
        val part = secs.filter { it.t < m + s * 1000L }; val prevS = if (k % steps.size == 0) 0 else steps[k % steps.size - 1]
        val since = part.filter { it.t >= m + prevS * 1000L }
        if (part.isEmpty()) return@forEach
        val forming = Candle(m, part.first().o, part.maxOf { it.h }, part.minOf { it.l }, part.last().c, part.sumOf { it.v }, part.sumOf { it.trades }, part.sumOf { it.tb }, candles[j - 1].perpClose)
        val win = ArrayList<Candle>(400); win.addAll(candles.subList(j - 399, j)); win += forming
        val f = Features(Series(win), ind); val i = win.size - 1; val a = f.atr[i]; if (a.isNaN() || a <= 0) return@forEach
        val sw = SidewaysDetector.score(f, i, cfg); val rg = RegimeEngine.classify(f, i, cfg, sw); val v = ConsensusEngine.view(f, i, cfg, rg)
        val c = AgentContext(f, i, m, v, rg, sw, inst, cfg, null, m / 60_000, cost)
        val dirs = ByteArray(Specialists.COUNT) { Specialists.dirOf(it + 1, c).toByte() }
        val proj = arrayOf(Oracle.project(inst.symbol, f, i, 1, false, cfg), Oracle.project(inst.symbol, f, i, 1, true, cfg), Oracle.project(inst.symbol, f, i, -1, false, cfg), Oracle.project(inst.symbol, f, i, -1, true, cfg))
        val px = forming.close
        snaps[k] = Snap(m + s * 1000L, m / 60_000, px, if (since.isEmpty()) px else since.maxOf { it.h }, if (since.isEmpty()) px else since.minOf { it.l }, s == 60, a, dirs, ScalpEngine.trigger(f, i, v, sw, rg, cfg, sc).dir, DurationModel.bucket(f, i, cfg) / 4, s, proj)
    }
    val days = minutes.size / 1440.0
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun d(t: Long) = Instant.ofEpochMilli(t).toString().take(16).replace('T', ' ')
    out("# BTC Signal 5.3 — Laboratório de decisão rápida (dentro da vela)")
    out(); out("Dados reais BTCUSDT da Binance em candles de 1 segundo, de ${d(minutes.first())} a ${d(minutes.last())} UTC (${String.format(Locale.US, "%.1f", days)} dias, dentro do período de teste: as tabelas de calibração não viram esses dias). A cada 10 segundos o candle M1 em formação é remontado, os indicadores e os 40 especialistas são recalculados sobre ele e o Oráculo decide, como no aplicativo. Custo de US\$ $cost por operação.")
    out(); out("Limites desta medição: leituras a cada 10 s (o aplicativo recebe cerca de uma a cada 2 s); sem livro de ofertas nem futuros intravela (não há histórico); o veto de risco por spread não é simulado; a entrada é pelo preço da leitura, sem atraso de execução manual.")
    out(); out("| Nível " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
    val res = HashMap<OracleLevel, List<OracleTrade>>()
    for (lv in OracleLevel.entries) {
        val desk = OracleDesk(inst, lv) { cfg }; val all = ArrayList<OracleTrade>()
        for (sn in snaps) { sn ?: continue
            val c = Oracle.consensus(lv.activeOnly, -1, null) { id -> sn.dirs[id - 1].toInt() }
            desk.step(OracleTick(sn.time, sn.bar, sn.price, sn.high, sn.low, sn.closed, sn.atr, c, sn.core, second = sn.second)) { dd, strong -> sn.proj[(if (dd > 0) 0 else 2) + (if (strong) 1 else 0)] }
            all += desk.drainTrades() }
        res[lv] = all; out(OracleMetrics(all, days).row(lv.label)); out(OracleMetrics(all, days, 2.0).row(lv.label + " · custo +US\$ 2")); out(OracleMetrics(all, days, -cost).row(lv.label + " · antes do custo"))
    }
    out(); out("## Velocidade de emissão")
    out(); out("Segundo do candle em que o comando de entrada saiu (60 = só no fechamento). \"Antecipação\" compara com a Referência 5.2: para cada entrada do nível, procura-se a entrada da Referência para o mesmo lado nos 3 minutos seguintes e mede-se quantos segundos antes o nível falou e a diferença de preço a favor (positivo = entrou melhor que a Referência).")
    out(); out("| Nível | Entradas | Segundo médio da entrada | Entradas antes do fechamento | Com par na Referência | Antecipação média (s) | Preço a favor (US\$, média) | Sem par (só o nível viu) | Acerto líquido das sem par |"); out("|---|---|---|---|---|---|---|---|---|")
    val ref = res.getValue(OracleLevel.REFERENCIA)
    for (lv in OracleLevel.entries) { val t = res.getValue(lv); if (t.isEmpty()) continue
        var pair = 0; var lead = 0.0; var adv = 0.0; val alone = ArrayList<OracleTrade>()
        for (x in t) { val r = ref.firstOrNull { it.dir == x.dir && it.entryTime >= x.entryTime && it.entryTime - x.entryTime <= 180_000 }
            if (r == null) alone += x else { pair++; lead += (r.entryTime - x.entryTime) / 1000.0; adv += (r.entry - x.entry) * x.dir } }
        out(String.format(Locale.US, "| %s | %d | %.0f | %.0f%% | %d | %.0f | %.2f | %d | %.1f%% |", lv.label, t.size, t.map { it.second }.average(), 100.0 * t.count { it.second < 60 } / t.size, pair, if (pair == 0) 0.0 else lead / pair, if (pair == 0) 0.0 else adv / pair,
            alone.size, if (alone.isEmpty()) 0.0 else 100.0 * alone.count { it.net > 0 } / alone.size)) }
    out(); out("## Entradas intravela contra entradas no fechamento, dentro de cada nível")
    out(); out("| Nível · momento da entrada " + OracleMetrics.HEAD.replace("\n|", "\n|---|"))
    for (lv in OracleLevel.entries.drop(1)) { val t = res.getValue(lv); out(OracleMetrics(t.filter { it.second < 60 }, days).row(lv.label + " · antes do fechamento")); out(OracleMetrics(t.filter { it.second >= 60 }, days).row(lv.label + " · no fechamento")) }
    out(); out("Leitura: mais operações por dia não é melhoria. O que importa é a expectativa e o profit factor depois do custo; a antecipação só vale se o \"preço a favor\" for maior que o que se perde nas entradas que a Referência nunca confirmou.")
    File(args[3]).writeText(sb.toString())
}
