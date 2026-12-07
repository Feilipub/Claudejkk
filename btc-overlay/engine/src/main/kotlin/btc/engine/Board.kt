package btc.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * ORÁCULO BINARY INTELLIGENCE: 100 specialists in four departments read the same candles, each with its own written method, and a
 * central fusion turns their 100 readings into the chance that the next candle closes above or below its open.
 *
 * A specialist is a deterministic computation, not a language model: it measures one thing ([Spec.method]) and returns a number, a
 * category, or "no evidence". What that reading has meant for the next candle is not assumed: it is counted on past candles by the
 * lab (`Backtest board`) into the specialist's own table, per volatility regime, and that table gives its chance and its side.
 */
class Cx(c: List<Candle>, i: Int, elapsed: Double = 1.0) {
    val n = L; val o = DoubleArray(n); val h = DoubleArray(n); val l = DoubleArray(n); val cl = DoubleArray(n); val v = DoubleArray(n); val tb = DoubleArray(n); val z = n - 1
    val time = c[i].openTime
    init { val e = elapsed.coerceIn(0.05, 1.0); for (k in 0 until n) { val q = c[i - n + 1 + k]; o[k] = q.open; h[k] = q.high; l[k] = q.low; cl[k] = q.close; val s = if (k == z) 1 / e else 1.0
        v[k] = q.volume * s; tb[k] = if (q.takerBuy.isNaN()) Double.NaN else q.takerBuy * s } }
    fun tr(k: Int) = max(h[k] - l[k], max(abs(h[k] - cl[k - 1]), abs(l[k] - cl[k - 1])))
    fun atrN(m: Int, end: Int = z): Double { var s = 0.0; for (k in end - m + 1..end) s += tr(k); return s / m }
    val atr = atrN(14)
    fun sma(m: Int, end: Int = z): Double { var s = 0.0; for (k in end - m + 1..end) s += cl[k]; return s / m }
    fun ema(m: Int, end: Int = z): Double { val st = max(m - 1, end - 4 * m); var e = sma(m, st); val a = 2.0 / (m + 1); for (k in st + 1..end) e += (cl[k] - e) * a; return e }
    fun hh(m: Int, end: Int = z): Double { var x = -Double.MAX_VALUE; for (k in end - m + 1..end) x = max(x, h[k]); return x }
    fun ll(m: Int, end: Int = z): Double { var x = Double.MAX_VALUE; for (k in end - m + 1..end) x = min(x, l[k]); return x }
    fun rsi(m: Int, end: Int = z): Double { var g = 0.0; var d = 0.0; for (k in end - m + 1..end) { val x = cl[k] - cl[k - 1]; if (x > 0) g += x else d -= x }; return if (g + d > 0) 100 * g / (g + d) else 50.0 }
    fun body(k: Int = z) = cl[k] - o[k]
    fun rng(k: Int = z) = h[k] - l[k]
    fun up(k: Int = z) = h[k] - max(o[k], cl[k])
    fun dn(k: Int = z) = min(o[k], cl[k]) - l[k]
    /** Colour with a dead zone of a tenth of the ATR: 1 green, -1 red, 0 flat. */
    fun col(k: Int = z) = body(k).let { if (it > 0.1 * atr) 1 else if (it < -0.1 * atr) -1 else 0 }
    /** Signed length of the run of same-coloured candles ending at [end]. */
    fun run(end: Int = z): Int { val s = col(end); if (s == 0) return 0; var k = end; var r = 0; while (k > end - 8 && col(k) == s) { r++; k-- }; return s * r }
    fun stdev(m: Int, end: Int = z): Double { val a = sma(m, end); var s = 0.0; for (k in end - m + 1..end) s += (cl[k] - a) * (cl[k] - a); return sqrt(s / m) }
    fun flow(k: Int) = if (tb[k].isNaN() || v[k] <= 0) Double.NaN else 2 * tb[k] / v[k] - 1
    fun meanV(m: Int, end: Int = z - 1): Double { var s = 0.0; for (k in end - m + 1..end) s += v[k]; return s / m }
    /** Volatility regime: 0 low, 1 normal, 2 high (ATR 14 against ATR 56). */
    val volReg: Int = ln(atr / atrN(56)).let { if (it > 0.3) 2 else if (it < -0.3) 0 else 1 }
    /** Trend by the 9/21 averages, in ATR: 1 up, -1 down, 0 none. */
    val trend: Int = ((ema(9) - ema(21)) / atr).let { if (it > 0.3) 1 else if (it < -0.3) -1 else 0 }
    val bbPct: Double get() { val m = sma(20); val s = stdev(20); return if (s > 0) (cl[z] - (m - 2 * s)) / (4 * s) else 0.5 }
    /** Width of the 20-candle bands now against its own last 60 values: 0 tightest, 1 widest. */
    val squeeze: Double by lazy { val w = stdev(20) / atr; var below = 0; for (e in z - 59 until z) if (stdev(20, e) / atrN(14, e) < w) below++; below / 59.0 }
    fun stochK(m: Int = 14, end: Int = z): Double { val a = ll(m, end); val b = hh(m, end); return if (b > a) 100 * (cl[end] - a) / (b - a) else 50.0 }
    fun macdHist(end: Int = z): Double { fun m(e: Int): Double { return ema(12, e) - ema(26, e) }
        var sig = 0.0; for (e in end - 8..end) sig += m(e); return m(end) - sig / 9 }
    /** +DI, -DI and ADX of 14 (simple averages over the window). */
    fun dmi(): DoubleArray { fun di(end: Int): DoubleArray { var p = 0.0; var q = 0.0; var t = 0.0; for (k in end - 13..end) { val u = h[k] - h[k - 1]; val d = l[k - 1] - l[k]; if (u > d && u > 0) p += u; if (d > u && d > 0) q += d; t += tr(k) }
            return if (t > 0) doubleArrayOf(100 * p / t, 100 * q / t) else doubleArrayOf(0.0, 0.0) }
        var adx = 0.0; for (e in z - 13..z) { val d = di(e); adx += if (d[0] + d[1] > 0) 100 * abs(d[0] - d[1]) / (d[0] + d[1]) else 0.0 }; val d = di(z); return doubleArrayOf(d[0], d[1], adx / 14) }
    fun cci(m: Int = 20): Double { var s = 0.0; for (k in z - m + 1..z) s += (h[k] + l[k] + cl[k]) / 3; s /= m; var dv = 0.0; for (k in z - m + 1..z) dv += abs((h[k] + l[k] + cl[k]) / 3 - s); dv /= m
        return if (dv > 0) ((h[z] + l[z] + cl[z]) / 3 - s) / (0.015 * dv) else 0.0 }
    fun mfi(m: Int = 14): Double { var p = 0.0; var q = 0.0; for (k in z - m + 1..z) { val t = (h[k] + l[k] + cl[k]) / 3; val t0 = (h[k - 1] + l[k - 1] + cl[k - 1]) / 3; if (t > t0) p += t * v[k] else if (t < t0) q += t * v[k] }; return if (p + q > 0) 100 * p / (p + q) else 50.0 }
    /** Parabolic SAR run over the last 60 candles: the stop now and its side (1 = below the price). */
    fun psar(): DoubleArray { var s = z - 59; var long = cl[s + 1] >= cl[s]; var sar = if (long) l[s] else h[s]; var ep = if (long) h[s] else l[s]; var af = 0.02
        for (k in s + 1..z) { sar += af * (ep - sar); if (long) { if (l[k] < sar) { long = false; sar = ep; ep = l[k]; af = 0.02 } else if (h[k] > ep) { ep = h[k]; af = min(0.2, af + 0.02) } }
            else { if (h[k] > sar) { long = true; sar = ep; ep = h[k]; af = 0.02 } else if (l[k] < ep) { ep = l[k]; af = min(0.2, af + 0.02) } } }
        return doubleArrayOf(sar, if (long) 1.0 else -1.0) }
    /** Supertrend (10, 3) run over the last 50 candles: the line now and its side. */
    fun supertrend(): DoubleArray { var side = 1; var line = Double.NaN
        for (k in z - 49..z) { val a = atrN(10, k); val mid = (h[k] + l[k]) / 2; val ub = mid + 3 * a; val lb = mid - 3 * a
            if (line.isNaN()) { line = lb; side = 1 } else if (side > 0) { line = max(line, lb); if (cl[k] < line) { side = -1; line = ub } } else { line = min(line, ub); if (cl[k] > line) { side = 1; line = lb } } }
        return doubleArrayOf(line, side.toDouble()) }
    /** Price of the 12 equal slices of the last 60 candles' range that traded the most volume. */
    fun poc(): Double { val a = ll(60); val b = hh(60); if (b <= a) return cl[z]; val bins = DoubleArray(12); for (k in z - 59..z) { val t = (h[k] + l[k] + cl[k]) / 3; bins[((t - a) / (b - a) * 12).toInt().coerceIn(0, 11)] += v[k] }
        var best = 0; for (q in 1 until 12) if (bins[q] > bins[best]) best = q; return a + (best + 0.5) * (b - a) / 12 }
    fun slope(m: Int): Double { var sx = 0.0; var sy = 0.0; var sxy = 0.0; var sxx = 0.0; for (q in 0 until m) { val y = cl[z - m + 1 + q]; sx += q; sy += y; sxy += q * y; sxx += q * q }; return (m * sxy - sx * sy) / (m * sxx - sx * sx) }
    fun ret(k: Int) = cl[k] - cl[k - 1]
    companion object { const val L = 130 }
}

