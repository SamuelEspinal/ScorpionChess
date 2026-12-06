import engine.Alliance;
import engine.ai.evaluation.RookStructureAnalyzer;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestRookStructure {
    private static Rook rook(Alliance side, String square) { return new Rook(side, square(square)); }
    private static Pawn pawn(Alliance side, String square) { return new Pawn(side, square(square)); }

    private static Board board(Piece... pieces) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("g1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("g8"), false, false));
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static Board kingOffBackRank(Piece... pieces) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("g1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("g6"), false, false));
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static int white(Board board) { return RookStructureAnalyzer.score(board.whitePlayer()); }

    @Test void noRooksGiveNoActivityBonus() {
        assertEquals(0, white(board(new Queen(Alliance.WHITE, square("d4")))));
        assertEquals(0, RookStructureAnalyzer.score(board().blackPlayer()));
    }

    @Test void openSemiOpenAndClosedFilesUsePawnColoursExclusively() {
        Rook rook = rook(Alliance.WHITE, "d4");
        assertEquals(20, white(board(rook)));
        assertEquals(10, white(board(rook, pawn(Alliance.BLACK, "d7"))));
        assertEquals(0, white(board(rook, pawn(Alliance.WHITE, "d2"))));
        assertEquals(0, white(board(rook, pawn(Alliance.WHITE, "d2"), pawn(Alliance.BLACK, "d7"))));
    }

    @Test void pawnsAnywhereOnTheFileCountButAdjacentFilesDoNot() {
        Rook rook = rook(Alliance.WHITE, "d4");
        assertEquals(0, white(board(rook, pawn(Alliance.WHITE, "d6"))));
        assertEquals(10, white(board(rook, pawn(Alliance.BLACK, "d2"))));
        assertEquals(20, white(board(rook, pawn(Alliance.WHITE, "c4"), pawn(Alliance.BLACK, "e4"))));
    }

    @Test void nonPawnBlockersDoNotChangeThePawnDefinitionOfAnOpenFile() {
        assertEquals(20, white(board(rook(Alliance.WHITE, "d1"), new Knight(Alliance.WHITE, square("d2")),
                new Bishop(Alliance.BLACK, square("d6")))));
    }

    @Test void doubledRooksReceiveFileBonusesPlusOneUnblockedConnection() {
        Rook first = rook(Alliance.WHITE, "d1"), second = rook(Alliance.WHITE, "d3");
        assertEquals(50, white(board(first, second)));
        assertEquals(30, white(board(first, second, pawn(Alliance.BLACK, "d7"))));
        assertEquals(40, white(board(first, second, new Knight(Alliance.WHITE, square("d2")))));
    }

    @Test void additionalPromotedRooksAreScoredIndividually() {
        assertEquals(80, white(board(rook(Alliance.WHITE, "d1"), rook(Alliance.WHITE, "d3"), rook(Alliance.WHITE, "d5"))));
    }

    @Test void opposingRooksOnTheSameFileUseTheirOwnPawnPerspective() {
        Board open = board(rook(Alliance.WHITE, "d1"), rook(Alliance.BLACK, "d8"));
        assertEquals(20, white(open));
        assertEquals(20, RookStructureAnalyzer.score(open.blackPlayer()));
        Board semiOpen = board(rook(Alliance.WHITE, "d1"), rook(Alliance.BLACK, "d8"), pawn(Alliance.WHITE, "d2"));
        assertEquals(0, white(semiOpen));
        assertEquals(10, RookStructureAnalyzer.score(semiOpen.blackPlayer()));
    }

    @Test void seventhRankIsColourRelativeAndRequiresPurpose() {
        assertEquals(35, white(board(rook(Alliance.WHITE, "d7"))));
        assertEquals(35, RookStructureAnalyzer.score(board(rook(Alliance.BLACK, "d2")).blackPlayer()));
        assertEquals(20, white(board(rook(Alliance.WHITE, "d2"))));
        assertEquals(20, RookStructureAnalyzer.score(board(rook(Alliance.BLACK, "d7")).blackPlayer()));
        assertEquals(20, white(kingOffBackRank(rook(Alliance.WHITE, "d7"))));
    }

    @Test void seventhRankCanTargetAnEnemyPawnAfterTheKingLeavesItsBackRank() {
        assertEquals(35, white(kingOffBackRank(rook(Alliance.WHITE, "d7"), pawn(Alliance.BLACK, "f7"))));
        assertEquals(20, white(kingOffBackRank(rook(Alliance.WHITE, "d7"), pawn(Alliance.WHITE, "f7"))));
        assertEquals(20, white(kingOffBackRank(rook(Alliance.WHITE, "d7"), pawn(Alliance.BLACK, "f6"))));
    }

    @Test void eitherColourBlockerStopsTheHorizontalPawnTargetRay() {
        Rook rook = rook(Alliance.WHITE, "d7");
        Pawn target = pawn(Alliance.BLACK, "f7");
        assertEquals(20, white(kingOffBackRank(rook, target, new Knight(Alliance.WHITE, square("e7")))));
        assertEquals(20, white(kingOffBackRank(rook, target, new Knight(Alliance.BLACK, square("e7")))));
        assertEquals(35, white(kingOffBackRank(rook, target, new Knight(Alliance.WHITE, square("e7")), pawn(Alliance.BLACK, "c7"))));
    }

    @Test void seventhRankTargetsWorkInBothDirectionsAtTheEdges() {
        assertEquals(35, white(kingOffBackRank(rook(Alliance.WHITE, "a7"), pawn(Alliance.BLACK, "h7"))));
        assertEquals(35, white(kingOffBackRank(rook(Alliance.WHITE, "h7"), pawn(Alliance.BLACK, "a7"))));
    }

    @Test void seventhRankStacksWithFileScoreButNeverWithItself() {
        assertEquals(35, white(board(rook(Alliance.WHITE, "d7"), pawn(Alliance.BLACK, "c7"), pawn(Alliance.BLACK, "f7"))));
        assertEquals(25, white(board(rook(Alliance.WHITE, "d7"), pawn(Alliance.BLACK, "d6"))));
        assertEquals(15, white(board(rook(Alliance.WHITE, "d7"), pawn(Alliance.WHITE, "d2"))));
    }

    @Test void blackPawnTargetsAndBlockersReflectWhiteConditions() {
        Board clear = position(Alliance.BLACK, new King(Alliance.WHITE, square("g3"), false, false),
                new King(Alliance.BLACK, square("g8"), false, false), rook(Alliance.BLACK, "d2"), pawn(Alliance.WHITE, "f2"));
        Board blocked = position(Alliance.BLACK, new King(Alliance.WHITE, square("g3"), false, false),
                new King(Alliance.BLACK, square("g8"), false, false), rook(Alliance.BLACK, "d2"),
                pawn(Alliance.WHITE, "f2"), new Bishop(Alliance.BLACK, square("e2")));
        assertEquals(35, RookStructureAnalyzer.score(clear.blackPlayer()));
        assertEquals(20, RookStructureAnalyzer.score(blocked.blackPlayer()));
    }

    @Test void evaluationBreakdownAndReadOnlyScoringUseTheSameTerm() {
        Board board = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/8/3RK3 w - - 13 22");
        String before = FenUtilities.createFENFromGame(board);
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertEquals(20, details.white().rookActivity());
        assertEquals(0, details.black().rookActivity());
        assertEquals(details.heuristicScore(), details.score());
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Rook activity (files/seventh rank/connections): 20"));
        assertEquals(before, FenUtilities.createFENFromGame(board));
    }

    @Test void terminalScoresStillOverrideRookActivity() {
        var evaluator = StandardBoardEvaluator.get();
        Board mate = FenUtilities.createGameFromFEN("5R1k/6Q1/6K1/8/8/8/8/8 b - - 0 1");
        assertTrue(evaluator.breakdown(mate, 0).white().rookActivity() > 0);
        assertEquals(1_000_003, evaluator.evaluate(mate, 3));
        Board draw = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/8/5RK1 w - - 150 76");
        assertEquals(20, evaluator.breakdown(draw, 0).white().rookActivity());
        assertEquals(0, evaluator.evaluate(draw, 0));
    }
}
