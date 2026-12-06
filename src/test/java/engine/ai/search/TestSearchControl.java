package engine.ai.search;

import engine.board.Board;
import engine.board.CoordinateMoveCodec;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TestSearchControl {
    @Test void stoppingAfterPublicationReturnsExactlyThatCompletedResult() {
        var snapshots = new ArrayList<SearchResult>();
        SearchControl[] controls = new SearchControl[1];
        controls[0] = new SearchControl(result -> { snapshots.add(result); controls[0].requestStop(); }, null);
        var result = new IterativeSearch(() -> 0L).search(Board.createStandardBoard(), new SearchLimits(8, 2000000, 1), controls[0]);
        assertEquals(1, result.completedDepth());
        assertEquals(SearchResult.StopReason.STOP_REQUEST, result.stopReason());
        assertEquals(snapshots.get(0).score(), result.score());
        assertEquals(snapshots.get(0).principalVariation(), result.principalVariation());
        assertEquals(1, snapshots.size());
    }

    @Test void rootRestrictionsApplyToBothSearchAndImmediateStopFallback() {
        Board board = Board.createStandardBoard();
        for (boolean stop : new boolean[]{false, true}) {
            SearchControl control = new SearchControl(null, Set.of("g1f3"));
            if (stop) control.requestStop();
            var result = new IterativeSearch(() -> 0L).search(board, new SearchLimits(3, 2000000, 1), control);
            assertEquals("g1f3", CoordinateMoveCodec.encode(result.move()));
            assertTrue(board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
        }
        assertThrows(IllegalArgumentException.class, () -> new IterativeSearch().search(board,
                new SearchLimits(1, 100, 100), new SearchControl(null, Set.of("a1a8"))));
    }
}
