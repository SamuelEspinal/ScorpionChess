package engine.Player.ai;

import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

/** Per-search ordering hints; never changes evaluation or move legality. */
final class QuietMoveOrdering {
    static final int MAX_HISTORY = 16_384;
    private final KillerMove[][] killers = new KillerMove[64][2];
    private final int[][][] history = new int[2][64][64];
    private final boolean historyEnabled;

    QuietMoveOrdering(boolean historyEnabled) { this.historyEnabled = historyEnabled; }

    private record KillerMove(int from, int to, Alliance side, Piece.PieceType pieceType) {
        static KillerMove of(Move move) {
            return new KillerMove(move.getCurrentCoordinate(), move.getDestinationCoordinate(),
                    move.getMovedPiece().getPieceAlliance(), move.getMovedPiece().getPieceType());
        }

        boolean matches(Move move) {
            return from == move.getCurrentCoordinate() && to == move.getDestinationCoordinate()
                    && side == move.getMovedPiece().getPieceAlliance()
                    && pieceType == move.getMovedPiece().getPieceType();
        }
    }

    static boolean isQuiet(Move move) {
        return !move.isAttack() && !(move instanceof Move.PawnPromotion);
    }

    void recordCutoff(Move move, int depth, int ply) {
        if (depth < 1 || depth > 64 || ply < 0 || ply >= killers.length) {
            throw new IllegalArgumentException("Depth must be 1–64 and ply 0–63");
        }
        if (!isQuiet(move)) return;
        KillerMove newest = killers[ply][0];
        if (newest == null || !newest.matches(move)) {
            killers[ply][1] = newest;
            killers[ply][0] = KillerMove.of(move);
        }
        if (!historyEnabled) return;
        int side = move.getMovedPiece().getPieceAlliance().isWhite() ? 0 : 1;
        int from = move.getCurrentCoordinate(), to = move.getDestinationCoordinate();
        int bonus = Math.min(256, depth * depth), current = history[side][from][to];
        history[side][from][to] = current + bonus - current * bonus / MAX_HISTORY;
    }

    int historyPriority(Move move) {
        if (!isQuiet(move)) return 0;
        int side = move.getMovedPiece().getPieceAlliance().isWhite() ? 0 : 1;
        return history[side][move.getCurrentCoordinate()][move.getDestinationCoordinate()];
    }

    int killerPriority(Move move, int ply) {
        if (!isQuiet(move) || ply < 0 || ply >= killers.length) return 0;
        KillerMove first = killers[ply][0], second = killers[ply][1];
        if (first != null && first.matches(move)) return 2;
        if (second != null && second.matches(move)) return 1;
        return 0;
    }

    int priority(Move move, int ply) {
        // One killer rank outweighs even a fully saturated history score.
        return killerPriority(move, ply) * (MAX_HISTORY + 1) + historyPriority(move);
    }

    List<Move> ordered(Board board, Move preferred, int ply, ToIntFunction<Move> tacticalPriority) {
        return ordered(board, preferred, ply, tacticalPriority, move -> 0);
    }

    List<Move> ordered(Board board, Move preferred, int ply, ToIntFunction<Move> tacticalPriority,
                       ToIntFunction<Move> exchangeScore) {
        return board.currentPlayer().getLegalMoves().stream()
                .sorted(Comparator.comparingInt((Move move) -> category(move, preferred, exchangeScore))
                        .thenComparingInt(move -> isQuiet(move) ? priority(move, ply) : exchangeScore.applyAsInt(move))
                        .thenComparingInt(move -> isQuiet(move) ? 0 : tacticalPriority.applyAsInt(move))
                        .reversed()).toList();
    }

    private static int category(Move move, Move preferred, ToIntFunction<Move> exchangeScore) {
        if (move.equals(preferred)) return 4;
        if (isQuiet(move)) return 2;
        return exchangeScore.applyAsInt(move) >= 0 ? 3 : 1;
    }
}
