package engine.config;

/** Gameplay search budgets. Edit, rebuild and restart to apply changes. */
public final class SearchConfig {
    private SearchConfig() {}

    // PER-MOVE NODE BUDGET: maximum visited search nodes; must be positive.
    public static final long MAX_NODES_PER_MOVE = 100_000;

    // PER-MOVE TIME BUDGET: milliseconds (3_000 = 3 seconds); must be positive.
    // Cooperative checkpoints may overshoot during an in-flight engine operation.
    public static final long MAX_MILLIS_PER_MOVE = 3_000;

    // Maximum depth comes from Setup Game (1–64). Search stops when any limit is reached.
}
