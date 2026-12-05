package engine.board;

import engine.pieces.Piece;

/** Position identity excludes clocks and irrelevant piece move-history flags. */
public final class PositionKey {
    private PositionKey() {}

    public static String placement(Board board) {
        StringBuilder text = new StringBuilder();
        for (int rank = 0; rank < 8; rank++) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                Piece piece = board.getPiece(rank * 8 + file);
                if (piece == null) { empty++; continue; }
                if (empty > 0) { text.append(empty); empty = 0; }
                String symbol = piece.toString();
                text.append(piece.getPieceAlliance().isWhite() ? symbol : symbol.toLowerCase(java.util.Locale.ROOT));
            }
            if (empty > 0) text.append(empty);
            if (rank < 7) text.append('/');
        }
        return text.toString();
    }

    public static String enPassantTarget(Board board) {
        Piece pawn = board.getEnPassantPawn();
        return pawn == null ? "-" : BoardUtils.INSTANCE.getPositionAtCoordinate(
                pawn.getPiecePosition() + (pawn.getPieceAlliance().isWhite() ? 8 : -8));
    }

    public static String of(Board board) {
        boolean legalEnPassant = board.getEnPassantPawn() != null
                && board.currentPlayer().getLegalMoves().stream()
                .filter(m -> m instanceof Move.PawnEnPassantAttack)
                .anyMatch(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone());
        return placement(board) + " " + (board.currentPlayer().getAlliance().isWhite() ? "w" : "b")
                + " " + board.getCastlingRights() + " " + (legalEnPassant ? enPassantTarget(board) : "-");
    }

    public static int occurrences(Board board) {
        int count = 1;
        String key = of(board);
        Board cursor = board;
        for (int i = 0; i < board.getHalfMoveClock(); i++) {
            Move previous = cursor.getTransitionMove();
            if (previous == Move.MoveFactory.getNullMove()) break;
            cursor = previous.getBoard();
            if (of(cursor).equals(key)) count++;
        }
        return count;
    }
}