/** One specialist. [cats] = 0 for a continuous reading, else the number of categories it returns. NaN from [read] = no evidence. */
class Spec(val id: Int, val dept: Int, val name: String, val method: String, val vars: String, val cats: Int, val kind: Int, val read: (Cx) -> Double) {
    val code get() = Board.DEPT_CODE[dept] + "-" + String.format("%02d", id % 25 + 1)
}

object Board {
    const val N = 100
    val DEPT = listOf("PRICE ACTION", "ANÁLISE TÉCNICA", "ESTATÍSTICA", "PADRÕES"); val DEPT_CODE = listOf("PA", "AT", "ES", "PD")
    /** Kinds: 0 = measured on the candles; 1 = a trained model over the candle features (slot in [TRAINED]); 2 = derived from the trained models. */
    val TRAINED = listOf("Regressão logística", "Modelo bayesiano", "Random Forest", "Gradient Boosting", "Boosting regularizado")
    const val HORIZONS = 4; val EXPIRY = intArrayOf(1, 2, 3, 5)
    private fun nz(x: Double) = if (x.isNaN() || x.isInfinite()) Double.NaN else x
    private fun sg(x: Double) = if (x > 0) 1.0 else if (x < 0) -1.0 else 0.0

    val specs: List<Spec> = buildList {
        var dept = 0
        fun s(name: String, method: String, vars: String, cats: Int = 0, kind: Int = 0, f: (Cx) -> Double) { add(Spec(size, dept, name, method, vars, cats, kind) { c -> nz(f(c)) }) }
        // ---------------- PRICE ACTION ----------------
        s("Estrutura de mercado", "Conta topos e fundos mais altos menos os mais baixos em quatro blocos de 5 velas.", "máximas, mínimas") { c -> var q = 0.0; for (b in 0..2) { val e = c.z - 5 * b; q += sg(c.hh(5, e) - c.hh(5, e - 5)) + sg(c.ll(5, e) - c.ll(5, e - 5)) }; q / 6 }
        s("Microestrutura de candles", "Média, nas 3 últimas velas, do corpo sobre a amplitude com o sinal do corpo.", "corpo, amplitude") { c -> var q = 0.0; for (k in c.z - 2..c.z) q += if (c.rng(k) > 0) c.body(k) / c.rng(k) else 0.0; q / 3 }
        s("Pressão compradora", "Parcela do volume agredida por compradores nas 3 últimas velas, acima ou abaixo da metade.", "volume, agressão compradora") { c -> (c.flow(c.z) + c.flow(c.z - 1) + c.flow(c.z - 2)) / 3 }
        s("Pressão vendedora", "Volume agredido por vendedores na última vela contra a média das 20 anteriores.", "volume, agressão vendedora") { c -> var m = 0.0; for (k in c.z - 20 until c.z) m += c.v[k] - c.tb[k]; m /= 20; val sv = c.v[c.z] - c.tb[c.z]; if (m > 0 && sv > 0) -ln(sv / m).coerceIn(-3.0, 3.0) else Double.NaN }
        s("Momentum de preço", "Variação do fechamento em 3 velas, em ATR.", "fechamentos, ATR") { c -> (c.cl[c.z] - c.cl[c.z - 3]) / c.atr }
        s("Aceleração direcional", "Corpo da última vela menos o corpo da anterior, em ATR.", "corpos, ATR") { c -> (c.body() - c.body(c.z - 1)) / c.atr }
        s("Desaceleração", "Numa sequência de 2 ou mais velas da mesma cor, quanto o último corpo encolheu em relação ao anterior. Sem sequência: sem evidência.", "corpos, sequência") { c -> val r = c.run(); if (abs(r) < 2 || c.body(c.z - 1) == 0.0) Double.NaN else sg(r.toDouble()) * (1 - abs(c.body()) / abs(c.body(c.z - 1))).coerceIn(-2.0, 1.0) }
        s("Rejeições de preço", "Pavio inferior menos pavio superior da última vela, sobre a amplitude.", "pavios, amplitude") { c -> if (c.rng() > 0) (c.dn() - c.up()) / c.rng() else Double.NaN }
        s("Suportes", "Distância do fechamento à mínima das 30 velas anteriores. Só opina a menos de 1,5 ATR do suporte.", "mínimas, ATR") { c -> val d = (c.cl[c.z] - c.ll(30, c.z - 1)) / c.atr; if (d > 1.5) Double.NaN else exp(-max(d, 0.0)) * (if (d < 0) -1 else 1) }
        s("Resistências", "Distância do fechamento à máxima das 30 velas anteriores. Só opina a menos de 1,5 ATR da resistência.", "máximas, ATR") { c -> val d = (c.hh(30, c.z - 1) - c.cl[c.z]) / c.atr; if (d > 1.5) Double.NaN else -exp(-max(d, 0.0)) * (if (d < 0) -1 else 1) }
        s("Rompimentos", "Fechamento além da máxima ou da mínima das 20 velas anteriores, em ATR. Sem rompimento: sem evidência.", "máximas, mínimas, fechamento") { c -> val a = c.hh(20, c.z - 1); val b = c.ll(20, c.z - 1); if (c.cl[c.z] > a) (c.cl[c.z] - a) / c.atr + 0.1 else if (c.cl[c.z] < b) (c.cl[c.z] - b) / c.atr - 0.1 else Double.NaN }
        s("Falsos rompimentos", "A vela furou a máxima ou a mínima das 20 anteriores e fechou de volta para dentro.", "máximas, mínimas, pavios") { c -> val a = c.hh(20, c.z - 1); val b = c.ll(20, c.z - 1); if (c.h[c.z] > a && c.cl[c.z] < a) -(c.h[c.z] - c.cl[c.z]) / c.atr - 0.1 else if (c.l[c.z] < b && c.cl[c.z] > b) (c.cl[c.z] - c.l[c.z]) / c.atr + 0.1 else Double.NaN }
        s("Retrações", "Com tendência nas médias 9/21, profundidade do recuo desde o extremo das 10 velas. Sem tendência: sem evidência.", "médias, extremos") { c -> if (c.trend == 0) Double.NaN else if (c.trend > 0) (c.hh(10) - c.cl[c.z]) / c.atr else -(c.cl[c.z] - c.ll(10)) / c.atr }
        s("Continuação de movimento", "Variação de 10 velas, em ATR, quando a última vela tem o mesmo lado. Lados diferentes: sem evidência.", "fechamentos, corpo") { c -> val r = (c.cl[c.z] - c.cl[c.z - 10]) / c.atr; if (r * c.body() > 0) r / 3 else Double.NaN }
        s("Exaustão compradora", "Depois de 3 ou mais velas verdes: tamanho do pavio superior e da sequência. Sem a sequência: sem evidência.", "sequência, pavio superior") { c -> val r = c.run(); if (r < 3 || c.rng() <= 0) Double.NaN else -(c.up() / c.rng()) * r / 5 - 0.05 }
        s("Exaustão vendedora", "Depois de 3 ou mais velas vermelhas: tamanho do pavio inferior e da sequência. Sem a sequência: sem evidência.", "sequência, pavio inferior") { c -> val r = c.run(); if (r > -3 || c.rng() <= 0) Double.NaN else (c.dn() / c.rng()) * -r / 5 + 0.05 }
        s("Mudanças de estrutura", "Fechamento abaixo do último fundo com tendência de alta, ou acima do último topo com tendência de baixa.", "topos, fundos, médias") { c -> if (c.trend > 0 && c.cl[c.z] < c.ll(8, c.z - 1)) -1.0 else if (c.trend < 0 && c.cl[c.z] > c.hh(8, c.z - 1)) 1.0 else Double.NaN }
        s("Sequências direcionais", "Velas verdes menos vermelhas nas 8 últimas.", "cores das velas") { c -> var q = 0; for (k in c.z - 7..c.z) q += c.col(k); q / 8.0 }
        s("Corpos e pavios", "Corpo com sinal sobre a amplitude da última vela.", "corpo, amplitude") { c -> if (c.rng() > 0) c.body() / c.rng() else Double.NaN }
        s("Posição do fechamento", "Onde a vela fechou dentro da própria amplitude: -0,5 na mínima, +0,5 na máxima.", "fechamento, máxima, mínima") { c -> if (c.rng() > 0) (c.cl[c.z] - c.l[c.z]) / c.rng() - 0.5 else Double.NaN }
        s("Expansão de candles", "Vela com amplitude acima de 1,5 ATR: lado do corpo vezes o excesso. Vela comum: sem evidência.", "amplitude, ATR, corpo") { c -> val r = c.rng() / c.atr; if (r < 1.5) Double.NaN else sg(c.body()) * (r - 1) }
        s("Compressão de candles", "Bandas de 20 velas entre as 20% mais estreitas das últimas 60: lado do preço em relação à média. Sem compressão: sem evidência.", "desvio de 20, ATR") { c -> val q = c.squeeze; if (q > 0.2) Double.NaN else (c.cl[c.z] - c.sma(20)) / c.atr }
        s("Microtendências", "Inclinação da reta dos 6 últimos fechamentos, em ATR por vela.", "fechamentos") { c -> c.slope(6) / c.atr }
        s("Reversões", "Nova mínima de 10 velas seguida de fechamento acima da máxima anterior, ou o espelho.", "extremos, fechamento") { c -> if (c.l[c.z - 1] <= c.ll(10, c.z - 1) && c.cl[c.z] > c.h[c.z - 1]) 1.0 else if (c.h[c.z - 1] >= c.hh(10, c.z - 1) && c.cl[c.z] < c.l[c.z - 1]) -1.0 else Double.NaN }
        s("Contexto do price action", "Soma ponderada de estrutura (40%), microtendência (30%) e posição do fechamento (30%).", "estrutura, inclinação, fechamento") { c -> var q = 0.0; for (b in 0..2) { val e = c.z - 5 * b; q += sg(c.hh(5, e) - c.hh(5, e - 5)) + sg(c.ll(5, e) - c.ll(5, e - 5)) }
            0.4 * q / 6 + 0.3 * (c.slope(6) / c.atr).coerceIn(-1.0, 1.0) + 0.3 * (if (c.rng() > 0) (c.cl[c.z] - c.l[c.z]) / c.rng() - 0.5 else 0.0) * 2 }
        // ---------------- ANÁLISE TÉCNICA ----------------
        dept = 1
        s("RSI", "RSI de 14 velas, centrado em 50.", "fechamentos") { c -> (c.rsi(14) - 50) / 50 }
        s("MACD", "Histograma do MACD (12, 26, 9), em ATR.", "médias exponenciais") { c -> c.macdHist() / c.atr }
        s("Estocástico", "%K de 14 velas menos a sua média de 3.", "máximas, mínimas, fechamento") { c -> val k = c.stochK(); (k - (k + c.stochK(14, c.z - 1) + c.stochK(14, c.z - 2)) / 3) / 50 }
        s("Bollinger Bands", "Posição do fechamento dentro das bandas de 20 velas e 2 desvios: -0,5 na inferior, +0,5 na superior.", "média e desvio de 20") { c -> c.bbPct - 0.5 }
        s("ATR", "ATR de 5 contra ATR de 20, com o lado da última vela.", "amplitude verdadeira") { c -> sg(c.body()) * ln(c.atrN(5) / c.atrN(20)) }
        s("EMA", "Média exponencial de 9 menos a de 21, em ATR.", "médias exponenciais") { c -> (c.ema(9) - c.ema(21)) / c.atr }
        s("SMA", "Fechamento menos a média simples de 50, em ATR.", "média simples") { c -> (c.cl[c.z] - c.sma(50)) / c.atr / 3 }
        s("VWAP", "Fechamento menos o preço médio ponderado por volume das 30 velas, em ATR.", "preço típico, volume") { c -> var p = 0.0; var q = 0.0; for (k in c.z - 29..c.z) { p += (c.h[k] + c.l[k] + c.cl[k]) / 3 * c.v[k]; q += c.v[k] }; if (q > 0) (c.cl[c.z] - p / q) / c.atr else Double.NaN }
        s("ADX", "Diferença entre +DI e -DI, pesada pelo ADX. ADX abaixo de 15: sem evidência.", "movimento direcional") { c -> val d = c.dmi(); if (d[2] < 15) Double.NaN else (d[0] - d[1]) / 100 * d[2] / 25 }
        s("CCI", "CCI de 20 velas dividido por 200.", "preço típico") { c -> c.cci() / 200 }
        s("Williams %R", "Williams %R de 14 velas, centrado.", "máximas, mínimas") { c -> (c.stochK(14) - 50) / 50 }
        s("Momentum", "Fechamento menos o de 10 velas atrás, em ATR.", "fechamentos") { c -> (c.cl[c.z] - c.cl[c.z - 10]) / c.atr / 3 }
        s("ROC", "Taxa de variação de 5 velas contra a sua média das 5 anteriores, em ATR.", "fechamentos") { c -> ((c.cl[c.z] - c.cl[c.z - 5]) - (c.cl[c.z - 5] - c.cl[c.z - 10])) / c.atr / 3 }
        s("MFI", "Índice de fluxo de dinheiro de 14 velas, centrado em 50.", "preço típico, volume") { c -> (c.mfi() - 50) / 50 }
        s("OBV", "Variação do saldo de volume (OBV) em 10 velas, em volumes médios.", "fechamentos, volume") { c -> var q = 0.0; for (k in c.z - 9..c.z) q += sg(c.ret(k)) * c.v[k]; val m = c.meanV(20); if (m > 0) q / (10 * m) else Double.NaN }
        s("Parabolic SAR", "Distância do fechamento ao SAR (0,02 a 0,2), com o lado do SAR.", "máximas, mínimas") { c -> val p = c.psar(); (c.cl[c.z] - p[0]) / c.atr / 3 }
        s("Supertrend", "Distância do fechamento à linha do Supertrend (10, 3), com o lado.", "ATR, preço médio") { c -> val p = c.supertrend(); (c.cl[c.z] - p[0]) / c.atr / 3 }
        s("Ichimoku", "Tenkan (9) menos Kijun (26), e o preço contra o meio da nuvem (52), em ATR.", "máximas, mínimas") { c -> val t = (c.hh(9) + c.ll(9)) / 2; val k = (c.hh(26) + c.ll(26)) / 2; val b = (c.hh(52) + c.ll(52)) / 2; ((t - k) + 0.5 * (c.cl[c.z] - (((t + k) / 2 + b) / 2))) / c.atr / 2 }
        s("Keltner Channels", "Fechamento contra a média exponencial de 20, em 2 ATR.", "EMA 20, ATR") { c -> (c.cl[c.z] - c.ema(20)) / (2 * c.atr) }
        s("Donchian Channels", "Posição do fechamento no canal das 20 velas: -0,5 no fundo, +0,5 no topo.", "máxima e mínima de 20") { c -> val a = c.ll(20); val b = c.hh(20); if (b > a) (c.cl[c.z] - a) / (b - a) - 0.5 else Double.NaN }
        s("Volume Profile", "Fechamento contra a faixa de preço com mais volume das 60 velas (12 faixas), em ATR.", "preço típico, volume") { c -> (c.cl[c.z] - c.poc()) / c.atr / 2 }
        s("Divergências", "Preço faz novo extremo de 15 velas e o RSI não acompanha o extremo anterior. Sem divergência: sem evidência.", "extremos, RSI") { c -> var lo = c.z - 14; var hi = c.z - 14; for (k in c.z - 14 until c.z - 2) { if (c.l[k] < c.l[lo]) lo = k; if (c.h[k] > c.h[hi]) hi = k }
            if (c.l[c.z] < c.l[lo] && c.rsi(14) > c.rsi(14, lo) + 3) 1.0 else if (c.h[c.z] > c.h[hi] && c.rsi(14) < c.rsi(14, hi) - 3) -1.0 else Double.NaN }
        s("Confluência de indicadores", "Quantos de cinco indicadores de famílias diferentes (tendência, momentum, volume, volatilidade, canal) apontam o mesmo lado.", "EMA, RSI, OBV, bandas, Donchian") { c -> var ob = 0.0; for (k in c.z - 9..c.z) ob += sg(c.ret(k)) * c.v[k]; val a = c.ll(20); val b = c.hh(20)
            (sg(c.ema(9) - c.ema(21)) + sg(c.rsi(14) - 50) + sg(ob) + sg(c.bbPct - 0.5) + sg(if (b > a) (c.cl[c.z] - a) / (b - a) - 0.5 else 0.0)) / 5 }
        s("Regimes de volatilidade", "Largura das bandas contra as últimas 60, com o lado da inclinação de 10 velas.", "desvio de 20, inclinação") { c -> (c.squeeze - 0.5) * 2 * sg(c.slope(10)) }
        s("Contexto técnico combinado", "Tendência das médias (40%), histograma do MACD (30%) e RSI (30%).", "EMA, MACD, RSI") { c -> 0.4 * ((c.ema(9) - c.ema(21)) / c.atr).coerceIn(-1.0, 1.0) + 0.3 * (c.macdHist() / c.atr).coerceIn(-1.0, 1.0) + 0.3 * (c.rsi(14) - 50) / 50 }
        // ---------------- ESTATÍSTICA ----------------
        dept = 2
        s("Probabilidade condicional", "Frequência histórica da vela seguinte dado a cor da última vela e o tamanho do seu corpo.", "cor, corpo em ATR", cats = 9) { c -> val b = abs(c.body()) / c.atr; ((c.col() + 1) * 3 + (if (b > 1.0) 2 else if (b > 0.4) 1 else 0)).toDouble() }
        s("Distribuição de retornos", "Último retorno em desvios-padrão dos 60 retornos anteriores.", "retornos") { c -> var m = 0.0; for (k in c.z - 60 until c.z) m += c.ret(k); m /= 60; var s2 = 0.0; for (k in c.z - 60 until c.z) s2 += (c.ret(k) - m) * (c.ret(k) - m); val sd = sqrt(s2 / 60); if (sd > 0) (c.ret(c.z) - m) / sd else Double.NaN }
        s("Cadeias de Markov", "Frequência histórica da vela seguinte dado as cores das 3 últimas velas (27 estados).", "cores das 3 últimas velas", cats = 27) { c -> ((c.col() + 1) * 9 + (c.col(c.z - 1) + 1) * 3 + c.col(c.z - 2) + 1).toDouble() }
        s("Autocorrelação", "Autocorrelação de 1 vela dos 30 últimos retornos, com o lado do último retorno.", "retornos") { c -> var m = 0.0; for (k in c.z - 29..c.z) m += c.ret(k); m /= 30; var nu = 0.0; var de = 0.0; for (k in c.z - 29..c.z) { val d = c.ret(k) - m; de += d * d; if (k > c.z - 29) nu += d * (c.ret(k - 1) - m) }; if (de > 0) nu / de * sg(c.ret(c.z)) else Double.NaN }
        s("Regressão logística", "Modelo linear treinado sobre as 48 variáveis da vela.", "48 variáveis", kind = 1) { 0.0 }
        s("Modelo bayesiano", "Naive Bayes sobre 9 variáveis em faixas, com amortecimento da soma.", "9 variáveis em faixas", kind = 1) { 1.0 }
        s("Random Forest", "Floresta de árvores de decisão treinada sobre as 48 variáveis.", "48 variáveis", kind = 1) { 2.0 }
        s("Gradient Boosting", "Árvores em sequência sobre o gradiente, profundidade 4.", "48 variáveis", kind = 1) { 3.0 }
        s("Boosting regularizado", "Alternativa própria ao XGBoost: árvores em sequência mais profundas, passo menor e regularização maior.", "48 variáveis", kind = 1) { 4.0 }
        s("Séries temporais", "Autorregressão de ordem 2 ajustada nos 60 últimos retornos: retorno previsto, em ATR.", "retornos") { c -> var s11 = 0.0; var s22 = 0.0; var s12 = 0.0; var s1y = 0.0; var s2y = 0.0; for (k in c.z - 57..c.z) { val a = c.ret(k - 1); val b = c.ret(k - 2); val y = c.ret(k); s11 += a * a; s22 += b * b; s12 += a * b; s1y += a * y; s2y += b * y }
            val det = s11 * s22 - s12 * s12; if (abs(det) < 1e-12) Double.NaN else ((s1y * s22 - s2y * s12) / det * c.ret(c.z) + (s2y * s11 - s1y * s12) / det * c.ret(c.z - 1)) / c.atr }
        s("Análise de volatilidade", "Volatilidade realizada de 5 velas contra a de 30, com o lado da variação de 5 velas.", "retornos") { c -> var a = 0.0; var b = 0.0; for (k in c.z - 29..c.z) { b += c.ret(k) * c.ret(k); if (k > c.z - 5) a += c.ret(k) * c.ret(k) }; if (b > 0 && a > 0) ln(sqrt(a / 5) / sqrt(b / 30)) * sg(c.cl[c.z] - c.cl[c.z - 5]) else Double.NaN }
        s("Reversão à média", "Distância do fechamento à média de 20, em desvios-padrão, com o sinal invertido.", "média e desvio de 20") { c -> val sd = c.stdev(20); if (sd > 0) -(c.cl[c.z] - c.sma(20)) / sd / 2 else Double.NaN }
        s("Modelo de continuidade", "Comprimento da sequência de velas da mesma cor, com o lado.", "cores das velas") { c -> c.run() / 6.0 }
        s("Entropia de mercado", "Entropia das cores das 16 últimas velas: mercado ordenado opina no lado da variação; mercado desordenado, sem evidência.", "cores das velas") { c -> val f = DoubleArray(3); for (k in c.z - 15..c.z) f[c.col(k) + 1] += 1.0 / 16; var e = 0.0; for (p in f) if (p > 0) e -= p * ln(p); e /= ln(3.0); if (e > 0.9) Double.NaN else (1 - e) * sg(c.cl[c.z] - c.cl[c.z - 16]) }
        s("Análise de assimetria", "Assimetria dos 30 últimos retornos.", "retornos") { c -> var m = 0.0; for (k in c.z - 29..c.z) m += c.ret(k); m /= 30; var s2 = 0.0; var s3 = 0.0; for (k in c.z - 29..c.z) { val d = c.ret(k) - m; s2 += d * d; s3 += d * d * d }; val sd = sqrt(s2 / 30); if (sd > 0) (s3 / 30) / (sd * sd * sd) / 2 else Double.NaN }
        s("Distribuição de amplitude", "Posição da amplitude da última vela entre as 60 anteriores, com o lado do corpo.", "amplitudes") { c -> var b = 0; for (k in c.z - 60 until c.z) if (c.rng(k) < c.rng()) b++; (b / 60.0) * sg(c.body()) }
        s("Frequência de transições", "Frequência histórica da vela seguinte dado as cores das 2 últimas velas e o bloco de 4 horas (UTC).", "cores, hora", cats = 54) { c -> (((c.col() + 1) * 3 + c.col(c.z - 1) + 1) * 6 + ((c.time / 3_600_000) % 24 / 4).toInt()).toDouble() }
        s("Probabilidade de sequência", "Frequência histórica da vela seguinte dado o comprimento da sequência atual (de -5 a +5).", "sequência", cats = 11) { c -> (c.run().coerceIn(-5, 5) + 5).toDouble() }
        s("Modelagem de regimes", "Frequência histórica da vela seguinte dado tendência (3), volatilidade (3) e cor da última vela (3).", "médias, ATR, cor", cats = 27) { c -> ((c.trend + 1) * 9 + c.volReg * 3 + c.col() + 1).toDouble() }
        s("Mudanças estruturais", "Soma acumulada (CUSUM) dos 30 últimos retornos centrados: maior excursão, com o lado, em desvios.", "retornos") { c -> var m = 0.0; for (k in c.z - 29..c.z) m += c.ret(k); m /= 30; var s2 = 0.0; for (k in c.z - 29..c.z) s2 += (c.ret(k) - m) * (c.ret(k) - m); val sd = sqrt(s2 / 30); var cu = 0.0; var best = 0.0
            for (k in c.z - 29..c.z) { cu += c.ret(k) - m; if (abs(cu) > abs(best)) best = cu }; if (sd > 0) best / (sd * sqrt(30.0)) else Double.NaN }
        s("Ensemble de previsões", "Média das chances dos cinco modelos treinados.", "saídas dos 5 modelos", kind = 2) { 0.0 }
        s("Calibração de probabilidades", "Média dos cinco modelos encolhida para 50% na medida em que eles discordam entre si.", "saídas dos 5 modelos", kind = 2) { 1.0 }
        s("Detecção de anomalias", "Maior desvio (retorno, volume ou amplitude) contra as 60 velas anteriores, com o lado do retorno. Abaixo de 2 desvios: sem evidência.", "retorno, volume, amplitude") { c -> fun zs(x: (Int) -> Double): Double { var m = 0.0; for (k in c.z - 60 until c.z) m += x(k); m /= 60; var s2 = 0.0; for (k in c.z - 60 until c.z) s2 += (x(k) - m) * (x(k) - m); val sd = sqrt(s2 / 60); return if (sd > 0) (x(c.z) - m) / sd else 0.0 }
            val q = max(abs(zs { c.ret(it) }), max(zs { c.v[it] }, zs { c.rng(it) })); if (q < 2) Double.NaN else sg(c.ret(c.z)) * q / 4 }
        s("Validação estatística", "Estatística t da média dos 30 últimos retornos. Abaixo de 1 em módulo: sem evidência.", "retornos") { c -> var m = 0.0; for (k in c.z - 29..c.z) m += c.ret(k); m /= 30; var s2 = 0.0; for (k in c.z - 29..c.z) s2 += (c.ret(k) - m) * (c.ret(k) - m); val se = sqrt(s2 / 29 / 30); val t = if (se > 0) m / se else 0.0; if (abs(t) < 1) Double.NaN else t / 4 }
        s("Avaliação de incerteza", "Lado da média dos cinco modelos vezes a parcela deles que concorda com esse lado. Três a dois: sem evidência.", "saídas dos 5 modelos", kind = 2) { 2.0 }
        // ---------------- PADRÕES ----------------
        dept = 3
        fun small(c: Cx, k: Int) = abs(c.body(k)) <= 0.35 * c.rng(k)
        s("Engolfo de alta", "Vela verde cujo corpo cobre o corpo da vermelha anterior. Valor: tamanho do corpo em ATR.", "corpos das 2 últimas velas") { c -> if (c.body() > 0 && c.body(c.z - 1) < 0 && c.cl[c.z] >= c.o[c.z - 1] && c.o[c.z] <= c.cl[c.z - 1]) c.body() / c.atr else Double.NaN }
        s("Engolfo de baixa", "Vela vermelha cujo corpo cobre o corpo da verde anterior. Valor: tamanho do corpo em ATR.", "corpos das 2 últimas velas") { c -> if (c.body() < 0 && c.body(c.z - 1) > 0 && c.cl[c.z] <= c.o[c.z - 1] && c.o[c.z] >= c.cl[c.z - 1]) c.body() / c.atr else Double.NaN }
        s("Martelo", "Corpo pequeno no alto da vela e pavio inferior de pelo menos 55% da amplitude. Valor: amplitude em ATR.", "corpo, pavio inferior") { c -> if (c.rng() > 0 && small(c, c.z) && c.dn() >= 0.55 * c.rng()) c.rng() / c.atr else Double.NaN }
        s("Estrela cadente", "Corpo pequeno embaixo da vela e pavio superior de pelo menos 55% da amplitude. Valor: amplitude em ATR.", "corpo, pavio superior") { c -> if (c.rng() > 0 && small(c, c.z) && c.up() >= 0.55 * c.rng()) -c.rng() / c.atr else Double.NaN }
        s("Doji", "Corpo de até 10% da amplitude. Valor: de que lado da vela o corpo ficou.", "corpo, amplitude") { c -> if (c.rng() > 0 && abs(c.body()) <= 0.1 * c.rng()) (c.cl[c.z] - c.l[c.z]) / c.rng() - 0.5 else Double.NaN }
        s("Estrela da manhã", "Vermelha longa, vela pequena, verde que recupera mais da metade da primeira.", "3 últimas velas") { c -> if (c.body(c.z - 2) < -0.6 * c.atr && abs(c.body(c.z - 1)) < 0.3 * c.atr && c.body() > 0 && c.cl[c.z] > (c.o[c.z - 2] + c.cl[c.z - 2]) / 2) c.body() / c.atr else Double.NaN }
        s("Estrela da tarde", "Verde longa, vela pequena, vermelha que devolve mais da metade da primeira.", "3 últimas velas") { c -> if (c.body(c.z - 2) > 0.6 * c.atr && abs(c.body(c.z - 1)) < 0.3 * c.atr && c.body() < 0 && c.cl[c.z] < (c.o[c.z - 2] + c.cl[c.z - 2]) / 2) c.body() / c.atr else Double.NaN }
        s("Harami", "Corpo pequeno dentro do corpo da vela anterior, de cor oposta. Valor: lado da última vela.", "corpos das 2 últimas velas") { c -> val a = max(c.o[c.z - 1], c.cl[c.z - 1]); val b = min(c.o[c.z - 1], c.cl[c.z - 1]); if (c.body() * c.body(c.z - 1) < 0 && max(c.o[c.z], c.cl[c.z]) <= a && min(c.o[c.z], c.cl[c.z]) >= b && abs(c.body(c.z - 1)) > 0.5 * c.atr) sg(c.body()) else Double.NaN }
        s("Inside bar", "Máxima e mínima dentro da vela anterior. Valor: lado do corpo da vela anterior.", "máximas e mínimas") { c -> if (c.h[c.z] <= c.h[c.z - 1] && c.l[c.z] >= c.l[c.z - 1]) sg(c.body(c.z - 1)) * 0.5 + (if (c.rng(c.z - 1) > 0) c.body(c.z - 1) / c.rng(c.z - 1) else 0.0) * 0.5 else Double.NaN }
        s("Outside bar", "Máxima acima e mínima abaixo da vela anterior. Valor: corpo sobre a amplitude.", "máximas e mínimas") { c -> if (c.h[c.z] > c.h[c.z - 1] && c.l[c.z] < c.l[c.z - 1] && c.rng() > 0) c.body() / c.rng() else Double.NaN }
        s("Pin bar", "Corpo pequeno e um pavio de pelo menos dois terços da amplitude, furando o extremo das 5 velas anteriores.", "pavios, extremos") { c -> if (c.rng() <= 0 || !small(c, c.z)) Double.NaN else if (c.dn() >= 0.66 * c.rng() && c.l[c.z] < c.ll(5, c.z - 1)) 1.0 else if (c.up() >= 0.66 * c.rng() && c.h[c.z] > c.hh(5, c.z - 1)) -1.0 else Double.NaN }
        s("Marubozu", "Corpo de pelo menos 90% da amplitude, com amplitude acima de 0,8 ATR. Valor: corpo em ATR.", "corpo, amplitude") { c -> if (c.rng() > 0.8 * c.atr && abs(c.body()) >= 0.9 * c.rng()) c.body() / c.atr else Double.NaN }
        s("Tweezer top", "Duas máximas quase iguais (até 5% do ATR) no topo das 10 velas, a segunda vela vermelha.", "máximas") { c -> if (abs(c.h[c.z] - c.h[c.z - 1]) <= 0.05 * c.atr && c.h[c.z] >= c.hh(10) - 0.05 * c.atr && c.body() < 0) -1.0 else Double.NaN }
        s("Tweezer bottom", "Duas mínimas quase iguais (até 5% do ATR) no fundo das 10 velas, a segunda vela verde.", "mínimas") { c -> if (abs(c.l[c.z] - c.l[c.z - 1]) <= 0.05 * c.atr && c.l[c.z] <= c.ll(10) + 0.05 * c.atr && c.body() > 0) 1.0 else Double.NaN }
        s("Três soldados brancos", "Três verdes seguidas, cada uma fechando acima da anterior e no terço superior da própria vela.", "3 últimas velas") { c -> var ok = true; for (k in c.z - 2..c.z) if (!(c.body(k) > 0.2 * c.atr && c.cl[k] > c.cl[k - 1] && c.up(k) <= 0.33 * c.rng(k))) ok = false; if (ok) (c.cl[c.z] - c.o[c.z - 2]) / c.atr else Double.NaN }
        s("Três corvos negros", "Três vermelhas seguidas, cada uma fechando abaixo da anterior e no terço inferior da própria vela.", "3 últimas velas") { c -> var ok = true; for (k in c.z - 2..c.z) if (!(c.body(k) < -0.2 * c.atr && c.cl[k] < c.cl[k - 1] && c.dn(k) <= 0.33 * c.rng(k))) ok = false; if (ok) (c.cl[c.z] - c.o[c.z - 2]) / c.atr else Double.NaN }
        s("Três métodos de alta", "Verde longa, três velas pequenas dentro dela, nova verde que fecha acima da primeira.", "5 últimas velas") { c -> val f = c.z - 4; var ok = c.body(f) > 0.7 * c.atr && c.body() > 0 && c.cl[c.z] > c.cl[f]; for (k in f + 1 until c.z) if (!(c.h[k] <= c.h[f] && c.l[k] >= c.l[f] && abs(c.body(k)) < 0.5 * abs(c.body(f)))) ok = false; if (ok) 1.0 else Double.NaN }
        s("Três métodos de baixa", "Vermelha longa, três velas pequenas dentro dela, nova vermelha que fecha abaixo da primeira.", "5 últimas velas") { c -> val f = c.z - 4; var ok = c.body(f) < -0.7 * c.atr && c.body() < 0 && c.cl[c.z] < c.cl[f]; for (k in f + 1 until c.z) if (!(c.h[k] <= c.h[f] && c.l[k] >= c.l[f] && abs(c.body(k)) < 0.5 * abs(c.body(f)))) ok = false; if (ok) -1.0 else Double.NaN }
        s("Sequências de reversão", "Três ou mais velas de uma cor seguidas de uma vela da cor oposta. Valor: corpo da última sobre o da anterior.", "sequência, corpos") { c -> val r = c.run(c.z - 1); if (abs(r) < 3 || c.col() != -sg(r.toDouble()).toInt()) Double.NaN else sg(c.body()) * min(2.0, abs(c.body()) / max(abs(c.body(c.z - 1)), 0.05 * c.atr)) }
        s("Sequências de continuidade", "Três ou mais velas da mesma cor, a última fechando no quarto final da própria amplitude.", "sequência, fechamento") { c -> val r = c.run(); if (abs(r) < 3 || c.rng() <= 0) Double.NaN else if (r > 0 && c.up() <= 0.25 * c.rng()) r / 5.0 else if (r < 0 && c.dn() <= 0.25 * c.rng()) r / 5.0 else Double.NaN }
        s("Padrões de exaustão", "Quatro ou mais velas da mesma cor com os dois últimos corpos encolhendo.", "sequência, corpos") { c -> val r = c.run(); if (abs(r) < 4) Double.NaN else if (abs(c.body()) < abs(c.body(c.z - 1)) && abs(c.body(c.z - 1)) < abs(c.body(c.z - 2))) -sg(r.toDouble()) * abs(r) / 5 else Double.NaN }
        s("Padrões de compressão", "A menor amplitude das 7 últimas velas (NR7). Valor: lado da inclinação de 10 velas.", "amplitudes, inclinação") { c -> var ok = true; for (k in c.z - 6 until c.z) if (c.rng(k) <= c.rng()) ok = false; if (ok) (c.slope(10) / c.atr).coerceIn(-1.0, 1.0) else Double.NaN }
        s("Padrões de expansão", "A maior amplitude das 7 últimas velas. Valor: corpo sobre a amplitude.", "amplitudes, corpo") { c -> var ok = c.rng() > 0; for (k in c.z - 6 until c.z) if (c.rng(k) >= c.rng()) ok = false; if (ok) c.body() / c.rng() else Double.NaN }
        s("Padrões probabilísticos", "Frequência histórica da vela seguinte dado a forma da última vela (cor, pavios grandes ou não) e a cor da anterior: 36 formas.", "forma das 2 últimas velas", cats = 36) { c -> val r = c.rng(); val u = if (r > 0 && c.up() >= 0.4 * r) 1 else 0; val d = if (r > 0 && c.dn() >= 0.4 * r) 1 else 0; ((((c.col() + 1) * 2 + u) * 2 + d) * 3 + c.col(c.z - 1) + 1).toDouble() }
        s("Padrões combinados", "Frequência histórica da vela seguinte dado o padrão presente (14 tipos) e a tendência das médias (3).", "padrão, tendência", cats = 42) { c -> val p = when {
                c.body() > 0 && c.body(c.z - 1) < 0 && c.cl[c.z] >= c.o[c.z - 1] && c.o[c.z] <= c.cl[c.z - 1] -> 1; c.body() < 0 && c.body(c.z - 1) > 0 && c.cl[c.z] <= c.o[c.z - 1] && c.o[c.z] >= c.cl[c.z - 1] -> 2
                c.rng() > 0 && small(c, c.z) && c.dn() >= 0.55 * c.rng() -> 3; c.rng() > 0 && small(c, c.z) && c.up() >= 0.55 * c.rng() -> 4; c.rng() > 0 && abs(c.body()) <= 0.1 * c.rng() -> 5
                c.h[c.z] <= c.h[c.z - 1] && c.l[c.z] >= c.l[c.z - 1] -> 6; c.h[c.z] > c.h[c.z - 1] && c.l[c.z] < c.l[c.z - 1] -> 7
                c.rng() >= 1.8 * c.atr && abs(c.body()) >= 0.7 * c.rng() -> if (c.body() > 0) 8 else 9; abs(c.run()) >= 4 -> if (c.run() > 0) 10 else 11
                c.h[c.z] >= c.hh(20) && c.up() >= 0.5 * c.rng() -> 12; c.l[c.z] <= c.ll(20) && c.dn() >= 0.5 * c.rng() -> 13; else -> 0 }; (p * 3 + c.trend + 1).toDouble() }
        check(size == N) { "expected $N specialists, built $size" }
    }

