package pgn;

import engine.board.Board;
import engine.board.Move;
import engine.board.GameResult;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Compatibility facade; production notation lives in San and PgnCodec. */
public final class PGNUtilities {
    private PGNUtilities() {}

    public static Move createMove(Board board, String text) {
        try { return San.parse(board, text); }
        catch (IllegalArgumentException error) { return Move.MoveFactory.getNullMove(); }
    }

    public static List<String> processMoveText(String text) throws ParsePGNException {
        if (text.isEmpty()) return List.of();
        try {
            PgnGame game = PgnCodec.read(text);
            return game.moves().stream().map(move -> San.format(move.getBoard(), move)).toList();
        } catch (IllegalArgumentException error) {
            throw new ParsePGNException(error.getMessage());
        }
    }

    public static void writeGameToPGNFile(File file, List<Move> moves) throws IOException {
        Board root = moves.isEmpty() ? Board.createStandardBoard() : moves.get(0).getBoard();
        Board last = moves.isEmpty() ? root : moves.get(moves.size() - 1).execute();
        PgnCodec.save(file, new PgnGame(root, moves, Map.of(), GameResult.forBoard(last).pgnToken()));
    }
}
