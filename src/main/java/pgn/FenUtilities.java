package pgn;

import engine.Alliance;
import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.PositionKey;
import engine.pieces.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class FenUtilities {
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private FenUtilities() {}

    public static Board createGameFromFEN(String text) {
        Objects.requireNonNull(text, "FEN");
        String[] fields = text.trim().split("\\s+");
        if (fields.length != 6) throw invalid("Expected all six fields");
        if (!fields[1].matches("[wb]")) throw invalid("Side must be w or b");
        String rights = fields[2];
        if (!rights.equals("-") && (!rights.matches("[KQkq]+")
                || rights.chars().distinct().count() != rights.length())) throw invalid("Invalid castling rights");
        int half = counter(fields[4], 0);
        int full = counter(fields[5], 1);
        Alliance side = fields[1].equals("w") ? Alliance.WHITE : Alliance.BLACK;
        String[] ranks = fields[0].split("/", -1);
        if (ranks.length != 8) throw invalid("Expected eight ranks");
        Map<Integer, Piece> pieces = new HashMap<>();
        int whiteKings = 0, blackKings = 0;
        for (int rank = 0; rank < 8; rank++) {
            int file = 0;
            for (char symbol : ranks[rank].toCharArray()) {
                if (symbol >= '1' && symbol <= '8') { file += symbol - '0'; }
                else {
                    if (file >= 8) throw invalid("Rank exceeds eight squares");
                    Alliance colour = Character.isUpperCase(symbol) ? Alliance.WHITE : Alliance.BLACK;
                    int square = rank * 8 + file++;
                    boolean ks = rights.contains(colour.isWhite() ? "K" : "k");
                    boolean qs = rights.contains(colour.isWhite() ? "Q" : "q");
                    boolean rookFirst = colour.isWhite()
                            ? (square == 63 && ks) || (square == 56 && qs)
                            : (square == 7 && ks) || (square == 0 && qs);
                    Piece piece = switch (Character.toLowerCase(symbol)) {
                        case 'k' -> new King(colour, square, ks || qs, false, ks, qs);
                        case 'q' -> new Queen(colour, square);
                        case 'r' -> new Rook(colour, square, rookFirst);
                        case 'b' -> new Bishop(colour, square);
                        case 'n' -> new Knight(colour, square);
                        case 'p' -> {
                            if (rank == 0 || rank == 7) throw invalid("Pawn on promotion rank");
                            yield new Pawn(colour, square, rank == (colour.isWhite() ? 6 : 1));
                        }
                        default -> throw invalid("Unknown piece: " + symbol);
                    };
                    if (piece instanceof King) {
                        if (colour.isWhite()) whiteKings++; else blackKings++;
                    }
                    pieces.put(square, piece);
                }
                if (file > 8) throw invalid("Rank exceeds eight squares");
            }
            if (file != 8) throw invalid("Each rank must cover eight squares");
        }
        if (whiteKings != 1 || blackKings != 1) throw invalid("Expected one king of each colour");
        Board.Builder builder = new Board.Builder().setMoveMaker(side).setClocks(half, full);
        pieces.values().forEach(builder::setPiece);
        if (!fields[3].equals("-")) {
            if (!fields[3].matches("[a-h][36]")
                    || fields[3].charAt(1) != (side.isWhite() ? '6' : '3')) throw invalid("Invalid en-passant target");
            int target = BoardUtils.INSTANCE.getCoordinateAtPosition(fields[3]);
            Piece pawn = pieces.get(target + (side.isWhite() ? 8 : -8));
            if (pieces.containsKey(target) || pieces.containsKey(target + (side.isWhite() ? -8 : 8))
                    || !(pawn instanceof Pawn) || pawn.getPieceAlliance() == side || half != 0) {
                throw invalid("En-passant target does not describe a double pawn move");
            }
            builder.setEnPassantPawn((Pawn) pawn);
        }
        Board board = builder.build();
        if (!board.getCastlingRights().equals(canonicalRights(rights))) throw invalid("Castling king/rook missing or misplaced");
        if (board.currentPlayer().getOpponent().isInCheck()) throw invalid("Side that just moved remains in check");
        return board;
    }

    public static String createFENFromGame(Board board) {
        return PositionKey.placement(board) + " " + (board.currentPlayer().getAlliance().isWhite() ? "w" : "b")
                + " " + board.getCastlingRights() + " " + PositionKey.enPassantTarget(board)
                + " " + board.getHalfMoveClock() + " " + board.getFullMoveNumber();
    }

    public static Board readFENFile(File file) throws IOException {
        return createGameFromFEN(Files.readString(file.toPath()));
    }

    public static void saveFENToFile(File file, Board board) throws IOException {
        GameFiles.writeText(file.toPath(), createFENFromGame(board) + System.lineSeparator());
    }

    private static String canonicalRights(String rights) {
        StringBuilder text = new StringBuilder();
        for (char c : "KQkq".toCharArray()) if (rights.indexOf(c) >= 0) text.append(c);
        return text.isEmpty() ? "-" : text.toString();
    }

    private static int counter(String value, int minimum) {
        try {
            if (!value.matches("[0-9]+")) throw invalid("Invalid move counter");
            int counter = Integer.parseInt(value);
            if (counter < minimum || counter == Integer.MAX_VALUE) throw invalid("Move counter out of range");
            return counter;
        } catch (NumberFormatException error) { throw invalid("Move counter out of range"); }
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException("Invalid FEN: " + message);
    }
}
