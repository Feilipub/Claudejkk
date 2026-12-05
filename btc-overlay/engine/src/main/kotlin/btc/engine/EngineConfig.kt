package btc.engine

/** Signal quality grade from the Entry Confirmation Engine (best first). */
enum class Grade(val label: String) { A_PLUS("A+"), A("A"), B("B"), C("C") }

/**
 * Every tunable of the decision pipeline. Defaults are the production values chosen by the
 * 3.0 comparative backtest of 2026-12-03 (train 2025, validation 2026-H1, test 2026-07..12):
 * weighted consensus 45%, agreement 80%, grade A+, advisory exit, Candles group weight 0.
 * See `btc-overlay/docs/backtest-report.md` for how each was chosen and the out-of-sample result.
 * Changing production values = editing this file + re-running the backtest; the previous
 * values stay in git history (rollback). 2.0 values: threshold 0.85 of raw votes, grade A.
 */
data class EngineConfig(
    // --- consensus ---
    /** Weighted consensus share (0..1) required to enter/flip. Neutral votes count against both sides. */
    val threshold: Double = 0.45,
    /** Minimum agreement among the indicators that took a side (buy / (buy + sell)). */
    val agreeMin: Double = 0.80,
    /** Minimum consensus quality (0..100) to enter/flip. */
    val minQuality: Int = 0,
    /**
     * Group weights, applied to the mean of each group's correlation clusters; renormalised over groups with data.
     * Candles is 0: removing it improved the profit factor on both training and validation (its indicators
     * are still computed, shown, and used by the entry check "Candle").
     */
    val groupWeights: Map<Group, Double> = mapOf(
        Group.TENDENCIA to 0.15, Group.MOMENTUM to 0.15, Group.VOLUME to 0.10, Group.FLUXO to 0.10, Group.LIVRO to 0.10,
        Group.CANDLES to 0.0, Group.ESTRUTURA to 0.10, Group.VOLATILIDADE to 0.05, Group.REVERSAO to 0.07, Group.DERIVATIVOS to 0.10,
    ),
    /**
     * Order-book and futures indicators (open interest, liquidations, mark premium) have no public
     * 1-minute history, so they were never backtested. true = they vote live; false = shown only.
     */
    val useLiveOnly: Boolean = true,
    /** Indicators switched off by the backtest audit (still computed and shown, never counted). */
    val disabled: Set<String> = emptySet(),
    /** Lowest grade allowed to open/flip a position. */
    val minGrade: Grade = Grade.A_PLUS,
    /**
     * true = the virtual position is closed when SAIA DA OPERAÇÃO fires. false (validated default) =
     * the alert is advisory: shown on the panel, the user decides, the position is kept.
     */
    val exitEnabled: Boolean = false,

    // --- regime (calibrated on the training period) ---
    val adxLow: Double = 20.19,
    val adxStrong: Double = 31.15,
    val slopeStrong: Double = 1.306,
    val volHighPct: Double = 0.90,
    val unstableCrosses: Int = 5,

    // --- sideways ---
    val sidewaysScoreOn: Int = 50,
    val sidewaysThresholdBoost: Double = 0.05,

    // --- entry confirmation ---
    val stretchHardAtr: Double = 2.5,
    val stretchSoftAtr: Double = 1.8,
    val srProximityAtr: Double = 0.5,
    /** A 5-bar move larger than this (in ATR) in the entry direction = late entry. */
    val lateMoveAtr: Double = 1.5,
    /** Vote stability below this = momentary oscillation. */
    val minStability: Double = 0.5,

    // --- exit intelligence ---
    /** Level 1 (ATENÇÃO): risk at or above this. */
    val attentionRiskOn: Int = 50,
    /** Level 2 (SAIA DA OPERAÇÃO): risk at or above this. */
    val exitRiskOn: Int = 75,
    /** SAIA can fire again only after the risk fell back below this (the ATENÇÃO level). */
    val exitRiskRearm: Int = 50,
    val exitCooldownBars: Int = 3,

    // --- reversal intelligence ---
    val reversalScoreOn: Int = 50,

    // --- position management ---
    val stopAtr: Double = 1.5,
    val trailAtr: Double = 2.0,
    val trailActivateAtr: Double = 1.0,
    /** Round-trip cost in USD per 1 BTC (spread of the broker), used for simulated P&L. */
    val costUsd: Double = 6.4,

    // --- data quality ---
    /** No message for this long = stale data: signals are blocked. */
    val staleMs: Long = 5_000,

    /**
     * Calibrated confidence: out-of-sample (validation) win rate of trades by grade.
     * Filled from the backtest report; shown as historical hit rate, never as a probability promise.
     * Only A+ is calibrated (154 validation trades); the production configuration takes no other grade.
     */
    val gradeWinRate: Map<Grade, Double> = mapOf(Grade.A_PLUS to 0.481),
)
