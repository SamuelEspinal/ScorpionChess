package engine.ai.search;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class TestTimeManagement {
    @Test void spentSoftTargetUsesRemainingHardTimeForBestEffortDepthThree() {
        Board board = Board.createStandardBoard();
        var result = new IterativeSearch(() -> 0L).search(board,
                new SearchLimits(8, Long.MAX_VALUE, 1000, 100).afterElapsedNanos(250_000_000));
        assertEquals(3, result.completedDepth());
        assertEquals(SearchResult.StopReason.SOFT_TIME_LIMIT, result.stopReason());
        var reference = new IterativeSearch(() -> 0L).search(board, new SearchLimits(3, Long.MAX_VALUE, 1000));
        assertEquals(reference.move(), result.move());
        assertEquals(reference.score(), result.score());
        assertEquals(reference.principalVariation(), result.principalVariation());
    }

    @Test void recoveryNeverOverridesHardExpiryToForceDepthThree() {
        AtomicLong clock = new AtomicLong();
        Board board = Board.createStandardBoard();
        var result = new IterativeSearch(() -> clock.getAndAdd(1_000_000)).search(board,
                new SearchLimits(8, Long.MAX_VALUE, 260, 100).afterElapsedNanos(250_000_000));
        assertEquals(SearchResult.StopReason.TIME_LIMIT, result.stopReason());
        assertTrue(result.completedDepth() < 3);
        assertTrue(board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
    }

    @Test void expiredBeforeSearchCannotPublishDepthOneEvenWithAFrozenSearchClock() {
        var result = new IterativeSearch(() -> 0L).search(Board.createStandardBoard(),
                new SearchLimits(8, Long.MAX_VALUE, 100).afterElapsedNanos(250_000_000));
        assertEquals(SearchResult.StopReason.TIME_LIMIT, result.stopReason());
        assertEquals(0, result.completedDepth());
        assertEquals(0, result.nodes());
        assertNull(result.score());
        assertEquals(250, result.elapsedMillis());
        assertEquals(250_000_000, result.timing().preparationNanos());
    }

    @Test void preSearchTimeDoesNotChangeFixedWorkMovesScoresOrDepth() {
        Board board = Board.createStandardBoard();
        SearchLimits limits = new SearchLimits(2, 10000, Long.MAX_VALUE);
        var ordinary = new IterativeSearch(() -> 0L).search(board, limits);
        var charged = new IterativeSearch(() -> 0L).search(board, limits.afterElapsedNanos(1_000_000_000));
        assertEquals(ordinary.move(), charged.move());
        assertEquals(ordinary.score(), charged.score());
        assertEquals(ordinary.principalVariation(), charged.principalVariation());
        assertEquals(ordinary.nodes(), charged.nodes());
        assertEquals(ordinary.completedDepth(), charged.completedDepth());
        assertEquals(1000, charged.elapsedMillis());
    }

    @Test void remainingTimeIncrementAndMovesToGoSetSoftAndHardBudgets() {
        var normal = TimeManagement.allocate(64, Long.MAX_VALUE, 30000, 0, 0);
        assertEquals(998, normal.softMillis());
        assertEquals(1996, normal.maxMillis());
        var increment = TimeManagement.allocate(64, Long.MAX_VALUE, 30000, 1000, 0);
        assertEquals(1748, increment.softMillis());
        assertEquals(3496, increment.maxMillis());
        assertTrue(TimeManagement.allocate(64, Long.MAX_VALUE, 30000, 0, 10).softMillis() > normal.softMillis());
        assertEquals(1000, new SearchLimits(4, 1000, 1000).softMillis());
    }

    @Test void lowAndHugeClocksRemainPositiveBoundedAndOverflowSafe() {
        for (long time : new long[]{0, 1, 9, 50, 1000, Long.MAX_VALUE}) {
            var limits = TimeManagement.allocate(64, Long.MAX_VALUE, time, Long.MAX_VALUE, 0);
            assertTrue(limits.softMillis() > 0);
            assertTrue(limits.softMillis() <= limits.maxMillis());
            assertTrue(limits.maxMillis() <= Math.max(1, time));
        }
        assertThrows(IllegalArgumentException.class, () -> TimeManagement.allocate(2, 1000, -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> TimeManagement.allocate(2, 1000, 1, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> TimeManagement.allocate(2, 1000, 1, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new SearchLimits(4, 1000, 10, 11));
    }

    @Test void clockPressureChangesOnlyTheExtraTimeCeilingBelowOneMinute() {
        var above = TimeManagement.allocate(64, Long.MAX_VALUE, 60000, 1000, 0);
        var below = TimeManagement.allocate(64, Long.MAX_VALUE, 59999, 1000, 0);
        assertEquals(above.softMillis(), below.softMillis(), "Same target despite crossing the pressure boundary");
        assertEquals(above.softMillis() * 3, above.maxMillis());
        assertEquals(below.softMillis() * 2, below.maxMillis());
        var opening = TimeManagement.allocate(64, Long.MAX_VALUE, 300000, 3000, 0);
        assertEquals(12248, opening.softMillis());
        assertEquals(36744, opening.maxMillis(), "Normal 5+3 opening allocation is unchanged");
    }

    @Test void deterministicSoftExpiryPublishesOnlyACompletedIteration() {
        AtomicLong clock = new AtomicLong();
        Board board = Board.createStandardBoard();
        var result = new IterativeSearch(() -> clock.getAndAdd(1000)).search(board, new SearchLimits(8, 2000000, 60000, 1));
        assertEquals(SearchResult.StopReason.SOFT_TIME_LIMIT, result.stopReason());
        assertTrue(result.completedDepth() > 0 && result.completedDepth() < 8);
        var reference = new IterativeSearch(() -> 0L).search(board, new SearchLimits(result.completedDepth(), 2000000, 1));
        assertEquals(reference.score(), result.score());
        assertEquals(reference.principalVariation(), result.principalVariation());
    }

    @Test void hardExpiryStillReturnsTheLegalFallbackWhenNoIterationFinishes() {
        AtomicLong clock = new AtomicLong();
        Board board = Board.createStandardBoard();
        var result = new IterativeSearch(() -> clock.getAndAdd(1000000)).search(board, new SearchLimits(8, 2000000, 1, 1));
        assertEquals(SearchResult.StopReason.TIME_LIMIT, result.stopReason());
        assertEquals(0, result.completedDepth());
        assertNull(result.score());
        assertTrue(board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
    }
}
