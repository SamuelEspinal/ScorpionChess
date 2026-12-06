package engine.Player.ai;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class TestTimeManagement {
    @Test void remainingTimeIncrementAndMovesToGoSetSoftAndHardBudgets() {
        var normal = TimeManagement.allocate(64, Long.MAX_VALUE, 30000, 0, 0);
        assertEquals(998, normal.softMillis());
        assertEquals(2994, normal.maxMillis());
        var increment = TimeManagement.allocate(64, Long.MAX_VALUE, 30000, 1000, 0);
        assertEquals(1748, increment.softMillis());
        assertEquals(5244, increment.maxMillis());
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
