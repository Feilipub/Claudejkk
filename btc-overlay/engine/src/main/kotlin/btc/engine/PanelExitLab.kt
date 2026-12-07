package btc.engine

import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One operation of the panel as it runs today: entry at the close of candle [i], today's exit at the close of candle [j]. */
private class PxOp(val i: Int, val j: Int, val dir: Int, val entry: Double, val atr: Double, val exit: Double)

/** The same operation replayed under one fast-exit configuration. [peak] is the best point seen up to the exit signal. */
private class PxRes(val exit: Double, val peak: Double, val cut: Boolean, val early: Boolean, val warnPx: Double, val warnAt: Long, val hardAt: Long)

/** Sums over a set of operations, with the paired difference to today's exit kept by UTC day for the block standard error. */
private class PxAgg(val cost: Double) {
    var n = 0; var gross = 0.0; var wins = 0; var back = 0.0; var backAtr = 0.0; var mfe = 0.0; var cuts = 0; var early = 0
    private val dayS = HashMap<Long, Double>(); private val dayN = HashMap<Long, Int>()
    fun add(o: PxOp, r: PxRes, base: PxRes, day: Long) {
        val g = (r.exit - o.entry) * o.dir; n++; gross += g; if (g - cost > 0) wins++
        val b = (r.peak - r.exit) * o.dir; back += b; backAtr += b / o.atr; mfe += (base.peak - o.entry) * o.dir
        if (r.cut) { cuts++; if (r.early) early++ }
        dayS[day] = (dayS[day] ?: 0.0) + (r.exit - o.exit) * o.dir; dayN[day] = (dayN[day] ?: 0) + 1
    }
    val net get() = if (n == 0) 0.0 else gross / n - cost
    val diff get() = if (n == 0) 0.0 else dayS.values.sum() / n
    /** Standard error of [diff] with whole days as blocks (operations of the same day are not independent). */
    val se: Double get() { val d = dayN.size; if (d < 2 || n == 0) return Double.NaN; val m = diff
        return sqrt(d / (d - 1.0) * dayN.keys.sumOf { k -> (dayS.getValue(k) - m * dayN.getValue(k)).let { it * it } }) / n }
    fun row(name: String) = String.format(Locale.US, "| %s | %d | %.2f | %.2f | %.1f%% | %.1f | %.2f | %.0f%% | %.1f%% | %.1f%% | %+.2f ± %.2f |", name, n, net, if (n == 0) 0.0 else gross / n, 100.0 * wins / max(1, n),
        back / max(1, n), backAtr / max(1, n), if (mfe <= 0) 0.0 else 100 * gross / mfe, 100.0 * cuts / max(1, n), if (cuts == 0) 0.0 else 100.0 * early / cuts, diff, se)
    companion object { const val HEAD = "| Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US\$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |\n|---|---|---|---|---|---|---|---|---|---|---|" }
}

/**
 * PANEL EXIT LAB: `panelexit <m1.csv> <seconds.csv> <report.md> <PanelExitStats.kt> [cost]`. The panel's own entries
 * (the three profiles, closed candles), with the exit of today against the fast exit: giveback, adverse speed, rejection
 * wick and the three together. Thresholds are chosen on 2025-01-01..2026-06-30 only; 2026-07-01 onwards is the test.
 * M1 history runs the rules at the candle close (the order of high and low inside an M1 candle is unknown, so nothing
 * intrabar is inferred from it); the 1-second file runs them second by second for the days it covers.
 */
