package engine.ai.search;

/** Search entries, including retries and abandoned iterations. Depth-zero dispatch is counted only in quiescence.
 * Move cutoffs exclude stand pat, TT and null cutoffs. Re-search nodes include all nested work. */
public record SearchWork(long mainNodes, long quietNodes, int maximumPly, long ttProbes,
                         long mainMoveCutoffs, long mainFirstMoveCutoffs, long quietMoveCutoffs, long quietFirstMoveCutoffs,
                         long lmrAlphaImprovements, long lmrResearchNodes, long pvsResearchNodes) {
    public static SearchWork empty() { return new SearchWork(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0); }
}
