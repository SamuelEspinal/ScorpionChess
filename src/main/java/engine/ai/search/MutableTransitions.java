package engine.ai.search;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

/** Retains only tactical transitions from one immutable search position. */
final class MutableTransitions implements Function<Step, MutableTransition> {
    private final Node board;
    private final Function<Step, MutableTransition> validate;
    private Map<Step, MutableTransition> transitions;
    private final boolean enabled;

    MutableTransitions(Node board, Function<Step, MutableTransition> validate, boolean enabled) {
        this.board = board;
        this.validate = validate;
        this.enabled = enabled;
    }

    @Override public MutableTransition apply(Step move) {
        // SEE recaptures belong to other boards and must not accumulate in this node.
        if (!enabled || move.getBoard() != board || MutableOrdering.isQuiet(move)) return validate.apply(move);
        if (transitions == null) transitions = new IdentityHashMap<>();
        return transitions.computeIfAbsent(move, validate);
    }
}