    /** Readings of the specialists measured on the candles (kind 0); the trained and derived ones stay NaN here and are filled by [BoardPack]. */
    fun read(cx: Cx): DoubleArray = DoubleArray(N) { k -> val s = specs[k]; if (s.kind != 0) Double.NaN else runCatching { s.read(cx) }.getOrDefault(Double.NaN) }
    /** Slot of a trained (kind 1) or derived (kind 2) specialist. */
    fun slot(k: Int) = slots[k]
    private val slots by lazy { IntArray(N) { if (specs[it].kind == 0) -1 else specs[it].read(DUMMY).toInt() } }
    private val DUMMY by lazy { Cx(List(Cx.L + 1) { Candle(it * 60_000L, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 0.5) }, Cx.L) }
    /** The three derived readings from the five trained chances [p]. */
    fun derived(slot: Int, p: DoubleArray): Double { val m = p.average(); return when (slot) {
        0 -> m - 0.5
        1 -> { var v = 0.0; for (x in p) v += (x - m) * (x - m); (m - 0.5) * (1 - min(1.0, sqrt(v / p.size) / 0.05)) }
        else -> { val side = if (m >= 0.5) 1 else -1; val ag = p.count { (it - 0.5) * side > 0 }; if (ag <= 3) Double.NaN else side * (ag - 3) / 2.0 } } }
}

