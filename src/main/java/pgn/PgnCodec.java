package pgn;

import engine.board.*;
import engine.pieces.Piece;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;

/** Reads one mainline game and emits canonical SAN with its starting position. */
public final class PgnCodec {
    private static final Set<String> RESULTS = Set.of("*", "1-0", "0-1", "1/2-1/2");
    private static final Pattern TAG = Pattern.compile("\\G\\s*\\[([A-Za-z0-9_]+)\\s+\"((?:\\\\.|[^\"\\\\])*)\"\\s*\\]");
    private static final Pattern NUMBER = Pattern.compile("^([0-9]+)(\\.{1,3})(.*)$");
    private PgnCodec() {}

    public static PgnGame read(File file) throws IOException { return read(Files.readString(file.toPath())); }

    public static PgnGame read(Map<String, String> tags, String movetext) {
        return read(headers(tags) + "\n" + movetext);
    }

    public static PgnGame read(String input) {
        Objects.requireNonNull(input);
        String text = input.strip();
        if (text.startsWith("\uFEFF")) text = text.substring(1).stripLeading();
        if (text.isEmpty()) throw invalid("Empty PGN");
        Map<String, String> tags = new LinkedHashMap<>();
        Matcher header = TAG.matcher(text);
        int offset = 0;
        while (true) {
            offset = skipTrivia(text, offset);
            if (!header.find(offset)) break;
            String key = header.group(1);
            if (tags.putIfAbsent(key, unescape(header.group(2))) != null) throw invalid("Duplicate tag " + key);
            offset = header.end();
        }
        if (text.substring(offset).stripLeading().startsWith("[")) throw invalid("Malformed tag pair");
        if (tags.containsKey("Result") && !RESULTS.contains(tags.get("Result"))) throw invalid("Invalid Result tag");
        boolean custom = "1".equals(tags.get("SetUp"));
        if (custom != tags.containsKey("FEN") || tags.containsKey("SetUp")
                && !Set.of("0", "1").contains(tags.get("SetUp"))) throw invalid("SetUp/FEN tags disagree");
        Board root = custom ? FenUtilities.createGameFromFEN(tags.get("FEN")) : Board.createStandardBoard();
        Board board = root;
        List<Move> moves = new ArrayList<>();
        String result = null;
        for (String raw : tokens(text.substring(offset))) {
            if (raw.matches("\\$[0-9]+")) continue;
            if (result != null) throw invalid("Text after result marker (only one game is supported)");
            String token = raw;
            Matcher number = NUMBER.matcher(token);
            if (number.matches()) {
                int expected = board.getFullMoveNumber();
                int actual;
                try { actual = Integer.parseInt(number.group(1)); }
                catch (NumberFormatException error) { throw invalid("Invalid move number"); }
                String dots = number.group(2);
                if (actual != expected || !dots.equals(board.currentPlayer().getAlliance().isWhite() ? "." : "...")) {
                    throw invalid("Incorrect move number or side: " + raw);
                }
                token = number.group(3);
                if (token.isEmpty()) continue;
            }
            if (RESULTS.contains(token)) {
                if (result != null) throw invalid("Multiple result markers");
                result = token;
                continue;
            }
            if (result != null) throw invalid("Moves after result marker (only one game is supported)");
            if (GameResult.forBoard(board).isTerminal()) throw invalid("Move after game ended");
            Move move;
            try { move = San.parse(board, token); }
            catch (IllegalArgumentException error) { throw invalid("Ply " + (moves.size() + 1) + ": " + error.getMessage()); }
            moves.add(move);
            board = board.currentPlayer().makeMove(move).getToBoard();
        }
        GameResult intrinsic = GameResult.forBoard(board);
        if (tags.isEmpty() && moves.isEmpty() && result == null) throw invalid("No game data");
        if (result == null) result = tags.getOrDefault("Result", intrinsic.pgnToken());
        if (tags.containsKey("Result") && !tags.get("Result").equals(result)) throw invalid("Result tag and movetext disagree");
        if (intrinsic.isTerminal() && !intrinsic.pgnToken().equals(result)) throw invalid("Result contradicts final position");
        if (tags.containsKey("PlyCount")) {
            try {
                if (Integer.parseInt(tags.get("PlyCount")) != moves.size()) throw invalid("PlyCount mismatch");
            } catch (NumberFormatException error) { throw invalid("Invalid PlyCount"); }
        }
        tags.put("Result", result);
        return new PgnGame(root, moves, tags, result);
    }

