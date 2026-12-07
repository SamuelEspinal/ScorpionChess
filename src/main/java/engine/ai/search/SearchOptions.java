package engine.ai.search;

import engine.config.SearchPolicyConfig;

/** Immutable feature policy; explicit comparison flags never change evaluation weights. */
public record SearchOptions(boolean nullMove, boolean lateReductions, boolean quietChecks) {
    public SearchOptions(boolean nullMove, boolean lateReductions) {
        this(nullMove, lateReductions, SearchPolicyConfig.QUIET_CHECKS_ENABLED);
    }
    public static SearchOptions configured() {
        return new SearchOptions(SearchPolicyConfig.NULL_MOVE_ENABLED, SearchPolicyConfig.LMR_ENABLED, SearchPolicyConfig.QUIET_CHECKS_ENABLED);
    }
}
