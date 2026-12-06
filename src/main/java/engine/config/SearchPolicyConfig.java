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
}
