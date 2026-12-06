package engine.ai.search;

import engine.board.Board;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestPawnCacheSearch {
    @Test void searchScoresNodesAndLinesMatchWithPawnCacheDisabledTinyOrEnabled() throws Exception {
        List<String> report = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            SearchLimits limits = new SearchLimits(fixture.depth(), 200000, 1);
            var before = SearchTestEngines.pawnCache(0).search(board, limits);
            for (int capacity : new int[]{1, 4096}) {
                var engine = SearchTestEngines.pawnCache(capacity);
                SearchResult after = engine.search(board, limits), repeated = engine.search(board, limits);
                assertEquals(before.score(), after.score(), fixture.id());
                assertEquals(before.nodes(), after.nodes(), fixture.id());
                assertEquals(before.principalVariation(), after.principalVariation(), fixture.id());
                assertEquals(before.completedDepth(), after.completedDepth());
                assertEquals(before.stopReason(), after.stopReason());
                assertEquals(after.nodes(), repeated.nodes());
                assertEquals(after.principalVariation(), repeated.principalVariation());
                report.add(fixture.id() + " | pawn capacity=" + capacity + " | nodes=" + after.nodes() + " | score=" + after.score());
            }
        }
        Files.write(Path.of("target/pawn-cache-comparison.txt"), report);
    }
}
