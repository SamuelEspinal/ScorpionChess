package engine.ai.search;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TestCacheDiagnostics {
    @Test void rejectionReasonsRetainHistoryDepthWindowAndMateContracts() {
        Board root = Board.createStandardBoard();
        var exact = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.EXACT, true, List.of());
        assertNull(exact.rejection(root, 3, 0, -100, 100));
        assertEquals(TranspositionTable.Rejection.DEPTH, exact.rejection(root, 2, 0, -100, 100));
        assertEquals(TranspositionTable.Rejection.CLOCK, exact.rejection(FenUtilities.createGameFromFEN(
                "6k1/8/8/8/8/8/P7/6K1 w - - 99 51"), 3, 0, -100, 100));
        var unsafe = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.EXACT, false, List.of());
        assertEquals(TranspositionTable.Rejection.HISTORY, unsafe.rejection(root, 3, 0, -100, 100));
        var lower = new TranspositionTable.Entry("key", 3, 1_001_000, TranspositionTable.Bound.LOWER, true, List.of());
        assertNull(lower.rejection(root, 3, 5, -2_000_000, 1_000_995));
        assertEquals(TranspositionTable.Rejection.WINDOW, lower.rejection(root, 3, 6, -2_000_000, 1_000_995));
        var upper = new TranspositionTable.Entry("key", 3, -1_001_000, TranspositionTable.Bound.UPPER, true, List.of());
        assertNull(upper.rejection(root, 3, 5, -1_000_995, 2_000_000));
        assertEquals(TranspositionTable.Rejection.WINDOW, upper.rejection(root, 3, 6, -1_000_995, 2_000_000));
    }

    @Test void profiledHitsReconcileWithoutChangingSearch() {
        Board root = FenUtilities.createGameFromFEN("6k1/pp6/8/8/8/8/PP6/6K1 w - - 0 1");
        var limits = new SearchLimits(5, 2_000_000, 60_000);
        var engine = new IterativeSearch();
        var ordinary = engine.search(root, limits);
        var profiled = engine.profile(root, limits);
        var result = profiled.result();
        assertEquals(ordinary.nodes(), result.nodes());
        assertEquals(ordinary.score(), result.score());
        assertEquals(ordinary.principalVariation(), result.principalVariation());
        long outcomes = 0;
        for (var metric : List.of(SearchProfiler.Metric.CACHE_HISTORY_REJECT, SearchProfiler.Metric.CACHE_CLOCK_REJECT,
                SearchProfiler.Metric.CACHE_DEPTH_REJECT, SearchProfiler.Metric.CACHE_WINDOW_REJECT,
                SearchProfiler.Metric.CACHE_LINE_REJECT, SearchProfiler.Metric.CACHE_CUTOFF)) {
            outcomes += profiled.costs().get(metric).calls();
            assertEquals(0, profiled.costs().get(metric).nanos());
        }
        assertEquals(result.cacheHits(), outcomes);
        assertEquals(result.cacheCutoffs(), profiled.costs().get(SearchProfiler.Metric.CACHE_CUTOFF).calls());
        assertTrue(profiled.costs().get(SearchProfiler.Metric.CACHE_MOVE_HINT).calls() > 0);
        assertTrue(profiled.costs().get(SearchProfiler.Metric.CACHE_MISS).calls() > 0);
    }
}
