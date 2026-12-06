package engine.ai.evaluation;

import engine.player.Player;
import engine.board.Board;
import engine.pieces.Piece;
import static engine.config.EvaluationConfig.PawnShield.*;
import static engine.config.EvaluationConfig.Phase.*;

/** Local pawn shelter, faded by the opponent's remaining attacking material. */
public final class PawnShieldAnalyzer {
    private PawnShieldAnalyzer() {}

    public static int score(Player player) {
        int square = player.getPlayerKing().getPiecePosition(), row = square / 8, file = square % 8;
        boolean white = player.getAlliance().isWhite();
        if (white ? row < 6 : row > 1) return 0;
        int friendlyFiles = 0, enemyFiles = 0, phase = 0;
        boolean major = false;
        for (Piece piece : player.getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.PAWN) friendlyFiles |= 1 << (piece.getPiecePosition() % 8);
        }
        for (Piece piece : player.getOpponent().getActivePieces()) {
            switch (piece.getPieceType()) {
                case PAWN -> enemyFiles |= 1 << (piece.getPiecePosition() % 8);
                case KNIGHT, BISHOP -> phase += MINOR;
                case ROOK -> { phase += ROOK; major = true; }
                case QUEEN -> { phase += QUEEN; major = true; }
                default -> {}
            }
        }
        if (phase == 0) return 0;
        Board board = player.getCurrentBoard();
        int direction = player.getAlliance().getDirection(), shelter = 0;
        for (int column = Math.max(0, file - 1); column <= Math.min(7, file + 1); column++) {
            Piece near = board.getPiece((row + direction) * 8 + column);
            Piece advanced = board.getPiece((row + 2 * direction) * 8 + column);
            if (friendlyPawn(near, player)) shelter += NEAR_PAWN_BONUS;
            else if (near == null && friendlyPawn(advanced, player)) shelter += ADVANCED_PAWN_BONUS;
            else shelter += MISSING_PAWN_PENALTY;
            if (major && (friendlyFiles & (1 << column)) == 0) {
                shelter += SEMI_OPEN_FILE_PENALTY;
                if ((enemyFiles & (1 << column)) == 0) shelter += OPEN_FILE_PENALTY;
            }
        }
        return shelter * Math.min(SIDE_FULL, phase) / SIDE_FULL;
    }

    private static boolean friendlyPawn(Piece piece, Player player) {
        return piece != null && piece.getPieceType() == Piece.PieceType.PAWN
                && piece.getPieceAlliance() == player.getAlliance();
    }
}
