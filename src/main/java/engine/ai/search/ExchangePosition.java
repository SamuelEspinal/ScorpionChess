package engine.ai.search;

import engine.position.PositionView;
import engine.position.PositionView.Unit;
import engine.position.PositionView.Candidate;
import engine.pieces.Piece;

/** Private SEE workspace, not a playable position: no history, move generation, or application state. */
final class ExchangePosition {
    private static final Piece.PieceType[] TYPES = Piece.PieceType.values();
    private static final int PAWN = Piece.PieceType.PAWN.ordinal() + 1, KING = Piece.PieceType.KING.ordinal() + 1;
    private static final int QUEEN = Piece.PieceType.QUEEN.ordinal() + 1;
    private final int[] squares = new int[64];
    private final Runnable checkpoint;

    ExchangePosition(PositionView board, Runnable checkpoint) {
        this.checkpoint = checkpoint;
        load(board);
    }

    void reset(PositionView board) {
        java.util.Arrays.fill(squares, 0);
        load(board);
    }

    private void load(PositionView board) {
        for (Unit piece : board.getWhitePieces()) squares[piece.getPiecePosition()] = piece.getPieceType().ordinal() + 1;
        for (Unit piece : board.getBlackPieces()) squares[piece.getPiecePosition()] = -(piece.getPieceType().ordinal() + 1);
    }

    /** King safety for a generated non-castling candidate, restoring this local workspace exactly. */
    boolean isLegal(Candidate move) {
        checkpoint.run();
        int from = move.getCurrentCoordinate(), to = move.getDestinationCoordinate(), moving = squares[from], victim = squares[to];
        int ep = move.isEnPassant() ? move.getAttackedPiece().getPiecePosition() : -1;
        int epVictim = ep < 0 ? 0 : squares[ep];
        try {
            squares[from] = 0;
            if (ep >= 0) squares[ep] = 0;
            squares[to] = move.getPromotionPieceType() != null
                    ? Integer.signum(moving) * (move.getPromotionPieceType().ordinal() + 1) : moving;
            return safe(Integer.signum(moving));
        } finally {
            squares[from] = moving;
            squares[to] = victim;
            if (ep >= 0) squares[ep] = epVictim;
        }
    }

    Integer estimate(Candidate move) {
        checkpoint.run();
        int from = move.getCurrentCoordinate(), to = move.getDestinationCoordinate(), moving = squares[from];
        int side = Integer.signum(moving), gain = move.isAttack() ? move.getAttackedPiece().getPieceValue() : 0;
        int victim = squares[to], ep = move.isEnPassant() ? move.getAttackedPiece().getPiecePosition() : -1;
        int epVictim = ep < 0 ? 0 : squares[ep];
        int placed = move.getPromotionPieceType() != null ? side * (move.getPromotionPieceType().ordinal() + 1) : moving;
        gain += value(placed) - value(moving);
        try {
            squares[from] = 0;
            if (ep >= 0) squares[ep] = 0;
            squares[to] = placed;
            if (!safe(side)) return null;
            if (!move.isAttack() && move.getPromotionPieceType() == null) return 0;
            return gain - reply(to, -side);
        } finally {
            squares[from] = moving; squares[to] = victim;
            if (ep >= 0) squares[ep] = epVictim;
        }
    }

    private int reply(int target, int side) {
        checkpoint.run();
        int best = -1, bestValue = Integer.MAX_VALUE, bestPromotion = -1;
        int victim = squares[target];
        for (int source = 0; source < 64; source++) {
            int piece = squares[source];
            if (Integer.signum(piece) != side || source == target || !attacks(source, target)) continue;
            int promotion = Math.abs(piece) == PAWN && (target / 8 == 0 || target / 8 == 7) ? value(side * QUEEN) - value(piece) : 0;
            int cost = value(piece);
            if (cost > bestValue || (cost == bestValue && promotion <= bestPromotion)) continue;
            squares[source] = 0;
            squares[target] = promotion == 0 ? piece : side * QUEEN;
            boolean legal;
            try { legal = safe(side); }
            finally { squares[source] = piece; squares[target] = victim; }
            if (legal) { best = source; bestValue = cost; bestPromotion = promotion; }
        }
        if (best < 0) return 0;
        int piece = squares[best];
        squares[best] = 0;
        squares[target] = bestPromotion == 0 ? piece : side * QUEEN;
        try { return Math.max(0, value(victim) + bestPromotion - reply(target, -side)); }
        finally { squares[best] = piece; squares[target] = victim; }
    }

    private boolean safe(int side) {
        checkpoint.run();
        int king = -1;
        for (int square = 0; square < 64; square++) if (squares[square] == side * KING) { king = square; break; }
        if (king < 0) return false;
        for (int square = 0; square < 64; square++) {
            if (Integer.signum(squares[square]) == -side && attacks(square, king)) return false;
        }
        return true;
    }

    private boolean attacks(int source, int target) {
        int piece = squares[source], dr = target / 8 - source / 8, dc = target % 8 - source % 8;
        if (source == target) return false;
        boolean ray = switch (TYPES[Math.abs(piece) - 1]) {
            case PAWN -> false;
            case KNIGHT -> false;
            case KING -> false;
            case BISHOP -> Math.abs(dr) == Math.abs(dc);
            case ROOK -> dr == 0 || dc == 0;
            case QUEEN -> dr == 0 || dc == 0 || Math.abs(dr) == Math.abs(dc);
        };
        if (Math.abs(piece) == PAWN) return dr == -Integer.signum(piece) && Math.abs(dc) == 1;
        if (TYPES[Math.abs(piece) - 1] == Piece.PieceType.KNIGHT) return Math.abs(dr) * Math.abs(dc) == 2;
        if (Math.abs(piece) == KING) return Math.max(Math.abs(dr), Math.abs(dc)) == 1;
        if (!ray) return false;
        int row = source / 8 + Integer.signum(dr), column = source % 8 + Integer.signum(dc);
        while (row != target / 8 || column != target % 8) {
            if (squares[row * 8 + column] != 0) return false;
            row += Integer.signum(dr);
            column += Integer.signum(dc);
        }
        return true;
    }

    private static int value(int piece) { return piece == 0 ? 0 : TYPES[Math.abs(piece) - 1].getPieceValue(); }
}
