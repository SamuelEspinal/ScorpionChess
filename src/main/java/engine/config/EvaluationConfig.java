package engine.config;

/**
 * Central tuning configuration for the active object-engine evaluation.
 * All future evaluation weights and square tables belong here, grouped and documented.
 * Scores are engine units (pawn = 100 by default). Rebuild/restart after edits;
 * weights stay immutable during a search. Search limits/ordering are separate policies.
 */
public final class EvaluationConfig {
    private EvaluationConfig() {}

    // MATERIAL: shared by evaluation, capture ordering and SEE. Changing these affects all three.
    public static final class Material {
        private Material() {}
        public static final int PAWN = 100, KNIGHT = 300, BISHOP = 300, ROOK = 500, QUEEN = 900;
        public static final int KING = 10_000; // Legacy material value; kings cannot be captured.
    }

    // GENERAL: positive bonuses.
    public static final class General {
        private General() {}
        public static final int CHECK_BONUS = 20; // Giving check, once per side.
        public static final int BISHOP_PAIR_BONUS = 25; // Once per side with bishops on both square colours, including promotions.
    }

    // CAPTURE THREATS: one reward per victim, using the best legal positive SEE gain, not raw attacker count.
    public static final class CaptureThreats {
        private CaptureThreats() {}
        public static final int MIN_GAIN = 1, MAX_GAIN_PER_TARGET = 300, GAIN_PERCENT = 5;
    }

    // MOBILITY: per king-safe N/B/R/Q destination, excluding enemy pawn control by default; no ratios.
    // Pawn moves/promotions and king moves/castling are scored by their separate evaluation terms.
    public static final class Mobility {
        private Mobility() {}
        public static final int KNIGHT = 4, BISHOP = 4, ROOK = 2, QUEEN = 1;
        // Per rook, charge each missing safe destination below three; maximum penalty = 75.
        // Zero at full material; reach full weight after eight phase units leave the board.
        public static final int ROOK_RESTRICTED_TARGET = 3, ROOK_RESTRICTED_PENALTY = 25, ROOK_RESTRICTION_PHASE_SPAN = 8;
        public static final boolean EXCLUDE_ENEMY_PAWN_ATTACKS = true; // Includes pinned-pawn control; evaluation only, never search pruning.
    }

    // PAWN STRUCTURE: negative scores. Doubled penalty applies to every pawn in a stacked file.
    public static final class Pawns {
        private Pawns() {}
        public static final int ISOLATED_PAWN_PENALTY = -10, DOUBLED_PAWN_PENALTY = -10;
    }

    // PASSED PAWNS: no enemy pawn ahead on the same/adjacent files; score only the frontmost friendly pawn per file.
    // Relative rank: White uses its board rank; Black uses 9 - board rank. Blend with Phase.FULL, additional to material/PST.
    public static final class PassedPawns {
        // Once per side in pawn-only endings: clear passer outside the king's reach, promoting before any rival pawn.
        // Half a queen's value; anticipates promotion beyond the capture horizon, never a terminal win score.
        public static final int PROMOTION_RACE_BONUS = 450;
        private PassedPawns() {}
        // Index = relative rank 0..8; ranks 1/8 are invalid pawn locations and receive zero.
        private static final int[] MIDDLEGAME = {0, 0, 5, 10, 15, 25, 40, 60, 0};
        private static final int[] ENDGAME = {0, 0, 10, 20, 35, 60, 100, 160, 0};
        public static final int BLOCKED_PERCENT = 25; // Retain this percentage if any piece occupies the next square.
        // Once per eligible passer attacked diagonally by a friendly pawn, even if pinned; never per defender.
        // Add before phase blending and the immediate-blocker discount; zero disables the respective phase bonus.
        public static final int PROTECTED_MIDDLEGAME_BONUS = 10, PROTECTED_ENDGAME_BONUS = 20;
        // Endgame-only king proximity to the passer's next square (Chebyshev distance), relative rank >= 4.
        // Opponent distance minus friendly distance; clamp per pawn, then phase/blocker scale. Zero weight disables.
        public static final int KING_DISTANCE_WEIGHT = 4, KING_DISTANCE_MAX_BONUS = 24, KING_DISTANCE_MIN_RANK = 4;
        // Empty promotion-path squares before the first blocker: current geometric control, including pinned pieces/kings.
        // Friendly-only / enemy-only / contested; cap per pawn and taper to zero at full middlegame phase.
        public static final int PATH_FRIENDLY_BONUS = 2, PATH_ENEMY_PENALTY = -3, PATH_CONTESTED_PENALTY = -1;
        public static final int PATH_MAX_BONUS = 12, PATH_MIN_RANK = 4;

