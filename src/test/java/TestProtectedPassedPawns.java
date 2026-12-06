import engine.Alliance;
import engine.ai.evaluation.PassedPawnAnalyzer;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.config.EvaluationConfig.PassedPawns;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestProtectedPassedPawns {
    private static Pawn pawn(Alliance side, String square) { return new Pawn(side, square(square)); }
    private static Board board(Piece... pieces) {
        Board.Builder builder = new Board.Builder().setPiece(new King(Alliance.WHITE, square("h1"), false, false))
                .setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }
    private static int score(Board board) { return PassedPawnAnalyzer.score(board.whitePlayer()); }

    @Test void leftRightOrTwoSupportersAwardOnlyOneBonusPerPasser() {
        int one = PassedPawns.endgame(6) + PassedPawns.PROTECTED_ENDGAME_BONUS + PassedPawns.endgame(5);
        assertEquals(one, score(board(pawn(Alliance.WHITE, "d6"), pawn(Alliance.WHITE, "c5"))));
        assertEquals(one, score(board(pawn(Alliance.WHITE, "d6"), pawn(Alliance.WHITE, "e5"))));
        assertEquals(one + PassedPawns.endgame(5), score(board(pawn(Alliance.WHITE, "d6"),
                pawn(Alliance.WHITE, "c5"), pawn(Alliance.WHITE, "e5"))));
    }

    @Test void sameRankAheadSameFileEnemyAndNonPawnPiecesDoNotProvidePawnSupport() {
        for (Piece other : List.of(pawn(Alliance.WHITE, "c6"), pawn(Alliance.WHITE, "c7"),
                pawn(Alliance.WHITE, "d5"), pawn(Alliance.BLACK, "c5"), new Knight(Alliance.WHITE, square("c5")))) {
            Board board = board(pawn(Alliance.WHITE, "d6"), other);
            // No support increment for d6. Account for the other pawn's own score/support.
            int expected = PassedPawns.endgame(6);
            if (other.getPieceAlliance() == Alliance.WHITE && other.getPieceType() == Piece.PieceType.PAWN
                    && other.getPiecePosition() % 8 != square("d6") % 8) {
                expected += PassedPawns.endgame(8 - other.getPiecePosition() / 8);
                // c7 does not defend d6; instead d6 defends c7, which earns its own single increment.
                if (other.getPiecePosition() == square("c7")) expected += PassedPawns.PROTECTED_ENDGAME_BONUS;
            }
            if (other instanceof Knight) expected = (PassedPawns.middlegame(6) + 23 * PassedPawns.endgame(6)) / 24;
            assertEquals(expected, score(board), other.toString());
        }
    }

    @Test void supportDoesNotOverridePassedStatusOrFrontmostSelection() {
        assertEquals(PassedPawns.endgame(5), score(board(pawn(Alliance.WHITE, "d6"), pawn(Alliance.WHITE, "c5"), pawn(Alliance.BLACK, "e7"))));
        assertEquals(PassedPawns.endgame(6) + PassedPawns.endgame(3), score(board(pawn(Alliance.WHITE, "d6"),
                pawn(Alliance.WHITE, "d4"), pawn(Alliance.WHITE, "c3"))));
        // The supporting c5 pawn need not itself be passed: b6 prevents that, but does not stop the d6 passer.
        assertEquals(PassedPawns.endgame(6) + PassedPawns.PROTECTED_ENDGAME_BONUS,
                score(board(pawn(Alliance.WHITE, "d6"), pawn(Alliance.WHITE, "c5"), pawn(Alliance.BLACK, "b6"))));
    }

    @Test void friendlyPawnPairsMatchIndependentGeometryAcrossBothColoursAndEdges() {
        for (int first = 8; first < 56; first++) {
            for (int second = first + 1; second < 56; second++) {
                Board white = board(new Pawn(Alliance.WHITE, first), new Pawn(Alliance.WHITE, second));
                int expected = pairReference(white, first, second);
                assertEquals(expected, score(white), first + "/" + second);
                Board black = board(new Pawn(Alliance.BLACK, first ^ 56), new Pawn(Alliance.BLACK, second ^ 56));
                assertEquals(expected, PassedPawnAnalyzer.score(black.blackPlayer()), "Black " + first + "/" + second);
            }
        }
    }

    private static int pairReference(Board board, int first, int second) {
        int total = 0;
        for (int pawn : new int[]{first, second}) {
            int other = pawn == first ? second : first;
            if (pawn % 8 == other % 8 && other / 8 < pawn / 8) continue;
            int bonus = PassedPawns.endgame(8 - pawn / 8);
            if (other / 8 == pawn / 8 + 1 && Math.abs(other % 8 - pawn % 8) == 1) bonus += PassedPawns.PROTECTED_ENDGAME_BONUS;
            if (board.getPiece(pawn - 8) != null) bonus = bonus * PassedPawns.BLOCKED_PERCENT / 100;
            total += bonus;
        }
        return total;
    }

    @Test void invalidSupporterRanksDoNotGiveProtection() {
        assertEquals(PassedPawns.endgame(2), score(board(pawn(Alliance.WHITE, "d2"), pawn(Alliance.WHITE, "c1"))));
        assertEquals(PassedPawns.endgame(7), score(board(pawn(Alliance.WHITE, "d7"), pawn(Alliance.WHITE, "c8"))));
    }

    @Test void phaseAndImmediateBlockadeApplyToTheCombinedBonus() {
        Pawn passer = pawn(Alliance.WHITE, "d6"), support = pawn(Alliance.WHITE, "c5");
        int blended = (PassedPawns.middlegame(6) + PassedPawns.PROTECTED_MIDDLEGAME_BONUS
                + 23 * (PassedPawns.endgame(6) + PassedPawns.PROTECTED_ENDGAME_BONUS)) / 24;
        int supporter = (PassedPawns.middlegame(5) + 23 * PassedPawns.endgame(5)) / 24;
        assertEquals(blended + supporter, score(board(passer, support, new Knight(Alliance.BLACK, square("f3")))));
        assertEquals(blended * PassedPawns.BLOCKED_PERCENT / 100 + supporter,
                score(board(passer, support, new Knight(Alliance.BLACK, square("d7")))));
        assertEquals(blended * PassedPawns.BLOCKED_PERCENT / 100 + supporter,
                score(board(passer, support, new Knight(Alliance.WHITE, square("d7")))));
    }

    @Test void pinnedPawnSupportIsGeometricAndRemainsEligible() {
        Board root = FenUtilities.createGameFromFEN("2r4k/8/3P4/2P5/8/8/8/2K5 w - - 0 1");
        int phase = 2;
        int expected = ((PassedPawns.middlegame(6) + PassedPawns.PROTECTED_MIDDLEGAME_BONUS) * phase
                + (PassedPawns.endgame(6) + PassedPawns.PROTECTED_ENDGAME_BONUS) * (24 - phase)) / 24
                + (PassedPawns.middlegame(5) * phase + PassedPawns.endgame(5) * (24 - phase)) / 24;
        assertEquals(expected, score(root));
    }

    @Test void fullAndHalfMaterialBlendBothProtectionWeights() {
        for (int queens : new int[]{3, 6, 8}) {
            Board.Builder builder = new Board.Builder().setPiece(new King(Alliance.WHITE, square("h1"), false, false))
                    .setPiece(new King(Alliance.BLACK, square("h8"), false, false))
                    .setPiece(pawn(Alliance.WHITE, "d6")).setPiece(pawn(Alliance.WHITE, "c5"));
            int[] squares = {0, 1, 2, 3, 4, 5, 8, 9};
            for (int i = 0; i < queens; i++) builder.setPiece(new Queen(Alliance.BLACK, squares[i]));
            int phase = Math.min(24, queens * 4);
            int expected = ((PassedPawns.middlegame(6) + PassedPawns.PROTECTED_MIDDLEGAME_BONUS) * phase
                    + (PassedPawns.endgame(6) + PassedPawns.PROTECTED_ENDGAME_BONUS) * (24 - phase)) / 24
                    + (PassedPawns.middlegame(5) * phase + PassedPawns.endgame(5) * (24 - phase)) / 24;
            assertEquals(expected, score(builder.setMoveMaker(Alliance.WHITE).build()));
        }
    }

    @Test void moveAndUndoRestoreTheOriginalSupportState() {
        Board root = FenUtilities.createGameFromFEN("7k/8/3P4/2P5/8/8/8/7K w - - 0 1");
        int before = score(root);
        var move = move(root, "d6d7");
        var transition = root.currentPlayer().makeMove(move);
        assertTrue(transition.getMoveStatus().isDone());
        Board child = transition.getToBoard();
        assertEquals(PassedPawns.endgame(7) + PassedPawns.endgame(5), score(child));
        assertSame(root, child.currentPlayer().unMakeMove(move).getToBoard());
        assertEquals(before, score(root));
    }

    @Test void diagnosticsColourTurnAndTerminalResultsRemainConsistent() throws Exception {
        var evaluator = StandardBoardEvaluator.get();
        int expected = PassedPawns.endgame(6) + PassedPawns.endgame(5) + PassedPawns.PROTECTED_ENDGAME_BONUS;
        StringBuilder report = new StringBuilder("Protected passer bonuses MG/EG=" + PassedPawns.PROTECTED_MIDDLEGAME_BONUS
                + "/" + PassedPawns.PROTECTED_ENDGAME_BONUS + "; one increment before phase/blockade.\n");
        for (String fen : List.of("7k/8/3P4/2P5/8/8/8/7K w - - 13 22", "7k/8/3P4/2P5/8/8/8/7K b - - 13 22",
                "7k/8/8/8/2p5/3p4/8/7K b - - 13 22")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            String before = FenUtilities.createFENFromGame(board);
            var details = evaluator.breakdown(board, 0);
            int value = fen.contains("P") ? details.white().passedPawns() : details.black().passedPawns();
            assertEquals(expected, value);
            assertEquals(details.heuristicScore(), details.score());
            assertTrue(evaluator.evaluationDetails(board, 0).contains("Passed pawns (support/phase/blockade adjusted): " + expected));
            assertEquals(before, FenUtilities.createFENFromGame(board));
            report.append(fen).append(" | passed pawns before/after=").append(expected - PassedPawns.PROTECTED_ENDGAME_BONUS)
                    .append('/').append(value).append('\n');
        }
        Board draw = FenUtilities.createGameFromFEN("7k/8/3P4/2P5/8/8/8/7K w - - 150 76");
        assertEquals(expected, evaluator.breakdown(draw, 0).white().passedPawns());
        assertEquals(0, evaluator.evaluate(draw, 0));
        Board mate = FenUtilities.createGameFromFEN("k7/1Q6/2K5/3P4/2P5/8/8/8 b - - 0 1");
        assertTrue(evaluator.breakdown(mate, 0).white().passedPawns() > 0);
        assertEquals(1_000_003, evaluator.evaluate(mate, 3));
        Files.writeString(Path.of("target/protected-passers-evaluation.txt"), report);
    }
}
