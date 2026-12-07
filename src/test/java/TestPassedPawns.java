import engine.Alliance;
import engine.ai.evaluation.PassedPawnAnalyzer;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.config.EvaluationConfig.PassedPawns;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestPassedPawns {
    private static Pawn pawn(Alliance side, String square) { return new Pawn(side, square(square)); }

    private static Board board(Piece... pieces) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("h1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static int white(Board board) { return PassedPawnAnalyzer.score(board.whitePlayer()); }

    @Test void noPawnsAndInitialPositionHaveNoPassedPawnBonus() {
        assertEquals(0, white(board()));
        assertEquals(0, white(Board.createStandardBoard()));
        assertEquals(0, PassedPawnAnalyzer.score(Board.createStandardBoard().blackPlayer()));
    }

    @Test void advancementAndColourReflectionUseTheSameRelativeRank() {
        int[] expected = {10, 20, 35, 60, 100, 160};
        for (int rank = 2; rank <= 7; rank++) {
            Board white = board(pawn(Alliance.WHITE, "d" + rank));
            Board black = board(pawn(Alliance.BLACK, "d" + (9 - rank)));
            assertEquals(expected[rank - 2], white(white));
            assertEquals(expected[rank - 2], PassedPawnAnalyzer.score(black.blackPlayer()));
        }
    }

    @Test void enemyPawnsAheadOnEachRelevantFilePreventPassedStatus() {
        for (String square : new String[]{"c5", "c7", "d5", "d7", "e5", "e7"}) {
            assertEquals(0, white(board(pawn(Alliance.WHITE, "d4"), pawn(Alliance.BLACK, square))), square);
        }
    }

    @Test void enemyPawnsBehindOrLevelAndDistantFilesDoNotPreventPassedStatus() {
        for (String square : new String[]{"c3", "c4", "d3", "e3", "e4", "b7", "f7"}) {
            assertEquals(35, white(board(pawn(Alliance.WHITE, "d4"), pawn(Alliance.BLACK, square))), square);
        }
    }

    @Test void edgeFilesDoNotWrapAroundTheBoard() {
        assertEquals(35, white(board(pawn(Alliance.WHITE, "a4"), pawn(Alliance.BLACK, "h5"))));
        assertEquals(35, white(board(pawn(Alliance.WHITE, "h4"), pawn(Alliance.BLACK, "a5"))));
        assertEquals(0, white(board(pawn(Alliance.WHITE, "a4"), pawn(Alliance.BLACK, "b5"))));
        assertEquals(0, white(board(pawn(Alliance.WHITE, "h4"), pawn(Alliance.BLACK, "g5"))));
    }

    @Test void onlyTheFrontmostFriendlyPawnOnAFileReceivesTheBonus() {
        assertEquals(100, white(board(pawn(Alliance.WHITE, "d4"), pawn(Alliance.WHITE, "d6"))));
        assertEquals(100, white(board(pawn(Alliance.WHITE, "d2"), pawn(Alliance.WHITE, "d4"), pawn(Alliance.WHITE, "d6"))));
        Board black = board(pawn(Alliance.BLACK, "d5"), pawn(Alliance.BLACK, "d3"));
        assertEquals(100, PassedPawnAnalyzer.score(black.blackPlayer()));
    }

    @Test void neighbouringPassedPawnsAreIndependent() {
        assertEquals(200, white(board(pawn(Alliance.WHITE, "c6"), pawn(Alliance.WHITE, "d6"))));
        assertEquals(100, white(board(pawn(Alliance.WHITE, "c6"), pawn(Alliance.WHITE, "d6"), pawn(Alliance.BLACK, "e7"))));
    }

    @Test void eitherColourPieceOnTheNextSquareReducesTheBonus() {
        Pawn pawn = pawn(Alliance.WHITE, "d6");
        int clear = white(board(pawn, new Knight(Alliance.BLACK, square("f3"))));
        assertEquals(97, clear); // One knight leaves phase 1/24.
        assertEquals(clear * 25 / 100, white(board(pawn, new Knight(Alliance.BLACK, square("d7")))));
        assertEquals(clear * 25 / 100, white(board(pawn, new Knight(Alliance.WHITE, square("d7")))));
    }

    @Test void aKingBlockadeAndABlockedPromotionSquareAreRecognized() {
        Board friendly = position(Alliance.WHITE, new King(Alliance.WHITE, square("d7"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), pawn(Alliance.WHITE, "d6"));
        Board enemy = position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("d7"), false, false), pawn(Alliance.WHITE, "d6"));
        assertEquals(25, white(friendly));
        assertEquals(25, white(enemy));
        assertEquals(40, white(board(pawn(Alliance.WHITE, "h7"))));
        assertEquals(40, PassedPawnAnalyzer.score(board(pawn(Alliance.BLACK, "h2")).blackPlayer()));
    }

    @Test void distantNonPawnBlockersDoNotTriggerTheImmediateBlockadeDiscount() {
        int clear = white(board(pawn(Alliance.WHITE, "d5"), new Knight(Alliance.BLACK, square("f3"))));
        assertEquals(clear, white(board(pawn(Alliance.WHITE, "d5"), new Knight(Alliance.BLACK, square("d7")))));
    }

    @Test void middlegameEndgameBlendAndPromotionClampingUseTheConfiguredValues() {
        assertEquals(100, white(material(0)));
        assertEquals(70, white(material(3)));
        assertEquals(40, white(material(6)));
        assertEquals(40, white(material(8)));
        assertEquals(40, PassedPawns.middlegame(6));
        assertEquals(100, PassedPawns.endgame(6));
    }

    private static Board material(int queens) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("h1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        builder.setPiece(pawn(Alliance.WHITE, "d6"));
        int[] squares = {0, 1, 2, 3, 4, 5, 8, 9};
        for (int i = 0; i < queens; i++) builder.setPiece(new Queen(Alliance.BLACK, squares[i]));
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    @Test void allPawnPairsAgreeWithAnIndependentAheadAndAdjacentFileDefinition() {
        for (int own = 8; own < 56; own++) {
            for (int enemy = 8; enemy < 56; enemy++) {
                if (own == enemy) continue;
                Board board = board(new Pawn(Alliance.WHITE, own), new Pawn(Alliance.BLACK, enemy));
                int expected = enemy / 8 < own / 8 && Math.abs(enemy % 8 - own % 8) <= 1
                        ? 0 : PassedPawns.endgame(8 - own / 8);
                if (own - 8 == square("h8")) expected = expected * 25 / 100;
                assertEquals(expected, white(board), own + "/" + enemy);
                Board reflected = board(new Pawn(Alliance.BLACK, own ^ 56), new Pawn(Alliance.WHITE, enemy ^ 56));
                assertEquals(expected, PassedPawnAnalyzer.score(reflected.blackPlayer()), "Black " + own + "/" + enemy);
            }
        }
    }

    @Test void diagnosticsAndEvaluationIncludeTheSameTermWithoutMutatingTheBoard() {
        Board board = FenUtilities.createGameFromFEN("7k/8/3P4/8/8/8/8/7K w - - 13 22");
        String before = FenUtilities.createFENFromGame(board);
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertEquals(100, details.white().passedPawns());
        assertEquals(0, details.black().passedPawns());
        assertEquals(242, details.score() - details.white().pawnRace() + details.black().pawnRace()); // Existing terms exclude the separate promotion-race reward.
        assertEquals(details.heuristicScore(), details.score());
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Passed pawns (support/phase/blockade adjusted): 100"));
        assertEquals(before, FenUtilities.createFENFromGame(board));
    }

    @Test void scoresAreIndependentOfWhoseTurnItIsAndIgnoreInvalidPawnRanks() {
        Board white = FenUtilities.createGameFromFEN("7k/8/3P4/8/8/8/8/7K w - - 0 1");
        Board black = FenUtilities.createGameFromFEN("7k/8/3P4/8/8/8/8/7K b - - 0 1");
        assertEquals(white(white), white(black));
        assertEquals(0, white(board(pawn(Alliance.WHITE, "a8"), pawn(Alliance.WHITE, "a1"))));
    }

    @Test void mateAndAutomaticDrawResultsStillOverridePassedPawnBonuses() {
        var evaluator = StandardBoardEvaluator.get();
        Board mate = FenUtilities.createGameFromFEN("k7/1Q6/2K5/3P4/8/8/8/8 b - - 0 1");
        assertTrue(evaluator.breakdown(mate, 0).white().passedPawns() > 0);
        assertEquals(1_000_003, evaluator.evaluate(mate, 3));
        Board draw = FenUtilities.createGameFromFEN("7k/8/3P4/8/8/8/8/7K w - - 150 76");
        assertEquals(100, evaluator.breakdown(draw, 0).white().passedPawns());
        assertEquals(0, evaluator.evaluate(draw, 0));
    }
}
