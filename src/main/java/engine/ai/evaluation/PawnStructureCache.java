package engine.ai.evaluation;

import engine.Alliance;
import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Bounded search-local pawn facts; occupancy fingerprints are independent of the experimental engine. */
public final class PawnStructureCache {
    public static final int DEFAULT_CAPACITY = 4096;
    record Key(long white, long black) {
        static Key of(PositionView board) {
            long white = 0, black = 0;
            for (Unit piece : board.whitePlayer().getActivePieces()) {
                if (piece.getPieceType() == Piece.PieceType.PAWN) white |= 1L << piece.getPiecePosition();
            }
            for (Unit piece : board.blackPlayer().getActivePieces()) {
                if (piece.getPieceType() == Piece.PieceType.PAWN) black |= 1L << piece.getPiecePosition();
            }
            return new Key(white, black);
        }
    }
    public record Side(int isolated, int doubled, long passers, long protectedPassers) {
        boolean passed(int square) { return (passers & (1L << square)) != 0; }
        boolean protectedPawn(int square) { return (protectedPassers & (1L << square)) != 0; }
    }
    public record Facts(Side white, Side black) {
        Side side(Alliance side) { return side.isWhite() ? white : black; }
    }
    private record Entry(Key key, Facts facts) {}
    private final Entry[] buckets;
    private int size;
    private long hits, misses;

    public PawnStructureCache(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Positive pawn-cache capacity required");
        buckets = new Entry[capacity];
    }

    public Facts get(PositionView board) {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Pawn lookup cancelled");
        Key key = Key.of(board);
        int hash = key.hashCode();
        int slot = Math.floorMod(hash ^ (hash >>> 16), buckets.length); // Fold high ranks into power-of-two bucket indices.
        Entry entry = buckets[slot];
        if (entry != null && entry.key().equals(key)) {
            hits++;
            return entry.facts();
        }
        misses++;
        Facts facts = new Facts(calculate(key.white(), key.black(), true), calculate(key.black(), key.white(), false));
        if (entry == null) size++;
        buckets[slot] = new Entry(key, facts);
        return facts;
    }

    int size() { return size; }
    int capacity() { return buckets.length; }
    long hits() { return hits; }
    long misses() { return misses; }

    private static Side calculate(long own, long enemy, boolean white) {
        int[] counts = new int[8], front = new int[8];
        Arrays.fill(front, white ? 8 : -1);
        for (long remaining = own; remaining != 0; remaining &= remaining - 1) {
            int square = Long.numberOfTrailingZeros(remaining), row = square / 8, file = square % 8;
            counts[file]++;
            front[file] = white ? Math.min(front[file], row) : Math.max(front[file], row);
        }
        int isolated = 0, doubled = 0;
        for (int file = 0; file < 8; file++) {
            if (counts[file] > 1) doubled += counts[file];
            if ((file == 0 || counts[file - 1] == 0) && (file == 7 || counts[file + 1] == 0)) isolated += counts[file];
        }
        long passers = 0, protectedPassers = 0;
        for (long remaining = own; remaining != 0; remaining &= remaining - 1) {
            int square = Long.numberOfTrailingZeros(remaining), row = square / 8, file = square % 8;
            if (row == 0 || row == 7 || row != front[file]) continue;
            boolean passed = true;
            for (long enemies = enemy; enemies != 0; enemies &= enemies - 1) {
                int other = Long.numberOfTrailingZeros(enemies);
                if (Math.abs(other % 8 - file) <= 1 && (white ? other / 8 < row : other / 8 > row)) {
                    passed = false;
                    break;
                }
            }
            if (!passed) continue;
            passers |= 1L << square;
            int supportRow = row + (white ? 1 : -1);
            if (supportRow > 0 && supportRow < 7
                    && ((file > 0 && (own & (1L << (supportRow * 8 + file - 1))) != 0)
                    || (file < 7 && (own & (1L << (supportRow * 8 + file + 1))) != 0))) protectedPassers |= 1L << square;
        }
        return new Side(isolated, doubled, passers, protectedPassers);
    }
}
