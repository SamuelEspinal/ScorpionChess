package engine.config;

/** Search policies, separate from positional weights and desktop resource limits. Rebuild/restart after edits. */
public final class SearchPolicyConfig {
    private SearchPolicyConfig() {}
    public static final int ASPIRATION_HALF_WINDOW = 25, ASPIRATION_MIN_DEPTH = 3;
}
