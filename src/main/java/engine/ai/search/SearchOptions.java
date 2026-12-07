package engine.ai.search;

import engine.config.SearchPolicyConfig;

/** Immutable feature policy; explicit comparison flags never change evaluation weights. */
public record SearchOptions(boolean nullMove, boolean lateReductions, boolean quietChecks, boolean threatQuiescence) {
    public SearchOptions(boolean nullMove, boolean lateReductions, boolean quietChecks) {
        this(nullMove, lateReductions, quietChecks, SearchPolicyConfig.THREAT_QUIESCENCE_ENABLED);
    }
    public SearchOptions(boolean nullMove, boolean lateReductions) {
        this(nullMove, lateReductions, SearchPolicyConfig.QUIET_CHECKS_ENABLED);
    }
    public static SearchOptions configured() {
        return new SearchOptions(SearchPolicyConfig.NULL_MOVE_ENABLED, SearchPolicyConfig.LMR_ENABLED, SearchPolicyConfig.QUIET_CHECKS_ENABLED,
                SearchPolicyConfig.THREAT_QUIESCENCE_ENABLED);
    }
}
