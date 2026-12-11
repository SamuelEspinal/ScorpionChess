package engine.ai.search;

import engine.ai.evaluation.PawnStructureCache;
import engine.ai.evaluation.StandardBoardEvaluator;

import engine.board.Board;
import engine.board.GameResult;
import engine.board.Move;
import engine.player.MoveTransition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import static engine.ai.search.SearchResult.StopReason.*;

public final class IterativeSearch {
    private final LongSupplier clock;
    private final int cacheCapacity, pawnCacheCapacity;
    private final boolean historyEnabled, exchangeEnabled, counterEnabled, pvsEnabled, aspirationEnabled;
    private final SearchOptions options;
    private final MutableSearch mutable;
    public IterativeSearch() { this(System::nanoTime, 16_384); }
    public IterativeSearch(boolean cacheEnabled) { this(System::nanoTime, cacheEnabled ? 16_384 : 0); }
    public IterativeSearch(SearchOptions options) {
        this(System::nanoTime, 16_384, true, true, true, PawnStructureCache.DEFAULT_CAPACITY, true, true, options);
    }
    IterativeSearch(LongSupplier clock) { this(clock, 16_384); }
    IterativeSearch(LongSupplier clock, int cacheCapacity) { this(clock, cacheCapacity, true); }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled) {
        this(clock, cacheCapacity, historyEnabled, true);
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled) {
        this(clock, cacheCapacity, historyEnabled, exchangeEnabled, true);
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled) {
        this(clock, cacheCapacity, historyEnabled, exchangeEnabled, counterEnabled, PawnStructureCache.DEFAULT_CAPACITY);
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled, int pawnCacheCapacity) {
        this(clock, cacheCapacity, historyEnabled, exchangeEnabled, counterEnabled, pawnCacheCapacity, true);
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled, int pawnCacheCapacity, boolean pvsEnabled) {
        this(clock, cacheCapacity, historyEnabled, exchangeEnabled, counterEnabled, pawnCacheCapacity, pvsEnabled, true);
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled, int pawnCacheCapacity, boolean pvsEnabled, boolean aspirationEnabled) {
        this(clock, cacheCapacity, historyEnabled, exchangeEnabled, counterEnabled, pawnCacheCapacity, pvsEnabled, aspirationEnabled, SearchOptions.configured());
    }
    IterativeSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled, int pawnCacheCapacity, boolean pvsEnabled, boolean aspirationEnabled, SearchOptions options) {
        if (cacheCapacity < 0) throw new IllegalArgumentException("Negative cache capacity");
        if (pawnCacheCapacity < 0) throw new IllegalArgumentException("Negative pawn-cache capacity");
        this.clock = clock;
        this.cacheCapacity = cacheCapacity;
        this.historyEnabled = historyEnabled;
        this.exchangeEnabled = exchangeEnabled;
        this.counterEnabled = counterEnabled;
        this.pawnCacheCapacity = pawnCacheCapacity;
        this.pvsEnabled = pvsEnabled;
        this.aspirationEnabled = aspirationEnabled;
        this.options = java.util.Objects.requireNonNull(options);
        mutable = new MutableSearch(clock, cacheCapacity, historyEnabled, exchangeEnabled, counterEnabled,
                pawnCacheCapacity, pvsEnabled, aspirationEnabled, options);
    }

    private MutableSearch mutableSearch() { return mutable; }

    public SearchResult search(Board board, SearchLimits limits) {
        return search(board, limits, true);
    }

    public SearchResult search(Board board, SearchLimits limits, SearchControl control) {
        if (options.bitboards()) return mutableSearch().search(board, limits, java.util.Objects.requireNonNull(control), true, true, null);
        return new Run(limits, null, true, true, java.util.Objects.requireNonNull(control)).execute(board);
    }

    SearchResult search(Board board, SearchLimits limits, boolean reuseResult) {
        return search(board, limits, reuseResult, true);
    }

    SearchResult search(Board board, SearchLimits limits, boolean reuseResult, boolean reuseTransitions) {
        if (options.bitboards()) return mutableSearch().search(board, limits, new SearchControl(), reuseResult, reuseTransitions, null);
        return new Run(limits, null, reuseResult, reuseTransitions, new SearchControl()).execute(board);
    }

    public record ProfiledSearch(SearchResult result, Map<SearchProfiler.Metric, SearchProfiler.Sample> costs,
                                 Map<Integer, Map<String, Long>> rootNodes) {
        public ProfiledSearch {
            costs = Map.copyOf(costs);
            Map<Integer, Map<String, Long>> detached = new java.util.HashMap<>();
            rootNodes.forEach((depth, nodes) -> detached.put(depth, Map.copyOf(nodes)));
            rootNodes = Map.copyOf(detached);
        }
        public ProfiledSearch(SearchResult result, Map<SearchProfiler.Metric, SearchProfiler.Sample> costs) {
            this(result, costs, Map.of());
        }
    }

    public ProfiledSearch profile(Board board, SearchLimits limits) {
        return profile(board, limits, true);
    }

    public ProfiledSearch profile(Board board, SearchLimits limits, SearchControl control) {
        SearchProfiler profiler = new SearchProfiler();
        SearchResult result = options.bitboards() ? mutableSearch().search(board, limits, java.util.Objects.requireNonNull(control), true, true, profiler)
                : new Run(limits, profiler, true, true, java.util.Objects.requireNonNull(control)).execute(board);
        return new ProfiledSearch(result, profiler.snapshot(), profiler.rootSnapshot());
    }

    ProfiledSearch profile(Board board, SearchLimits limits, boolean reuseResult) {
        return profile(board, limits, reuseResult, true);
    }

    ProfiledSearch profile(Board board, SearchLimits limits, boolean reuseResult, boolean reuseTransitions) {
        SearchProfiler profiler = new SearchProfiler();
        SearchResult result = options.bitboards() ? mutableSearch().search(board, limits, new SearchControl(), reuseResult, reuseTransitions, profiler)
                : new Run(limits, profiler, reuseResult, reuseTransitions, new SearchControl()).execute(board);
        return new ProfiledSearch(result, profiler.snapshot(), profiler.rootSnapshot());
    }

    private record Value(int score, List<Move> line) {}
    private static final class BudgetStop extends RuntimeException {
        final SearchResult.StopReason reason;
        BudgetStop(SearchResult.StopReason reason) { super(null, null, false, false); this.reason = reason; }
    }

    private final class Run {
        final SearchLimits limits;
        final long hardNanos, softNanos;
        final long started = clock.getAsLong();
        final List<SearchTiming.Iteration> timings = new ArrayList<>();
        final long gcStarted = gcMillis();
        long preparation, abandoned, forecast;
        long nodes, pvsProbes, pvsResearches, aspirationFailLow, aspirationFailHigh;
        long nullProbes, nullCutoffs, lmrProbes, lmrResearches;
        long mainNodes, quietNodes, ttProbes, mainMoveCutoffs, mainFirstMoveCutoffs, quietMoveCutoffs, quietFirstMoveCutoffs;
        long lmrAlphaImprovements, lmrResearchNodes, pvsResearchNodes;
        int maximumPly;
        int restrictedSearch, syntheticSearch;
        final QuietMoveOrdering quietMoves = new QuietMoveOrdering(historyEnabled, counterEnabled);
        long cacheHits, cacheCutoffs;
        final TranspositionTable table = cacheCapacity == 0 ? null : new TranspositionTable(cacheCapacity);
        final PawnStructureCache pawnCache = pawnCacheCapacity == 0 ? null : new PawnStructureCache(pawnCacheCapacity);
        final SearchProfiler profiler;
        final boolean reuseResult, reuseTransitions;
        final SearchControl control;
        Run(SearchLimits limits, SearchProfiler profiler, boolean reuseResult, boolean reuseTransitions, SearchControl control) {
            this.limits = limits;
            hardNanos = limits.remainingHardNanos();
            softNanos = limits.remainingSoftNanos();
            this.profiler = profiler;
            this.reuseResult = reuseResult;
            this.reuseTransitions = reuseTransitions;
            this.control = control;
        }

        GameResult adjudicate(Board board) {
            return adjudicate(board, 0);
        }
        GameResult adjudicate(Board board, int ply) {
            return profiler == null ? resultFor(board, ply)
                    : profiler.measure(SearchProfiler.Metric.TERMINAL, () -> resultFor(board, ply));
        }
        GameResult resultFor(Board board, int ply) {
            if (syntheticSearch != 0) return GameResult.forSearchWithoutHistory(board);
            return ply == 0 ? GameResult.forBoard(board) : GameResult.forSearchContinuation(board);
        }

        int evaluate(Board board, GameResult result) {
            if (profiler != null) return profiler.measure(SearchProfiler.Metric.EVALUATION, () -> evaluateKnown(board, result));
            return evaluateKnown(board, result);
        }

        int evaluateKnown(Board board, GameResult result) {
            GameResult effective = reuseResult ? result : adjudicate(board);
            PawnStructureCache.Facts facts = pawnCache == null || effective.isTerminal() ? null : pawnCache.get(board);
            return StandardBoardEvaluator.get().evaluate(board, 0, effective, facts);
        }

        MoveTransition validate(Move move) {
            return profiler == null ? move.getBoard().currentPlayer().makeMove(move)
                    : profiler.measure(SearchProfiler.Metric.MOVE_VALIDATION, () -> move.getBoard().currentPlayer().makeMove(move));
        }

        Integer exchange(Move move, NodeTransitions transitions) {
            return profiler == null ? StaticExchangeEvaluator.estimate(move, this::check, transitions)
                    : profiler.measure(SearchProfiler.Metric.SEE, () -> StaticExchangeEvaluator.estimate(move, this::check, transitions));
        }

        String cacheKey(Board board) {
            String key = profiler == null ? TranspositionTable.key(board)
                    : profiler.measure(SearchProfiler.Metric.CACHE, () -> TranspositionTable.key(board));
            // Threat continuations at a leaf depend on recent moves as well as the current position.
            if (!options.threatQuiescence()) return key;
            key += "|pawnThreat=" + QueenThreats.context(board);
            return CheckingMoves.allowsEvasionChecks(board) ? key + "|evasionChecks" : key;
        }

        TranspositionTable.Entry probe(String key) {
            ttProbes++;
            return profiler == null ? table.probe(key) : profiler.measure(SearchProfiler.Metric.CACHE, () -> table.probe(key));
        }

        List<Move> bindLine(Board board, TranspositionTable.Entry entry) {
            return profiler == null ? TranspositionTable.bindLine(board, entry.line(), this::check)
                    : profiler.measure(SearchProfiler.Metric.CACHE, () -> TranspositionTable.bindLine(board, entry.line(), this::check));
        }

        void store(TranspositionTable.Entry entry) {
            if (profiler == null) table.store(entry);
            else profiler.measure(SearchProfiler.Metric.CACHE, () -> { table.store(entry); return null; });
        }

        void cancelled() {
            if (Thread.currentThread().isInterrupted()) throw new CancellationException("Search cancelled");
        }

        void check() {
            cancelled();
            if (control.isStopped()) throw new BudgetStop(STOP_REQUEST);
            if (nodes >= limits.maxNodes()) throw new BudgetStop(NODE_LIMIT);
            if (clock.getAsLong() - started >= hardNanos) {
                throw new BudgetStop(TIME_LIMIT);
            }
        }

        void visit(int ply, boolean quiet) {
            check(); nodes++;
            if (quiet) quietNodes++; else mainNodes++;
            maximumPly = Math.max(maximumPly, ply);
        }

        SearchResult execute(Board board) {
            cancelled();
            Move best = Move.MoveFactory.getNullMove();
            int legalCount = 0;
            boolean timedPlay = limits.maxNodes() == Long.MAX_VALUE && limits.maxMillis() != Long.MAX_VALUE;
            // Establish a legal fallback even when a tiny budget cannot finish depth one.
            for (Move move : board.currentPlayer().getLegalMoves()) {
                cancelled();
                if (validate(move).getMoveStatus().isDone()) {
                    legalCount++;
                    if (best == Move.MoveFactory.getNullMove() && control.allows(move)) best = move;
                    if ((!timedPlay || legalCount > 1) && best != Move.MoveFactory.getNullMove()) break;
                }
            }
            GameResult result = adjudicate(board);
            preparation = elapsedNanos();
            if (result.isTerminal()) {
                cancelled();
                return finish(Move.MoveFactory.getNullMove(), terminal(board, result, 0), 0, List.of(), TERMINAL);
            }
            if (best == Move.MoveFactory.getNullMove()) throw new IllegalArgumentException("No legal allowed root moves");
            if (timedPlay && legalCount == 1 && !control.isStopped()) {
                cancelled();
                return finish(best, null, 0, List.of(), FORCED_MOVE);
            }
            Integer score = null;
            int completed = 0;
            int stableIterations = 0;
            List<Move> pv = List.of();
            SearchResult.StopReason reason = DEPTH_LIMIT;
            for (int depth = 1; depth <= limits.maxDepth(); depth++) {
                long iterationStarted = clock.getAsLong(), nodesStarted = nodes;
                try {
                    Value value = iteration(board, depth, score, pv);
                    // Do not publish an iteration that completed after its deadline.
                    cancelled();
                    long elapsed = clock.getAsLong() - started;
                    if (elapsed >= hardNanos) {
                        throw new BudgetStop(TIME_LIMIT);
                    }
                    timings.add(new SearchTiming.Iteration(depth, clock.getAsLong() - iterationStarted, nodes - nodesStarted, true));
                    forecast = DepthForecast.next(timings);
                    boolean stable = score != null && Math.abs((long) score - value.score()) <= engine.config.SearchPolicyConfig.FORECAST_STABLE_SCORE_DELTA
                            && !pv.isEmpty() && pv.get(0).equals(value.line().get(0));
                    stableIterations = stable ? stableIterations + 1 : 0;
                    best = value.line().get(0);
                    score = value.score();
                    pv = value.line();
                    completed = depth;
                    if (control.hasListener()) control.publish(finish(best, score, completed, pv, DEPTH_LIMIT));
                    if (timedPlay && winningMate(board, score, pv)) {
                        reason = WINNING_MATE;
                        break;
                    }
                    if (depth < limits.maxDepth() && timedPlay
                            && ClockDecision.bank(limits, depth, stableIterations, board.currentPlayer().isInCheck(), score, elapsed, forecast)) {
                        reason = CLOCK_BANK;
                        break;
                    }
                    if (depth < limits.maxDepth() && timedPlay && limits.guardedClock() && depth >= engine.config.SearchPolicyConfig.FORECAST_MIN_DEPTH && stable
                            && !board.currentPlayer().isInCheck() && Math.abs(score) < engine.config.EvaluationConfig.MATE_SCORE
                            && DepthForecast.exceeds(elapsed, forecast, softNanos)) {
                        reason = NEXT_DEPTH_FORECAST;
                        break;
                    }
                    // Overhead may consume the soft target before search starts. Try useful depth,
                    // while every node still obeys the remaining hard deadline and cancellation.
                    if (depth < limits.maxDepth() && elapsed >= softNanos && (softNanos > 0 || depth >= 3)) {
                        reason = SOFT_TIME_LIMIT;
                        break;
                    }
                } catch (BudgetStop stop) {
                    abandoned = clock.getAsLong() - iterationStarted;
                    timings.add(new SearchTiming.Iteration(depth, abandoned, nodes - nodesStarted, false));
                    reason = stop.reason;
                    break;
                }
            }
            cancelled();
            return finish(best, score, completed, pv, reason);
        }

        long gcMillis() {
            long total = 0;
            for (var bean : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) total += Math.max(0, bean.getCollectionTime());
            return total;
        }

        SearchResult finish(Move move, Integer score, int depth, List<Move> pv, SearchResult.StopReason reason) {
            return new SearchResult(move, score, depth, nodes,
                    TimeUnit.NANOSECONDS.toMillis(elapsedNanos()), pv, reason,
                    cacheHits, cacheCutoffs, table == null ? 0 : table.size(), pvsProbes, pvsResearches, aspirationFailLow, aspirationFailHigh,
                    nullProbes, nullCutoffs, lmrProbes, lmrResearches,
                    new SearchTiming(preparation, abandoned, forecast, TimeUnit.NANOSECONDS.toMillis(softNanos), TimeUnit.NANOSECONDS.toMillis(hardNanos),
                            Math.max(0, gcMillis() - gcStarted), timings),
                    new SearchWork(mainNodes, quietNodes, maximumPly, ttProbes, mainMoveCutoffs, mainFirstMoveCutoffs,
                            quietMoveCutoffs, quietFirstMoveCutoffs, lmrAlphaImprovements, lmrResearchNodes, pvsResearchNodes));
        }

        long elapsedNanos() {
            long work = Math.max(0, clock.getAsLong() - started), prefix = limits.elapsedBeforeSearchNanos();
            return work > Long.MAX_VALUE - prefix ? Long.MAX_VALUE : work + prefix;
        }

        boolean winningMate(Board root, int score, List<Move> pv) {
            int relative = root.currentPlayer().getAlliance().isWhite() ? score : -score;
            if (relative < engine.config.EvaluationConfig.MATE_SCORE || pv.isEmpty()) return false;
            Board cursor = root;
            for (int i = 0; i < pv.size(); i++) {
                cancelled();
                if (control.isStopped()) return false;
                Move move = pgn.PgnCodec.rebind(cursor, pv.get(i));
                var transition = validate(move);
                if (!transition.getMoveStatus().isDone()) return false;
                cursor = transition.getToBoard();
                GameResult result = GameResult.forSearchContinuation(cursor);
                if (result.isTerminal()) return i == pv.size() - 1 && result.reason() == GameResult.Reason.CHECKMATE
                        && result.winner() == root.currentPlayer().getAlliance();
            }
            return false;
        }

        // Returns only after the full window or all aspiration failures have been resolved.
        Value iteration(Board board, int depth, Integer previousScore, List<Move> pv) {
            if (!aspirationEnabled || previousScore == null || depth < engine.config.SearchPolicyConfig.ASPIRATION_MIN_DEPTH
                    || Math.abs(previousScore) >= engine.config.EvaluationConfig.MATE_SCORE) {
                return full(board, depth, -AspirationWindow.INFINITY, AspirationWindow.INFINITY, 0, pv);
            }
            AspirationWindow window = new AspirationWindow(previousScore, engine.config.SearchPolicyConfig.ASPIRATION_HALF_WINDOW);
            while (true) {
                Value value = full(board, depth, window.alpha(), window.beta(), 0, pv);
                if (window.failedLow(value.score())) aspirationFailLow++;
                else if (window.failedHigh(value.score())) aspirationFailHigh++;
                if (!window.widen(value.score())) return value;
                check();
            }
        }

        int terminal(Board board, GameResult result, int ply) {
            if (result.isDraw()) return 0;
            int score = evaluate(board, result);
            return score + (result.winner().isWhite() ? 1 : -1) * (1000 - Math.min(ply, 1000));
        }

        Value full(Board board, int depth, int alpha, int beta, int ply, List<Move> previousPv) {
            return fullNode(board, depth, alpha, beta, ply, previousPv);
        }

        Value fullNode(Board board, int depth, int alpha, int beta, int ply, List<Move> previousPv) {
            if (depth == 0) return quiet(board, alpha, beta, ply, 8, 0);
            visit(ply, false);
            GameResult result = adjudicate(board, ply);
            if (result.isTerminal()) return new Value(terminal(board, result, ply), List.of());
            int originalAlpha = alpha, originalBeta = beta;
            boolean cacheAllowed = table != null && restrictedSearch == 0;
            String key = cacheAllowed ? cacheKey(board) : null;
            TranspositionTable.Entry entry = cacheAllowed ? probe(key) : null;
            Move cachedMove = null;
            if (profiler != null && cacheAllowed && entry == null) profiler.count(SearchProfiler.Metric.CACHE_MISS);
            if (entry != null) {
                cacheHits++;
                // Before an irreversible move, prior repetition history can change the score.
                // Exact remaining depth preserves the fixed-horizon search contract.
                Integer cachedScore = entry.cutoffScore(board, depth, ply, alpha, beta);
                if (profiler != null && cachedScore == null) {
                    profiler.count(switch (entry.rejection(board, depth, ply, alpha, beta)) {
                        case HISTORY -> SearchProfiler.Metric.CACHE_HISTORY_REJECT;
                        case CLOCK -> SearchProfiler.Metric.CACHE_CLOCK_REJECT;
                        case DEPTH -> SearchProfiler.Metric.CACHE_DEPTH_REJECT;
                        case WINDOW -> SearchProfiler.Metric.CACHE_WINDOW_REJECT;
                    });
                }
                if (cachedScore != null) {
                    List<Move> rebound = bindLine(board, entry);
                    check();
                    if (rebound != null && !rebound.isEmpty()) {
                        cacheCutoffs++;
                        if (profiler != null) profiler.count(SearchProfiler.Metric.CACHE_CUTOFF);
                        return new Value(cachedScore, rebound);
                    }
                    if (profiler != null) profiler.count(SearchProfiler.Metric.CACHE_LINE_REJECT);
                }
                if (!entry.line().isEmpty()) cachedMove = entry.line().get(0).bind(board);
                if (profiler != null && cachedMove != null) profiler.count(SearchProfiler.Metric.CACHE_MOVE_HINT);
            }
            boolean white = board.currentPlayer().getAlliance().isWhite();
            if (options.nullMove() && restrictedSearch == 0 && SelectiveSearchPolicy.nullEligible(board, depth, ply, alpha, beta)) {
                int staticScore = evaluate(board, result);
                if (white ? staticScore >= beta : staticScore <= alpha) {
                    nullProbes++;
                    Value scout, verification = null;
                    restrictedSearch++;
                    try {
                        syntheticSearch++;
                        try {
                            scout = full(SelectiveSearchPolicy.nullSnapshot(board), depth - 1 - engine.config.SearchPolicyConfig.NULL_REDUCTION,
                                    alpha, beta, ply + 1, List.of());
                        } finally { syntheticSearch--; }
                        if (white ? scout.score() >= beta : scout.score() <= alpha) {
                            // Verify on the real position, with selectivity and position-cache reuse disabled.
                            verification = full(board, depth - 1, alpha, beta, ply, List.of());
                        }
                    } finally { restrictedSearch--; }
                    if (verification != null && (white ? verification.score() >= beta : verification.score() <= alpha)) {
                        nullCutoffs++;
                        return new Value(white ? beta : alpha, List.of()); // Bound only; never a synthetic PV/mate.
                    }
                }
            }
            int best = white ? -2_000_000 : 2_000_000;
            List<Move> line = List.of();
            Move preferred = ply < previousPv.size() ? previousPv.get(ply) : null;
            if (preferred == null) preferred = cachedMove;
            NodeTransitions transitions = new NodeTransitions(board, this::validate, reuseTransitions && exchangeEnabled);
            int legalIndex = 0;
            Move protectedCounter = options.lateReductions() ? quietMoves.counterMove(board, transitions::apply) : null;
            for (Move move : orderedFull(board, preferred, ply, transitions)) {
                check();
                if (ply == 0 && !control.allows(move)) continue;
                var transition = transitions.apply(move);
                if (!transition.getMoveStatus().isDone()) continue;
                legalIndex++;
                List<Move> hint = move.equals(preferred) ? previousPv : List.of();
                Value child;
                long rootStarted = nodes;
                try {
                    boolean reduced = options.lateReductions() && restrictedSearch == 0 && !move.equals(preferred)
                            && !move.equals(protectedCounter) && quietMoves.killerPriority(move, ply) == 0
                            && quietMoves.historyPriority(move) == 0
                            && SelectiveSearchPolicy.reduce(board, move, transition.getToBoard(), depth, ply, legalIndex, alpha, beta);
                    if (reduced) {
                        lmrProbes++;
                        child = full(transition.getToBoard(), depth - 1 - engine.config.SearchPolicyConfig.LMR_REDUCTION,
                                alpha, beta, ply + 1, List.of());
                        if (white ? child.score() > alpha : child.score() < beta) {
                            lmrResearches++;
                            long retryStarted = nodes;
                            try { child = full(transition.getToBoard(), depth - 1, alpha, beta, ply + 1, hint); }
                            finally { lmrResearchNodes += nodes - retryStarted; }
                            if (white ? child.score() > alpha : child.score() < beta) lmrAlphaImprovements++;
                        }
                    } else if (pvsEnabled && !line.isEmpty() && beta - alpha > 1) {
                        pvsProbes++;
                        child = full(transition.getToBoard(), depth - 1, white ? alpha : beta - 1,
                                white ? alpha + 1 : beta, ply + 1, hint);
                        if (child.score() > alpha && child.score() < beta) {
                            pvsResearches++;
                            long retryStarted = nodes;
                            try { child = full(transition.getToBoard(), depth - 1, alpha, beta, ply + 1, hint); }
                            finally { pvsResearchNodes += nodes - retryStarted; }
                        }
                    } else child = full(transition.getToBoard(), depth - 1, alpha, beta, ply + 1, hint);
                } finally {
                    if (profiler != null && ply == 0) profiler.root(depth, move, nodes - rootStarted);
                }
                if (white ? child.score() > best : child.score() < best) {
                    best = child.score(); line = prepend(move, child.line());
                }
                if (white) alpha = Math.max(alpha, best); else beta = Math.min(beta, best);
                if (alpha >= beta) {
                    mainMoveCutoffs++;
                    if (legalIndex == 1) mainFirstMoveCutoffs++;
                    if (restrictedSearch == 0 && !board.currentPlayer().isInCheck()) {
                        quietMoves.recordCutoff(move, depth, ply);
                    }
                    break;
                }
            }
            if (cacheAllowed) {
                var bound = best <= originalAlpha ? TranspositionTable.Bound.UPPER
                        : best >= originalBeta ? TranspositionTable.Bound.LOWER : TranspositionTable.Bound.EXACT;
                store(new TranspositionTable.Entry(key, depth, TranspositionTable.encodeMate(best, ply),
                        bound, board.getHalfMoveClock() == 0,
                        line.stream().map(TranspositionTable.StoredMove::of).toList()));
            }
            return new Value(best, line);
        }

        Value quiet(Board board, int alpha, int beta, int ply, int remaining, int qply) {
            return quiet(board, alpha, beta, ply, remaining, qply, engine.config.SearchPolicyConfig.QUEEN_EVASION_LIMIT,
                    engine.config.SearchPolicyConfig.THREAT_CHECK_LIMIT, options.threatQuiescence() && QueenThreats.context(board) != 0);
        }

        Value quiet(Board board, int alpha, int beta, int ply, int remaining, int qply, int queenEvasions, int threatChecks, boolean threatLine) {
            return quietNode(board, alpha, beta, ply, remaining, qply, queenEvasions, threatChecks, threatLine);
        }

        Value quietNode(Board board, int alpha, int beta, int ply, int remaining, int qply, int queenEvasions, int threatChecks, boolean threatLine) {
            visit(ply, true);
            GameResult result = adjudicate(board, ply);
            if (result.isTerminal()) return new Value(terminal(board, result, ply), List.of());
            boolean checked = board.currentPlayer().isInCheck();
            boolean queenThreat = options.threatQuiescence() && threatLine && !checked && remaining > 0 && queenEvasions > 0 && QueenThreats.newAttack(board);
            // Abort this iteration rather than score an unresolved check at the hard safety cap.
            if (qply >= 32) throw new BudgetStop(QUIESCENCE_LIMIT);
            boolean white = board.currentPlayer().getAlliance().isWhite();
            int best = checked || queenThreat ? (white ? -2_000_000 : 2_000_000)
                    : evaluate(board, result);
            List<Move> line = List.of();
            if (!checked && !queenThreat) {
                if (remaining <= 0 || (white ? best >= beta : best <= alpha)) return new Value(best, line);
                if (white) alpha = Math.max(alpha, best); else beta = Math.min(beta, best);
            }
            NodeTransitions transitions = new NodeTransitions(board, this::validate, reuseTransitions && exchangeEnabled);
            Map<Move, Integer> exchanges = exchangeScores(board, transitions);
            List<Move> moves = profiler == null ? ordered(board, exchanges)
                    : profiler.measure(SearchProfiler.Metric.ORDERING, () -> ordered(board, exchanges));
            boolean ordinaryChecks = options.quietChecks() && qply < engine.config.SearchPolicyConfig.QUIET_CHECK_PLIES
                    || threatLine && threatChecks > 0;
            boolean evasionChecks = options.threatQuiescence() && qply < engine.config.SearchPolicyConfig.KING_EVASION_CHECK_PLIES
                    && CheckingMoves.allowsEvasionChecks(board);
            boolean allowCheck = ordinaryChecks || evasionChecks;
            int legalIndex = 0;
            for (Move move : moves) {
                check();
                boolean quietCheck = !checked && QuietMoveOrdering.isQuiet(move);
                if (quietCheck && !queenThreat && (!allowCheck || !CheckingMoves.mightGiveCheck(move))) continue;
                var transition = transitions.apply(move);
                if (!transition.getMoveStatus().isDone()) continue;
                if (quietCheck && !queenThreat && !transition.getToBoard().currentPlayer().isInCheck()) continue;
                if (quietCheck && !queenThreat && !ordinaryChecks && evasionChecks
                        && !CheckingMoves.hasFewEvasions(transition.getToBoard(), this::check)) continue;
                legalIndex++;
                Value child = quiet(transition.getToBoard(), alpha, beta, ply + 1, remaining - 1, qply + 1,
                        queenEvasions - (queenThreat ? 1 : 0), threatChecks - (quietCheck && !queenThreat && threatLine ? 1 : 0),
                        threatLine || queenThreat);
                if (white ? child.score() > best : child.score() < best) {
                    best = child.score(); line = prepend(move, child.line());
                }
                if (white) alpha = Math.max(alpha, best); else beta = Math.min(beta, best);
                if (alpha >= beta) {
                    quietMoveCutoffs++;
                    if (legalIndex == 1) quietFirstMoveCutoffs++;
                    break;
                }
            }
            return new Value(best, line);
        }

        List<Move> orderedFull(Board board, Move preferred, int ply, NodeTransitions transitions) {
            Map<Move, Integer> exchanges = exchangeScores(board, transitions);
            Move counter = quietMoves.counterMove(board, transitions::apply);
            return profiler == null ? quietMoves.ordered(board, preferred, ply, move -> priority(move, null),
                    move -> exchanges.getOrDefault(move, 0), counter)
                    : profiler.measure(SearchProfiler.Metric.ORDERING, () -> quietMoves.ordered(board, preferred, ply,
                            move -> priority(move, null), move -> exchanges.getOrDefault(move, 0), counter));
        }

        Map<Move, Integer> exchangeScores(Board board, NodeTransitions transitions) {
            Map<Move, Integer> scores = new IdentityHashMap<>();
            if (!exchangeEnabled) return scores;
            for (Move move : board.currentPlayer().getLegalMoves()) {
                if (QuietMoveOrdering.isQuiet(move)) continue;
                Integer score = exchange(move, transitions);
                scores.put(move, score == null ? -1_000_000 : score);
            }
            return scores;
        }
    }

    private static List<Move> prepend(Move move, List<Move> tail) {
        List<Move> line = new ArrayList<>(tail.size() + 1);
        line.add(move); line.addAll(tail);
        return List.copyOf(line);
    }

    private static List<Move> ordered(Board board, Map<Move, Integer> exchanges) {
        return board.currentPlayer().getLegalMoves().stream()
                .sorted(Comparator.comparingInt((Move move) -> exchanges.getOrDefault(move, 0))
                        .thenComparingInt(move -> priority(move, null)).reversed()).toList();
    }

    private static int priority(Move move, Move preferred) {
        int score = move.equals(preferred) ? 1_000_000 : 0;
        if (move.isAttack()) score += 10_000 + 10 * move.getAttackedPiece().getPieceValue() - move.getMovedPiece().getPieceValue();
        if (move instanceof Move.PawnPromotion promotion) score += 9_000 + promotion.getPromotionPieceType().getPieceValue();
        return score;
    }
}
