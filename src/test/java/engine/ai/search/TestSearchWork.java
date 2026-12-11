package engine.ai.search;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestSearchWork {
    @Test void bothBackendsCountEntriesAndResearchesWithoutChangingProfiledWork() {
        for (boolean bits : new boolean[]{false, true}) {
            var engine = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true,
                    new SearchOptions(false, true, false, true, bits, true, false));
            var limits = new SearchLimits(4, 1000000, 1);
            var plain = engine.search(Board.createStandardBoard(), limits);
            var profiled = engine.profile(Board.createStandardBoard(), limits).result();
            assertEquals(plain.work(), profiled.work());
            assertEquals(plain.nodes(), profiled.nodes());
            assertEquals(plain.principalVariation(), profiled.principalVariation());
            SearchWork w = plain.work();
            assertEquals(plain.nodes(), w.mainNodes() + w.quietNodes());
            assertTrue(w.mainNodes() > 0 && w.quietNodes() > 0);
            assertTrue(w.maximumPly() >= plain.completedDepth());
            assertTrue(w.ttProbes() >= plain.cacheHits() && plain.cacheHits() >= plain.cacheCutoffs());
            assertTrue(w.mainMoveCutoffs() >= w.mainFirstMoveCutoffs() && w.mainFirstMoveCutoffs() > 0);
            assertTrue(w.quietMoveCutoffs() >= w.quietFirstMoveCutoffs());
            assertTrue(plain.lmrResearches() <= plain.lmrProbes());
            assertTrue(w.lmrAlphaImprovements() <= plain.lmrResearches());
            assertTrue(plain.pvsResearches() > 0 && w.pvsResearchNodes() >= plain.pvsResearches());
        }
    }

    @Test void abandonedIterationStillCountsWorkAndDoesNotPublishItsDepth() {
        var engine = new IterativeSearch(() -> 0L);
        var root = Board.createStandardBoard();
        var first = engine.search(root, new SearchLimits(1, 100000, 1));
        var limited = engine.search(root, new SearchLimits(10, first.nodes() + 3, 1));
        assertEquals(1, limited.completedDepth());
        assertEquals(first.principalVariation(), limited.principalVariation());
        assertEquals(limited.nodes(), limited.work().mainNodes() + limited.work().quietNodes());
        assertEquals(first.nodes() + 3, limited.nodes());
        assertEquals(SearchResult.StopReason.NODE_LIMIT, limited.stopReason());
    }
}