/** What a specialist's reading has meant: chance of a green next candle per volatility regime and bin of the reading. */
class SpecTable(val edges: DoubleArray, val p: Array<DoubleArray>, val n: IntArray) {
    fun bin(v: Double): Int { if (edges.isEmpty()) return v.toInt().coerceIn(0, n.size - 1); var b = 0; while (b < edges.size && v > edges[b]) b++; return b }
    companion object { const val MIN = 150 }
}

/** Everything trained for one asset and one expiry: the 100 tables, the five models, the fusion of the 100, the four department fusions and the calibration. */
class HorizonPack(val expiry: Int, val tables: List<SpecTable>, val models: List<NcModel>, val w: DoubleArray, val b: Double, val calA: Double, val calB: Double, val dynamic: Boolean,
                  val deptW: Array<DoubleArray>, val deptB: DoubleArray, val confMid: Double, val confHigh: Double, val confTop: Double, val confMax: Double = Double.MAX_VALUE) {
    /** Chance of green of each specialist from its reading [r] in volatility regime [vr]; NaN = no evidence (no reading, or a bin seen under [SpecTable.MIN] times). */
    /** Readings are compared in single precision, the precision the lab stored them in, so a reading on a bin edge falls on the same side here and there. */
    /** A trained model speaks with its own chance, unbinned: a table would average away its rare, most convinced calls, which are the ones that hit most. */
    fun probs(r: DoubleArray, vr: Int): DoubleArray = DoubleArray(Board.N) { k -> val v = r[k].toFloat().toDouble(); if (v.isNaN()) Double.NaN else if (Board.specs[k].kind == 1) (v + 0.5).coerceIn(0.02, 0.98) else { val t = tables[k]; val b = t.bin(v); if (t.n[b] < SpecTable.MIN) Double.NaN else t.p[vr][b] } }
    /** Log-odds of the fusion of the 100: correlated specialists share weight because the weights were fit together. [f] = optional recent-performance factors. */
    fun z(ps: DoubleArray, f: DoubleArray? = null): Double { var z = b; for (k in ps.indices) if (!ps[k].isNaN()) z += w[k] * (f?.get(k) ?: 1.0) * ncLogit(ps[k]); return z }
    fun deptZ(ps: DoubleArray, d: Int): Double { var z = deptB[d]; for (q in 0 until 25) { val p = ps[d * 25 + q]; if (!p.isNaN()) z += deptW[d][q] * ncLogit(p) }; return z }
    fun calibrated(z: Double) = ncSigmoid(calA * z + calB)
    fun text(): String = buildString { fun da(a: DoubleArray) = a.joinToString(",") { String.format(java.util.Locale.US, "%.5g", it) }
        append("K|$expiry|$b|$calA|$calB|$dynamic|$confMid|$confHigh|$confTop|$confMax\nW|${da(w)}\n"); for (d in 0..3) append("D|${deptB[d]}|${da(deptW[d])}\n")
        for (t in tables) append("E|${da(t.edges)}|${t.p.joinToString(";") { da(it) }}|${t.n.joinToString(",")}\n")
        for (m in models) append(NcPack("", "", listOf(m), NcLogit("", "", IntArray(0), DoubleArray(0), DoubleArray(0), DoubleArray(0), 0.0), DoubleArray(1), 0.0, 1.0, 0.0, false, 0.0, NcMagnitude(Array(NcMagnitude.CELLS) { DoubleArray(7) }), true).text().lineSequence().first { it.length > 2 && it[0] in "LTCB" && it[1] == '|' } + "\n") }
    companion object {
        private fun da(s: String) = if (s.isEmpty()) DoubleArray(0) else s.split(',').map { it.toDouble() }.toDoubleArray()
        fun parse(text: String): HorizonPack { var k = listOf<String>(); var w = DoubleArray(0); val dw = ArrayList<DoubleArray>(); val db = ArrayList<Double>(); val ts = ArrayList<SpecTable>(); val ml = StringBuilder("H|x|x|0|1|0|false|0|0|0\nS|0\n")
            for (ln in text.lineSequence()) { val p = ln.split('|'); when (p[0]) { "K" -> k = p; "W" -> w = da(p[1]); "D" -> { db += p[1].toDouble(); dw += da(p[2]) }
                "E" -> ts += SpecTable(da(p[1]), p[2].split(';').map { da(it) }.toTypedArray(), p[3].split(',').map { it.toInt() }.toIntArray()); "L", "T", "C", "B" -> ml.append(ln).append('\n') } }
            // NcPack.parse takes the last model line as the neutral model: a dummy line keeps the five real ones
            ml.append("L|x|x|0||||\n"); val ms = NcPack.parse(ml.toString()).models
            return HorizonPack(k[1].toInt(), ts, ms, w, k[2].toDouble(), k[3].toDouble(), k[4].toDouble(), k[5].toBoolean(), dw.toTypedArray(), db.toDoubleArray(), k[6].toDouble(), k[7].toDouble(), k[8].toDouble(), k.getOrNull(9)?.toDouble() ?: Double.MAX_VALUE) }
    }
}

