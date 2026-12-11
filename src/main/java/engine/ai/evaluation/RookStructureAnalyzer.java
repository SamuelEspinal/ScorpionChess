package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.Rooks.*;

/** Pawn-defined files/seventh rank per rook, plus unobstructed friendly rook pairs counted once. */
public final class RookStructureAnalyzer {
    private RookStructureAnalyzer() {}

    public static int score(Side player) {
        int friendlyFiles = 0, enemyFiles = 0, score = 0;
        for (Unit piece : player.getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.PAWN) friendlyFiles |= 1 << (piece.getPiecePosition() % 8);
        }
        for (Unit piece : player.getOpponent().getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.PAWN) enemyFiles |= 1 << (piece.getPiecePosition() % 8);
        }
        int seventhRow = player.getAlliance().isWhite() ? 1 : 6;
        int enemyBackRow = player.getAlliance().isWhite() ? 0 : 7;
        boolean kingOnBackRank = player.getOpponent().getPlayerKing().getPiecePosition() / 8 == enemyBackRow;
        for (Unit rook : player.getActivePieces()) {
            if (rook.getPieceType() != Piece.PieceType.ROOK) continue;
            int file = 1 << (rook.getPiecePosition() % 8);
            if ((friendlyFiles & file) == 0) score += (enemyFiles & file) == 0 ? OPEN_FILE_BONUS : SEMI_OPEN_FILE_BONUS;
            if (rook.getPiecePosition() / 8 == seventhRow && (kingOnBackRank || hasPawnTarget(player, rook))) {
                score += SEVENTH_RANK_BONUS;
            }
        }
        return score + connectedPairs(player) * CONNECTED_PAIR_BONUS;
    }

    static int connectedPairs(Side player) {
        int pairs = 0;
        for (Unit rook : player.getActivePieces()) {
            if (rook.getPieceType() != Piece.PieceType.ROOK) continue;
            // Right/down only: every undirected pair is visited once. The first occupied square ends a ray.
            if (hasConnectedRook(player, rook, 0, 1)) pairs++;
            if (hasConnectedRook(player, rook, 1, 0)) pairs++;
        }
        return pairs;
    }

    private static boolean hasConnectedRook(Side player, Unit rook, int rowStep, int fileStep) {
        int row = rook.getPiecePosition() / 8 + rowStep, file = rook.getPiecePosition() % 8 + fileStep;
        for (; row < 8 && file < 8; row += rowStep, file += fileStep) {
            Unit piece = player.getCurrentBoard().getPiece(row * 8 + file);
            if (piece == null) continue;
            return piece.getPieceAlliance() == player.getAlliance() && piece.getPieceType() == Piece.PieceType.ROOK;
        }
        return false;
    }

    private static boolean hasPawnTarget(Side player, Unit rook) {
        PositionView board = player.getCurrentBoard();
        int row = rook.getPiecePosition() / 8, column = rook.getPiecePosition() % 8;
        for (int direction : new int[]{-1, 1}) {
            for (int file = column + direction; file >= 0 && file < 8; file += direction) {
                Unit piece = board.getPiece(row * 8 + file);
                if (piece == null) continue;
                if (piece.getPieceAlliance() != player.getAlliance() && piece.getPieceType() == Piece.PieceType.PAWN) return true;
                break;
            }
        }
        return false;
    }
}
