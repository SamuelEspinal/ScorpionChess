import engine.Player.ai.StandardBoardEvaluator;
import engine.Player.Player;
import engine.board.Board;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class TestEvaluationBaseline {
    @Test void fixedPositionsProduceAnAuditableScoreReport() throws Exception {
        String[][] positions = {
                {"initial", FenUtilities.START_FEN},
                {"knight-development", "rnbqkb1r/pppppppp/5n2/8/8/5N2/PPPPPPPP/RNBQKB1R w KQkq - 2 2"},
                {"white-extra-queen", "6k1/8/8/8/3Q4/8/8/6K1 w - - 0 1"},
                {"black-extra-queen", "6k1/8/8/3q4/8/8/8/6K1 w - - 0 1"},
                {"rook-ending", "7k/8/8/8/8/8/8/KR6 w - - 0 1"},
                {"black-mated", "k7/1Q6/2K5/8/8/8/8/8 b - - 0 1"},
                {"stalemate", "k7/2Q5/2K5/8/8/8/8/8 b - - 0 1"}
        };
        // Linear king-safe piece activity. Castling-bonus removal leaves these uncastled fixtures unchanged.
        int[] expectedScores = {0, 0, 972, -972, 532, 1_000_000, 0};
        int[] beforeMobility = {0, 0, 1251, -1251, 746};
        StringBuilder report = new StringBuilder("Evaluation baseline at depth 0; positive favors White.\n\n");
        var evaluator = StandardBoardEvaluator.get();
        int fixtureIndex = 0;
        for (String[] fixture : positions) {
            Board board = FenUtilities.createGameFromFEN(fixture[1]);
            var details = evaluator.breakdown(board, 0);
            assertEquals(expectedScores[fixtureIndex++], details.score(), fixture[0] + " baseline changed");
            if (!details.result().isTerminal()) {
                assertEquals(details.heuristicScore(), details.score(), fixture[0]);
                assertEquals(beforeMobility[fixtureIndex - 1], details.score() - details.white().mobility()
                        + details.black().mobility() + legacyMobility(board.whitePlayer()) - legacyMobility(board.blackPlayer()),
                        "Existing evaluation terms must remain unchanged");
            }
            assertEquals(details, evaluator.breakdown(board, 0), "Repeated reports must be deterministic");
            report.append(fixture[0]).append(" | ").append(fixture[1]).append('\n')
                    .append(evaluator.evaluationDetails(board, 0)).append("\n\n");
        }
        Files.writeString(Path.of("target/evaluation-baseline.txt"), report);
    }

    // Historical reference only: captures the exact ratio removed by this increment.
    private static int legacyMobility(Player player) {
        int opponent = player.getOpponent().getLegalMoves().size();
        return opponent == 0 ? 0 : 5 * (int) (player.getLegalMoves().size() * 10.0f / opponent);
    }

    @Test void rawMaterialIsSeparatedFromPositionAndTerminalOverrides() {
        var evaluator = StandardBoardEvaluator.get();
        var initial = evaluator.breakdown(Board.createStandardBoard(), 0);
        assertEquals(initial.white().material(), initial.black().material());
        assertEquals(25, initial.white().bishopPair());
        var queen = evaluator.breakdown(FenUtilities.createGameFromFEN("6k1/8/8/8/3Q4/8/8/6K1 w - - 0 1"), 0);
        assertEquals(900, queen.white().material() - queen.black().material());
        assertTrue(queen.score() > 0);
        var mate = evaluator.breakdown(FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/8/8 b - - 0 1"), 3);
        assertEquals(1_000_003, mate.score());
        assertNotEquals(mate.heuristicScore(), mate.score());
        assertTrue(evaluator.evaluationDetails(Board.createStandardBoard(), 0).contains("King safety"));
    }
}
