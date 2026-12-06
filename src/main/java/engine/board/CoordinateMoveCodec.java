package engine.board;

import engine.pieces.Piece;
import java.util.Locale;

/** Long algebraic coordinates, including explicit promotion identity. Decoding never commits a move. */
public final class CoordinateMoveCodec {
    private CoordinateMoveCodec() {}
    public static String encode(Move move) {
        if (move == Move.MoveFactory.getNullMove()) return "0000";
        return BoardUtils.INSTANCE.getPositionAtCoordinate(move.getCurrentCoordinate())
                + BoardUtils.INSTANCE.getPositionAtCoordinate(move.getDestinationCoordinate())
                + (move instanceof Move.PawnPromotion p ? p.getPromotionPieceType().toString().toLowerCase(Locale.ROOT) : "");
    }
    public static Move decode(Board board, String text) {
        if (!text.matches("[a-h][1-8][a-h][1-8][qrbn]?")) throw new IllegalArgumentException("Invalid coordinate move");
        Piece.PieceType promotion = text.length() == 4 ? Piece.PieceType.QUEEN : switch (text.charAt(4)) {
            case 'q' -> Piece.PieceType.QUEEN;
            case 'r' -> Piece.PieceType.ROOK;
            case 'b' -> Piece.PieceType.BISHOP;
            case 'n' -> Piece.PieceType.KNIGHT;
            default -> throw new IllegalArgumentException("Invalid promotion");
        };
        Move move = Move.MoveFactory.createMove(board, BoardUtils.INSTANCE.getCoordinateAtPosition(text.substring(0, 2)),
                BoardUtils.INSTANCE.getCoordinateAtPosition(text.substring(2, 4)), promotion);
        if (move == Move.MoveFactory.getNullMove() || (move instanceof Move.PawnPromotion) != (text.length() == 5)
                || (move.isAttack() && move.getAttackedPiece().getPieceType() == Piece.PieceType.KING)) {
            throw new IllegalArgumentException("Move is not a candidate or promotion identity is missing");
        }
        return move;
    }
}
