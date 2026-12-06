package engine.Player.ai;

import engine.board.Board;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/** Opt-in timing report; no machine-speed assertions or engine rating claims. */
public final class SearchBenchmark {
    private record Fixture(String name, String fen, int depth) {}
    private static final Fixture[] FIXTURES = {
            new Fixture("opening", FenUtilities.START_FEN, 4),
            new Fixture("tactical", "3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1", 3),
            new Fixture("ending", "6k1/pp6/8/8/8/8/PP6/6K1 w - - 0 1", 5)
    };

    public static void main(String[] args) throws Exception {
        String label = args.length == 0 ? "current" : args[0];
        if (!label.matches("[a-zA-Z0-9-]+")) throw new IllegalArgumentException("Use a simple report label");
        StringBuilder report = new StringBuilder("Fixed-depth warm search profile; paired medians are uninstrumented; profiles include timing overhead. Baseline repeats tactical transitions; both modes reuse game results.\n");
        report.append("Java: ").append(System.getProperty("java.version")).append("; OS: ")
                .append(System.getProperty("os.name")).append("\n");
        for (Fixture fixture : FIXTURES) {
            Board root = FenUtilities.createGameFromFEN(fixture.fen());
            SearchLimits limits = new SearchLimits(fixture.depth(), 2_000_000, 120_000);
            IterativeSearch engine = new IterativeSearch();
            for (int i = 0; i < 3; i++) {
                engine.search(root, limits, true, false);
                engine.search(root, limits, true, true);
            }
            long[][] elapsed = new long[2][7];
            SearchResult result = null;
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 2; j++) {
                    int mode = (i + j) % 2;
                    long start = System.nanoTime();
                    SearchResult current = engine.search(root, limits, true, mode == 1);
                    elapsed[mode][i] = System.nanoTime() - start;
                    if (current.completedDepth() != fixture.depth()) throw new IllegalStateException("Incomplete benchmark: " + fixture.name());
                    if (result != null && (!result.score().equals(current.score()) || result.nodes() != current.nodes()
                            || !result.move().equals(current.move()) || !result.principalVariation().equals(current.principalVariation()))) {
                        throw new IllegalStateException("Optimization changed search behavior");
                    }
                    result = current;
                }
            }
            Arrays.sort(elapsed[0]);
            Arrays.sort(elapsed[1]);
            report.append(String.format(Locale.ROOT, "\n%s depth=%d score=%d nodes=%d median-ms baseline=%.3f optimized=%.3f\n",
                    fixture.name(), result.completedDepth(), result.score(), result.nodes(), elapsed[0][3] / 1_000_000.0, elapsed[1][3] / 1_000_000.0));
            for (int mode = 0; mode < 2; mode++) {
                var profiled = engine.profile(root, limits, true, mode == 1);
                if (!result.score().equals(profiled.result().score()) || result.nodes() != profiled.result().nodes()) {
                    throw new IllegalStateException("Profiling changed completed search behavior");
                }
                report.append(mode == 0 ? "Baseline profile:\n" : "Optimized profile:\n");
                for (SearchProfiler.Metric metric : SearchProfiler.Metric.values()) {
                    SearchProfiler.Sample sample = profiled.costs().get(metric);
                    report.append(String.format(Locale.ROOT, "%s calls=%d exclusive-ms=%.3f\n",
                            metric, sample.calls(), sample.nanos() / 1_000_000.0));
                }
            }
        }
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/search-profile-" + label + ".txt"), report);
        System.out.print(report);
    }
}
