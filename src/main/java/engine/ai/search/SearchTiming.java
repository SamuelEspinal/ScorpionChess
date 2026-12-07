package engine.ai.search;

import java.util.List;

/** Monotonic engine-local timings; GC deltas are process-wide, not attributed exclusively to search. */
public record SearchTiming(long preparationNanos, long abandonedNanos, long forecastNanos,
                           long softMillis, long hardMillis, long gcMillis, List<Iteration> iterations) {
    public record Iteration(int depth, long nanos, long nodes, boolean completed) {}
    public SearchTiming { iterations = List.copyOf(iterations); }
    static SearchTiming empty() { return new SearchTiming(0, 0, 0, 0, 0, 0, List.of()); }
}
