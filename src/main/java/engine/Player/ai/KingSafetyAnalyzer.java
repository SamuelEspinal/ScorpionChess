package engine.Player.ai;

import engine.Player.Player;
import engine.board.Board;
import engine.pieces.Piece;
import static engine.config.EvaluationConfig.KingPressure.*;

public final class KingSafetyAnalyzer {
    private static final KingSafetyAnalyzer INSTANCE = new KingSafetyAnalyzer();

    private KingSafetyAnalyzer() {}

    public static KingSafetyAnalyzer get() { return INSTANCE; }

    public int kingSafetyScore(final Player player) {
        final Board board = player.getCurrentBoard();
        final int kingSquare = player.getPlayerKing().getPiecePosition();
        final int kingRow = kingSquare / 8;
        final int kingColumn = kingSquare % 8;
        int pressure = 0;
        for (final Piece enemy : player.getOpponent().getActivePieces()) {
            final int weight = attackWeight(enemy);
            if (weight == 0) continue;
            for (int row = Math.max(0, kingRow - 1); row <= Math.min(7, kingRow + 1); row++) {
                for (int column = Math.max(0, kingColumn - 1); column <= Math.min(7, kingColumn + 1); column++) {
                    if (GeometricAttacks.attacksSquare(board, enemy, row, column)) pressure += weight;
                }
            }
        }
        return -Math.min(MAX_PENALTY, pressure * MULTIPLIER);
    }

    private static int attackWeight(final Piece piece) {
        return switch (piece.getPieceType()) {
            case PAWN -> PAWN;
            case KNIGHT -> KNIGHT;
            case BISHOP -> BISHOP;
            case ROOK -> ROOK;
            case QUEEN -> QUEEN;
            case KING -> 0;
        };
    }

}