        public static int middlegame(int relativeRank) { return MIDDLEGAME[relativeRank]; }
        public static int endgame(int relativeRank) { return ENDGAME[relativeRank]; }
    }

    // ROOK ACTIVITY: per rook except connections; file, seventh-rank and connected-pair terms are additive.
    public static final class Rooks {
        private Rooks() {}
        public static final int OPEN_FILE_BONUS = 20; // No pawns of either colour anywhere on the file.
        public static final int SEMI_OPEN_FILE_BONUS = 10; // No friendly pawns; at least one enemy pawn.
        // White rank 7 / Black rank 2, with enemy king on its back rank OR an unblocked pawn target along the rank.
        public static final int SEVENTH_RANK_BONUS = 15;
        // Per unordered friendly rook pair on an unobstructed rank/file, including promoted/pinned rooks.
        public static final int CONNECTED_PAIR_BONUS = 10;
    }

    // KING PRESSURE: per enemy attack into the king's 3x3 zone; pinned pieces still exert pressure.
    public static final class KingPressure {
        private KingPressure() {}
        public static final int PAWN = 1, KNIGHT = 2, BISHOP = 2, ROOK = 3, QUEEN = 4;
        public static final int MULTIPLIER = 2, MAX_PENALTY = 75;
        // Scale capped pressure by OPPONENT non-pawn phase / Phase.SIDE_FULL, with a sparse-material floor.
        // Check keeps full pressure; any nonzero raw pressure retains at least one point after rounding.
        public static final int MIN_MATERIAL_PERCENT = 25, IN_CHECK_MIN_PERCENT = 100;
        public static final int MIN_PRESSURE_PENALTY = 1; // Preserve a nonzero signal only when raw pressure exists.
    }

    // PAWN SHIELD: king file and adjacent files, only while the king is on its home two ranks.
    // Each file uses one near pawn: one rank ahead preferred; two ahead requires an empty gap.
    // Missing shelter is negative. Extra file penalties require an enemy rook or queen.
    // The total fades with OPPONENT phase / Phase.SIDE_FULL; set all five values to zero to disable.
    public static final class PawnShield {
        private PawnShield() {}
        public static final int NEAR_PAWN_BONUS = 10, ADVANCED_PAWN_BONUS = 5;
        public static final int MISSING_PAWN_PENALTY = -10;
        public static final int SEMI_OPEN_FILE_PENALTY = -5; // No friendly pawn anywhere on this file.
        public static final int OPEN_FILE_PENALTY = -5; // Additional penalty if no enemy pawn either.
    }

    // PHASE: non-pawn material units. Initial side = 12; both sides = 24. Promotions clamp.
    public static final class Phase {
        private Phase() {}
        public static final int MINOR = 1, ROOK = 2, QUEEN = 4;
        public static final int SIDE_FULL = 4 * MINOR + 2 * ROOK + QUEEN, FULL = 2 * SIDE_FULL;
    }

    // TERMINAL: correctness scale, not a positional tuning knob; must dominate heuristic scores.
    public static final int MATE_SCORE = 1_000_000;

    // MATING CONVERSION: exactly king + one queen/rook versus a bare king, with no pawns/other pieces.
    // Replaces ordinary positional terms in this mode; keep the enemy king away from the four central squares
    // and bring our king closer. Chebyshev king steps plus Manhattan separation guide opposition;
    // Manhattan distance alone can plateau with both kings on the same edge. Never a forced-win declaration.
    public static final class MatingConversion {
        private MatingConversion() {}
        // Set all four to zero to disable the complete mode and restore ordinary positional evaluation.
        public static final int EDGE_WEIGHT = 10, APPROACH_WEIGHT = 20, MANHATTAN_WEIGHT = 5;
        // KRK only: our king belongs inside the board, not on the defender's same outer rank/file.
        public static final int ROOK_KING_EDGE_PENALTY = 30;
    }

