package engine.ai.search;

import engine.player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

/** Retains only tactical transitions from one immutable search position. */
final class NodeTransitions implements Function<Move, MoveTransition> {
    private final Board board;
    private final Function<Move, MoveTransition> validate;
    private Map<Move, MoveTransition> transitions;
    private final boolean enabled;

    NodeTransitions(Board board, Function<Move, MoveTransition> validate, boolean enabled) {
        this.board = board;
        this.validate = validate;
        this.enabled = enabled;
    }

    @Override public MoveTransition apply(Move move) {
        // SEE recaptures belong to other boards and must not accumulate in this node.
        if (!enabled || move.getBoard() != board || QuietMoveOrdering.isQuiet(move)) return validate.apply(move);
        if (transitions == null) transitions = new IdentityHashMap<>();
        return transitions.computeIfAbsent(move, validate);
    }
}
