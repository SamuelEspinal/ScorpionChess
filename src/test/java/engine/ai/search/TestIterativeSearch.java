package engine.ai.search;

import engine.ai.evaluation.StandardBoardEvaluator;

import engine.board.Board;
import engine.board.GameResult;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestIterativeSearch {
    private static SearchLimits depth(int depth) { return new SearchLimits(depth, 1_000_000, 60_000); }

    @Test void tinyNodeBudgetReturnsALegalUnscoredFallback() {
        Board root = Board.createStandardBoard();
        SearchResult result = new IterativeSearch().search(root, new SearchLimits(4, 1, 60_000));
        assertTrue(root.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
        assertEquals(0, result.completedDepth());
        assertNull(result.score());
        assertTrue(result.principalVariation().isEmpty());
        assertEquals(1, result.nodes());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, result.stopReason());
    }

    @Test void incompleteIterationNeverOverwritesTheLastCompletedResult() {
        Board root = Board.createStandardBoard();
        SearchResult first = new IterativeSearch().search(root, depth(1));
        SearchResult limited = new IterativeSearch().search(root, new SearchLimits(4, first.nodes() + 1, 60_000));
        assertEquals(1, limited.completedDepth());
        assertEquals(first.move(), limited.move());
        assertEquals(first.score(), limited.score());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, limited.stopReason());
    }

    @Test void deadlineCanBeTestedWithoutSleeping() {
        AtomicLong clock = new AtomicLong();
        SearchResult result = new IterativeSearch(() -> clock.getAndAdd(1_000_000))
                .search(Board.createStandardBoard(), new SearchLimits(4, 10000, 1));
        assertEquals(SearchResult.StopReason.TIME_LIMIT, result.stopReason());
        assertEquals(0, result.completedDepth());
        assertNull(result.score());
    }

    @Test void cancellationPropagatesInsteadOfReturningAPlayableResult() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> new IterativeSearch().search(Board.createStandardBoard(), depth(2)));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    @TestFactory Stream<DynamicTest> bothColoursAvoidAQueenCaptureWithALosingRecaptureAtDepthOne() {
        return Stream.of(
                new String[]{"3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1", "d5"},
                new String[]{"3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1", "d4"})
                .map(row -> DynamicTest.dynamicTest(row[1], () -> {
                    Board root = FenUtilities.createGameFromFEN(row[0]);
                    SearchResult result = new IterativeSearch().search(root, depth(1));
                    assertEquals(1, result.completedDepth());
                    assertNotEquals(square(row[1]), result.move().getDestinationCoordinate());
                    assertTrue(root.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
                }));
    }

    @Test void findsMateAndReturnsAReplayableImmutablePrincipalVariation() {
        Board root = FenUtilities.createGameFromFEN("k7/8/1QK5/8/8/8/8/8 w - - 0 1");
        SearchResult result = new IterativeSearch().search(root, depth(2));
        assertEquals(2, result.completedDepth());
        assertTrue(result.score() > 1_000_000);
        assertEquals(result.move(), result.principalVariation().get(0));
        Board cursor = root;
        for (Move move : result.principalVariation()) {
            Move rebound = PgnCodec.rebind(cursor, move);
            cursor = cursor.currentPlayer().makeMove(rebound).getToBoard();
        }
        assertEquals(GameResult.Reason.CHECKMATE, GameResult.forBoard(cursor).reason());
        assertThrows(UnsupportedOperationException.class, () -> result.principalVariation().clear());
    }

    @Test void alreadyTerminalPositionsReturnNoMove() {
        for (String fen : new String[]{"k7/1Q6/2K5/8/8/8/8/8 b - - 0 1", "k7/2Q5/2K5/8/8/8/8/8 b - - 0 1"}) {
            SearchResult result = new IterativeSearch().search(FenUtilities.createGameFromFEN(fen), depth(2));
            assertSame(Move.MoveFactory.getNullMove(), result.move());
            assertEquals(SearchResult.StopReason.TERMINAL, result.stopReason());
            assertEquals(0, result.completedDepth());
        }
    }

    @Test void rejectsInvalidLimits() {
        assertThrows(IllegalArgumentException.class, () -> new SearchLimits(0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchLimits(65, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchLimits(1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new SearchLimits(1, 1, 0));
    }

    @TestFactory Stream<DynamicTest> agreesWithAnIndependentUnprunedTacticalOracle() {
        return Stream.of(
                new String[]{FenUtilities.START_FEN, "2"},
                new String[]{"3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1", "1"},
                new String[]{"3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1", "1"},
                new String[]{"7k/P7/8/8/8/8/8/7K w - - 0 1", "1"})
                .map(row -> DynamicTest.dynamicTest(row[0], () -> {
                    Board board = FenUtilities.createGameFromFEN(row[0]);
                    int depth = Integer.parseInt(row[1]);
                    int expected = oracle(board, depth, 0, 8, 0);
                    SearchResult result = new IterativeSearch().search(board, depth(depth));
                    assertEquals(depth, result.completedDepth());
                    assertEquals(expected, result.score());
                    Board child = board.currentPlayer().makeMove(result.move()).getToBoard();
                    assertEquals(expected, oracle(child, depth - 1, 1, 8, 0));
                }));
    }

    // No ordering, alpha-beta bounds, iterative deepening or production search calls.
    private static int oracle(Board board, int depth, int ply, int remaining, int qply) {
        GameResult result = GameResult.forBoard(board);
        if (result.isTerminal()) {
            if (result.isDraw()) return 0;
            return (result.winner().isWhite() ? 1 : -1) * (1_001_000 - Math.min(ply, 1000));
        }
        boolean white = board.currentPlayer().getAlliance().isWhite();
        boolean quiet = depth == 0;
        boolean checked = board.currentPlayer().isInCheck();
        assertTrue(!quiet || qply < 32, "Oracle fixture exceeded tactical safety cap");
        int best = white ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        if (quiet && !checked) {
            best = StandardBoardEvaluator.get().evaluate(board, 0);
            if (remaining <= 0) return best;
        }
        for (Move move : board.currentPlayer().getLegalMoves()) {
            if (quiet && !checked && !move.isAttack() && !(move instanceof Move.PawnPromotion)) continue;
            var transition = board.currentPlayer().makeMove(move);
            if (!transition.getMoveStatus().isDone()) continue;
            int score = oracle(transition.getToBoard(), Math.max(0, depth - 1), ply + 1,
                    quiet ? remaining - 1 : remaining, quiet ? qply + 1 : 0);
            best = white ? Math.max(best, score) : Math.min(best, score);
        }
        return best;
    }
}
