package protocol;

import engine.Player.ai.*;
import engine.board.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import pgn.FenUtilities;

/** Headless UCI adapter. Reader and worker are separate; only the active job may publish output. */
public final class UciEngine implements AutoCloseable {
    @FunctionalInterface interface Searcher { SearchResult search(Board board, SearchLimits limits, SearchControl control); }
    private final Consumer<String> output;
    private final Executor executor;
    private final ExecutorService ownedWorker;
    private final Searcher search;
    private Board board = Board.createStandardBoard();
    private Job active;
    private boolean closed;

    public UciEngine(PrintWriter writer) {
        this(line -> { writer.println(line); writer.flush(); }, Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "ScorpionChess-UCI-search");
            thread.setDaemon(true);
            return thread;
        }), (board, limits, control) -> new IterativeSearch().search(board, limits, control), true);
    }
    UciEngine(Consumer<String> output, Executor executor, Searcher search) { this(output, executor, search, false); }
    private UciEngine(Consumer<String> output, Executor executor, Searcher search, boolean owned) {
        this.output = output;
        this.executor = executor;
        this.search = search;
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
                case "uci" -> { emit("id name ScorpionChess"); emit("id author ScorpionChess contributors"); emit("uciok"); }
                case "isready" -> emit("readyok");
                case "position" -> { Board replacement = position(words); revoke(); board = replacement; }
                case "ucinewgame" -> { revoke(); board = Board.createStandardBoard(); }
                case "go" -> start(request(words));
                case "stop" -> { if (active != null) active.control.requestStop(); }
                case "quit" -> close();
                default -> { /* Unknown commands/options are ignored. No unsupported options are advertised. */ }
            }
        } catch (IllegalArgumentException | ArithmeticException error) { emit("info string rejected command: " + error.getMessage().replaceAll("[\\r\\n]", " ")); }
        return !closed;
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

    private record Request(SearchLimits limits, Set<String> roots, boolean waitForStop) {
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
                values.getOrDefault(white ? "winc" : "binc", 0L), (int) Math.min(Integer.MAX_VALUE, values.getOrDefault("movestogo", 0L)));
        else limits = new SearchLimits(depth, nodes, Long.MAX_VALUE);
        boolean bounded = values.containsKey("depth") || values.containsKey("nodes") || values.containsKey("mate")
                || values.containsKey("movetime") || remaining != null;
        return new Request(limits, roots, infinite || !bounded);
    }

    private final class Job {
        final Board root;
        final Request request;
        final SearchControl control;
        Job(Board root, Request request) {
            this.root = root;
            this.request = request;
            control = new SearchControl(result -> publish(this, result), request.roots());
        }
    }
    private void start(Request request) {
        revoke();
        Job job = new Job(board, request);
        active = job;
        executor.execute(() -> work(job));
    }
    private void work(Job job) {
        synchronized (this) { if (closed || active != job) return; }
        try {
            SearchResult result = search.search(job.root, job.request.limits(), job.control);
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
                    emit("bestmove " + CoordinateMoveCodec.encode(fallback(job)));
                    active = null;
                }
            }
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
        emit("info depth " + result.completedDepth() + score + " nodes " + result.nodes() + " time " + result.elapsedMillis()
                + (pv.length() == 0 ? "" : " pv " + pv));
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
