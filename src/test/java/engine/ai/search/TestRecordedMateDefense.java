package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.play;

class TestRecordedMateDefense {
    private static final String HISTORY = "e2e4 c7c6 b1c3 d7d5 g1f3 c8g4 h2h3 g4f3 d1f3 e7e6 e4d5 c6d5 f1b5 b8c6 d2d4 a7a6 b5c6 b7c6 c1f4 g8e7 c3e2 e7g6 e1c1 g6f4 e2f4 f8d6 f4d3 e8g8 c1b1 a8b8 c2c4 d5c4 d3e5 d6e5 d4e5 d8a5 f3e4 b8b2 b1b2 f8b8 b2c2 a5a2 c2c3 a2b2 c3c4 b2b3 c4c5 b3a3 c5c6 a3c3 c6d7 c3c8 d7d6 c8d8";

    static String reflect(String move) {
        return "" + move.charAt(0) + (9 - Character.digit(move.charAt(1), 10)) + move.charAt(2)
                + (9 - Character.digit(move.charAt(3), 10)) + move.substring(4);
    }

    static Board position(int plies, boolean reflected) {
        Board board = reflected ? FenUtilities.createGameFromFEN("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1") : Board.createStandardBoard();
        String[] history = HISTORY.split(" ");
        for (int i = 0; i < plies; i++) board = play(board, reflected ? reflect(history[i]) : history[i]);
        return board;
    }

    @Test void recordedDefensesSurviveAtTheirOriginalNodeBudgetsForBothColours() {
        for (boolean reflected : List.of(false, true)) for (int plies : new int[]{40, 54}) {
            Board board = position(plies, reflected);
            if (!reflected) assertEquals(plies == 40 ? "1r4k1/5ppp/p1p1p3/q3P3/2p1Q3/7P/PK3PP1/3R3R w - - 1 21"
                    : "1r1q2k1/5ppp/p2Kp3/4P3/4Q3/7P/5PP1/3R3R w - - 5 28", FenUtilities.createFENFromGame(board));
            String before = FenUtilities.createFENFromGame(board), expected = plies == 40 ? "b2c1" : "d6c5";
            var limits = new SearchLimits(12, plies == 40 ? 154500 : 125000, 1);
            var result = new IterativeSearch(() -> 0L).search(board, limits);
            assertEquals(limits.maxNodes(), result.nodes());
            assertEquals(reflected ? reflect(expected) : expected, CoordinateMoveCodec.encode(result.move()), before);
            Board cursor = board;
            for (Move move : result.principalVariation()) cursor = play(cursor, CoordinateMoveCodec.encode(move));
            assertEquals(before, FenUtilities.createFENFromGame(board));
        }
    }

    @Test void dangerousKingWalkIsScoredAsMateAtTheCompletedOnePlyHorizon() {
        for (boolean reflected : List.of(false, true)) {
            Board board = position(54, reflected);
            String move = reflected ? reflect("d6c6") : "d6c6";
            var result = new IterativeSearch(() -> 0L).search(board, new SearchLimits(1, 1000000, 1),
                    new SearchControl(null, Set.of(move)));
            assertEquals(SearchResult.StopReason.DEPTH_LIMIT, result.stopReason());
            int relative = reflected ? -result.score() : result.score();
            assertTrue(relative <= -engine.config.EvaluationConfig.MATE_SCORE, "The bad walk must be recognized as a forced mate");
            Board cursor = board;
            for (Move pv : result.principalVariation()) cursor = play(cursor, CoordinateMoveCodec.encode(pv));
            assertEquals(GameResult.Reason.CHECKMATE, GameResult.forSearchContinuation(cursor).reason());
        }
    }