    // FUTURE TERMS: define their weights here only when their conditions are implemented/tested.
    // Coordinated attacks, trade incentives and vulnerability bonuses remain inactive.

    // POSITION TABLES: engine units, a8..h8 through a1..h1 (one row per board rank).
    // Preserve explicit legacy colour tables: some bishop/queen entries are asymmetric.
    // Tables remain private to prevent live mutation; consumers use the accessors below.

    private final static int[] WHITE_PAWN_PREFERRED_COORDINATES = {
            0,  0,  0,  0,  0,  0,  0,  0,
            90, 90, 90, 90, 90, 90, 90, 90,
            30, 30, 40, 60, 60, 40, 30, 30,
            10, 10, 20, 40, 40, 20, 10, 10,
            5,  5, 10, 20, 20, 10,  5,  5,
            0,  0,  0,-10,-10,  0,  0,  0,
            5, -5,-10,  0,  0,-10, -5,  5,
            0,  0,  0,  0,  0,  0,  0,  0
    };

    private final static int[] BLACK_PAWN_PREFERRED_COORDINATES = {
            0,  0,  0,  0,  0,  0,  0,  0,
            5, -5,-10,  0,  0,-10, -5,  5,
            0,  0,  0,-10,-10,  0,  0,  0,
            5,  5, 10, 20, 20, 10,  5,  5,
            10, 10, 20, 40, 40, 20, 10, 10,
            30, 30, 40, 60, 60, 40, 30, 30,
            90, 90, 90, 90, 90, 90, 90, 90,
            0,  0,  0,  0,  0,  0,  0,  0
    };

    private final static int[] WHITE_KNIGHT_PREFERRED_COORDINATES = {
            -50,-40,-30,-30,-30,-30,-40,-50,
            -40,-20,  0,  5,  5,  0,-20,-40,
            -30,  5, 10, 15, 15, 10,  5,-30,
            -30,  5, 15, 20, 20, 15,  5,-30,
            -30,  5, 15, 20, 20, 15,  5,-30,
            -30,  5, 10, 15, 15, 10,  5,-30,
            -40,-20,  0,  0,  0,  0,-20,-40,
            -50,-40,-30,-30,-30,-30,-40,-50
    };

    private final static int[] BLACK_KNIGHT_PREFERRED_COORDINATES = {
            -50,-40,-30,-30,-30,-30,-40,-50,
            -40,-20,  0,  0,  0,  0,-20,-40,
            -30,  5, 10, 15, 15, 10,  5,-30,
            -30,  5, 15, 20, 20, 15,  5,-30,
            -30,  5, 15, 20, 20, 15,  5,-30,
            -30,  5, 10, 15, 15, 10,  5,-30,
            -40,-20,  0,  5,  5,  0,-20,-40,
            -50,-40,-30,-30,-30,-30,-40,-50,
    };

    private final static int[] WHITE_BISHOP_PREFERRED_COORDINATES = {
            -20,-10,-10,-10,-10,-10,-10,-20,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -10,  0,  5, 10, 10,  5,  0,-10,
            -10,  5,  5, 10, 10,  5,  5,-10,
            -10,  0, 10, 15, 15, 10,  0,-10,
            -10, 10, 10, 10, 10, 10, 10,-10,
            -10,  5,  0,  0,  0,  0,  5,-10,
            -20,-10,-10,-10,-10,-10,-10,-20
    };

    private final static int[] BLACK_BISHOP_PREFERRED_COORDINATES = {
            -20,-10,-10,-10,-10,-10,-10,-20,
            -10,  5,  0,  0,  0,  0,  5,-10,
            -10, 10, 10, 10, 10, 10, 10,-10,
            -10,  0, 10, 15, 15, 10,  0,-10,
            -10,  5, 10, 15, 15, 10,  5,-10,
            -10,  0, 10, 10, 10, 10,  0,-10,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -20,-10,-10,-10,-10,-10,-10,-20
    };

    private final static int[] WHITE_ROOK_PREFERRED_COORDINATES = {
            0,  0,  0,  0,  0,  0,  0,  0,
            5, 20, 20, 20, 20, 20, 20,  5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            0,  0,  0,  5,  5,  0,  0,  0
    };

