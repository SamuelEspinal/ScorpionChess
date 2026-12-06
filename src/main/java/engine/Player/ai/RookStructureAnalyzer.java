package engine.Player.ai;

import engine.Player.Player;
import engine.board.Board;
import engine.pieces.Piece;
import static engine.config.EvaluationConfig.Rooks.*;

/** Pawn-defined files and purposeful seventh-rank occupation, scored once per rook. */
public final class RookStructureAnalyzer {
    private RookStructureAnalyzer() {}

    public static int score(Player player) {
        int friendlyFiles = 0, enemyFiles = 0, score = 0;
        for (Piece piece : player.getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.PAWN) friendlyFiles |= 1 << (piece.getPiecePosition() % 8);
        }
        for (Piece piece : player.getOpponent().getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.PAWN) enemyFiles |= 1 << (piece.getPiecePosition() % 8);
        }
        int seventhRow = player.getAlliance().isWhite() ? 1 : 6;
        int enemyBackRow = player.getAlliance().isWhite() ? 0 : 7;
        boolean kingOnBackRank = player.getOpponent().getPlayerKing().getPiecePosition() / 8 == enemyBackRow;
        for (Piece rook : player.getActivePieces()) {
            if (rook.getPieceType() != Piece.PieceType.ROOK) continue;
            int file = 1 << (rook.getPiecePosition() % 8);
            if ((friendlyFiles & file) == 0) score += (enemyFiles & file) == 0 ? OPEN_FILE_BONUS : SEMI_OPEN_FILE_BONUS;
            if (rook.getPiecePosition() / 8 == seventhRow && (kingOnBackRank || hasPawnTarget(player, rook))) {
                score += SEVENTH_RANK_BONUS;
            }
        }
        return score;
    }

    private static boolean hasPawnTarget(Player player, Piece rook) {
        Board board = player.getCurrentBoard();
        int row = rook.getPiecePosition() / 8, column = rook.getPiecePosition() % 8;
        for (int direction : new int[]{-1, 1}) {
            for (int file = column + direction; file >= 0 && file < 8; file += direction) {
                Piece piece = board.getPiece(row * 8 + file);
                if (piece == null) continue;
                if (piece.getPieceAlliance() != player.getAlliance() && piece.getPieceType() == Piece.PieceType.PAWN) return true;
                break;
            }
        }
        return false;
    }
}