/** One specialist's report on one forecast. [side] 0 = no evidence. [p] = its own chance of green, from its table. */
class SpecReport(val spec: Spec, val reading: Double, val side: Int, val p: Double, val cases: Int, val weight: Double, val micros: Long) {
    val conviction get() = if (side == 0) 0 else (min(1.0, abs(p - 0.5) / 0.08) * 100).toInt()
}
class DeptReport(val name: String, val active: Int, val up: Int, val down: Int, val p: Double, val side: Int, val score: Int, val divergence: Int)

/** The council's forecast for the candle that opens at [target], for one expiry. A forecast, never a confirmation. */
class BoardForecast(val symbol: String, val expiry: Int, val target: Long, val made: Long, val stage: NcStage, val raw: Double, val up: Double, val neutral: Double, val call: Int, val confidence: String,
                      val reports: List<SpecReport>, val depts: List<DeptReport>, val agreement: Int, val quality: Int, val deptSplit: Boolean, val regime: String, val volReg: Int, val trend: Int, val price: Double, val micros: Long) {
    val down get() = 1 - up
    /** The conclusion of the board: the side its fused chance favours. Always one of the two; a forecast never ends in "wait". */
    val side get() = if (up >= 0.5) 1 else -1
    /** How strong the conclusion is, 0..4 ([STRENGTH]): where its edge sits among the edges seen when the fusion was fitted (below the median, to the 85th, 95th and 99th percentile, above it). */
    val level get() = max(0, LEVELS.indexOf(confidence))
    val strength get() = STRENGTH[level]
    /** True when the calibrated chance of [side] also covers the payout in use ([call] = [side]); it grades the conclusion, it does not withhold it. */
    val pays get() = call != 0
    val callLabel get() = if (side > 0) "COMPRA" else "VENDA"
    val candleLabel get() = if (side > 0) "VERDE" else "VERMELHA"
    val active get() = reports.count { it.side != 0 }
    /** Specialists with evidence that point to [side], and departments whose own fusion does. */
    val inFavour get() = reports.count { it.side == side }
    val deptsInFavour get() = depts.count { it.side == side }
    companion object { val LEVELS = listOf("BAIXA", "MODERADA", "ALTA", "MUITO ALTA", "EXTREMA"); val STRENGTH = listOf("FRACA", "MÉDIA", "FORTE", "MUITO FORTE", "EXTREMA") }
}
class BoardSettled(val f: BoardForecast, val outcome: Int, val open: Double, val close: Double)

