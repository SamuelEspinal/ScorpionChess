package engine.ai.search;

import engine.ai.evaluation.CaptureThreatAnalyzer;
import engine.board.Board;
import java.nio.file.*;
import java.lang.management.ManagementFactory;
import java.util.*;

/** Alternating warmed component comparison, with the old Board-based evaluator as oracle. */
public final class ExchangeBenchmark {
    private static volatile long sink;
    public static void main(String[] args) throws Exception {
        var boards = TestExchangeOccupancy.positions();
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[][] nanos = new long[2][5], bytes = new long[2][5];
        for (int round = -2; round < 5; round++) for (int order = 0; order < 2; order++) {
            int mode = (round + order + 2) % 2;
            long allocated = bean.getThreadAllocatedBytes(Thread.currentThread().getId()), started = System.nanoTime(), sum = 0;
            for (Board board : boards) for (var player : List.of(board.whitePlayer(), board.blackPlayer())) {
                sum += mode == 0 ? TestExchangeOccupancy.threatOracle(player) : CaptureThreatAnalyzer.score(player);
            }
            long elapsed = System.nanoTime() - started;
            allocated = bean.getThreadAllocatedBytes(Thread.currentThread().getId()) - allocated;
            sink = sum;
            if (round >= 0) { nanos[mode][round] = elapsed; bytes[mode][round] = allocated; }
        }
        for (int mode = 0; mode < 2; mode++) { Arrays.sort(nanos[mode]); Arrays.sort(bytes[mode]); }
        String result = "positions=" + boards.size() + " side evaluations=" + boards.size() * 2
                + "\nmedian ns Board=" + nanos[0][2] + " occupancy=" + nanos[1][2]
                + "\nmedian allocated bytes Board=" + bytes[0][2] + " occupancy=" + bytes[1][2] + "\n";
        Files.writeString(Path.of("target/exchange-occupancy-benchmark.txt"), result);
        System.out.print(result);
    }
}
