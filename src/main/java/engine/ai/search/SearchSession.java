package engine.ai.search;

import engine.board.Board;

/** Owns bounded optional TT retention; captured options and immutable results stay per request. */
public final class SearchSession {
    private record State(SearchOptions options, IterativeSearch engine) {}
    private State state;

    private synchronized IterativeSearch engine(SearchOptions options) {
        if (state == null || !state.options().equals(options)) state = new State(options, new IterativeSearch(options));
        return state.engine();
    }
    public synchronized void reset() { state = null; }
    public SearchResult search(Board board, SearchLimits limits, SearchControl control) {
        return engine(control.options()).search(board, limits, control);
    }
    public SearchResult search(Board board, SearchLimits limits) { return search(board, limits, new SearchControl()); }
}
