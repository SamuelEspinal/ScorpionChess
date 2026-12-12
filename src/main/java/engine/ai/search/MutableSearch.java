package engine.ai.search;

import engine.ai.evaluation.PawnStructureCache;
import engine.pieces.Piece;
import engine.ai.evaluation.StandardBoardEvaluator;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;

import engine.board.GameResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import static engine.ai.search.SearchResult.StopReason.*;

final class MutableSearch {
    private final LongSupplier clock;
    private final int cacheCapacity, pawnCacheCapacity;
    private final boolean historyEnabled, exchangeEnabled, counterEnabled, pvsEnabled, aspirationEnabled;
    private final SearchOptions options;
    private MutableTable retainedTable;
    MutableSearch(LongSupplier clock, int cacheCapacity, boolean historyEnabled, boolean exchangeEnabled, boolean counterEnabled, int pawnCacheCapacity, boolean pvsEnabled, boolean aspirationEnabled, SearchOptions options) {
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
    }

    SearchResult search(engine.board.Board board, SearchLimits limits, SearchControl control, boolean reuseResult, boolean reuseTransitions, SearchProfiler profiler) {
        Run run = new Run(limits, profiler, reuseResult, reuseTransitions, control);
        run.cancelled();
        return run.execute(new MutablePosition(board, options.safeTranspositions()).root);
    }

    private synchronized MutableTable tableForRun(boolean reuseResult) {
        if (cacheCapacity == 0) return null;
        if (!options.safeTranspositions() || !options.retainTranspositions() || !reuseResult) return new MutableTable(cacheCapacity);
        if (retainedTable == null) retainedTable = new MutableTable(cacheCapacity);
        return retainedTable;
    }

