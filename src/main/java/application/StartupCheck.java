package application;

import engine.board.Board;
import engine.board.GameResult;
import engine.Player.ai.OpeningBook;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Checks the packaged application's engine and resources without opening a window. */
public final class StartupCheck {
    private StartupCheck() {}

    public static void verify() throws IOException {
        Board board = Board.createStandardBoard();
        long legalMoves = board.currentPlayer().getLegalMoves().stream()
                .filter(move -> board.currentPlayer().makeMove(move).getMoveStatus().isDone()).count();
        if (board.getAllPieces().size() != 32 || legalMoves != 20 || GameResult.forBoard(board).isTerminal()) {
            throw new IllegalStateException("The starting position failed its startup check");
        }
        for (String colour : new String[] {"W", "B"}) {
            for (String piece : new String[] {"P", "N", "B", "R", "Q", "K"}) {
                verifyImage("art/pieces/simple/" + colour + piece + ".gif");
            }
        }
        verifyImage("art/misc/green_dot.png");
        OpeningBook book = OpeningBook.bundled();
        var choice = book.choose(board, new OpeningBook.Options(true, 32, false, false), new java.util.Random(1));
        if (choice.isEmpty() || !board.currentPlayer().makeMove(choice.get().move()).getMoveStatus().isDone()) {
            throw new IllegalStateException("The bundled opening repertoire failed its startup check");
        }
    }

    private static void verifyImage(String resource) throws IOException {
        try (InputStream stream = StartupCheck.class.getClassLoader().getResourceAsStream(resource)) {
            if (stream == null || ImageIO.read(stream) == null) {
                throw new IOException("Missing or unreadable image: " + resource);
            }
        }
    }
}
