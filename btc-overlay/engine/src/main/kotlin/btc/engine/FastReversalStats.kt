package btc.engine

/**
 * The fast-reversal rule `FastReversalLabKt` chose and what it measured on BTCUSDT 1-second data. GENERATED; do not edit by hand.
 * Report: docs/fast-reversal-lab.md.
 */
object FastReversalStats {
    const val generated = true
    val model: RevModel? = RevModel(RevRule(120, 10, 5.0, false), "2026-11-12 a 2026-12-04", "2026-10-21 a 2026-11-12", 144, 6.40,
        mapOf(15 to doubleArrayOf(0.61972, 3.2633), 30 to doubleArrayOf(0.60417, 5.6953), 60 to doubleArrayOf(0.59028, 7.6860), 120 to doubleArrayOf(0.54861, 7.8111)), doubleArrayOf(3.7003, 32.0),
        "Regra escolhida: depois de 2 min andando para um lado, o preço devolve em 10 s pelo menos 5× o movimento normal desse tempo. No teste foram 144 alertas (6.4 por dia). 60 s depois do alerta o preço estava mais longe na direção da reversão em 59.0% das vezes, com movimento médio de +7.69 (± 6.82). Em média a reversão NÃO continuou de forma mensurável depois do alerta: ele avisa que o preço está voltando rápido agora, não prevê o que vem depois. O alerta chega em média 32 s antes do fechamento do candle de 1 minuto; nesse fechamento o preço estava em média +3.70 (± 4.95) na direção da reversão em relação ao preço do alerta.")
}
