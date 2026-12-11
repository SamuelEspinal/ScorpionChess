package engine.ai.search;

import java.util.List;

/** Monotonic timings including supplied pre-search preparation; GC deltas are process-wide. */
public record SearchTiming(long preparationNanos, long abandonedNanos, long forecastNanos,
                           long softMillis, long hardMillis, long gcMillis, List<Iteration> iterations) {
    public record Iteration(int depth, long nanos, long nodes, boolean completed) {}
    public SearchTiming { iterations = List.copyOf(iterations); }
    static SearchTiming empty() { return new SearchTiming(0, 0, 0, 0, 0, 0, List.of()); }
}
