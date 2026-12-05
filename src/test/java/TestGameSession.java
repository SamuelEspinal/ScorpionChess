import application.GameSession;
import engine.Player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pgn.PGNUtilities;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestGameSession {
    @Test
    void startsAtSuppliedPositionWithEmptyHistory() {
        Board root = Board.createStandardBoard();
        GameSession session = new GameSession(root);
        assertSame(root, session.getBoard());
        assertTrue(session.getMoves().isEmpty());
        assertEquals(0, session.getRevision());
        assertTrue(session.isCurrent(session.snapshot()));
    }

    @Test
    void acceptedMoveCommitsBoardHistoryAndRevisionTogether() {
        GameSession session = standard();
        var before = session.snapshot();
        Move move = move(before.board(), "e2e4");
        MoveTransition result = session.applyMove(move);
        assertTrue(result.getMoveStatus().isDone());
        assertSame(before.board(), result.getFromBoard());
        assertSame(result.getToBoard(), session.getBoard());
        assertEquals(List.of(move), session.getMoves());
        assertEquals(before.revision() + 1, session.getRevision());
        assertFalse(session.isCurrent(before));
    }

    @Test
    void illegalNullAndWrongTurnMovesDoNotChangeAnySessionState() {
        GameSession session = standard();
        var before = session.snapshot();
        for (Move candidate : new Move[]{null, Move.MoveFactory.getNullMove(),
                move(before.board(), "e2e6"), move(before.board(), "e7e5")}) {
            assertFalse(session.applyMove(candidate).getMoveStatus().isDone());
            assertTrue(session.isCurrent(before));
            assertTrue(session.getMoves().isEmpty());
        }
    }

    @Test
    void historyIsAnImmutableSnapshotRatherThanALiveView() {
        GameSession session = standard();
        List<Move> emptyHistory = session.getMoves();
        session.applyMove(move(session.getBoard(), "e2e4"));
        List<Move> oneMove = session.getMoves();
        assertThrows(UnsupportedOperationException.class, oneMove::clear);
        session.applyMove(move(session.getBoard(), "e7e5"));
        assertTrue(emptyHistory.isEmpty());
        assertEquals(1, oneMove.size());
        assertEquals(2, session.getMoves().size());
    }

    @Test
    void undoRestoresExactPositionAndRemovesOneEntry() {
        GameSession session = standard();
        Board root = session.getBoard();
        session.applyMove(move(root, "e2e4"));
        Board afterWhite = session.getBoard();
        session.applyMove(move(afterWhite, "e7e5"));
        long revision = session.getRevision();
        assertTrue(session.undoLastMove());
        assertSame(afterWhite, session.getBoard());
        assertEquals(1, session.getMoves().size());
        assertTrue(session.getRevision() > revision);
        assertTrue(session.undoLastMove());
        assertSame(root, session.getBoard());
        assertTrue(session.getMoves().isEmpty());
    }

    @Test
    void emptyUndoIsANoOp() {
        GameSession session = standard();
        var before = session.snapshot();
        assertFalse(session.undoLastMove());
        assertTrue(session.isCurrent(before));
    }

    @Test
    void repeatedEquivalentMovesDoNotRemoveEarlierHistoryEntries() {
        GameSession session = standard();
        for (String notation : List.of("g1f3", "g8f6", "f3g1", "f6g8",
                "g1f3", "g8f6", "f3g1", "f6g8", "g1f3")) {
            assertTrue(session.applyMove(move(session.getBoard(), notation)).getMoveStatus().isDone());
        }
        assertEquals(session.getMoves().get(4), session.getMoves().get(8));
        Move earlierEquivalent = session.getMoves().get(4);
        assertTrue(session.undoLastMove());
        assertEquals(8, session.getMoves().size());
        assertSame(earlierEquivalent, session.getMoves().get(4));
    }

    @Test
    void resetReturnsToCustomRootAndClearsHistory() {
        Board root = fen("4k3/8/8/8/8/8/4P3/4K3 w - - 0 1");
        GameSession session = new GameSession(root);
        session.applyMove(move(root, "e2e4"));
        var beforeReset = session.snapshot();
        session.reset();
        assertSame(root, session.getBoard());
        assertTrue(session.getMoves().isEmpty());
        assertFalse(session.isCurrent(beforeReset));
    }

    @Test
    void loadingAnotherRootAlsoChangesFutureResetTarget() {
        GameSession session = standard();
        Board loaded = fen("4k3/4p3/8/8/8/8/8/4K3 b - - 0 1");
        session.reset(loaded);
        session.applyMove(move(loaded, "e7e5"));
        session.reset();
        assertSame(loaded, session.getBoard());
        assertTrue(session.getMoves().isEmpty());
    }

    @Test
    void resetInvalidatesOldWorkEvenWhenBoardObjectIsUnchanged() {
        GameSession session = standard();
        var old = session.snapshot();
        session.reset(old.board());
        assertSame(old.board(), session.getBoard());
        assertFalse(session.isCurrent(old));
        assertRejectedWithoutChange(session, move(old.board(), "e2e4"), old);
    }

    @Test
    void undoInvalidatesOldWorkEvenWhenItRestoresTheSameBoardObject() {
        GameSession session = standard();
        var old = session.snapshot();
        Move delayedMove = move(old.board(), "d2d4");
        session.applyMove(move(old.board(), "e2e4"));
        session.undoLastMove();
        assertSame(old.board(), session.getBoard());
        assertFalse(session.isCurrent(old));
        assertRejectedWithoutChange(session, delayedMove, old);
    }

    @Test
    void lateResultAfterAnotherMoveCannotOverwriteTheCurrentGame() {
        GameSession session = standard();
        var old = session.snapshot();
        Move delayedMove = move(old.board(), "d2d4");
        session.applyMove(move(old.board(), "e2e4"));
        assertRejectedWithoutChange(session, delayedMove, old);
    }

    @Test
    void settingsInvalidationPreservesPositionAndHistoryButRejectsPendingWork() {
        GameSession session = standard();
        session.applyMove(move(session.getBoard(), "e2e4"));
        var old = session.snapshot();
        List<Move> history = session.getMoves();
        Move delayedMove = move(old.board(), "e7e5");
        session.invalidatePendingWork();
        assertSame(old.board(), session.getBoard());
        assertEquals(history, session.getMoves());
        assertFalse(session.isCurrent(old));
        assertRejectedWithoutChange(session, delayedMove, old);
    }

    @Test
    void currentSnapshotAcceptsOneResultAndRejectsDuplicateCompletion() {
        GameSession session = standard();
        var starting = session.snapshot();
        Move result = move(starting.board(), "e2e4");
        assertTrue(session.applyMove(result, starting).getMoveStatus().isDone());
        assertRejectedWithoutChange(session, result, starting);
        assertEquals(1, session.getMoves().size());
    }

    @Test
    void differentSessionsCannotShareCompletionTokensEvenAtIdenticalPositions() {
        Board root = Board.createStandardBoard();
        GameSession first = new GameSession(root);
        GameSession second = new GameSession(root);
        assertEquals(first.getRevision(), second.getRevision());
        assertFalse(second.isCurrent(first.snapshot()));
        assertRejectedWithoutChange(second, move(root, "e2e4"), first.snapshot());
        assertFalse(second.isCurrent(null));
    }

    @Test
    void staleMoveCannotBeSmuggledInWithAFreshSnapshot() {
        GameSession session = standard();
        Move stale = move(session.getBoard(), "e2e4");
        session.applyMove(move(session.getBoard(), "g1f3"));
        session.applyMove(move(session.getBoard(), "g8f6"));
        assertRejectedWithoutChange(session, stale, session.snapshot());
    }

    @Test
    void invalidResultDoesNotConsumeACurrentSnapshot() {
        GameSession session = standard();
        var starting = session.snapshot();
        assertFalse(session.applyMove(Move.MoveFactory.getNullMove(), starting).getMoveStatus().isDone());
        assertTrue(session.isCurrent(starting));
        assertTrue(session.applyMove(move(starting.board(), "e2e4"), starting).getMoveStatus().isDone());
    }

    @Test
    void nullResetFailsWithoutPartiallyChangingState() {
        assertThrows(NullPointerException.class, () -> new GameSession(null));
        GameSession session = standard();
        session.applyMove(move(session.getBoard(), "e2e4"));
        var before = session.snapshot();
        List<Move> history = session.getMoves();
        assertThrows(NullPointerException.class, () -> session.reset(null));
        assertTrue(session.isCurrent(before));
        assertEquals(history, session.getMoves());
    }

    @Test
    void cancellingAPromotionChoiceDoesNotCommitAMove() {
        GameSession session = new GameSession(fen("7k/P7/8/8/8/8/8/7K w - - 0 1"));
        var starting = session.snapshot();
        assertRejectedWithoutChange(session, Move.MoveFactory.getNullMove(), starting);
        assertTrue(session.isCurrent(starting));
    }

    @Test
    void latePromotionChoiceAfterResetIsRejected() {
        GameSession session = new GameSession(fen("7k/P7/8/8/8/8/8/7K w - - 0 1"));
        var starting = session.snapshot();
        Move promotion = Move.MoveFactory.createMove(starting.board(), square("a7"), square("a8"),
                engine.pieces.Piece.PieceType.KNIGHT);
        session.reset();
        assertRejectedWithoutChange(session, promotion, starting);
    }

    @Test
    void pgnExporterConsumesSessionHistoryWithoutDependingOnSwing(@TempDir Path directory) throws Exception {
        GameSession session = standard();
        session.applyMove(move(session.getBoard(), "e2e4"));
        session.applyMove(move(session.getBoard(), "e7e5"));
        Path file = directory.resolve("game.pgn");
        PGNUtilities.writeGameToPGNFile(file.toFile(), session.getMoves());
        String text = Files.readString(file);
        assertTrue(text.contains("[PlyCount \"2\"]"));
        assertTrue(text.contains("e4 e5"));
        assertEquals(2, session.getMoves().size());
    }

    private static GameSession standard() {
        return new GameSession(Board.createStandardBoard());
    }

    private static void assertRejectedWithoutChange(GameSession session, Move move, GameSession.Snapshot token) {
        var before = session.snapshot();
        List<Move> history = session.getMoves();
        MoveTransition result = session.applyMove(move, token);
        assertEquals(Move.MoveStatus.ILLEGAL_MOVE, result.getMoveStatus());
        assertSame(before.board(), result.getToBoard());
        assertTrue(session.isCurrent(before));
        assertEquals(history, session.getMoves());
    }
}
