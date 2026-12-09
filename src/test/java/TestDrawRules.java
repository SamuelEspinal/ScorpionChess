import application.GameSession;
import engine.board.*;
import org.junit.jupiter.api.*;
import pgn.FenUtilities;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestDrawRules {
    private static final String ROOK_ENDGAME = "4k3/8/8/8/8/8/8/R3K3 w - - ";

    @Test
    void fiftyMovesAreClaimableNotAutomaticAndSeventyFiveAreAutomatic() {
        GameSession session = new GameSession(FenUtilities.createGameFromFEN(ROOK_ENDGAME + "100 51"));
        assertFalse(session.getResult().isTerminal());
        assertTrue(session.claimDraw());
        assertEquals(GameResult.Reason.FIFTY_MOVE_CLAIM, session.getResult().reason());
        assertFalse(session.applyMove(move(session.getBoard(), "a1a2")).getMoveStatus().isDone());
        assertEquals(GameResult.Reason.SEVENTY_FIVE_MOVE,
                GameResult.forBoard(FenUtilities.createGameFromFEN(ROOK_ENDGAME + "150 76")).reason());
    }

    @Test
    void checkmatePrecedesAutomaticCounterDraw() {
        Board board = FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/8/8 b - - 150 76");
        assertEquals(GameResult.Reason.CHECKMATE, GameResult.forBoard(board).reason());
        assertEquals("1-0", GameResult.forBoard(board).pgnToken());
    }

    @TestFactory
    Stream<DynamicTest> conservativeInsufficientMaterialCases() {
        return Stream.of("4k3/8/8/8/8/8/8/4K3 w - - 0 1",
                "4k3/8/8/8/8/8/8/2B1K3 w - - 0 1",
                "4k3/8/8/8/8/8/8/1N2K3 w - - 0 1",
                "4kb2/8/8/8/8/8/8/2B1K3 w - - 0 1",
                "4kb2/8/8/8/8/4B3/8/2B1K3 w - - 0 1")
                .map(text -> DynamicTest.dynamicTest(text, () -> {
                    Board board = FenUtilities.createGameFromFEN(text);
                    assertEquals(GameResult.Reason.INSUFFICIENT_MATERIAL, GameResult.forBoard(board).reason());
                    assertEquals(0, engine.ai.evaluation.StandardBoardEvaluator.get().evaluate(board, 3));
                }));
    }

    @Test
    void oppositeColourBishopsAndTwoKnightsAreNotAutomaticallyDead() {
        for (String text : List.of("2b1k3/8/8/8/8/8/8/2B1K3 w - - 0 1",
                "4k3/8/8/8/8/8/8/1N2K1N1 w - - 0 1",
                "1n2k3/8/8/8/8/8/8/1N2K3 w - - 0 1",
                "1n2k3/8/8/8/8/8/8/2B1K3 w - - 0 1",
                "4k3/8/8/8/8/8/8/2BBK3 w - - 0 1",
                "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1", ROOK_ENDGAME + "0 1")) {
            assertFalse(GameResult.insufficientMaterial(FenUtilities.createGameFromFEN(text)));
        }
    }

    @Test
    void repetitionClaimsAndFivefoldAutomaticDrawRespectUndoAndReset() {
        GameSession session = new GameSession(Board.createStandardBoard());
        cycle(session, 2);
        assertEquals(3, PositionKey.occurrences(session.getBoard()));
        assertFalse(session.getResult().isTerminal());
        assertTrue(session.claimDraw());
        assertEquals(GameResult.Reason.THREEFOLD_CLAIM, session.getResult().reason());
        session.undoLastMove();
        assertFalse(session.getResult().isTerminal());
        session.reset();
        assertEquals(1, PositionKey.occurrences(session.getBoard()));
        cycle(session, 4);
        assertEquals(GameResult.Reason.FIVEFOLD_REPETITION, session.getResult().reason());
        assertFalse(session.applyMove(move(session.getBoard(), "e2e4")).getMoveStatus().isDone());
        session.undoLastMove();
        assertFalse(session.getResult().isTerminal());
    }

    @Test
    void irrelevantOrPinnedEnPassantDoesNotChangeRepetitionIdentity() {
        for (String text : List.of("4k3/8/8/3p4/8/8/4P3/4K3 w - d6 0 1",
                "8/8/8/r4pPK/8/8/8/k7 w - f6 0 1")) {
            Board withEp = FenUtilities.createGameFromFEN(text);
            Board withoutEp = FenUtilities.createGameFromFEN(text.replace("d6", "-").replace("f6", "-"));
            assertEquals(PositionKey.of(withoutEp), PositionKey.of(withEp));
        }
        Board legalEp = FenUtilities.createGameFromFEN("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1");
        assertNotEquals(PositionKey.of(legalEp),
                PositionKey.of(FenUtilities.createGameFromFEN("4k3/8/8/3pP3/8/8/8/4K3 w - - 0 1")));
    }

    @Test
    void clocksAreExcludedButSideAndCastlingAreIncludedInIdentity() {
        Board root = Board.createStandardBoard();
        assertEquals(PositionKey.of(root), PositionKey.of(FenUtilities.createGameFromFEN(
                FenUtilities.START_FEN.replace("0 1", "21 32"))));
        assertNotEquals(PositionKey.of(root), PositionKey.of(FenUtilities.createGameFromFEN(
                FenUtilities.START_FEN.replace(" w ", " b "))));
        assertNotEquals(PositionKey.of(root), PositionKey.of(FenUtilities.createGameFromFEN(
                FenUtilities.START_FEN.replace("KQkq", "-"))));
    }

    private static void cycle(GameSession session, int times) {
        for (int i = 0; i < times; i++) {
            for (String move : List.of("g1f3", "g8f6", "f3g1", "f6g8")) {
                assertTrue(session.applyMove(move(session.getBoard(), move)).getMoveStatus().isDone());
            }
        }
    }
}
