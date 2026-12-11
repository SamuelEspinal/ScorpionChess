package engine.ai.evaluation;

import engine.ai.search.StaticExchangeEvaluator;

import engine.position.PositionView.Side;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import java.util.concurrent.CancellationException;
import static engine.config.EvaluationConfig.CaptureThreats.*;

/** Capped material-winning threats, not a proof of tactics, tempo or a forced capture. */
public final class CaptureThreatAnalyzer {
    private CaptureThreatAnalyzer() {}

    public static int score(Side player) {
        check();
        if (GAIN_PERCENT == 0) return 0;
        boolean hasAttack = false;
        for (var move : player.getLegalMoves()) if (move.isAttack() && move.getAttackedPiece().getPieceType() != Piece.PieceType.KING) {
            hasAttack = true;
            break;
        }
        if (!hasAttack) return 0;
        int[] gains = new int[64];
        for (var move : player.getLegalMoves()) {
            check();
            if (!move.isAttack() || move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) continue;
            int victim = move.getAttackedPiece().getPiecePosition(); // En passant victim differs from the landing square.
            if (gains[victim] >= MAX_GAIN_PER_TARGET) continue; // Further attackers/promotion types cannot raise this capped reward.
            Integer gain = StaticExchangeEvaluator.estimateView(player, move, CaptureThreatAnalyzer::check);
            if (gain == null || gain < MIN_GAIN) continue;
            gains[victim] = Math.max(gains[victim], gain);
        }
        int score = 0;
        for (int gain : gains) score += Math.min(MAX_GAIN_PER_TARGET, gain) * GAIN_PERCENT / 100;
        return score;
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Capture-threat evaluation cancelled");
    }
}
