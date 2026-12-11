package protocol;

import engine.ai.search.*;
import engine.ai.evaluation.*;
import engine.ai.book.*;
import engine.board.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import pgn.FenUtilities;

/** Headless UCI adapter. Reader and worker are separate; only the active job may publish output. */
public final class UciEngine implements AutoCloseable {
    @FunctionalInterface interface Searcher { SearchResult search(Board board, SearchLimits limits, SearchControl control); }
    private static final class SessionSearcher implements Searcher {
        final SearchSession session = new SearchSession();
        @Override public SearchResult search(Board board, SearchLimits limits, SearchControl control) { return session.search(board, limits, control); }
    }
    private final Consumer<String> output;
    private final Executor executor;
    private final ExecutorService ownedWorker;
    private final Searcher search;
    private final ComputerPlayer.BookSource books;
    private final LongSupplier clock;
    private final Random random = engine.config.OpeningBookConfig.RANDOM_SEED == 0 ? new Random()
            : new Random(engine.config.OpeningBookConfig.RANDOM_SEED);
    private boolean ownBook, bookVariety = engine.config.OpeningBookConfig.WEIGHTED_VARIETY;
    private boolean nullMove = engine.config.SearchPolicyConfig.NULL_MOVE_ENABLED, lateReductions = engine.config.SearchPolicyConfig.LMR_ENABLED;
    private boolean threatQuiescence = engine.config.SearchPolicyConfig.THREAT_QUIESCENCE_ENABLED;
    private boolean guardedClock;
    private boolean adaptiveClock = engine.config.SearchPolicyConfig.ADAPTIVE_CLOCK_ENABLED;
    private boolean safeTT = engine.config.SearchPolicyConfig.SAFE_TT_ENABLED, retainTT = engine.config.SearchPolicyConfig.RETAIN_TT_ENABLED;
    private boolean bitboards = engine.config.SearchPolicyConfig.BITBOARDS_ENABLED;
    private boolean quietChecks = engine.config.SearchPolicyConfig.QUIET_CHECKS_ENABLED;
    private Board board = Board.createStandardBoard();
    private Job active;
    private boolean closed;

