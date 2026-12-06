package engine.player;

import java.util.*;

import engine.Alliance;
import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.Move;
import engine.board.Move.KingSideCastleMove;
import engine.board.Move.QueenSideCastleMove;
import engine.pieces.Piece;
import engine.pieces.Rook;

import static engine.pieces.Piece.PieceType.ROOK;

public class WhitePlayer extends Player{

    public WhitePlayer(final Board board, 
                       final Collection<Move> whiteStandardLegalMoves,
                       final Collection<Move> blackStandardLegalMoves) {
        super(board, whiteStandardLegalMoves, blackStandardLegalMoves);
    }

    @Override
    protected Collection<Move> calculateKingCastles(final Collection<Move> playerLegals,
                                                    final Collection<Move> opponentLegals) {
        if (!hasCastleOpportunities()
                || !this.playerKing.isFirstMove()
                || this.playerKing.getPiecePosition() != 60) {
            return Collections.emptyList();
        }

        final List<Move> kingCastles = new ArrayList<>();

        // Kingside castling
        if (this.playerKing.isKingSideCastleCapable()
                && this.board.getPiece(61) == null
                && this.board.getPiece(62) == null) {
            final Piece kingSideRook = this.board.getPiece(63);
            if (kingSideRook != null
                    && kingSideRook.getPieceAlliance() == getAlliance()
                    && kingSideRook.isFirstMove()
                    && kingSideRook.getPieceType() == ROOK
                    && Player.calculateAttacksOnTile(61, opponentLegals).isEmpty()
                    && Player.calculateAttacksOnTile(62, opponentLegals).isEmpty()
                    && !BoardUtils.isKingPawnTrap(this.board, this.playerKing, 52)) {
                kingCastles.add(new KingSideCastleMove(
                        this.board, this.playerKing, 62,
                        (Rook) kingSideRook, kingSideRook.getPiecePosition(), 61));
            }
        }

        // Queenside castling
        if (this.playerKing.isQueenSideCastleCapable()
                && this.board.getPiece(59) == null
                && this.board.getPiece(58) == null
                && this.board.getPiece(57) == null) {
            final Piece queenSideRook = this.board.getPiece(56);
            if (queenSideRook != null
                    && queenSideRook.getPieceAlliance() == getAlliance()
                    && queenSideRook.isFirstMove()
                    && queenSideRook.getPieceType() == ROOK
                    && Player.calculateAttacksOnTile(59, opponentLegals).isEmpty()
                    && Player.calculateAttacksOnTile(58, opponentLegals).isEmpty()
                    && !BoardUtils.isKingPawnTrap(this.board, this.playerKing, 52)) {
                kingCastles.add(new QueenSideCastleMove(
                        this.board, this.playerKing, 58,
                        (Rook) queenSideRook, queenSideRook.getPiecePosition(), 59));
            }
        }

        return Collections.unmodifiableList(kingCastles);
    }

    @Override
    public Collection<Piece> getActivePieces() {
       return this.board.getWhitePieces();
    }

    @Override
    public Alliance getAlliance() {
       return Alliance.WHITE;
    }

    @Override
    public Player getOpponent() {
        return this.board.blackPlayer();
    }

}
