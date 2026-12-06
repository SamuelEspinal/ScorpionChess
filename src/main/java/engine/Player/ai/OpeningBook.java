package engine.Player.ai;

import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.GameResult;
import engine.board.Move;
import engine.board.PositionKey;
import engine.config.OpeningBookConfig;
import engine.pieces.Piece;
import pgn.PgnCodec;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.random.RandomGenerator;

/** Immutable position-indexed repertoire; retains move descriptors, never source Board snapshots. */
public final class OpeningBook {
    public record Options(boolean enabled, int maxPlies, boolean includeSharp, boolean variety) {
        public Options {
            if (maxPlies < 1) throw new IllegalArgumentException("Book ply limit must be positive");
        }
        public static Options configured(boolean enabled) {
            return new Options(enabled, OpeningBookConfig.MAX_BOOK_PLIES,
                    OpeningBookConfig.INCLUDE_SHARP_LINES, OpeningBookConfig.WEIGHTED_VARIETY);
        }
    }

    public record Choice(Move move, int weight, List<String> families) {
        public Choice { families = List.copyOf(families); }
        public String label() { return families.size() == 1 ? families.get(0) : "Repertoire"; }
    }

    private record StoredMove(int from, int to, Piece.PieceType promotion) {
        static StoredMove of(Move move) {
            return new StoredMove(move.getCurrentCoordinate(), move.getDestinationCoordinate(),
                    move instanceof Move.PawnPromotion p ? p.getPromotionPieceType() : null);
        }
        Move bind(Board board) { return Move.MoveFactory.createMove(board, from, to, promotion == null ? Piece.PieceType.QUEEN : promotion); }
        String coordinate() {
            return BoardUtils.INSTANCE.getPositionAtCoordinate(from) + BoardUtils.INSTANCE.getPositionAtCoordinate(to)
                    + (promotion == null ? "" : promotion.toString().toLowerCase(Locale.ROOT));
        }
    }

    private record Edge(StoredMove move, String family, int cap, boolean sharp) {}
    private static volatile OpeningBook shared;
    private final Map<String, List<Edge>> positions;
    private final Map<String, Map<String, Integer>> weights;
    private final int lineCount;

    private OpeningBook(Map<String, List<Edge>> positions, Map<String, Map<String, Integer>> weights, int lineCount) {
        this.positions = Map.copyOf(positions);
        this.weights = Map.copyOf(weights);
        this.lineCount = lineCount;
    }

    public static OpeningBook bundled() throws IOException {
        OpeningBook book = shared;
        if (book != null) return book;
        synchronized (OpeningBook.class) {
            if (shared != null) return shared;
            try (var stream = OpeningBook.class.getResourceAsStream(OpeningBookConfig.REPERTOIRE_RESOURCE)) {
                if (stream == null) throw new IOException("Opening repertoire resource is missing");
                book = read(new InputStreamReader(stream, StandardCharsets.UTF_8), OpeningBookConfig.MOVE_WEIGHTS);
                shared = book; // A cancelled/failed load never poisons a static initializer or publishes partial data.
                return book;
            }
        }
    }

