package btc.engine

import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * PERFORMANCE LAB of SUPREME 3.0 — `SupremeLabKt csv [days] [cost] [statsOut] [reportOut]`.
 *
 * Replays the REAL pipeline ([TonyCore.onCandles], closed M1 candles only, one after the other, a simulated clock) over the
 * last [days] days of the file. Nothing is read ahead: at candle i the core has seen candles up to i and nothing else; an
 * outcome is only computed afterwards from the candles that followed. The first half of the period is the SELECTION period
 * (the only place a choice is made), the second half is the TEST period, read once.
 *
 * What it answers:
 *  1. Tony before and after: the same profile with Exit Master off (the decisions of version 2) and on.
 *  2. Each of the eleven detectors and each class as a standalone entry, with cost and next-open slippage, plus a walk-forward.
 *  3. Whether the debate's conclusion had any directional value, against a plain head count.
 *  4. Latency of the whole decision on the lab JVM (not a phone).
 */

private class LabTrade(val t: TonyTrade, val i: Int, val slip: Double)
private class LabSetup(val kind: SetupKind, val cls: SetupClass, val dir: Int, val i: Int, val level: Double, val atr: Double, val regime: TonyRegime)
private class LabRun(val profile: TonyProfile, val master: Boolean) { val trades = ArrayList<LabTrade>(); val setups = ArrayList<LabSetup>(); val debate = ArrayList<IntArray>(); val micros = ArrayList<Long>(); var formation = 0; var cacheLate = 0L; var down = HashSet<String>() }

private class Agg(val nets: List<Double>, val gross: List<Double>, val days: Double) {
    val n get() = nets.size; val mean get() = if (n == 0) Double.NaN else nets.average()
    val se get() = if (n < 2) Double.NaN else { val m = mean; sqrt(nets.sumOf { (it - m) * (it - m) } / (n - 1) / n) }
    val hit get() = if (n == 0) Double.NaN else nets.count { it > 0 }.toDouble() / n
    val pf get() = nets.filter { it < 0 }.sumOf { -it }.let { l -> if (l == 0.0) Double.NaN else nets.filter { it > 0 }.sum() / l }
    val dd get() = run { var eq = 0.0; var pk = 0.0; var d = 0.0; for (x in nets) { eq += x; pk = max(pk, eq); d = max(d, pk - eq) }; d }
    val rr get() = run { val w = nets.filter { it > 0 }; val l = nets.filter { it <= 0 }; if (w.isEmpty() || l.isEmpty()) Double.NaN else w.average() / -l.average() }
    val perDay get() = n / days
    fun arr() = doubleArrayOf(n.toDouble(), perDay, mean, se, hit, pf, dd)
}

