package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.PassedPawns.*;
import static engine.config.EvaluationConfig.Phase.FULL;

/** Current control of empty forward squares. Stops at occupancy; does not project future pawn/piece moves. */
public final class PassedPawnPathAnalyzer {
    private PassedPawnPathAnalyzer() {}

    public static int score(Side player) {
        return score(player, null);
    }

    static int score(Side player, PawnStructureCache.Facts facts) {
        return score(player, facts, KingPositionEvaluator.phase(player.getCurrentBoard()));
    }

    static int score(Side player, PawnStructureCache.Facts facts, int phase) {
        if (facts != null && facts.side(player.getAlliance()).passers() == 0) return 0;
        PositionView board = player.getCurrentBoard();
        int score = 0;
        if (phase == FULL) return 0;
        for (Unit pawn : player.getActivePieces()) {
            if (!PassedPawnAnalyzer.isEligible(player, pawn, facts)) continue;
            int square = pawn.getPiecePosition(), rank = player.getAlliance().isWhite() ? 8 - square / 8 : square / 8 + 1;
            if (rank < PATH_MIN_RANK) continue;
            int bonus = 0, step = 8 * player.getAlliance().getDirection();
            for (int target = square + step; target >= 0 && target < 64; target += step) {
                if (board.getPiece(target) != null) break;
                boolean friendly = controls(player, target), enemy = controls(player.getOpponent(), target);
                if (enemy) bonus += friendly ? PATH_CONTESTED_PENALTY : PATH_ENEMY_PENALTY;
                else if (friendly) bonus += PATH_FRIENDLY_BONUS;
            }
            bonus = Math.max(-PATH_MAX_BONUS, Math.min(PATH_MAX_BONUS, bonus));
            score += bonus * (FULL - phase) / FULL;
        }
        return score;
    }

    private static boolean controls(Side player, int square) {
        for (Unit piece : player.getActivePieces()) {
            if (GeometricAttacks.attacksSquare(player.getCurrentBoard(), piece, square / 8, square % 8)) return true;
        }
        return false;
    }
}
