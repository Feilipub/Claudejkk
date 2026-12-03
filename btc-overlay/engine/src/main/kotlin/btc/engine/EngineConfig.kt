package btc.engine

/** Signal quality grade from the Entry Confirmation Engine (best first). */
enum class Grade(val label: String) { A_PLUS("A+"), A("A"), B("B"), C("C") }

/**
 * Every tunable of the decision pipeline. Production values validated 2026-12-03
 * (train 2025, validation 2026-H1, test 2026-07..12); v1 values: threshold 0.80, no grade/exit.
 * Defaults are the validated production values;
 * see `btc-overlay/docs/backtest-report.md` for how each was chosen (train/validation split)
 * and the out-of-sample result. Changing production values = editing this file + re-running
 * the backtest; the previous values stay in git history (rollback).
 */
data class EngineConfig(
    // --- consensus ---
    /** Share of votes (raw) and of group weight (weighted) required to enter/flip. */
    val threshold: Double = 0.85,
    /** Group weights (sum 1.0), applied as the mean vote inside each group. */
    val groupWeights: Map<Group, Double> = mapOf(
        Group.MEDIAS to 0.15, Group.OSCILADORES to 0.15, Group.MOMENTUM to 0.15, Group.TENDENCIA to 0.20,
        Group.CANAIS to 0.10, Group.VOLUME to 0.15, Group.VELAS to 0.10,
    ),
    /** Lowest grade allowed to open/flip a position. */
    val minGrade: Grade = Grade.A,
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

    // --- exit intelligence ---
    val exitRiskOn: Int = 75,
    val exitRiskRearm: Int = 60,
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
     */
    val gradeWinRate: Map<Grade, Double> = mapOf(Grade.A_PLUS to 0.278, Grade.A to 0.315, Grade.B to 0.335, Grade.C to 0.330),
)
