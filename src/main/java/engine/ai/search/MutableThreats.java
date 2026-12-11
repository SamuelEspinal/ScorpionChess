package engine.ai.search;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;
import engine.ai.search.MutablePosition.UnitData;

import engine.pieces.Piece;

/** Conservative extension trigger; legal move validation remains authoritative. */
final class MutableThreats {
    private MutableThreats() {}

    static boolean pawnThreat(Step move) { return move.pawnThreat; }
    static int context(Node board) { return board.threatContext; }

    static boolean newAttack(Node board) {
        Step previous = board.getTransitionMove();
        if (previous == null) return false;
        UnitData attacker = board.getPiece(previous.getDestinationCoordinate());
        if (attacker == null || attacker.getPieceValue() >= Piece.PieceType.QUEEN.getPieceValue()) return false;
        for (Step candidate : board.currentPlayer().getOpponent().getLegalMoves()) {
            if (candidate.getCurrentCoordinate() == previous.getDestinationCoordinate() && candidate.isAttack()
                    && candidate.getAttackedPiece().getPieceType() == Piece.PieceType.QUEEN) return true;
        }
        return false;
    }
}
