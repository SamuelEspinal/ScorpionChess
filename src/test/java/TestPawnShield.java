import engine.Alliance;
import engine.ai.evaluation.PawnShieldAnalyzer;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestPawnShield {
    private static Board board(String king, boolean fullThreat, Piece... extras) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square(king), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        if (fullThreat) {
            builder.setPiece(new Queen(Alliance.BLACK, square("b8")));
            builder.setPiece(new Rook(Alliance.BLACK, square("a8")));
            builder.setPiece(new Rook(Alliance.BLACK, square("d8")));
            builder.setPiece(new Bishop(Alliance.BLACK, square("b7")));
            builder.setPiece(new Bishop(Alliance.BLACK, square("c7")));
            builder.setPiece(new Knight(Alliance.BLACK, square("a7")));
            builder.setPiece(new Knight(Alliance.BLACK, square("d7")));
        }
        for (Piece piece : extras) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static Pawn pawn(String square) { return new Pawn(Alliance.WHITE, square(square)); }
    private static int score(Board board) { return PawnShieldAnalyzer.score(board.whitePlayer()); }

    @Test void nearShelterIsPreferredToAdvancedOrMissingPawns() {
        assertEquals(30, score(board("g1", true, pawn("f2"), pawn("g2"), pawn("h2"))));
        assertEquals(15, score(board("g1", true, pawn("f3"), pawn("g3"), pawn("h3"))));
        assertEquals(-60, score(board("g1", true)));
    }

    @Test void onlyNearestShieldRankCountsAndDoubledPawnsDoNotStackBonuses() {
        assertEquals(30, score(board("g1", true, pawn("f2"), pawn("g2"), pawn("h2"), pawn("g3"))));
        assertEquals(-50, score(board("g1", true, pawn("g4"))));
    }

    @Test void foreignPawnsAndNonPawnBlockersDoNotProvideShelter() {
        assertEquals(-50, score(board("g1", true, pawn("g3"), new Knight(Alliance.WHITE, square("g2")))));
        assertEquals(-55, score(board("g1", true, new Pawn(Alliance.BLACK, square("g2")))));
    }

    @Test void enemyPawnsDistinguishOpenAndSemiOpenFiles() {
        assertEquals(-45, score(board("g1", true, new Pawn(Alliance.BLACK, square("f7")),
                new Pawn(Alliance.BLACK, square("g7")), new Pawn(Alliance.BLACK, square("h7")))));
        assertEquals(-30, score(board("g1", true, pawn("f4"), pawn("g4"), pawn("h4"))));
    }

    @Test void extraFilePenaltiesRequireAnEnemyMajorPiece() {
        assertEquals(-2, score(board("g1", false, new Knight(Alliance.BLACK, square("a7")))));
        assertEquals(-10, score(board("g1", false, new Rook(Alliance.BLACK, square("a8")))));
        assertEquals(-20, score(board("g1", false, new Queen(Alliance.BLACK, square("b8")))));
    }

    @Test void enemyMaterialControlsTheFadeAndOwnMaterialCannotKeepItAlive() {
        assertEquals(0, score(board("g1", false, pawn("f2"), pawn("g2"), pawn("h2"),
                new Queen(Alliance.WHITE, square("b1")), new Pawn(Alliance.BLACK, square("g7")))));
        assertEquals(10, score(board("g1", false, pawn("f2"), pawn("g2"), pawn("h2"),
                new Queen(Alliance.BLACK, square("b8")))));
    }

    @Test void promotedAttackersClampAtFullThreat() {
        assertEquals(30, score(board("g1", true, pawn("f2"), pawn("g2"), pawn("h2"),
                new Queen(Alliance.BLACK, square("b6")), new Queen(Alliance.BLACK, square("c6")))));
    }

    @Test void edgeFilesDoNotWrapOrReceivePhantomMissingPawnPenalties() {
        assertEquals(20, score(board("h1", true, pawn("g2"), pawn("h2"))));
        assertEquals(20, score(board("a1", true, pawn("a2"), pawn("b2"))));
    }

    @Test void advancedKingsDoNotChaseLocalShelterBonuses() {
        assertEquals(0, score(board("g3", true, pawn("f4"), pawn("g4"), pawn("h4"))));
        assertEquals(30, score(board("g2", true, pawn("f3"), pawn("g3"), pawn("h3"))));
    }

    @Test void colourReflectionHasTheSameScoreOnEveryKingSquare() {
        for (int king = 0; king < 64; king++) {
            if (king == square("a8") || king == square("b8")) continue;
            Board white = position(Alliance.WHITE, new King(Alliance.WHITE, king, false, false),
                    new King(Alliance.BLACK, square("a8"), false, false), new Queen(Alliance.BLACK, square("b8")));
            Board black = position(Alliance.BLACK, new King(Alliance.BLACK, king ^ 56, false, false),
                    new King(Alliance.WHITE, square("a1"), false, false), new Queen(Alliance.WHITE, square("b1")));
            assertEquals(PawnShieldAnalyzer.score(white.whitePlayer()), PawnShieldAnalyzer.score(black.blackPlayer()));
        }
        Board initial = Board.createStandardBoard();
        assertEquals(30, PawnShieldAnalyzer.score(initial.whitePlayer()));
        assertEquals(30, PawnShieldAnalyzer.score(initial.blackPlayer()));
    }

    @Test void evaluationAndDisplayedBreakdownIncludeTheSameTermExactlyOnce() {
        Board board = FenUtilities.createGameFromFEN("1q5k/8/8/8/8/8/5PPP/6K1 w - - 0 1");
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertFalse(details.result().isTerminal());
        assertEquals(10, details.white().pawnShield());
        assertEquals(0, details.black().pawnShield());
        assertEquals(details.heuristicScore(), evaluator.evaluate(board, 0));
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Pawn shield (opponent-phase scaled): 10"));
    }

    @Test void terminalResultsStillOverrideShelterScores() {
        var evaluator = StandardBoardEvaluator.get();
        assertEquals(1_000_003, evaluator.evaluate(FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/8/8 b - - 0 1"), 3));
        assertEquals(0, evaluator.evaluate(FenUtilities.createGameFromFEN("k7/2Q5/2K5/8/8/8/8/8 b - - 0 1"), 0));
        assertEquals(0, evaluator.evaluate(FenUtilities.createGameFromFEN("7k/8/8/8/8/8/5PPP/6KQ w - - 150 76"), 0));
    }
}
