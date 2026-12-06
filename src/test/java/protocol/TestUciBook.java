package protocol;

import engine.Player.ai.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestUciBook {
    @Test void bookIsLegalDeterministicAndCanBeDisabledOrRestricted() {
        List<String> lines = new ArrayList<>();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        AtomicInteger searches = new AtomicInteger();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) -> {
            searches.incrementAndGet();
            return new IterativeSearch().search(board, limits, control);
        }, OpeningBook::bundled)) {
            engine.accept("setoption name BookVariety value false");
            engine.accept("go depth 1"); jobs.remove().run();
            assertTrue(lines.contains("bestmove e2e4"));
            assertEquals(0, searches.get());
            assertFalse(lines.stream().anyMatch(line -> line.contains("score cp")));
            engine.accept("go depth 1 searchmoves a2a3"); jobs.remove().run();
            assertEquals("bestmove a2a3", lines.get(lines.size() - 1));
            assertEquals(1, searches.get());
            engine.accept("setoption name OwnBook value false");
            engine.accept("go depth 1"); jobs.remove().run();
            assertEquals(2, searches.get());
        }
    }

    @Test void bookFailureFallsBackAndChangingOptionsRevokesQueuedResults() {
        List<String> lines = new ArrayList<>();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) ->
                new IterativeSearch().search(board, limits, control), () -> { throw new IOException("fixture"); })) {
            engine.accept("go depth 1"); jobs.remove().run();
            assertTrue(lines.contains("info string book unavailable; searching"));
            assertTrue(lines.stream().anyMatch(line -> line.startsWith("bestmove ")));
            lines.clear();
            engine.accept("go depth 1");
            engine.accept("setoption name OwnBook value false"); jobs.remove().run();
            assertTrue(lines.isEmpty());
        }
    }
}
