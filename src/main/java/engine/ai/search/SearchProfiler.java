package engine.ai.search;

import java.util.EnumMap;
import java.util.Map;
import java.util.HashMap;
import engine.board.CoordinateMoveCodec;
import engine.board.Move;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Opt-in, single-search exclusive timing at instrumented subsystem boundaries. */
public final class SearchProfiler {
    public enum Metric { TERMINAL, EVALUATION, MOVE_VALIDATION, SEE, ORDERING, CACHE,
        CACHE_MISS, CACHE_HISTORY_REJECT, CACHE_CLOCK_REJECT, CACHE_DEPTH_REJECT, CACHE_WINDOW_REJECT,
        CACHE_LINE_REJECT, CACHE_CUTOFF, CACHE_MOVE_HINT }
    public record Sample(long calls, long nanos) {}
    private final long[] calls = new long[Metric.values().length], nanos = new long[calls.length];
    private final LongSupplier clock;
    private long accounted;
    private final Map<Integer, Map<String, Long>> rootNodes = new HashMap<>();

    SearchProfiler() { this(System::nanoTime); }
    SearchProfiler(LongSupplier clock) { this.clock = clock; }

    // Event counters have no duration and do not alter exclusive subsystem timings.
    void count(Metric metric) { calls[metric.ordinal()]++; }

    void root(int depth, Move move, long nodes) {
        rootNodes.computeIfAbsent(depth, ignored -> new HashMap<>()).merge(CoordinateMoveCodec.encode(move), nodes, Long::sum);
    }
    void rootCoordinate(int depth, String move, long nodes) {
        rootNodes.computeIfAbsent(depth, ignored -> new HashMap<>()).merge(move, nodes, Long::sum);
    }
    Map<Integer, Map<String, Long>> rootSnapshot() {
        Map<Integer, Map<String, Long>> result = new HashMap<>();
        rootNodes.forEach((depth, nodes) -> result.put(depth, Map.copyOf(nodes)));
        return Map.copyOf(result);
    }

    <T> T measure(Metric metric, Supplier<T> action) {
        long start = clock.getAsLong(), childrenBefore = accounted;
        calls[metric.ordinal()]++;
        try { return action.get(); }
        finally {
            long exclusive = clock.getAsLong() - start - (accounted - childrenBefore);
            nanos[metric.ordinal()] += exclusive;
            accounted += exclusive;
        }
    }

    Map<Metric, Sample> snapshot() {
        Map<Metric, Sample> result = new EnumMap<>(Metric.class);
        for (Metric metric : Metric.values()) result.put(metric, new Sample(calls[metric.ordinal()], nanos[metric.ordinal()]));
        return Map.copyOf(result);
    }
}
