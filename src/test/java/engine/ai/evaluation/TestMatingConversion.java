package engine.ai.evaluation;

import engine.board.Board;
import engine.board.GameResult;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;

class TestMatingConversion {
    private static int kingGuidance(String fen) {
        Board board = FenUtilities.createGameFromFEN(fen);
        var player = board.currentPlayer();
        return MatingConversionAnalyzer.score(player);
    }

    @Test void bringingTheWinningKingCloserAndPushingTheDefenderOutBothImproveGuidance() {
        int far = kingGuidance("7k/8/8/8/3K4/8/Q7/8 w - - 0 1");
        int near = kingGuidance("7k/8/5K2/8/8/8/Q7/8 w - - 0 1");
        assertTrue(near > far);
        int inner = kingGuidance("8/8/5k2/8/3K4/8/Q7/8 w - - 0 1");
        int edge = kingGuidance("7k/8/5K2/8/8/8/Q7/8 w - - 0 1");
        assertTrue(edge > inner, "Equal Manhattan and Chebyshev separation should prefer the defender nearer the edge");
        assertEquals(far, kingGuidance("8/q7/8/3k4/8/8/8/7K b - - 0 1"));
        assertTrue(kingGuidance("k7/2K5/7R/8/8/8/8/8 w - - 0 1")
                > kingGuidance("k2K4/8/7R/8/8/8/8/8 w - - 0 1"), "Approach must not plateau at equal Manhattan separation");
    }

    @Test void competitivePawnAndInsufficientMaterialPositionsNeverUseTheTerm() {
        for (String fen : new String[]{"7k/8/8/8/3K4/8/P7/8 w - - 0 1",
                "7k/8/8/8/3K4/8/B7/8 w - - 0 1", "7k/8/8/8/3K4/8/N7/8 w - - 0 1",
                "7k/p7/8/8/3K4/8/Q7/8 w - - 0 1", "7k/8/8/8/3K4/8/QP6/8 w - - 0 1",
                "7k/8/8/8/3K4/8/QR6/8 w - - 0 1"}) {
            Board board = FenUtilities.createGameFromFEN(fen);
            assertEquals(0, MatingConversionAnalyzer.score(board.whitePlayer()));
            assertEquals(0, MatingConversionAnalyzer.score(board.blackPlayer()));
        }
        assertEquals(0, MatingConversionAnalyzer.score(Board.createStandardBoard().whitePlayer()));
    }

    @Test void stalemateAndCounterDrawsOverrideGuidanceAndDiagnosticsKeepTheTermsSeparate() {
        var evaluator = StandardBoardEvaluator.get();
        Board stale = FenUtilities.createGameFromFEN("k7/2Q5/2K5/8/8/8/8/8 b - - 0 1");
        assertEquals(GameResult.Reason.STALEMATE, GameResult.forBoard(stale).reason());
        assertEquals(0, evaluator.evaluate(stale, 0));
        Board clock = FenUtilities.createGameFromFEN("7k/8/8/8/3K4/8/Q7/8 w - - 150 80");
        assertEquals(0, evaluator.evaluate(clock, 0));
        var details = evaluator.breakdown(clock, 0);
        assertNotEquals(0, details.white().matingConversion());
        assertEquals(MatingConversionAnalyzer.materialAndGuidance(clock.whitePlayer()), details.heuristicScore());
        assertTrue(details.white().mobility() > 0, "Diagnostics retain ordinary terms and expose the mode correction separately");
        assertEquals(details.heuristicScore(), details.white().total() - details.black().total());
    }
}
