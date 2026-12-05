package pgn;

import engine.board.Board;
import engine.board.Move;
import java.util.*;

/** One game's mainline. Annotations/variations are accepted on input but not retained. */
public record PgnGame(Board startingBoard, List<Move> moves, Map<String, String> tags, String result) {
    public PgnGame {
        Objects.requireNonNull(startingBoard);
        moves = List.copyOf(moves);
        tags = Collections.unmodifiableMap(new LinkedHashMap<>(tags));
        if (!Set.of("*", "1-0", "0-1", "1/2-1/2").contains(result)) {
            throw new IllegalArgumentException("Invalid PGN result");
        }
    }

    public Board finalBoard() {
        return moves.isEmpty() ? startingBoard : moves.get(moves.size() - 1).execute();
    }
}