    public static String write(PgnGame game) {
        Map<String, String> tags = new LinkedHashMap<>();
        tags.put("Event", game.tags().getOrDefault("Event", "ScorpionChess Game"));
        tags.put("Site", game.tags().getOrDefault("Site", "?"));
        tags.put("Date", game.tags().getOrDefault("Date", "????.??.??"));
        tags.put("Round", game.tags().getOrDefault("Round", "?"));
        tags.put("White", game.tags().getOrDefault("White", "?"));
        tags.put("Black", game.tags().getOrDefault("Black", "?"));
        tags.put("Result", game.result());
        tags.putAll(game.tags());
        tags.put("Result", game.result());
        tags.put("PlyCount", Integer.toString(game.moves().size()));
        String rootFen = FenUtilities.createFENFromGame(game.startingBoard());
        if (!rootFen.equals(FenUtilities.START_FEN)) {
            tags.put("SetUp", "1");
            tags.put("FEN", rootFen);
        } else {
            tags.remove("SetUp"); tags.remove("FEN");
        }
        StringBuilder body = new StringBuilder();
        Board board = game.startingBoard();
        for (int i = 0; i < game.moves().size(); i++) {
            Move recorded = game.moves().get(i);
            Move move = rebind(board, recorded);
            if (GameResult.forBoard(board).isTerminal()) throw invalid("Moves after terminal position");
            if (board.currentPlayer().getAlliance().isWhite()) body.append(board.getFullMoveNumber()).append(". ");
            else if (i == 0) body.append(board.getFullMoveNumber()).append("... ");
            body.append(San.format(board, move)).append(' ');
            board = board.currentPlayer().makeMove(move).getToBoard();
        }
        GameResult intrinsic = GameResult.forBoard(board);
        if (intrinsic.isTerminal() && !intrinsic.pgnToken().equals(game.result())) throw invalid("Result contradicts final position");
        body.append(game.result()).append('\n');
        return headers(tags) + "\n" + wrap(body.toString());
    }

    public static void save(File file, PgnGame game) throws IOException {
        GameFiles.writeText(file.toPath(), write(game));
    }

    public static Move rebind(Board board, Move recorded) {
        if (recorded == null || recorded.getBoard() == null) throw invalid("Missing recorded move");
        if (!FenUtilities.createFENFromGame(board).equals(FenUtilities.createFENFromGame(recorded.getBoard()))) {
            throw invalid("Recorded move belongs to a different position");
        }
        Piece.PieceType promotion = recorded instanceof Move.PawnPromotion p
                ? p.getPromotionPieceType() : Piece.PieceType.QUEEN;
        Move move = Move.MoveFactory.createMove(board, recorded.getCurrentCoordinate(),
                recorded.getDestinationCoordinate(), promotion);
        if (!board.currentPlayer().makeMove(move).getMoveStatus().isDone()) throw invalid("Illegal recorded move");
        return move;
    }

    private static String headers(Map<String, String> tags) {
        StringBuilder text = new StringBuilder();
        tags.forEach((key, value) -> {
            if (!key.matches("[A-Za-z0-9_]+") || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
                throw invalid("Invalid tag");
            }
            text.append('[').append(key).append(" \"")
                    .append(value.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"]\n");
        });
        return text.toString();
    }

    private static String wrap(String movetext) {
        StringBuilder out = new StringBuilder();
        int column = 0;
        for (String token : movetext.strip().split("\\s+")) {
            if (column > 0 && column + 1 + token.length() > 79) {
                out.append('\n');
                column = 0;
            }
            if (column > 0) { out.append(' '); column++; }
            out.append(token);
            column += token.length();
        }
        return out.append('\n').toString();
    }

    private static int skipTrivia(String text, int offset) {
        while (offset < text.length()) {
            char c = text.charAt(offset);
            if (Character.isWhitespace(c)) { offset++; continue; }
            if (c == ';' || c == '%') {
                while (offset < text.length() && text.charAt(offset) != '\n') offset++;
            } else if (c == '{') {
                int depth = 1;
                offset++;
                while (offset < text.length() && depth > 0) {
                    char next = text.charAt(offset++);
                    if (next == '{') depth++;
                    if (next == '}') depth--;
                }
                if (depth != 0) throw invalid("Unclosed comment");
            } else break;
        }
        return offset;
    }

    private static String unescape(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') throw invalid("Newline inside tag value");
            if (c == '\\') {
                if (++i >= text.length() || text.charAt(i) != '\\' && text.charAt(i) != '"') throw invalid("Invalid tag escape");
                c = text.charAt(i);
            }
            out.append(c);
        }
        return out.toString();
    }

    private static List<String> tokens(String text) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        int comments = 0, variations = 0;
        boolean line = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (line) { if (c == '\n' || c == '\r') line = false; continue; }
            if (comments > 0) {
                if (c == '{') comments++;
                if (c == '}') comments--;
                continue;
            }
            if (c == ';' || c == '%' && (i == 0 || text.charAt(i - 1) == '\n')) {
                flush(tokens, word); line = true; continue;
            }
            if (c == '{') { flush(tokens, word); comments++; continue; }
            if (c == '}') throw invalid("Unmatched comment close");
            if (c == '(') { flush(tokens, word); variations++; continue; }
            if (c == ')') { if (variations-- == 0) throw invalid("Unmatched variation close"); continue; }
            if (variations > 0) continue;
            if (Character.isWhitespace(c)) flush(tokens, word);
            else {
                if (c == '$') flush(tokens, word);
                word.append(c);
            }
        }
        if (comments != 0 || variations != 0) throw invalid("Unclosed comment or variation");
        flush(tokens, word);
        return tokens;
    }

    private static void flush(List<String> tokens, StringBuilder word) {
        if (!word.isEmpty()) { tokens.add(word.toString()); word.setLength(0); }
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException("Invalid PGN: " + message);
    }
}