/** Rolling memory of one specialist on this device: calls and hits, in all and per volatility regime. */
class SpecMemory { var n = 0; var hits = 0; val rn = IntArray(3); val rh = IntArray(3); val last = ArrayDeque<Int>()
    fun restore(n: Int, hits: Int, rn: IntArray, rh: IntArray) { this.n = n; this.hits = hits; for (g in 0..2) { this.rn[g] = rn[g]; this.rh[g] = rh[g] } }
    fun add(hit: Boolean, reg: Int) { n++; rn[reg]++; if (hit) { hits++; rh[reg]++ }; last.addFirst(if (hit) 1 else 0); while (last.size > 30) last.removeLast() }
    /** Lower end of the 95% Wilson interval of the hit rate: small samples are pulled down. NaN under [MIN] calls. */
    val lower: Double get() { if (n < MIN) return Double.NaN; val p = hits.toDouble() / n; val z = 1.96; return (p + z * z / (2 * n) - z * sqrt(p * (1 - p) / n + z * z / (4.0 * n * n))) / (1 + z * z / n) }
    companion object { const val MIN = 30 } }

/**
 * Live council of one asset. Every update reads the 100 specialists once and fuses them for each expiry; the forecast in force when
 * a candle opens is frozen and settled when the candle of its expiry closes. Weights never change on the device: a trained pack
 * stays exactly as the lab tested it. Only the memories (hit counts and recent log loss) move.
 */
