package engine.Player.ai;

import engine.board.Board;
import engine.board.Move;
import engine.Player.MoveTransition;
import engine.pieces.Piece;
import java.util.Comparator;
import java.util.function.Function;

/** Material-only, least-valuable-legal-attacker estimate on one exchange square. */
public final class StaticExchangeEvaluator {
    private StaticExchangeEvaluator() {}

    /** Null means the initial candidate is illegal. This is an ordering hint, not a tactical proof. */
    public static Integer estimate(Move move) { return estimate(move, () -> {}); }

    static Integer estimate(Move move, Runnable checkpoint) {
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
        var candidates = board.currentPlayer().getLegalMoves().stream()
                .filter(move -> move.isAttack() && move.getDestinationCoordinate() == target)
                .sorted(Comparator.comparingInt((Move move) -> move.getMovedPiece().getPieceValue())
                        .thenComparingInt(move -> -promotionGain(move))
                        .thenComparingInt(Move::getCurrentCoordinate)).toList();
        for (Move move : candidates) {
            checkpoint.run();
            var transition = validate.apply(move);
            if (!transition.getMoveStatus().isDone()) continue;
            // The side may decline further exchanges. Every recapture removes a piece,
            // so the sequence is bounded by material on the board.
            return Math.max(0, gain(move) - reply(transition.getToBoard(), target, checkpoint, validate));
        }
        return 0;
    }

    private static int gain(Move move) {
        return (move.isAttack() ? move.getAttackedPiece().getPieceValue() : 0) + promotionGain(move);
    }

    private static int promotionGain(Move move) {
        return move instanceof Move.PawnPromotion promotion
                ? promotion.getPromotionPieceType().getPieceValue() - Piece.PieceType.PAWN.getPieceValue() : 0;
    }
}
