package engine.position;

import engine.Alliance;
import engine.pieces.Piece;
import java.util.Collection;

/** Read-only evaluation access. Search implementations may be valid only at their active ply. */
public interface PositionView {
    Unit getPiece(int square);
    Collection<? extends Unit> getWhitePieces();
    Collection<? extends Unit> getBlackPieces();
    Side whitePlayer();
    Side blackPlayer();
    Side currentPlayer();
    Unit getEnPassantPawn();

    interface Unit {
        Piece.PieceType getPieceType();
        Alliance getPieceAlliance();
        int getPiecePosition();
        int getPieceValue();
        int locationBonus();
        boolean isFirstMove();
    }
    interface Side {
        PositionView getCurrentBoard();
        Alliance getAlliance();
        Collection<? extends Unit> getActivePieces();
        Collection<? extends Candidate> getLegalMoves();
        Unit getPlayerKing();
        Side getOpponent();
        boolean isInCheck();
    }
    interface Candidate {
        PositionView getBoard();
        Unit getMovedPiece();
        Unit getAttackedPiece();
        int getCurrentCoordinate();
        int getDestinationCoordinate();
        boolean isAttack();
        boolean isCastlingMove();
        default boolean isEnPassant() { return false; }
        default Piece.PieceType getPromotionPieceType() { return null; }
    }
}
