package engine.ai.evaluation;

import engine.Alliance;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestKingPressureScaling {
    private static Board material(int enemyQueens, boolean defenderQueen) {
        Board.Builder builder = new Board.Builder().setPiece(new King(Alliance.WHITE, square("h3"), false, false))
                .setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        int[] squares = {0, 1, 2, 3, 4, 5};
        for (int i = 0; i < enemyQueens; i++) builder.setPiece(new Queen(Alliance.BLACK, squares[i]));
        if (defenderQueen) builder.setPiece(new Queen(Alliance.WHITE, square("a2")));
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    @Test void onlyOpponentResourcesSetTheScaleAndPromotionsClamp() {
        assertEquals(25, KingSafetyAnalyzer.materialPercent(material(0, false).whitePlayer()));
        assertEquals(33, KingSafetyAnalyzer.materialPercent(material(1, false).whitePlayer()));
        assertEquals(66, KingSafetyAnalyzer.materialPercent(material(2, false).whitePlayer()));
        assertEquals(100, KingSafetyAnalyzer.materialPercent(material(3, false).whitePlayer()));
        assertEquals(100, KingSafetyAnalyzer.materialPercent(material(6, false).whitePlayer()));
        assertEquals(KingSafetyAnalyzer.materialPercent(material(1, false).whitePlayer()), KingSafetyAnalyzer.materialPercent(material(1, true).whitePlayer()));
    }

    @Test void sparsePressureRetainsASignalAndCheckingPressureIsNotTaperedAway() {
        Board pawn = FenUtilities.createGameFromFEN("k7/8/8/8/7p/8/7K/8 w - - 0 1");
        assertEquals(-1, KingSafetyAnalyzer.get().kingSafetyScore(pawn.whitePlayer()));
        Board check = FenUtilities.createGameFromFEN("4r2k/8/8/8/4K3/8/8/8 w - - 0 1");
        assertTrue(check.whitePlayer().isInCheck());
        assertEquals(100, KingSafetyAnalyzer.materialPercent(check.whitePlayer()));
        assertEquals(-12, KingSafetyAnalyzer.get().kingSafetyScore(check.whitePlayer()));
        assertEquals(0, KingSafetyAnalyzer.get().kingSafetyScore(material(0, false).whitePlayer()));
    }

    @Test void colourTurnDiagnosticsAndMateScoresStayConsistent() {
        var evaluator = StandardBoardEvaluator.get();
        Board whiteQueen = FenUtilities.createGameFromFEN("6k1/8/8/8/3Q4/8/8/6K1 w - - 13 22");
        Board blackQueen = FenUtilities.createGameFromFEN("6k1/8/8/3q4/8/8/8/6K1 b - - 13 22");
        assertEquals(-5, evaluator.breakdown(whiteQueen, 0).black().kingSafety());
        assertEquals(-5, evaluator.breakdown(blackQueen, 0).white().kingSafety());
        assertTrue(evaluator.evaluationDetails(whiteQueen, 0).contains("material-scaled king-zone pressure"));
        Board mate = FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/8/8 b - - 0 1");
        assertEquals(1_000_003, evaluator.evaluate(mate, 3));
    }
}
