package engine.ai.search;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class TestTimingTelemetry {
    @Test void completedAndAbandonedWorkAreSeparateAndNodeTotalsReconcile() {
        AtomicLong clock = new AtomicLong();
        var result = new IterativeSearch(() -> clock.getAndAdd(1000)).search(Board.createStandardBoard(), new SearchLimits(8, 500, 60000));
        var timing = result.timing();
        assertEquals(500, timing.iterations().stream().mapToLong(SearchTiming.Iteration::nodes).sum());
        assertEquals(result.completedDepth(), timing.iterations().stream().filter(SearchTiming.Iteration::completed).count());
        var last = timing.iterations().get(timing.iterations().size() - 1);
        assertFalse(last.completed());
        assertEquals(last.nanos(), timing.abandonedNanos());
        assertTrue(timing.preparationNanos() > 0);
        assertEquals(60000, timing.hardMillis());
        assertThrows(UnsupportedOperationException.class, () -> timing.iterations().clear());
    }
    @Test void costForecastHandlesGrowthAndOverflow() {
        var slow = List.of(new SearchTiming.Iteration(1, 10, 1, true), new SearchTiming.Iteration(2, 100, 1, true),
                new SearchTiming.Iteration(3, 1000, 1, true));
        assertEquals(10000, DepthForecast.next(slow));
        assertFalse(DepthForecast.exceeds(100, 10000, 10100));
        assertTrue(DepthForecast.exceeds(101, 10000, 10100));
        assertTrue(DepthForecast.exceeds(Long.MAX_VALUE - 10, 11, Long.MAX_VALUE));
        assertEquals(0, DepthForecast.next(List.of()));
    }
    @Test void guardedClockIsExplicitConservativeAndBounded() {
        var baseline = TimeManagement.allocate(64, Long.MAX_VALUE, 300000, 3000, 0);
        var guarded = TimeManagement.allocate(64, Long.MAX_VALUE, 300000, 3000, 0, true);
        assertFalse(baseline.guardedClock());
        assertTrue(guarded.guardedClock());
        assertEquals(8998, guarded.softMillis());
        assertEquals(17996, guarded.maxMillis());
        for (long remaining : new long[]{0, 1, 50, 999, 59999, 300000, Long.MAX_VALUE}) {
            var limited = TimeManagement.allocate(64, Long.MAX_VALUE, remaining, Long.MAX_VALUE, 0, true);
            assertTrue(limited.softMillis() > 0);
            assertTrue(limited.softMillis() <= limited.maxMillis());
            assertTrue(limited.maxMillis() <= Math.max(1, remaining));
        }
    }
}
