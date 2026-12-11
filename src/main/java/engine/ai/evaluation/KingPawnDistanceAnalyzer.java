package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.PassedPawns.*;
import static engine.config.EvaluationConfig.Phase.FULL;

/** Endgame king access to a passer's next square; not a pawn-race or legal king-route solver. */
public final class KingPawnDistanceAnalyzer {
    private KingPawnDistanceAnalyzer() {}

    public static int score(Side player) {
        return score(player, null);
    }

    static int score(Side player, PawnStructureCache.Facts facts) {
        return score(player, facts, KingPositionEvaluator.phase(player.getCurrentBoard()));
    }

    static int score(Side player, PawnStructureCache.Facts facts, int phase) {
        if (facts != null && facts.side(player.getAlliance()).passers() == 0) return 0;
        int score = 0;
        if (phase == FULL) return 0;
        for (Unit pawn : player.getActivePieces()) {
            if (!PassedPawnAnalyzer.isEligible(player, pawn, facts)) continue;
            int square = pawn.getPiecePosition(), rank = player.getAlliance().isWhite() ? 8 - square / 8 : square / 8 + 1;
            if (rank < KING_DISTANCE_MIN_RANK) continue;
            int next = square + 8 * player.getAlliance().getDirection();
            int difference = distance(player.getOpponent().getPlayerKing().getPiecePosition(), next)
                    - distance(player.getPlayerKing().getPiecePosition(), next);
            int bonus = Math.max(-KING_DISTANCE_MAX_BONUS, Math.min(KING_DISTANCE_MAX_BONUS, difference * KING_DISTANCE_WEIGHT));
            bonus = bonus * (FULL - phase) / FULL;
            if (player.getCurrentBoard().getPiece(next) != null) bonus = bonus * BLOCKED_PERCENT / 100;
            score += bonus;
        }
        return score;
    }

    static int distance(int from, int to) {
        return Math.max(Math.abs(from / 8 - to / 8), Math.abs(from % 8 - to % 8));
    }
}