    public static OpeningBook read(Reader source, Map<String, Map<String, Integer>> preferences) throws IOException {
        Map<String, List<Edge>> positions = new HashMap<>();
        Set<String> ids = new HashSet<>();
        try {
            BufferedReader reader = new BufferedReader(source);
            boolean header = false;
            for (String row; (row = reader.readLine()) != null;) {
                check();
                if (row.isBlank() || row.startsWith("#")) continue;
                if (!header) {
                    if (!row.equals("id\tfamily\teco\tname\tprofile\tmax_plies\tpgn\tsource_file")) {
                        throw new IllegalArgumentException("Invalid opening repertoire header");
                    }
                    header = true;
                    continue;
                }
                String[] fields = row.split("\t", -1);
                if (fields.length != 8 || fields[0].isBlank() || fields[1].isBlank() || !ids.add(fields[0])) {
                    throw new IllegalArgumentException("Invalid or duplicate opening row");
                }
                int declaredCap = Integer.parseInt(fields[5]), profileCap = OpeningBookConfig.maxPlies(fields[4]);
                var game = PgnCodec.read(fields[6] + " *");
                if (declaredCap < 1 || declaredCap > game.moves().size() || profileCap < 1) {
                    throw new IllegalArgumentException("Invalid opening depth cap: " + fields[0]);
                }
                int cap = Math.min(declaredCap, profileCap);
                boolean sharp = fields[4].equals("forcing") || OpeningBookConfig.OPTIONAL_FAMILIES.contains(fields[1]);
                for (int ply = 0; ply < cap; ply++) {
                    check();
                    Move move = game.moves().get(ply);
                    positions.computeIfAbsent(PositionKey.of(move.getBoard()), key -> new ArrayList<>())
                            .add(new Edge(StoredMove.of(move), fields[1], cap, sharp));
                }
            }
            if (!header) throw new IllegalArgumentException("Empty opening repertoire");
            Map<String, Map<String, Integer>> weights = new HashMap<>();
            for (var preference : preferences.entrySet()) {
                check();
                var game = PgnCodec.read(preference.getKey() + " *");
                Board board = game.startingBoard();
                if (!game.moves().isEmpty()) {
                    Move last = game.moves().get(game.moves().size() - 1);
                    board = last.getBoard().currentPlayer().makeMove(last).getToBoard();
                }
                for (var entry : preference.getValue().entrySet()) {
                    if (!entry.getKey().matches("[a-h][1-8][a-h][1-8][qrbn]?") || entry.getValue() < 0) {
                        throw new IllegalArgumentException("Invalid opening move weight");
                    }
                }
                if (weights.putIfAbsent(PositionKey.of(board), Map.copyOf(preference.getValue())) != null) {
                    throw new IllegalArgumentException("Duplicate opening preference position");
                }
            }
            positions.replaceAll((key, edges) -> List.copyOf(edges));
            return new OpeningBook(positions, weights, ids.size());
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid opening repertoire: " + error.getMessage(), error);
        }
    }

    public int lineCount() { return lineCount; }
    public int positionCount() { return positions.size(); }

    public List<Choice> candidates(Board board, Options options) {
        check();
        long ply = 2L * (board.getFullMoveNumber() - 1) + (board.currentPlayer().getAlliance().isBlack() ? 1 : 0);
        if (!options.enabled() || ply >= options.maxPlies() || GameResult.forBoard(board).isTerminal()) return List.of();
        String key = PositionKey.of(board);
        Map<String, Integer> policy = weights.get(key);
        Map<StoredMove, Set<String>> unique = new HashMap<>();
        for (Edge edge : positions.getOrDefault(key, List.of())) {
            check();
            if (ply >= edge.cap() || (edge.sharp() && !options.includeSharp())) continue;
            unique.computeIfAbsent(edge.move(), move -> new TreeSet<>()).add(edge.family());
        }
        List<Choice> choices = new ArrayList<>();
        for (var entry : unique.entrySet()) {
            check();
            int weight = policy == null ? OpeningBookConfig.DEFAULT_MOVE_WEIGHT : policy.getOrDefault(entry.getKey().coordinate(), 0);
            if (weight <= 0) continue;
            Move move = entry.getKey().bind(board);
            if (board.currentPlayer().makeMove(move).getMoveStatus().isDone()) {
                choices.add(new Choice(move, weight, new ArrayList<>(entry.getValue())));
            }
        }
        choices.sort(Comparator.comparing(choice -> StoredMove.of(choice.move()).coordinate()));
        return List.copyOf(choices);
    }

    public Optional<Choice> choose(Board board, Options options, RandomGenerator random) {
        List<Choice> choices = candidates(board, options);
        if (choices.isEmpty()) return Optional.empty();
        check();
        if (!options.variety()) return choices.stream().max(Comparator.comparingInt(Choice::weight));
        long total = choices.stream().mapToLong(Choice::weight).sum(), pick = random.nextLong(total);
        for (Choice choice : choices) {
            pick -= choice.weight();
            if (pick < 0) return Optional.of(choice);
        }
        throw new IllegalStateException("Opening weight selection failed");
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Opening selection cancelled");
    }
}
