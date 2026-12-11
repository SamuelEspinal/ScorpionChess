package engine.ai.search;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;
import engine.ai.search.MutablePosition.UnitData;

import engine.pieces.Piece;

/** Allocation-free checking-candidate filter; makeMove still validates legality and the resulting check. */
final class MutableChecks {
    private MutableChecks() {}

    // Target queen-led checking nets with supporting material; preserve sparse-ending search budgets.
    static boolean allowsEvasionChecks(Node board) { return board.evasionChecks; }

    static boolean hasFewEvasions(Node board, Runnable checkpoint) {
        if (!board.currentPlayer().isInCheck()) throw new IllegalArgumentException("A checked position is required");
        ExchangePosition position = new ExchangePosition(board, checkpoint);
        int replies = 0;
        for (Step move : board.currentPlayer().getLegalMoves()) {
            if (position.isLegal(move) && ++replies > engine.config.SearchPolicyConfig.KING_EVASION_MAX_REPLIES) return false;
        }
        return true;
    }

    static boolean mightGiveCheck(Step move) {
        if (move.isCastlingMove()) return true; // Both king and rook move; validate the uncommon candidate normally.
        Node board = move.getBoard();
        int king = board.currentPlayer().getOpponent().getPlayerKing().getPiecePosition();
        for (UnitData piece : board.currentPlayer().getActivePieces()) {
            int source = piece == move.getMovedPiece() ? move.getDestinationCoordinate() : piece.getPiecePosition();
            int dr = king / 8 - source / 8, dc = king % 8 - source % 8;
            boolean ray = switch (piece.getPieceType()) {
                case PAWN -> false;
                case KNIGHT -> false;
                case KING -> false;
                case BISHOP -> Math.abs(dr) == Math.abs(dc);
                case ROOK -> dr == 0 || dc == 0;
                case QUEEN -> dr == 0 || dc == 0 || Math.abs(dr) == Math.abs(dc);
            };
            if (piece.getPieceType() == Piece.PieceType.PAWN && dr == piece.getPieceAlliance().getDirection() && Math.abs(dc) == 1) return true;
            if (piece.getPieceType() == Piece.PieceType.KNIGHT && Math.abs(dr) * Math.abs(dc) == 2) return true;
            if (piece.getPieceType() == Piece.PieceType.KING && Math.max(Math.abs(dr), Math.abs(dc)) == 1) return true;
            if (!ray || (dr == 0 && dc == 0)) continue;
            int row = source / 8 + Integer.signum(dr), column = source % 8 + Integer.signum(dc);
            boolean clear = true;
            while (row != king / 8 || column != king % 8) {
                int square = row * 8 + column;
                if (square == move.getDestinationCoordinate() || (square != move.getCurrentCoordinate() && board.getPiece(square) != null)) {
                    clear = false;
                    break;
                }
                row += Integer.signum(dr);
                column += Integer.signum(dc);
            }
            if (clear) return true;
        }
        return false;
    }
}
