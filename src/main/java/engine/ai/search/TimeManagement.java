package engine.ai.search;

import static engine.config.SearchPolicyConfig.*;

/** Allocates soft/hard thinking budgets; remaining clock is input, not FEN's halfmove/fullmove counters. */
public final class TimeManagement {
    private TimeManagement() {}

    public static SearchLimits allocate(int depth, long nodes, long remainingMillis, long incrementMillis, int movesToGo) {
        return allocate(depth, nodes, remainingMillis, incrementMillis, movesToGo, false);
    }

    public static SearchLimits allocate(int depth, long nodes, long remainingMillis, long incrementMillis, int movesToGo, boolean guarded) {
        return allocate(depth, nodes, remainingMillis, incrementMillis, movesToGo, guarded, false);
    }

    public static SearchLimits allocate(int depth, long nodes, long remainingMillis, long incrementMillis, int movesToGo, boolean guarded, boolean adaptive) {
        if (remainingMillis < 0 || incrementMillis < 0 || movesToGo < 0) throw new IllegalArgumentException("Negative clock input");
        long reserve = Math.min(CLOCK_OVERHEAD_MILLIS, remainingMillis / CLOCK_RESERVE_DIVISOR);
        long usable = Math.max(1, remainingMillis - reserve);
        int moves = movesToGo == 0 ? (guarded ? GUARDED_MOVES_LEFT : ESTIMATED_MOVES_LEFT) : movesToGo;
        // Quotient/remainder form prevents overflow even for very large protocol values.
        long incrementShare = incrementMillis / 100 * (guarded ? GUARDED_INCREMENT_PERCENT : INCREMENT_PERCENT) + incrementMillis % 100 * (guarded ? GUARDED_INCREMENT_PERCENT : INCREMENT_PERCENT) / 100;
        long base = usable / moves;
        long quota = base > Long.MAX_VALUE - incrementShare ? Long.MAX_VALUE : base + incrementShare;
        long soft = Math.max(1, Math.min(usable, quota));
        int multiplier = guarded ? GUARDED_HARD_MULTIPLIER : remainingMillis < CLOCK_PRESSURE_MILLIS ? PRESSURE_HARD_TIME_MULTIPLIER : HARD_TIME_MULTIPLIER;
        long hard = soft > Long.MAX_VALUE / multiplier ? Long.MAX_VALUE : soft * multiplier;
        return new SearchLimits(depth, nodes, Math.min(usable, hard), soft, guarded,
                new SearchLimits.ClockContext(remainingMillis, incrementMillis, movesToGo, adaptive));
    }
}
