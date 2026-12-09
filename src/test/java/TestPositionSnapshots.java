import engine.Alliance;
import engine.player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestPositionSnapshots {
    @Test
    void offBoardLookupsRemainEmptyAndEveryStoredPieceUsesItsSquare() {
        Board board = Board.createStandardBoard();
        for (int coordinate : new int[]{Integer.MIN_VALUE, -8, -1, 64, 72, Integer.MAX_VALUE}) {
            assertNull(board.getPiece(coordinate));
        }
        for (Piece piece : board.getAllPieces()) assertSame(piece, board.getPiece(piece.getPiecePosition()));
    }

    @Test
    void reusingBuilderCannotChangeExistingPositionOrCachedMoves() {
        Board.Builder builder = new Board.Builder()
                .setPiece(new King(Alliance.WHITE, square("e1"), false, false))
                .setPiece(new King(Alliance.BLACK, square("e8"), false, false))
                .setMoveMaker(Alliance.WHITE);
        Board original = builder.build();
        String diagram = original.toString();
        List<Move> originalMoves = new ArrayList<>(original.whitePlayer().getLegalMoves());
        builder.setPiece(new Pawn(Alliance.WHITE, square("a2")));
        Board later = builder.build();

        assertNull(original.getPiece(square("a2")));
        assertEquals(diagram, original.toString());
        assertEquals(1, original.getWhitePieces().size());
        assertEquals(originalMoves, new ArrayList<>(original.whitePlayer().getLegalMoves()));
        assertNotNull(later.getPiece(square("a2")));
        assertEquals(2, later.getWhitePieces().size());
    }

    @Test
    void storedPieceAndMoveCollectionsRejectExternalMutation() {
        Board board = Board.createStandardBoard();
        assertThrows(UnsupportedOperationException.class, () -> board.getWhitePieces().clear());
        assertThrows(UnsupportedOperationException.class, () -> board.getBlackPieces().clear());
        assertThrows(UnsupportedOperationException.class, () -> board.currentPlayer().getLegalMoves().clear());
        assertEquals(32, board.getAllPieces().size());
        assertEquals(20, board.currentPlayer().getLegalMoves().size());
    }

    @Test
    void combinedPieceCollectionCannotMutatePosition() {
        Board board = Board.createStandardBoard();
        try {
            board.getAllPieces().clear();
        } catch (UnsupportedOperationException expected) {
            // An immutable result or a detached copy both protect the position.
        }
        assertEquals(32, board.getAllPieces().size());
    }

    @Test
    void combinedMoveCollectionPreservesSideOrderAndCannotMutateStoredMoves() {
        Board board = Board.createStandardBoard();
        List<Move> white = List.copyOf(board.whitePlayer().getLegalMoves()), black = List.copyOf(board.blackPlayer().getLegalMoves());
        List<Move> expected = new ArrayList<>(white);
        expected.addAll(black);
        var combined = board.getAllLegalMoves();
        assertIterableEquals(expected, combined);
        combined.clear();
        assertIterableEquals(white, board.whitePlayer().getLegalMoves());
        assertIterableEquals(black, board.blackPlayer().getLegalMoves());
        assertIterableEquals(expected, board.getAllLegalMoves());
    }

    @TestFactory
    Stream<DynamicTest> normalAndSpecialMovesRestoreExactPosition() {
        record Case(String name, String fen, String move) {}
        return Stream.of(
                new Case("white pawn jump", "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1", "e2e4"),
                new Case("black pawn jump", "4k3/4p3/8/8/8/8/8/4K3 b - - 0 1", "e7e5"),
                new Case("ordinary capture", "4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1", "e4d5"),
                new Case("white kingside castle", "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1", "e1g1"),
                new Case("white queenside castle", "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1", "e1c1"),
                new Case("black kingside castle", "r3k2r/8/8/8/8/8/8/4K3 b kq - 0 1", "e8g8"),
                new Case("black queenside castle", "r3k2r/8/8/8/8/8/8/4K3 b kq - 0 1", "e8c8"),
                new Case("white en passant left", "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6"),
                new Case("white en passant right", "4k3/8/8/4Pp2/8/8/8/4K3 w - f6 0 1", "e5f6"),
                new Case("black en passant left", "4k3/8/8/8/3Pp3/8/8/4K3 b - d3 0 1", "e4d3"),
                new Case("black en passant right", "4k3/8/8/8/4pP2/8/8/4K3 b - f3 0 1", "e4f3")
        ).map(c -> DynamicTest.dynamicTest(c.name(), () -> {
            Board before = fen(c.fen());
            Move move = move(before, c.move());
            MoveTransition result = before.currentPlayer().makeMove(move);
            assertTrue(result.getMoveStatus().isDone());
            assertNotSame(before, result.getToBoard());
            assertSame(before, result.getToBoard().currentPlayer().unMakeMove(move).getToBoard());
        }));
    }

    @Test
    void undoOfQuietMoveRestoresEnPassantAndPreviousTransition() {
        Board before = play(Board.createStandardBoard(), "e2e4", "a7a6", "e4e5", "d7d5");
        assertTrue(legal(before, "e5d6"));
        Move previousTransition = before.getTransitionMove();
        Pawn enPassantPawn = before.getEnPassantPawn();
        Move knightMove = move(before, "g1f3");
        Board after = before.currentPlayer().makeMove(knightMove).getToBoard();
        assertNull(after.getEnPassantPawn(), "En-passant opportunity expires after a quiet move");
        Board restored = after.currentPlayer().unMakeMove(knightMove).getToBoard();
        assertSame(before, restored);
        assertSame(enPassantPawn, restored.getEnPassantPawn());
        assertSame(previousTransition, restored.getTransitionMove());
        assertTrue(legal(restored, "e5d6"));
    }

    @Test
    void undoSequenceRestoresEveryHistoricalSnapshot() {
        List<Board> history = new ArrayList<>();
        List<Move> moves = new ArrayList<>();
        Board board = Board.createStandardBoard();
        for (String notation : List.of("g1f3", "g8f6", "f3g1", "f6g8", "g1f3")) {
            history.add(board);
            Move move = move(board, notation);
            moves.add(move);
            board = play(board, notation);
        }
        for (int i = moves.size() - 1; i >= 0; i--) {
            board = board.currentPlayer().unMakeMove(moves.get(i)).getToBoard();
            assertSame(history.get(i), board, "Undo must preserve each position in a repeated-move sequence");
        }
    }

    @Test
    void illegalOrWrongColourMoveLeavesPositionUntouched() {
        Board board = Board.createStandardBoard();
        for (String notation : List.of("e2e6", "e7e5", "e1e2")) {
            MoveTransition result = board.currentPlayer().makeMove(move(board, notation));
            assertFalse(result.getMoveStatus().isDone());
            assertSame(board, result.getToBoard());
        }
    }

    @Test
    void enPassantCannotExposeKingAlongTheCapturedPawnsRank() {
        Board board = fen("8/8/8/r4pPK/8/8/8/k7 w - f6 0 1");
        assertFalse(board.currentPlayer().isInCheck());
        Move candidate = move(board, "g5f6");
        assertInstanceOf(Move.PawnEnPassantAttack.class, candidate);
        MoveTransition result = board.currentPlayer().makeMove(candidate);
        assertEquals(Move.MoveStatus.LEAVES_PLAYER_IN_CHECK, result.getMoveStatus());
        assertSame(board, result.getToBoard());
    }

    @Test
    void staleMoveObjectCannotRollBackUnrelatedMoves() {
        Board original = Board.createStandardBoard();
        Move stalePawnMove = move(original, "e2e4");
        Board current = play(original, "g1f3", "g8f6");
        // The e2 pawn is unchanged, so coordinate/piece equality alone cannot identify this stale move.
        assertNotSame(current, stalePawnMove.getBoard());
        MoveTransition result = current.currentPlayer().makeMove(stalePawnMove);
        assertFalse(result.getMoveStatus().isDone(), "A move owned by an older position must be rejected");
        assertSame(current, result.getToBoard());
        assertNotNull(result.getToBoard().getPiece(square("f3")));
        assertNotNull(result.getToBoard().getPiece(square("f6")));
    }

    @Test
    void pinnedPieceCannotExposeItsKing() {
        Board board = fen("k3r3/8/8/8/8/8/4R3/4K3 w - - 0 1");
        MoveTransition result = board.currentPlayer().makeMove(move(board, "e2f2"));
        assertEquals(Move.MoveStatus.LEAVES_PLAYER_IN_CHECK, result.getMoveStatus());
        assertSame(board, result.getToBoard());
    }
}
