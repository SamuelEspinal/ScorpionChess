package engine.config;

/** Repertoire data and depth policy; gameplay book lookup is a separate integration step. */
public final class OpeningBookConfig {
    private OpeningBookConfig() {}

    public static final String REPERTOIRE_RESOURCE = "/book/classical-repertoire.tsv";

    // PLY = ONE side's move. 16 plies = 8 full moves, 24 = 12, 32 = 16.
    // These are ceilings; each source-backed line can end earlier. Never invent missing continuations.
    public static final int QUIET_MAX_PLIES = 16, MAINLINE_MAX_PLIES = 24;
    public static final int FORCING_MAX_PLIES = 32, SIDELINE_MAX_PLIES = 12;

    public static int maxPlies(String profile) {
        return switch (profile) {
            case "quiet" -> QUIET_MAX_PLIES;
            case "mainline" -> MAINLINE_MAX_PLIES;
            case "forcing" -> FORCING_MAX_PLIES;
            case "sideline" -> SIDELINE_MAX_PLIES;
            default -> throw new IllegalArgumentException("Unknown opening depth profile: " + profile);
        };
    }
}
