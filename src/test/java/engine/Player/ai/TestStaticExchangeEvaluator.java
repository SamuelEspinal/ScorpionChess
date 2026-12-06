package engine.Player.ai;

import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestStaticExchangeEvaluator {
    private static Board board(Piece... extras) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("h1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        for (Piece piece : extras) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    @Test void undefendedAndDefendedPawnCapturesHaveDifferentMaterialOutcomes() {
        Piece queen = new Queen(Alliance.WHITE, square("d1")), pawn = new Pawn(Alliance.BLACK, square("d5"));
        assertEquals(100, StaticExchangeEvaluator.estimate(move(board(queen, pawn), "d1d5")));
        assertEquals(-800, StaticExchangeEvaluator.estimate(move(board(queen, pawn,
                new Rook(Alliance.BLACK, square("d8"))), "d1d5")));
    }

    @Test void equalRookExchangeIsNeutral() {
        Board board = board(new Rook(Alliance.WHITE, square("d1")), new Rook(Alliance.BLACK, square("d5")),
                new Pawn(Alliance.BLACK, square("e6")));
        assertEquals(0, StaticExchangeEvaluator.estimate(move(board, "d1d5")));
    }

    @Test void winningPawnCaptureAccountsForItsOwnRecapture() {
        Board board = board(new Pawn(Alliance.WHITE, square("e4")), new Queen(Alliance.BLACK, square("d5")),
                new Pawn(Alliance.BLACK, square("e6")));
        assertEquals(800, StaticExchangeEvaluator.estimate(move(board, "e4d5")));
    }

    @Test void opponentMayDeclineALosingRecapture() {
        Board board = board(new Pawn(Alliance.WHITE, square("e4")), new Pawn(Alliance.BLACK, square("d5")),
                new Queen(Alliance.BLACK, square("e6")), new Rook(Alliance.WHITE, square("d1")));
        assertEquals(100, StaticExchangeEvaluator.estimate(move(board, "e4d5")));
    }

    @Test void choosesTheLeastValuableLegalRecapturer() {
        Board board = board(new Rook(Alliance.WHITE, square("d1")), new Bishop(Alliance.WHITE, square("g2")),
                new Pawn(Alliance.BLACK, square("d5")), new Pawn(Alliance.BLACK, square("e6")),
                new Queen(Alliance.BLACK, square("e5")));
        assertEquals(-400, StaticExchangeEvaluator.estimate(move(board, "d1d5")));
    }

    @Test void movingAnAttackerRevealsTheDefenderBehindIt() {
        Piece rook = new Rook(Alliance.WHITE, square("d2")), pawn = new Pawn(Alliance.BLACK, square("d5"));
        Piece defender = new Rook(Alliance.BLACK, square("d8"));
        assertEquals(-400, StaticExchangeEvaluator.estimate(move(board(rook, pawn, defender), "d2d5")));
        assertEquals(100, StaticExchangeEvaluator.estimate(move(board(rook, pawn, defender,
                new Queen(Alliance.WHITE, square("d1"))), "d2d5")));
    }

    @Test void pinnedRecapturerIsExcluded() {
        Board board = position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("f8"), false, false), new Queen(Alliance.WHITE, square("d1")),
                new Rook(Alliance.WHITE, square("f1")), new Pawn(Alliance.BLACK, square("d5")),
                new Knight(Alliance.BLACK, square("f6")));
        assertEquals(100, StaticExchangeEvaluator.estimate(move(board, "d1d5")));
    }

    @Test void kingRecaptureMustNotEnterAnAttackedSquare() {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("h1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("e6"), false, false));
        builder.setPiece(new Rook(Alliance.WHITE, square("d1")));
        builder.setPiece(new Pawn(Alliance.BLACK, square("d5")));
        Board exposed = builder.setMoveMaker(Alliance.WHITE).build();
        assertEquals(-400, StaticExchangeEvaluator.estimate(move(exposed, "d1d5")));
        Board protectedTarget = builder.setPiece(new Bishop(Alliance.WHITE, square("g2"))).build();
        assertEquals(100, StaticExchangeEvaluator.estimate(move(protectedTarget, "d1d5")));
    }

    @Test void enPassantUsesTheLandingSquareAndActualRemovedPawn() {
        Board board = FenUtilities.createGameFromFEN("3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2");
        assertEquals(0, StaticExchangeEvaluator.estimate(move(board, "e5d6")));
    }

    @Test void enPassantExposingTheKingIsRejected() {
        Board board = FenUtilities.createGameFromFEN("k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 2");
        assertNull(StaticExchangeEvaluator.estimate(move(board, "e5d6")));
    }

    @TestFactory Stream<DynamicTest> promotionTypesIncludeTheirMaterialGain() {
        return Stream.of(Piece.PieceType.QUEEN, Piece.PieceType.ROOK, Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT)
                .map(type -> DynamicTest.dynamicTest(type.toString(), () -> {
                    Board board = FenUtilities.createGameFromFEN("7k/P7/8/8/8/8/8/7K w - - 0 1");
                    Move move = Move.MoveFactory.createMove(board, square("a7"), square("a8"), type);
                    assertEquals(type.getPieceValue() - 100, StaticExchangeEvaluator.estimate(move));
                }));
    }

    @Test void capturedPromotionAccountsForBothTheRookAndTheLostPromotedPiece() {
        Board board = FenUtilities.createGameFromFEN("1rr4k/P7/8/8/8/8/8/7K w - - 0 1");
        assertEquals(400, StaticExchangeEvaluator.estimate(move(board, "a7b8")));
    }

    @Test void aRecapturingPawnCanPromoteDuringTheExchange() {
        Board board = board(new Rook(Alliance.WHITE, square("b2")), new Bishop(Alliance.BLACK, square("b1")),
                new Pawn(Alliance.BLACK, square("a2")));
        assertEquals(-1000, StaticExchangeEvaluator.estimate(move(board, "b2b1")));
    }

    @Test void illegalInitialCaptureHasNoEstimateAndQuietMovesHaveZero() {
        Board pinned = position(Alliance.WHITE, new King(Alliance.WHITE, square("e1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Rook(Alliance.WHITE, square("e2")),
                new Rook(Alliance.BLACK, square("e8")), new Pawn(Alliance.BLACK, square("d2")));
        assertNull(StaticExchangeEvaluator.estimate(move(pinned, "e2d2")));
        Board root = Board.createStandardBoard();
        assertEquals(0, StaticExchangeEvaluator.estimate(move(root, "e2e4")));
        assertThrows(IllegalArgumentException.class, () -> StaticExchangeEvaluator.estimate(null));
    }

    @Test void exchangeEvaluationIsReadOnlyAndPropagatesBudgetCancellation() {
        Board board = board(new Queen(Alliance.WHITE, square("d1")), new Pawn(Alliance.BLACK, square("d5")),
                new Rook(Alliance.BLACK, square("d8")));
        String fen = FenUtilities.createFENFromGame(board);
        AtomicInteger calls = new AtomicInteger();
        assertThrows(CancellationException.class, () -> StaticExchangeEvaluator.estimate(move(board, "d1d5"), () -> {
            if (calls.incrementAndGet() == 3) throw new CancellationException();
        }));
        assertEquals(fen, FenUtilities.createFENFromGame(board));
    }

    @Test void losingCapturesMoveBehindQuietMovesWithoutBeingDiscarded() {
        Board board = board(new Queen(Alliance.WHITE, square("d1")), new Pawn(Alliance.BLACK, square("d5")),
                new Rook(Alliance.BLACK, square("d8")));
        Move losing = move(board, "d1d5"), quiet = move(board, "d1e1");
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        List<Move> ordered = order.ordered(board, null, 0, move -> 0,
                move -> move.equals(losing) ? -800 : 0);
        assertTrue(ordered.indexOf(quiet) < ordered.indexOf(losing));
        assertEquals(board.currentPlayer().getLegalMoves().size(), ordered.size());
        assertEquals(losing, order.ordered(board, losing, 0, move -> 0,
                move -> move.equals(losing) ? -800 : 0).get(0));
    }

    @Test void exchangeOrderingPreservesSearchScoresAndLegalLines() throws Exception {
        String[] fixtures = {FenUtilities.START_FEN,
                "3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1",
                "3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1",
                "k7/8/1QK5/8/8/8/8/8 w - - 0 1",
                "7k/P7/8/8/8/8/8/7K w - - 0 1"};
        List<String> report = new ArrayList<>();
        for (String fen : fixtures) {
            Board board = FenUtilities.createGameFromFEN(fen);
            SearchLimits limits = new SearchLimits(3, 2_000_000, 120_000);
            SearchResult before = new IterativeSearch(System::nanoTime, 16_384, true, false).search(board, limits);
            SearchResult after = new IterativeSearch().search(board, limits);
            assertEquals(3, before.completedDepth());
            assertEquals(3, after.completedDepth());
            assertEquals(before.score(), after.score());
            Board cursor = board;
            for (Move move : after.principalVariation()) cursor = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move)).getToBoard();
            assertTrue(board.currentPlayer().makeMove(after.move()).getMoveStatus().isDone());
            report.add(fen + "\nSEE off: " + before.nodes() + "; on: " + after.nodes() + "; score: " + after.score()
                    + "; ms off/on: " + before.elapsedMillis() + "/" + after.elapsedMillis());
        }
        Files.write(Path.of("target/see-comparison.txt"), report);
    }
}
