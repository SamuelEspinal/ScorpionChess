package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.play;

class TestQueenThreats {
    private static final String HISTORY = "e2e4 c7c5 c2c3 d7d5 e4d5 d8d5 g1f3 b8c6 d2d4 c5d4 c3d4 c8g4 b1c3 g4f3 g2f3 d5d4 d1c2 d4e5 c1e3 a8d8 f1g2 c6d4 c2a4 b7b5 a4a6 d4c2 e1e2";

    private static Board recorded(boolean reflected) {
        Board board = reflected ? FenUtilities.createGameFromFEN("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1") : Board.createStandardBoard();
        for (String move : HISTORY.split(" ")) {
            String notation = reflected ? "" + move.charAt(0) + (9 - Character.digit(move.charAt(1), 10))
                    + move.charAt(2) + (9 - Character.digit(move.charAt(3), 10)) : move;
            board = play(board, notation);
        }
        return board;
    }

    private static IterativeSearch search(boolean enabled, int capacity) {
        return new IterativeSearch(() -> 0L, capacity, true, true, true, 4096, true, true,
                new SearchOptions(false, false, false, enabled));
    }

    @Test void quietPawnQueenAttacksIncludeDoublePushesAndRespectBoardEdges() {
        Board board = FenUtilities.createGameFromFEN("7k/8/8/4q3/8/8/3P4/7K w - - 0 1");
        assertTrue(QueenThreats.pawnThreat(CoordinateMoveCodec.decode(board, "d2d4")));
        assertFalse(QueenThreats.pawnThreat(CoordinateMoveCodec.decode(board, "d2d3")));
        board = FenUtilities.createGameFromFEN("7k/8/8/1q6/8/P7/8/7K w - - 0 1");
        assertTrue(QueenThreats.pawnThreat(CoordinateMoveCodec.decode(board, "a3a4")));
        board = FenUtilities.createGameFromFEN("7k/8/8/8/8/P6q/8/7K w - - 0 1");
        assertFalse(QueenThreats.pawnThreat(CoordinateMoveCodec.decode(board, "a3a4")));
    }

    @Test void forcingContextSurvivesTheMainSearchBoundaryAndExpires() {
        Board board = recorded(false);
        assertEquals(8, QueenThreats.context(board)); // ...b5 attacked the queen three plies earlier.
        board = play(board, "c2a1", "f3f4");
        assertTrue(QueenThreats.newAttack(board));
        assertEquals(1, QueenThreats.context(board));
        for (String move : List.of("e5h5", "g2f3", "h5f5")) board = play(board, move);
        assertEquals(8, QueenThreats.context(board));
        Board samePositionWithoutHistory = FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(board));
        assertEquals(0, QueenThreats.context(samePositionWithoutHistory));
        board = play(board, "f3c6");
        assertTrue(board.currentPlayer().isInCheck());
        assertEquals(0, QueenThreats.context(board));
    }

    @Test void aNonPawnQueenAttackDoesNotStartTheExtension() {
        Board board = play(FenUtilities.createGameFromFEN("7k/8/8/8/8/8/4q3/R6K w - - 0 1"), "a1a2");
        assertTrue(QueenThreats.newAttack(board));
        assertEquals(0, QueenThreats.context(board));
        var limits = new SearchLimits(1, 100000, 1);
        var before = search(false, 0).search(board, limits);
        var after = search(true, 0).search(board, limits);
        assertEquals(before.score(), after.score());
        assertEquals(before.principalVariation(), after.principalVariation());
    }

    @Test void avoidsTheRecordedRookGrabForBothColoursAtTheSameNodeBudget() {
        for (boolean reflected : List.of(false, true)) {
            Board board = recorded(reflected);
            String fen = FenUtilities.createFENFromGame(board), grab = reflected ? "c7a8" : "c2a1";
            var limits = new SearchLimits(12, 50000, 1);
            var before = search(false, 16384).search(board, limits);
            var after = search(true, 16384).search(board, limits);
            assertEquals(grab, CoordinateMoveCodec.encode(before.move()));
            assertNotEquals(grab, CoordinateMoveCodec.encode(after.move()));
            assertEquals(50000, after.nodes());
            assertTrue(after.completedDepth() >= 2);
            Board cursor = board;
            for (Move move : after.principalVariation()) cursor = play(cursor, CoordinateMoveCodec.encode(move));
            assertEquals(fen, FenUtilities.createFENFromGame(board));
        }
    }

    @Test void cacheRetainsScoresWithIncomingPawnThreatContext() {
        Board board = play(recorded(false), "c2a1", "f3f4", "e5h5", "g2f3");
        var limits = new SearchLimits(2, 1000000, 1);
        var uncached = search(true, 0).search(board, limits);
        var cached = search(true, 16384).search(board, limits);
        assertEquals(SearchResult.StopReason.DEPTH_LIMIT, cached.stopReason());
        assertEquals(uncached.score(), cached.score());
        assertEquals(uncached.move(), cached.move());
    }

    @Test void theRookGrabStaysWorseAtTheDeeperCompletedHorizonForBothColours() {
        for (boolean reflected : List.of(false, true)) {
            Board board = recorded(reflected);
            var limits = new SearchLimits(6, 1000000, 1);
            String grab = reflected ? "c7a8" : "c2a1", check = reflected ? "c7d5" : "c2d4";
            var greedy = search(true, 16384).search(board, limits, new SearchControl(null, Set.of(grab)));
            var safer = search(true, 16384).search(board, limits, new SearchControl(null, Set.of(check)));
            assertEquals(SearchResult.StopReason.DEPTH_LIMIT, greedy.stopReason());
            assertEquals(SearchResult.StopReason.DEPTH_LIMIT, safer.stopReason());
            int sign = board.currentPlayer().getAlliance().isWhite() ? 1 : -1;
            assertTrue(sign * safer.score() > sign * greedy.score(), "The completed six-ply comparison must reject the greedy line");
        }
    }

    @Test void interruptedSearchRetainsTheLastCompleteIteration() {
        Board board = play(recorded(false), "c2a1", "f3f4");
        var first = search(true, 16384).search(board, new SearchLimits(1, 1000000, 1));
        var stopped = search(true, 16384).search(board, new SearchLimits(4, first.nodes() + 1, 1));
        assertEquals(SearchResult.StopReason.NODE_LIMIT, stopped.stopReason());
        assertEquals(first.score(), stopped.score());
        assertEquals(first.principalVariation(), stopped.principalVariation());
    }
}
