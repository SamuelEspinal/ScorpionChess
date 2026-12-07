package engine.ai.search;

import java.util.List;

/** Conservative cost forecast, used only after stable completed iterations in opt-in clock play. */
final class DepthForecast {
    private DepthForecast() {}
    static long next(List<SearchTiming.Iteration> iterations) {
        int size = iterations.size();
        if (size < 3) return 0;
        long last = Math.max(1, iterations.get(size - 1).nanos());
        long prior = Math.max(1, iterations.get(size - 2).nanos());
        double growth = Math.max(1.5, Math.min(12, (double) last / prior));
        return last > Long.MAX_VALUE / growth ? Long.MAX_VALUE : (long) (last * growth);
    }
    static boolean exceeds(long elapsed, long forecast, long budget) {
        return forecast > 0 && (elapsed >= budget || forecast > budget - elapsed);
    }
}
