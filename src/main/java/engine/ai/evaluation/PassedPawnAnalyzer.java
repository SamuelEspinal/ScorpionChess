package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.PassedPawns.*;
import static engine.config.EvaluationConfig.Phase.FULL;

/** Structural promotion potential; search still resolves blockades, captures and pawn races. */
public final class PassedPawnAnalyzer {
    private PassedPawnAnalyzer() {}

    public static int score(Side player) {
        return score(player, null);
    }

    static int score(Side player, PawnStructureCache.Facts facts) {
        return score(player, facts, KingPositionEvaluator.phase(player.getCurrentBoard()));
    }

    static int score(Side player, PawnStructureCache.Facts facts, int phase) {
        if (facts != null && facts.side(player.getAlliance()).passers() == 0) return 0;
        int score = 0;
        boolean white = player.getAlliance().isWhite();
        for (Unit pawn : player.getActivePieces()) {
            if (!isEligible(player, pawn, facts)) continue;
            int square = pawn.getPiecePosition(), row = square / 8, file = square % 8;
            int rank = white ? 8 - row : row + 1;
            boolean protectedPawn = facts == null ? isPawnSupported(player, row, file)
                    : facts.side(player.getAlliance()).protectedPawn(square);
            int middlegame = middlegame(rank) + (protectedPawn ? PROTECTED_MIDDLEGAME_BONUS : 0);
            int endgame = endgame(rank) + (protectedPawn ? PROTECTED_ENDGAME_BONUS : 0);
            int bonus = (middlegame * phase + endgame * (FULL - phase)) / FULL;
            int next = square + 8 * player.getAlliance().getDirection();
            if (player.getCurrentBoard().getPiece(next) != null) bonus = bonus * BLOCKED_PERCENT / 100;
            score += bonus;
        }
        return score;
    }

    static boolean isEligible(Side player, Unit pawn) {
        if (pawn.getPieceType() != Piece.PieceType.PAWN || pawn.getPieceAlliance() != player.getAlliance()) return false;
        int row = pawn.getPiecePosition() / 8, file = pawn.getPiecePosition() % 8;
        boolean white = player.getAlliance().isWhite();
        return row > 0 && row < 7 && isFrontmost(player, row, file, white) && isPassed(player, row, file, white);
    }

    static boolean isEligible(Side player, Unit pawn, PawnStructureCache.Facts facts) {
        return facts == null ? isEligible(player, pawn) : pawn.getPieceType() == Piece.PieceType.PAWN
                && pawn.getPieceAlliance() == player.getAlliance() && facts.side(player.getAlliance()).passed(pawn.getPiecePosition());
    }

    private static boolean isPawnSupported(Side player, int row, int file) {
        int supportRow = row - player.getAlliance().getDirection();
        if (supportRow < 1 || supportRow > 6) return false; // Pawns on promotion/home piece ranks are invalid.
        return friendlyPawnAt(player, supportRow, file - 1) || friendlyPawnAt(player, supportRow, file + 1);
    }

    private static boolean friendlyPawnAt(Side player, int row, int file) {
        if (file < 0 || file > 7) return false;
        Unit piece = player.getCurrentBoard().getPiece(row * 8 + file);
        return piece != null && piece.getPieceAlliance() == player.getAlliance() && piece.getPieceType() == Piece.PieceType.PAWN;
    }

    private static boolean isFrontmost(Side player, int row, int file, boolean white) {
        for (Unit pawn : player.getActivePieces()) {
            if (pawn.getPieceType() != Piece.PieceType.PAWN || pawn.getPiecePosition() % 8 != file) continue;
            int otherRow = pawn.getPiecePosition() / 8;
            if (white ? otherRow < row : otherRow > row) return false;
        }
        return true;
    }

    private static boolean isPassed(Side player, int row, int file, boolean white) {
        for (Unit pawn : player.getOpponent().getActivePieces()) {
            if (pawn.getPieceType() != Piece.PieceType.PAWN || Math.abs(pawn.getPiecePosition() % 8 - file) > 1) continue;
            int enemyRow = pawn.getPiecePosition() / 8;
            if (white ? enemyRow < row : enemyRow > row) return false;
        }
        return true;
    }
}
