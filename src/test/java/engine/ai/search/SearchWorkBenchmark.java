package engine.ai.search;

import engine.board.*;
import pgn.FenUtilities;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.io.PrintWriter;
import java.util.*;

/** Opt-in measurements, never wall-time CI assertions. One search thread; fresh 16,384-entry TT per request. */
public final class SearchWorkBenchmark {
    public static void main(String[] args) throws Exception {
        if (args.length != 6) throw new IllegalArgumentException("suite.tsv output.tsv depth millis repeats profile");
        int depth = Integer.parseInt(args[2]), repeats = Integer.parseInt(args[4]);
        long millis = Long.parseLong(args[3]); boolean profile = Boolean.parseBoolean(args[5]);
        List<String[]> suite = Files.readAllLines(Path.of(args[0])).stream().filter(s -> !s.isBlank() && !s.startsWith("#"))
                .map(s -> s.split("\t", -1)).toList();
        List<Board> boards = new ArrayList<>();
        for (String[] row : suite) {
            Board board = FenUtilities.createGameFromFEN(row[2]);
            if (!row[3].isBlank()) for (String coordinate : row[3].split(" ")) {
                var transition = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, coordinate));
                if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException(row[0] + " " + coordinate);
                board = transition.getToBoard();
            }
            boards.add(board);
        }
        IterativeSearch engine = new IterativeSearch(System::nanoTime, 16384, true, true, true, 4096, true, true,
                new SearchOptions(false, true, false, true, true, true, false));
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true); bean.setThreadCpuTimeEnabled(true);
        long thread = Thread.currentThread().getId();
        // Real book-free search warmup, independent of measured requests and table contents.
        for (int warm = 0; warm < 3; warm++) for (Board board : boards) engine.search(board, new SearchLimits(4, 15000, Long.MAX_VALUE));
        try (PrintWriter output = new PrintWriter(Files.newBufferedWriter(Path.of(args[1])));
             PrintWriter costs = new PrintWriter(Files.newBufferedWriter(Path.of(args[1] + ".profile")))) {
            output.println("id\tcategory\trepeat\tdepth\tmaxPly\tnanos\tcpuNanos\tbytes\tnodes\tmain\tquiet\tprobes\thits\tcutoffs\tmainCut\tmainFirst\tquietCut\tquietFirst\tlmr\tlmrRetry\tlmrImprove\tlmrRetryNodes\tpvs\tpvsRetry\tpvsRetryNodes\tfailLow\tfailHigh\tgcMillis\tabandonedNanos\tmove\tscore\tstop\tpv");
            for (int repeat = 0; repeat < repeats; repeat++) for (int i = 0; i < boards.size(); i++) {
                Board board = boards.get(i); String[] row = suite.get(i);
                engine.search(board, new SearchLimits(4, 10000, Long.MAX_VALUE));
                var limits = new SearchLimits(depth, Long.MAX_VALUE, millis == 0 ? Long.MAX_VALUE : millis);
                long bytes = bean.getThreadAllocatedBytes(thread), cpu = bean.getCurrentThreadCpuTime(), start = System.nanoTime();
                IterativeSearch.ProfiledSearch measured = profile ? engine.profile(board, limits) : null;
                SearchResult result = profile ? measured.result() : engine.search(board, limits);
                long elapsed = System.nanoTime() - start, usedCpu = bean.getCurrentThreadCpuTime() - cpu, allocated = bean.getThreadAllocatedBytes(thread) - bytes;
                SearchWork w;
                try { w = result.work(); }
                catch (NoSuchMethodError legacyRelease) { w = SearchWork.empty(); } // Allows an archived 1.20.0 timing control.
                StringJoiner pv = new StringJoiner(" "); result.principalVariation().forEach(m -> pv.add(CoordinateMoveCodec.encode(m)));
                output.println(String.join("\t", row[0], row[1], ""+repeat, ""+result.completedDepth(), ""+w.maximumPly(), ""+elapsed,
                        ""+usedCpu, ""+allocated, ""+result.nodes(), ""+w.mainNodes(), ""+w.quietNodes(), ""+w.ttProbes(),
                        ""+result.cacheHits(), ""+result.cacheCutoffs(), ""+w.mainMoveCutoffs(), ""+w.mainFirstMoveCutoffs(),
                        ""+w.quietMoveCutoffs(), ""+w.quietFirstMoveCutoffs(), ""+result.lmrProbes(), ""+result.lmrResearches(),
                        ""+w.lmrAlphaImprovements(), ""+w.lmrResearchNodes(), ""+result.pvsProbes(), ""+result.pvsResearches(), ""+w.pvsResearchNodes(),
                        ""+result.aspirationFailLow(), ""+result.aspirationFailHigh(), ""+result.timing().gcMillis(), ""+result.timing().abandonedNanos(),
                        CoordinateMoveCodec.encode(result.move()), ""+result.score(), ""+result.stopReason(), pv.toString()));
                output.flush();
                if (profile) {
                    for (var entry : measured.costs().entrySet()) costs.println(row[0]+"\t"+repeat+"\t"+entry.getKey()+"\t"+entry.getValue().calls()+"\t"+entry.getValue().nanos());
                    costs.flush();
                }
            }
        }
    }
}
