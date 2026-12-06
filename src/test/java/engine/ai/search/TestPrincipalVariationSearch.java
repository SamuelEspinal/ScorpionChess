package engine.ai.search;

import engine.board.Board;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import pgn.PgnCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class TestPrincipalVariationSearch {
    private static IterativeSearch engine(int capacity, boolean pvs) {
        return new IterativeSearch(() -> 0L, capacity, true, true, true, 4096, pvs, false);
    }

    @Test void matchesFullWindowScoresForBothColoursWithAndWithoutThePositionCache() throws Exception {
        var report = new ArrayList<String>();
        long probes = 0, researches = 0;
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = pgn.FenUtilities.createGameFromFEN(fixture.fen());
            var limits = new SearchLimits(Math.max(3, fixture.depth()), 2000000, 1);
            for (int capacity : new int[]{0, 16384}) {
                var before = engine(capacity, false).search(board, limits);
                var after = engine(capacity, true).search(board, limits);
                assertEquals(before.score(), after.score(), fixture.id());
                assertEquals(before.completedDepth(), after.completedDepth());
                assertEquals(before.stopReason(), after.stopReason());
                assertTrue(after.stopReason() == SearchResult.StopReason.TERMINAL || after.completedDepth() == limits.maxDepth());
                Board cursor = board;
                for (Move move : after.principalVariation()) {
                    var transition = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move));
                    assertTrue(transition.getMoveStatus().isDone());
                    cursor = transition.getToBoard();
                }
                probes += after.pvsProbes();
                researches += after.pvsResearches();
                report.add(fixture.id() + " cache=" + capacity + " nodes full/PVS=" + before.nodes() + "/" + after.nodes()
                        + " score=" + after.score() + " probes/researches=" + after.pvsProbes() + "/" + after.pvsResearches());
            }
        }
        assertTrue(probes > 0);
        assertTrue(researches > 0, "The comparisons must exercise promising scout re-searches");
        Files.write(Path.of("target/pvs-comparison.txt"), report);
    }

    @Test void anInterruptedDeeperIterationRetainsTheCompletedResult() {
        Board board = Board.createStandardBoard();
        var first = engine(0, true).search(board, new SearchLimits(1, 1000000, 1));
        var limited = engine(0, true).search(board, new SearchLimits(5, first.nodes() + 1, 1));
        assertEquals(1, limited.completedDepth());
        assertEquals(first.move(), limited.move());
        assertEquals(first.score(), limited.score());
        assertEquals(first.principalVariation(), limited.principalVariation());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, limited.stopReason());
    }
}
