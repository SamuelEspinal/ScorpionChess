package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class TestMatingConversionGames {
    @Test void anUnprotectedMajorCanStillBeCapturedForADraw() {
        for (String fen : new String[]{"8/8/8/3k4/4R3/8/8/6K1 b - - 0 1",
                "8/8/8/3k4/4Q3/8/8/6K1 b - - 0 1",
                "6k1/8/8/4r3/3K4/8/8/8 w - - 0 1",
                "6k1/8/8/4q3/3K4/8/8/8 w - - 0 1"}) {
            Board root = FenUtilities.createGameFromFEN(fen);
            var result = new IterativeSearch(() -> 0L).search(root, new SearchLimits(1, 10000, 1));
            assertEquals(0, result.score());
            Board child = root.currentPlayer().makeMove(result.move()).getToBoard();
            assertEquals(GameResult.Reason.INSUFFICIENT_MATERIAL, GameResult.forBoard(child).reason());
        }
    }

    @TestFactory Stream<DynamicTest> queenAndRookEndingsConvertBeforeAClaimForBothColours() {
        return Stream.of("7k/8/8/8/8/8/Q6K/8 w - - 0 1", "8/q6k/8/8/8/8/8/7K b - - 0 1",
                "6k1/8/8/8/8/8/8/R5K1 w - - 0 1", "r5k1/8/8/8/8/8/8/6K1 b - - 0 1",
                "Q7/8/8/8/3k4/8/7K/8 w - - 0 5", "8/7k/8/3K4/8/8/8/q7 b - - 0 5")
                .map(fen -> DynamicTest.dynamicTest(fen, () -> {
                    Board board = FenUtilities.createGameFromFEN(fen);
                    var winner = board.currentPlayer().getAlliance();
                    var search = new IterativeSearch(() -> 0L);
                    StringBuilder moves = new StringBuilder();
                    int plies = 0;
                    while (!GameResult.forSearchContinuation(board).isTerminal() && plies < 100) {
                        var result = search.search(board, new SearchLimits(64, 1000, 1));
                        moves.append(CoordinateMoveCodec.encode(result.move())).append(' ');
                        var transition = board.currentPlayer().makeMove(result.move());
                        assertTrue(transition.getMoveStatus().isDone());
                        board = transition.getToBoard();
                        plies++;
                    }
                    var result = GameResult.forSearchContinuation(board);
                    assertEquals(GameResult.Reason.CHECKMATE, result.reason(), moves.toString());
                    assertEquals(winner, result.winner());
                }));
    }
}
