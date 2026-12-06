package engine.Player.ai;

import engine.board.*;
import engine.pieces.Piece;
import static engine.config.SearchPolicyConfig.*;

/** Conservative eligibility and detached hypothetical snapshots. No legal game history is mutated. */
final class SelectiveSearchPolicy {
    private SelectiveSearchPolicy() {}
    static boolean nullEligible(Board board, int depth, int ply, int alpha, int beta) {
        if (ply == 0 || depth < NULL_MIN_DEPTH || beta - alpha != 1 || board.currentPlayer().isInCheck()
                || board.getEnPassantPawn() != null || board.getHalfMoveClock() + depth >= NULL_MAX_HALFMOVE_HORIZON
                || Math.abs(alpha) >= engine.config.EvaluationConfig.MATE_SCORE
                || Math.abs(beta) >= engine.config.EvaluationConfig.MATE_SCORE) return false;
        // Exclude pawn/minor-only and sparse-material endings; still not a general zugzwang solver.
        for (var player : java.util.List.of(board.whitePlayer(), board.blackPlayer())) {
            int count = 0, material = 0;
            for (Piece piece : player.getActivePieces()) {
                if (piece.getPieceType() == Piece.PieceType.KING || piece.getPieceType() == Piece.PieceType.PAWN) continue;
                count++;
                material += piece.getPieceValue();
            }
            if (count < NULL_MIN_NONPAWN_PIECES || material < NULL_MIN_NONPAWN_MATERIAL) return false;
        }
        return PositionKey.occurrences(board) == 1;
    }

    static Board nullSnapshot(Board board) {
        // Internal search domain: clear EP and detach repetition/clock history. Never expose as a played move.
        Board.Builder builder = new Board.Builder().setMoveMaker(board.currentPlayer().getOpponent().getAlliance())
                .setClocks(0, board.getFullMoveNumber());
        board.getAllPieces().forEach(builder::setPiece);
        return builder.build();
    }

    static boolean reduce(Board board, Move move, Board child, int depth, int ply, int legalIndex, int alpha, int beta) {
        return ply > 0 && depth >= LMR_MIN_DEPTH && legalIndex >= LMR_FIRST_REDUCED_MOVE && beta - alpha == 1
                && !board.currentPlayer().isInCheck() && !child.currentPlayer().isInCheck()
                && QuietMoveOrdering.isQuiet(move) && !move.isCastlingMove()
                && move.getMovedPiece().getPieceType() != Piece.PieceType.PAWN
                && move.getMovedPiece().getPieceType() != Piece.PieceType.KING;
    }
}