    private record Value(int score, List<Step> line) {}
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
        Node root;
        List<engine.board.Move> boundPv = List.of();
        final MutableOrdering quietMoves = new MutableOrdering(historyEnabled, counterEnabled);
        final MutableMovePicker[] pickers = new MutableMovePicker[96];
        ExchangePosition exchangeWorkspace;
        Node exchangeBoard;
        long cacheHits, cacheCutoffs;
        final MutableTable table;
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
            table = tableForRun(reuseResult);
        }

        GameResult adjudicate(Node board) {
            return adjudicate(board, 0);
        }
        GameResult adjudicate(Node board, int ply) {
            return profiler == null ? resultFor(board, ply)
                    : profiler.measure(SearchProfiler.Metric.TERMINAL, () -> resultFor(board, ply));
        }
        GameResult resultFor(Node board, int ply) { return board.result(ply != 0, syntheticSearch != 0); }

        int evaluate(Node board, GameResult result) {
            if (profiler != null) return profiler.measure(SearchProfiler.Metric.EVALUATION, () -> evaluateKnown(board, result));
            return evaluateKnown(board, result);
        }

        int evaluateKnown(Node board, GameResult result) {
            GameResult effective = reuseResult ? result : adjudicate(board);
            PawnStructureCache.Facts facts = pawnCache == null || effective.isTerminal() ? null : pawnCache.get(board);
            return StandardBoardEvaluator.get().evaluate(board, 0, effective, facts);
        }

        MutableTransition validate(Step move) {
            Node child = profiler == null ? move.board.searchChild(move)
                    : profiler.measure(SearchProfiler.Metric.MOVE_VALIDATION, () -> move.board.searchChild(move));
            return new MutableTransition(move.board, child == null ? move.board : child, move,
                    child == null ? engine.board.Move.MoveStatus.LEAVES_PLAYER_IN_CHECK : engine.board.Move.MoveStatus.DONE);
        }

        Integer exchange(Step move, MutableTransitions transitions) {
            java.util.function.Supplier<Integer> work = () -> {
                check();
                if (!transitions.apply(move).getMoveStatus().isDone()) return null;
                if (exchangeBoard != move.board) {
                    if (exchangeWorkspace == null) exchangeWorkspace = new ExchangePosition(move.board, this::check);
                    else exchangeWorkspace.reset(move.board);
                    exchangeBoard = move.board;
                }
                return exchangeWorkspace.estimate(move);
            };
            return profiler == null ? work.get() : profiler.measure(SearchProfiler.Metric.SEE, work);
        }

        Object cacheKey(Node board) {
            if (options.safeTranspositions()) return profiler == null ? board.numericKey(options.threatQuiescence())
                    : profiler.measure(SearchProfiler.Metric.CACHE, () -> board.numericKey(options.threatQuiescence()));
            String key = profiler == null ? MutableTable.key(board)
                    : profiler.measure(SearchProfiler.Metric.CACHE, () -> MutableTable.key(board));
            // Threat continuations at a leaf depend on recent moves as well as the current position.
            if (!options.threatQuiescence()) return key;
            key += "|pawnThreat=" + MutableThreats.context(board);
            return MutableChecks.allowsEvasionChecks(board) ? key + "|evasionChecks" : key;
        }

        MutableTable.Entry probe(Object key) {
            ttProbes++;
            return profiler == null ? table.probe(key) : profiler.measure(SearchProfiler.Metric.CACHE, () -> table.probe(key));
        }

        List<Step> bindLine(Node board, MutableTable.Entry entry) {
            return profiler == null ? MutableTable.bindLine(board, entry.line(), this::check)
                    : profiler.measure(SearchProfiler.Metric.CACHE, () -> MutableTable.bindLine(board, entry.line(), this::check));
        }

        void store(MutableTable.Entry entry) {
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

        SearchResult execute(Node board) {
            cancelled();
            root = board;
            Step best = null;
            int legalCount = 0;
            boolean timedPlay = limits.maxNodes() == Long.MAX_VALUE && limits.maxMillis() != Long.MAX_VALUE;
            // Establish a legal fallback even when a tiny budget cannot finish depth one.
            for (Step move : board.currentPlayer().getLegalMoves()) {
                cancelled();
                if (validate(move).getMoveStatus().isDone()) {
                    legalCount++;
                    if (best == null && control.allowsCoordinate(move.coordinate())) best = move;
                    if ((!timedPlay || legalCount > 1) && best != null) break;
                }
            }
            GameResult result = adjudicate(board);
            preparation = elapsedNanos();
            if (result.isTerminal()) {
                cancelled();
                return finish(null, terminal(board, result, 0), 0, List.of(), TERMINAL);
            }
            if (best == null) throw new IllegalArgumentException("No legal allowed root moves");
            if (timedPlay && legalCount == 1 && !control.isStopped()) {
                cancelled();
                return finish(best, null, 0, List.of(), FORCED_MOVE);
            }
            Integer score = null;
            int completed = 0;
            int stableIterations = 0;
            List<Step> pv = List.of();
            SearchResult.StopReason reason = DEPTH_LIMIT;
            for (int depth = 1; depth <= limits.maxDepth(); depth++) {
                long iterationStarted = clock.getAsLong(), nodesStarted = nodes;
                try {
                    Value value = iteration(board, depth, score, pv);
                    // Freeze the private PV before accepting the iteration or testing its deadline.
                    List<engine.board.Move> immutablePv = bindPv(root.owner.original, value.line());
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
                    boundPv = immutablePv;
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

        SearchResult finish(Step move, Integer score, int depth, List<Step> pv, SearchResult.StopReason reason) {
            return new SearchResult(bindMove(root.owner.original, move), score, depth, nodes,
                    TimeUnit.NANOSECONDS.toMillis(elapsedNanos()), boundPv, reason,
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

        boolean winningMate(Node board, int score, List<Step> pv) {
            int relative = board.turn.isWhite() ? score : -score;
            if (relative < engine.config.EvaluationConfig.MATE_SCORE || pv.isEmpty()) return false;
            engine.board.Board cursor = board.owner.original;
            for (Step step : pv) {
                cancelled();
                engine.board.Move move = bindMove(cursor, step);
                var transition = cursor.currentPlayer().makeMove(move);
                if (!transition.getMoveStatus().isDone()) return false;
                cursor = transition.getToBoard();
                GameResult result = GameResult.forSearchContinuation(cursor);
                if (result.isTerminal()) return result.reason() == GameResult.Reason.CHECKMATE && result.winner() == board.turn;
            }
            return false;
        }

        Value iteration(Node board, int depth, Integer previousScore, List<Step> pv) {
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

        int terminal(Node board, GameResult result, int ply) {
            if (result.isDraw()) return 0;
            int score = evaluate(board, result);
            return score + (result.winner().isWhite() ? 1 : -1) * (1000 - Math.min(ply, 1000));
        }

        Value full(Node board, int depth, int alpha, int beta, int ply, List<Step> previousPv) {
            boolean pushed = board.owner.enter(board);
            try { return fullNode(board, depth, alpha, beta, ply, previousPv); }
            finally { if (pushed) board.owner.leave(board); }
        }

        Value fullNode(Node board, int depth, int alpha, int beta, int ply, List<Step> previousPv) {
            if (depth == 0) return quiet(board, alpha, beta, ply, 8, 0);
            visit(ply, false);
            GameResult result = adjudicate(board, ply);
            if (result.isTerminal()) return new Value(terminal(board, result, ply), List.of());
            int originalAlpha = alpha, originalBeta = beta;
            boolean cacheAllowed = table != null && restrictedSearch == 0
                    && (!options.safeTranspositions() || ply != 0 || !control.hasRootRestrictions());
            Object key = cacheAllowed ? cacheKey(board) : null;
            MutableTable.Entry entry = cacheAllowed ? probe(key) : null;
            Step cachedMove = null;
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
                    List<Step> rebound = bindLine(board, entry);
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
            if (options.nullMove() && restrictedSearch == 0 && MutablePolicy.nullEligible(board, depth, ply, alpha, beta)) {
                int staticScore = evaluate(board, result);
                if (white ? staticScore >= beta : staticScore <= alpha) {
                    nullProbes++;
                    Value scout, verification = null;
                    restrictedSearch++;
                    try {
                        syntheticSearch++;
                        try {
                            scout = full(MutablePolicy.nullSnapshot(board), depth - 1 - engine.config.SearchPolicyConfig.NULL_REDUCTION,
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
            List<Step> line = List.of();
            Step preferred = ply < previousPv.size() ? previousPv.get(ply) : null;
            if (preferred == null) preferred = cachedMove;
            MutableTransitions transitions = new MutableTransitions(board, this::validate, reuseTransitions && exchangeEnabled);
            int legalIndex = 0;
            Step protectedCounter = options.lateReductions() ? quietMoves.counterMove(board, transitions::apply) : null;
            MutableMovePicker picker = orderedFull(board, preferred, ply, transitions);
            try {
                for (Step move; (move = pick(picker)) != null;) {
                    check();
                    if (ply == 0 && !control.allowsCoordinate(move.coordinate())) continue;
                    var transition = transitions.apply(move);
                    if (!transition.getMoveStatus().isDone()) continue;
                    legalIndex++;
                    List<Step> hint = move.equals(preferred) ? previousPv : List.of();
                    Value child;
                    long rootStarted = nodes;
                    try {
                        boolean reduced = options.lateReductions() && restrictedSearch == 0 && !move.equals(preferred)
                                && !move.equals(protectedCounter) && quietMoves.killerPriority(move, ply) == 0
                                && quietMoves.historyPriority(move) == 0
                                && MutablePolicy.reduce(board, move, transition.getToBoard(), depth, ply, legalIndex, alpha, beta);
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
                        if (profiler != null && ply == 0) profiler.rootCoordinate(depth, move.coordinate(), nodes - rootStarted);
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
            } finally { picker.clear(); }
            if (cacheAllowed) {
                var bound = best <= originalAlpha ? MutableTable.Bound.UPPER
                        : best >= originalBeta ? MutableTable.Bound.LOWER : MutableTable.Bound.EXACT;
                store(new MutableTable.Entry(key, depth, MutableTable.encodeMate(best, ply),
                        bound, board.getHalfMoveClock() == 0,
                        line.stream().map(MutableTable.StoredMove::of).toList(),
                        options.safeTranspositions() ? board.history : null, board.halfmove));
            }
            return new Value(best, line);
        }

        Value quiet(Node board, int alpha, int beta, int ply, int remaining, int qply) {
            return quiet(board, alpha, beta, ply, remaining, qply, engine.config.SearchPolicyConfig.QUEEN_EVASION_LIMIT,
                    engine.config.SearchPolicyConfig.THREAT_CHECK_LIMIT, options.threatQuiescence() && MutableThreats.context(board) != 0);
        }

        Value quiet(Node board, int alpha, int beta, int ply, int remaining, int qply, int queenEvasions, int threatChecks, boolean threatLine) {
            boolean pushed = board.owner.enter(board);
            try { return quietNode(board, alpha, beta, ply, remaining, qply, queenEvasions, threatChecks, threatLine); }
            finally { if (pushed) board.owner.leave(board); }
        }

        Value quietNode(Node board, int alpha, int beta, int ply, int remaining, int qply, int queenEvasions, int threatChecks, boolean threatLine) {
            visit(ply, true);
            GameResult result = adjudicate(board, ply);
            if (result.isTerminal()) return new Value(terminal(board, result, ply), List.of());
            boolean checked = board.currentPlayer().isInCheck();
            boolean queenThreat = options.threatQuiescence() && threatLine && !checked && remaining > 0 && queenEvasions > 0 && MutableThreats.newAttack(board);
            // Abort this iteration rather than score an unresolved check at the hard safety cap.
            if (qply >= 32) throw new BudgetStop(QUIESCENCE_LIMIT);
            boolean white = board.currentPlayer().getAlliance().isWhite();
            int best = checked || queenThreat ? (white ? -2_000_000 : 2_000_000)
                    : evaluate(board, result);
            List<Step> line = List.of();
            if (!checked && !queenThreat) {
                if (remaining <= 0 || (white ? best >= beta : best <= alpha)) return new Value(best, line);
                if (white) alpha = Math.max(alpha, best); else beta = Math.min(beta, best);
            }
            MutableTransitions transitions = new MutableTransitions(board, this::validate, reuseTransitions && exchangeEnabled);
            Map<Step, Integer> exchanges = exchangeScores(board, transitions);
            boolean ordinaryChecks = options.quietChecks() && qply < engine.config.SearchPolicyConfig.QUIET_CHECK_PLIES
                    || threatLine && threatChecks > 0;
            boolean evasionChecks = options.threatQuiescence() && qply < engine.config.SearchPolicyConfig.KING_EVASION_CHECK_PLIES
                    && MutableChecks.allowsEvasionChecks(board);
            boolean allowCheck = ordinaryChecks || evasionChecks;
            boolean tacticalOnly = !checked && !queenThreat && !allowCheck;
            MutableMovePicker picker = picker(ply);
            if (profiler == null) picker.prepare(board.currentPlayer().getLegalMoves(), null, false, tacticalOnly,
                    move -> exchanges.getOrDefault(move, 0), move -> 0);
            else profiler.measure(SearchProfiler.Metric.ORDERING, () -> {
                picker.prepare(board.currentPlayer().getLegalMoves(), null, false, tacticalOnly, move -> exchanges.getOrDefault(move, 0), move -> 0);
                return null;
            });
            int legalIndex = 0;
            try {
                for (Step move; (move = pick(picker)) != null;) {
                    check();
                    boolean quietCheck = !checked && MutableOrdering.isQuiet(move);
                    if (quietCheck && !queenThreat && (!allowCheck || !MutableChecks.mightGiveCheck(move))) continue;
                    var transition = transitions.apply(move);
                    if (!transition.getMoveStatus().isDone()) continue;
                    if (quietCheck && !queenThreat && !transition.getToBoard().currentPlayer().isInCheck()) continue;
                    if (quietCheck && !queenThreat && !ordinaryChecks && evasionChecks
                            && !fewEvasions(transition.getToBoard())) continue;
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
            } finally { picker.clear(); }
            return new Value(best, line);
        }

        boolean fewEvasions(Node child) {
            boolean pushed = child.owner.enter(child);
            try { return MutableChecks.hasFewEvasions(child, this::check); }
            finally { if (pushed) child.owner.leave(child); }
        }

        MutableMovePicker picker(int ply) {
            if (ply < 0 || ply >= pickers.length) throw new IllegalStateException("Search picker ply overflow");
            if (pickers[ply] == null) pickers[ply] = new MutableMovePicker();
            return pickers[ply];
        }

        Step pick(MutableMovePicker picker) {
            return profiler == null ? picker.next() : profiler.measure(SearchProfiler.Metric.ORDERING, picker::next);
        }

        MutableMovePicker orderedFull(Node board, Step preferred, int ply, MutableTransitions transitions) {
            Step counter = quietMoves.counterMove(board, transitions::apply);
            MutableMovePicker picker = picker(ply);
            if (profiler == null) picker.prepare(board.currentPlayer().getLegalMoves(), preferred, true, false,
                    move -> exchangeScore(move, transitions), move -> quietMoves.priority(move, ply, counter), true);
            else profiler.measure(SearchProfiler.Metric.ORDERING, () -> {
                picker.prepare(board.currentPlayer().getLegalMoves(), preferred, true, false,
                        move -> exchangeScore(move, transitions), move -> quietMoves.priority(move, ply, counter), true);
                return null;
            });
            return picker;
        }

        int exchangeScore(Step move, MutableTransitions transitions) {
            if (!exchangeEnabled) return 0;
            Integer score = exchange(move, transitions);
            return score == null ? -1_000_000 : score;
        }

        Map<Step, Integer> exchangeScores(Node board, MutableTransitions transitions) {
            Map<Step, Integer> scores = new IdentityHashMap<>();
            if (!exchangeEnabled) return scores;
            for (Step move : board.currentPlayer().getLegalMoves()) {
                if (MutableOrdering.isQuiet(move)) continue;
                Integer score = exchange(move, transitions);
                scores.put(move, score == null ? -1_000_000 : score);
            }
            return scores;
        }
    }

    private static List<Step> prepend(Step move, List<Step> tail) {
        List<Step> line = new ArrayList<>(tail.size() + 1);
        line.add(move); line.addAll(tail);
        return List.copyOf(line);
    }

    private static engine.board.Move bindMove(engine.board.Board board, Step step) {
        if (step == null) return engine.board.Move.MoveFactory.getNullMove();
        return engine.board.Move.MoveFactory.createMove(board, step.getCurrentCoordinate(), step.to,
                step.promotion == null ? Piece.PieceType.QUEEN : step.promotion);
    }
    private static List<engine.board.Move> bindPv(engine.board.Board board, List<Step> steps) {
        List<engine.board.Move> line = new ArrayList<>();
        for (Step step : steps) {
            engine.board.Move move = bindMove(board, step);
            var transition = board.currentPlayer().makeMove(move);
            if (!transition.getMoveStatus().isDone()) throw new IllegalStateException("Mutable PV failed immutable rebinding");
            line.add(move); board = transition.getToBoard();
        }
        return List.copyOf(line);
    }

}
