import application.GameSession;
import engine.Alliance;
import engine.ai.evaluation.KingPositionEvaluator;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.pieces.King;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestCastlingEvaluation {
    private static final StandardBoardEvaluator EVALUATOR = StandardBoardEvaluator.get();

    private static Board withCastledFlag(Board board, Alliance side, boolean castled) {
        Board.Builder builder = new Board.Builder();
        for (Piece piece : board.getAllPieces()) {
            if (piece instanceof King king && king.getPieceAlliance() == side) {
                piece = new King(side, king.getPiecePosition(), king.isFirstMove(), castled,
                        king.isKingSideCastleCapable(), king.isQueenSideCastleCapable());
            }
            builder.setPiece(piece);
        }
        return builder.setMoveMaker(board.currentPlayer().getAlliance()).setEnPassantPawn(board.getEnPassantPawn())
                .setMoveTransition(board.getTransitionMove()).setClocks(board.getHalfMoveClock(), board.getFullMoveNumber()).build();
    }

    @TestFactory Stream<DynamicTest> historicalFlagCannotAddPointsAtAnyMaterialPhase() {
        List<DynamicTest> tests = new ArrayList<>();
        for (String fen : List.of("r2q1rk1/ppp2ppp/2npbn2/8/2B1P3/2NP1N2/PPP2PPP/R2Q1RK1 w - - 2 9",
                "6k1/8/8/3q4/8/8/5PPP/5RK1 w - - 0 1",
                "6k1/8/8/8/8/8/8/5RK1 w - - 0 1")) {
            for (Alliance side : Alliance.values()) {
                tests.add(DynamicTest.dynamicTest(side + " " + fen, () -> {
                    Board original = FenUtilities.createGameFromFEN(fen), historical = withCastledFlag(original, side, true);
                    assertFalse(side.choosePlayerByAlliance(original.whitePlayer(), original.blackPlayer()).isCastled());
                    assertTrue(side.choosePlayerByAlliance(historical.whitePlayer(), historical.blackPlayer()).isCastled());
                    assertEquals(FenUtilities.createFENFromGame(original), FenUtilities.createFENFromGame(historical));
                    assertEquals(EVALUATOR.breakdown(original, 0), EVALUATOR.breakdown(historical, 0));
                    assertEquals(EVALUATOR.evaluate(original, 3), EVALUATOR.evaluate(historical, 3));
                }));
            }
        }
        return tests.stream();
    }

    @TestFactory Stream<DynamicTest> realCastlesPreserveRulesHistoryAndExactUndo() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (boolean kingSide : List.of(false, true)) {
                tests.add(DynamicTest.dynamicTest(side + " " + (kingSide ? "O-O" : "O-O-O"), () -> {
                    Board before = FenUtilities.createGameFromFEN("r3k2r/8/8/8/8/8/8/R3K2R "
                            + (side.isWhite() ? "w" : "b") + " KQkq - 0 1");
                    String rank = side.isWhite() ? "1" : "8";
                    GameSession session = new GameSession(before);
                    assertTrue(session.applyMove(move(before, "e" + rank + (kingSide ? "g" : "c") + rank)).getMoveStatus().isDone());
                    Board after = session.getBoard();
                    var player = side.choosePlayerByAlliance(after.whitePlayer(), after.blackPlayer());
                    assertTrue(player.isCastled());
                    assertFalse(player.isKingSideCastleCapable());
                    assertFalse(player.isQueenSideCastleCapable());
                    assertEquals(Piece.PieceType.KING, after.getPiece(square((kingSide ? "g" : "c") + rank)).getPieceType());
                    assertEquals(Piece.PieceType.ROOK, after.getPiece(square((kingSide ? "f" : "d") + rank)).getPieceType());
                    Board samePlacement = withCastledFlag(after, side, false);
                    assertEquals(EVALUATOR.breakdown(samePlacement, 0), EVALUATOR.breakdown(after, 0));
                    assertEquals(1, after.getHalfMoveClock());
                    assertEquals(side.isBlack() ? 2 : 1, after.getFullMoveNumber());
                    assertTrue(session.undoLastMove());
                    assertSame(before, session.getBoard());
                    assertFalse(side.choosePlayerByAlliance(session.getBoard().whitePlayer(), session.getBoard().blackPlayer()).isCastled());
                    assertTrue(session.getMoves().isEmpty());
                }));
            }
        }
        return tests.stream();
    }

    @Test void currentShelterStillDistinguishesProtectedAndExposedKings() {
        Board sheltered = FenUtilities.createGameFromFEN("1q5k/8/8/8/8/8/5PPP/6K1 w - - 0 1");
        Board exposed = FenUtilities.createGameFromFEN("1q5k/8/8/8/8/5PPP/8/6K1 w - - 0 1");
        var protectedScore = EVALUATOR.breakdown(sheltered, 0).white();
        var exposedScore = EVALUATOR.breakdown(exposed, 0).white();
        assertTrue(protectedScore.pawnShield() > exposedScore.pawnShield());
        assertEquals(protectedScore, EVALUATOR.breakdown(withCastledFlag(sheltered, Alliance.WHITE, true), 0).white());
        assertEquals(exposedScore, EVALUATOR.breakdown(withCastledFlag(exposed, Alliance.WHITE, true), 0).white());
        assertFalse(EVALUATOR.evaluationDetails(sheltered, 0).contains("Castling:"));
    }

    @Test void endgameActivityDoesNotDependOnCastlingHistory() {
        Board board = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/8/5RK1 w - - 0 1");
        Board historical = withCastledFlag(board, Alliance.WHITE, true);
        King active = new King(Alliance.WHITE, square("e4"), false, false, false, false);
        assertTrue(KingPositionEvaluator.bonus(historical, active)
                > KingPositionEvaluator.bonus(historical, historical.whitePlayer().getPlayerKing()));
        assertEquals(EVALUATOR.evaluate(board, 0), EVALUATOR.evaluate(historical, 0));
    }
}