    public UciEngine(PrintWriter writer) {
        this(line -> { writer.println(line); writer.flush(); }, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "ScorpionChess-UCI-search");
            thread.setDaemon(true);
            return thread;
        }), new SessionSearcher(), true, OpeningBook::bundled, System::nanoTime);
    }
    UciEngine(Consumer<String> output, Executor executor, Searcher search) { this(output, executor, search, false, null, System::nanoTime); }
    UciEngine(Consumer<String> output, Executor executor, Searcher search, ComputerPlayer.BookSource books) {
        this(output, executor, search, false, books, System::nanoTime);
    }
    UciEngine(Consumer<String> output, Executor executor, Searcher search, ComputerPlayer.BookSource books, LongSupplier clock) {
        this(output, executor, search, false, books, clock);
    }
    private UciEngine(Consumer<String> output, Executor executor, Searcher search, boolean owned, ComputerPlayer.BookSource books, LongSupplier clock) {
        this.output = output;
        this.executor = executor;
        this.search = search;
        this.books = books;
        this.clock = Objects.requireNonNull(clock);
        ownBook = books != null && engine.config.OpeningBookConfig.ENABLED;
        ownedWorker = owned ? (ExecutorService) executor : null;
    }

    public void run(Reader input) throws IOException {
        BufferedReader reader = input instanceof BufferedReader buffered ? buffered : new BufferedReader(input);
        try {
            for (String line; (line = reader.readLine()) != null;) if (!accept(line)) break;
        } finally { close(); }
    }

    public synchronized boolean accept(String line) {
        if (closed) return false;
        if (line.isBlank()) return true;
        String[] words = line.strip().split("\\s+");
        try {
            switch (words[0].toLowerCase(Locale.ROOT)) {
                case "uci" -> {
                    emit("id name ScorpionChess " + application.EngineVersion.current()); emit("id author ScorpionChess contributors");
                    emit("option name OwnBook type check default " + engine.config.OpeningBookConfig.ENABLED);
                    emit("option name BookVariety type check default " + engine.config.OpeningBookConfig.WEIGHTED_VARIETY);
                    emit("option name UseNullMove type check default " + engine.config.SearchPolicyConfig.NULL_MOVE_ENABLED);
                    emit("option name UseLMR type check default " + engine.config.SearchPolicyConfig.LMR_ENABLED);
                    emit("option name UseBitboards type check default " + engine.config.SearchPolicyConfig.BITBOARDS_ENABLED);
                    emit("option name UseSafeTT type check default " + engine.config.SearchPolicyConfig.SAFE_TT_ENABLED);
                    emit("option name RetainTT type check default " + engine.config.SearchPolicyConfig.RETAIN_TT_ENABLED);
                    emit("option name UseThreatQuiescence type check default " + engine.config.SearchPolicyConfig.THREAT_QUIESCENCE_ENABLED);
                    emit("option name UseQuietChecks type check default " + engine.config.SearchPolicyConfig.QUIET_CHECKS_ENABLED);
                    emit("option name UseGuardedClock type check default false");
                    emit("option name UseAdaptiveClock type check default " + engine.config.SearchPolicyConfig.ADAPTIVE_CLOCK_ENABLED);
                    emit("uciok");
                }
                case "setoption" -> option(words);
                case "isready" -> emit("readyok");
                case "position" -> { Board replacement = position(words); revoke(); board = replacement; }
                case "ucinewgame" -> { revoke(); if (search instanceof SessionSearcher retained) retained.session.reset(); board = Board.createStandardBoard(); }
                case "go" -> { long received = clock.getAsLong(); start(request(words), received); }
                case "stop" -> { if (active != null) active.control.requestStop(); }
                case "quit" -> close();
                default -> { /* Unknown commands/options are ignored. No unsupported options are advertised. */ }
            }
        } catch (IllegalArgumentException | ArithmeticException error) { emit("info string rejected command: " + error.getMessage().replaceAll("[\\r\\n]", " ")); }
        return !closed;
    }

    private void option(String[] words) {
        if (words.length != 5 || !words[1].equals("name") || !words[3].equals("value")) return;
        String name = words[2];
        if (!Set.of("ownbook", "bookvariety", "usenullmove", "uselmr", "usequietchecks", "usethreatquiescence", "useguardedclock", "usebitboards", "useadaptiveclock", "usesafett", "retaintt").contains(name.toLowerCase(Locale.ROOT))) return;
        if (!words[4].equals("true") && !words[4].equals("false")) throw new IllegalArgumentException("Expected true or false");
        revoke();
        if (name.equalsIgnoreCase("OwnBook")) ownBook = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("BookVariety")) bookVariety = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseNullMove")) nullMove = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseLMR")) lateReductions = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseSafeTT")) safeTT = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("RetainTT")) retainTT = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseBitboards")) bitboards = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseQuietChecks")) quietChecks = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseGuardedClock")) guardedClock = Boolean.parseBoolean(words[4]);
        else if (name.equalsIgnoreCase("UseAdaptiveClock")) adaptiveClock = Boolean.parseBoolean(words[4]);
        else threatQuiescence = Boolean.parseBoolean(words[4]);
    }

    private Board position(String[] words) {
        if (words.length < 2) throw new IllegalArgumentException("Missing position");
        Board cursor;
        int index;
        if (words[1].equals("startpos")) { cursor = Board.createStandardBoard(); index = 2; }
        else if (words[1].equals("fen") && words.length >= 8) {
            cursor = FenUtilities.createGameFromFEN(String.join(" ", Arrays.copyOfRange(words, 2, 8)));
            index = 8;
        } else throw new IllegalArgumentException("Expected startpos or six-field FEN");
        if (index < words.length) {
            if (!words[index++].equals("moves")) throw new IllegalArgumentException("Expected moves");
            for (; index < words.length; index++) {
                var transition = cursor.currentPlayer().makeMove(CoordinateMoveCodec.decode(cursor, words[index]));
                if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException("Illegal position move");
                cursor = transition.getToBoard();
            }
        }
        return cursor;
    }

    private record Request(SearchLimits limits, Set<String> roots, boolean waitForStop, String timingInput) {
        Request { roots = roots == null ? null : Set.copyOf(roots); }
    }
    private static final Set<String> GO_KEYS = Set.of("depth", "nodes", "movetime", "wtime", "btime", "winc", "binc", "movestogo", "infinite", "searchmoves", "mate", "ponder");
    private Request request(String[] words) {
        Map<String, Long> values = new HashMap<>();
        Set<String> roots = null;
        boolean infinite = false;
        for (int index = 1; index < words.length; index++) {
            String key = words[index];
            if (key.equals("infinite")) { infinite = true; continue; }
            if (key.equals("ponder")) throw new IllegalArgumentException("Ponder is not supported");
            if (key.equals("searchmoves")) {
                roots = new HashSet<>();
                while (index + 1 < words.length && !GO_KEYS.contains(words[index + 1])) {
                    var move = CoordinateMoveCodec.decode(board, words[++index]);
                    if (!board.currentPlayer().makeMove(move).getMoveStatus().isDone()) throw new IllegalArgumentException("Illegal searchmove");
                    roots.add(CoordinateMoveCodec.encode(move));
                }
                if (roots.isEmpty()) throw new IllegalArgumentException("Empty searchmoves");
                continue;
            }
            if (!GO_KEYS.contains(key)) continue;
            if (++index >= words.length) throw new IllegalArgumentException("Missing go value");
            long value = Long.parseLong(words[index]);
            if (value < 0 || (value == 0 && !Set.of("wtime", "btime", "winc", "binc").contains(key))) {
                throw new IllegalArgumentException("Invalid go value");
            }
            values.put(key, value);
        }
        int depth = (int) Math.min(64, values.getOrDefault("depth", 64L));
        if (values.containsKey("mate")) depth = Math.min(depth, (int) Math.min(32, values.get("mate")) * 2);
        long nodes = values.getOrDefault("nodes", Long.MAX_VALUE);
        boolean white = board.currentPlayer().getAlliance().isWhite();
        Long remaining = values.get(white ? "wtime" : "btime");
        SearchLimits limits;
        if (!infinite && values.containsKey("movetime")) limits = new SearchLimits(depth, nodes, values.get("movetime"));
        else if (!infinite && remaining != null) limits = TimeManagement.allocate(depth, nodes, remaining,
                values.getOrDefault(white ? "winc" : "binc", 0L), (int) Math.min(Integer.MAX_VALUE, values.getOrDefault("movestogo", 0L)), guardedClock, adaptiveClock);
        else limits = new SearchLimits(depth, nodes, Long.MAX_VALUE);
        boolean bounded = values.containsKey("depth") || values.containsKey("nodes") || values.containsKey("mate")
                || values.containsKey("movetime") || remaining != null;
        return new Request(limits, roots, infinite || !bounded, "limits=" + values + " guarded=" + limits.guardedClock()
                + " fen=" + FenUtilities.createFENFromGame(board));
    }

    private final class Job {
        final Board root;
        final Request request;
        final SearchControl control;
        final boolean useBook, variety;
        final long received;
        long overheadNanos;
        SearchLimits searchLimits;
        Job(Board root, Request request, long received) {
            this.root = root;
            this.request = request;
            searchLimits = request.limits();
            this.received = received;
            useBook = ownBook && !request.waitForStop();
            variety = bookVariety;
            control = new SearchControl(result -> publish(this, result), request.roots(), new SearchOptions(nullMove, lateReductions, quietChecks, threatQuiescence, bitboards, safeTT, retainTT));
        }
    }
    private void start(Request request, long received) {
        revoke();
        Job job = new Job(board, request, received);
        active = job;
        executor.execute(() -> work(job));
    }
    private void work(Job job) {
        synchronized (this) {
            if (closed || active != job) return;
            emit("info string timing_input " + job.request.timingInput());
        }
        try {
            SearchResult result = book(job);
            job.overheadNanos = Math.max(0, clock.getAsLong() - job.received);
            job.searchLimits = job.request.limits().afterElapsedNanos(job.overheadNanos);
            if (result == null) result = search.search(job.root, job.searchLimits, job.control);
            if (job.request.waitForStop()) job.control.awaitStop();
            synchronized (this) {
                if (closed || active != job) return;
                if (result.move() != Move.MoveFactory.getNullMove() && (result.move().getBoard() != job.root
                        || !job.root.currentPlayer().makeMove(result.move()).getMoveStatus().isDone())) {
                    throw new IllegalArgumentException("Search returned a foreign or illegal move");
                }
                publish(job, result);
                emit("bestmove " + CoordinateMoveCodec.encode(result.move()));
                active = null;
            }
        } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        catch (RuntimeException error) {
            if (job.request.waitForStop()) {
                try { job.control.awaitStop(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            }
            synchronized (this) {
                if (!closed && active == job) {
                    emit("info string search failed: " + error.getClass().getSimpleName());
                    emit("info string search stop=ERROR fallback=true error=" + error.getClass().getSimpleName());
                    emit("bestmove " + CoordinateMoveCodec.encode(fallback(job)));
                    active = null;
                }
            }
        }
    }
    private SearchResult book(Job job) {
        if (!job.useBook || books == null || job.control.isStopped()) return null;
        try {
            var options = new OpeningBook.Options(true, engine.config.OpeningBookConfig.MAX_BOOK_PLIES,
                    engine.config.OpeningBookConfig.INCLUDE_SHARP_LINES, job.variety);
            var choice = books.load().choose(job.root, options, random);
            if (choice.isEmpty() || !controlRootAllows(choice.get().move(), job) || job.control.isStopped()) return null;
            synchronized (this) {
                if (closed || active != job) return null;
                emit("info string book " + choice.get().label().replaceAll("[\\r\\n]", " "));
            }
            return new SearchResult(choice.get().move(), null, 0, 0, 0, List.of(choice.get().move()),
                    SearchResult.StopReason.BOOK, 0, 0, 0);
        } catch (IOException error) {
            synchronized (this) { if (!closed && active == job) emit("info string book unavailable; searching"); }
            return null;
        }
    }
    private Move fallback(Job job) {
        try {
            if (!GameResult.forBoard(job.root).isTerminal()) {
                for (var move : job.root.currentPlayer().getLegalMoves()) {
                    if (controlRootAllows(move, job) && job.root.currentPlayer().makeMove(move).getMoveStatus().isDone()) return move;
                }
            }
        } catch (RuntimeException ignored) { /* Keep the protocol responsive even if the engine cannot validate a fallback. */ }
        return Move.MoveFactory.getNullMove();
    }
    private boolean controlRootAllows(Move move, Job job) {
        return job.request.roots() == null || job.request.roots().contains(CoordinateMoveCodec.encode(move));
    }
    private synchronized void publish(Job job, SearchResult result) {
        if (closed || active != job) return;
        String score = "";
        if (result.score() != null) {
            int relative = job.root.currentPlayer().getAlliance().isWhite() ? result.score() : -result.score();
            if (Math.abs(relative) >= engine.config.EvaluationConfig.MATE_SCORE) {
                int plies = Math.max(0, engine.config.EvaluationConfig.MATE_SCORE + 1000 - Math.abs(relative));
                score = " score mate " + Integer.signum(relative) * ((plies + 1) / 2);
            } else score = " score cp " + relative;
        }
        StringJoiner pv = new StringJoiner(" ");
        result.principalVariation().forEach(move -> pv.add(CoordinateMoveCodec.encode(move)));
        long overheadMillis = result.stopReason() == SearchResult.StopReason.BOOK ? TimeUnit.NANOSECONDS.toMillis(job.overheadNanos) : 0;
        SearchWork work = result.work();
        String selectiveDepth = result.nodes() == 0 || work.mainNodes() + work.quietNodes() != result.nodes()
                ? "" : " seldepth " + work.maximumPly();
        emit("info depth " + result.completedDepth() + selectiveDepth + score + " nodes " + result.nodes() + " time " + (result.elapsedMillis() + overheadMillis)
                + (pv.length() == 0 ? "" : " pv " + pv));
        emit("info string request overhead_ns=" + job.overheadNanos + " original_soft_ms=" + job.request.limits().softMillis()
                + " original_hard_ms=" + job.request.limits().maxMillis() + " remaining_hard_ns=" + job.searchLimits.remainingHardNanos()
                + " remaining_soft_ns=" + job.searchLimits.remainingSoftNanos());
        SearchTiming timing = result.timing();
        var context = job.request.limits().clockContext();
        if (context != null) emit("info string clock remaining_ms=" + context.remainingMillis() + " increment_ms=" + context.incrementMillis()
                + " moves_to_go=" + context.movesToGo() + " adaptive=" + context.adaptive());
        emit("info string timing soft_ms=" + timing.softMillis() + " hard_ms=" + timing.hardMillis()
                + " prep_ns=" + timing.preparationNanos() + " abandoned_ns=" + timing.abandonedNanos()
                + " forecast_ns=" + timing.forecastNanos() + " gc_process_ms=" + timing.gcMillis());
        for (SearchTiming.Iteration iteration : timing.iterations()) {
            emit("info string iteration depth=" + iteration.depth() + " ns=" + iteration.nanos()
                    + " nodes=" + iteration.nodes() + " completed=" + iteration.completed());
        }
        boolean fallback = result.completedDepth() == 0 && result.score() == null
                && result.stopReason() != SearchResult.StopReason.BOOK && result.stopReason() != SearchResult.StopReason.FORCED_MOVE;
        emit("info string search stop=" + result.stopReason() + " fallback=" + fallback + " pvs=" + result.pvsProbes() + "/" + result.pvsResearches()
                + " null=" + result.nullProbes() + "/" + result.nullCutoffs() + " lmr=" + result.lmrProbes() + "/" + result.lmrResearches());
        emit("info string work main=" + work.mainNodes() + " quiet=" + work.quietNodes() + " max_ply=" + work.maximumPly()
                + " tt_probes=" + work.ttProbes() + " tt_hits=" + result.cacheHits() + " tt_cutoffs=" + result.cacheCutoffs()
                + " main_move_cutoffs=" + work.mainMoveCutoffs() + " main_first=" + work.mainFirstMoveCutoffs()
                + " quiet_move_cutoffs=" + work.quietMoveCutoffs() + " quiet_first=" + work.quietFirstMoveCutoffs()
                + " lmr_improvements=" + work.lmrAlphaImprovements() + " lmr_retry_nodes=" + work.lmrResearchNodes()
                + " pvs_retry_nodes=" + work.pvsResearchNodes());
    }
    private void emit(String line) { output.accept(line); }
    private void revoke() { if (active != null) active.control.requestStop(); active = null; }
    synchronized Board currentBoard() { return board; }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        revoke();
        if (ownedWorker != null) ownedWorker.shutdownNow();
    }
}