fun panelExitLab(args: Array<String>) {
    val candles = loadCsv(args[1]); val cost = args.getOrNull(5)?.toDouble() ?: 6.4
    val n = candles.size; val times = LongArray(n) { candles[it].openTime }
    val inst = Instrument.BTCUSDT.copy(defaultCost = cost); val cfg = EngineConfig(costUsd = cost)
    val f = Features(Series(candles), Indicators.all())
    fun idx(date: String) = times.indexOfFirst { it >= Instant.parse("${date}T00:00:00Z").toEpochMilli() }.let { if (it < 0) n else it }
    val selA = max(400, idx("2025-01-01")); val testA = idx("2026-07-01")
    fun d(i: Int) = Instant.ofEpochMilli(times[min(i, n - 1)]).toString().take(10)
    // ---- 1-second prices: one contiguous run, indexed by second ----
    val rows = File(args[2]).bufferedReader().lineSequence().drop(1).map { it.split(',') }.toList()
    val secT0 = rows.first()[0].toLong(); val nS = ((rows.last()[0].toLong() - secT0) / 1000).toInt() + 1
    val sH = DoubleArray(nS) { Double.NaN }; val sL = DoubleArray(nS) { Double.NaN }; val sC = DoubleArray(nS) { Double.NaN }
    for (p in rows) { val k = ((p[0].toLong() - secT0) / 1000).toInt(); sH[k] = p[2].toDouble(); sL[k] = p[3].toDouble(); sC[k] = p[4].toDouble() }
    // a second with no row keeps the previous price (no trade happened in it)
    for (k in 1 until nS) if (sC[k].isNaN()) { sC[k] = sC[k - 1]; sH[k] = sC[k]; sL[k] = sC[k] }
    fun whole(i: Int): Boolean { val b = (times[i] - secT0) / 1000; return times[i] >= secT0 && (times[i] - secT0) % 1000 == 0L && b + 60 <= nS && !sC[b.toInt()].isNaN() }
    val secA = (0 until n).first { whole(it) }; var secB = secA; while (secB < n && whole(secB)) secB++
    val sb = StringBuilder(); fun out(s: String = "") { sb.appendLine(s); println(s) }
    fun n2(x: Double) = String.format(Locale.US, "%.2f", x)

    val off = FastExitConfig(exit = false, warn = false)
    fun fx(m: Double = 0.0, g: Double = 0.0, k: Double = 0.0, s: Double = 0.0, w: Double = 0.0) = FastExitConfig(true, true, m, g, k, s, PanelExitStats.SPEED_SECONDS, w, PanelExitStats.WARN_SHARE, PanelExitStats.BLOCK_BARS)
    fun name(c: FastExitConfig) = listOfNotNull(
        if (c.mfeAtr > 0 && c.backShare > 0) "devolução de ${(c.backShare * 100).toInt()}% depois de ${c.mfeAtr} ATR a favor" else null,
        if (c.mfeAtr > 0 && c.backAtr > 0) "devolução de ${c.backAtr} ATR depois de ${c.mfeAtr} ATR a favor" else null,
        if (c.speedAtr > 0) "velocidade contrária de ${c.speedAtr} ATR em ${c.speedSeconds} s" else null,
        if (c.wickAtr > 0) "pavio de ${c.wickAtr} ATR após novo extremo" else null).joinToString(" + ")

    /** [o] followed with [c] on top of today's exit: candle closes of the M1 history, or every second when [sec]. */
    fun replay(o: PxOp, c: FastExitConfig, sec: Boolean): PxRes {
        val t = FastExit(c, o.dir, o.entry, o.atr, times[o.i] / 60_000)
        var peak = o.entry; var warnPx = Double.NaN; var warnAt = 0L; var hardAt = 0L; var cutPx = Double.NaN; var cutPeak = Double.NaN; var early = false
        fun see(h: Double, l: Double) { val fv = if (o.dir > 0) h else l; if ((fv - peak) * o.dir > 0) { peak = fv; if (!cutPx.isNaN()) early = true } }
        fun on(ev: FastExitEvent?, px: Double, last: Boolean) {
            if (ev == null || last) return          // on today's own exit tick nothing is gained or warned
            if (ev.hard) { cutPx = px; cutPeak = peak; hardAt = ev.time } else if (warnPx.isNaN()) { warnPx = px; warnAt = ev.time }
        }
        for (k in o.i + 1..o.j) { val bar = times[k] / 60_000
            if (!sec) { see(f.s.h[k], f.s.l[k]); if (cutPx.isNaN()) on(t.tick(times[k] + 60_000, bar, f.close[k], f.s.h[k], f.s.l[k]), f.close[k], k == o.j) }
            else { val b0 = ((times[k] - secT0) / 1000).toInt(); var hi = -Double.MAX_VALUE; var lo = Double.MAX_VALUE
                for (s in 0 until 60) { val x = b0 + s; hi = max(hi, sH[x]); lo = min(lo, sL[x]); see(sH[x], sL[x])
                    if (cutPx.isNaN()) on(t.tick(times[k] + (s + 1) * 1000L, bar, sC[x], hi, lo), sC[x], k == o.j && s == 59) } }
        }
        return if (cutPx.isNaN()) PxRes(o.exit, peak, false, false, warnPx, warnAt, 0) else PxRes(cutPx, cutPeak, true, early, warnPx, warnAt, hardAt)
    }
    fun agg(ops: List<PxOp>, c: FastExitConfig, sec: Boolean): PxAgg { val a = PxAgg(cost)
        for (o in ops) a.add(o, replay(o, c, sec), replay(o, off, sec), times[o.i] / 86_400_000); return a }

    out("# BTC Signal — Laboratório da saída do painel principal")
    out(); out("Pergunta: o painel avisa a saída tarde demais. Dá para avisar antes, e avisar antes melhora o resultado? Este relatório mede; não promete nada.")
    out(); out("Dados reais Binance BTCUSDT. M1: ${d(selA)} a ${d(n - 1)} (${n - selA} candles). 1 segundo: ${Instant.ofEpochMilli(times[secA]).toString().take(16).replace('T', ' ')} a ${Instant.ofEpochMilli(times[secB - 1] + 59_000).toString().take(16).replace('T', ' ')} UTC (${n2((secB - secA) / 1440.0)} dias, todos dentro do período de teste). Custo de US\$ $cost por operação a 1 BTC. Tudo é simulação sobre preços históricos; nenhuma ordem foi enviada. XAUUSD não foi medido.")
    out(); out("## Como o painel sai hoje (e por que o aviso chega tarde)")
    out(); out("- A saída do painel é decidida em `ScalpEngine.step` (`Scalp.kt`): sinal contrário confirmado, recuo de N ATR desde o melhor ponto, ou tempo máximo. As três só valem no FECHAMENTO do candle M1 (o candle aberto é só uma prévia; `ScalpDesk.kt`). Exceção: com a \"confirmação intrabar\" ligada (padrão só no perfil Ultra) o recuo também fecha dentro do candle.")
    out("- O \"melhor ponto\" que a regra usa é o melhor FECHAMENTO. A máxima que o preço tocou dentro do candle não entra na conta: um pavio de 70 pontos que volta no mesmo minuto não existe para a regra de hoje.")
    out("- O recuo exigido é grande: 2,5 ATR no Conservador, 1,48 no Agressivo, 0,97 no Ultra, medido entre fechamentos.")
    out("- No candle aberto o painel só mostra \"SAÍDA PROVÁVEL\" (aviso que pode voltar atrás) se o preço ATUAL já estiver N ATR abaixo do melhor fechamento; o alerta sonoro SAIA DA OPERAÇÃO só toca depois do fechamento (`OverlayService.publish`).")
    out("- Resultado: no caso da captura de tela (máxima e devolução no mesmo minuto) o painel não tinha como avisar antes do fechamento, e mesmo no fechamento só avisaria se o recuo passasse do limite inteiro.")
    out(); out("## O preço mostrado no painel atrasa?")
    out(); out("- O painel mostra o preço da Binance (BTCUSDT à vista), não o da corretora. A diferença medida entre as duas (`LiveState.brokerOffset`, só quando a tela do MetaTrader está sendo lida) é usada na etiqueta das salas, não no preço do painel. Na captura, 50.850 no painel contra máxima de 50.844 na corretora é coerente com essa diferença.")
    out("- Os 79 pontos entre 50.850 (painel) e 50.771 (corretora, no mesmo instante) NÃO se explicam por essa diferença, a não ser que o pavio tenha existido só na corretora. Daqui não há como conferir qual dos dois foi.")
    out("- Não há limitador de 1 segundo no preço: cada negócio da Binance entra no candle e é publicado no máximo a cada ${BinanceFeed.TRADE_PUBLISH_MS} ms. Mas o preço e o \"Resultado bruto\" só chegavam à tela depois da análise inteira daquele instante (indicadores, salas, Oráculo, mentes), na mesma fila. Num celular lento isso é um atraso real, de frações de segundo a mais. Corrigido: o preço e o resultado do painel agora vêm direto do último negócio recebido; a análise continua no ritmo dela.")
    out("- Continua igual, de propósito: na virada do minuto os negócios do novo candle esperam o primeiro evento de candle da Binance (até uns 2 s).")
    out("- Nenhum desses atrasos chega perto de um minuto. O que atrasa o aviso é a regra de saída, não a tela.")
    out(); out("## O que foi testado")
    out(); out("As ENTRADAS são as de hoje (os três perfis, entrada no fechamento do candle). Sobre as mesmas entradas, a saída de hoje é comparada com a saída de hoje MAIS uma regra rápida, que só pode sair antes:")
    out(); out("- (a) DEVOLUÇÃO: depois de o melhor ponto ficar pelo menos m ATR além da entrada, sair quando o preço devolver a fração g desse ganho (ou k ATR desde o melhor ponto; a seleção escolhe a forma).")
    out("- (b) VELOCIDADE CONTRÁRIA: sair quando o preço estiver s ATR pior que o melhor preço visto nos últimos ${PanelExitStats.SPEED_SECONDS} segundos.")
    out("- (c) PAVIO DE REJEIÇÃO: o candle em formação fez um novo melhor ponto da operação e o preço já está w ATR atrás dele (o caso da captura de tela).")
    out("- (a)+(b)+(c) juntas, cada uma com o limite escolhido sozinha.")
    out(); out("ATR é o do candle de entrada, o mesmo da regra de recuo. O melhor ponto usa máximas e mínimas reais. A saída rápida é pelo preço do instante em que a regra dispara (fechamento do candle no M1, fechamento do segundo nos dados de 1 segundo), nunca pelo preço do limite. Depois de uma saída rápida o mesmo lado fica bloqueado por ${PanelExitStats.BLOCK_BARS} candles (o consenso que abriu a operação ainda é o mesmo); o lado oposto não é bloqueado.")
    out(); out("Limites desta medição, sem rodeios:")
    out("- No histórico M1 não se sabe a ordem da máxima e da mínima dentro do candle. Por isso, no M1 as regras rodam SÓ no fechamento de cada candle (máxima, mínima e fechamento já conhecidos). Nada intravela é deduzido do M1.")
    out("- O comportamento dentro do candle só existe nos dados de 1 segundo: ${n2((secB - secA) / 1440.0)} dias. É pouco; vale como evidência fraca. O aplicativo recebe cada negócio; aqui a leitura é 1 por segundo.")
    out("- Os limites foram escolhidos no M1 (fechamento). A janela de ${PanelExitStats.SPEED_SECONDS} s da regra (b), o aviso em ${(PanelExitStats.WARN_SHARE * 100).toInt()}% do limite e o bloqueio de ${PanelExitStats.BLOCK_BARS} candles foram fixados antes, sem busca.")
    out("- A entrada intravela do perfil Ultra não foi simulada: os três perfis entram no fechamento. Sem atraso de execução manual nem slippage além do custo.")
    out("- \"Devolução do melhor ponto\" cai quase por construção quando se sai antes; por isso ela sozinha não basta para adotar nada.")
    out(); out("## Regra de adoção (escrita antes de olhar os números do teste)")
    out(); out("Para cada perfil, a candidata é a alternativa com a maior diferença pareada na SELEÇÃO (${d(selA)} a ${d(testA - 1)}). Ela vira padrão LIGADO só se, no TESTE (${d(testA)} em diante), tudo isto for verdade:")
    out(); out("1. mesmas entradas, M1: o líquido por operação melhora em mais de 2 erros-padrão (EP por blocos de dia) da diferença pareada;")
    out("2. simulação livre (com reentradas), M1: o bruto por operação não piora;")
    out("3. simulação livre, M1: o líquido POR DIA melhora (para a melhora não ser só \"opera mais\" ou \"opera menos\"); operações por dia são mostradas;")
    out("4. dados de 1 segundo, mesmas entradas: a devolução média entre o melhor ponto e o sinal de saída é menor que a de hoje, com pelo menos 30 operações na amostra, e a diferença pareada ali não é pior que −2 EP.")
    out(); out("Se não passar: fica como opção DESLIGADA, com o rótulo \"não comprovado no teste\", só se reduzir a devolução média (M1 e, havendo 30 operações, 1 segundo) sem perda mensurável (diferença pareada não abaixo de −2 EP no M1 nem nos dados de 1 segundo). Senão fica FORA do aplicativo para aquele perfil.")
    out(); out("Condição 5, acrescentada DEPOIS de ver os números (só aperta a regra, nunca afrouxa): na simulação livre dos dados de 1 segundo, que é a única que roda as regras dentro do candle com reentradas, como o aplicativo faria, o líquido por dia não pode ficar pior que o de hoje. As condições 2 e 3 olham só o M1, onde as regras rodam no fechamento; sem a 5, um perfil poderia virar padrão com a medição intravela contra ele.")
    out(); out("O AVISO (\"operação devolvendo\", informação e não comando) fica ligado só se, nos dados de 1 segundo, ele vier antes da saída rápida em mais da metade das saídas rápidas, com pelo menos 30 saídas rápidas na amostra. A parcela de alarmes falsos é mostrada de qualquer jeito.")
    out(); out("Alternativas tentadas: 47 por perfil (20 de devolução em fração, 16 de devolução em ATR, 5 de velocidade, 5 de pavio, 1 combinação), 141 no total. Com tantas tentativas, a melhor da seleção sempre parece boa; o que conta é o teste.")

    val grid = ArrayList<FastExitConfig>()
    for (m in listOf(0.5, 1.0, 1.5, 2.0)) for (g in listOf(0.3, 0.4, 0.5, 0.6, 0.7)) grid += fx(m = m, g = g)
    for (m in listOf(0.5, 1.0, 1.5, 2.0)) for (k in listOf(0.5, 0.75, 1.0, 1.5)) grid += fx(m = m, k = k)
    val nA = grid.size
    for (s in listOf(0.75, 1.0, 1.25, 1.5, 2.0)) grid += fx(s = s)
    val nB = grid.size
    for (w in listOf(0.5, 0.75, 1.0, 1.25, 1.5)) grid += fx(w = w)

    val gRules = StringBuilder(); val gStatus = StringBuilder(); val gWarn = StringBuilder(); val gM1 = StringBuilder(); val gSec = StringBuilder(); val gEnt = StringBuilder()
    val entryRows = ArrayList<String>()
    for (pr in ScalpProfile.entries) {
        val sc = ScalpProfiles.config(pr); val ec = ScalpProfiles.engine(cfg, ScalpProfiles.defaults(pr))
        /** The state machine over [a, b) with [c] on top (null = today): what the panel would really have done, re-entries included. */
        fun free(a: Int, b: Int, c: FastExitConfig?, sec: Boolean): List<ScalpTrade> {
            var st = ScalpStateData(); var fast: FastExit? = null; val tr = ArrayList<ScalpTrade>()
            fun hard(ev: FastExitEvent?, bar: Long, px: Double) { if (ev == null || !ev.hard) return
                PanelExit.close(st, bar, ev.time, px, ev.text, inst, sc, c!!)?.let { st = it.first; tr += it.second; fast = null } }
            for (i in a until b) { val bar = times[i] / 60_000
                if (sec) fast?.let { t -> val b0 = ((times[i] - secT0) / 1000).toInt(); var hi = -Double.MAX_VALUE; var lo = Double.MAX_VALUE
                    for (s in 0 until 60) { val x = b0 + s; hi = max(hi, sH[x]); lo = min(lo, sL[x]); if (fast == null) break; hard(t.tick(times[i] + (s + 1) * 1000L, bar, sC[x], hi, lo), bar, sC[x]) } }
                val s = ScalpEngine.step(st, f, i, times, ec, sc, inst, detail = false); st = s.state; s.closed?.let { tr += it }
                val p = st.pos
                if (c == null || p == null) fast = null else {
                    val t = fast?.takeIf { it.entryTime == p.entryTime && it.dir == p.dir } ?: FastExit(c, p.dir, p.entry, p.atr0, p.entryBar, p.entryTime, p.best).also { fast = it }
                    t.sync(p.best)
                    if (!sec && bar > p.entryBar) hard(t.tick(times[i] + 60_000, bar, f.close[i], f.s.h[i], f.s.l[i]), bar, f.close[i]) }
            }
            return tr
        }
        fun at(t: Long) = java.util.Arrays.binarySearch(times, t / 60_000 * 60_000)
        val today = free(selA, n, null, false)
        val ops = today.mapNotNull { t -> val i = at(t.entryTime); val j = at(t.exitTime); if (i < 0 || j <= i || f.atr[i].isNaN() || f.atr[i] <= 0) null else PxOp(i, j, t.dir, t.entry, f.atr[i], t.exit) }
        val sel = ops.filter { it.i < testA }; val test = ops.filter { it.i >= testA }; val secOps = ops.filter { it.i >= secA && it.j < secB }
        println("panelexit ${pr.label}: ${ops.size} operações (seleção ${sel.size}, teste ${test.size}, 1 s ${secOps.size})")
        // ---- selection: closed-candle rules on the selection period only ----
        val selDiff = DoubleArray(grid.size)
        IntStream.range(0, grid.size).parallel().forEach { k -> var s = 0.0; for (o in sel) s += (replay(o, grid[k], false).exit - o.exit) * o.dir; selDiff[k] = s / max(1, sel.size) }
        fun best(a: Int, b: Int) = grid[(a until b).maxByOrNull { selDiff[it] }!!]
        val bestA = best(0, nA); val bestB = best(nA, nB); val bestC = best(nB, grid.size)
        val all = fx(bestA.mfeAtr, bestA.backShare, bestA.backAtr, bestB.speedAtr, bestC.wickAtr)
        val four = listOf("(a) " + name(bestA) to bestA, "(b) " + name(bestB) to bestB, "(c) " + name(bestC) to bestC, "(a)+(b)+(c)" to all)
        val selAgg = four.map { agg(sel, it.second, false) }
        val cand = four[selAgg.indices.maxByOrNull { selAgg[it].diff }!!]

        out(); out("## Perfil ${pr.label}")
        out(); out("Saída de hoje: recuo de ${n2(sc.trailAtr)} ATR entre fechamentos, máximo de ${sc.maxBars} candles, sinal contrário.")
        out(); out("### Seleção (${d(selA)} a ${d(testA - 1)}, M1, regras no fechamento, mesmas entradas)")
        out(); out("| Regra " + PxAgg.HEAD.replace("\n|", "\n|---|"))
        out(agg(sel, off, false).row("Hoje")); for (k in four.indices) out(selAgg[k].row(four[k].first))
        out(); out("Candidata do perfil (maior diferença pareada na seleção): **${cand.first}**.")
        // ---- test: M1 closed-candle rules ----
        out(); out("### Teste (${d(testA)} a ${d(n - 1)}, M1, regras no fechamento, mesmas entradas)")
        out(); out("| Regra " + PxAgg.HEAD.replace("\n|", "\n|---|"))
        val tBase = agg(test, off, false); out(tBase.row("Hoje")); val tAgg = four.map { agg(test, it.second, false) }; for (k in four.indices) out(tAgg[k].row(four[k].first))
        // ---- test: 1-second data, rules second by second ----
        out(); out("### Teste nos dados de 1 segundo (${secOps.size} operações em ${n2((secB - secA) / 1440.0)} dias, regras a cada segundo, mesmas entradas)")
        out(); out("| Regra " + PxAgg.HEAD.replace("\n|", "\n|---|"))
        val sBase = agg(secOps, off, true); out(sBase.row("Hoje")); val sAgg = four.map { agg(secOps, it.second, true) }; for (k in four.indices) out(sAgg[k].row(four[k].first))
        val sClosed = agg(secOps, cand.second, false); out(sClosed.row("Candidata, só no fechamento do candle (mesmos dias)"))
        // ---- free-running: re-entries included ----
        out(); out("### Simulação livre (reentradas incluídas; depois de uma saída rápida o mesmo lado fica bloqueado por ${PanelExitStats.BLOCK_BARS} candles)")
        out(); out("| Período · regra | Operações | Por dia | Líquido por op. | Bruto por op. | Líquido por dia |"); out("|---|---|---|---|---|---|")
        fun freeRow(nm: String, t: List<ScalpTrade>, days: Double): DoubleArray { val net = if (t.isEmpty()) 0.0 else t.sumOf { it.pnlNet } / t.size
            out(String.format(Locale.US, "| %s | %d | %.1f | %.2f | %.2f | %.1f |", nm, t.size, t.size / days, net, net + cost, t.sumOf { it.pnlNet } / days)); return doubleArrayOf(t.size / days, net, net + cost, t.sumOf { it.pnlNet } / days) }
        val dT = (n - testA) / 1440.0; val dS = (secB - secA) / 1440.0
        val fBase = freeRow("Teste M1 · hoje", free(testA, n, null, false), dT); val fRule = four.map { freeRow("Teste M1 · " + it.first, free(testA, n, it.second, false), dT) }
        val gBase = freeRow("1 segundo · hoje", free(secA, secB, null, true), dS); val gRule = four.map { freeRow("1 segundo · " + it.first, free(secA, secB, it.second, true), dS) }
        // ---- the warning tier of the candidate ----
        val ci = four.indexOf(cand); val hardRes = secOps.map { it to replay(it, cand.second, true) }; val hardN = hardRes.count { it.second.cut }
        val leads = hardRes.filter { it.second.cut && it.second.warnAt in 1 until it.second.hardAt }.map { (it.second.hardAt - it.second.warnAt) / 1000.0 }.sorted()
        fun falseShare(set: List<PxOp>, sec: Boolean): Pair<Int, Double> { val w = set.map { it to replay(it, cand.second.copy(exit = false), sec) }.filter { !it.second.warnPx.isNaN() }
            return w.size to if (w.isEmpty()) 0.0 else w.count { (o, r) -> (o.exit - r.warnPx) * o.dir > 0 }.toDouble() / w.size }
        val (wS, fS) = falseShare(secOps, true); val (wT, fT) = falseShare(test, false)
        val before = if (hardN == 0) 0.0 else leads.size.toDouble() / hardN; val lead = if (leads.isEmpty()) 0.0 else leads[leads.size / 2]
        out(); out("### Aviso \"operação devolvendo\" da candidata (limites em ${(PanelExitStats.WARN_SHARE * 100).toInt()}%)")
        out(); out(String.format(Locale.US, "Dados de 1 segundo: %d saídas rápidas; em %.0f%% delas o aviso veio antes (mediana de %.0f s antes). Avisos em %d de %d operações; alarme falso (a saída de hoje terminou em preço MELHOR que o do aviso) em %.0f%% dos avisos. No M1 do teste (regras no fechamento): avisos em %d de %d operações, alarme falso em %.0f%%.",
            hardN, before * 100, lead, wS, secOps.size, fS * 100, wT, test.size, fT * 100))
        // ---- verdict, by the rule written above ----
        val a = tAgg[ci]; val s1 = sAgg[ci]; val fr = fRule[ci]
        val c1 = a.diff > 2 * a.se; val c2 = fr[2] >= fBase[2]; val c3 = fr[3] > fBase[3]
        val secEnough = secOps.size >= 30; val secNotWorse = !secEnough || s1.se.isNaN() || s1.diff >= -2 * s1.se
        val c4 = secEnough && s1.back / s1.n < sBase.back / sBase.n && secNotWorse
        val lessBack = a.back / max(1, a.n) < tBase.back / max(1, tBase.n) && (!secEnough || s1.back / s1.n < sBase.back / sBase.n)
        val c5 = secEnough && gRule[ci][3] >= gBase[3]
        val status = if (c1 && c2 && c3 && c4 && c5) 2 else if (lessBack && a.diff >= -2 * a.se && secNotWorse) 1 else 0
        val warnOn = hardN >= 30 && before > 0.5
        fun yn(b: Boolean) = if (b) "sim" else "NÃO"
        out(); out("### Veredito do perfil ${pr.label}")
        out(); out(String.format(Locale.US, "Candidata: %s. (1) melhora de mais de 2 EP no M1: %s (%+.2f ± %.2f). (2) bruto por operação não piora na simulação livre: %s (%.2f contra %.2f). (3) líquido por dia melhora: %s (%.1f contra %.1f; %.1f contra %.1f operações por dia). (4) devolução menor nos dados de 1 segundo, com 30 operações: %s (%.1f contra %.1f em %d operações; diferença pareada %+.2f ± %.2f). (5, acrescentada depois) líquido por dia não piora na simulação livre de 1 segundo: %s (%.1f contra %.1f).",
            cand.first, yn(c1), a.diff, a.se, yn(c2), fr[2], fBase[2], yn(c3), fr[3], fBase[3], fr[0], fBase[0], yn(c4), if (s1.n == 0) 0.0 else s1.back / s1.n, if (sBase.n == 0) 0.0 else sBase.back / sBase.n, s1.n, s1.diff, s1.se, yn(c5), gRule[ci][3], gBase[3]))
        if (c1 && c2 && c3 && c4 && !c5) { out(); out("Pela regra como foi escrita antes (condições 1 a 4) este perfil teria passado. Ele foi rebaixado pela condição 5, acrescentada depois de ver os números: a única medição do que o aplicativo realmente faria (regras dentro do candle, com reentradas) ficou pior que a saída de hoje.") }
        out(); out(String.format(Locale.US, "Limites da candidata: os limites em ATR escolhidos na seleção ficaram na borda inferior da grade testada, o que costuma indicar ajuste ao período; o teste acima é o que vale. O aviso disparou em %d de %d operações nos dados de 1 segundo: quando dispara em quase todas, informa pouco.", wS, secOps.size))
        out(); out(when (status) { 2 -> "**Resultado: passou nas cinco condições. A saída rápida fica LIGADA por padrão neste perfil.**"
            1 -> "**Resultado: não passou. Fica como opção DESLIGADA, rotulada \"não comprovado no teste\": reduz a devolução média e não mostrou perda mensurável.**"
            else -> "**Resultado: não passou e não cumpre nem a condição mínima. A saída rápida fica FORA do aplicativo neste perfil.**" } +
            (if (warnOn) " O aviso \"operação devolvendo\" fica LIGADO (veio antes da saída rápida na maioria dos casos)." else if (hardN < 30) " O aviso fica DESLIGADO: só $hardN saídas rápidas nos dados de 1 segundo, amostra insuficiente para dizer que ele vem antes." else " O aviso fica DESLIGADO: não veio antes da saída rápida na maioria dos casos."))
        val c = cand.second; val key = "\"${pr.name}\""
        gRules.append(String.format(Locale.US, "        %s to doubleArrayOf(%.2f, %.2f, %.2f, %.2f, %.2f),\n", key, c.mfeAtr, c.backShare, c.backAtr, c.speedAtr, c.wickAtr))
        gStatus.append("$key to $status, "); gWarn.append("$key to $warnOn, ")
        gM1.append(String.format(Locale.US, "        %s to doubleArrayOf(%d.0, %.3f, %.3f, %.2f, %.2f, %.3f, %.3f),\n", key, a.n, a.diff, a.se, tBase.back / max(1, tBase.n), a.back / max(1, a.n), a.cuts.toDouble() / max(1, a.n), if (a.cuts == 0) 0.0 else a.early.toDouble() / a.cuts))
        gSec.append(String.format(Locale.US, "        %s to doubleArrayOf(%d.0, %.3f, %.3f, %.2f, %.2f, %d.0, %.3f, %.3f, %.1f),\n", key, s1.n, s1.diff, if (s1.se.isNaN()) 0.0 else s1.se, if (sBase.n == 0) 0.0 else sBase.back / sBase.n, if (s1.n == 0) 0.0 else s1.back / s1.n, hardN, before, fS, lead))
        gEnt.append(String.format(Locale.US, "        %s to doubleArrayOf(%d.0, %.1f, %.3f, %.2f, %.2f),\n", key, tBase.n, tBase.n / dT, tBase.wins.toDouble() / max(1, tBase.n), tBase.net, tBase.net + cost))
        entryRows += String.format(Locale.US, "| %s | %d | %.1f | %.1f%% | %.2f | %.2f |", pr.label, tBase.n, tBase.n / dT, 100.0 * tBase.wins / max(1, tBase.n), tBase.net, tBase.net + cost)
    }
    out(); out("## O painel acerta 100% das entradas?")
    out(); out("Não. Medido no período de teste (${d(testA)} a ${d(n - 1)}), com a saída de hoje, por 1 BTC, custo de US\$ $cost incluído no líquido:")
    out(); out("| Perfil | Entradas | Por dia | Terminaram com ganho depois do custo | Líquido por operação | Bruto por operação |"); out("|---|---|---|---|---|---|"); entryRows.forEach { out(it) }
    out(); out("A maioria das entradas termina no prejuízo depois do custo, nos três perfis, e o resultado médio por operação é negativo. Seguir todas as entradas do painel perdeu dinheiro nesse período. Uma saída mais rápida muda o quanto se devolve; não transforma essas entradas em entradas certas.")
    out(); out("## Leitura das colunas")
    out(); out("- Diferença pareada: resultado com a regra menos resultado de hoje, na MESMA operação, média por operação; EP = erro-padrão por blocos de dia. Dentro de ±2 EP é ruído.")
    out("- Devolução do melhor ponto: distância entre o melhor preço que a operação viu e o preço do sinal de saída.")
    out("- Capturado do MFE: soma do bruto dividida pela soma da melhor excursão a favor até a saída de hoje (mesmo denominador em todas as linhas).")
    out("- Cortes cedo demais: parcela dos cortes depois dos quais o preço ainda passou do melhor ponto anterior antes da saída de hoje. O painel não tem alvo; este é o critério de \"teria ido além\".")
    File(args[3]).writeText(sb.toString())
    val g = StringBuilder("package btc.engine\n\n/**\n * Panel fast exit: thresholds chosen on the selection period and what they did on the test period.\n * GENERATED by `Backtest panelexit` from real data (selection ${d(selA)} to ${d(testA - 1)}, test to ${d(n - 1)}); do not edit by hand.\n * Report: `btc-overlay/docs/panel-exit-lab.md`.\n */\nobject PanelExitStats {\n")
    g.append("    /** Fixed before the lab ran (not searched): window of the adverse-speed rule, share of a threshold that warns, candles the same side stays blocked. */\n    const val SPEED_SECONDS = ${PanelExitStats.SPEED_SECONDS}; const val WARN_SHARE = ${PanelExitStats.WARN_SHARE}; const val BLOCK_BARS = ${PanelExitStats.BLOCK_BARS}\n")
    g.append("    /** Profile -> candidate rule in ATR of the entry candle: [favourable move that arms the giveback, giveback share, giveback in ATR, adverse speed, rejection wick]; 0 = rule off. */\n    val rules: Map<String, DoubleArray> = mapOf(\n$gRules    )\n")
    g.append("    /** Profile -> verdict of the adoption rule: 0 = left out, 1 = optional and off (\"não comprovado no teste\"), 2 = on by default. */\n    val status: Map<String, Int> = mapOf(${gStatus.toString().trimEnd(',', ' ')})\n")
    g.append("    /** Profile -> the warning tier came before the hard exit in most cases of the 1-second sample (at least 30 hard exits). */\n    val warnOn: Map<String, Boolean> = mapOf(${gWarn.toString().trimEnd(',', ' ')})\n")
    g.append("    /** Profile -> TEST period, M1, same entries, rules at the candle close: [operations, paired net difference per operation (USD per 1 BTC), its day-block SE, mean giveback today, mean giveback with the rule, share of operations cut, share of cuts after which the old best point was passed]. */\n    val m1: Map<String, DoubleArray> = mapOf(\n$gM1    )\n")
    g.append("    /** Profile -> 1-second sample, same entries: [operations, paired difference, SE (0 = not computable), giveback today, giveback with the rule, hard exits, share of them warned before, false-alarm share of the warnings, median seconds of warning]. */\n    val sec: Map<String, DoubleArray> = mapOf(\n$gSec    )\n")
    g.append("    /** Profile -> the panel's entries on the TEST period with today's exit: [operations, per day, share with profit after cost, net per operation, gross per operation]. */\n    val entries: Map<String, DoubleArray> = mapOf(\n$gEnt    )\n}\n")
    File(args[4]).writeText(g.toString())
}