fun main(args: Array<String>) {
    val all = loadCsv(args[0]); val days = args.getOrNull(1)?.toInt() ?: 90; val cost = args.getOrNull(2)?.toDouble() ?: 6.4
    val w = 400; val n0 = max(w, all.size - days * 1440); val n = all.size; val mid = n0 + (n - n0) / 2
    fun day(i: Int) = java.time.Instant.ofEpochMilli(all[min(i, n - 1)].openTime).toString().take(10)
    fun f2(x: Double) = if (x.isNaN()) "–" else String.format(Locale.US, "%.2f", x)
    fun sg(x: Double) = if (x.isNaN()) "–" else String.format(Locale.US, "%+.2f", x)
    fun pc(x: Double) = if (x.isNaN()) "–" else String.format(Locale.US, "%.1f%%", 100 * x)
    val runs = listOf(LabRun(TonyProfile.MODERADO, false), LabRun(TonyProfile.MODERADO, true), LabRun(TonyProfile.AGRESSIVO, false), LabRun(TonyProfile.AGRESSIVO, true))
    val t0 = System.currentTimeMillis()
    runs.parallelStream().forEach { r ->
        val clock = longArrayOf(0); val core = TonyCore(Instrument.BTCUSDT, r.profile, clock = { clock[0] }); core.supreme.exitMaster = r.master; core.cost = cost
        val collect = !r.master
        for (i in n0 until n) { clock[0] = all[i].openTime + 60_000; val t = System.nanoTime()
            val v = core.onCandles(all.subList(i - w + 1, i + 1), true, TonyHealth(), 0L); r.micros += (System.nanoTime() - t) / 1000
            r.down.addAll(core.down)
            v.closedTrade?.let { tr -> val ei = ((tr.entryTime - 60_000 - all[0].openTime) / 60_000).toInt(); val slip = if (ei + 1 < n && ei >= 0) (all[ei + 1].open - tr.entry) * tr.dir else 0.0; r.trades += LabTrade(tr, ei, slip) }
            val s = v.supreme ?: continue
            if (v.said.any { it.comm == TonyComm.FORMACAO }) r.formation++
            if (collect && r.profile == TonyProfile.AGRESSIVO) { val f = v.tony?.frame
                if (f != null) for (x in s.setups) r.setups += LabSetup(x.kind, x.cls, x.dir, i, x.level, f.atr, f.regime)
                s.debate?.takeIf { it.time == all[i].openTime }?.let { d -> r.debate += intArrayOf(i, d.conclusion, if (d.buy.members > d.sell.members) 1 else if (d.sell.members > d.buy.members) -1 else 0, if (d.divergent) 1 else 0) } } }
        System.err.println("${r.profile} master=${r.master}: ${r.trades.size} ops em ${(System.currentTimeMillis() - t0) / 1000} s") }

    val sb = StringBuilder(); fun out(s: String = "") { sb.append(s).append('\n') }
    val selDays = (mid - n0) / 1440.0; val tstDays = (n - mid) / 1440.0
    out("# Trader Tony SUPREME 3.0 — Performance Lab"); out()
    out("Gerado por `SupremeLabKt` em dados reais de BTCUSDT M1 (Binance, com volume, agressão e perpétuo). Período: ${day(n0)} a ${day(n - 1)} ($days dias). **Escolha:** ${day(n0)} a ${day(mid)}. **Teste (fora da amostra):** ${day(mid)} a ${day(n - 1)}, lido uma única vez.")
    out("Custo de ida e volta: US\$ ${f2(cost)} por 1 BTC (spread e comissão). A coluna \"com slippage\" troca o preço de referência da entrada pela abertura do candle seguinte.")
    out("O replay usa o pipeline real do aplicativo (`TonyCore.onCandles`) candle fechado por candle fechado; nada lê o futuro e nada é redesenhado depois (sem repainting): cada resultado é calculado dos candles que vieram depois da decisão.")
    out("XAUUSD não foi medido: não há histórico M1 do ouro neste ambiente."); out()

    // ---- 1. Tony before and after ----
    fun agg(r: LabRun, a: Int, b: Int, slip: Boolean, pred: (LabTrade) -> Boolean = { true }): Agg { val ts = r.trades.filter { it.t.known && it.i >= a && it.i < b && pred(it) }
        return Agg(ts.map { it.t.gross - cost - (if (slip) -it.slip else 0.0) }, ts.map { it.t.gross }, (b - a) / 1440.0) }
    out("## 1. Tony antes × depois"); out()
    out("\"Antes\" = decisões da versão 2 (Exit Master só avisa). \"Depois\" = Exit Master pode encerrar a operação para proteger lucro aberto. As demais novidades da 3.0 (núcleos, detectores, debate, Target Master) informam e não mudam entradas: o peso do debate no consenso é 0 porque nunca foi medido.")
    out(); out("| Perfil | Versão | Período | Ops | Ops/dia | Líquido/op | ± erro | Com slippage | Acerto | Fator de lucro | Ganho/perda médio | Drawdown máx. |"); out("|---|---|---|---|---|---|---|---|---|---|---|---|")
    val before = HashMap<String, DoubleArray>(); val after = HashMap<String, DoubleArray>(); val selDiff = HashMap<TonyProfile, Double>()
    for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) { val off = runs.first { it.profile == p && !it.master }; val on = runs.first { it.profile == p && it.master }
        for ((nm, r) in listOf("antes (2.x)" to off, "depois (3.0)" to on)) for ((pn, a, b) in listOf(Triple("escolha", n0, mid), Triple("teste", mid, n))) { val g = agg(r, a, b, false); val gs = agg(r, a, b, true)
            out("| ${p.label} | $nm | $pn | ${g.n} | ${f2(g.perDay)} | ${sg(g.mean)} | ${f2(g.se)} | ${sg(gs.mean)} | ${pc(g.hit)} | ${f2(g.pf)} | ${f2(g.rr)} | ${f2(g.dd)} |") }
        selDiff[p] = agg(on, n0, mid, false).nets.sum() - agg(off, n0, mid, false).nets.sum()
        before[p.name] = agg(off, mid, n, false).arr(); after[p.name] = agg(on, mid, n, false).arr() }
    // the only choice of this lab, made on the selection period: Exit Master is switched on only if it did not lower the total of either profile there
    val master = selDiff.values.all { it >= 0 } && selDiff.values.any { it > 0 }
    out(); out("**Decisão do laboratório (só com o período de escolha):** Exit Master " + (if (master) "LIGADO" else "DESLIGADO (só avisa)") + ". No período de escolha a soma do resultado mudou em " + selDiff.entries.joinToString(" e ") { "${sg(it.value)} no ${it.key.label}" } + ".")
    val shipped = HashMap<TonyProfile, Agg>(); for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) shipped[p] = agg(runs.first { it.profile == p && it.master == master }, mid, n, false)
    val pays = shipped.values.any { it.n >= 30 && it.mean > 2 * it.se }
    val improved = master && listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO).all { after[it.name]!![2] * after[it.name]!![0] >= before[it.name]!![2] * before[it.name]!![0] }
    val mcount = runs.filter { it.master }.associate { it.profile to it.trades.count { t -> t.t.kind == TonyExit.MASTER } }
    out("Saídas feitas pelo Exit Master no período todo: " + mcount.entries.joinToString(", ") { "${it.value} no ${it.key.label}" } + "."); out()
    out("### Por regime (versão enviada, período de teste)"); out(); out("| Perfil | Regime | Ops | Líquido/op | Acerto |"); out("|---|---|---|---|---|")
    for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) { val r = runs.first { it.profile == p && it.master == master }
        for (rg in TonyRegime.entries) { val g = agg(r, mid, n, false) { it.t.regime == rg }; if (g.n >= 5) out("| ${p.label} | ${rg.label} | ${g.n} | ${sg(g.mean)} | ${pc(g.hit)} |") } }
    out(); out("### Por tipo de saída (versão enviada, período de teste)"); out(); out("| Perfil | Saída | Ops | Líquido/op |"); out("|---|---|---|---|")
    for (p in listOf(TonyProfile.MODERADO, TonyProfile.AGRESSIVO)) { val r = runs.first { it.profile == p && it.master == master }; for (k in TonyExit.entries) { val g = agg(r, mid, n, false) { it.t.kind == k }; if (g.n > 0) out("| ${p.label} | ${k.label} | ${g.n} | ${sg(g.mean)} |") } }

    // ---- 2. detectors as standalone entries ----
    val src = runs.first { it.profile == TonyProfile.AGRESSIVO && !it.master }
    class Res(val s: LabSetup, val move: Double, val net: Double)
    val res = ArrayList<Res>(src.setups.size)
    for (s in src.setups) { val i = s.i; if (i + 22 >= n) continue; val d = s.dir; val e = all[i + 1].open; val a = s.atr
        val sd = ((all[i].close - s.level) * d + 0.25 * a).coerceIn(0.6 * a, 1.8 * a); val st = e - d * sd; val tg = e + d * 1.5 * sd; var exit = Double.NaN
        for (j in i + 1..i + 20) { if (if (d > 0) all[j].low <= st else all[j].high >= st) { exit = st; break }; if (if (d > 0) all[j].high >= tg else all[j].low <= tg) { exit = tg; break } }
        if (exit.isNaN()) exit = all[i + 20].close
        res += Res(s, (all[i + 5].close - all[i].close) * d / a, (exit - e) * d - cost) }
    out(); out("## 2. Os onze detectores como entrada isolada"); out()
    out("Cada detecção em candle fechado vira uma entrada de teste: abertura do candle seguinte, stop além do nível de invalidação (0,25 ATR de folga, entre 0,6 e 1,8 ATR), alvo de 1,5 × o risco, 20 candles de tempo, stop conferido antes do alvo, custo de US\$ ${f2(cost)}. Detecções sobrepostas não são filtradas: isto mede o detector, não uma carteira.")
    out(); out("| Detector | Classe | Casos (teste) | Direção em 5 candles (ATR) | A favor | Líquido/op (escolha) | Líquido/op (teste) | ± erro |"); out("|---|---|---|---|---|---|---|---|")
    val stats = HashMap<String, DoubleArray>(); var anyPays = false
    for (k in SetupKind.entries) for (c in SetupClass.entries) { val sel = res.filter { it.s.kind == k && it.s.cls == c && it.s.i < mid }; val tst = res.filter { it.s.kind == k && it.s.cls == c && it.s.i >= mid }; if (tst.size < 30) continue
        val g = Agg(tst.map { it.net }, emptyList(), tstDays); val gsel = Agg(sel.map { it.net }, emptyList(), selDays); val mv = tst.map { it.move }.average(); val fav = tst.count { it.move > 0 }.toDouble() / tst.size
        if (gsel.n >= 30 && gsel.mean > 2 * gsel.se && g.mean > 2 * g.se) anyPays = true
        stats["${k.name}/${c.name}"] = doubleArrayOf(tst.size.toDouble(), mv, fav, g.mean)
        out("| ${k.label} | ${c.label} | ${tst.size} | ${sg(mv)} | ${pc(fav)} | ${sg(gsel.mean)} | ${sg(g.mean)} | ${f2(g.se)} |") }
    out(); out("Classes juntas (teste): " + SetupClass.entries.joinToString("; ") { c -> val x = res.filter { it.s.cls == c && it.s.i >= mid }; if (x.isEmpty()) "${c.label}: sem casos" else "${c.label}: ${x.size} casos, direção ${sg(x.map { it.move }.average())} ATR, líquido ${sg(x.map { it.net }.average())}" } + ".")
    // walk-forward: 6 folds; on each fold trade only the kind/class pairs that were positive after cost on ALL the data before it
    out(); out("### Walk-forward dos detectores"); out()
    val folds = 6; val fl = (n - n0) / folds; val wf = ArrayList<Double>(); val picked = ArrayList<String>()
    for (k in 1 until folds) { val a = n0 + k * fl; val b = if (k == folds - 1) n else a + fl; val past = res.filter { it.s.i < a }.groupBy { it.s.kind to it.s.cls }
        val good = past.filter { it.value.size >= 50 && it.value.map { x -> x.net }.average() > 0 }.keys; picked += "dobra ${k + 1}: " + (if (good.isEmpty()) "nenhum" else good.joinToString(", ") { "${it.first.label}/${it.second.name}" })
        wf += res.filter { it.s.i >= a && it.s.i < b && (it.s.kind to it.s.cls) in good }.map { it.net } }
    val wa = Agg(wf, emptyList(), (n - n0 - fl) / 1440.0)
    out("Seis dobras em sequência; em cada uma só entram os pares detector/classe que estavam positivos depois do custo em TODOS os dados anteriores (mínimo de 50 casos). Escolhidos — ${picked.joinToString("; ")}.")
    out("Resultado fora da amostra das dobras 2 a 6: " + (if (wa.n == 0) "nenhuma entrada (nenhum par ficou positivo depois do custo nos dados anteriores)." else "${wa.n} entradas, líquido ${sg(wa.mean)} ± ${f2(wa.se)} por operação, acerto ${pc(wa.hit)}."))

    // ---- 3. debate ----
    out(); out("## 3. O debate dos 50 especialistas tem valor direcional?"); out()
    fun dstat(rows: List<IntArray>, col: Int): String { val x = rows.filter { it[col] != 0 && it[0] + 3 < n && it[0] >= mid }.map { r -> (all[r[0] + 3].close - all[r[0]].close) * r[col] }; if (x.isEmpty()) return "sem casos"
        val g = Agg(x, emptyList(), tstDays); return "${x.size} candles, ${pc(g.hit)} a favor em 3 candles, média de ${sg(g.mean)} ± ${f2(g.se)} em preço (antes de custo)" }
    out("Período de teste. Conclusão do debate (por histórico no regime): ${dstat(src.debate, 1)}. Contagem de cabeças (maioria simples dos mesmos especialistas): ${dstat(src.debate, 2)}.")
    val dv = src.debate.filter { it[0] >= mid }; out("Candles com divergência relevante (3 ou mais de cada lado): ${dv.count { it[3] == 1 }} de ${dv.size}; debate conclusivo em ${dv.count { it[1] != 0 }}.")
    out("O peso do debate no consenso do Tony continua 0: ele é listado no rastro de cada decisão, e só passa a pesar se um laboratório futuro mostrar valor depois do custo.")

    // ---- 4. latency and alerts ----
    out(); out("## 4. Latência da decisão completa"); out()
    val ms = runs.flatMap { it.micros }.sorted(); fun q(p: Double) = ms[min(ms.size - 1, (ms.size * p).toInt())] / 1000.0
    out("JVM do laboratório, candle fechado, pipeline inteiro (salas, revisores, mentes, Oráculo, 50 especialistas, debate, Tony, 12 núcleos): média ${f2(ms.average() / 1000)} ms, p50 ${f2(q(0.5))} ms, p95 ${f2(q(0.95))} ms, p99 ${f2(q(0.99))} ms, máximo ${f2(ms.last() / 1000.0)} ms em ${ms.size} decisões. **Não medido em celular.**")
    out("Alertas \"oportunidade em formação\" por dia: " + runs.filter { !it.master }.joinToString(", ") { "${f2(it.formation / days.toDouble())} no ${it.profile.label}" } + ".")
    val dn = runs.flatMap { it.down }.toSet(); out("Módulos que falharam em algum candle do replay: " + (if (dn.isEmpty()) "nenhum." else dn.joinToString(", ") + "."))

    // ---- verdict ----
    val verdict = (if (pays) "Pelo menos um perfil ficou acima de zero depois do custo no teste por mais de 2 erros-padrão." else "Nenhum perfil pagou o custo no período de teste.") + " " +
        (if (!master) "O Exit Master não melhorou o período de escolha e ficou desligado: a 3.0 muda o que o Tony mostra e explica, não o resultado das operações."
         else if (improved) "O Exit Master foi ligado pelo período de escolha e, no teste, a soma do resultado ficou igual ou melhor nos dois perfis." else "O Exit Master foi ligado pelo período de escolha, mas no teste a melhora não se repetiu nos dois perfis.") + " " +
        (if (anyPays) "Há detector/classe positivo depois do custo na escolha e no teste (ver tabela)." else "Nenhum dos onze detectores pagou o custo como entrada isolada na escolha e no teste ao mesmo tempo.")
    out(); out("## Veredito"); out(); out(verdict); out()
    out("Limites: um único período de $days dias; resultado simulado por preço de referência, não execução; o custo do seu broker pode ser outro; overfitting foi evitado fazendo UMA escolha (ligar ou não o Exit Master) só com a primeira metade, e nenhum limiar dos detectores foi ajustado aos dados.")
    print(sb)
    args.getOrNull(4)?.let { File(it).writeText(sb.toString()) }
    args.getOrNull(3)?.let { path ->
        fun arr(x: DoubleArray) = "doubleArrayOf(" + x.joinToString(", ") { if (it.isNaN()) "Double.NaN" else String.format(Locale.US, "%.4f", it) } + ")"
        fun map(m: Map<String, DoubleArray>) = if (m.isEmpty()) "emptyMap()" else "mapOf(" + m.entries.sortedBy { it.key }.joinToString(", ") { "\"${it.key}\" to ${arr(it.value)}" } + ")"
        val lines = listOf("Latência da decisão completa na JVM do laboratório: média ${f2(ms.average() / 1000)} ms, p95 ${f2(q(0.95))} ms, p99 ${f2(q(0.99))} ms (não medido em celular).",
            "Debate (teste): " + dstat(src.debate, 1) + ".", "Contagem de cabeças (teste): " + dstat(src.debate, 2) + ".",
            "Walk-forward dos detectores: " + (if (wa.n == 0) "nenhum par detector/classe ficou positivo depois do custo nos dados anteriores." else "${wa.n} entradas fora da amostra, ${sg(wa.mean)} ± ${f2(wa.se)} por operação."))
        File(path).writeText("""package btc.engine

/**
 * What `SupremeLabKt` decided and measured for the SUPREME 3.0 layer. GENERATED from real BTCUSDT M1 data (${day(n0)} to ${day(n - 1)}); do not edit by hand.
 * The only choice (Exit Master on or off) was made on the selection period (${day(n0)} to ${day(mid)}); the numbers are the test period. Report: docs/supreme-lab.md.
 */
object SupremeStats {
    const val generated = true
    /** Exit Master may close the followed operation (profit protection). True only if the selection period showed it does not worsen the result. */
    const val exitMaster = $master
    const val period = "${day(mid)} a ${day(n - 1)}"
    /** One line per finding of the lab, for the Performance Lab panel. */
    val summary: List<String> = listOf(${lines.joinToString(", ") { "\"" + it.replace("\"", "'").replace("$", "") + "\"" }})
    /** "PROFILE" -> [ops, per day, net per op, standard error, hit, profit factor, max drawdown] on the test period, version 2 (before) and 3 (SUPREME). */
    val before: Map<String, DoubleArray> = ${map(before)}
    val after: Map<String, DoubleArray> = ${map(after)}
    /** "KIND/CLASS" -> [cases, mean move in ATR after 5 candles, share in favour, net per unit after cost as a standalone entry] on the test period. */
    val setups: Map<String, DoubleArray> = ${map(stats)}
    /** Verdict in words: did the update improve the measured result or only change what is shown. */
    const val verdict = "${verdict.replace("\"", "'")}"
}
""") }
}
