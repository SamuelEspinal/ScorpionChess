package engine.ai.search;

import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class TestClockDecision {
    private static final SearchLimits ACTIVE = TimeManagement.allocate(64, Long.MAX_VALUE, 5000, 3000, 0, false, true);
    private static long nanos(long millis) { return TimeUnit.MILLISECONDS.toNanos(millis); }

    @Test void stableUsefulSearchCanBankOnlyWhenNextIterationExceedsHardDeadline() {
        long hard = ACTIVE.maxMillis();
        assertFalse(ClockDecision.bank(ACTIVE, 8, 2, false, 40, nanos(500), nanos(hard - 500)));
        assertTrue(ClockDecision.bank(ACTIVE, 8, 2, false, 40, nanos(500), nanos(hard - 499)));
        assertFalse(ClockDecision.bank(ACTIVE, 8, 2, false, 40, nanos(500), 0));
    }

    @Test void instabilityCheckMateAndShallowSearchRetainTheirSearchOpportunity() {
        long cost = nanos(10000);
        assertFalse(ClockDecision.bank(ACTIVE, 5, 10, false, 0, nanos(100), cost));
        assertFalse(ClockDecision.bank(ACTIVE, 8, 1, false, 0, nanos(100), cost));
        assertFalse(ClockDecision.bank(ACTIVE, 8, 2, true, 0, nanos(100), cost));
        assertFalse(ClockDecision.bank(ACTIVE, 8, 2, false, 1_000_100, nanos(100), cost));
        assertFalse(ClockDecision.bank(ACTIVE, 8, 2, false, -1_000_100, nanos(100), cost));
    }

    @Test void explicitBudgetsAndDisabledPolicyKeepTheirOriginalContract() {
        for (SearchLimits limits : new SearchLimits[]{new SearchLimits(64, 100000, 5000),
                TimeManagement.allocate(64, Long.MAX_VALUE, 5000, 3000, 0)}) {
            assertFalse(ClockDecision.bank(limits, 8, 5, false, 0, nanos(100), Long.MAX_VALUE));
        }
    }

    @Test void setupConsumesTimeButCannotChangeDepthNodesOrCapturedClockContext() {
        var shortened = ACTIVE.afterElapsedNanos(250_000_001);
        assertEquals(nanos(ACTIVE.maxMillis()) - 250_000_001, shortened.remainingHardNanos());
        assertEquals(nanos(ACTIVE.softMillis()) - 250_000_001, shortened.remainingSoftNanos());
        assertSame(ACTIVE.clockContext(), shortened.clockContext());
        assertEquals(ACTIVE.maxNodes(), shortened.maxNodes());
        assertEquals(ACTIVE.maxDepth(), shortened.maxDepth());
        assertEquals(0, ACTIVE.afterElapsedNanos(Long.MAX_VALUE).remainingHardNanos());
        var nodesOnly = new SearchLimits(10, 10000, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, nodesOnly.afterElapsedNanos(Long.MAX_VALUE).remainingHardNanos());
    }

    @Test void clockContextSurvivesAllocationEvenAtTheBridgeFloor() {
        for (long remaining : new long[]{0, 1, 1000, 5000, Long.MAX_VALUE}) {
            var limits = TimeManagement.allocate(64, Long.MAX_VALUE, remaining, 3000, 12, false, true);
            assertEquals(remaining, limits.clockContext().remainingMillis());
            assertEquals(3000, limits.clockContext().incrementMillis());
            assertEquals(12, limits.clockContext().movesToGo());
            assertTrue(limits.maxMillis() <= Math.max(1, remaining));
            assertEquals(64, limits.maxDepth(), "Low clock must not impose a depth cap");
        }
    }
}
