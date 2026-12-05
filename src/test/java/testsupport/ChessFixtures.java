package testsupport;

import engine.Alliance;
import engine.Player.MoveTransition;
import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.Move;
import engine.pieces.*;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Test-only fixture loader; not a substitute for the production FEN codec. */
public final class ChessFixtures {
    private ChessFixtures() {}

    public static int square(String name) {
        return BoardUtils.INSTANCE.getCoordinateAtPosition(name);
    }

    public static Board position(Alliance side, Piece... pieces) {
        Board.Builder builder = new Board.Builder();
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(side).build();
    }

    public static Board fen(String fen) {
        String[] fields = fen.split(" ");
        if (fields.length != 6) throw new IllegalArgumentException("Fixture needs six FEN fields");
        Map<Integer, Piece> pieces = new HashMap<>();
        int coordinate = 0;
        for (char symbol : fields[0].toCharArray()) {
            if (symbol == '/') continue;
            if (Character.isDigit(symbol)) {
                coordinate += symbol - '0';
                continue;
            }
            Alliance side = Character.isUpperCase(symbol) ? Alliance.WHITE : Alliance.BLACK;
            boolean kingside = fields[2].contains(side.isWhite() ? "K" : "k");
            boolean queenside = fields[2].contains(side.isWhite() ? "Q" : "q");
            boolean rookFirst = side.isWhite()
                    ? (coordinate == 63 && kingside) || (coordinate == 56 && queenside)
                    : (coordinate == 7 && kingside) || (coordinate == 0 && queenside);
            Piece piece = switch (Character.toLowerCase(symbol)) {
                case 'k' -> new King(side, coordinate, kingside || queenside, false, kingside, queenside);
                case 'q' -> new Queen(side, coordinate);
                case 'r' -> new Rook(side, coordinate, rookFirst);
                case 'b' -> new Bishop(side, coordinate);
                case 'n' -> new Knight(side, coordinate);
                case 'p' -> new Pawn(side, coordinate, coordinate / 8 == (side.isWhite() ? 6 : 1));
                default -> throw new IllegalArgumentException("Invalid fixture symbol " + symbol);
            };
            pieces.put(coordinate++, piece);
        }
        if (coordinate != 64) throw new IllegalArgumentException("Fixture must cover 64 squares");
        Alliance side = fields[1].equals("w") ? Alliance.WHITE : Alliance.BLACK;
        Board.Builder builder = new Board.Builder();
        pieces.values().forEach(builder::setPiece);
        if (!fields[3].equals("-")) {
            Piece pawn = pieces.get(square(fields[3]) + (side.isWhite() ? 8 : -8));
            if (!(pawn instanceof Pawn)) throw new IllegalArgumentException("Missing en-passant fixture pawn");
            builder.setEnPassantPawn((Pawn) pawn);
        }
        // Object Board does not yet represent the FEN clocks.
        return builder.setMoveMaker(side).build();
    }

    public static Move move(Board board, String coordinates) {
        return Move.MoveFactory.createMove(board, square(coordinates.substring(0, 2)),
                square(coordinates.substring(2, 4)));
    }

    public static Board play(Board board, String... moves) {
        for (String notation : moves) {
            MoveTransition transition = board.currentPlayer().makeMove(move(board, notation));
            assertTrue(transition.getMoveStatus().isDone(), "Fixture move must be legal: " + notation);
            board = transition.getToBoard();
        }
        return board;
    }

    public static boolean legal(Board board, String notation) {
        return board.currentPlayer().makeMove(move(board, notation)).getMoveStatus().isDone();
    }

    public static long perft(Board board, int depth) {
        if (depth == 0) return 1;
        long nodes = 0;
        for (Move move : board.currentPlayer().getLegalMoves()) {
            MoveTransition transition = board.currentPlayer().makeMove(move);
            if (transition.getMoveStatus().isDone()) nodes += perft(transition.getToBoard(), depth - 1);
        }
        return nodes;
    }
}