    @Test void kingEvasionTriggerRequiresRealCheckingHistoryAndUsesExistingFeatureSwitch() {
        Board before = play(position(54, false), "d6c6", "d8b6");
        assertTrue(before.currentPlayer().isInCheck());
        assertTrue(CheckingMoves.hasFewEvasions(before, () -> {}));
        Board twoReplies = play(position(40, false), "b2c2", "a5a2");
        assertEquals(2, twoReplies.currentPlayer().getLegalMoves().stream().filter(m -> twoReplies.currentPlayer().makeMove(m).getMoveStatus().isDone()).count());
        assertTrue(CheckingMoves.hasFewEvasions(twoReplies, () -> {}));
        Board manyReplies = FenUtilities.createGameFromFEN("6k1/8/8/8/1q6/8/8/4K2R w - - 0 1");
        assertFalse(CheckingMoves.hasFewEvasions(manyReplies, () -> {}));
        Board after = play(before, "c6d7");
        assertTrue(CheckingMoves.allowsEvasionChecks(after));
        Board detached = FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(after));
        assertFalse(CheckingMoves.allowsEvasionChecks(detached));
        assertFalse(CheckingMoves.allowsEvasionChecks(position(54, false)), "A voluntary king walk must not activate the gate");
        Board bare = play(FenUtilities.createGameFromFEN("Q6k/8/8/8/8/8/7K/8 b - - 0 1"), "h8h7");
        assertFalse(CheckingMoves.allowsEvasionChecks(bare), "Bare-king conversion must keep its existing bounded search");
        for (String attacker : List.of("1q6", "1b6")) {
            Board sparse = play(FenUtilities.createGameFromFEN("6k1/8/8/8/" + attacker + "/8/8/4K2R w - - 0 1"), "e1f1");
            assertFalse(CheckingMoves.allowsEvasionChecks(sparse), "A lone queen or minor must not start the extension");
        }
        Board supported = play(FenUtilities.createGameFromFEN("r5k1/8/8/8/1q6/8/8/4K2R w - - 0 1"), "e1f1");
        assertTrue(CheckingMoves.allowsEvasionChecks(supported));
        var limits = new SearchLimits(1, 50000, 1);
        for (int capacity : new int[]{0, 16384}) {
            var search = new IterativeSearch(() -> 0L, capacity, true, true, true, 4096, true, true, new SearchOptions(false, false, false, true));
            var result = search.search(after, limits);
            assertTrue(result.score() <= -engine.config.EvaluationConfig.MATE_SCORE);
        }
        var disabled = new IterativeSearch(() -> 0L, 0, true, true, true, 4096, true, true, new SearchOptions(false, false, false, false)).search(after, limits);
        assertTrue(Math.abs(disabled.score()) < engine.config.EvaluationConfig.MATE_SCORE);
    }

    @Test void lowNodeKingHuntsKeepACompletedResultAndTheEarlierRecordedDefense() throws Exception {
        try (var input = getClass().getResourceAsStream("/benchmarks/king-hunt-regressions.tsv");
             var reader = new java.io.BufferedReader(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.startsWith("#") || line.startsWith("id\t") || line.isBlank()) continue;
                String[] row = line.split("\t");
                Board board = play(FenUtilities.createGameFromFEN(row[1]), row[2].split(" "));
                var result = new IterativeSearch(() -> 0L).search(board, new SearchLimits(12, Long.parseLong(row[3]), 1));
                assertTrue(result.completedDepth() >= 1, row[0] + " must retain a completed iteration");
                if (!row[4].equals("-")) assertEquals(row[4], CoordinateMoveCodec.encode(result.move()), row[0]);
            }
        }
    }

    @Test void recordedCheckingChainEndsInMateAndTheLastThreeRepliesAreForced() {
        for (boolean reflected : List.of(false, true)) {
            Board board = position(54, reflected);
            String[] chain = "d6c6 d8b6 c6d7 b8d8 d7e7 b6c7 d1d7 c7d7".split(" ");
            for (int ply = 0; ply < chain.length; ply++) {
                if (ply == 2 || ply == 4 || ply == 6) {
                    assertTrue(board.currentPlayer().isInCheck());
                    Board root = board;
                    assertEquals(1, root.currentPlayer().getLegalMoves().stream().filter(m -> root.currentPlayer().makeMove(m).getMoveStatus().isDone()).count());
                }
                board = play(board, reflected ? reflect(chain[ply]) : chain[ply]);
            }
            assertEquals(GameResult.Reason.CHECKMATE, GameResult.forBoard(board).reason());
        }
    }
}
