import application.GameController;
import application.GameSession;
import engine.board.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import pgn.FenUtilities;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestFenUtilities {
    @TestFactory
    Stream<DynamicTest> sixFieldRoundTrips() {
        return Stream.of(FenUtilities.START_FEN,
                "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 37 18",
                "r3k2r/8/8/8/8/8/8/R3K2R b Qk - 12 72",
                "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 24",
                "4k3/8/8/8/3Pp3/8/8/4K3 b - d3 0 24",
                "4k3/8/8/8/8/8/8/R3K3 w - - 99 42",
                "k7/1Q6/2K5/8/8/8/8/8 b - - 150 42")
                .map(text -> DynamicTest.dynamicTest(text, () -> assertEquals(text,
                        FenUtilities.createFENFromGame(FenUtilities.createGameFromFEN(text)))));
    }

    @TestFactory
    Stream<DynamicTest> invalidInputIsExplicitlyRejected() {
        return Stream.of("", "8/8/8/8/8/8/8/8 w - - 0 1",
                "8/8/8/8/8/8/8/8", FenUtilities.START_FEN + " extra",
                "4k3/8/8/8/8/8/8/4K3 x - - 0 1",
                "4k3/8/8/8/8/8/8/4K3 w KK - 0 1",
                "4k3/8/8/8/8/8/8/4K3 w K - 0 1",
                "4k3/8/8/8/8/8/8/4K3 w - - -1 1",
                "4k3/8/8/8/8/8/8/4K3 w - - 0 0",
                "4k3/8/8/8/8/8/8/4K3 w - - 0 999999999999",
                "4k3/8/8/8/8/8/8/4K4 w - - 0 1",
                "4k3/8/8/8/8/8/8/4X3 w - - 0 1",
                "4k3/8/8/8/8/8/8/P3K3 w - - 0 1",
                "4k3/8/8/8/8/8/4K3/4K3 w - - 0 1",
                "4k3/8/8/8/8/8/8/K3R3 w - - 0 1",
                "4k3/8/8/8/8/8/8/4K3 w - e6 0 1",
                "4k3/8/8/4p3/8/8/8/4K3 w - e3 0 1",
                "4k3/8/8/4p3/8/8/8/4K3 w - e6 1 1",
                "4k3/4p3/8/4p3/8/8/8/4K3 w - e6 0 1")
                .map(text -> DynamicTest.dynamicTest(text.isEmpty() ? "empty" : text,
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> FenUtilities.createGameFromFEN(text))));
    }

    @Test
    void countersAdvanceAndUndoRestoresThem() {
        Board root = FenUtilities.createGameFromFEN(FenUtilities.START_FEN.replace("0 1", "8 12"));
        Board after = play(root, "g1f3", "g8f6");
        assertEquals(10, after.getHalfMoveClock());
        assertEquals(13, after.getFullMoveNumber());
        Board pawn = play(after, "e2e4");
        assertEquals(0, pawn.getHalfMoveClock());
        assertEquals(13, pawn.getFullMoveNumber());
        assertSame(after, pawn.currentPlayer().unMakeMove(pawn.getTransitionMove()).getToBoard());
        assertEquals(10, after.getHalfMoveClock());
    }

    @Test
    void capturePromotionAndEnPassantResetClockWithoutDoubleCounting() {
        for (String text : List.of("7k/P7/8/8/8/8/8/7K w - - 41 4",
                "7k/8/8/8/8/8/p7/7K b - - 41 4")) {
            Board board = FenUtilities.createGameFromFEN(text);
            boolean white = board.currentPlayer().getAlliance().isWhite();
            Board after = play(board, white ? "a7a8" : "a2a1");
            assertEquals(0, after.getHalfMoveClock());
            assertEquals(white ? 4 : 5, after.getFullMoveNumber());
        }
        Board capture = play(FenUtilities.createGameFromFEN(
                "4k3/8/8/3p4/4P3/8/8/4K3 w - - 37 12"), "e4d5");
        assertEquals(0, capture.getHalfMoveClock());
        Board ep = play(FenUtilities.createGameFromFEN(
                "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 12"), "e5d6");
        assertEquals(0, ep.getHalfMoveClock());
    }

    @Test
    void castlingIncrementsClockAndRemovesBothRights() {
        Board board = FenUtilities.createGameFromFEN("4k3/8/8/8/8/8/8/R3K2R w KQ - 17 30");
        Board after = play(board, "e1g1");
        assertEquals(18, after.getHalfMoveClock());
        assertEquals(30, after.getFullMoveNumber());
        assertEquals("-", after.getCastlingRights());
        Board rookMoved = play(board, "h1h2", "e8e7", "h2h1");
        assertEquals("Q", rookMoved.getCastlingRights());
        assertTrue(FenUtilities.createFENFromGame(rookMoved).contains(" Q "));
    }

    @Test
    void fenKeepsDoublePushTargetEvenWithoutACapturer() {
        Board board = play(Board.createStandardBoard(), "e2e4");
        assertTrue(FenUtilities.createFENFromGame(board).contains(" e3 0 1"));
        assertEquals(FenUtilities.createFENFromGame(board),
                FenUtilities.createFENFromGame(FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(board))));
    }

    @Test
    void fileSaveReplacesRatherThanAppendsAndRoundTrips(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("position.fen");
        FenUtilities.saveFENToFile(path.toFile(), Board.createStandardBoard());
        Board changed = play(Board.createStandardBoard(), "e2e4", "e7e5");
        FenUtilities.saveFENToFile(path.toFile(), changed);
        assertEquals(FenUtilities.createFENFromGame(changed),
                FenUtilities.createFENFromGame(FenUtilities.readFENFile(path.toFile())));
        assertEquals(1, Files.readAllLines(path).size());
        assertThrows(java.io.IOException.class,
                () -> FenUtilities.saveFENToFile(dir.resolve("missing/p.fen").toFile(), changed));
    }

    @Test
    void invalidControllerImportDoesNotCancelSearchOrChangeSession() {
        GameSession session = new GameSession(Board.createStandardBoard());
        boolean[] cancelled = {false};
        GameController controller = new GameController(session,
                (board, depth, success, failure) -> () -> cancelled[0] = true,
                side -> null, new GameController.Listener() {});
        controller.configure(new GameController.Settings(true, false, 2));
        var before = session.snapshot();
        assertThrows(IllegalArgumentException.class, () -> controller.loadFen("bad FEN"));
        assertTrue(session.isCurrent(before));
        assertFalse(cancelled[0]);
        assertTrue(controller.isThinking());
        controller.loadFen("4k3/8/8/8/8/8/8/R3K3 b - - 28 10");
        assertTrue(cancelled[0]);
        assertFalse(session.isCurrent(before));
        assertEquals("4k3/8/8/8/8/8/8/R3K3 b - - 28 10", controller.exportFen());
    }
}
