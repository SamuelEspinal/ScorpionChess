package engine.ai.search;

import engine.ai.search.MutablePosition.Step;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/** Per-ply candidate/rank storage. Stable max-heap selects only the moves actually requested.
 * Ranks are frozen before recursion; later history updates cannot reorder remaining candidates. */
final class MutableMovePicker {
    private Step[] moves = new Step[128];
    private int[] heap = new int[128], categories = new int[128], ranks = new int[128], tactics = new int[128];
    private int size, remaining;
    private int first = -1;
    private ToIntFunction<Step> pendingExchange;

    void prepare(List<Step> candidates, Step preferred, boolean full, boolean tacticalOnly,
                 ToIntFunction<Step> exchange, ToIntFunction<Step> quietRank) {
        prepare(candidates, preferred, full, tacticalOnly, exchange, quietRank, false);
    }

    void prepare(List<Step> candidates, Step preferred, boolean full, boolean tacticalOnly,
                 ToIntFunction<Step> exchange, ToIntFunction<Step> quietRank, boolean deferPreferred) {
        clear();
        if (candidates.size() > moves.length) {
            int capacity = Math.max(candidates.size(), moves.length * 2);
            moves = new Step[capacity]; heap = new int[capacity]; categories = new int[capacity];
            ranks = new int[capacity]; tactics = new int[capacity];
        }
        for (Step move : candidates) {
            boolean quiet = MutableOrdering.isQuiet(move);
            if (tacticalOnly && quiet) continue;
            int index = size++, see = quiet || deferPreferred ? 0 : exchange.applyAsInt(move);
            moves[index] = move; heap[index] = index;
            categories[index] = !full ? 0 : move.equals(preferred) ? 4 : quiet ? 2 : see >= 0 ? 3 : 1;
            if (deferPreferred && move.equals(preferred) && first < 0) first = index;
            ranks[index] = full && quiet ? quietRank.applyAsInt(move) : see;
            tactics[index] = quiet ? 0 : tacticalPriority(move);
        }
        remaining = size;
        if (deferPreferred) {
            if (!full) throw new IllegalArgumentException("Preferred staging requires full-search ordering");
            pendingExchange = exchange;
            if (first >= 0) return;
            scoreRemaining(); return;
        }
        for (int i = remaining / 2 - 1; i >= 0; i--) sift(i);
    }

    Step next() {
        if (first >= 0) {
            Step move = moves[first]; moves[first] = null; first = -1;
            remaining--; return move;
        }
        if (pendingExchange != null) scoreRemaining();
        if (remaining == 0) return null;
        int index = heap[0];
        heap[0] = heap[--remaining];
        if (remaining != 0) sift(0);
        Step move = moves[index]; moves[index] = null;
        return move;
    }

    void clear() {
        Arrays.fill(moves, 0, size, null); size = remaining = 0;
        first = -1; pendingExchange = null;
    }

    private void scoreRemaining() {
        remaining = 0;
        for (int i = 0; i < size; i++) {
            Step move = moves[i];
            if (move == null) continue;
            if (!MutableOrdering.isQuiet(move)) {
                int see = pendingExchange.applyAsInt(move);
                ranks[i] = see;
                if (categories[i] != 4) categories[i] = see >= 0 ? 3 : 1;
            }
            heap[remaining++] = i;
        }
        pendingExchange = null;
        for (int i = remaining / 2 - 1; i >= 0; i--) sift(i);
    }

    private boolean better(int a, int b) {
        if (categories[a] != categories[b]) return categories[a] > categories[b];
        if (ranks[a] != ranks[b]) return ranks[a] > ranks[b];
        if (tactics[a] != tactics[b]) return tactics[a] > tactics[b];
        return a < b;
    }
    private void sift(int parent) {
        int index = heap[parent];
        while (parent < remaining / 2) {
            int child = 2 * parent + 1;
            if (child + 1 < remaining && better(heap[child + 1], heap[child])) child++;
            if (!better(heap[child], index)) break;
            heap[parent] = heap[child]; parent = child;
        }
        heap[parent] = index;
    }
    static int tacticalPriority(Step move) {
        int score = move.isAttack() ? 10_000 + 10 * move.victim.getPieceValue() - move.moved.getPieceValue() : 0;
        return move.promotion == null ? score : score + 9_000 + move.promotion.getPieceValue();
    }
}
