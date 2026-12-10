package engine.ai.search;

import engine.ai.evaluation.StandardBoardEvaluator;

import engine.board.Board;
import engine.board.GameResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class TestSearchProfiler {
    @Test void nestedSubsystemTimesAreExclusive() {
        AtomicLong clock = new AtomicLong();
        SearchProfiler profiler = new SearchProfiler(clock::get);
        int value = profiler.measure(SearchProfiler.Metric.SEE, () -> {
            clock.addAndGet(10);
            profiler.measure(SearchProfiler.Metric.MOVE_VALIDATION, () -> clock.addAndGet(20));
            clock.addAndGet(5);
            return 42;
        });
        assertEquals(42, value);
        assertEquals(new SearchProfiler.Sample(1, 15), profiler.snapshot().get(SearchProfiler.Metric.SEE));
        assertEquals(new SearchProfiler.Sample(1, 20), profiler.snapshot().get(SearchProfiler.Metric.MOVE_VALIDATION));
    }

    @Test void failedOperationsAreMeasuredAndExceptionsPropagate() {
        AtomicLong clock = new AtomicLong();
        SearchProfiler profiler = new SearchProfiler(clock::get);
        assertThrows(IllegalStateException.class, () -> profiler.measure(SearchProfiler.Metric.EVALUATION, () -> {
            clock.addAndGet(7);
            throw new IllegalStateException("failed operation");
        }));
        assertEquals(new SearchProfiler.Sample(1, 7), profiler.snapshot().get(SearchProfiler.Metric.EVALUATION));
        var snapshot = profiler.snapshot();
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        profiler.measure(SearchProfiler.Metric.EVALUATION, () -> clock.addAndGet(3));
        assertEquals(1, snapshot.get(SearchProfiler.Metric.EVALUATION).calls());
        assertEquals(2, profiler.snapshot().get(SearchProfiler.Metric.EVALUATION).calls());
    }

    @Test void optInProfilingPreservesScoresNodesLinesAndFreshSearchState() {
        Board root = Board.createStandardBoard();
        SearchLimits limits = new SearchLimits(2, 100_000, 60_000);
        IterativeSearch engine = new IterativeSearch();
        SearchResult ordinary = engine.search(root, limits);
        var first = engine.profile(root, limits);
        var second = engine.profile(root, limits);
        assertEquals(2, first.result().completedDepth());
        assertEquals(ordinary.score(), first.result().score());
        assertEquals(ordinary.nodes(), first.result().nodes());
        assertEquals(ordinary.principalVariation(), first.result().principalVariation());
        assertEquals(first.rootNodes(), second.rootNodes());
        assertEquals(java.util.Set.of(1, 2), first.rootNodes().keySet());
        long rootWork = first.rootNodes().values().stream().flatMap(row -> row.values().stream()).mapToLong(Long::longValue).sum();
        assertTrue(rootWork > 0 && rootWork <= first.result().nodes());
        assertThrows(UnsupportedOperationException.class, () -> first.rootNodes().clear());
        assertThrows(UnsupportedOperationException.class, () -> first.rootNodes().get(1).clear());
        for (SearchProfiler.Metric metric : SearchProfiler.Metric.values()) {
            assertEquals(first.costs().get(metric).calls(), second.costs().get(metric).calls());
            assertTrue(first.costs().get(metric).nanos() >= 0);
        }
        assertTrue(first.costs().get(SearchProfiler.Metric.MOVE_VALIDATION).calls() > 0);
        assertThrows(UnsupportedOperationException.class, () -> first.costs().clear());
    }

    @TestFactory Stream<DynamicTest> knownResultsPreservePublicEvaluatorSemantics() {
        return Stream.of(FenUtilities.START_FEN,
                "6k1/8/8/8/3Q4/8/8/6K1 w - - 0 1",
                "6k1/8/8/3q4/8/8/8/6K1 w - - 0 1",
                "k7/1Q6/2K5/8/8/8/8/8 b - - 0 1",
                "8/8/8/8/8/5k2/6q1/7K w - - 0 1",
                "k7/2Q5/2K5/8/8/8/8/8 b - - 0 1",
                "7k/8/8/8/8/8/8/KR6 w - - 150 76",
                "7k/8/8/8/8/8/8/7K w - - 0 1")
                .map(fen -> DynamicTest.dynamicTest(fen, () -> {
                    Board board = FenUtilities.createGameFromFEN(fen);
                    var evaluator = StandardBoardEvaluator.get();
                    assertEquals(evaluator.evaluate(board, 3), evaluator.evaluate(board, 3, GameResult.forBoard(board)));
                }));
    }

    @Test void optimizationRemovesRuleRechecksWithoutChangingSearchWork() {
        IterativeSearch engine = new IterativeSearch();
        SearchLimits limits = new SearchLimits(2, 100_000, 60_000);
        for (String fen : new String[]{FenUtilities.START_FEN,
                "3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1",
                "3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1"}) {
            Board root = FenUtilities.createGameFromFEN(fen);
            var before = engine.profile(root, limits, false);
            var after = engine.profile(root, limits, true);
            assertEquals(2, before.result().completedDepth());
            assertEquals(2, after.result().completedDepth());
            assertEquals(before.result().score(), after.result().score());
            assertEquals(before.result().move(), after.result().move());
            assertEquals(before.result().principalVariation(), after.result().principalVariation());
            assertEquals(before.result().nodes(), after.result().nodes());
            long removed = before.costs().get(SearchProfiler.Metric.TERMINAL).calls()
                    - after.costs().get(SearchProfiler.Metric.TERMINAL).calls();
            assertEquals(after.costs().get(SearchProfiler.Metric.EVALUATION).calls(), removed);
            assertTrue(removed > 0);
        }
    }

    @Test void profilingKeepsTinyBudgetFallbackUnscored() {
        var result = new IterativeSearch().profile(Board.createStandardBoard(), new SearchLimits(4, 1, 60_000)).result();
        assertEquals(0, result.completedDepth());
        assertNull(result.score());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, result.stopReason());
    }
}
