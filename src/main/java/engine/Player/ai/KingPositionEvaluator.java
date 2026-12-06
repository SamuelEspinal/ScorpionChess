package engine.Player.ai;

import engine.board.Board;
import engine.pieces.Piece;

/** Blends king shelter and activity using remaining non-pawn material. */
public final class KingPositionEvaluator {
    private static final int FULL_PHASE = 24;
    // White orientation, a8 through h1. Black is reflected vertically.
    private static final int[] MIDDLEGAME = {
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -20,-30,-30,-40,-40,-30,-30,-20,
            -10,-20,-20,-20,-20,-20,-20,-10,
             20, 20,  0,  0,  0,  0, 20, 20,
             20, 30, 10,  0,  0, 10, 30, 20
    };

    private KingPositionEvaluator() {}

    public static int phase(Board board) {
        int phase = 0;
        for (Piece piece : board.getAllPieces()) {
            phase += switch (piece.getPieceType()) {
                case KNIGHT, BISHOP -> 1;
                case ROOK -> 2;
                case QUEEN -> 4;
                default -> 0;
            };
        }
        return Math.min(FULL_PHASE, phase);
    }

    public static int bonus(Board board, Piece king) {
        if (king.getPieceType() != Piece.PieceType.KING) {
            throw new IllegalArgumentException("Expected a king");
        }
        int square = king.getPiecePosition();
        int oriented = king.getPieceAlliance().isWhite() ? square : square ^ 56;
        int phase = phase(board);
        return (MIDDLEGAME[oriented] * phase + king.locationBonus() * (FULL_PHASE - phase)) / FULL_PHASE;
    }
}
