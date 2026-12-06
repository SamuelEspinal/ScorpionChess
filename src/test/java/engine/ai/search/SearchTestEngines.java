package engine.ai.search;

/** Test-only access to deterministic search/cache comparisons without widening production constructors. */
public final class SearchTestEngines {
    private SearchTestEngines() {}
    public static IterativeSearch pawnCache(int capacity) {
        return new IterativeSearch(() -> 0L, 16384, true, true, true, capacity);
    }
}
