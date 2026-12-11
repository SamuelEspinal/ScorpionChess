package engine.ai.evaluation;

import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import engine.config.EvaluationConfig;
import static engine.config.EvaluationConfig.Phase.*;

/** Blends king shelter and activity using remaining non-pawn material. */
public final class KingPositionEvaluator {

    private KingPositionEvaluator() {}

    public static int phase(PositionView board) {
        return Math.min(FULL, phase(board.getWhitePieces()) + phase(board.getBlackPieces()));
    }

    private static int phase(Iterable<? extends Unit> pieces) {
        int phase = 0;
        for (Unit piece : pieces) {
            phase += switch (piece.getPieceType()) {
                case KNIGHT, BISHOP -> MINOR;
                case ROOK -> ROOK;
                case QUEEN -> QUEEN;
                default -> 0;
            };
        }
        return phase;
    }

    public static int bonus(PositionView board, Unit king) {
        return bonus(king, phase(board));
    }

    static int bonus(Unit king, int phase) {
        if (king.getPieceType() != Piece.PieceType.KING) {
            throw new IllegalArgumentException("Expected a king");
        }
        int square = king.getPiecePosition();
        return (EvaluationConfig.kingMiddlegameSquare(king.getPieceAlliance().isWhite(), square) * phase + king.locationBonus() * (FULL - phase)) / FULL;
    }
}