class BoardEngine(val symbol: String, val packs: List<HorizonPack>, private val neutral: NcLogit?, private val recent: Int = 300) {
    val memory = Array(Board.N) { SpecMemory() }
    private val loss = Array(Board.N) { ArrayDeque<Double>() }
    private val pending = arrayOfNulls<BoardForecast>(packs.size); private val frozen = Array(packs.size) { ArrayDeque<BoardForecast>() }; private var lastClosed = Long.MIN_VALUE
    val history = Array(packs.size) { ArrayDeque<BoardSettled>() }; val settled = IntArray(packs.size)
    private fun factor(k: Int, hp: HorizonPack): Double { if (!hp.dynamic || loss[k].size < 50) return 1.0; return (1 + 4 * (LN2 - loss[k].sum() / loss[k].size)).coerceIn(0.5, 1.5) }

    /** Readings of the 100 for candle [i]: measured ones from [cx], trained ones from the pack's models over [x], derived ones from those. */
    fun readings(cx: Cx, x: DoubleArray, hp: HorizonPack, base: DoubleArray = Board.read(cx)): DoubleArray { val r = base.copyOf(); val tp = DoubleArray(hp.models.size) { hp.models[it].p(x).toFloat().toDouble() }
        for (k in 0 until Board.N) { val s = Board.specs[k]; if (s.kind == 1) r[k] = tp[Board.slot(k)] - 0.5 else if (s.kind == 2) r[k] = Board.derived(Board.slot(k), tp) }; return r }

