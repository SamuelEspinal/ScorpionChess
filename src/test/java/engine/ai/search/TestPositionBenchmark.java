package engine.ai.search;

import engine.board.Board;
import engine.board.GameResult;
import pgn.FenUtilities;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class TestPositionBenchmark {
    @TestFactory Stream<DynamicTest> corpusHasRepeatableLegalCompletedSearches() throws Exception {
        return PositionBenchmark.fixtures().stream().map(fixture -> DynamicTest.dynamicTest(fixture.id(), () -> {
            var first = PositionBenchmark.run(fixture);
            var second = PositionBenchmark.run(fixture);
            assertTrue(first.passed(), () -> fixture.detail() + " | " + first);
            assertTrue(second.passed());
            assertEquals(first.move(), second.move());
            assertEquals(first.pv(), second.pv());
            assertEquals(first.result().score(), second.result().score());
            assertEquals(first.result().nodes(), second.result().nodes());
            assertEquals(first.result().cacheHits(), second.result().cacheHits());
            assertEquals(first.result().stopReason(), second.result().stopReason());
        }));
    }

    @Test void corpusHasBothColoursAndEachExpectedCategory() throws Exception {
        var fixtures = PositionBenchmark.fixtures();
        assertEquals(24, fixtures.size());
        assertEquals(4, fixtures.stream().map(PositionBenchmark.Fixture::category).distinct().count());
        for (var fixture : fixtures) {
            Board root = FenUtilities.createGameFromFEN(fixture.fen());
            assertFalse(root.currentPlayer().getOpponent().isInCheck(), fixture.id() + " has an illegal predecessor");
            var legal = root.currentPlayer().getLegalMoves().stream()
                    .filter(move -> root.currentPlayer().makeMove(move).getMoveStatus().isDone())
                    .map(PositionBenchmark::coordinate).collect(java.util.stream.Collectors.toSet());
            assertTrue(legal.containsAll(fixture.moves()), fixture.id() + " lists an illegal target");
            var reflected = fixtures.stream().filter(f -> f.id().equals(fixture.id() + "-reflected")).findFirst();
            if (!fixture.id().endsWith("-reflected")) {
                assertTrue(reflected.isPresent());
                assertNotEquals(root.currentPlayer().getAlliance(), FenUtilities.createGameFromFEN(reflected.get().fen()).currentPlayer().getAlliance());
            }
        }
    }

    @Test void underpromotionExpectationHasAnIndependentStalemateReason() throws Exception {
        for (var fixture : PositionBenchmark.fixtures().stream().filter(f -> f.id().startsWith("rook-underpromotion")).toList()) {
            Board root = FenUtilities.createGameFromFEN(fixture.fen());
            var queen = root.currentPlayer().getLegalMoves().stream()
                    .filter(move -> PositionBenchmark.coordinate(move).endsWith("q")).findFirst().orElseThrow();
            assertEquals(GameResult.Reason.STALEMATE, GameResult.forBoard(root.currentPlayer().makeMove(queen).getToBoard()).reason());
            var deeper = new PositionBenchmark.Fixture(fixture.id(), fixture.category(), fixture.fen(), 2,
                    fixture.nodes(), PositionBenchmark.Expectation.AVOID,
                    java.util.Set.of(PositionBenchmark.coordinate(queen)), fixture.detail(), fixture.source());
            assertTrue(PositionBenchmark.run(deeper).passed(), "A deeper king-first continuation is also acceptable");
        }
    }

    @Test void reportUsesActualResultsAndRejectsPathLabels() throws Exception {
        PositionBenchmark.main(new String[]{"regression"});
        String report = Files.readString(Path.of("target/position-benchmark-regression.txt"));
        assertTrue(report.contains("stop\tmove\tscore\tnodes"));
        assertEquals(24, report.lines().filter(line -> line.contains("\tPASS\t")).count());
        assertFalse(report.contains("\tFAIL\t"));
        assertThrows(IllegalArgumentException.class, () -> PositionBenchmark.main(new String[]{"../outside"}));
    }

    @Test void malformedCorpusIsRejected() {
        assertThrows(IOException.class, () -> PositionBenchmark.read(new StringReader("")));
        assertThrows(IOException.class, () -> PositionBenchmark.read(new StringReader("invalid header")));
    }

    @Test void incompleteSearchDoesNotCountAsMeetingAnAvoidExpectation() throws Exception {
        var original = PositionBenchmark.fixtures().stream().filter(f -> f.id().equals("poisoned-pawn")).findFirst().orElseThrow();
        var limited = new PositionBenchmark.Fixture(original.id(), original.category(), original.fen(), original.depth(),
                1, original.expectation(), original.moves(), original.detail(), original.source());
        var sample = PositionBenchmark.run(limited);
        assertEquals(SearchResult.StopReason.NODE_LIMIT, sample.result().stopReason());
        assertEquals(0, sample.result().completedDepth());
        assertFalse(sample.passed(), "An unscored legal fallback is not a solved position");
    }
}
