package engine.Player.ai;

import engine.config.SearchPolicyConfig;

/** Immutable feature policy; explicit comparison flags never change evaluation weights. */
public record SearchOptions(boolean nullMove, boolean lateReductions) {
    public static SearchOptions configured() {
        return new SearchOptions(SearchPolicyConfig.NULL_MOVE_ENABLED, SearchPolicyConfig.LMR_ENABLED);
    }
}
