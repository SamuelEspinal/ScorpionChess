package engine.ai.search;

/** Widen only the failed bound. Full bounds guarantee termination for valid engine scores. */
final class AspirationWindow {
    static final int INFINITY = 2_000_000;
    private int alpha, beta, step;
    AspirationWindow(int center, int radius) {
        if (radius < 1 || radius > INFINITY || Math.abs((long) center) >= INFINITY) throw new IllegalArgumentException("Invalid aspiration window");
        alpha = Math.max(-INFINITY, center - radius);
        beta = Math.min(INFINITY, center + radius);
        step = radius;
    }
    int alpha() { return alpha; }
    int beta() { return beta; }
    boolean failedLow(int score) { return score <= alpha && alpha > -INFINITY; }
    boolean failedHigh(int score) { return score >= beta && beta < INFINITY; }
    boolean widen(int score) {
        if (failedLow(score)) alpha = score <= -engine.config.EvaluationConfig.MATE_SCORE ? -INFINITY : Math.max(-INFINITY, alpha - step);
        else if (failedHigh(score)) beta = score >= engine.config.EvaluationConfig.MATE_SCORE ? INFINITY : Math.min(INFINITY, beta + step);
        else return false;
        step = Math.min(INFINITY, step * 2);
        return true;
    }
}
