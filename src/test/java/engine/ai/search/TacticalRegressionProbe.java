package engine.ai.search;

import engine.board.*;
import java.util.*;
import java.nio.file.*;

/** Frozen-budget reproduction and candidate comparison; no live engine or network access. */
public final class TacticalRegressionProbe {
    public static void main(String[] args) throws Exception {
        String label = args.length == 0 ? "candidate" : args[0];
        if (!label.matches("[a-zA-Z0-9-]+")) throw new IllegalArgumentException("Simple label required");
        boolean checks = args.length > 1 && Boolean.parseBoolean(args[1]);
        StringBuilder report = new StringBuilder("case\tmove\tscore\tdepth\tnodes\tpv\n");
        for (boolean reflected : List.of(false, true)) {
            for (int plies : new int[]{40, 54}) {
                var board = TestRecordedMateDefense.position(plies, reflected);
                var limits = new SearchLimits(12, plies == 40 ? 154500 : 125000, 1);
                sample(report, "mate-" + plies + "-" + reflected, board, limits, null, checks);
            }
            var board = TestQueenThreats.recorded(reflected);
            sample(report, "rook-" + reflected, board, new SearchLimits(12, 50000, 1), null, checks);
            if (args.length > 2) for (String root : reflected ? List.of("c7a8", "c7d5") : List.of("c2a1", "c2d4")) {
                sample(report, "rook-six-" + root, board, new SearchLimits(6, 1000000, 1), root, checks);
            }
        }
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/tactical-" + label + ".tsv"), report);
    }
    private static void sample(StringBuilder report, String name, Board board, SearchLimits limits, String root, boolean checks) {
        var search = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true, new SearchOptions(false, false, checks, true));
        var result = search.search(board, limits, new SearchControl(null, root == null ? null : Set.of(root)));
        String line = name + "\t" + CoordinateMoveCodec.encode(result.move()) + "\t" + result.score() + "\t" + result.completedDepth()
                + "\t" + result.nodes() + "\t" + result.principalVariation().stream().map(CoordinateMoveCodec::encode).toList();
        report.append(line).append('\n');
        System.out.println(line);
    }
}
