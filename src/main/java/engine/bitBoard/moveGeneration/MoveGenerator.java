package engine.bitBoard.moveGeneration;

import engine.bitBoard.bitBoard;
import engine.bitBoard.bitMove;
import engine.bitBoard.bitPiece;
import engine.bitBoard.moveGeneration.bitBoardsUtil.BitBoardUtility;
import engine.bitBoard.moveGeneration.magics.Magic;
import java.util.ArrayList;
import java.util.List;

/** Experimental legal generator: simple pseudo moves followed by exact king-safety filtering. */
public final class MoveGenerator {
    public static final int MaxMoves = 218;
    public enum PromotionMode { All, QueenOnly, QueenAndKnight }
    public PromotionMode promotionsToGenerate = PromotionMode.All;

    public bitMove[] GenerateMoves(bitBoard board, boolean capturesOnly) {
        List<bitMove> moves = legalMoves(board, capturesOnly);
        return moves.toArray(bitMove[]::new);
    }
    public int GenerateMoves(bitBoard board, bitMove[] output, boolean capturesOnly) {
        List<bitMove> moves = legalMoves(board, capturesOnly);
        if (output.length < moves.size()) throw new IllegalArgumentException("Move buffer too small");
        for (int i = 0; i < moves.size(); i++) output[i] = moves.get(i);
        return moves.size();
    }
    public List<bitMove> legalMoves(bitBoard board, boolean capturesOnly) {
        List<bitMove> candidates = new ArrayList<>(), legal = new ArrayList<>();
        boolean white = board.isWhiteToMove;
        int colour = white ? bitPiece.WHITE : bitPiece.BLACK;
        long friendly = board.colourBitboards[white ? 0 : 1];
        long enemyKing = board.pieceBitboards[bitPiece.makePiece(bitPiece.KING, !white)];
        boolean evasions = board.isInCheck();
        for (int from = 0; from < 64; from++) {
            int piece = board.square[from];
            if (!bitPiece.isColor(piece, colour)) continue;
            int type = bitPiece.pieceType(piece);
            if (type == bitPiece.PAWN) {
                pawns(board, candidates, from, white, capturesOnly && !evasions);
                continue;
            }
            long targets = switch (type) {
                case bitPiece.KNIGHT -> BitBoardUtility.KNIGHT_ATTACKS[from];
                case bitPiece.BISHOP -> Magic.getBishopAttacks(from, board.allPiecesBitboard);
                case bitPiece.ROOK -> Magic.getRookAttacks(from, board.allPiecesBitboard);
                case bitPiece.QUEEN -> Magic.getBishopAttacks(from, board.allPiecesBitboard) | Magic.getRookAttacks(from, board.allPiecesBitboard);
                case bitPiece.KING -> BitBoardUtility.KING_MOVES[from];
                default -> 0;
            };
            targets &= ~friendly & ~enemyKing;
            if (capturesOnly && !evasions) targets &= board.colourBitboards[white ? 1 : 0];
            while (targets != 0) {
                int to = Long.numberOfTrailingZeros(targets);
                targets &= targets - 1;
                candidates.add(new bitMove(from, to));
            }
            if (type == bitPiece.KING && !capturesOnly && !evasions) castles(board, candidates, from, white);
        }
        for (bitMove move : candidates) if (leavesKingSafe(board, move)) legal.add(move);
        return List.copyOf(legal);
    }

    /** King safety for a generated pseudo-legal candidate; does not validate movement or castling rights. */
    public static boolean leavesKingSafe(bitBoard board, bitMove move) {
        int from = move.getStartSquare(), to = move.getTargetSquare();
        boolean white = board.isWhiteToMove;
        long fromBit = 1L << from, toBit = 1L << to;
        long captured = board.colourBitboards[white ? 1 : 0] & toBit;
        if (move.getMoveFlag() == bitMove.EnPassantCaptureFlag) captured |= 1L << (to + (white ? -8 : 8));
        long occupancy = (board.allPiecesBitboard & ~fromBit & ~captured) | toBit;
        if (move.getMoveFlag() == bitMove.CastleFlag) {
            int rookFrom = to > from ? to + 1 : to - 2, rookTo = to > from ? to - 1 : to + 1;
            occupancy = (occupancy & ~(1L << rookFrom)) | (1L << rookTo);
        }
        int king = bitPiece.pieceType(board.square[from]) == bitPiece.KING ? to : board.kingSquare[white ? 0 : 1];
        return !attacked(board, king, !white, occupancy, captured);
    }

