package engine.ai.evaluation;

import engine.player.Player;
import engine.board.Board;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import pgn.FenUtilities;

/** Isolated old candidate-count versus legal SEE-threat cost; diagnostic, never a timing gate. */
public final class CaptureThreatBenchmark {
    private static volatile int sink;
    private static int previous(Player player) {
        int count = 0;
        for (var move : player.getLegalMoves()) {
            if (move.isAttack() && move.getMovedPiece().getPieceValue() <= move.getAttackedPiece().getPieceValue()) count++;
        }
        return count;
    }

    private static long measure(Board board, boolean current, int repetitions) {
        long start = System.nanoTime();
        int checksum = 0;
        for (int i = 0; i < repetitions; i++) checksum += current
                ? CaptureThreatAnalyzer.score(board.whitePlayer()) + CaptureThreatAnalyzer.score(board.blackPlayer())
                : previous(board.whitePlayer()) + previous(board.blackPlayer());
        sink = checksum;
        return System.nanoTime() - start;
    }

    public static void main(String[] args) throws Exception {
        StringBuilder report = new StringBuilder("Capture-threat component cost, old candidate count vs new legal SEE. Different semantics; no Elo/speed gate.\n")
                .append("Java: ").append(System.getProperty("java.version")).append("; OS: ").append(System.getProperty("os.name"))
                .append("\n200 warm rounds/mode; seven alternating pairs of 100 rounds; both colours each round.\n");
        for (String fen : new String[]{FenUtilities.START_FEN,
                "7k/8/8/3p4/8/8/8/3Q3K w - - 0 1", "3r3k/8/8/3p4/8/8/8/3Q3K w - - 0 1"}) {
            Board board = FenUtilities.createGameFromFEN(fen);
            measure(board, false, 200);
            measure(board, true, 200);
            long[][] elapsed = new long[2][7];
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 2; j++) {
                    int mode = (i + j) % 2;
                    elapsed[mode][i] = measure(board, mode == 1, 100);
                }
            }
            Arrays.sort(elapsed[0]);
            Arrays.sort(elapsed[1]);
            report.append(fen).append('\n').append(String.format(Locale.ROOT,
                    "white old/new=%d/%d black old/new=%d/%d median-ns/side old=%.1f new=%.1f%n",
                    previous(board.whitePlayer()), CaptureThreatAnalyzer.score(board.whitePlayer()),
                    previous(board.blackPlayer()), CaptureThreatAnalyzer.score(board.blackPlayer()),
                    elapsed[0][3] / 200.0, elapsed[1][3] / 200.0));
        }
        Files.writeString(Path.of("target/capture-threat-cost-current.txt"), report);
        System.out.print(report);
    }
}
