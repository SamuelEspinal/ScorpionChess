package engine.ai.search;

import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.GameResult;
import engine.board.Move;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Test-only fixed-work corpus runner. Book lookup and desktop budgets are deliberately bypassed. */
public final class PositionBenchmark {
    enum Expectation { MATE, BEST, AVOID, TERMINAL, OBSERVE }
    record Fixture(String id, String category, String fen, int depth, long nodes,
                   Expectation expectation, Set<String> moves, String detail, String source) {
        Fixture { moves = Set.copyOf(moves); }
    }
    record Sample(SearchResult result, long elapsedNanos, String move, String pv, boolean passed) {}
    private static final String HEADER = "id\tcategory\tfen\tdepth\tnodes\texpectation\tmoves\tdetail\tsource";

    static List<Fixture> fixtures() throws IOException {
        try (var stream = PositionBenchmark.class.getResourceAsStream("/benchmarks/positions.tsv")) {
            if (stream == null) throw new IOException("Missing benchmark positions");
            return read(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }

    static List<Fixture> read(Reader source) throws IOException {
        List<Fixture> fixtures = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        boolean header = false;
        try {
            var reader = new BufferedReader(source);
            for (String row; (row = reader.readLine()) != null;) {
                if (row.isBlank() || row.startsWith("#")) continue;
                if (!header) {
                    if (!row.equals(HEADER)) throw new IllegalArgumentException("Invalid header");
                    header = true;
                    continue;
                }
                String[] f = row.split("\t", -1);
                if (f.length != 9 || Arrays.stream(f).anyMatch(String::isBlank) || !ids.add(f[0])) {
                    throw new IllegalArgumentException("Invalid or duplicate row");
                }
                var expectation = Expectation.valueOf(f[5]);
                Set<String> moves = f[6].equals("-") ? Set.of() : Set.of(f[6].split(","));
                if (moves.stream().anyMatch(move -> !move.matches("[a-h][1-8][a-h][1-8][qrbn]?"))) {
                    throw new IllegalArgumentException("Invalid move coordinates");
                }
                if ((expectation == Expectation.BEST || expectation == Expectation.AVOID) == moves.isEmpty()) {
                    throw new IllegalArgumentException("Only BEST/AVOID require move lists");
                }
                int depth = Integer.parseInt(f[3]);
                long nodes = Long.parseLong(f[4]);
                new SearchLimits(depth, nodes, 1); // Shared range validation; wall time is not a corpus limit.
                FenUtilities.createGameFromFEN(f[2]);
                fixtures.add(new Fixture(f[0], f[1], f[2], depth, nodes, expectation, moves, f[7], f[8]));
            }
            if (!header || fixtures.isEmpty()) throw new IllegalArgumentException("Empty corpus");
            return List.copyOf(fixtures);
        } catch (IllegalArgumentException error) { throw new IOException("Invalid benchmark corpus: " + error.getMessage(), error); }
    }

    static Sample run(Fixture fixture) {
        return run(fixture, new IterativeSearch(() -> 0L));
    }

    static Sample run(Fixture fixture, IterativeSearch engine) {
        Board root = FenUtilities.createGameFromFEN(fixture.fen());
        long started = System.nanoTime();
        // Freeze the deadline clock so CPU speed cannot change the completed horizon or selected move.
        SearchResult result = engine.search(root, new SearchLimits(fixture.depth(), fixture.nodes(), 1));
        long elapsed = System.nanoTime() - started;
        boolean terminal = GameResult.forBoard(root).isTerminal();
        boolean complete = terminal ? result.stopReason() == SearchResult.StopReason.TERMINAL
                : result.completedDepth() == fixture.depth() && result.stopReason() == SearchResult.StopReason.DEPTH_LIMIT;
        String move = coordinate(result.move());
        Board cursor = root;
        StringJoiner pv = new StringJoiner(" ");
        for (Move hint : result.principalVariation()) {
            Move rebound = PgnCodec.rebind(cursor, hint);
            var transition = cursor.currentPlayer().makeMove(rebound);
            if (!transition.getMoveStatus().isDone()) throw new IllegalStateException("Invalid PV: " + fixture.id());
            pv.add(coordinate(rebound));
            cursor = transition.getToBoard();
        }
        boolean legal = terminal ? result.move() == Move.MoveFactory.getNullMove()
                : root.currentPlayer().makeMove(result.move()).getMoveStatus().isDone();
        boolean lineValid = terminal ? result.principalVariation().isEmpty()
                : !result.principalVariation().isEmpty() && result.move().equals(result.principalVariation().get(0));
        boolean expected = switch (fixture.expectation()) {
            case BEST -> fixture.moves().contains(move);
            case AVOID -> !fixture.moves().contains(move);
            case MATE -> legal && !terminal && GameResult.forBoard(root.currentPlayer().makeMove(result.move()).getToBoard()).reason() == GameResult.Reason.CHECKMATE;
            case TERMINAL -> terminal && GameResult.forBoard(root).reason().name().equals(fixture.detail())
                    && Objects.equals(result.score(), GameResult.forBoard(root).isDraw() ? 0 : root.currentPlayer().getAlliance().isWhite() ? -1_001_000 : 1_001_000);
            case OBSERVE -> true;
        };
        return new Sample(result, elapsed, move, pv.toString(), complete && legal && lineValid && expected);
    }

    static String coordinate(Move move) {
        if (move == Move.MoveFactory.getNullMove()) return "-";
        return BoardUtils.INSTANCE.getPositionAtCoordinate(move.getCurrentCoordinate())
                + BoardUtils.INSTANCE.getPositionAtCoordinate(move.getDestinationCoordinate())
                + (move instanceof Move.PawnPromotion p ? p.getPromotionPieceType().toString().toLowerCase(Locale.ROOT) : "");
    }

    public static void main(String[] args) throws Exception {
        String label = args.length == 0 ? "current" : args[0];
        if (args.length > 1 || !label.matches("[a-zA-Z0-9-]+")) throw new IllegalArgumentException("Use one simple report label");
        StringBuilder report = new StringBuilder("Fixed-depth/node position benchmark; frozen deadline clock; no book or desktop limits.\n")
                .append("Java: ").append(System.getProperty("java.version")).append("; OS: ").append(System.getProperty("os.name"))
                .append("\nTiming is a cold diagnostic, not a speed gate. OBSERVE has no best-move claim. No Elo estimate.\n")
                .append("id\tcategory\texpectation\texpectedMoves\ttargetDepth\tnodeBudget\tstatus\tdepth\tstop\tmove\tscore\tnodes\tcacheHits\tcacheCutoffs\telapsedMs\tpv\tfen\n");
        int failed = 0;
        for (Fixture fixture : fixtures()) {
            Sample sample = run(fixture);
            SearchResult r = sample.result();
            if (!sample.passed()) failed++;
            report.append(String.format(Locale.ROOT, "%s\t%s\t%s\t%s\t%d\t%d\t%s\t%d\t%s\t%s\t%s\t%d\t%d\t%d\t%.3f\t%s\t%s%n",
                    fixture.id(), fixture.category(), fixture.expectation(), String.join(",", new TreeSet<>(fixture.moves())),
                    fixture.depth(), fixture.nodes(), sample.passed() ? "PASS" : "FAIL",
                    r.completedDepth(), r.stopReason(), sample.move(), r.score(), r.nodes(), r.cacheHits(), r.cacheCutoffs(),
                    sample.elapsedNanos() / 1_000_000.0, sample.pv(), fixture.fen()));
        }
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/position-benchmark-" + label + ".txt"), report);
        System.out.print(report);
        if (failed > 0) throw new IllegalStateException(failed + " benchmark expectations failed; report retained");
    }
}