    private void pawns(bitBoard b, List<bitMove> moves, int from, boolean white, boolean capturesOnly) {
        int step = white ? 8 : -8, rank = from / 8, next = from + step;
        if (next < 0 || next >= 64) return;
        if (b.square[next] == 0) {
            if (!capturesOnly || next / 8 == (white ? 7 : 0)) pawnMove(moves, from, next, white);
            int twice = from + 2 * step;
            if (!capturesOnly && rank == (white ? 1 : 6) && b.square[twice] == 0) moves.add(new bitMove(from, twice, bitMove.PawnTwoUpFlag));
        }
        for (int df : new int[]{-1, 1}) {
            int file = from % 8 + df, to = next + df;
            if (file < 0 || file > 7) continue;
            int target = b.square[to];
            if (target != 0 && bitPiece.isWhite(target) != white && bitPiece.pieceType(target) != bitPiece.KING) pawnMove(moves, from, to, white);
            else if (target == 0 && rank == (white ? 4 : 3) && b.currentGameState.enPassantFile == file + 1
                    && b.square[to - step] == bitPiece.makePiece(bitPiece.PAWN, !white)) moves.add(new bitMove(from, to, bitMove.EnPassantCaptureFlag));
        }
    }
    private void pawnMove(List<bitMove> moves, int from, int to, boolean white) {
        if (to / 8 != (white ? 7 : 0)) { moves.add(new bitMove(from, to)); return; }
        moves.add(new bitMove(from, to, bitMove.PromoteToQueenFlag));
        if (promotionsToGenerate != PromotionMode.QueenOnly) moves.add(new bitMove(from, to, bitMove.PromoteToKnightFlag));
        if (promotionsToGenerate == PromotionMode.All) {
            moves.add(new bitMove(from, to, bitMove.PromoteToRookFlag));
            moves.add(new bitMove(from, to, bitMove.PromoteToBishopFlag));
        }
    }
    private static void castles(bitBoard b, List<bitMove> moves, int from, boolean white) {
        int home = white ? 4 : 60, rook = bitPiece.makePiece(bitPiece.ROOK, white);
        if (from != home || isSquareAttacked(b, from, !white)) return;
        long withoutKing = b.allPiecesBitboard & ~(1L << from);
        if (b.currentGameState.hasKingsideCastleRight(white) && b.square[home + 3] == rook
                && b.square[home + 1] == 0 && b.square[home + 2] == 0
                && !attacked(b, home + 1, !white, withoutKing)) moves.add(new bitMove(from, home + 2, bitMove.CastleFlag));
        if (b.currentGameState.hasQueensideCastleRight(white) && b.square[home - 4] == rook
                && b.square[home - 1] == 0 && b.square[home - 2] == 0 && b.square[home - 3] == 0
                && !attacked(b, home - 1, !white, withoutKing)) moves.add(new bitMove(from, home - 2, bitMove.CastleFlag));
    }
    public static boolean isSquareAttacked(bitBoard board, int square, boolean byWhite) {
        return attacked(board, square, byWhite, board.allPiecesBitboard);
    }
    private static boolean attacked(bitBoard b, int square, boolean white, long occupancy) {
        return attacked(b, square, white, occupancy, 0);
    }
    private static boolean attacked(bitBoard b, int square, boolean white, long occupancy, long captured) {
        int colour = white ? bitPiece.WHITE : bitPiece.BLACK;
        long available = ~captured;
        long pawns = b.pieceBitboards[bitPiece.PAWN | colour] & available;
        if ((BitBoardUtility.pawnAttacks(pawns, white) & (1L << square)) != 0) return true;
        if ((BitBoardUtility.KNIGHT_ATTACKS[square] & b.pieceBitboards[bitPiece.KNIGHT | colour] & available) != 0) return true;
        if ((BitBoardUtility.KING_MOVES[square] & b.pieceBitboards[bitPiece.KING | colour] & available) != 0) return true;
        if ((Magic.getRookAttacks(square, occupancy) & (b.pieceBitboards[bitPiece.ROOK | colour] | b.pieceBitboards[bitPiece.QUEEN | colour]) & available) != 0) return true;
        return (Magic.getBishopAttacks(square, occupancy) & (b.pieceBitboards[bitPiece.BISHOP | colour] | b.pieceBitboards[bitPiece.QUEEN | colour]) & available) != 0;
    }
}
