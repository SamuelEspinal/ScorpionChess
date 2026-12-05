import application.GameController;
import application.GameSession;
import engine.board.Board;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestLegalMoveHighlights {
    private static GameController controller(GameSession session) {
        return new GameController(session, (board, depth, success, failure) -> () -> {},
                side -> null, new GameController.Listener() {});
    }

    private static GameController position(String fen) {
        return controller(new GameSession(FenUtilities.createGameFromFEN(fen)));
    }

    private static Set<Integer> squares(String... names) {
        return Stream.of(names).map(testsupport.ChessFixtures::square).collect(Collectors.toSet());
    }

    @Test void pinnedRookCanOnlyStayOnThePinLine() {
        assertEquals(squares("e3", "e4", "e5", "e6", "e7", "e8"),
                position("k3r3/8/8/8/8/8/4R3/4K3 w - - 0 1").legalDestinations(square("e2")));
    }

    @Test void highlightsOnlyCheckEvasions() {
        assertEquals(squares("e2"),
                position("1k2r3/8/8/8/8/8/R7/4K3 w - - 0 1").legalDestinations(square("a2")));
    }

    @Test void kingCannotMoveIntoAttack() {
        assertEquals(squares("d1", "d2", "f1", "f2"),
                position("k3r3/8/8/8/8/8/8/4K2R w - - 0 1").legalDestinations(square("e1")));
    }

    @TestFactory Stream<DynamicTest> bothColoursIncludeBothLegalCastles() {
        return Stream.of("w", "b").map(side -> DynamicTest.dynamicTest(side, () -> {
            String rank = side.equals("w") ? "1" : "8";
            String nextRank = side.equals("w") ? "2" : "7";
            assertEquals(squares("c" + rank, "d" + rank, "f" + rank, "g" + rank,
                            "d" + nextRank, "e" + nextRank, "f" + nextRank),
                    position("r3k2r/8/8/8/8/8/8/R3K2R " + side + " KQkq - 0 1")
                            .legalDestinations(square("e" + rank)));
        }));
    }

    @Test void castlingThroughAttackIsNotHighlighted() {
        Set<Integer> destinations = position("1k3r2/8/8/8/8/8/8/R3K2R w KQ - 0 1")
                .legalDestinations(square("e1"));
        assertTrue(destinations.contains(square("c1")));
        assertFalse(destinations.contains(square("g1")));
    }

    @Test void legalEnPassantIsIncluded() {
        Board board = play(Board.createStandardBoard(), "e2e4", "a7a6", "e4e5", "d7d5");
        assertEquals(squares("e6", "d6"), controller(new GameSession(board)).legalDestinations(square("e5")));
    }

    @Test void enPassantExposingOwnKingIsExcluded() {
        assertEquals(squares("e6"), position("k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 2")
                .legalDestinations(square("e5")));
    }

    @TestFactory Stream<DynamicTest> promotionChoicesShareOneDestinationMarker() {
        return Stream.of(
                new String[]{"1r5k/P7/8/8/8/8/8/7K w - - 0 1", "a7", "a8", "b8"},
                new String[]{"7k/8/8/8/8/8/p7/1R5K b - - 0 1", "a2", "a1", "b1"})
                .map(row -> DynamicTest.dynamicTest(row[1], () -> assertEquals(squares(row[2], row[3]),
                        position(row[0]).legalDestinations(square(row[1])))));
    }

    @Test void emptyOpponentAndOutOfRangeSelectionsHaveNoHighlights() {
        GameController controller = controller(new GameSession(Board.createStandardBoard()));
        for (int from : new int[]{-1, 64, square("e4"), square("e7")}) {
            assertTrue(controller.legalDestinations(from).isEmpty());
        }
    }

    @Test void queryingDestinationsDoesNotChangeSessionAndReturnsAnImmutableSet() {
        GameSession session = new GameSession(Board.createStandardBoard());
        GameController controller = controller(session);
        var snapshot = session.snapshot();
        Set<Integer> destinations = controller.legalDestinations(square("e2"));
        assertEquals(squares("e3", "e4"), destinations);
        assertThrows(UnsupportedOperationException.class, () -> destinations.add(square("e5")));
        assertTrue(session.isCurrent(snapshot));
        assertTrue(session.getMoves().isEmpty());
    }

    @Test void computerTurnHasNoHumanHighlights() {
        GameController controller = controller(new GameSession(Board.createStandardBoard()));
        controller.configure(new GameController.Settings(true, false, 1));
        assertTrue(controller.isThinking());
        assertFalse(controller.isHumanTurn());
        assertTrue(controller.legalDestinations(square("e2")).isEmpty());
    }

    @Test void recordedTerminalResultSuppressesOtherwiseLegalHighlights() {
        GameSession session = new GameSession(Board.createStandardBoard());
        session.loadGame(PgnCodec.read("[Result \"1-0\"]\n\n1. e4 1-0"));
        assertTrue(controller(session).legalDestinations(square("e7")).isEmpty());
    }

    @Test void drawAvailabilityIsReadOnlyAndTracksWhetherAHumanMayAct() {
        GameSession session = new GameSession(FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/KR6 w - - 100 51"));
        GameController controller = controller(session);
        var snapshot = session.snapshot();
        assertTrue(controller.canClaimDraw());
        assertTrue(controller.canClaimDraw());
        assertTrue(session.isCurrent(snapshot));
        controller.configure(new GameController.Settings(true, false, 1));
        assertFalse(controller.canClaimDraw());
        assertFalse(controller.claimDraw());
        assertTrue(controller.isThinking());
        controller.configure(new GameController.Settings(false, false, 1));
        assertTrue(controller.claimDraw());
        assertFalse(controller.canClaimDraw());
        assertTrue(controller.legalDestinations(square("b1")).isEmpty());
    }
}
