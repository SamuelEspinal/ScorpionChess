import engine.ai.legacy.AlphaBetaWithMoveOrdering;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.board.Move;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestTerminalScoring {
    private static final String BLACK_MATED = "k7/1Q6/2K5/8/8/8/8/8 b - - 0 1";
    private static final String WHITE_MATED = "8/8/8/8/8/5k2/6q1/7K w - - 0 1";
    private static final String BLACK_STALEMATE = "k7/2Q5/2K5/8/8/8/8/8 b - - 0 1";
    private static final String WHITE_STALEMATE = "8/8/8/8/8/5k2/5q2/7K w - - 0 1";

    @TestFactory
    Stream<DynamicTest> stalemateIsExactlyZeroAtEverySearchDepth() {
        return Stream.of(BLACK_STALEMATE, WHITE_STALEMATE).flatMap(fen ->
                Stream.of(0, 1, 4, 100).map(depth -> DynamicTest.dynamicTest(
                        fen + " depth=" + depth, () -> {
                            Board board = fen(fen);
                            assertFalse(board.currentPlayer().isInCheck());
                            assertTrue(board.currentPlayer().isInStaleMate());
                            assertEquals(0, StandardBoardEvaluator.get().evaluate(board, depth));
                        })));
    }

    @Test
    void mateScoresHaveCorrectWhitePerspectiveAndDominateMaterial() {
        Board blackMated = fen(BLACK_MATED);
        Board whiteMated = fen(WHITE_MATED);
        assertTrue(blackMated.currentPlayer().isInCheckMate());
        assertTrue(whiteMated.currentPlayer().isInCheckMate());
        int winning = StandardBoardEvaluator.get().evaluate(blackMated, 0);
        int losing = StandardBoardEvaluator.get().evaluate(whiteMated, 0);
        assertTrue(winning >= 1_000_000);
        assertEquals(-winning, losing);
        assertTrue(Math.abs(StandardBoardEvaluator.get().evaluate(Board.createStandardBoard(), 0)) < winning);
    }

    @Test
    void earlierWinsAndLaterLossesArePreferred() {
        var evaluator = StandardBoardEvaluator.get();
        Board winning = fen(BLACK_MATED);
        Board losing = fen(WHITE_MATED);
        assertTrue(evaluator.evaluate(winning, 3) > evaluator.evaluate(winning, 0));
        assertTrue(evaluator.evaluate(losing, 3) < evaluator.evaluate(losing, 0));
    }

    @Test
    void mateDepthAdjustmentIsBoundedAndCannotOverflow() {
        var evaluator = StandardBoardEvaluator.get();
        for (String text : new String[]{BLACK_MATED, WHITE_MATED}) {
            Board board = fen(text);
            assertEquals(evaluator.evaluate(board, 0), evaluator.evaluate(board, -1));
            assertEquals(evaluator.evaluate(board, 1_000), evaluator.evaluate(board, Integer.MAX_VALUE));
            assertTrue(Math.abs((long) evaluator.evaluate(board, Integer.MAX_VALUE)) < Integer.MAX_VALUE);
        }
    }

    @TestFactory
    Stream<DynamicTest> searchHasNoMoveInTerminalPositions() {
        return Stream.of(BLACK_MATED, WHITE_MATED, BLACK_STALEMATE, WHITE_STALEMATE)
                .map(text -> DynamicTest.dynamicTest(text, () -> assertSame(
                        Move.MoveFactory.getNullMove(),
                        new AlphaBetaWithMoveOrdering(2, 4).execute(fen(text)))));
    }
}
