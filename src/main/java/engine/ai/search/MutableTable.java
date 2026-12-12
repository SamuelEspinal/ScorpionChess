package engine.ai.search;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;
import engine.ai.search.MutablePosition.UnitData;

import engine.pieces.Piece;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Bounded per-search storage. Keys are checked in full after bucket hashing. */
final class MutableTable {
    record NumericKey(long hash, MutablePosition.Identity position, long firstFlags, int kingFlags, int threatContext, boolean evasionChecks, int counterGuard) {
        @Override public int hashCode() { return Long.hashCode(hash); }
    }
    enum Bound { EXACT, LOWER, UPPER }
    enum Rejection { HISTORY, CLOCK, DEPTH, WINDOW }

    record StoredMove(int from, int to, Piece.PieceType promotion) {
        static StoredMove of(Step move) {
            return new StoredMove(move.getCurrentCoordinate(), move.getDestinationCoordinate(),
                    move.promotion != null ? move.promotion : Piece.PieceType.QUEEN);
        }
        Step bind(Node board) {
            MutableTransition transition = makeTransition(board, false);
            return transition.getMoveStatus().isDone() ? transition.getTransitionMove() : null;
        }
        MutableTransition makeTransition(Node board) {
            return makeTransition(board, true);
        }
        private MutableTransition makeTransition(Node board, boolean eager) {
            Step move = board.currentPlayer().getLegalMoves().stream().filter(m -> m.getCurrentCoordinate() == from && m.to == to
                    && (m.promotion == null || m.promotion == promotion)).findFirst().orElse(null);
            Node child = move == null ? null : eager ? board.child(move) : board.searchChild(move);
            return new MutableTransition(board, child == null ? board : child, move,
                    child == null ? engine.board.Move.MoveStatus.ILLEGAL_MOVE : engine.board.Move.MoveStatus.DONE);
        }
    }

    record Entry(Object key, int depth, int score, Bound bound, boolean historySafe, List<StoredMove> line,
                 MutablePosition.HistoryState history, int halfmove) {
        Entry { line = List.copyOf(line); }
        Entry(Object key, int depth, int score, Bound bound, boolean historySafe, List<StoredMove> line) {
            this(key, depth, score, bound, historySafe, line, null, 0);
        }
        Rejection rejection(Node board, int requestedDepth, int ply, int alpha, int beta) {
            if (history != null) {
                if (halfmove != board.halfmove) return Rejection.CLOCK;
                if (!MutablePosition.HistoryState.same(history, board.history)) return Rejection.HISTORY;
            } else {
                if (!historySafe) return Rejection.HISTORY;
                if (board.getHalfMoveClock() != 0) return Rejection.CLOCK;
            }
            if (depth != requestedDepth) return Rejection.DEPTH;
            int value = decodeMate(score, ply);
            return bound == Bound.LOWER && value < beta || bound == Bound.UPPER && value > alpha ? Rejection.WINDOW : null;
        }
        Integer cutoffScore(Node board, int requestedDepth, int ply, int alpha, int beta) {
            return rejection(board, requestedDepth, ply, alpha, beta) == null ? decodeMate(score, ply) : null;
        }
    }
    private final AtomicReferenceArray<Entry> buckets;
    private final AtomicInteger size = new AtomicInteger();

    MutableTable(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Positive cache capacity required");
        buckets = new AtomicReferenceArray<>(capacity);
    }

    int size() { return size.get(); }

    Entry probe(Object key) {
        Entry entry = buckets.get(Math.floorMod(key.hashCode(), buckets.length()));
        return entry != null && entry.key().equals(key) ? entry : null;
    }

    void store(Entry entry) {
        int slot = Math.floorMod(entry.key().hashCode(), buckets.length());
        while (true) {
            Entry old = buckets.get(slot);
            if (old != null && old.key().equals(entry.key())) {
                if (old.history() == null && entry.history() == null && old.historySafe()
                        && (!entry.historySafe() || old.depth() > entry.depth())) return;
                if (old.history() != null && entry.history() != null && old.halfmove() == entry.halfmove()
                        && old.depth() > entry.depth() && MutablePosition.HistoryState.same(old.history(), entry.history())) return;
            }
            if (buckets.compareAndSet(slot, old, entry)) { if (old == null) size.incrementAndGet(); return; }
        }
    }

    static String key(Node board) {
        StringBuilder key = new StringBuilder();
        for (int row = 0; row < 8; row++) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                UnitData piece = board.getPiece(row * 8 + file);
                if (piece == null) { empty++; continue; }
                if (empty > 0) { key.append(empty); empty = 0; }
                String symbol = piece.getPieceType().toString();
                key.append(piece.getPieceAlliance().isWhite() ? symbol : symbol.toLowerCase(java.util.Locale.ROOT));
            }
            if (empty > 0) key.append(empty);
            if (row < 7) key.append('/');
        }
        key.append('|').append(board.currentPlayer().getAlliance()).append('|').append((board.ep == null ? "-" : engine.board.BoardUtils.INSTANCE.getPositionAtCoordinate(board.ep.getPiecePosition() + (board.ep.getPieceAlliance().isWhite() ? 8 : -8)))).append('|');
        // Include exact flags: candidate generation and legacy castling evaluation use these.
        for (int square = 0; square < 64; square++) {
            UnitData piece = board.getPiece(square);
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

    static List<Step> bindLine(Node board, List<StoredMove> stored, Runnable checkpoint) {
        List<Step> line = new ArrayList<>(stored.size());
        Node root = board;
        try {
            for (StoredMove descriptor : stored) {
                checkpoint.run();
                MutableTransition transition = descriptor.makeTransition(board);
                if (!transition.getMoveStatus().isDone()) return null;
                line.add(transition.getTransitionMove());
                board = transition.getToBoard();
                board.owner.enter(board);
            }
            return List.copyOf(line);
        } finally { while (board != root) { Node child = board; board = board.parent; child.owner.leave(child); } }
    }
}
