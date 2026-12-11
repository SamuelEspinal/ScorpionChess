package engine.ai.evaluation;

import engine.position.PositionView;
import engine.position.PositionView.Side;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.PassedPawns.PROMOTION_RACE_BONUS;

/** Conservative straight-push race potential in pawn-only endings, not a game-result proof. */
public final class PawnRaceAnalyzer {
    private PawnRaceAnalyzer() {}

    static int score(Side player, int phase) {
        return phase == 0 ? score(player) : 0;
    }

    public static int score(Side player) {
        PositionView board = player.getCurrentBoard();
        if (PROMOTION_RACE_BONUS == 0 || player.isInCheck()) return 0;
        for (int side = 0; side < 2; side++) for (Unit piece : side == 0 ? board.getWhitePieces() : board.getBlackPieces())
            if (piece.getPieceType() != Piece.PieceType.KING && piece.getPieceType() != Piece.PieceType.PAWN) return 0;
        int opponentArrival = Integer.MAX_VALUE;
        for (Unit pawn : player.getOpponent().getActivePieces()) {
            if (pawn.getPieceType() != Piece.PieceType.PAWN) continue;
            // Optimistically ignore blockers/king control for the rival: this can only suppress our bonus.
            opponentArrival = Math.min(opponentArrival, arrival(player.getOpponent(), movesToPromote(pawn)));
        }
        for (Unit pawn : player.getActivePieces()) {
            if (!PassedPawnAnalyzer.isEligible(player, pawn)) continue;
            int moves = movesToPromote(pawn);
            if (arrival(player, moves) >= opponentArrival || !clearUncatchableRoute(player, pawn)) continue;
            return PROMOTION_RACE_BONUS; // One potential queen, never a stack of promotion rewards.
        }
        return 0;
    }

    private static int movesToPromote(Unit pawn) {
        int row = pawn.getPiecePosition() / 8;
        return (pawn.getPieceAlliance().isWhite() ? row : 7 - row) - (doublePush(pawn) ? 1 : 0);
    }

    private static boolean doublePush(Unit pawn) {
        return pawn.isFirstMove() && pawn.getPiecePosition() / 8 == (pawn.getPieceAlliance().isWhite() ? 6 : 1);
    }

    private static int arrival(Side player, int moves) {
        return 2 * moves - (player.getCurrentBoard().currentPlayer().getAlliance() == player.getAlliance() ? 1 : 0);
    }

    private static boolean clearUncatchableRoute(Side player, Unit pawn) {
        PositionView board = player.getCurrentBoard();
        int step = 8 * player.getAlliance().getDirection(), move = 0;
        int king = player.getOpponent().getPlayerKing().getPiecePosition();
        boolean opponentFirst = board.currentPlayer().getAlliance() != player.getAlliance();
        if (opponentFirst && KingPawnDistanceAnalyzer.distance(king, pawn.getPiecePosition()) <= 1) return false;
        for (int target = pawn.getPiecePosition() + step; target >= 0 && target < 64; target += step) {
            if (board.getPiece(target) != null) return false;
            if (doublePush(pawn) && target == pawn.getPiecePosition() + step) continue;
            move++;
            // Allow the king a move after every landing, including immediately capturing the promoted queen.
            if (KingPawnDistanceAnalyzer.distance(king, target) <= move + (opponentFirst ? 1 : 0)) return false;
        }
        return true;
    }
}
