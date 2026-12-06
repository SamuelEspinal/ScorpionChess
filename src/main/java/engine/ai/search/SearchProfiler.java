package engine.ai.search;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Opt-in, single-search exclusive timing at instrumented subsystem boundaries. */
public final class SearchProfiler {
    public enum Metric { TERMINAL, EVALUATION, MOVE_VALIDATION, SEE, ORDERING, CACHE }
    public record Sample(long calls, long nanos) {}
    private final long[] calls = new long[Metric.values().length], nanos = new long[calls.length];
    private final LongSupplier clock;
    private long accounted;

    SearchProfiler() { this(System::nanoTime); }
    SearchProfiler(LongSupplier clock) { this.clock = clock; }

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
