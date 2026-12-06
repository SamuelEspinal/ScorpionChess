package engine.config;

import java.util.Map;
import java.util.Set;

/** Gameplay opening preferences and repertoire depth policy. Rebuild/restart after edits. */
public final class OpeningBookConfig {
    private OpeningBookConfig() {}

    public static final String REPERTOIRE_RESOURCE = "/book/classical-repertoire.tsv";

    public static final boolean ENABLED = true, WEIGHTED_VARIETY = true, INCLUDE_SHARP_LINES = false;
    public static final int MAX_BOOK_PLIES = 32, DEFAULT_MOVE_WEIGHT = 10;
    public static final long RANDOM_SEED = 0; // 0 = fresh variety; any other value gives a repeatable session sequence.
    public static final Set<String> OPTIONAL_FAMILIES = Set.of("King's Gambit", "Benko");

    // Position prefixes in SAN -> legal coordinate move weights. At these positions, unlisted moves are excluded.
    // Elsewhere every distinct stored move gets DEFAULT_MOVE_WEIGHT, never a weight based on source-line count.
    public static final Map<String, Map<String, Integer>> MOVE_WEIGHTS = Map.of(
            "", Map.of("e2e4", 60, "d2d4", 30, "c2c4", 5, "g1f3", 5),
            "1. e4", Map.of("e7e5", 55, "c7c5", 25, "e7e6", 10, "c7c6", 10),
            "1. d4", Map.of("d7d5", 60, "g8f6", 35, "f7f5", 5),
            "1. e4 e5", Map.of("g1f3", 80, "b1c3", 10, "f1c4", 10),
            "1. e4 e5 2. Nf3", Map.of("b8c6", 80, "g8f6", 15, "d7d6", 5),
            "1. e4 e5 2. Nf3 Nc6", Map.of("f1c4", 50, "f1b5", 35, "d2d4", 15),
            "1. d4 d5", Map.of("c2c4", 80, "g1f3", 20),
            "1. d4 Nf6", Map.of("c2c4", 85, "g1f3", 10, "c1g5", 5));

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
