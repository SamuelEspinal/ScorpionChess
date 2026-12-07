package engine.ai.search;

import engine.board.Board;
import engine.board.CoordinateMoveCodec;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TestRootEarlyReturn {
    private static Board forced() { return FenUtilities.createGameFromFEN("k7/R7/1K6/8/8/8/8/8 b - - 0 1"); }
    @Test void onlyValidatedReplyReturnsWithoutInventingAScore() {
        Board board = forced();
        var result = new IterativeSearch().search(board, new SearchLimits(64, Long.MAX_VALUE, 30000));
        assertEquals(SearchResult.StopReason.FORCED_MOVE, result.stopReason());
        assertEquals(0, result.nodes());
        assertEquals(0, result.completedDepth());
        assertNull(result.score());
        assertTrue(result.principalVariation().isEmpty());
        assertTrue(board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
    }
    @Test void analysisStillSearchesAndStopStillWins() {
        var analysis = new IterativeSearch().search(forced(), new SearchLimits(1, 10000, 30000));
        assertEquals(1, analysis.completedDepth());
        SearchControl stop = new SearchControl();
        stop.requestStop();
        var stopped = new IterativeSearch().search(forced(), new SearchLimits(64, Long.MAX_VALUE, 30000), stop);
        assertEquals(SearchResult.StopReason.STOP_REQUEST, stopped.stopReason());
    }
    @Test void restrictedRootIsNotASoleLegalBoardMove() {
        Board board = Board.createStandardBoard();
        var result = new IterativeSearch().search(board, new SearchLimits(1, Long.MAX_VALUE, 30000),
                new SearchControl(null, Set.of("e2e4")));
        assertEquals(1, result.completedDepth());
        assertEquals("e2e4", CoordinateMoveCodec.encode(result.move()));
    }
    @Test void completedWinningMateStopsBothColoursWithMatePrecedenceOverClaims() {
        for (String fen : new String[]{"k7/8/1QK5/8/8/8/8/8 w - - 100 51",
                "8/8/8/8/8/1qk5/8/K7 b - - 100 51"}) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var result = new IterativeSearch().search(board, new SearchLimits(8, Long.MAX_VALUE, 30000));
            assertEquals(SearchResult.StopReason.WINNING_MATE, result.stopReason());
            assertEquals(1, result.completedDepth());
            Board child = board.currentPlayer().makeMove(result.move()).getToBoard();
            assertEquals(engine.board.GameResult.Reason.CHECKMATE, engine.board.GameResult.forSearchContinuation(child).reason());
            var analysis = new IterativeSearch().search(board, new SearchLimits(2, 10000, 30000));
            assertEquals(2, analysis.completedDepth());
        }
    }
    @Test void futureFiftyMoveClaimIsNotAWinningMate() {
        Board board = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/8/6KR w - - 99 51");
        var result = new IterativeSearch().search(board, new SearchLimits(2, Long.MAX_VALUE, 30000));
        assertEquals(0, result.score());
        assertEquals(SearchResult.StopReason.DEPTH_LIMIT, result.stopReason());
    }
}


