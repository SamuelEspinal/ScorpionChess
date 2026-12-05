import application.GameController;
import application.GameSession;
import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

/** Manual completions exercise races deterministically, without Swing or sleeps. */
public class TestGameController {
    @Test
    void humanMoveUpdatesViewOnceAndStartsOnlyTheNextComputerTurn() {
        Rig rig = standard();
        rig.controller.configure(new GameController.Settings(false, true, 3));
        assertTrue(rig.jobs.isEmpty());
        assertTrue(rig.human("e2e4"));
        assertEquals(List.of("state"), rig.events);
        assertEquals(1, rig.session.getMoves().size());
        assertEquals(1, rig.jobs.size());
        assertSame(rig.session.getBoard(), rig.job(0).board);
        assertEquals(3, rig.job(0).depth);
        assertTrue(rig.controller.isThinking());
    }

    @Test
    void repeatedStartNotificationsDoNotCreateCompetingJobs() {
        Rig rig = computerWhite();
        for (int i = 0; i < 5; i++) rig.controller.start();
        assertEquals(1, rig.jobs.size());
        assertTrue(rig.controller.isThinking());
    }

    @Test
    void humanCannotMoveDuringAComputerTurn() {
        Rig rig = computerWhite();
        assertFalse(rig.human("e2e4"));
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.events.isEmpty());
        assertEquals(1, rig.jobs.size());
    }

    @Test
    void invalidOrWrongColourHumanMoveProducesNoEventsOrHistory() {
        Rig rig = standard();
        for (String move : List.of("e2e6", "e7e5", "a3a4", "e1e2")) assertFalse(rig.human(move));
        assertTrue(rig.events.isEmpty());
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.jobs.isEmpty());
    }

    @Test
    void aiCompletionCommitsOnceAndDeliversComputerHighlight() {
        Rig rig = computerWhite();
        Job job = rig.job(0);
        Move result = move(job.board, "e2e4");
        job.success.accept(result);
        assertEquals(List.of(result), rig.session.getMoves());
        assertEquals(List.of("state"), rig.events);
        assertSame(result, rig.lastComputerMove);
        assertFalse(rig.controller.isThinking());
        job.success.accept(result);
        job.failure.accept(new IllegalStateException("late duplicate"));
        assertEquals(1, rig.session.getMoves().size());
        assertEquals(List.of("state"), rig.events);
    }

    @Test
    void aiVsAiSchedulesOneSuccessorAtATime() {
        Rig rig = standard();
        rig.controller.configure(new GameController.Settings(true, true, 2));
        rig.job(0).success.accept(move(rig.job(0).board, "e2e4"));
        rig.job(1).success.accept(move(rig.job(1).board, "e7e5"));
        assertEquals(3, rig.jobs.size());
        assertEquals(2, rig.session.getMoves().size());
        rig.job(0).success.accept(move(rig.job(0).board, "d2d4"));
        assertEquals(3, rig.jobs.size());
        assertTrue(rig.controller.isThinking());
    }

    @Test
    void resetRejectsOldResultWithoutClearingReplacementOwnership() {
        Rig rig = computerWhite();
        Job old = rig.job(0);
        rig.controller.reset(Board.createStandardBoard());
        Job replacement = rig.job(1);
        assertTrue(old.cancelled);
        old.success.accept(move(old.board, "e2e4"));
        old.failure.accept(new IllegalStateException("old failure"));
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.controller.isThinking());
        assertEquals(List.of("state"), rig.events);
        replacement.success.accept(move(replacement.board, "d2d4"));
        assertEquals(1, rig.session.getMoves().size());
        assertEquals(2, rig.events.size());
    }

    @Test
    void undoDuringThinkingCancelsAndRejectsTheOldReply() {
        Rig rig = standard();
        rig.controller.configure(new GameController.Settings(false, true, 3));
        assertTrue(rig.human("e2e4"));
        Job old = rig.job(0);
        assertTrue(rig.controller.undo());
        assertTrue(old.cancelled);
        assertTrue(rig.session.getMoves().isEmpty());
        assertFalse(rig.controller.isThinking());
        old.success.accept(move(old.board, "e7e5"));
        assertTrue(rig.session.getMoves().isEmpty());
        assertEquals(2, rig.events.size());
    }

    @Test
    void undoOfAiMoveStartsFreshReplyAndOldDuplicateCannotReplaceIt() {
        Rig rig = standard();
        rig.controller.configure(new GameController.Settings(false, true, 3));
        rig.human("e2e4");
        Job old = rig.job(0);
        old.success.accept(move(old.board, "e7e5"));
        assertTrue(rig.controller.undo());
        Job replacement = rig.job(1);
        assertSame(old.board, replacement.board);
        old.success.accept(move(old.board, "e7e5"));
        assertEquals(1, rig.session.getMoves().size());
        assertTrue(rig.controller.isThinking());
        replacement.success.accept(move(replacement.board, "c7c5"));
        assertEquals(2, rig.session.getMoves().size());
    }

    @Test
    void settingsChangeReplacesJobWithCapturedNewDepth() {
        Rig rig = computerWhite();
        Job old = rig.job(0);
        rig.controller.configure(new GameController.Settings(true, false, 6));
        assertTrue(old.cancelled);
        assertEquals(6, rig.job(1).depth);
        old.failure.accept(new RuntimeException("obsolete"));
        assertTrue(rig.events.isEmpty());
        assertTrue(rig.controller.isThinking());
        rig.job(1).success.accept(move(rig.job(1).board, "e2e4"));
        assertEquals(1, rig.session.getMoves().size());
    }

    @Test
    void switchingAiToHumanDiscardsPendingResult() {
        Rig rig = computerWhite();
        Job old = rig.job(0);
        rig.controller.configure(new GameController.Settings(false, false, 4));
        old.success.accept(move(old.board, "e2e4"));
        assertTrue(old.cancelled);
        assertFalse(rig.controller.isThinking());
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.human("d2d4"));
    }

    @Test
    void suspendRevokesOwnershipBeforeCancellationCallback() {
        Rig rig = computerWhite();
        Job old = rig.job(0);
        old.onCancel = () -> old.success.accept(move(old.board, "e2e4"));
        rig.controller.suspend();
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.events.isEmpty());
        assertFalse(rig.controller.isThinking());
    }

    @Test
    void rejectedAiMovesNeverEnterHistoryAndReportFailure() {
        for (String coordinates : List.of("e2e6", "e7e5")) {
            Rig rig = computerWhite();
            rig.job(0).success.accept(move(rig.job(0).board, coordinates));
            assertTrue(rig.session.getMoves().isEmpty());
            assertEquals(List.of("error"), rig.events);
            assertFalse(rig.controller.isThinking());
        }
    }

    @Test
    void nullAndStaleAiResultsAreRejected() {
        Rig rig = computerWhite();
        rig.job(0).success.accept(null);
        assertTrue(rig.session.getMoves().isEmpty());
        assertEquals(List.of("error"), rig.events);

        Rig stale = new Rig(play(Board.createStandardBoard(), "g1f3", "g8f6"));
        stale.controller.configure(new GameController.Settings(true, false, 2));
        stale.job(0).success.accept(move(Board.createStandardBoard(), "e2e4"));
        assertTrue(stale.session.getMoves().isEmpty());
        assertEquals(List.of("error"), stale.events);
    }

    @Test
    void searchFailureAndCancellationLeavePositionUntouched() {
        Rig rig = computerWhite();
        Board original = rig.session.getBoard();
        rig.job(0).failure.accept(new IllegalStateException("engine failed"));
        assertSame(original, rig.session.getBoard());
        assertEquals(List.of("error"), rig.events);
        assertFalse(rig.controller.isThinking());
        rig.controller.start();
        rig.job(1).failure.accept(new CancellationException());
        assertEquals(List.of("error"), rig.events);
        assertFalse(rig.controller.isThinking());
    }

    @Test
    void adapterStartupExceptionReleasesOwnership() {
        GameSession session = new GameSession(Board.createStandardBoard());
        List<Throwable> errors = new ArrayList<>();
        GameController controller = new GameController(session,
                (board, depth, success, failure) -> { throw new IllegalStateException("startup"); },
                side -> null, new GameController.Listener() {
                    @Override public void onSearchFailed(Throwable error) { errors.add(error); }
                });
        controller.configure(new GameController.Settings(true, false, 2));
        assertFalse(controller.isThinking());
        assertEquals(1, errors.size());
        assertTrue(session.getMoves().isEmpty());
    }

    @Test
    void synchronousAdapterCompletionIsSafe() {
        GameSession session = new GameSession(Board.createStandardBoard());
        GameController controller = new GameController(session,
                (board, depth, success, failure) -> {
                    success.accept(move(board, "e2e4"));
                    return () -> {};
                }, side -> null, new GameController.Listener() {});
        controller.configure(new GameController.Settings(true, false, 2));
        assertEquals(1, session.getMoves().size());
        assertFalse(controller.isThinking());
    }

    @TestFactory
    Stream<DynamicTest> humanTerminalMoveNotifiesExactlyOnceAfterStateChange() {
        return Stream.of(GameController.Outcome.CHECKMATE, GameController.Outcome.STALEMATE)
                .map(outcome -> DynamicTest.dynamicTest(outcome.toString(), () -> {
                    Rig rig = new Rig(fen("k7/8/1QK5/8/8/8/8/8 w - - 0 1"));
                    assertTrue(rig.human(outcome == GameController.Outcome.CHECKMATE ? "b6b7" : "b6c7"));
                    assertEquals(List.of("state", outcome.toString()), rig.events);
                    assertEquals(Alliance.BLACK, rig.terminalSide);
                    rig.controller.start();
                    rig.controller.start();
                    assertFalse(rig.human("a8a7"));
                    assertEquals(2, rig.events.size());
                    assertTrue(rig.jobs.isEmpty());
                }));
    }

    @Test
    void settingsChangesDoNotRepeatAnAlreadyAnnouncedGameOver() {
        Rig rig = new Rig(fen("k7/2Q5/2K5/8/8/8/8/8 b - - 0 1"));
        rig.controller.start();
        rig.controller.configure(new GameController.Settings(true, true, 3));
        rig.controller.configure(new GameController.Settings(false, false, 4));
        assertEquals(List.of("STALEMATE"), rig.events);
        assertTrue(rig.jobs.isEmpty());
    }

    @Test
    void explicitResetCanAnnounceANewTerminalGameAtTheSameBoardObject() {
        Rig rig = new Rig(fen("k7/2Q5/2K5/8/8/8/8/8 b - - 0 1"));
        rig.controller.start();
        rig.controller.reset(rig.session.getBoard());
        assertEquals(List.of("STALEMATE", "state", "STALEMATE"), rig.events);
    }

    @Test
    void aiCheckmateDoesNotStartAnotherComputerTurn() {
        Rig rig = new Rig(fen("k7/8/1QK5/8/8/8/8/8 w - - 0 1"));
        rig.controller.configure(new GameController.Settings(true, true, 2));
        rig.job(0).success.accept(move(rig.job(0).board, "b6b7"));
        assertEquals(List.of("state", "CHECKMATE"), rig.events);
        assertEquals(1, rig.jobs.size());
        assertFalse(rig.controller.isThinking());
    }

    @TestFactory
    Stream<DynamicTest> promotionChoiceIsCommittedThroughController() {
        return Stream.of(Piece.PieceType.QUEEN, Piece.PieceType.ROOK,
                Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT)
                .map(type -> DynamicTest.dynamicTest(type.toString(), () -> {
                    Rig rig = promotion();
                    rig.choice = side -> type;
                    assertTrue(rig.human("a7a8"));
                    assertEquals(type, rig.session.getBoard().getPiece(square("a8")).getPieceType());
                    assertEquals(1, rig.prompts);
                    assertEquals(type == Piece.PieceType.BISHOP || type == Piece.PieceType.KNIGHT
                            ? List.of("state", "DRAW") : List.of("state"), rig.events);
                }));
    }

    @Test
    void cancelledOrInvalidPromotionChoiceDoesNotChangeSession() {
        for (Piece.PieceType type : new Piece.PieceType[]{null, Piece.PieceType.KING}) {
            Rig rig = promotion();
            var original = rig.session.snapshot();
            rig.choice = side -> type;
            assertFalse(rig.human("a7a8"));
            assertTrue(rig.session.isCurrent(original));
            assertTrue(rig.events.isEmpty());
        }
    }

    @Test
    void resetDuringPromotionPromptInvalidatesReturnedChoice() {
        Rig rig = promotion();
        rig.choice = side -> {
            rig.controller.reset(rig.session.getBoard());
            return Piece.PieceType.KNIGHT;
        };
        assertFalse(rig.human("a7a8"));
        assertTrue(rig.session.getMoves().isEmpty());
        assertEquals(Piece.PieceType.PAWN, rig.session.getBoard().getPiece(square("a7")).getPieceType());
        assertEquals(List.of("state"), rig.events); // Reset's event only.
    }

    @Test
    void setupDuringPromotionPromptInvalidatesChoiceAndStartsNewAi() {
        Rig rig = promotion();
        rig.choice = side -> {
            rig.controller.configure(new GameController.Settings(true, false, 3));
            return Piece.PieceType.KNIGHT;
        };
        assertFalse(rig.human("a7a8"));
        assertTrue(rig.session.getMoves().isEmpty());
        assertEquals(1, rig.jobs.size());
        assertTrue(rig.controller.isThinking());
    }

    @Test
    void illegalPromotionDoesNotOpenTheChooser() {
        Rig rig = new Rig(fen("k3rn2/4P3/8/8/8/8/8/4K3 w - - 0 1"));
        assertFalse(rig.human("e7f8"));
        assertEquals(0, rig.prompts);
        assertTrue(rig.events.isEmpty());
    }

    @Test
    void emptyUndoAndInvalidResetHaveNoStateNotification() {
        Rig rig = standard();
        assertFalse(rig.controller.undo());
        assertTrue(rig.events.isEmpty());
        assertThrows(NullPointerException.class, () -> rig.controller.reset(null));
        assertTrue(rig.events.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new GameController.Settings(false, false, 0));
    }

    private static Rig standard() { return new Rig(Board.createStandardBoard()); }
    private static Rig promotion() { return new Rig(fen("7k/P7/8/8/8/8/8/7K w - - 0 1")); }
    private static Rig computerWhite() {
        Rig rig = standard();
        rig.controller.configure(new GameController.Settings(true, false, 3));
        return rig;
    }

    private static final class Job {
        final Board board;
        final int depth;
        final Consumer<Move> success;
        final Consumer<Throwable> failure;
        boolean cancelled;
        Runnable onCancel = () -> {};
        Job(Board board, int depth, Consumer<Move> success, Consumer<Throwable> failure) {
            this.board = board; this.depth = depth; this.success = success; this.failure = failure;
        }
    }

    private static final class Rig {
        final GameSession session;
        final GameController controller;
        final List<Job> jobs = new ArrayList<>();
        final List<String> events = new ArrayList<>();
        Function<Alliance, Piece.PieceType> choice = side -> null;
        int prompts;
        Move lastComputerMove;
        Alliance terminalSide;

        Rig(Board board) {
            session = new GameSession(board);
            controller = new GameController(session, (position, depth, success, failure) -> {
                Job job = new Job(position, depth, success, failure);
                jobs.add(job);
                return () -> { job.cancelled = true; job.onCancel.run(); };
            }, side -> { prompts++; return choice.apply(side); }, new GameController.Listener() {
                @Override public void onStateChanged(Move move) {
                    lastComputerMove = move;
                    events.add("state");
                }
                @Override public void onGameOver(GameController.Outcome outcome, Alliance side) {
                    terminalSide = side;
                    events.add(outcome.toString());
                }
                @Override public void onSearchFailed(Throwable error) { events.add("error"); }
            });
        }

        Job job(int index) { return jobs.get(index); }
        boolean human(String coordinates) {
            return controller.playHumanMove(square(coordinates.substring(0, 2)),
                    square(coordinates.substring(2, 4))).getMoveStatus().isDone();
        }
    }
}
