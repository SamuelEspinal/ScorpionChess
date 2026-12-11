package engine.ai.search;

import engine.board.CoordinateMoveCodec;
import engine.board.Move;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;

/** One search's cooperative stop/progress token. Interrupt cancellation retains its separate semantics. */
public final class SearchControl {
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final Consumer<SearchResult> listener;
    private final Set<String> rootMoves;
    private final SearchOptions options;
    private volatile boolean stopRequested;
    public SearchControl() { this(null, null); }
    public SearchControl(Consumer<SearchResult> listener, Set<String> rootMoves) {
        this(listener, rootMoves, SearchOptions.configured());
    }
    public SearchControl(Consumer<SearchResult> listener, Set<String> rootMoves, SearchOptions options) {
        this.listener = listener;
        this.rootMoves = rootMoves == null ? null : Set.copyOf(rootMoves);
        this.options = java.util.Objects.requireNonNull(options);
    }
    public SearchOptions options() { return options; }
    public void requestStop() { stopRequested = true; stopped.countDown(); }
    public boolean isStopped() { return stopRequested; }
    public void awaitStop() throws InterruptedException { stopped.await(); }
    boolean allows(Move move) { return rootMoves == null || rootMoves.contains(CoordinateMoveCodec.encode(move)); }
    boolean hasRootRestrictions() { return rootMoves != null; }
    boolean allowsCoordinate(String move) { return rootMoves == null || rootMoves.contains(move); }
    boolean hasListener() { return listener != null; }
    void publish(SearchResult result) { if (listener != null) listener.accept(result); }
}
