package engine.ai.search;

public record SearchLimits(int maxDepth, long maxNodes, long maxMillis, long softMillis, boolean guardedClock) {
    public SearchLimits(int depth, long nodes, long hard, long soft) { this(depth, nodes, hard, soft, false); }
    public SearchLimits(int maxDepth, long maxNodes, long maxMillis) { this(maxDepth, maxNodes, maxMillis, maxMillis); }
    public SearchLimits {
        if (maxDepth < 1 || maxDepth > 64 || maxNodes < 1 || maxMillis < 1 || softMillis < 1 || softMillis > maxMillis) {
            throw new IllegalArgumentException("Depth must be 1–64; budgets positive, soft time <= hard time");
        }
    }
}
