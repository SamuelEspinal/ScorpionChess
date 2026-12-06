package engine.Player.ai;

public record SearchLimits(int maxDepth, long maxNodes, long maxMillis) {
    public SearchLimits {
        if (maxDepth < 1 || maxDepth > 64 || maxNodes < 1 || maxMillis < 1) {
            throw new IllegalArgumentException("Depth must be 1–64; node/time budgets must be positive");
        }
    }
}
