import engine.player.MoveTransition;
import engine.ai.legacy.AlphaBetaWithMoveOrdering;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.Move;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.concurrent.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestSearchRegression {
    @Test
    void nonPositiveDepthIsRejected() {
        for (int depth : new int[]{0, -1, Integer.MIN_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> new AlphaBetaWithMoveOrdering(depth, 4));
        }
    }

    @TestFactory
    Stream<DynamicTest> configuredDepthIsActuallyReached() {
        return Stream.of(1, 2, 3, 4).map(depth -> DynamicTest.dynamicTest("depth " + depth, () -> {
            Board board = Board.createStandardBoard();
            TrackingSearch search = new TrackingSearch(depth);
            Move selected = search.execute(board);
            assertTrue(board.currentPlayer().makeMove(selected).getMoveStatus().isDone());
            assertEquals(depth, search.deepestPly, "Search must reach the requested number of plies");
            assertTrue(search.getNumBoardsEvaluated() > 0);
            assertSame(board, selected.getBoard());
            assertSame(Move.MoveFactory.getNullMove(), board.getTransitionMove());
        }));
    }

    @TestFactory
    Stream<DynamicTest> chosenMoveMatchesIndependentUnprunedSearchScore() {
        record Case(String name, Board board, int depth) {}
        return Stream.of(
                new Case("white initial depth 1", Board.createStandardBoard(), 1),
                new Case("white initial depth 2", Board.createStandardBoard(), 2),
                new Case("white initial depth 3", Board.createStandardBoard(), 3),
                new Case("black after e4 depth 2", play(Board.createStandardBoard(), "e2e4"), 2),
                new Case("white endgame depth 3", fen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1"), 3)
        ).map(c -> DynamicTest.dynamicTest(c.name(), () -> {
            Board root = c.board();
            String diagram = root.toString();
            int expected = unprunedScore(root, c.depth());
            Move selected = new AlphaBetaWithMoveOrdering(c.depth(), 4).execute(root);
            MoveTransition transition = root.currentPlayer().makeMove(selected);
            assertTrue(transition.getMoveStatus().isDone());
            assertEquals(expected, unprunedScore(transition.getToBoard(), c.depth() - 1),
                    "Compare scores so tied best moves are allowed");
            assertEquals(diagram, root.toString());
        }));
    }

    @Test
    void interruptedSearchEntryPointsStopWithoutClearingInterrupt() {
        boolean previouslyInterrupted = Thread.currentThread().isInterrupted();
        try {
            Thread.currentThread().interrupt();
            Board board = Board.createStandardBoard();
            AlphaBetaWithMoveOrdering search = new AlphaBetaWithMoveOrdering(3, 4);
            assertThrows(CancellationException.class, () -> search.execute(board));
            assertThrows(CancellationException.class,
                    () -> search.max(board, 2, Integer.MIN_VALUE, Integer.MAX_VALUE));
            assertThrows(CancellationException.class,
                    () -> search.min(board, 2, Integer.MIN_VALUE, Integer.MAX_VALUE));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
            if (previouslyInterrupted) Thread.currentThread().interrupt();
        }
    }

    @Test
    void runningSearchRespondsToWorkerInterruption() throws Exception {
        CountDownLatch firstRootMove = new CountDownLatch(1);
        CountDownLatch releaseObserver = new CountDownLatch(1);
        AlphaBetaWithMoveOrdering search = new AlphaBetaWithMoveOrdering(3, 4);
        search.addObserver(new AlphaBetaWithMoveOrdering.AlphaBetaObserver() {
            @Override
            public void onMoveEvaluated(String message) {
                firstRootMove.countDown();
                try {
                    releaseObserver.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void onBestMoveSelected(Move bestMove) {}
        });
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<Move> task = executor.submit(() -> search.execute(Board.createStandardBoard()));
        try {
            assertTrue(firstRootMove.await(10, TimeUnit.SECONDS), "Search must enter its root loop");
            assertTrue(task.cancel(true));
            assertThrows(CancellationException.class, task::get);
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Cancellation must stop computation, not only mark the Future cancelled");
        } finally {
            releaseObserver.countDown();
            task.cancel(true);
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void searchDoesNotReuseAnOpponentMoveAsItsResult() {
        Board board = play(Board.createStandardBoard(), "e2e4");
        Move selected = new AlphaBetaWithMoveOrdering(2, 4).execute(board);
        assertEquals(board.currentPlayer().getAlliance(), selected.getMovedPiece().getPieceAlliance());
        assertTrue(board.currentPlayer().makeMove(selected).getMoveStatus().isDone());
    }

    /** No alpha/beta bounds, move ordering, transpositions, or search extensions. */
    private static int unprunedScore(Board board, int depth) {
        if (depth == 0 || BoardUtils.isEndGame(board)) {
            return StandardBoardEvaluator.get().evaluate(board, depth);
        }
        boolean maximize = board.currentPlayer().getAlliance().isWhite();
        int best = maximize ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (Move move : board.currentPlayer().getLegalMoves()) {
            MoveTransition transition = board.currentPlayer().makeMove(move);
            if (!transition.getMoveStatus().isDone()) continue;
            int score = unprunedScore(transition.getToBoard(), depth - 1);
            best = maximize ? Math.max(best, score) : Math.min(best, score);
        }
        return best;
    }

    private static final class TrackingSearch extends AlphaBetaWithMoveOrdering {
        int deepestPly;

        TrackingSearch(int depth) {
            super(depth, 4);
        }

        @Override
        public int min(Board board, int depth, int highest, int lowest) {
            deepestPly = Math.max(deepestPly, BoardUtils.lastNMoves(board, 100).size());
            return super.min(board, depth, highest, lowest);
        }

        @Override
        public int max(Board board, int depth, int highest, int lowest) {
            deepestPly = Math.max(deepestPly, BoardUtils.lastNMoves(board, 100).size());
            return super.max(board, depth, highest, lowest);
        }
    }
}
