package btc.engine

/**
 * What `Scalp30LabKt` chose and measured for the 30-second scalp desk on BTCUSDT. GENERATED from real 1-second data; do not edit by hand.
 * Orientations, weights and score thirds come from the selection period (2026-10-21 a 2026-11-12); the test numbers are from 2026-11-12 a 2026-12-04. Bars of 5 s, one call per 5-minute candle.
 */
object ScalpM5Stats {
    const val generated = true
    val model: Scalp30Model? = Scalp30Model(
        mapOf("MOM1" to S30Stat(1, 0.0000, doubleArrayOf(4529.0, 0.50541, 5567.0, 0.49793)),
            "MOM3" to S30Stat(1, 0.0000, doubleArrayOf(5438.0, 0.50386, 6222.0, 0.49518)),
            "MOM5" to S30Stat(-1, 0.0000, doubleArrayOf(5792.0, 0.50017, 6358.0, 0.50472)),
            "MOM10" to S30Stat(-1, 0.0000, doubleArrayOf(6128.0, 0.50375, 6437.0, 0.50629)),
            "MOM15" to S30Stat(-1, 0.0000, doubleArrayOf(6268.0, 0.50830, 6447.0, 0.50271)),
            "MOM30" to S30Stat(-1, 1.4125, doubleArrayOf(6407.0, 0.51413, 6467.0, 0.50039)),
            "MOM60" to S30Stat(-1, 0.0000, doubleArrayOf(6442.0, 0.51118, 6470.0, 0.51530)),
            "MOM120" to S30Stat(-1, 1.3852, doubleArrayOf(6461.0, 0.51385, 6472.0, 0.51777)),
            "MOM300" to S30Stat(-1, 2.0830, doubleArrayOf(6457.0, 0.52083, 6468.0, 0.52134)),
            "FLOW5" to S30Stat(1, 0.0000, doubleArrayOf(6463.0, 0.50255, 6473.0, 0.49297)),
            "FLOW10" to S30Stat(-1, 0.0000, doubleArrayOf(6463.0, 0.50379, 6473.0, 0.51614)),
            "FLOW15" to S30Stat(1, 0.0000, doubleArrayOf(6463.0, 0.50425, 6473.0, 0.47567)),
            "FLOW30" to S30Stat(1, 0.0000, doubleArrayOf(6463.0, 0.50209, 6473.0, 0.47721)),
            "FLOW60" to S30Stat(-1, 0.0000, doubleArrayOf(6463.0, 0.50487, 6473.0, 0.51707)),
            "FLOW120" to S30Stat(-1, 0.0000, doubleArrayOf(6463.0, 0.50952, 6473.0, 0.51985)),
            "FLOW300" to S30Stat(-1, 0.0000, doubleArrayOf(6463.0, 0.51060, 6473.0, 0.52032)),
            "ACC5" to S30Stat(-1, 0.0000, doubleArrayOf(6294.0, 0.50238, 6457.0, 0.49744)),
            "ACC15" to S30Stat(-1, 0.0000, doubleArrayOf(6432.0, 0.50342, 6471.0, 0.50100)),
            "ACC30" to S30Stat(-1, 1.3087, doubleArrayOf(6457.0, 0.51309, 6473.0, 0.50209)),
            "VOL10" to S30Stat(-1, 0.0000, doubleArrayOf(575.0, 0.52000, 550.0, 0.49455)),
            "VOL30" to S30Stat(-1, 0.0000, doubleArrayOf(481.0, 0.56757, 482.0, 0.49170)),
            "ABS10" to S30Stat(1, 0.0000, doubleArrayOf(984.0, 0.51220, 825.0, 0.45455)),
            "ABS30" to S30Stat(-1, 0.0000, doubleArrayOf(661.0, 0.50227, 627.0, 0.58533)),
            "RNG60" to S30Stat(-1, 1.4312, doubleArrayOf(6463.0, 0.51431, 6473.0, 0.50687)),
            "RNG300" to S30Stat(-1, 1.5550, doubleArrayOf(6463.0, 0.51555, 6473.0, 0.52140)),
            "VWAP60" to S30Stat(-1, 1.3384, doubleArrayOf(6463.0, 0.51338, 6473.0, 0.50286)),
            "VWAP300" to S30Stat(-1, 1.9418, doubleArrayOf(6463.0, 0.51942, 6473.0, 0.52001)),
            "BODY" to S30Stat(-1, 0.0000, doubleArrayOf(6442.0, 0.51118, 6470.0, 0.51530)),
            "WICK" to S30Stat(-1, 0.0000, doubleArrayOf(6087.0, 0.50583, 6343.0, 0.51143)),
            "SEQ3" to S30Stat(-1, 2.6627, doubleArrayOf(1521.0, 0.52663, 1428.0, 0.57213)),
            "ENG" to S30Stat(-1, 0.0000, doubleArrayOf(1605.0, 0.51028, 1653.0, 0.48820)),
            "LAST10" to S30Stat(1, 0.0000, doubleArrayOf(3014.0, 0.50066, 3281.0, 0.50991)),
            "SPIKE" to S30Stat(-1, 0.0000, doubleArrayOf(125.0, 0.52000, 62.0, 0.58065))),
        5.672524, 9.838545, "2026-11-12 a 2026-12-04", "2026-10-21 a 2026-11-12", 6.4000, 1,
        listOf(doubleArrayOf(2130.0, 0.50610, -0.1845, 2173.0, 0.51127, 1.7013), doubleArrayOf(1624.0, 0.53695, 4.7710, 1714.0, 0.52100, 4.7104), doubleArrayOf(2709.0, 0.52159, 0.5711, 2586.0, 0.52436, -2.9802)),
        doubleArrayOf(6463.0, 0.52035, 1.3778, 6473.0, 0.51908, 0.6282),
        mapOf(0 to doubleArrayOf(0.51977, 1.1405), 1 to doubleArrayOf(0.51908, 0.6282), 2 to doubleArrayOf(0.51700, 1.0285), 3 to doubleArrayOf(0.51244, 1.0766), 4 to doubleArrayOf(0.51499, 1.4200), 5 to doubleArrayOf(0.51868, 1.7298), 6 to doubleArrayOf(0.51521, 2.0552)),
        87.4859, doubleArrayOf(0.47852, -2.0294),
        "9 de 33 especialistas mostraram vantagem no período de escolha e pesam na decisão. No teste, entrando 5 s depois do sinal e saindo 300 s depois, a mesa acertou 51.91% (± 0.62%) de 6473 sinais e ganhou em média +0.63 (± 1.76) por unidade antes do custo. O custo de ida e volta considerado é 6.40: depois dele o resultado médio é -5.77 por operação. O acerto fica um pouco acima da metade, mas o ganho médio não se distingue de zero e NÃO paga o custo: operar todo candle perde dinheiro. O preço anda em média 87.49 em 300 segundos.", 5, 300)
}
