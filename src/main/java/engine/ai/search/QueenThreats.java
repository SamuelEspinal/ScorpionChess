package engine.ai.search;

import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;

/** Conservative extension trigger; legal move validation remains authoritative. */
final class QueenThreats {
    private QueenThreats() {}

    static boolean pawnThreat(Move move) {
        if (!QuietMoveOrdering.isQuiet(move) || move.getMovedPiece().getPieceType() != Piece.PieceType.PAWN) return false;
        int target = move.getDestinationCoordinate(), row = target / 8 + move.getMovedPiece().getPieceAlliance().getDirection();
        for (int dc = -1; dc <= 1; dc += 2) {
            int column = target % 8 + dc;
            if (row < 0 || row > 7 || column < 0 || column > 7) continue;
            Piece piece = move.getBoard().getPiece(row * 8 + column);
            if (piece != null && piece.getPieceAlliance() != move.getMovedPiece().getPieceAlliance()
                    && piece.getPieceType() == Piece.PieceType.QUEEN) return true;
        }
        return false;
    }

    static int context(Board board) {
        int context = 0;
        for (int ply = 0; ply < engine.config.SearchPolicyConfig.THREAT_CONTEXT_PLIES; ply++) {
            Move previous = board.getTransitionMove();
            if (previous == Move.MoveFactory.getNullMove()) break;
            if (pawnThreat(previous)) context |= 1 << ply;
            board = previous.getBoard();
        }
        return context;
    }

    static int priority(Move move, boolean queenThreat) {
        if (QuietMoveOrdering.isQuiet(move) && CheckingMoves.mightGiveCheck(move)) return 2;
        return queenThreat && move.getMovedPiece().getPieceType() == Piece.PieceType.QUEEN ? 1 : 0;
    }

    static boolean newAttack(Board board) {
        Move previous = board.getTransitionMove();
        if (previous == Move.MoveFactory.getNullMove()) return false;
        Piece attacker = board.getPiece(previous.getDestinationCoordinate());
        if (attacker == null || attacker.getPieceValue() >= Piece.PieceType.QUEEN.getPieceValue()) return false;
        for (Move candidate : board.currentPlayer().getOpponent().getLegalMoves()) {
            if (candidate.getCurrentCoordinate() == previous.getDestinationCoordinate() && candidate.isAttack()
                    && candidate.getAttackedPiece().getPieceType() == Piece.PieceType.QUEEN) return true;
        }
        return false;
    }
}
