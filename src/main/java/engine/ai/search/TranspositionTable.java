package engine.ai.search;

import engine.board.Board;
import engine.board.Move;
import engine.board.PositionKey;
import engine.pieces.Piece;
import engine.player.MoveTransition;
import java.util.ArrayList;
import java.util.List;

/** Bounded per-search storage. Keys are checked in full after bucket hashing. */
final class TranspositionTable {
    enum Bound { EXACT, LOWER, UPPER }
    enum Rejection { HISTORY, CLOCK, DEPTH, WINDOW }

    record StoredMove(int from, int to, Piece.PieceType promotion) {
        static StoredMove of(Move move) {
            return new StoredMove(move.getCurrentCoordinate(), move.getDestinationCoordinate(),
                    move instanceof Move.PawnPromotion p ? p.getPromotionPieceType() : Piece.PieceType.QUEEN);
        }
        Move bind(Board board) {
            MoveTransition transition = makeTransition(board);
            return transition.getMoveStatus().isDone() ? transition.getTransitionMove() : null;
        }
        MoveTransition makeTransition(Board board) {
            Move move = Move.MoveFactory.createMove(board, from, to, promotion);
            return board.currentPlayer().makeMove(move);
        }
    }

    record Entry(String key, int depth, int score, Bound bound, boolean historySafe, List<StoredMove> line) {
        Entry { line = List.copyOf(line); }
        Rejection rejection(Board board, int requestedDepth, int ply, int alpha, int beta) {
            if (!historySafe) return Rejection.HISTORY;
            if (board.getHalfMoveClock() != 0) return Rejection.CLOCK;
            if (depth != requestedDepth) return Rejection.DEPTH;
            int value = decodeMate(score, ply);
            return bound == Bound.LOWER && value < beta || bound == Bound.UPPER && value > alpha ? Rejection.WINDOW : null;
        }
        Integer cutoffScore(Board board, int requestedDepth, int ply, int alpha, int beta) {
            return rejection(board, requestedDepth, ply, alpha, beta) == null ? decodeMate(score, ply) : null;
        }
    }
    private final Entry[] buckets;
    private int size;

    TranspositionTable(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Positive cache capacity required");
        buckets = new Entry[capacity];
    }

    int size() { return size; }

    Entry probe(String key) {
        Entry entry = buckets[Math.floorMod(key.hashCode(), buckets.length)];
        return entry != null && entry.key().equals(key) ? entry : null;
    }

    void store(Entry entry) {
        int slot = Math.floorMod(entry.key().hashCode(), buckets.length);
        Entry old = buckets[slot];
        // Preserve deeper, history-safe results for the same position.
        if (old != null && old.key().equals(entry.key())
                && old.historySafe() && (!entry.historySafe() || old.depth() > entry.depth())) return;
        if (old == null) size++;
        buckets[slot] = entry;
    }

    static String key(Board board) {
        StringBuilder key = new StringBuilder(PositionKey.placement(board));
        key.append('|').append(board.currentPlayer().getAlliance()).append('|').append(PositionKey.enPassantTarget(board)).append('|');
        // Include exact flags: candidate generation and legacy castling evaluation use these.
        for (int square = 0; square < 64; square++) {
            Piece piece = board.getPiece(square);
            if (piece != null) key.append(square).append(':').append(piece.isFirstMove() ? '1' : '0').append(',');
        }
        for (var player : List.of(board.whitePlayer(), board.blackPlayer())) {
            key.append('|').append(player.isCastled()).append('/').append(player.isKingSideCastleCapable()).append('/').append(player.isQueenSideCastleCapable());
        }
        return key.toString();
    }

    static int encodeMate(int score, int ply) {
        return score >= 1_000_000 ? score + ply : score <= -1_000_000 ? score - ply : score;
    }
    static int decodeMate(int score, int ply) {
        return score >= 1_000_000 ? score - ply : score <= -1_000_000 ? score + ply : score;
    }

    static List<Move> bindLine(Board board, List<StoredMove> stored, Runnable checkpoint) {
        List<Move> line = new ArrayList<>(stored.size());
        for (StoredMove descriptor : stored) {
            checkpoint.run();
            MoveTransition transition = descriptor.makeTransition(board);
            if (!transition.getMoveStatus().isDone()) return null;
            line.add(transition.getTransitionMove());
            board = transition.getToBoard();
        }
        return List.copyOf(line);
    }
}
