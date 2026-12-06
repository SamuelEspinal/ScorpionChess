import engine.ai.search.*;
import engine.ai.evaluation.*;
import engine.ai.book.*;
import engine.board.Board;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestComputerPlayer {
    private static final OpeningBook.Options ON = new OpeningBook.Options(true, 32, false, false);
    private static final SearchLimits LIMITS = new SearchLimits(1, 100_000, 60_000);

    @Test void bookHitReturnsABoardBoundMoveWithoutSearchingOrInventingAScore() {
        ComputerPlayer player = new ComputerPlayer(OpeningBook::bundled, (board, limits) -> {
            fail("A book hit must not invoke search");
            return null;
        }, new Random(1));
        Board board = Board.createStandardBoard();
        var result = player.play(board, LIMITS, ON);
        assertTrue(result.fromBook());
        assertSame(board, result.move().getBoard());
        assertEquals(move(board, "e2e4"), result.move());
        assertNull(result.search());
        assertFalse(result.bookUnavailable());
    }

    @Test void disabledBookSkipsLoadingAndPreservesOrdinarySearchResults() {
        Board board = Board.createStandardBoard();
        SearchResult expected = new IterativeSearch().search(board, LIMITS);
        var options = new OpeningBook.Options(false, 32, false, false);
        ComputerPlayer player = new ComputerPlayer(() -> { throw new AssertionError("Disabled book loaded"); },
                (root, limits) -> new IterativeSearch().search(root, limits), new Random(1));
        var actual = player.play(board, LIMITS, options);
        assertFalse(actual.fromBook());
        assertFalse(actual.bookUnavailable());
        assertEquals(expected.move(), actual.move());
        assertEquals(expected.score(), actual.search().score());
        assertEquals(expected.nodes(), actual.search().nodes());
        assertEquals(expected.principalVariation(), actual.search().principalVariation());
    }

    @Test void unavailableOrMalformedBookFallsBackToSearchWithTheOriginalLimits() {
        for (boolean malformed : new boolean[]{false, true}) {
            AtomicInteger searched = new AtomicInteger();
            Board board = Board.createStandardBoard();
            ComputerPlayer player = new ComputerPlayer(() -> {
                if (malformed) return OpeningBook.read(new StringReader("broken"), Map.of());
                throw new IOException("missing book");
            }, (root, limits) -> {
                assertSame(board, root);
                assertSame(LIMITS, limits);
                searched.incrementAndGet();
                return fallback(root);
            }, new Random(1));
            var result = player.play(board, LIMITS, ON);
            assertEquals(1, searched.get());
            assertTrue(result.bookUnavailable());
            assertFalse(result.fromBook());
            assertTrue(board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone());
        }
    }

    @Test void deviationsAndDepthCapsUseSearchWithoutReportingResourceFailure() {
        Board initial = Board.createStandardBoard(), afterE4 = play(initial, "e2e4");
        for (Board board : List.of(play(initial, "a2a3"), afterE4)) {
            AtomicInteger searched = new AtomicInteger();
            ComputerPlayer player = new ComputerPlayer(OpeningBook::bundled, (root, limits) -> {
                searched.incrementAndGet(); return fallback(root);
            }, new Random(1));
            var result = player.play(board, LIMITS, new OpeningBook.Options(true, 1, true, false));
            assertEquals(1, searched.get());
            assertFalse(result.fromBook());
            assertFalse(result.bookUnavailable());
        }
    }

    @Test void terminalDrawUsesTerminalSearchResultInsteadOfAnOpeningMove() {
        Board board = FenUtilities.createGameFromFEN(FenUtilities.START_FEN.replace("0 1", "150 1"));
        var result = new ComputerPlayer().play(board, LIMITS, ON);
        assertFalse(result.fromBook());
        assertSame(Move.MoveFactory.getNullMove(), result.move());
        assertEquals(SearchResult.StopReason.TERMINAL, result.search().stopReason());
        assertEquals(0, result.search().score());
    }

    @Test void cancellationIsNeverConvertedIntoBookMissOrSearchFallback() {
        AtomicInteger searched = new AtomicInteger();
        ComputerPlayer player = new ComputerPlayer(() -> { throw new CancellationException(); },
                (root, limits) -> { searched.incrementAndGet(); return fallback(root); }, new Random(1));
        assertThrows(CancellationException.class, () -> player.play(Board.createStandardBoard(), LIMITS, ON));
        assertEquals(0, searched.get());
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> new ComputerPlayer().play(Board.createStandardBoard(), LIMITS, ON));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    private static SearchResult fallback(Board board) {
        Move move = board.currentPlayer().getLegalMoves().stream()
                .filter(candidate -> board.currentPlayer().makeMove(candidate).getMoveStatus().isDone()).findFirst().orElseThrow();
        return new SearchResult(move, null, 0, 0, 0, List.of(), SearchResult.StopReason.NODE_LIMIT, 0, 0, 0);
    }
}