    private final static int[] BLACK_ROOK_PREFERRED_COORDINATES = {
            0,  0,  0,  5,  5,  0,  0,  0,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            -5,  0,  0,  0,  0,  0,  0, -5,
            5, 20, 20, 20, 20, 20, 20,  5,
            0,  0,  0,  0,  0,  0,  0,  0,
    };

    private final static int[] WHITE_QUEEN_PREFERRED_COORDINATES = {
            -20,-10,-10, -5, -5,-10,-10,-20,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -10,  0,  5,  5,  5,  5,  0,-10,
            -5,  0,  5, 10, 10,  5,  0, -5,
            -5,  0,  5, 10, 10,  5,  0, -5,
            -10,  0,  5,  5,  5,  5,  0,-10,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -20,-10,-10, -5, -5,-10,-10,-20
    };

    private final static int[] BLACK_QUEEN_PREFERRED_COORDINATES = {
            -20,-10,-10, -5, -5,-10,-10,-20,
            -10,  0,  5,  0,  0,  0,  0,-10,
            -10,  5,  5,  5,  5,  5,  0,-10,
            -5,  0,  5, 10, 10,  5,  0, -5,
            -5,  0,  5, 10, 10,  5,  0, -5,
            -10,  0,  5,  5,  5,  5,  0,-10,
            -10,  0,  0,  0,  0,  0,  0,-10,
            -20,-10,-10, -5, -5,-10,-10,-20
    };

    private final static int[] WHITE_KING_PREFERRED_COORDINATES = {
            -50,-30,-30,-30,-30,-30,-30,-50,
            -30,-30,  0,  0,  0,  0,-30,-30,
            -30,-10, 20, 30, 30, 20,-10,-30,
            -30,-10, 30, 40, 40, 30,-10,-30,
            -30,-10, 30, 40, 40, 30,-10,-30,
            -30,-10, 20, 30, 30, 20,-10,-30,
            -30,-20,-10,  0,  0,-10,-20,-30,
            -50,-40,-30,-20,-20,-30,-40,-50
    };

    private final static int[] BLACK_KING_PREFERRED_COORDINATES = {
            -50,-40,-30,-20,-20,-30,-40,-50,
            -30,-20,-10,  0,  0,-10,-20,-30,
            -30,-10, 20, 30, 30, 20,-10,-30,
            -30,-10, 30, 40, 40, 30,-10,-30,
            -30,-10, 30, 40, 40, 30,-10,-30,
            -30,-10, 20, 30, 30, 20,-10,-30,
            -30,-30,  0,  0,  0,  0,-30,-30,
            -50,-30,-30,-30,-30,-30,-30,-50
    };

    private static final int[] KING_MIDDLEGAME = {
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -30,-40,-40,-50,-50,-40,-40,-30,
            -20,-30,-30,-40,-40,-30,-30,-20,
            -10,-20,-20,-20,-20,-20,-20,-10,
             20, 20,  0,  0,  0,  0, 20, 20,
             20, 30, 10,  0,  0, 10, 30, 20
    };

    public static int pawnSquare(boolean white, int square) { return (white ? WHITE_PAWN_PREFERRED_COORDINATES : BLACK_PAWN_PREFERRED_COORDINATES)[square]; }
    public static int knightSquare(boolean white, int square) { return (white ? WHITE_KNIGHT_PREFERRED_COORDINATES : BLACK_KNIGHT_PREFERRED_COORDINATES)[square]; }
    public static int bishopSquare(boolean white, int square) { return (white ? WHITE_BISHOP_PREFERRED_COORDINATES : BLACK_BISHOP_PREFERRED_COORDINATES)[square]; }
    public static int rookSquare(boolean white, int square) { return (white ? WHITE_ROOK_PREFERRED_COORDINATES : BLACK_ROOK_PREFERRED_COORDINATES)[square]; }
    public static int queenSquare(boolean white, int square) { return (white ? WHITE_QUEEN_PREFERRED_COORDINATES : BLACK_QUEEN_PREFERRED_COORDINATES)[square]; }
    public static int kingEndgameSquare(boolean white, int square) { return (white ? WHITE_KING_PREFERRED_COORDINATES : BLACK_KING_PREFERRED_COORDINATES)[square]; }
    public static int kingMiddlegameSquare(boolean white, int square) { return KING_MIDDLEGAME[white ? square : square ^ 56]; }
}
