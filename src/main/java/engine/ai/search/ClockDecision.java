package engine.ai.search;

/** Opt-in iteration launch decision; never shortens an iteration or changes search rules. */
final class ClockDecision {
    private ClockDecision() {}
    static boolean bank(SearchLimits limits, int depth, int stableIterations, boolean checked, int score,
                        long elapsed, long forecast) {
        var context = limits.clockContext();
        if (context == null || !context.adaptive() || depth < 6 || stableIterations < 2 || checked
                || Math.abs((long) score) >= engine.config.EvaluationConfig.MATE_SCORE) return false;
        long hard = limits.remainingHardNanos();
        // Forecast against the hard deadline, not the soft target: protect useful completed depth.
        return DepthForecast.exceeds(elapsed, forecast, hard);
    }
}
