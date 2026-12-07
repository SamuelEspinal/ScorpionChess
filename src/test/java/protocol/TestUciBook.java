package protocol;

import engine.ai.search.*;
import engine.ai.evaluation.*;
import engine.ai.book.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestUciBook {
    @Test void selectiveOptionsAreCapturedPerJobAndInvalidValuesLeaveItActive() {
        List<String> lines = new ArrayList<>();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        List<SearchOptions> captured = new ArrayList<>();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) -> {
            captured.add(control.options());
            return new IterativeSearch(control.options()).search(board, limits, control);
        })) {
            engine.accept("setoption name UseNullMove value true");
            engine.accept("setoption name UseLMR value true");
            engine.accept("setoption name UseQuietChecks value true");
            engine.accept("setoption name UseThreatQuiescence value true");
            engine.accept("go depth 1");
            engine.accept("setoption name UseLMR value invalid");
            jobs.remove().run();
            assertEquals(List.of(new SearchOptions(true, true, true, true)), captured);
            assertTrue(lines.stream().anyMatch(line -> line.startsWith("bestmove ")));
            engine.accept("go depth 1");
            engine.accept("setoption name UseLMR value false"); jobs.remove().run();
            assertEquals(1, captured.size(), "Revoked queued job must not run");
            engine.accept("setoption name UseThreatQuiescence value false");
            engine.accept("go depth 1"); jobs.remove().run();
            assertFalse(captured.get(1).threatQuiescence());
        }
    }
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
