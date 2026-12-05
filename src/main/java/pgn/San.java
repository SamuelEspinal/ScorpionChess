package pgn;

import engine.Player.MoveTransition;
import engine.board.*;
import engine.pieces.Piece;
import java.util.List;

/** SAN is derived from legal moves, not the GUI's display strings. */
public final class San {
    private San() {}

    public static String format(Board board, Move move) {
        MoveTransition transition = board.currentPlayer().makeMove(move);
        if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException("Cannot format an illegal move");
        StringBuilder text = new StringBuilder();
        String from = BoardUtils.INSTANCE.getPositionAtCoordinate(move.getCurrentCoordinate());
        String to = BoardUtils.INSTANCE.getPositionAtCoordinate(move.getDestinationCoordinate());
        if (move.isCastlingMove()) {
            text.append(move.getDestinationCoordinate() > move.getCurrentCoordinate() ? "O-O" : "O-O-O");
        } else {
            if (move.getMovedPiece().getPieceType() == Piece.PieceType.PAWN) {
                if (move.isAttack()) text.append(from.charAt(0));
            } else {
                text.append(move.getMovedPiece().getPieceType());
                List<Move> others = board.currentPlayer().getLegalMoves().stream()
                        .filter(m -> m.getCurrentCoordinate() != move.getCurrentCoordinate()
                                && m.getDestinationCoordinate() == move.getDestinationCoordinate()
                                && m.getMovedPiece().getPieceType() == move.getMovedPiece().getPieceType())
                        .filter(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone()).toList();
                if (!others.isEmpty()) {
                    boolean sameFile = others.stream().anyMatch(m -> m.getCurrentCoordinate() % 8 == move.getCurrentCoordinate() % 8);
                    boolean sameRank = others.stream().anyMatch(m -> m.getCurrentCoordinate() / 8 == move.getCurrentCoordinate() / 8);
                    if (!sameFile) text.append(from.charAt(0));
                    else if (!sameRank) text.append(from.charAt(1));
                    else text.append(from);
                }
            }
            if (move.isAttack()) text.append('x');
            text.append(to);
            if (move instanceof Move.PawnPromotion promotion) text.append('=').append(promotion.getPromotionPieceType());
        }
        Board after = transition.getToBoard();
        if (after.currentPlayer().isInCheckMate()) text.append('#');
        else if (after.currentPlayer().isInCheck()) text.append('+');
        return text.toString();
    }

    public static Move parse(Board board, String token) {
        if (token == null) throw new IllegalArgumentException("Missing SAN move");
        String wanted = token.replaceFirst("[!?]+$", "").replace('0', 'O');
        Move found = null;
        boolean explicitCheck = wanted.endsWith("+") || wanted.endsWith("#");
        for (Move move : board.currentPlayer().getLegalMoves()) {
            if (!board.currentPlayer().makeMove(move).getMoveStatus().isDone()) continue;
            String canonical = format(board, move);
            if (canonical.equals(wanted) || !explicitCheck && canonical.replaceFirst("[+#]$", "").equals(wanted)) {
                if (found != null) throw new IllegalArgumentException("Ambiguous SAN: " + token);
                found = move;
            }
        }
        if (found == null) throw new IllegalArgumentException("Illegal or malformed SAN: " + token);
        return found;
    }
}
