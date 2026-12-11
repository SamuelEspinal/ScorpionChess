package protocol;

import engine.ai.book.OpeningBook;
import engine.ai.search.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestUciClockAccounting {
    @Test void queueAndBookMissConsumeOneBudgetWithoutChangingItsOriginalAllocation() {
        AtomicLong clock = new AtomicLong();
        AtomicReference<SearchLimits> seen = new AtomicReference<>();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        List<String> lines = new ArrayList<>();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) -> {
            seen.set(limits);
            control.requestStop();
            return new IterativeSearch().search(board, limits, control);
        }, () -> { clock.addAndGet(150_000_000); throw new IOException("slow book miss"); }, clock::get)) {
            engine.accept("go movetime 1000");
            clock.addAndGet(100_000_000);
            jobs.remove().run();
            assertEquals(1000, seen.get().maxMillis());
            assertEquals(750_000_000, seen.get().remainingHardNanos());
            assertEquals(750_000_000, seen.get().remainingSoftNanos());
            assertTrue(lines.stream().anyMatch(line -> line.startsWith("info string request overhead_ns=250000000 ")));
            assertEquals(1, lines.stream().filter(line -> line.startsWith("bestmove ")).count());
        }
    }

    @Test void alreadyExpiredQueuedRequestReturnsAnUnscoredFallbackWithoutACompletedIteration() {
        AtomicLong clock = new AtomicLong();
        AtomicReference<SearchResult> result = new AtomicReference<>();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        List<String> lines = new ArrayList<>();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) -> {
            assertEquals(5000, limits.clockContext().remainingMillis());
            assertEquals(0, limits.remainingHardNanos());
            var value = new IterativeSearch().search(board, limits, control);
            result.set(value);
            return value;
        }, null, clock::get)) {
            engine.accept("go wtime 5000 btime 5000 winc 3000 binc 3000");
            clock.set(6_000_000_000L);
            jobs.remove().run();
            assertEquals(SearchResult.StopReason.TIME_LIMIT, result.get().stopReason());
            assertEquals(0, result.get().completedDepth());
            assertNull(result.get().score());
            assertTrue(result.get().elapsedMillis() >= 6000);
            assertTrue(engine.currentBoard().currentPlayer().makeMove(result.get().move()).getMoveStatus().isDone());
        }
    }

    @Test void bookHitReportsItsElapsedTimeAndBypassesTreeSearch() {
        AtomicLong clock = new AtomicLong();
        ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        List<String> lines = new ArrayList<>();
        try (var engine = new UciEngine(lines::add, jobs::add, (board, limits, control) -> {
            throw new AssertionError("Book hit must bypass tree search");
        }, () -> { clock.set(150_000_000); return OpeningBook.bundled(); }, clock::get)) {
            engine.accept("setoption name BookVariety value false");
            engine.accept("go movetime 1000");
            jobs.remove().run();
            assertTrue(lines.stream().anyMatch(line -> line.startsWith("info depth 0 nodes 0 time 150 ")));
            assertTrue(lines.stream().anyMatch(line -> line.contains("stop=BOOK fallback=false")));
            assertTrue(lines.contains("bestmove e2e4"));
        }
    }
}
