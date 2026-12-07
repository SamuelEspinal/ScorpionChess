package engine.ai.search;

import engine.board.Move;
import java.util.List;

/** Null score and empty PV mean no iteration completed; move is a legal fallback. */
public record SearchResult(Move move, Integer score, int completedDepth, long nodes,
                           long elapsedMillis, List<Move> principalVariation, StopReason stopReason,
                           long cacheHits, long cacheCutoffs, int cacheEntries, long pvsProbes, long pvsResearches,
                           long aspirationFailLow, long aspirationFailHigh,
                           long nullProbes, long nullCutoffs, long lmrProbes, long lmrResearches) {
    public enum StopReason { DEPTH_LIMIT, NODE_LIMIT, TIME_LIMIT, SOFT_TIME_LIMIT, STOP_REQUEST, QUIESCENCE_LIMIT, TERMINAL, BOOK, FORCED_MOVE, WINNING_MATE }
    public SearchResult { principalVariation = List.copyOf(principalVariation); }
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
