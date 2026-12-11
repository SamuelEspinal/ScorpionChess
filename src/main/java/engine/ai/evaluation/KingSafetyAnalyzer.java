package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.KingPressure.*;

public final class KingSafetyAnalyzer {
    private static final KingSafetyAnalyzer INSTANCE = new KingSafetyAnalyzer();

    private KingSafetyAnalyzer() {}

    public static KingSafetyAnalyzer get() { return INSTANCE; }

    public int kingSafetyScore(final Side player) {
        final PositionView board = player.getCurrentBoard();
        final int kingSquare = player.getPlayerKing().getPiecePosition();
        final int kingRow = kingSquare / 8;
        final int kingColumn = kingSquare % 8;
        int pressure = 0;
        for (final Unit enemy : player.getOpponent().getActivePieces()) {
            final int weight = attackWeight(enemy);
            if (weight == 0) continue;
            for (int row = Math.max(0, kingRow - 1); row <= Math.min(7, kingRow + 1); row++) {
                for (int column = Math.max(0, kingColumn - 1); column <= Math.min(7, kingColumn + 1); column++) {
                    if (GeometricAttacks.attacksSquare(board, enemy, row, column)) pressure += weight;
                }
            }
        }
        int raw = Math.min(MAX_PENALTY, pressure * MULTIPLIER);
        if (raw == 0) return 0;
        return -Math.min(MAX_PENALTY, Math.max(MIN_PRESSURE_PENALTY, raw * materialPercent(player) / 100));
    }

    static int materialPercent(Side player) {
        int phase = 0;
        for (Unit enemy : player.getOpponent().getActivePieces()) {
            phase += switch (enemy.getPieceType()) {
                case KNIGHT, BISHOP -> engine.config.EvaluationConfig.Phase.MINOR;
                case ROOK -> engine.config.EvaluationConfig.Phase.ROOK;
                case QUEEN -> engine.config.EvaluationConfig.Phase.QUEEN;
                default -> 0;
            };
        }
        int percent = Math.max(MIN_MATERIAL_PERCENT, Math.min(100, phase * 100 / engine.config.EvaluationConfig.Phase.SIDE_FULL));
        return player.isInCheck() ? Math.max(percent, IN_CHECK_MIN_PERCENT) : percent;
    }

    private static int attackWeight(final Unit piece) {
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
