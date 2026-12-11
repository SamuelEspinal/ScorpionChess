package engine.ai.search;

import engine.board.*;
import pgn.FenUtilities;
import java.nio.file.*;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Opt-in fixed-horizon numeric/history TT comparison. Timings are measurements, never CI assertions. */
public final class TranspositionBenchmark {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass label/root FEN/full history TSV");
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true); long thread = Thread.currentThread().getId();
        System.out.println("label\tmode\trepeat\tdepth\tnodes\tmove\tscore\tnanos\tbytes\thits\tcutoffs\tstop\tpv");
        int index = 0;
        for (String row : Files.readAllLines(Path.of(args[0]))) {
            if (row.isBlank()) continue;
            String[] fields = row.split("\t",-1); Board board = FenUtilities.createGameFromFEN(fields[1]);
            if (!fields[2].isBlank()) for (String uci : fields[2].split(" ")) board = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board,uci)).getToBoard();
            IterativeSearch[] engines = new IterativeSearch[2];
            for (int mode = 0; mode < 2; mode++) engines[mode] = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true,
                    new SearchOptions(false,true,false,true,true,mode == 1,false));
            for (int warm = 0; warm < 2; warm++) for (var engine : engines) engine.search(board,new SearchLimits(64,10000,Long.MAX_VALUE));
            for (int repeat = 0; repeat < 3; repeat++) for (int arm = 0; arm < 2; arm++) {
                int mode = (arm+repeat+index)%2; long bytes = bean.getThreadAllocatedBytes(thread), started = System.nanoTime();
                var result = engines[mode].search(board,new SearchLimits(6,2000000,Long.MAX_VALUE));
                long elapsed = System.nanoTime()-started, allocated = bean.getThreadAllocatedBytes(thread)-bytes;
                StringJoiner pv = new StringJoiner(" "); result.principalVariation().forEach(m -> pv.add(CoordinateMoveCodec.encode(m)));
                System.out.println(fields[0]+"\t"+(mode==0?"legacy":"numeric")+"\t"+repeat+"\t"+result.completedDepth()+"\t"+result.nodes()
                        +"\t"+CoordinateMoveCodec.encode(result.move())+"\t"+result.score()+"\t"+elapsed+"\t"+allocated+"\t"+result.cacheHits()
                        +"\t"+result.cacheCutoffs()+"\t"+result.stopReason()+"\t"+pv);
            }
            var limits = new SearchLimits(5,2000000,Long.MAX_VALUE);
            for (int mode = 0; mode < 2; mode++) {
                var profiled = engines[mode].profile(board,limits); long misses = profiled.costs().get(SearchProfiler.Metric.CACHE_MISS).calls();
                System.err.println(fields[0]+" "+(mode==0?"legacy":"numeric")+" probes="+(misses+profiled.result().cacheHits())+" cutoffs="+profiled.result().cacheCutoffs()
                        +" historyReject="+profiled.costs().get(SearchProfiler.Metric.CACHE_HISTORY_REJECT).calls());
            }
            index++;
        }
    }
}
