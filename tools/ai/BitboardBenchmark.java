import engine.ai.search.*;
import engine.board.*;
import pgn.FenUtilities;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Offline comparison driver; reflection also permits an archived pre-bitboard baseline. */
public final class BitboardBenchmark {
    private record Case(String label, Board root) {}
    private static SearchOptions options(boolean bits) throws ReflectiveOperationException {
        try { return SearchOptions.class.getConstructor(boolean.class, boolean.class, boolean.class, boolean.class, boolean.class)
                .newInstance(false, true, false, true, bits); }
        catch (NoSuchMethodException oldArchive) {
            if (bits) throw oldArchive;
            return new SearchOptions(false, true, false, true);
        }
    }
    public static void main(String[] args) throws Exception {
        boolean bits = Boolean.parseBoolean(args[0]);
        long nodes = Long.parseLong(args[1]);
        int warmups = Integer.parseInt(args[2]), repeats = Integer.parseInt(args[3]);
        String kind = args[4];
        List<Case> cases = new ArrayList<>();
        try (var input = new BufferedReader(new InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = input.readLine()) != null;) {
                String[] fields = line.split("\t", -1);
                Board board = FenUtilities.createGameFromFEN(fields[1]);
                for (String uci : fields[2].split(" ")) {
                    if (uci.isEmpty()) continue;
                    var transition = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, uci));
                    if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException(uci);
                    board = transition.getToBoard();
                }
                cases.add(new Case(fields[0], board));
            }
        }
        var search = new IterativeSearch(options(bits));
        var limits = kind.equals("time") ? new SearchLimits(64, Long.MAX_VALUE, nodes)
                : kind.equals("depth") ? new SearchLimits((int) nodes, 2_000_000, Long.MAX_VALUE)
                : new SearchLimits(64, nodes, Long.MAX_VALUE);
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        for (int repeat = -warmups; repeat < repeats; repeat++) for (int i = 0; i < cases.size(); i++) {
            var item = cases.get(Math.floorMod(i + repeat, cases.size()));
            long before = bean.getThreadAllocatedBytes(thread), cpu = bean.getCurrentThreadCpuTime(), started = System.nanoTime();
            var r = search.search(item.root(), limits);
            long nanos = System.nanoTime() - started, allocated = bean.getThreadAllocatedBytes(thread) - before;
            cpu = bean.getCurrentThreadCpuTime() - cpu;
            if (repeat >= 0) System.out.println(String.join("\t", item.label(), Integer.toString(repeat),
                    CoordinateMoveCodec.encode(r.move()), String.valueOf(r.score()), Integer.toString(r.completedDepth()),
                    Long.toString(r.nodes()), r.principalVariation().stream().map(CoordinateMoveCodec::encode).reduce((a, b) -> a + " " + b).orElse(""),
                    r.stopReason().name(), Long.toString(nanos), Long.toString(allocated), Long.toString(cpu),
                    Long.toString(r.lmrProbes()), Long.toString(r.lmrResearches()), Long.toString(r.timing().abandonedNanos())));
        }
    }
}
