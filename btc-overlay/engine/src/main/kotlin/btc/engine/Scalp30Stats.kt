package btc.engine

/**
 * What `Scalp30LabKt` chose and measured for the 30-second scalp desk on BTCUSDT. GENERATED from real 1-second data; do not edit by hand.
 * Orientations, weights and score thirds come from the selection period (2026-10-21 a 2026-11-12); the test numbers are from 2026-11-12 a 2026-12-04. Bars of 1 s, one call per 1-minute candle.
 */
object Scalp30Stats {
    const val generated = true
    val model: Scalp30Model? = Scalp30Model(
        mapOf("MOM1" to S30Stat(1, 2.4375, doubleArrayOf(15405.0, 0.52438, 19355.0, 0.50829)),
            "MOM3" to S30Stat(1, 3.2387, doubleArrayOf(19653.0, 0.53239, 25887.0, 0.50709)),
            "MOM5" to S30Stat(1, 4.0292, doubleArrayOf(21431.0, 0.54029, 28013.0, 0.50769)),
            "MOM10" to S30Stat(1, 3.4644, doubleArrayOf(24160.0, 0.53464, 30166.0, 0.50378)),
            "MOM15" to S30Stat(1, 3.2416, doubleArrayOf(25666.0, 0.53242, 31002.0, 0.50129)),
            "MOM30" to S30Stat(1, 3.0208, doubleArrayOf(27625.0, 0.53021, 31734.0, 0.50054)),
            "MOM60" to S30Stat(1, 1.7631, doubleArrayOf(28870.0, 0.51763, 31981.0, 0.50852)),
            "MOM120" to S30Stat(1, 0.0000, doubleArrayOf(29495.0, 0.50303, 32043.0, 0.49505)),
            "MOM300" to S30Stat(-1, 0.0000, doubleArrayOf(29746.0, 0.50158, 32063.0, 0.51043)),
            "FLOW5" to S30Stat(1, 2.7762, doubleArrayOf(29771.0, 0.52776, 32047.0, 0.50888)),
            "FLOW10" to S30Stat(1, 2.9489, doubleArrayOf(29808.0, 0.52949, 32076.0, 0.50904)),
            "FLOW15" to S30Stat(1, 2.6637, doubleArrayOf(29808.0, 0.52664, 32077.0, 0.50538)),
            "FLOW30" to S30Stat(1, 2.3987, doubleArrayOf(29808.0, 0.52399, 32078.0, 0.50009)),
            "FLOW60" to S30Stat(1, 1.2480, doubleArrayOf(29808.0, 0.51248, 32078.0, 0.50109)),
            "FLOW120" to S30Stat(1, 0.9662, doubleArrayOf(29808.0, 0.50966, 32078.0, 0.49115)),
            "FLOW300" to S30Stat(1, 0.0000, doubleArrayOf(29808.0, 0.50050, 32078.0, 0.49127)),
            "ACC5" to S30Stat(1, 1.3435, doubleArrayOf(26722.0, 0.51343, 31006.0, 0.50574)),
            "ACC15" to S30Stat(1, 1.2636, doubleArrayOf(28687.0, 0.51264, 31916.0, 0.50116)),
            "ACC30" to S30Stat(1, 1.1534, doubleArrayOf(29347.0, 0.51153, 32049.0, 0.49521)),
            "VOL10" to S30Stat(1, 3.6888, doubleArrayOf(3226.0, 0.53689, 3255.0, 0.49862)),
            "VOL30" to S30Stat(1, 0.0000, doubleArrayOf(2805.0, 0.51586, 2844.0, 0.48312)),
            "ABS10" to S30Stat(1, 1.1816, doubleArrayOf(8040.0, 0.51182, 5710.0, 0.50578)),
            "ABS30" to S30Stat(1, 0.0000, doubleArrayOf(5035.0, 0.50745, 4361.0, 0.49484)),
            "RNG60" to S30Stat(1, 2.4978, doubleArrayOf(29786.0, 0.52498, 32073.0, 0.50924)),
            "RNG300" to S30Stat(1, 0.0000, doubleArrayOf(29807.0, 0.50260, 32077.0, 0.49194)),
            "VWAP60" to S30Stat(1, 2.9153, doubleArrayOf(29808.0, 0.52915, 32078.0, 0.50782)),
            "VWAP300" to S30Stat(1, 0.0000, doubleArrayOf(29808.0, 0.50446, 32078.0, 0.49448)),
            "BODY" to S30Stat(1, 1.7631, doubleArrayOf(28870.0, 0.51763, 31981.0, 0.50852)),
            "WICK" to S30Stat(1, 2.8825, doubleArrayOf(24649.0, 0.52882, 29908.0, 0.50191)),
            "SEQ3" to S30Stat(1, 0.0000, doubleArrayOf(7357.0, 0.50102, 8048.0, 0.49155)),
            "ENG" to S30Stat(1, 0.0000, doubleArrayOf(6486.0, 0.50617, 7616.0, 0.51484)),
            "LAST10" to S30Stat(1, 3.1628, doubleArrayOf(11066.0, 0.53163, 15037.0, 0.49751)),
            "SPIKE" to S30Stat(1, 0.0000, doubleArrayOf(1022.0, 0.51566, 645.0, 0.48372))),
        15.659120, 30.975657, "2026-11-12 a 2026-12-04", "2026-10-21 a 2026-11-12", 6.4000, 2,
        listOf(doubleArrayOf(9874.0, 0.51418, 0.3004, 10693.0, 0.50089, -0.4280), doubleArrayOf(9850.0, 0.53513, 0.9973, 10303.0, 0.50616, 1.1535), doubleArrayOf(10084.0, 0.56287, 2.3321, 11082.0, 0.51354, 1.5629)),
        doubleArrayOf(29808.0, 0.53757, 1.2099, 32078.0, 0.50695, 0.7667),
        mapOf(0 to doubleArrayOf(0.51619, 1.4038), 1 to doubleArrayOf(0.50896, 0.8990), 2 to doubleArrayOf(0.50695, 0.7667), 3 to doubleArrayOf(0.50512, 0.7144), 4 to doubleArrayOf(0.50508, 0.8012), 5 to doubleArrayOf(0.50657, 0.8291), 6 to doubleArrayOf(0.50526, 0.7712)),
        27.6762, doubleArrayOf(0.50262, 0.8091),
        "23 de 33 especialistas mostraram vantagem no período de escolha e pesam na decisão. No teste, entrando 2 s depois do sinal e saindo 30 s depois, a mesa acertou 50.70% (± 0.28%) de 32078 sinais e ganhou em média +0.77 (± 0.25) por unidade antes do custo. O custo de ida e volta considerado é 6.40: depois dele o resultado médio é -5.63 por operação. A direção tem uma vantagem pequena e real, mas ela NÃO paga o custo: operar todo candle perde dinheiro. O preço anda em média 27.68 em 30 segundos.", 1, 30)
}
