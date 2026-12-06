package engine.ai.evaluation;

import engine.player.Player;
import engine.board.Board;
import engine.config.EvaluationConfig.Mobility;
import engine.pieces.Piece;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/** Opt-in isolated mobility cost comparison, with no timing assertions. */
public final class MobilityBenchmark {
    private static volatile int sink;
    private static final String[] POSITIONS = {FenUtilities.START_FEN,
            "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 6",
            "8/7k/2ppp3/8/3Q4/8/8/K7 w - - 0 1"};

    static int previousScore(Player player) {
        int score = 0;
        for (var move : player.getLegalMoves()) {
            int weight = weight(move.getMovedPiece());
            if (weight != 0 && MobilityAnalyzer.isLegalPieceMove(player, move)) score += weight;
        }
        return score;
    }

    private static int weight(Piece piece) {
        return switch (piece.getPieceType()) {
            case KNIGHT -> Mobility.KNIGHT;
            case BISHOP -> Mobility.BISHOP;
            case ROOK -> Mobility.ROOK;
            case QUEEN -> Mobility.QUEEN;
            default -> 0;
        };
    }

    private static long measure(Board board, boolean filtered, int repetitions) {
        int checksum = 0;
        long start = System.nanoTime();
        for (int i = 0; i < repetitions; i++) {
            checksum += filtered ? MobilityAnalyzer.score(board.whitePlayer()) + MobilityAnalyzer.score(board.blackPlayer())
                    : previousScore(board.whitePlayer()) + previousScore(board.blackPlayer());
        }
        sink = checksum;
        return System.nanoTime() - start;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("No arguments required");
        StringBuilder report = new StringBuilder("Isolated mobility cost: previous king-safe reference vs current pawn filter. Not search throughput or Elo.\n")
                .append("Java: ").append(System.getProperty("java.version")).append("; OS: ").append(System.getProperty("os.name"))
                .append("; filter: ").append(Mobility.EXCLUDE_ENEMY_PAWN_ATTACKS).append("\n")
                .append("1000 warm-up rounds/mode; 7 alternating pairs of 500 rounds; both sides scored per round.\n");
        for (String fen : POSITIONS) {
            Board board = FenUtilities.createGameFromFEN(fen);
            measure(board, false, 1000);
            measure(board, true, 1000);
            long[][] elapsed = new long[2][7];
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 2; j++) {
                    int mode = (i + j) % 2;
                    elapsed[mode][i] = measure(board, mode == 1, 500);
                }
            }
            Arrays.sort(elapsed[0]);
            Arrays.sort(elapsed[1]);
            report.append(fen).append('\n').append(String.format(Locale.ROOT,
                    "white old/new=%d/%d black old/new=%d/%d median-ns/side old=%.1f new=%.1f%n",
                    previousScore(board.whitePlayer()), MobilityAnalyzer.score(board.whitePlayer()),
                    previousScore(board.blackPlayer()), MobilityAnalyzer.score(board.blackPlayer()),
                    elapsed[0][3] / 1000.0, elapsed[1][3] / 1000.0));
        }
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/mobility-cost-current.txt"), report);
        System.out.print(report);
    }
}
