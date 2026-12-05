import engine.Alliance;
import engine.Player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import pgn.PGNUtilities;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestPromotionRegression {
    private static final List<Piece.PieceType> TYPES = List.of(
            Piece.PieceType.QUEEN, Piece.PieceType.ROOK,
            Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT);

    @TestFactory
    Stream<DynamicTest> factoryAndPgnPreserveEveryPromotionChoice() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (boolean capture : List.of(false, true)) {
                for (Piece.PieceType type : TYPES) {
                    String name = side + " " + (capture ? "capture " : "quiet ") + type;
                    tests.add(DynamicTest.dynamicTest(name, () -> {
                        Board board = promotionPosition(side, capture);
                        String from = side.isWhite() ? (capture ? "b7" : "a7") : (capture ? "b2" : "a2");
                        String to = side.isWhite() ? "a8" : "a1";
                        String san = (capture ? "bx" : "") + to + "=" + type;
                        Move selected = Move.MoveFactory.createMove(board, square(from), square(to), type);
                        Move.PawnPromotion promotion = assertInstanceOf(Move.PawnPromotion.class, selected);
                        assertEquals(type, promotion.getPromotionPieceType());
                        assertEquals(capture, promotion.isAttack());
                        assertEquals(selected, PGNUtilities.createMove(board, san));

                        MoveTransition transition = board.currentPlayer().makeMove(selected);
                        assertTrue(transition.getMoveStatus().isDone());
                        Board after = transition.getToBoard();
                        assertNull(after.getPiece(square(from)));
                        assertEquals(type, after.getPiece(square(to)).getPieceType());
                        assertEquals(side, after.getPiece(square(to)).getPieceAlliance());
                        assertEquals(side.isWhite() ? Alliance.BLACK : Alliance.WHITE,
                                after.currentPlayer().getAlliance());
                        assertEquals(board.getAllPieces().size() - (capture ? 1 : 0),
                                after.getAllPieces().size());
                        assertSame(board, after.currentPlayer().unMakeMove(selected).getToBoard());
                        if (capture) {
                            assertEquals(Piece.PieceType.ROOK, selected.getAttackedPiece().getPieceType());
                        }
                        if (after.currentPlayer().isInCheck()) {
                            assertEquals(selected, PGNUtilities.createMove(board, san + "+"));
                        }
                    }));
                }
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> defaultPromotionRemainsQueenAndAlternativesHaveDistinctIdentity() {
        return Stream.of(Alliance.WHITE, Alliance.BLACK).map(side -> DynamicTest.dynamicTest(
                side + " promotion identities", () -> {
                    Board board = promotionPosition(side, false);
                    int from = square(side.isWhite() ? "a7" : "a2");
                    int to = square(side.isWhite() ? "a8" : "a1");
                    List<Move> promotions = board.currentPlayer().getLegalMoves().stream()
                            .filter(m -> m.getCurrentCoordinate() == from && m.getDestinationCoordinate() == to)
                            .toList();
                    assertEquals(4, promotions.size());
                    assertEquals(4, new HashSet<>(promotions).size());
                    Move.PawnPromotion defaultMove = assertInstanceOf(Move.PawnPromotion.class,
                            Move.MoveFactory.createMove(board, from, to));
                    assertEquals(Piece.PieceType.QUEEN, defaultMove.getPromotionPieceType());
                    for (Piece.PieceType invalid : List.of(Piece.PieceType.KING, Piece.PieceType.PAWN)) {
                        assertSame(Move.MoveFactory.getNullMove(),
                                Move.MoveFactory.createMove(board, from, to, invalid));
                    }
                }));
    }

    @Test
    void pgnAcceptsActualCheckmatingPromotion() {
        Board board = fen("7k/P7/6K1/8/8/8/8/8 w - - 0 1");
        Move move = PGNUtilities.createMove(board, "a8=Q#");
        assertInstanceOf(Move.PawnPromotion.class, move);
        Board after = board.currentPlayer().makeMove(move).getToBoard();
        assertTrue(after.currentPlayer().isInCheckMate());
    }

    @Test
    void malformedOrImpossiblePromotionNotationDoesNotProduceAMove() {
        Board board = promotionPosition(Alliance.WHITE, false);
        for (String san : List.of("", "a8=", "a8=K", "a8=P", "a0=Q", "a7=Q",
                "a8=Ngarbage", "a8=N++", "bxa8=N", "a8Q", "a8=q", "h8=N")) {
            assertSame(Move.MoveFactory.getNullMove(), PGNUtilities.createMove(board, san), san);
        }
    }

    @Test
    void capturePromotionRequiresCorrectOriginFileAndCaptureMarker() {
        Board board = promotionPosition(Alliance.WHITE, true);
        assertInstanceOf(Move.PawnPromotion.class, PGNUtilities.createMove(board, "bxa8=N"));
        for (String san : List.of("cxa8=N", "a8=N", "bxb8=N", "bxa8=K")) {
            assertSame(Move.MoveFactory.getNullMove(), PGNUtilities.createMove(board, san), san);
        }
    }

    @Test
    void promotionThatExposesOwnKingIsRejectedByPgnParser() {
        Board board = fen("k3rn2/4P3/8/8/8/8/8/4K3 w - - 0 1");
        for (Piece.PieceType type : TYPES) {
            Move candidate = Move.MoveFactory.createMove(board, square("e7"), square("f8"), type);
            assertInstanceOf(Move.PawnPromotion.class, candidate);
            assertFalse(board.currentPlayer().makeMove(candidate).getMoveStatus().isDone());
            assertSame(Move.MoveFactory.getNullMove(), PGNUtilities.createMove(board, "exf8=" + type));
        }
    }

    @Test
    void factoryCanInspectBothColoursButPlayerEnforcesTurn() {
        Board board = Board.createStandardBoard();
        Move blackMove = move(board, "e7e5");
        assertNotSame(Move.MoveFactory.getNullMove(), blackMove);
        assertTrue(board.blackPlayer().getLegalMoves().contains(blackMove));
        assertFalse(board.currentPlayer().makeMove(blackMove).getMoveStatus().isDone());
        assertSame(board, board.currentPlayer().makeMove(blackMove).getToBoard());
    }

    private static Board promotionPosition(Alliance side, boolean capture) {
        if (side.isWhite()) {
            return fen(capture
                    ? "r6k/1P6/8/8/8/8/8/7K w - - 0 1"
                    : "7k/P7/8/8/8/8/8/7K w - - 0 1");
        }
        return fen(capture
                ? "7k/8/8/8/8/8/1p6/R6K b - - 0 1"
                : "7k/8/8/8/8/8/p7/7K b - - 0 1");
    }
}
