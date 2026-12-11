package engine.ai.search;

public record SearchLimits(int maxDepth, long maxNodes, long maxMillis, long softMillis, boolean guardedClock,
                           ClockContext clockContext, long elapsedBeforeSearchNanos) {
    public record ClockContext(long remainingMillis, long incrementMillis, int movesToGo, boolean adaptive) {
        public ClockContext {
            if (remainingMillis < 0 || incrementMillis < 0 || movesToGo < 0) throw new IllegalArgumentException("Negative clock context");
        }
    }
    public SearchLimits(int depth, long nodes, long hard, long soft, boolean guarded, ClockContext context) {
        this(depth, nodes, hard, soft, guarded, context, 0);
    }
    public SearchLimits(int depth, long nodes, long hard, long soft, boolean guarded) { this(depth, nodes, hard, soft, guarded, null); }
    public SearchLimits(int depth, long nodes, long hard, long soft) { this(depth, nodes, hard, soft, false); }
    public SearchLimits(int maxDepth, long maxNodes, long maxMillis) { this(maxDepth, maxNodes, maxMillis, maxMillis); }
    public SearchLimits afterElapsedNanos(long nanos) {
        if (nanos == 0) return this;
        return new SearchLimits(maxDepth, maxNodes, maxMillis, softMillis, guardedClock, clockContext, nanos);
    }
    public long remainingHardNanos() { return remaining(maxMillis); }
    public long remainingSoftNanos() { return remaining(softMillis); }
    private long remaining(long millis) {
        return millis == Long.MAX_VALUE ? Long.MAX_VALUE
                : Math.max(0, java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(millis) - elapsedBeforeSearchNanos);
    }
    public SearchLimits {
        if (maxDepth < 1 || maxDepth > 64 || maxNodes < 1 || maxMillis < 1 || softMillis < 1 || softMillis > maxMillis || elapsedBeforeSearchNanos < 0) {
            throw new IllegalArgumentException("Depth must be 1–64; budgets positive, soft <= hard, elapsed nonnegative");
        }
    }
}
