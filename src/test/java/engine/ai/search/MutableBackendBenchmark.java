package engine.ai.search;

import engine.board.*;
import pgn.FenUtilities;
import java.nio.file.*;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Opt-in matched warm work/allocation measurement; no timing assertions or rating claim. */
public final class MutableBackendBenchmark {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass a TSV: label, root FEN, coordinate history");
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) throw new IllegalStateException("Allocation counters unavailable");
        bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().getId();
        System.out.println("label\tmode\trepeat\tnodes\tdepth\tmove\tscore\tnanos\tbytes\tabandonedNanos");
        int index = 0;
        for (String row : Files.readAllLines(Path.of(args[0]))) {
            if (row.isBlank()) continue;
            String[] fields = row.split("\t", -1);
            Board board = FenUtilities.createGameFromFEN(fields[1]);
            if (!fields[2].isBlank()) for (String uci : fields[2].split(" ")) {
                var transition = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, uci));
                if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException("Invalid full-history input");
                board = transition.getToBoard();
            }
            IterativeSearch[] engines = new IterativeSearch[2];
            for (int mode = 0; mode < 2; mode++) engines[mode] = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true,
                    new SearchOptions(false, true, false, true, mode == 1));
            for (int warm = 0; warm < 3; warm++) for (var engine : engines) engine.search(board, new SearchLimits(64, 10000, Long.MAX_VALUE));
            SearchResult reference = null;
            for (int repeat = 0; repeat < 3; repeat++) for (int arm = 0; arm < 2; arm++) {
                int mode = (arm + repeat + index) % 2;
                long bytes = bean.getThreadAllocatedBytes(thread), started = System.nanoTime();
                SearchResult result = engines[mode].search(board, new SearchLimits(64, 25000, Long.MAX_VALUE));
                long elapsed = System.nanoTime() - started, allocated = bean.getThreadAllocatedBytes(thread) - bytes;
                if (reference != null && (!reference.move().equals(result.move()) || !Objects.equals(reference.score(), result.score())
                        || reference.completedDepth() != result.completedDepth() || reference.nodes() != result.nodes()
                        || !reference.principalVariation().equals(result.principalVariation()))) throw new IllegalStateException("Fixed work differs: " + fields[0]);
                reference = result;
                System.out.println(fields[0] + "\t" + (mode == 0 ? "object" : "mutable") + "\t" + repeat + "\t" + result.nodes()
                        + "\t" + result.completedDepth() + "\t" + CoordinateMoveCodec.encode(result.move()) + "\t" + result.score()
                        + "\t" + elapsed + "\t" + allocated + "\t" + result.timing().abandonedNanos());
            }
            index++;
        }
    }
}
