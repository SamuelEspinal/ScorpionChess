package engine.ai.evaluation;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;

class TestPassedPawnPath {
    private static Board fen(String text) { return FenUtilities.createGameFromFEN(text); }
    private static int score(String text) { return PassedPawnPathAnalyzer.score(fen(text).whitePlayer()); }

    @Test void friendlyAndEnemyControlOfEmptySquaresHaveDefinedSigns() {
        assertEquals(1, score("7k/R7/3P4/8/8/8/8/7K w - - 0 1"));
        assertEquals(-2, score("7k/r7/3P4/8/8/8/8/7K w - - 0 1"));
        assertEquals(0, score("7k/8/3P4/8/8/8/8/7K w - - 0 1"));
    }

    @Test void immediateAndDistantBlockersAreDistinctFromControl() {
        assertEquals(0, score("7k/3n4/3P4/8/8/8/8/7K w - - 0 1"));
        assertEquals(0, score("7k/3N4/3P4/8/8/8/8/7K w - - 0 1"));
        assertEquals(-2, score("3n3k/r7/3P4/8/8/8/8/7K w - - 0 1"));
        // The blocker stops the route; control beyond it must not contribute.
        assertEquals(0, score("r6k/3N4/3P4/8/8/8/8/7K w - - 0 1"));
    }

    @Test void edgesDirectionAndTurnReflectForBothColours() {
        Board white = fen("6k1/7r/P7/8/8/8/8/5K2 w - - 0 1");
        Board black = fen("5k2/8/8/8/8/p7/7R/6K1 b - - 0 1");
        assertEquals(-2, PassedPawnPathAnalyzer.score(white.whitePlayer()));
        assertEquals(PassedPawnPathAnalyzer.score(white.whitePlayer()), PassedPawnPathAnalyzer.score(black.blackPlayer()));
        assertEquals(PassedPawnPathAnalyzer.score(white.whitePlayer()), score("6k1/7r/P7/8/8/8/8/5K2 b - - 0 1"));
    }

    @Test void contestedSquaresAreNotCountedAsFriendlyOnlyAndKingsControlDiagonals() {
        // Rook d8 controls d5,d6,d7; rook h5 contests d5: (-1 + 2 + 2) * 20/24 = 2.
        assertEquals(2, score("3R4/7k/8/7r/3P4/8/8/6K1 w - - 0 1"));
        assertEquals(2, score("7k/8/3PK3/8/8/8/8/8 w - - 0 1"));
        assertEquals(-6, score("4k3/8/3P4/8/8/8/8/7K w - - 0 1"));
    }

    @Test void ineligibleAndFullMaterialPositionsDoNotReceivePathScores() {
        assertEquals(0, PassedPawnPathAnalyzer.score(Board.createStandardBoard().whitePlayer()));
        assertEquals(0, score("7k/2p5/3P4/8/8/8/8/7K w - - 0 1"));
        assertEquals(0, score("7k/r7/8/8/8/3P4/8/7K w - - 0 1"));
    }

    @Test void diagnosticTotalsSnapshotsAndTerminalOverrideAgree() {
        Board board = fen("7k/r7/3P4/8/8/8/8/7K w - - 13 22");
        String before = FenUtilities.createFENFromGame(board);
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertEquals(-2, details.white().pawnPath());
        assertEquals(details.heuristicScore(), details.score());
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Passer path control (endgame): -2"));
        assertEquals(before, FenUtilities.createFENFromGame(board));
        assertEquals(0, evaluator.evaluate(fen("7k/r7/3P4/8/8/8/8/7K w - - 150 76"), 0));
    }
}
