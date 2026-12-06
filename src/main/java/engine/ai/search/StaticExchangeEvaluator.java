package engine.ai.search;

import engine.board.Board;
import engine.board.Move;
import engine.player.MoveTransition;
import engine.pieces.Piece;
import java.util.Comparator;
import java.util.function.Function;

/** Material-only, least-valuable-legal-attacker estimate on one exchange square. */
public final class StaticExchangeEvaluator {
    private static final Comparator<Move> ATTACKER_ORDER = Comparator.comparingInt((Move move) -> move.getMovedPiece().getPieceValue())
            .thenComparingInt(move -> -promotionGain(move)).thenComparingInt(Move::getCurrentCoordinate);
    private StaticExchangeEvaluator() {}

    /** Null means the initial candidate is illegal. This is an ordering hint, not a tactical proof. */
    public static Integer estimate(Move move) { return estimate(move, () -> {}); }

    public static Integer estimate(Move move, Runnable checkpoint) {
        return estimate(move, checkpoint, candidate -> candidate.getBoard().currentPlayer().makeMove(candidate));
    }

    static Integer estimate(Move move, Runnable checkpoint, Function<Move, MoveTransition> validate) {
        checkpoint.run();
        if (move == null || move.getBoard() == null) throw new IllegalArgumentException("A board-bound move is required");
        var transition = validate.apply(move);
        if (!transition.getMoveStatus().isDone()) return null;
        if (QuietMoveOrdering.isQuiet(move)) return 0;
        return gain(move) - reply(transition.getToBoard(), move.getDestinationCoordinate(), checkpoint, validate);
    }

    private static int reply(Board board, int target, Runnable checkpoint, Function<Move, MoveTransition> validate) {
        checkpoint.run();
        Move rejected = null;
        while (true) {
            checkpoint.run();
            Move move = null;
            // Usually one scan/validation. Retry the next descriptor only if the cheapest attacker is pinned.
            for (Move candidate : board.currentPlayer().getLegalMoves()) {
                if (!candidate.isAttack() || candidate.getDestinationCoordinate() != target
                        || (rejected != null && ATTACKER_ORDER.compare(candidate, rejected) <= 0)) continue;
                if (move == null || ATTACKER_ORDER.compare(candidate, move) < 0) move = candidate;
            }
            if (move == null) return 0;
            var transition = validate.apply(move);
            if (!transition.getMoveStatus().isDone()) { rejected = move; continue; }
            // The side may decline further exchanges. Every recapture removes a piece,
            // so the sequence is bounded by material on the board.
            return Math.max(0, gain(move) - reply(transition.getToBoard(), target, checkpoint, validate));
        }
    }

    private static int gain(Move move) {
        return (move.isAttack() ? move.getAttackedPiece().getPieceValue() : 0) + promotionGain(move);
    }

    private static int promotionGain(Move move) {
        return move instanceof Move.PawnPromotion promotion
                ? promotion.getPromotionPieceType().getPieceValue() - Piece.PieceType.PAWN.getPieceValue() : 0;
    }
}
