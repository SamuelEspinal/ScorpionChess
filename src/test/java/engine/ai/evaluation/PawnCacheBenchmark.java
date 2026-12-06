package engine.ai.evaluation;

import engine.ai.search.SearchTestEngines;

import engine.ai.search.IterativeSearch;
import engine.ai.search.SearchLimits;

import engine.player.Player;
import engine.board.Board;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import pgn.FenUtilities;

/** Opt-in pawn-component and fixed-work search comparisons. No timing gate or strength estimate. */
public final class PawnCacheBenchmark {
    private static volatile int sink;
    private static int terms(Player player, PawnStructureCache.Facts facts) {
        return PawnStructureAnalyzer.get().pawnStructureScore(player, facts) + PassedPawnAnalyzer.score(player, facts)
                + KingPawnDistanceAnalyzer.score(player, facts) + PassedPawnPathAnalyzer.score(player, facts);
    }
    private static long measure(Board board, PawnStructureCache cache, int repetitions) {
        long start = System.nanoTime();
        int checksum = 0;
        for (int i = 0; i < repetitions; i++) {
            var facts = cache == null ? null : cache.get(board);
            checksum += terms(board.whitePlayer(), facts) - terms(board.blackPlayer(), facts);
        }
        sink = checksum;
        return System.nanoTime() - start;
    }

    public static void main(String[] args) throws Exception {
        String[] positions = {FenUtilities.START_FEN,
                "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 6",
                "7k/8/3P4/2P5/8/8/8/7K w - - 0 1"};
        StringBuilder report = new StringBuilder("Pawn cache: unchanged evaluation; diagnostic timing only.\n")
                .append("Java: ").append(System.getProperty("java.version")).append("; OS: ").append(System.getProperty("os.name"))
                .append("\nPawn terms: 1000 warm rounds/mode, seven alternating pairs of 500; both sides plus lookup per round.\n");
        for (String fen : positions) {
            Board board = FenUtilities.createGameFromFEN(fen);
            PawnStructureCache cache = new PawnStructureCache(PawnStructureCache.DEFAULT_CAPACITY);
            var facts = cache.get(board);
            if (terms(board.whitePlayer(), null) != terms(board.whitePlayer(), facts)
                    || terms(board.blackPlayer(), null) != terms(board.blackPlayer(), facts)) throw new IllegalStateException("Pawn term mismatch");
            measure(board, null, 1000);
            measure(board, cache, 1000);
            long[][] elapsed = new long[2][7];
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 2; j++) {
                    int mode = (i + j) % 2;
                    elapsed[mode][i] = measure(board, mode == 0 ? null : cache, 500);
                }
            }
            Arrays.sort(elapsed[0]);
            Arrays.sort(elapsed[1]);
            report.append(fen).append('\n').append(String.format(Locale.ROOT,
                    "pawn terms median-ns/board off=%.1f on=%.1f hits=%d misses=%d size=%d%n",
                    elapsed[0][3] / 500.0, elapsed[1][3] / 500.0, cache.hits(), cache.misses(), cache.size()));
        }
        report.append("Search: fresh cache per call, one warm call/mode, five alternating timing pairs; frozen deadline, equal depth/nodes/PV required.\n");
        int[] depths = {4, 3, 5};
        for (int fixture = 0; fixture < positions.length; fixture++) {
            Board board = FenUtilities.createGameFromFEN(positions[fixture]);
            SearchLimits limits = new SearchLimits(depths[fixture], 2000000, 1);
            var reference = SearchTestEngines.pawnCache(0).search(board, limits);
            SearchTestEngines.pawnCache(PawnStructureCache.DEFAULT_CAPACITY).search(board, limits);
            long[][] elapsed = new long[2][5];
            for (int i = 0; i < 5; i++) {
                for (int j = 0; j < 2; j++) {
                    int mode = (i + j) % 2;
                    var engine = SearchTestEngines.pawnCache(mode == 0 ? 0 : PawnStructureCache.DEFAULT_CAPACITY);
                    long start = System.nanoTime();
                    var current = engine.search(board, limits);
                    elapsed[mode][i] = System.nanoTime() - start;
                    if (current.completedDepth() != limits.maxDepth() || !reference.score().equals(current.score())
                            || reference.nodes() != current.nodes() || !reference.principalVariation().equals(current.principalVariation())) {
                        throw new IllegalStateException("Search changed or failed to complete");
                    }
                }
            }
            Arrays.sort(elapsed[0]);
            Arrays.sort(elapsed[1]);
            report.append(positions[fixture]).append('\n').append(String.format(Locale.ROOT,
                    "depth=%d score=%d nodes=%d median-ms off=%.3f on=%.3f%n", limits.maxDepth(), reference.score(), reference.nodes(),
                    elapsed[0][2] / 1000000.0, elapsed[1][2] / 1000000.0));
        }
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/pawn-cache-cost-current.txt"), report);
        System.out.print(report);
    }
}
