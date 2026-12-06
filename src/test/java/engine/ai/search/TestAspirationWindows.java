package engine.ai.search;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class TestAspirationWindows {
    private static IterativeSearch engine(boolean enabled) {
        return new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, enabled);
    }
    @Test void failedBoundsWidenIndependentlyUntilEvenMateSwingsFit() {
        var low = new AspirationWindow(100, 25);
        assertTrue(low.widen(75));
        assertEquals(50, low.alpha());
        assertEquals(125, low.beta());
        var high = new AspirationWindow(-100, 25);
        assertTrue(high.widen(-75));
        assertEquals(-125, high.alpha());
        assertEquals(-50, high.beta());
        int attempts = 0;
        while (high.widen(1_001_000)) assertTrue(++attempts < 32);
        assertTrue(high.beta() > 1_001_000);
        while (high.widen(-1_001_000)) assertTrue(++attempts < 64);
        assertTrue(high.alpha() < -1_001_000);
        assertFalse(high.widen(0));
        assertThrows(IllegalArgumentException.class, () -> new AspirationWindow(0, 0));
    }

    @Test void searchesAgreeWithFullWindowsAndExerciseFailuresForBothColours() throws Exception {
        var report = new ArrayList<String>();
        long lows = 0, highs = 0;
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            var limits = new SearchLimits(Math.max(4, fixture.depth()), 2000000, 1);
            var before = engine(false).search(board, limits);
            var after = engine(true).search(board, limits);
            assertEquals(before.score(), after.score(), fixture.id());
            assertEquals(before.completedDepth(), after.completedDepth());
            assertEquals(before.stopReason(), after.stopReason());
            Board cursor = board;
            for (var move : after.principalVariation()) {
                var transition = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move));
                assertTrue(transition.getMoveStatus().isDone());
                cursor = transition.getToBoard();
            }
            lows += after.aspirationFailLow();
            highs += after.aspirationFailHigh();
            report.add(fixture.id() + " nodes full/aspiration=" + before.nodes() + "/" + after.nodes()
                    + " score=" + after.score() + " fail low/high=" + after.aspirationFailLow() + "/" + after.aspirationFailHigh());
        }
        assertTrue(lows > 0);
        assertTrue(highs > 0);
        Files.write(Path.of("target/aspiration-comparison.txt"), report);
    }

    @Test void budgetDuringAnIterationNeverPublishesABoundAsAFinalScore() {
        Board board = Board.createStandardBoard();
        var completed = engine(true).search(board, new SearchLimits(2, 2000000, 1));
        var partial = engine(true).search(board, new SearchLimits(6, completed.nodes() + 1, 1));
        assertEquals(2, partial.completedDepth());
        assertEquals(completed.move(), partial.move());
        assertEquals(completed.score(), partial.score());
        assertEquals(completed.principalVariation(), partial.principalVariation());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, partial.stopReason());
    }

    @Test void exhaustionAfterARealFailedBoundPreservesThePreviousDepth() {
        Board board = FenUtilities.createGameFromFEN("6k1/8/8/3q4/8/8/8/3R2K1 w - - 0 1");
        var complete = engine(true).search(board, new SearchLimits(4, 2000000, 1));
        var previous = engine(true).search(board, new SearchLimits(3, 2000000, 1));
        var partial = engine(true).search(board, new SearchLimits(4, complete.nodes() - 1, 1));
        assertTrue(partial.aspirationFailLow() + partial.aspirationFailHigh() > 0);
        assertEquals(3, partial.completedDepth());
        assertEquals(previous.score(), partial.score());
        assertEquals(previous.principalVariation(), partial.principalVariation());
    }
}
