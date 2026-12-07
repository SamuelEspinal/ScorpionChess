package engine.ai.search;

import engine.board.CoordinateMoveCodec;
import engine.board.GameResult;
import engine.ai.evaluation.StandardBoardEvaluator;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;

class TestRecordedPawnRace {
    @Test void avoidsTheRecordedQueenTradeAtTheSameNodeBudget() {
        var board = FenUtilities.createGameFromFEN("8/2p4p/2P2p1k/3P2p1/P3Q3/2q5/6PK/8 b - - 0 56");
        var search = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true,
                new SearchOptions(false, false, false));
        var result = search.search(board, new SearchLimits(64, 50000, 1));
        assertEquals("c3c5", CoordinateMoveCodec.encode(result.move()));
        assertTrue(result.completedDepth() >= 5);
        assertEquals(SearchResult.StopReason.NODE_LIMIT, result.stopReason());
        for (String move : new String[]{"c3e5", "e4e5", "f6e5"}) {
            board = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, move)).getToBoard();
        }
        var details = StandardBoardEvaluator.get().breakdown(board, 0);
        assertEquals(GameResult.Reason.ONGOING, details.result().reason());
        assertTrue(details.white().pawnRace() > 0);
        assertEquals(0, details.black().pawnRace());
        assertTrue(details.score() > 300, "Material alone must not make this losing pawn race look equal");
    }
}
