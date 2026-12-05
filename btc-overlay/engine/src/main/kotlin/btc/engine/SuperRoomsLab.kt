package btc.engine

import java.io.File
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * SUPER SALAS LAB: `superrooms <csv> <report.md> <SuperRoomStats.kt>`. Same data, same 60/40 split, same cost and the
 * same exits of [RoomStats] as the rooms lab, so the only thing that changes between variants is which side is called.
 * Everything fitted (context cuts, memory prior, weights, correlations, holding times, which variant to use) is fitted
 * on the selection period; the test period is only measured.
 */
fun superRoomsLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = RoomStats.cost; val n = candles.size; val w = RoomCtx.WINDOW
    val nt = SuperRooms.TRADERS; val nf = SuperRooms.FAMILIES; val nc = RoomContext.COUNT; val nv = SuperRooms.VARIANTS
    val c = DoubleArray(n) { candles[it].close }; val times = LongArray(n) { candles[it].openTime }
    /** Strictness levels of the reviewers measured side by side: tolerant, base, strict. */
    val stricts = doubleArrayOf(0.75, 1.0, 1.33); val base = 1
    fun f(x: Double, d: Int = 2) = if (x.isNaN()) "–" else String.format(Locale.US, "%.${d}f", x)
    fun day(i: Int) = java.time.Instant.ofEpochMilli(times[i]).toString().take(10)
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s) }

    // ---- pass over the data: every trader's vote, how long it has stood, and its reviewer's evidence at three strictness levels ----
    val votes = ByteArray(n * nt); val evid = ByteArray(n * nt); val atrs = DoubleArray(n) { Double.NaN }; val atrPct = DoubleArray(n) { Double.NaN }; val ers = DoubleArray(n) { Double.NaN }
    val neutral = SuperModel.neutral(cost); val t0 = System.currentTimeMillis()
    IntStream.range(w - 1, n).parallel().forEach { i ->
        val sc = SuperRooms.scan(candles.subList(max(0, i - SuperRooms.CANDLES + 1), i + 1), times[i]) ?: return@forEach
        val rc = RoomContext.of(sc.x, sc.base, neutral); atrs[i] = sc.base.atr; atrPct[i] = rc.atrPct; ers[i] = rc.er
        for (k in 0 until nt) { val v = sc.votes[k].toInt(); votes[i * nt + k] = v.toByte(); if (v == 0 || v == RoomCtx.ABSTAIN) continue
            var e = 0; for (j in stricts.indices) e = e or (Assistants.all[k].evidence(sc.x, v, rc, sc.ages[k].toInt(), stricts[j]) shl (2 * j)); evid[i * nt + k] = e.toByte() }
    }
    System.err.println("scan: ${(System.currentTimeMillis() - t0) / 1000}s")
    val fam = ByteArray(n * nf); IntStream.range(0, n).parallel().forEach { i -> for (g in 0 until nf) fam[i * nf + g] = SuperRooms.familyVote(votes, i * nt, g, null).toByte() }
    val split = (n * 0.6).toInt()

    // ---- fitting, always on a stated range of bars ----
    fun ctxOf(m: SuperModel) = ByteArray(n) { i -> if (atrPct[i].isNaN()) 0 else RoomContext.index(atrPct[i], ers[i], m.volCuts, m.trendEr).toByte() }
    class Fit(val model: SuperModel, val ctx: ByteArray, val famN: IntArray, val famG: DoubleArray, val scale: Double, val corrPairs: List<Triple<Int, Int, Double>>)
    fun fit(a0: Int, b: Int): Fit {
        val a = max(a0, w); val ps = (a until b).map { atrPct[it] }.filter { !it.isNaN() }.sorted(); val es = (a until b).map { ers[it] }.filter { !it.isNaN() }.sorted()
        val cuts = doubleArrayOf(ps[ps.size / 3], ps[ps.size * 2 / 3]); val trendEr = es[es.size / 2]
        val ctx = ByteArray(n) { i -> if (atrPct[i].isNaN()) 0 else RoomContext.index(atrPct[i], ers[i], cuts, trendEr).toByte() }
        val prior = MemoryTable()          // each trader writes only its own cells, so the parallel loop needs no lock
        IntStream.range(0, nt).parallel().forEach { k -> for (i in a + 1 until b - TraderMemory.HOLD_BARS) { val d = votes[i * nt + k].toInt(); if (d == 0 || d == RoomCtx.ABSTAIN || d == votes[(i - 1) * nt + k].toInt()) continue
            prior.add(k * nc + ctx[i], (c[i + TraderMemory.HOLD_BARS] - c[i]) * d, cost) } }
        val fn = IntArray(nf * nc); val fg = DoubleArray(nf * nc)
        IntStream.range(0, nf).parallel().forEach { g -> for (i in a + 1 until b - TraderMemory.HOLD_BARS) { val d = fam[i * nf + g].toInt(); if (d == 0 || d == fam[(i - 1) * nf + g].toInt()) continue
            fn[g * nc + ctx[i]]++; fg[g * nc + ctx[i]] += (c[i + TraderMemory.HOLD_BARS] - c[i]) * d } }
        // weight = 1 + (family's result before cost in this context) / (the 90th percentile of the size of that result across the measured cells):
        // an average cell stays near 1 and only the clearest cells reach the bounds
        val meas = (0 until nf * nc).filter { fn[it] >= TraderMemory.MIN_CELL }.map { abs(fg[it] / fn[it]) }.sorted(); val scale = if (meas.isEmpty()) 1.0 else meas[(meas.size * 9 / 10).coerceAtMost(meas.size - 1)]
        val wts = DoubleArray(nf * nc) { if (fn[it] < TraderMemory.MIN_CELL || scale <= 0.0) 1.0 else (1 + fg[it] / fn[it] / scale).coerceIn(SuperRooms.W_MIN, SuperRooms.W_MAX) }
        // pairwise correlation of the family votes inside each room
        val pairs = java.util.Collections.synchronizedList(ArrayList<Triple<Int, Int, Double>>())
        IntStream.range(0, nf * nf).parallel().forEach { q -> val x = q / nf; val y = q % nf; if (x >= y || x / SuperRooms.ROOM_FAMILIES != y / SuperRooms.ROOM_FAMILIES) return@forEach
            var sx = 0.0; var sy = 0.0; var sxy = 0.0; var sxx = 0.0; var syy = 0.0; val m = (b - a).toDouble()
            for (i in a until b) { val p = fam[i * nf + x].toDouble(); val q2 = fam[i * nf + y].toDouble(); sx += p; sy += q2; sxy += p * q2; sxx += p * p; syy += q2 * q2 }
            val vx = sxx / m - sx / m * sx / m; val vy = syy / m - sy / m * sy / m; pairs += Triple(x, y, if (vx <= 0 || vy <= 0) 0.0 else (sxy / m - sx / m * sy / m) / sqrt(vx * vy)) }
        val corr = DoubleArray(nf) { g -> 1.0 / (1 + pairs.count { (it.first == g || it.second == g) && it.third > SuperRooms.CORR_MAX }) }
        return Fit(SuperModel(cuts, trendEr, prior, wts, corr, emptyMap(), cost), ctx, fn, fg, scale, pairs.sortedByDescending { it.third })
    }

    // ---- one variant over the whole file: side, key and families on the side at every bar ----
    class Run(val dirs: ByteArray, val keys: ByteArray, val fams: ByteArray)
    val chunk = 8192
    fun run(cfg: SuperConfig, ft: Fit): Run { val dirs = ByteArray(n); val keys = ByteArray(n) { -1 }; val fs = ByteArray(n)
        val li = stricts.indexOfFirst { it == cfg.strict }.let { if (it < 0) base else it }; val mem = ft.model.memory
        val bad = BooleanArray(nt * nc) { mem.bad(it / nc, it % nc) }
        IntStream.range(0, (n + chunk - 1) / chunk).parallel().forEach { ch -> val vd = ByteArray(nt); val acc = DoubleArray(5)
            for (i in max(ch * chunk, w - 1) until min(n, (ch + 1) * chunk)) { val off = i * nt; val cx = ft.ctx[i].toInt()
                if (cfg.filter) for (k in 0 until nt) vd[k] = Assistant.verdict(votes[off + k].toInt(), (evid[off + k].toInt() shr (2 * li)) and 3, bad[k * nc + cx]).toByte()
                var fb = 0; var fsell = 0
                val d0 = SuperRooms.tally(0, votes, off, vd, cx, cfg, ft.model, acc); fb += acc[3].toInt(); fsell += acc[4].toInt()
                val d1 = SuperRooms.tally(1, votes, off, vd, cx, cfg, ft.model, acc); fb += acc[3].toInt(); fsell += acc[4].toInt()
                val d2 = SuperRooms.tally(2, votes, off, vd, cx, cfg, ft.model, acc); fb += acc[3].toInt(); fsell += acc[4].toInt()
                val d = RoomCtx.sgn((d0 + d1 + d2).toDouble()); dirs[i] = d.toByte()
                if (d != 0) { keys[i] = ((d0 * d + 1) + (d1 * d + 1) * 3 + (d2 * d + 1) * 9).toByte(); fs[i] = (if (d > 0) fb else fsell).toByte() } } }
        return Run(dirs, keys, fs) }

    // ---- holding time per combination of rooms (as the rooms lab does it) and the alert machine with the exits already chosen in RoomStats ----
    val hs = intArrayOf(1, 2, 5)
    class Acc { var cnt = 0; var win = 0; var sum = 0.0; fun add(x: Double) { cnt += 1; if (x > 0) win += 1; sum += x }; val exp get() = if (cnt == 0) Double.NaN else sum / cnt; val wr get() = if (cnt == 0) Double.NaN else win.toDouble() / cnt }
    fun table(r: Run, a: Int, b: Int): Array<Array<Acc>> { val t = Array(27) { Array(3) { Acc() } }
        for (i in max(a, w) until b - 5) { val d = r.dirs[i].toInt(); if (d == 0 || d == r.dirs[i - 1].toInt()) continue
            for (j in hs.indices) t[r.keys[i].toInt()][j].add((c[i + hs[j]] - c[i]) * d - cost) }
        return t }
    fun plansOf(r: Run, a: Int, b: Int): Map<Int, RoomPlan> { val t = table(r, a, b); val m = HashMap<Int, RoomPlan>()
        for (k in 0 until 27) if (t[k][0].cnt >= 200) m[k] = RoomPlan(hs[hs.indices.maxByOrNull { t[k][it].exp }!!], 0, 0.0, 0.0)
        return m }
    fun desk(r: Run, a: Int, b: Int, pl: Map<Int, RoomPlan>): List<RoomTrade> { val dk = RoomsDesk(0, 0, RoomStats.targetAtr, RoomStats.stopAtr, 0.0, RoomStats.flipExit, RoomStats.rearm)
        for (i in max(a, w) until b) { val d = r.dirs[i].toInt(); val k = if (d == 0) -1 else r.keys[i].toInt(); val t = times[i] + 60_000
            dk.update(RoomsView(t, emptyList(), d, k, pl[k], c[i], atrs[i]), c[i], t, candles[i].high, candles[i].low) }
        return dk.trades.toList() }
    fun barOf(t: RoomTrade): Int = java.util.Arrays.binarySearch(times, t.start - 60_000)
    class St(l: List<RoomTrade>, days: Double) { val cnt = l.size; val perDay = cnt / days
        private val nets = l.map { (it.exit - it.entry) * it.dir - cost }
        val exp = if (cnt == 0) Double.NaN else nets.average(); val gross = exp + cost; val win = if (cnt == 0) Double.NaN else nets.count { it > 0 } * 100.0 / cnt
        val pf = nets.filter { it > 0 }.sum().let { gp -> val gl = -nets.filter { it < 0 }.sum(); if (gl > 0) gp / gl else Double.NaN }
        val se = if (cnt < 2) Double.NaN else sqrt(nets.sumOf { (it - exp) * (it - exp) } / (cnt - 1) / cnt)
        val dd = run { var peak = 0.0; var eq = 0.0; var worst = 0.0; for (x in nets) { eq += x; if (eq > peak) peak = eq; if (peak - eq > worst) worst = peak - eq }; worst }
        /** Share of entries the next candle closed against. */
        val late = if (cnt == 0) Double.NaN else l.count { t -> val i = barOf(t); i >= 0 && i + 1 < n && (c[i + 1] - c[i]) * t.dir < 0 } * 100.0 / cnt
        val stop = if (cnt == 0) Double.NaN else l.count { it.why == "STOP" } * 100.0 / cnt
        val perDayNet = exp * perDay }

    val main = fit(0, split); val selDays = (split - w) / 1440.0; val tstDays = (n - split) / 1440.0
    class Variant(val name: String, val what: String, val cfg: SuperConfig) { lateinit var run: Run; lateinit var plans: Map<Int, RoomPlan>; lateinit var sel: St; lateinit var tst: St; lateinit var tstTrades: List<RoomTrade> }
    fun measure(v: Variant): Variant { v.run = run(v.cfg, main); v.plans = plansOf(v.run, 0, split); v.sel = St(desk(v.run, 0, split, v.plans), selDays); v.tstTrades = desk(v.run, split, n, v.plans); v.tst = St(v.tstTrades, tstDays); return v }
    val leads = doubleArrayOf(1.5, 2.0, 3.0)
    val leadRuns = leads.map { measure(Variant("C", "", SuperConfig(decor = true, familyLead = it))) }
    val lead = leads[leadRuns.indices.maxByOrNull { leadRuns[it].sel.exp }!!]
    val variants = listOf(
        Variant("A", "salas atuais (150 votos, um por trader)", SuperConfig.OFF),
        Variant("B", "A + filtro dos assistentes", SuperConfig(filter = true)),
        Variant("C", "A + descorrelação (uma opinião por estilo)", SuperConfig(decor = true, familyLead = lead)),
        Variant("D", "A + pesos por contexto", SuperConfig(weights = true)),
        Variant("E", "B + C + D", SuperConfig(true, true, true, stricts[1], lead)),
        Variant("E-", "E com assistentes mais tolerantes (limiares ×${f(1 / stricts[0])})", SuperConfig(true, true, true, stricts[0], lead)),
        Variant("E+", "E com assistentes mais rigorosos (limiares ×${f(1 / stricts[2])})", SuperConfig(true, true, true, stricts[2], lead)),
    ).map { measure(it) }
    val a = variants[0]
    /** A variant with almost no trades has an expectancy that is one or two lucky trades: it cannot be chosen. */
    val minPerDay = 1.0
    val use = variants.filter { it.sel.perDay >= minPerDay }.maxByOrNull { it.sel.exp } ?: a
    val beats = use !== a && use.tst.exp > a.tst.exp
    /** Rough yardstick only: the two runs trade the same candles, so their errors are not independent. */
    val seDiff = sqrt(a.tst.se * a.tst.se + use.tst.se * use.tst.se); val clear = beats && use.tst.exp - a.tst.exp > 2 * seDiff
    val paying = variants.filter { it.tst.exp > 0 }

    // ================= report =================
    out("# Laboratório das Super Salas"); out()
    out("Dados reais Binance BTCUSDT M1, ${day(w)} a ${day(n - 1)} ($n candles). Custo por operação: US$ ${f(cost)} por 1 BTC. Período de escolha (tudo que é ajustado sai daqui): ${day(w)} a ${day(split - 1)}. Período de teste, nunca usado em nenhum ajuste: ${day(split)} a ${day(n - 1)}.")
    out("Cada candle fechado é uma leitura; a revisão do candle i usa só dados até o candle i. Saídas iguais em todas as variantes, as já escolhidas no laboratório das salas (`RoomStats`): alvo ${RoomStats.targetAtr} ATR, stop ${RoomStats.stopAtr} ATR, " + (if (RoomStats.flipExit) "fecha na virada" else "não fecha na virada") + ", " + (if (RoomStats.rearm) "reentra no mesmo lado" else "não reentra no mesmo lado") + ". Só muda o lado chamado. O tempo de cada combinação de salas é escolhido para cada variante pelo mesmo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).")
    out(); out("Um \"assistente\" aqui é uma lista fixa de conferências aritméticas sobre os mesmos candles. Não há modelo de linguagem, rede neural nem aprendizado no aparelho: os pesos e a memória de referência saem deste arquivo e não mudam em produção.")

    out(); out("## 1. Contexto de mercado"); out()
    out("Seis contextos: volatilidade (ATR(14) em % do preço, tercis do período de escolha: cortes em ${f(main.model.volCuts[0], 4)}% e ${f(main.model.volCuts[1], 4)}%) × direcional ou lateral (eficiência de ${RoomContext.ER_BARS} candles a partir de ${f(main.model.trendEr, 3)}, a mediana do período de escolha)."); out()
    out("| Contexto | Leituras na escolha | Leituras no teste |"); out("|---|---|---|")
    for (k in 0 until nc) { val s1 = (w until split).count { main.ctx[it].toInt() == k }; val s2 = (split until n).count { main.ctx[it].toInt() == k }
        out("| ${RoomContext.label(k)} | ${f(s1 * 100.0 / (split - w), 1)}% | ${f(s2 * 100.0 / (n - split), 1)}% |") }

    out(); out("## 2. Os 30 tipos de assistente"); out()
    out("Um tipo por estilo real de `Rooms.kt`. Cada tipo confere o que a regra do seu trader não olha; os cinco assistentes de um estilo usam janelas próprias (coluna \"Janelas\"), então os 150 são diferentes entre si. Veredito: DISCORDA quando há mais pontos contra do que a favor (um histórico ruim no contexto conta como um ponto contra); ATRASADA quando o preço já andou o limite desde o candle em que o voto apareceu (acompanhado por até ${SuperRooms.AGE_BARS} candles)."); out()
    out("| Sala | Estilo do trader | Assistente | O que a regra não vê | Conferências (primeira variante) | Janelas |"); out("|---|---|---|---|---|---|")
    for ((s, sp) in Assistants.specialties.withIndex()) out("| ${Rooms.names[s / SuperRooms.ROOM_FAMILIES]} | ${sp.style} | ${sp.name} | ${sp.blind} | ${Assistants.all[s * nv].checkCodes.joinToString(", ")} | ${sp.spans.joinToString("/")} |")

    // verdict rates per style at the base strictness, with the selection-period memory
    val bad = BooleanArray(nt * nc) { main.model.memory.bad(it / nc, it % nc) }
    fun rates(a0: Int, b: Int): Array<LongArray> { val r = Array(nf) { LongArray(3) }
        IntStream.range(0, nf).parallel().forEach { g -> for (i in max(a0, w) until b) for (k in g * nv until (g + 1) * nv) { val v = votes[i * nt + k].toInt(); if (v == 0 || v == RoomCtx.ABSTAIN) continue
            r[g][Assistant.verdict(v, (evid[i * nt + k].toInt() shr (2 * base)) and 3, bad[k * nc + main.ctx[i]])]++ } }
        return r }
    val rs = rates(0, split); val rt = rates(split, n)
    out(); out("## 3. O que os assistentes disseram"); out()
    out("Votos revisados = cada candle em que o trader tinha um lado. Rigor base. Memória de referência: ${main.model.memory.badCells} das ${nt * nc} células trader × contexto têm histórico claramente ruim (pelo menos ${TraderMemory.MIN_CELL} chamadas e mais de US$ ${f(TraderMemory.BAD_MARGIN)} por chamada abaixo da média do próprio trader, na escolha)."); out()
    out("| Sala | Estilo | Escolha: votos revisados | concorda | discorda | atrasada | Teste: votos revisados | concorda | discorda | atrasada |"); out("|---|---|---|---|---|---|---|---|---|---|")
    fun rr(x: LongArray): String { val t = x.sum().toDouble(); return "${x.sum()} | ${f(x[0] * 100 / t, 1)}% | ${f(x[1] * 100 / t, 1)}% | ${f(x[2] * 100 / t, 1)}%" }
    for (g in 0 until nf) out("| ${Rooms.names[g / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[g * nv].style} | ${rr(rs[g])} | ${rr(rt[g])} |")
    val allS = LongArray(3) { j -> rs.sumOf { it[j] } }; val allT = LongArray(3) { j -> rt.sumOf { it[j] } }
    out("| Todas | – | ${rr(allS)} | ${rr(allT)} |")

    out(); out("## 4. Descorrelação"); out()
    out("As cinco variantes de um estilo contam como UMA opinião (lado da família = pelo menos ${SuperRooms.FAMILY_MIN_NET} variantes de vantagem). Uma sala passa a ter no máximo ${SuperRooms.ROOM_FAMILIES} opiniões. Além disso, famílias da mesma sala com correlação de votos acima de ${SuperRooms.CORR_MAX} na escolha dividem a voz: peso 1/(1 + número de parceiras)."); out()
    val hot = main.corrPairs.filter { it.third > SuperRooms.CORR_MAX }
    out(if (hot.isEmpty()) "Nenhum par de famílias da mesma sala passou de ${SuperRooms.CORR_MAX} na escolha. As maiores correlações medidas:" else "${hot.size} par(es) acima de ${SuperRooms.CORR_MAX} na escolha. As maiores correlações medidas:"); out()
    out("| Sala | Família | Família | Correlação dos votos (escolha) |"); out("|---|---|---|---|")
    for (p in main.corrPairs.take(max(8, hot.size))) out("| ${Rooms.names[p.first / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[p.first * nv].style} | ${Rooms.traders[p.second * nv].style} | ${f(p.third)} |")
    out(); out("Vantagem mínima entre as opiniões para a sala tomar lado, escolhida na escolha (variante C):"); out()
    out("| Vantagem mínima (famílias) | Escolha: operações por dia | Escolha: expectativa | Teste: operações por dia | Teste: expectativa |"); out("|---|---|---|---|---|")
    for ((j, v) in leadRuns.withIndex()) out("| ${leads[j]}${if (leads[j] == lead) " (usada)" else ""} | ${f(v.sel.perDay, 1)} | ${f(v.sel.exp)} | ${f(v.tst.perDay, 1)} | ${f(v.tst.exp)} |")

    out(); out("## 5. Pesos por família e contexto"); out()
    out("Peso = 1 + (resultado médio da família antes do custo, segurando ${TraderMemory.HOLD_BARS} candles, neste contexto, na escolha) ÷ ${f(main.scale)} (percentil 90 do tamanho desse resultado entre as células medidas), limitado a ${SuperRooms.W_MIN}–${SuperRooms.W_MAX}. Célula com menos de ${TraderMemory.MIN_CELL} chamadas: peso 1. Entre parênteses, o resultado médio antes do custo em US$."); out()
    out("| Sala | Família | " + (0 until nc).joinToString(" | ") { RoomContext.label(it) } + " |"); out("|---|---|" + "---|".repeat(nc))
    for (g in 0 until nf) out("| ${Rooms.names[g / SuperRooms.ROOM_FAMILIES]} | ${Rooms.traders[g * nv].style} | " + (0 until nc).joinToString(" | ") { k -> val q = g * nc + k; f(main.model.weights[q]) + " (" + (if (main.famN[q] < TraderMemory.MIN_CELL) "n=${main.famN[q]}" else f(main.famG[q] / main.famN[q])) + ")" } + " |")
    val wl = main.model.weights; out(); out("Pesos no piso (${SuperRooms.W_MIN}): ${wl.count { it <= SuperRooms.W_MIN }} de ${wl.size}. No teto (${SuperRooms.W_MAX}): ${wl.count { it >= SuperRooms.W_MAX }}. Sem casos suficientes (peso 1): ${main.famN.count { it < TraderMemory.MIN_CELL }}.")

    out(); out("## 6. As variantes, na escolha e no teste"); out()
    out("Máquina de alertas (`RoomsDesk`) com as mesmas saídas. Valores em US$ por operação a 1 BTC. \"Entradas atrasadas\" = o candle seguinte à entrada fechou contra. \"±\" = erro-padrão da expectativa. Drawdown = maior queda do resultado acumulado, em US$ por 1 BTC."); out()
    fun tableOf(title: String, st: (Variant) -> St) { out("### $title"); out()
        out("| Variante | O que é | Operações | Por dia | Acerto líquido | Expectativa | ± | Antes do custo | Profit factor | Drawdown máx. | Entradas atrasadas | Fechou no stop | Resultado por dia |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|---|")
        for (v in variants) { val s = st(v); out("| ${v.name} | ${v.what} | ${s.cnt} | ${f(s.perDay, 1)} | ${f(s.win, 1)}% | ${f(s.exp)} | ${f(s.se)} | ${f(s.gross)} | ${f(s.pf)} | ${f(s.dd, 0)} | ${f(s.late, 1)}% | ${f(s.stop, 1)}% | ${f(s.perDayNet, 0)} |") }; out() }
    tableOf("Escolha (${day(w)} a ${day(split - 1)})") { it.sel }; tableOf("Teste (${day(split)} a ${day(n - 1)})") { it.tst }
    out("Variante gravada em `SuperRoomStats.use`: **${use.name}** (${use.what}), a de maior expectativa na escolha entre as que fizeram pelo menos ${f(minPerDay, 0)} operação por dia.")

    // early vs confirmed entries of the chosen variant, test period
    out(); out("### Entradas iniciais e confirmadas (variante ${use.name}, teste)"); out()
    out("\"Inicial\" = lado formado com menos de ${SuperRooms.EARLY_FAMILIES} famílias a favor, somando as três salas. O candle em formação, que o aplicativo também marca como inicial, não está medido."); out()
    out("| Entrada | Operações | Acerto líquido | Expectativa | Antes do custo |"); out("|---|---|---|---|---|")
    for ((nm, sel) in listOf<Pair<String, (RoomTrade) -> Boolean>>("inicial" to { t -> barOf(t).let { it >= 0 && use.run.fams[it] < SuperRooms.EARLY_FAMILIES } }, "confirmada" to { t -> barOf(t).let { it >= 0 && use.run.fams[it] >= SuperRooms.EARLY_FAMILIES } })) {
        val s = St(use.tstTrades.filter(sel), tstDays); out("| $nm | ${s.cnt} | ${f(s.win, 1)}% | ${f(s.exp)} | ${f(s.gross)} |") }

    // ---- walk-forward ----
    out(); out("## 7. Walk-forward"); out()
    val seg = IntArray(6) { w + ((n - w).toLong() * it / 5).toInt() }
    val wfUse = use !== a && use.name != "E"
    out("O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha, cortes de contexto, memória, pesos, correlações, tempos e (onde há descorrelação) a vantagem mínima são ajustados no trecho k e medidos no trecho k+1, que não participou de nada. A = salas atuais; E = filtro + descorrelação + pesos, rigor base" + (if (wfUse) "; ${use.name} = a variante gravada" else "") + "."); out()
    out("| Ajuste | Medição | A: operações | A: expectativa | A: antes do custo | E: operações | E: expectativa | E: antes do custo | E − A" + (if (wfUse) " | ${use.name}: operações | ${use.name}: expectativa | ${use.name}: antes do custo | ${use.name} − A" else "") + " |"); out("|---|---|---|---|---|---|---|---|---|" + (if (wfUse) "---|---|---|---|" else ""))
    val wfA = ArrayList<Double>(); val wfE = ArrayList<Double>(); val wfU = ArrayList<Double>()
    val runA = a.run
    for (k in 0 until 4) { val fa = seg[k]; val fb = seg[k + 1]; val fc = seg[k + 2]; val d1 = (fb - fa) / 1440.0; val d2 = (fc - fb) / 1440.0; val ft = fit(fa, fb)
        val sa = St(desk(runA, fb, fc, plansOf(runA, fa, fb)), d2)
        /** One variant fitted on the fold and measured on the next; with de-correlation the lead is chosen inside the fold. */
        fun forward(cfg: SuperConfig): St { var bestR: Run? = null; var bestP: Map<Int, RoomPlan> = emptyMap(); var bestX = -Double.MAX_VALUE
            for (l in (if (cfg.decor) leads.toList() else listOf(cfg.familyLead))) { val r = run(cfg.copy(familyLead = l), ft); val pl = plansOf(r, fa, fb); val s = St(desk(r, fa, fb, pl), d1)
                if (s.perDay >= minPerDay && s.exp > bestX) { bestX = s.exp; bestR = r; bestP = pl } }
            return bestR?.let { St(desk(it, fb, fc, bestP), d2) } ?: St(emptyList(), d2) }
        val se = forward(SuperConfig(true, true, true, stricts[base])); wfA += sa.exp; wfE += se.exp
        val su = if (wfUse) forward(use.cfg) else null; if (su != null) wfU += su.exp
        out("| ${day(fa)} a ${day(fb - 1)} | ${day(fb)} a ${day(fc - 1)} | ${sa.cnt} | ${f(sa.exp)} | ${f(sa.gross)} | ${se.cnt} | ${f(se.exp)} | ${f(se.gross)} | ${f(se.exp - sa.exp)}" + (if (su != null) " | ${su.cnt} | ${f(su.exp)} | ${f(su.gross)} | ${f(su.exp - sa.exp)}" else "") + " |") }
    val wfWins = wfA.indices.count { wfE[it] > wfA[it] }; val wfUseWins = if (wfUse) wfA.indices.count { wfU[it] > wfA[it] } else if (use === a) 0 else wfWins
    val wfUsePos = if (wfUse) wfU.count { it > 0 } else if (use === a) wfA.count { it > 0 } else wfE.count { it > 0 }
    out(); out("E teve expectativa maior que A em $wfWins de ${wfA.size} trechos; ficou acima de zero depois do custo em ${wfE.count { it > 0 }} de ${wfE.size}." + (if (wfUse) " ${use.name} teve expectativa maior que A em $wfUseWins de ${wfA.size} trechos; ficou acima de zero em $wfUsePos de ${wfU.size}." else ""))

    // ---- audit on the test period ----
    out(); out("## 8. Auditoria de inteligência no período de teste"); out()
    val audit = SuperAudit(n - split); val li = stricts.indexOfFirst { it == use.cfg.strict }.let { if (it < 0) base else it }
    run { val vd = ByteArray(nt); for (i in split until n) { for (k in 0 until nt) vd[k] = Assistant.verdict(votes[i * nt + k].toInt(), (evid[i * nt + k].toInt() shr (2 * li)) and 3, bad[k * nc + main.ctx[i]]).toByte(); audit.observe(votes, i * nt, vd) } }
    val red = audit.redundant(); val rub = audit.rubberStamps()
    out("Contas feitas sobre ${audit.readings} leituras, com o rigor da variante ${use.name} (${f(stricts[li])}). São as mesmas contas que o aplicativo faz sobre as últimas ${SuperAudit.WINDOW} leituras."); out()
    out("- Famílias redundantes (mesmo voto em mais de ${f(SuperAudit.SAME_SHARE * 100, 0)}% das leituras em que pelo menos uma tinha lado): **${red.size}** de ${nf * (nf - 1) / 2} pares." + (if (red.isEmpty()) "" else " " + red.joinToString("; ") { "${Rooms.traders[it[0].toInt() * nv].style} e ${Rooms.traders[it[1].toInt() * nv].style}: ${f(it[2] * 100, 1)}% de ${it[3].toInt()}" } + "."))
    out("- Assistentes-carimbo (concordaram em mais de ${f(SuperAudit.SAME_SHARE * 100, 0)}% dos votos revisados): **${rub.size}** de $nt." + (if (rub.isEmpty()) "" else " " + rub.joinToString(", ") { "${Rooms.traders[it].code} ${f(audit.agreeShare(it) * 100, 1)}%" } + "."))
    val shares = (0 until nt).filter { audit.reviewedVotes(it) > 0 }.map { audit.agreeShare(it) }.sorted()
    if (shares.isNotEmpty()) out("- Concordância por assistente: mínima ${f(shares.first() * 100, 1)}%, mediana ${f(shares[shares.size / 2] * 100, 1)}%, máxima ${f(shares.last() * 100, 1)}%.")
    out("- Traders abaixo do histórico no aparelho e dados atrasados: só existem em uso real; não há o que medir aqui.")

    // ---- benchmark ----
    out(); out("## 9. Tempo de avaliação"); out()
    val um = SuperModel(main.model.volCuts, main.model.trendEr, main.model.prior, main.model.weights, main.model.corr, use.plans, cost)
    fun bench(texts: Boolean): Pair<Double, Double> { val runs = 20_000; val ns = LongArray(runs); var sink = 0
        for (pass in 0..1) for (j in 0 until (if (pass == 0) 3000 else runs)) { val i = split + ((n - split - 1).toLong() * j / runs).toInt(); val cs = candles.subList(i - SuperRooms.CANDLES + 1, i + 1)
            val t = System.nanoTime(); val v = SuperRooms.evaluate(cs, times[i], use.cfg, um)
            if (v != null) { sink += v.dir; if (texts) for (r in v.rooms) { sink += r.evidenceBuy.size + r.evidenceSell.size + r.objections.size; for (p in r.pairs) sink += p.review.points.size } }
            if (pass == 1) ns[j] = System.nanoTime() - t }
        if (sink == Int.MIN_VALUE) println(sink); ns.sort(); return ns.average() / 1000 to ns[(runs * 0.99).toInt()] / 1000.0 }
    val b1 = bench(false); val b2 = bench(true)
    out("20.000 avaliações completas (`SuperRooms.evaluate`: 150 votos, idade dos votos, 150 revisões, contagem das três salas), uma por vez, em leituras espalhadas pelo período de teste, depois de 3.000 de aquecimento. Medido nesta máquina de laboratório (JVM, ${Runtime.getRuntime().availableProcessors()} núcleos), não no celular: no aparelho o tempo não está medido."); out()
    out("| O que | Média (µs) | p99 (µs) |"); out("|---|---|---|")
    out("| Avaliação (lado, relatórios, vereditos) | ${f(b1.first, 0)} | ${f(b1.second, 0)} |"); out("| Avaliação + todos os textos (150 revisões, evidências, objeções) | ${f(b2.first, 0)} | ${f(b2.second, 0)} |")

    // ---- conclusion ----
    out(); out("## 10. Conclusão"); out()
    val diff = use.tst.exp - a.tst.exp
    out("- Versão atual (A) no teste: ${f(a.tst.exp)} por operação depois do custo (${f(a.tst.gross)} antes), ${f(a.tst.perDay, 1)} operações por dia.")
    if (use === a) out("- Na escolha nenhuma variante teve expectativa maior que a versão atual. **Nenhuma variante foi escolhida no lugar de A.** As Super Salas ficam como informação.")
    else {
        out("- Variante escolhida na escolha: ${use.name}. Na escolha: ${f(use.sel.exp)} contra ${f(a.sel.exp)} de A.")
        out("- No teste, ${use.name}: ${f(use.tst.exp)} por operação depois do custo (${f(use.tst.gross)} antes), ${f(use.tst.perDay, 1)} operações por dia. Diferença para A: ${if (diff >= 0) "+" else ""}${f(diff)} por operação (erro-padrão de cada uma: A ±${f(a.tst.se)}, ${use.name} ±${f(use.tst.se)}). " + (if (beats) "**${use.name} ficou acima de A fora da amostra por ${f(diff)} por operação.**" else "**${use.name} NÃO superou A fora da amostra.**"))
        if (beats) out("- Tamanho dessa diferença: ${f(diff / seDiff, 1)} vez(es) o erro-padrão combinado (${f(seDiff)}; aproximação, as duas séries operam os mesmos candles). " + (if (clear) "Passa de 2 erros-padrão." else "**Não passa de 2 erros-padrão: não dá para separar do acaso.** A vantagem existe no número, não está demonstrada."))
        out("- Resultado por dia no teste (expectativa × operações por dia): A ${f(a.tst.perDayNet, 0)}, ${use.name} ${f(use.tst.perDayNet, 0)}. " + (if (use.tst.perDay < a.tst.perDay) "${use.name} opera menos; perder menos por dia por operar menos não é ser mais preciso — a medida de precisão é a expectativa por operação." else "${use.name} opera mais; mais sinais não é mais precisão — a medida é a expectativa por operação."))
    }
    val better = variants.filter { it !== a && it.tst.exp > a.tst.exp }
    out("- Variantes com expectativa maior que A no teste: " + (if (better.isEmpty()) "nenhuma." else better.joinToString(", ") { "${it.name} (${f(it.tst.exp)})" } + "."))
    out("- Variantes que pagam o custo no teste (expectativa acima de zero): " + (if (paying.isEmpty()) "**nenhuma**. Todas perdem depois do custo de US$ ${f(cost)}." else paying.joinToString(", ") { "${it.name} (${f(it.tst.exp)})" } + "."))
    out("- Walk-forward: E acima de A em $wfWins de ${wfA.size} trechos; E acima de zero em ${wfE.count { it > 0 }} de ${wfE.size}." + (if (wfUse) " ${use.name} acima de A em $wfUseWins de ${wfA.size}; acima de zero em $wfUsePos de ${wfU.size}." else ""))
    val reasons = listOfNotNull(if (paying.isEmpty()) "nenhuma variante paga o custo" else null, if (use === a) "nenhuma variante foi escolhida no lugar da versão atual" else if (!beats) "a variante escolhida não superou a versão atual fora da amostra" else if (!clear) "a diferença para a versão atual não se separa do acaso" else null)
    if (reasons.isNotEmpty()) out("- O que o aplicativo deve fazer com isto: " + reasons.joinToString(" e ") + ". As Super Salas entram como informação e revisão, não como sinal melhor que o anterior.")
    out(); out("### O que não está medido"); out()
    out("- O candle em formação: o aplicativo lê as Super Salas também nele (marcado como leitura inicial); aqui só há candles fechados.")
    out("- XAUUSD e qualquer outro ativo: não há histórico deles neste laboratório. Cortes, pesos, memória e custo são do BTCUSDT.")
    out("- O tempo de avaliação no celular.")
    out("- Derrapagem no stop e no alvo (ver `rooms-lab.md`, seção 6: o resultado antes do custo depende de sair exatamente no stop).")
    out("- A camada de memória do aparelho: ela é só exibida e auditada; não altera votos nem pesos, então não há efeito dela a medir.")
    File(args[2]).writeText(sb.toString())

    // ================= generated calibration =================
    val tt = table(use.run, split, n); val plans = java.util.TreeMap<Int, RoomPlan>()
    for ((k, p) in use.plans) { val t = tt[k][hs.indexOf(p.minutes)]; if (t.cnt > 0) plans[k] = RoomPlan(p.minutes, t.cnt, t.wr, t.exp) }
    val g = StringBuilder("package btc.engine\n\n/** Calibration of the Super Salas. GENERATED by `Backtest superrooms` from real data (${day(w)} to ${day(n - 1)}); do not edit by hand. Everything fitted comes from the selection period (${day(w)} to ${day(split - 1)}). */\nobject SuperRoomStats {\n")
    g.append("    const val cost = ${f(cost)}\n")
    g.append("    /** The periods, and the assistants' filter alone (variant B) after cost on the test period: quoted by the screens, so nothing there is typed by hand. */\n    const val selFrom = \"${day(w)}\"; const val selTo = \"${day(split - 1)}\"; const val testFrom = \"${day(split)}\"; const val testTo = \"${day(n - 1)}\"; const val filterTestNet = ${f(variants.first { it.name == "B" }.tst.exp)}\n")
    g.append("    /** Context cuts: ATR(14) as % of price (terciles) and the efficiency ratio of ${RoomContext.ER_BARS} candles from which the market counts as directional (median). */\n    val volCuts = doubleArrayOf(${f(main.model.volCuts[0], 5)}, ${f(main.model.volCuts[1], 5)}); const val trendEr = ${f(main.model.trendEr, 4)}\n")
    g.append("    /** The variant with the best expectancy on the selection period. All components off = the previous version of the rooms. */\n    val use = SuperConfig(filter = ${use.cfg.filter}, decor = ${use.cfg.decor}, weights = ${use.cfg.weights}, strict = ${use.cfg.strict}, familyLead = ${use.cfg.familyLead}); const val useName = \"${use.name}\"\n")
    g.append("    /** Out of sample (${day(split)} to ${day(n - 1)}): did [use] have a higher expectancy per trade than the plain rooms, and does any variant end above zero after cost. When [beatsBaselineOnTest] is false the Super Salas are information only. */\n    const val beatsBaselineOnTest = $beats; const val paysCost = ${paying.isNotEmpty()}\n")
    g.append("    /** True only when the difference to the plain rooms on the test period is larger than twice the combined standard error of the two expectancies. */\n    const val beatsBaselineClearly = $clear\n")
    g.append("    /** Test period, USD per trade at 1 BTC: plain rooms after cost, [use] after cost and before cost, their trades per day, share of [use] trades in profit after cost; and both on the selection period. */\n    const val baseTestNet = ${f(a.tst.exp)}; const val useTestNet = ${f(use.tst.exp)}; const val useTestGross = ${f(use.tst.gross)}; const val baseTestPerDay = ${f(a.tst.perDay, 1)}; const val useTestPerDay = ${f(use.tst.perDay, 1)}; const val useTestWin = ${f(use.tst.win / 100, 4)}; const val baseSelNet = ${f(a.sel.exp)}; const val useSelNet = ${f(use.sel.exp)}\n")
    g.append("    /** Walk-forward folds (of ${wfA.size}) where [use] had a higher expectancy than the plain rooms, and where it ended above zero after cost. */\n    const val walkForwardFolds = ${wfA.size}; const val walkForwardBetter = $wfUseWins; const val walkForwardPositive = $wfUsePos\n")
    g.append("    /** Evaluation time on the lab machine, microseconds: mean and p99 without texts. Not measured on a phone. */\n    const val benchMeanMicros = ${f(b1.first, 0)}; const val benchP99Micros = ${f(b1.second, 0)}\n")
    g.append("    /** Family × context weights (30 × 6, family-major), ${SuperRooms.W_MIN}..${SuperRooms.W_MAX}; 1.0 where the selection period had under ${TraderMemory.MIN_CELL} calls. */\n    val weights = doubleArrayOf(" + main.model.weights.joinToString(", ") { f(it, 3) } + ")\n")
    g.append("    /** Per family: 1 / (1 + families of the same room whose votes correlated above ${SuperRooms.CORR_MAX} on the selection period). */\n    val corr = doubleArrayOf(" + main.model.corr.joinToString(", ") { f(it, 4) } + ")\n")
    g.append("    /** [Rooms.key] -> holding time chosen on the selection period for [use], with its out-of-sample cases, net hit rate and expectancy (USD per 1 BTC after cost). */\n")
    g.append("    val plans: Map<Int, RoomPlan> = mapOf(" + plans.entries.joinToString(", ") { e -> e.key.toString() + " to RoomPlan(" + e.value.minutes + ", " + e.value.n + ", " + f(e.value.win, 4) + ", " + f(e.value.exp) + ")" } + ")\n")
    g.append("    /** Memory prior, selection period only: `cell,calls,wins,gross` per trader × context cell (cell = (trader id − 1) × 6 + context). Read with [MemoryTable.restore]. */\n    const val prior = \"" + main.model.prior.save() + "\"\n}\n")
    File(args[3]).writeText(g.toString())
    println(sb.substring(sb.indexOf("## 6.")))
}
