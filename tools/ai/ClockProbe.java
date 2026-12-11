package engine.ai.search;

import engine.board.*;
import pgn.FenUtilities;
import java.io.*;
import java.util.function.LongSupplier;

/** Offline cooperative-clock gap and subsystem probe; output is local diagnostic evidence. */
public final class ClockProbe {
    private static final class Clock implements LongSupplier {
        long previous, largest;
        public long getAsLong() {
            long now = System.nanoTime();
            if (previous != 0) largest = Math.max(largest, now - previous);
            previous = now;
            return now;
        }
    }
    public static void main(String[] args) throws Exception {
        var options = new SearchOptions(false, true, false, true, false);
        var limits = new SearchLimits(64, 25000, Long.MAX_VALUE);
        new IterativeSearch(options).search(Board.createStandardBoard(), new SearchLimits(2, 2000, 60000));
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
                var clock = new Clock();
                var search = new IterativeSearch(clock, 16384, true, true, true,
                        engine.ai.evaluation.PawnStructureCache.DEFAULT_CAPACITY, true, true, options);
                var profile = search.profile(board, limits);
                var result = profile.result();
                if (!board.currentPlayer().makeMove(result.move()).getMoveStatus().isDone()) throw new IllegalStateException("Illegal result");
                System.out.println(fields[0] + "\tclock_gap_ns=" + clock.largest + "\tprep_ns=" + result.timing().preparationNanos()
                        + "\tdepth=" + result.completedDepth() + "\tstop=" + result.stopReason() + "\troot=" + profile.rootNodes());
                profile.costs().forEach((metric, sample) -> System.out.println(fields[0] + "\t" + metric + "\t" + sample.calls() + "\t" + sample.nanos()));
            }
        }
    }
}