    fun forecast(c: List<Candle>, i: Int, elapsed: Double, target: Long, now: Long, stage: NcStage, h: Int, payout: Double, base: DoubleArray? = null): BoardForecast? {
        if (i < Cx.L) return null; val t0 = System.nanoTime(); val x = NcFeatures.of(c, i, elapsed) ?: return null; val cx = Cx(c, i, elapsed); if (!(cx.atr > 0)) return null
        val hp = packs[h]; val r = readings(cx, x, hp, base ?: Board.read(cx)); val ps = hp.probs(r, cx.volReg); val fs = DoubleArray(Board.N) { factor(it, hp) }; val z = hp.z(ps, fs); val per = (System.nanoTime() - t0) / 1000 / Board.N
        val dz = DoubleArray(4) { hp.deptZ(ps, it) }
        val reps = List(Board.N) { k -> val p = ps[k]; val t = hp.tables[k]; val cases = if (r[k].isNaN()) 0 else t.n[t.bin(r[k].toFloat().toDouble())]
            SpecReport(Board.specs[k], r[k], if (p.isNaN()) 0 else if (p > 0.5) 1 else if (p < 0.5) -1 else 0, if (p.isNaN()) 0.5 else p, cases, hp.w[k] * fs[k], per) }
        val raw = ncSigmoid(z); val up = hp.calibrated(z); val side = if (up >= 0.5) 1 else -1; val edge = abs(up - 0.5)
        val depts = (0..3).map { d -> val l = reps.subList(d * 25, d * 25 + 25); val pu = ncSigmoid(dz[d]); val u = l.count { it.side > 0 }; val dn = l.count { it.side < 0 }
            DeptReport(Board.DEPT[d], u + dn, u, dn, pu, if (pu >= 0.5) 1 else -1, (min(1.0, abs(pu - 0.5) / max(hp.confTop, 1e-6)) * 100).toInt(), if (u + dn == 0) 0 else 100 * min(u, dn) / (u + dn)) }
        val act = reps.count { it.side != 0 }; val agree = if (act == 0) 0 else 100 * reps.count { it.side == side } / act
        val conf = if (edge >= hp.confMax) "EXTREMA" else if (edge >= hp.confTop) "MUITO ALTA" else if (edge >= hp.confHigh) "ALTA" else if (edge >= hp.confMid) "MODERADA" else "BAIXA"
        // the side is always concluded; [call] repeats it only when the calibrated chance also pays the payout, with one point of margin
        val need = 1 / (1 + payout) + MARGIN; val call = if (max(up, 1 - up) >= need) side else 0
        val quality = (100 * (0.6 * min(1.0, edge / max(hp.confTop, 1e-6)) + 0.25 * agree / 100.0 + 0.15 * act / Board.N.toDouble())).toInt()
        val regime = (if (cx.trend > 0) "tendência de alta" else if (cx.trend < 0) "tendência de baixa" else if (cx.squeeze < 0.2) "consolidação" else "lateral") + " · volatilidade " + listOf("baixa", "normal", "alta")[cx.volReg] +
            (if (cx.squeeze < 0.2) " · compressão" else if (cx.squeeze > 0.8) " · expansão" else "")
        return BoardForecast(symbol, hp.expiry, target, now, stage, raw, up, if (neutral != null && h == 0) neutral.p(x) else Double.NaN, call, conf, reps, depts, agree, quality, depts.map { it.side }.distinct().size > 1, regime, cx.volReg, cx.trend, c[i].close, (System.nanoTime() - t0) / 1000)
    }

    /** Feed of the app: the candles, the last one forming unless [closed]. Returns the forecast of each expiry for the candle that opens next. */
    fun update(c: List<Candle>, closed: Boolean, now: Long, payout: Double): List<BoardForecast?> {
        val n = c.size; if (n < Cx.L + 2) return List(packs.size) { null }
        val lastDone = if (closed) n - 1 else n - 2
        if (c[lastDone].openTime > lastClosed) { val gap = lastClosed != Long.MIN_VALUE && c[lastDone].openTime - lastClosed != 60_000L
            if (gap) for (q in frozen) q.clear()
            if (lastClosed != Long.MIN_VALUE && !gap) settle(c, lastDone)
            lastClosed = c[lastDone].openTime
            for (h in packs.indices) { pending[h]?.takeIf { it.target == lastClosed + 60_000L }?.let { frozen[h].addLast(it) }; pending[h] = null } }
        val i = n - 1; val el = if (closed) 1.0 else ((now - c[i].openTime) / 60_000.0).coerceIn(0.02, 1.0)
        val stage = if (closed || el >= 55.0 / 60) NcStage.FINAL else if (el >= 0.5) NcStage.LIVE else NcStage.EARLY
        val base = runCatching { Board.read(Cx(c, i, el)) }.getOrNull() ?: return List(packs.size) { null }
        return packs.indices.map { h -> forecast(c, i, el, c[i].openTime + 60_000L, now, stage, h, payout, base)?.also { pending[h] = it } }
    }
    /** Candle [i] just closed: settle every frozen forecast whose expiry ends with it. Reference = the open of the forecast's target candle. */
    private fun settle(c: List<Candle>, i: Int) { val k = c[i]
        for (h in packs.indices) { val e = packs[h].expiry; val q = frozen[h]
            while (q.isNotEmpty() && q.first().target + (e - 1) * 60_000L < k.openTime) q.removeFirst()
            val f = q.firstOrNull() ?: continue; if (f.target + (e - 1) * 60_000L != k.openTime) continue; q.removeFirst()
            val j = i - (e - 1); if (j < 0 || c[j].openTime != f.target) continue; val open = c[j].open; val y = if (k.close > open) 1 else if (k.close < open) -1 else 0
            history[h].addFirst(BoardSettled(f, y, open, k.close)); while (history[h].size > 300) history[h].removeLast(); settled[h]++
            if (h == 0 && y != 0) for (r in f.reports) { if (r.side == 0) continue; memory[r.spec.id].add(r.side == y, f.volReg); val p = r.p.coerceIn(0.02, 0.98); val l = loss[r.spec.id]; l.addLast(-ln(if (y > 0) p else 1 - p)); while (l.size > recent) l.removeFirst() } } }
    /** The lab replays a period through this to reproduce the dynamic weights. */
    fun observe(ps: DoubleArray, up: Boolean) { for (k in ps.indices) { if (ps[k].isNaN()) continue; val p = ps[k].coerceIn(0.02, 0.98); loss[k].addLast(-ln(if (up) p else 1 - p)); while (loss[k].size > recent) loss[k].removeFirst() } }
    fun weightFactor(k: Int, h: Int) = factor(k, packs[h])
    companion object { val LN2 = ln(2.0)
        /** A recommendation needs the calibrated chance to beat the payout's break-even by this much. */
        const val MARGIN = 0.01 }
}

/**
 * Out-of-sample results of one expiry, written by the lab (`Backtest board`). Counts, not rates, so the app derives every number it shows.
 * [thr]: [minimum calibrated chance of the side, calls, wins, ties]. [bands]: one per strength level ([BoardForecast.LEVELS]) as [candles, hits].
 * [calib]: [mean predicted chance of green, realised share, candles]. [bench]: name to [direction accuracy, log loss or NaN, coverage].
 * [byHour] (6 blocks of 4 h UTC) and [byRegime]: [candles, hits, calls at 83% payout, wins].
 */
class BoardHz(val expiry: Int, val n: Int, val ties: Int, val hits: Int, val majority: Double, val persistence: Double, val brier: Double, val brierRef: Double, val logloss: Double, val loglossRef: Double, val ece: Double, val days: Double,
              val thr: List<DoubleArray>, val bands: List<DoubleArray>, val calib: List<DoubleArray>, val bench: List<Pair<String, DoubleArray>>, val byHour: List<DoubleArray>, val byRegime: List<Pair<String, DoubleArray>>,
              val specN: IntArray, val specHit: IntArray, val delay: List<DoubleArray>, val stages: List<DoubleArray>) {
    val acc get() = hits.toDouble() / max(1, n); val se get() = sqrt(acc * (1 - acc) / max(1, n))
    /** Calls, wins and ties of the test at the first threshold at or above [t]. */
    fun at(t: Double): DoubleArray = thr.firstOrNull { it[0] >= t - 1e-9 } ?: doubleArrayOf(t, 0.0, 0.0, 0.0)
}
interface BoardLabStats { val symbol: String; val train: String; val tables: String; val fusion: String; val test: String; val check: String; val hz: List<BoardHz>; val packs: List<HorizonPack>
    /** Specialist hits per volatility regime on the test, 1-minute expiry: [regime][specialist] calls and hits. */
    val regN: List<IntArray>; val regHit: List<IntArray> }
