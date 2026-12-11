package engine.config;

/** Search policies, separate from positional weights and desktop resource limits. Rebuild/restart after edits. */
public final class SearchPolicyConfig {
    private SearchPolicyConfig() {}
    public static final int ASPIRATION_HALF_WINDOW = 25, ASPIRATION_MIN_DEPTH = 3;
    // Clock allocation: reserve up to 50 ms (at most 10% of remaining time), estimate 30 moves if absent.
    // Use 75% of increment in the soft quota; hard quota up to 3x soft, never beyond current usable time.
    public static final long CLOCK_OVERHEAD_MILLIS = 50;
    public static final int CLOCK_RESERVE_DIVISOR = 10, ESTIMATED_MOVES_LEFT = 30;
    public static final int INCREMENT_PERCENT = 75, HARD_TIME_MULTIPLIER = 3;
    // Below one minute, limit extra iteration time to 2x target; normal soft allocation stays unchanged.
    public static final long CLOCK_PRESSURE_MILLIS = 60_000;
    public static final int PRESSURE_HARD_TIME_MULTIPLIER = 2;
    // Experimental UseGuardedClock remains opt-in. Keep allocation and stopping thresholds explicit.
    public static final int GUARDED_MOVES_LEFT = 40, GUARDED_INCREMENT_PERCENT = 50, GUARDED_HARD_MULTIPLIER = 2;
    public static final boolean ADAPTIVE_CLOCK_ENABLED = false;
    public static final int FORECAST_MIN_DEPTH = 4, FORECAST_STABLE_SCORE_DELTA = 25;
    public static final double FORECAST_MIN_GROWTH = 1.5, FORECAST_MAX_GROWTH = 12;
    // Bounded non-capture checks at tactical leaves; compare independently of selective pruning.
    public static final boolean QUIET_CHECKS_ENABLED = false;
    public static final int QUIET_CHECK_PLIES = 2;
    // Follow recent quiet pawn attacks on queens through bounded evasions and checking continuations.
    public static final boolean THREAT_QUIESCENCE_ENABLED = true;
    public static final int THREAT_CONTEXT_PLIES = 4, QUEEN_EVASION_LIMIT = 2, THREAT_CHECK_LIMIT = 2;
    // Queen-led checking nets: permit up to three follow-up checks in the first six tactical plies.
    public static final int KING_EVASION_CHECK_PLIES = 6, KING_EVASION_MAX_REPLIES = 2;
    // LMR promoted after paired games and 5+3 validation; null move remains opt-in. Depths are in plies.
    public static final boolean NULL_MOVE_ENABLED = false, LMR_ENABLED = true;
    public static final boolean BITBOARDS_ENABLED = true;
    // Numeric full-state keys and matched-history score reuse; retention is a separate policy.
    public static final boolean SAFE_TT_ENABLED = false, RETAIN_TT_ENABLED = false;
    public static final int NULL_MIN_DEPTH = 4, NULL_REDUCTION = 2, NULL_MIN_NONPAWN_PIECES = 2;
    public static final int NULL_MIN_NONPAWN_MATERIAL = 1000, NULL_MAX_HALFMOVE_HORIZON = 90;
    public static final int LMR_MIN_DEPTH = 3, LMR_FIRST_REDUCED_MOVE = 5, LMR_REDUCTION = 1;
}
