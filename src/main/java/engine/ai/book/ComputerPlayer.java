package engine.ai.book;

import engine.ai.search.IterativeSearch;
import engine.ai.search.SearchLimits;
import engine.ai.search.SearchResult;

import engine.board.Board;
import engine.board.Move;
import engine.config.OpeningBookConfig;
import java.io.IOException;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.function.BiFunction;
import java.util.random.RandomGenerator;

/** Book-first gameplay adapter; the search engine remains independently usable. */
public final class ComputerPlayer {
    @FunctionalInterface public interface BookSource { OpeningBook load() throws IOException; }
    public record Decision(Move move, SearchResult search, String opening, boolean bookUnavailable) {
        public boolean fromBook() { return opening != null; }
    }

    private final BookSource books;
    private final BiFunction<Board, SearchLimits, SearchResult> search;
    private final RandomGenerator random;

    public ComputerPlayer() {
        this(OpeningBook::bundled, (board, limits) -> new IterativeSearch().search(board, limits),
                OpeningBookConfig.RANDOM_SEED == 0 ? new Random() : new Random(OpeningBookConfig.RANDOM_SEED));
    }

    public ComputerPlayer(BookSource books, BiFunction<Board, SearchLimits, SearchResult> search, RandomGenerator random) {
        this.books = books;
        this.search = search;
        this.random = random;
    }

    public Decision play(Board board, SearchLimits limits, OpeningBook.Options options) {
        check();
        boolean unavailable = false;
        if (options.enabled()) {
            try {
                var choice = books.load().choose(board, options, random);
                check();
                if (choice.isPresent()) return new Decision(choice.get().move(), null, choice.get().label(), false);
            } catch (IOException error) { unavailable = true; }
        }
        check();
        SearchResult result = search.apply(board, limits);
        check();
        return new Decision(result.move(), result, null, unavailable);
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Computer move cancelled");
    }
}
