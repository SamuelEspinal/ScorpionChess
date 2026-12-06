import application.GameController;
import application.GameSession;
import engine.ai.search.*;
import engine.ai.evaluation.*;
import engine.ai.book.*;
import engine.board.Board;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestBookController {
    private static final class Job {
        final ComputerPlayer.Decision decision;
        final Consumer<Move> success;
        boolean cancelled;
        Job(ComputerPlayer.Decision decision, Consumer<Move> success) { this.decision = decision; this.success = success; }
        void complete() { success.accept(decision.move()); }
    }

    private static final class Rig {
        final GameSession session = new GameSession(Board.createStandardBoard());
        final List<Job> jobs = new ArrayList<>();
        final ComputerPlayer player = new ComputerPlayer(OpeningBook::bundled,
                (board, limits) -> new IterativeSearch().search(board, limits), new Random(1));
        final GameController controller;
        Move highlighted;
        boolean bookEnabled = true;

        Rig(boolean white, boolean black) {
            controller = new GameController(session, (board, depth, success, failure) -> {
                // Compute with the real adapter, but hold delivery to reproduce pending-worker races.
                var result = player.play(board, new SearchLimits(depth, 100_000, 60_000),
                        new OpeningBook.Options(bookEnabled, 32, false, false));
                Job job = new Job(result, success);
                jobs.add(job);
                return () -> job.cancelled = true;
            }, side -> null, new GameController.Listener() {
                @Override public void onStateChanged(Move move) { highlighted = move; }
                @Override public void onSearchFailed(Throwable error) { fail(error); }
            });
            controller.configure(new GameController.Settings(white, black, 1));
        }

        void human(String coordinates) {
            assertTrue(controller.playHumanMove(square(coordinates.substring(0, 2)),
                    square(coordinates.substring(2, 4))).getMoveStatus().isDone());
        }
        void toggle(boolean enabled) {
            controller.suspend();
            bookEnabled = enabled;
            controller.start();
        }
    }

    @Test void bookMovesForBothColoursCommitOnceAndDriveHighlights() {
        Rig white = new Rig(true, false);
        Job first = white.jobs.get(0);
        assertTrue(first.decision.fromBook());
        first.complete();
        first.complete();
        assertEquals(1, white.session.getMoves().size());
        assertSame(first.decision.move(), white.highlighted);
        Rig black = new Rig(false, true);
        black.human("e2e4");
        Job reply = black.jobs.get(0);
        assertTrue(reply.decision.fromBook());
        reply.complete();
        assertEquals(2, black.session.getMoves().size());
        assertEquals("e5", reply.decision.move().toString());
    }

    @Test void resetRejectsAnAlreadyComputedBookResultAndSchedulesAFreshOne() {
        Rig rig = new Rig(true, false);
        Job old = rig.jobs.get(0);
        rig.controller.reset(Board.createStandardBoard());
        assertTrue(old.cancelled);
        old.complete();
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.controller.isThinking());
        rig.jobs.get(1).complete();
        assertEquals(1, rig.session.getMoves().size());
    }

    @Test void undoRevokesBookReplyAndTheRepeatedPositionIsLookedUpAfresh() {
        Rig rig = new Rig(false, true);
        Board start = rig.session.getBoard();
        rig.human("e2e4");
        Job old = rig.jobs.get(0);
        assertTrue(rig.controller.undo());
        assertSame(start, rig.session.getBoard());
        old.complete();
        assertTrue(rig.session.getMoves().isEmpty());
        rig.human("e2e4");
        assertTrue(rig.jobs.get(1).decision.fromBook());
        rig.jobs.get(1).complete();
        assertEquals(2, rig.session.getMoves().size());
    }

    @Test void fenImportPreservesTheImportedStateAgainstAnOldBookCompletion() {
        Rig rig = new Rig(true, false);
        Job old = rig.jobs.get(0);
        rig.controller.loadFen("6k1/8/8/8/8/8/8/5RK1 w - - 0 40");
        String imported = rig.controller.exportFen();
        old.complete();
        assertEquals(imported, rig.controller.exportFen());
        assertTrue(rig.session.getMoves().isEmpty());
        assertFalse(rig.jobs.get(1).decision.fromBook());
    }

    @Test void pgnImportChoosesTheNewOpeningAndRejectsAnOldBookCompletion() {
        Rig rig = new Rig(true, false);
        Job old = rig.jobs.get(0);
        rig.controller.loadPgn("1. d4 d5 *");
        old.complete();
        assertEquals(2, rig.session.getMoves().size());
        Job replacement = rig.jobs.get(1);
        assertTrue(replacement.decision.fromBook());
        assertEquals("c4", replacement.decision.move().toString());
        replacement.complete();
        assertEquals(3, rig.session.getMoves().size());
    }

    @Test void togglingBookCancelsAndRestartsPendingWorkWithCapturedOptions() {
        Rig rig = new Rig(true, false);
        Job book = rig.jobs.get(0);
        rig.toggle(false);
        Job search = rig.jobs.get(1);
        assertTrue(book.cancelled);
        assertFalse(search.decision.fromBook());
        book.complete();
        assertTrue(rig.session.getMoves().isEmpty());
        rig.toggle(true);
        assertTrue(search.cancelled);
        search.complete();
        assertTrue(rig.session.getMoves().isEmpty());
        assertTrue(rig.jobs.get(2).decision.fromBook());
        rig.jobs.get(2).complete();
        assertEquals(1, rig.session.getMoves().size());
    }

    @Test void playerDeviationFallsBackToActualSearch() {
        Rig rig = new Rig(true, false);
        rig.jobs.get(0).complete();
        rig.human("a7a6");
        assertFalse(rig.jobs.get(1).decision.fromBook());
        rig.jobs.get(1).complete();
        assertEquals(3, rig.session.getMoves().size());
    }

    @Test void aiVersusAiBookPlaySchedulesOneSuccessorAtATime() {
        Rig rig = new Rig(true, true);
        for (int ply = 0; ply < 6; ply++) {
            assertEquals(ply + 1, rig.jobs.size());
            rig.jobs.get(ply).complete();
            assertEquals(ply + 1, rig.session.getMoves().size());
        }
        assertEquals(7, rig.jobs.size());
        assertTrue(rig.controller.isThinking());
    }
}
