package engine.ai.search;

import engine.board.*;
import engine.config.EvaluationConfig;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestQuietChecks {
    private static IterativeSearch search(boolean checks) {
        return new IterativeSearch(() -> 0L, 0, true, true, true, 4096, true, true, new SearchOptions(false, false, checks));
    }

    @Test void virtualFilterMatchesActualChecksAcrossCorpusAndSeededLegalPlay() throws Exception {
        List<Board> positions = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) positions.add(FenUtilities.createGameFromFEN(fixture.fen()));
        positions.add(FenUtilities.createGameFromFEN("4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1"));
        Board board = Board.createStandardBoard();
        Random random = new Random(3011);
        for (int ply = 0; ply < 80 && !GameResult.forBoard(board).isTerminal(); ply++) {
            positions.add(board);
            List<Move> legal = board.currentPlayer().getLegalMoves().stream()
                    .filter(move -> move.getBoard().currentPlayer().makeMove(move).getMoveStatus().isDone()).toList();
            board = board.currentPlayer().makeMove(legal.get(random.nextInt(legal.size()))).getToBoard();
        }
        int examined = 0, checks = 0;
        for (Board root : positions) for (Move move : root.currentPlayer().getLegalMoves()) {
            if (!QuietMoveOrdering.isQuiet(move)) continue;
            var transition = root.currentPlayer().makeMove(move);
            if (!transition.getMoveStatus().isDone()) continue;
            boolean actual = transition.getToBoard().currentPlayer().isInCheck();
            boolean predicted = CheckingMoves.mightGiveCheck(move);
            if (move.isCastlingMove()) assertTrue(predicted);
            else assertEquals(actual, predicted, FenUtilities.createFENFromGame(root) + " " + move);
            examined++;
            if (actual) checks++;
        }
        assertTrue(examined > 500);
        assertTrue(checks > 10);
    }

    @Test void quietMateBeyondTheMainHorizonIsDetectedForBothColours() {
        for (String fen : List.of("7k/8/5K2/6Q1/8/8/8/8 b - - 0 1", "8/8/8/8/6q1/5k2/8/7K w - - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var limits = new SearchLimits(1, 200000, 1);
            var before = search(false).search(board, limits);
            var after = search(true).search(board, limits);
            assertTrue(Math.abs(before.score()) < EvaluationConfig.MATE_SCORE);
            assertTrue(Math.abs(after.score()) >= EvaluationConfig.MATE_SCORE);
            assertEquals(before.move(), after.move());
            Board cursor = board;
            for (Move move : after.principalVariation()) {
                var transition = cursor.currentPlayer().makeMove(pgn.PgnCodec.rebind(cursor, move));
                assertTrue(transition.getMoveStatus().isDone());
                cursor = transition.getToBoard();
            }
            assertEquals(GameResult.Reason.CHECKMATE, GameResult.forBoard(cursor).reason());
        }
    }

    @Test void interruptedQuietCheckSearchKeepsItsLastCompleteResult() {
        Board board = Board.createStandardBoard();
        var first = search(true).search(board, new SearchLimits(1, 1000000, 1));
        var interrupted = search(true).search(board, new SearchLimits(6, first.nodes() + 1, 1));
        assertEquals(first.score(), interrupted.score());
        assertEquals(first.principalVariation(), interrupted.principalVariation());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, interrupted.stopReason());
    }
}
