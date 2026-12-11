package engine.ai.search;

import engine.board.Move;
import java.util.List;

/** Null score and empty PV mean no iteration completed; move is a legal fallback. */
public record SearchResult(Move move, Integer score, int completedDepth, long nodes,
                           long elapsedMillis, List<Move> principalVariation, StopReason stopReason,
                           long cacheHits, long cacheCutoffs, int cacheEntries, long pvsProbes, long pvsResearches,
                           long aspirationFailLow, long aspirationFailHigh,
                           long nullProbes, long nullCutoffs, long lmrProbes, long lmrResearches, SearchTiming timing, SearchWork work) {
    public enum StopReason { DEPTH_LIMIT, NODE_LIMIT, TIME_LIMIT, SOFT_TIME_LIMIT, STOP_REQUEST, QUIESCENCE_LIMIT, TERMINAL, BOOK, FORCED_MOVE, WINNING_MATE, NEXT_DEPTH_FORECAST, CLOCK_BANK }
    public SearchResult { principalVariation = List.copyOf(principalVariation); }
    public SearchResult(Move move, Integer score, int depth, long nodes, long elapsed,
                        List<Move> pv, StopReason reason, long hits, long cutoffs, int entries,
                        long probes, long researches, long failLow, long failHigh,
                        long nullProbes, long nullCutoffs, long lmrProbes, long lmrResearches, SearchTiming timing) {
        this(move, score, depth, nodes, elapsed, pv, reason, hits, cutoffs, entries, probes, researches,
                failLow, failHigh, nullProbes, nullCutoffs, lmrProbes, lmrResearches, timing, SearchWork.empty());
    }
    public SearchResult(Move move, Integer score, int depth, long nodes, long elapsed,
                        List<Move> pv, StopReason reason, long hits, long cutoffs, int entries,
                        long probes, long researches, long failLow, long failHigh,
                        long nullProbes, long nullCutoffs, long lmrProbes, long lmrResearches) {
        this(move, score, depth, nodes, elapsed, pv, reason, hits, cutoffs, entries, probes, researches,
                failLow, failHigh, nullProbes, nullCutoffs, lmrProbes, lmrResearches, SearchTiming.empty());
    }
    public SearchResult(Move move, Integer score, int completedDepth, long nodes, long elapsedMillis,
                        List<Move> principalVariation, StopReason stopReason, long cacheHits, long cacheCutoffs,
                        int cacheEntries, long pvsProbes, long pvsResearches, long aspirationFailLow, long aspirationFailHigh) {
        this(move, score, completedDepth, nodes, elapsedMillis, principalVariation, stopReason, cacheHits,
                cacheCutoffs, cacheEntries, pvsProbes, pvsResearches, aspirationFailLow, aspirationFailHigh, 0, 0, 0, 0);
    }
    public SearchResult(Move move, Integer score, int completedDepth, long nodes, long elapsedMillis,
                        List<Move> principalVariation, StopReason stopReason, long cacheHits, long cacheCutoffs, int cacheEntries) {
        this(move, score, completedDepth, nodes, elapsedMillis, principalVariation, stopReason, cacheHits, cacheCutoffs, cacheEntries, 0, 0, 0, 0);
    }
}
