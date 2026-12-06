package engine.ai.search;

import engine.Alliance;
import engine.player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.function.Function;

/** Per-search ordering hints; never changes evaluation or move legality. */
final class QuietMoveOrdering {
    static final int MAX_HISTORY = 16_384;
    private final QuietHint[][] killers = new QuietHint[64][2];
    private final int[][][] history = new int[2][64][64];
    private final QuietHint[][][] counters = new QuietHint[2][Piece.PieceType.values().length][64];
    private final boolean historyEnabled, counterEnabled;

    QuietMoveOrdering(boolean historyEnabled) { this(historyEnabled, true); }
    QuietMoveOrdering(boolean historyEnabled, boolean counterEnabled) {
        this.historyEnabled = historyEnabled;
        this.counterEnabled = counterEnabled;
    }

    private record QuietHint(int from, int to, Alliance side, Piece.PieceType pieceType) {
        static QuietHint of(Move move) {
            return new QuietHint(move.getCurrentCoordinate(), move.getDestinationCoordinate(),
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
        recordCountermove(move);
        QuietHint newest = killers[ply][0];
        if (newest == null || !newest.matches(move)) {
            killers[ply][1] = newest;
            killers[ply][0] = QuietHint.of(move);
        }
        if (!historyEnabled) return;
        int side = move.getMovedPiece().getPieceAlliance().isWhite() ? 0 : 1;
        int from = move.getCurrentCoordinate(), to = move.getDestinationCoordinate();
        int bonus = Math.min(256, depth * depth), current = history[side][from][to];
        history[side][from][to] = current + bonus - current * bonus / MAX_HISTORY;
    }

    // Called only for validated quiet cutoffs by search. Descriptors retain no Board/Move snapshots.
    private void recordCountermove(Move move) {
        Board board = move.getBoard();
        Move previous = context(board);
        if (!counterEnabled || previous == null || board.currentPlayer().isInCheck()) return;
        counters[side(previous)][piece(previous).ordinal()][previous.getDestinationCoordinate()] = QuietHint.of(move);
    }

    Move counterMove(Board board, Function<Move, MoveTransition> validate) {
        if (!counterEnabled) return null;
        Move previous = context(board);
        if (previous == null) return null;
        QuietHint hint = counters[side(previous)][piece(previous).ordinal()][previous.getDestinationCoordinate()];
        if (hint == null) return null;
        Move rebound = Move.MoveFactory.createMove(board, hint.from(), hint.to());
        if (rebound == Move.MoveFactory.getNullMove() || !isQuiet(rebound) || !hint.matches(rebound)) return null;
        return validate.apply(rebound).getMoveStatus().isDone() ? rebound : null;
    }

    private static Move context(Board board) {
        Move previous = board.getTransitionMove();
        return previous == Move.MoveFactory.getNullMove() || previous.getMovedPiece() == null
                || previous.getMovedPiece().getPieceAlliance() == board.currentPlayer().getAlliance() ? null : previous;
    }

    private static int side(Move move) { return move.getMovedPiece().getPieceAlliance().isWhite() ? 0 : 1; }
    private static Piece.PieceType piece(Move move) {
        return move instanceof Move.PawnPromotion promotion ? promotion.getPromotionPieceType() : move.getMovedPiece().getPieceType();
    }

    int historyPriority(Move move) {
        if (!isQuiet(move)) return 0;
        int side = move.getMovedPiece().getPieceAlliance().isWhite() ? 0 : 1;
        return history[side][move.getCurrentCoordinate()][move.getDestinationCoordinate()];
    }

    int killerPriority(Move move, int ply) {
        if (!isQuiet(move) || ply < 0 || ply >= killers.length) return 0;
        QuietHint first = killers[ply][0], second = killers[ply][1];
        if (first != null && first.matches(move)) return 2;
        if (second != null && second.matches(move)) return 1;
        return 0;
    }

    int priority(Move move, int ply) {
        return priority(move, ply, null);
    }

    private int priority(Move move, int ply, Move counter) {
        // One killer rank outweighs a countermove plus even a fully saturated history score.
        return killerPriority(move, ply) * 2 * (MAX_HISTORY + 1)
                + (move.equals(counter) ? MAX_HISTORY + 1 : 0) + historyPriority(move);
    }

    List<Move> ordered(Board board, Move preferred, int ply, ToIntFunction<Move> tacticalPriority) {
        return ordered(board, preferred, ply, tacticalPriority, move -> 0);
    }

    List<Move> ordered(Board board, Move preferred, int ply, ToIntFunction<Move> tacticalPriority,
                       ToIntFunction<Move> exchangeScore) {
        return ordered(board, preferred, ply, tacticalPriority, exchangeScore, null);
    }

    List<Move> ordered(Board board, Move preferred, int ply, ToIntFunction<Move> tacticalPriority,
                       ToIntFunction<Move> exchangeScore, Move counter) {
        return board.currentPlayer().getLegalMoves().stream()
                .sorted(Comparator.comparingInt((Move move) -> category(move, preferred, exchangeScore))
                        .thenComparingInt(move -> isQuiet(move) ? priority(move, ply, counter) : exchangeScore.applyAsInt(move))
                        .thenComparingInt(move -> isQuiet(move) ? 0 : tacticalPriority.applyAsInt(move))
                        .reversed()).toList();
    }

    private static int category(Move move, Move preferred, ToIntFunction<Move> exchangeScore) {
        if (move.equals(preferred)) return 4;
        if (isQuiet(move)) return 2;
        return exchangeScore.applyAsInt(move) >= 0 ? 3 : 1;
    }
}
