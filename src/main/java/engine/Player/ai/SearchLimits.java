package engine.Player.ai;

public record SearchLimits(int maxDepth, long maxNodes, long maxMillis, long softMillis) {
    public SearchLimits(int maxDepth, long maxNodes, long maxMillis) { this(maxDepth, maxNodes, maxMillis, maxMillis); }
    public SearchLimits {
        if (maxDepth < 1 || maxDepth > 64 || maxNodes < 1 || maxMillis < 1 || softMillis < 1 || softMillis > maxMillis) {
            throw new IllegalArgumentException("Depth must be 1–64; budgets positive, soft time <= hard time");
        }
    }
}
