package engine.ai.evaluation;

import engine.ai.search.StaticExchangeEvaluator;

import engine.player.Player;
import engine.board.Board;
import engine.pieces.Piece;
import java.util.concurrent.CancellationException;
import static engine.config.EvaluationConfig.CaptureThreats.*;

/** Capped material-winning threats, not a proof of tactics, tempo or a forced capture. */
public final class CaptureThreatAnalyzer {
    private CaptureThreatAnalyzer() {}

    public static int score(Player player) {
        check();
        if (GAIN_PERCENT == 0 || player.getLegalMoves().stream().noneMatch(move -> move.isAttack()
                && move.getAttackedPiece().getPieceType() != Piece.PieceType.KING)) return 0;
        Board board = analysisBoard(player);
        int[] gains = new int[64];
        for (var move : board.currentPlayer().getLegalMoves()) {
            check();
            if (!move.isAttack() || move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) continue;
            int victim = move.getAttackedPiece().getPiecePosition(); // En passant victim differs from the landing square.
            if (gains[victim] >= MAX_GAIN_PER_TARGET) continue; // Further attackers/promotion types cannot raise this capped reward.
            Integer gain = StaticExchangeEvaluator.estimate(move, CaptureThreatAnalyzer::check);
            if (gain == null || gain < MIN_GAIN) continue;
            gains[victim] = Math.max(gains[victim], gain);
        }
        int score = 0;
        for (int gain : gains) score += Math.min(MAX_GAIN_PER_TARGET, gain) * GAIN_PERCENT / 100;
        return score;
    }

    private static Board analysisBoard(Player player) {
        Board original = player.getCurrentBoard();
        if (original.currentPlayer().getAlliance() == player.getAlliance()) return original;
        // SEE needs a board whose side matches the candidate. Keep immutable pieces/flags and counters.
        // EP is a one-turn right: the nonmoving side must not inherit the original side's EP opportunity.
        Board.Builder builder = new Board.Builder().setMoveMaker(player.getAlliance())
                .setClocks(original.getHalfMoveClock(), original.getFullMoveNumber());
        original.getAllPieces().forEach(builder::setPiece);
        return builder.build();
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Capture-threat evaluation cancelled");
    }
}
