package engine.ai.search;

import engine.board.Move;
import engine.player.MoveTransition;
import engine.player.Player;
import java.util.function.Function;

/** Material-only least-valuable-legal-attacker estimate. Local occupancy never escapes this call. */
public final class StaticExchangeEvaluator {
    private StaticExchangeEvaluator() {}
    public static Integer estimate(Move move) { return estimate(move, () -> {}); }
    public static Integer estimate(Move move, Runnable checkpoint) {
        require(move);
        return estimateFor(move.getBoard().currentPlayer(), move, checkpoint);
    }

    /** Evaluation may inspect either side; only the actual moving side owns en-passant rights. */
    public static Integer estimateFor(Player player, Move move, Runnable checkpoint) {
        checkpoint.run();
        require(move);
        if (move.getBoard() != player.getCurrentBoard() || !player.getLegalMoves().contains(move)) return null;
        if (move instanceof Move.PawnEnPassantAttack && player != move.getBoard().currentPlayer()) return null;
        if (move.isCastlingMove()) return player.makeMove(move).getMoveStatus().isDone() ? 0 : null;
        return new ExchangePosition(move.getBoard(), checkpoint).estimate(move);
    }

    static Integer estimate(Move move, Runnable checkpoint, Function<Move, MoveTransition> validate) {
        checkpoint.run();
        require(move);
        // Search still retains its validated initial transition for reuse when actually visiting this child.
        var transition = validate.apply(move);
        if (!transition.getMoveStatus().isDone()) return null;
        if (QuietMoveOrdering.isQuiet(move)) return 0;
        return new ExchangePosition(move.getBoard(), checkpoint).estimate(move);
    }

    public static Integer estimateView(engine.position.PositionView.Side player, engine.position.PositionView.Candidate move, Runnable checkpoint) {
        checkpoint.run();
        if (move.getBoard() != player.getCurrentBoard() || !player.getLegalMoves().contains(move)) return null;
        if (move.isEnPassant() && player != move.getBoard().currentPlayer()) return null;
        if (move.isCastlingMove()) throw new IllegalArgumentException("SEE view excludes castling");
        return new ExchangePosition(move.getBoard(), checkpoint).estimate(move);
    }

    private static void require(Move move) {
        if (move == null || move.getBoard() == null) throw new IllegalArgumentException("A board-bound move is required");
    }
}
