package engine.ai.search;

import engine.board.Board;
import pgn.FenUtilities;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestMutableMovePicker {
    @Test void preferredStageDefersSeeAndFreezesQuietRanksAcrossADeeperSubtree() {
        for (String fen : List.of(FenUtilities.START_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "1r5k/P7/8/8/8/8/8/7K w - - 0 1")) {
            var board = new MutablePosition(FenUtilities.createGameFromFEN(fen)).root;
            var moves = board.currentPlayer().getLegalMoves();
            for (var preferred : moves) {
                var order = new MutableOrdering(true); var scores = new IdentityHashMap<MutablePosition.Step,Integer>();
                for (int i = 0; i < moves.size(); i++) scores.put(moves.get(i), i % 5 - 2);
                var expected = order.ordered(board,preferred,2,MutableMovePicker::tacticalPriority,scores::get,null);
                var estimates = new java.util.concurrent.atomic.AtomicInteger(); var picker = new MutableMovePicker();
                picker.prepare(moves,preferred,true,false,m -> { estimates.incrementAndGet(); return scores.get(m); },m -> order.priority(m,2),true);
                assertEquals(0,estimates.get()); assertEquals(expected.get(0),picker.next()); assertEquals(0,estimates.get());
                for (var move : moves) if (MutableOrdering.isQuiet(move)) order.recordCutoff(move,8,2);
                assertEquals(expected.subList(1,expected.size()),drain(picker));
                assertEquals(moves.stream().filter(m -> !MutableOrdering.isQuiet(m) && m != preferred).count(),estimates.get());
                estimates.set(0);
                picker.prepare(moves,preferred,true,false,m -> { estimates.incrementAndGet(); return scores.get(m); },m -> 0,true);
                assertEquals(preferred,picker.next()); picker.clear();
                assertEquals(0,estimates.get()); assertNull(picker.next());
            }
        }
    }

    @Test void fullAndQuietSelectionMatchStableLegacySortIncludingTiesAndPromotions() {
        var picker = new MutableMovePicker(); Random random = new Random(20261211);
        for (String fen : List.of(FenUtilities.START_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "1r5k/P7/8/8/8/8/8/7K w - - 0 1", "6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1")) {
            var board = new MutablePosition(FenUtilities.createGameFromFEN(fen)).root;
            List<MutablePosition.Step> moves = board.currentPlayer().getLegalMoves();
            for (int repeat = 0; repeat < 12; repeat++) {
                var order = new MutableOrdering(true); var scores = new IdentityHashMap<MutablePosition.Step,Integer>();
                for (var move : moves) {
                    scores.put(move, random.nextInt(5) - 2);
                    if (MutableOrdering.isQuiet(move) && random.nextBoolean()) order.recordCutoff(move, 1 + random.nextInt(6), 2);
                }
                var preferred = repeat % 3 == 0 ? null : moves.get(random.nextInt(moves.size()));
                var counter = moves.get(random.nextInt(moves.size()));
                var expected = order.ordered(board, preferred, 2, MutableMovePicker::tacticalPriority, scores::get, counter);
                picker.prepare(moves, preferred, true, false, scores::get, move -> order.priority(move, 2, counter));
                // Simulate a deeper subtree changing history after this node's ranks were established.
                for (var move : moves) if (MutableOrdering.isQuiet(move)) order.recordCutoff(move, 8, 2);
                assertEquals(expected, drain(picker));
                for (boolean tacticalOnly : new boolean[]{false,true}) {
                    var quiet = moves.stream().filter(m -> !tacticalOnly || !MutableOrdering.isQuiet(m))
                            .sorted(Comparator.comparingInt((MutablePosition.Step m) -> MutableOrdering.isQuiet(m) ? 0 : scores.get(m))
                                    .thenComparingInt(MutableMovePicker::tacticalPriority).reversed()).toList();
                    picker.prepare(moves, null, false, tacticalOnly, scores::get, move -> 0);
                    assertEquals(quiet, drain(picker));
                }
            }
        }
    }

    @Test void bufferGrowthEarlyCutoffAndReuseDoNotDuplicateOrRetainCandidates() {
        var moves = new MutablePosition(Board.createStandardBoard()).root.currentPlayer().getLegalMoves();
        var many = new ArrayList<MutablePosition.Step>();
        for (int i = 0; i < 20; i++) many.addAll(moves);
        var picker = new MutableMovePicker();
        picker.prepare(many, null, false, false, move -> 0, move -> 0);
        assertSame(many.get(0), picker.next()); picker.clear(); assertNull(picker.next());
        picker.prepare(moves, null, false, false, move -> 0, move -> 0);
        assertEquals(moves, drain(picker)); assertNull(picker.next());
    }

    private static List<MutablePosition.Step> drain(MutableMovePicker picker) {
        List<MutablePosition.Step> result = new ArrayList<>();
        for (MutablePosition.Step move; (move = picker.next()) != null;) result.add(move);
        picker.clear(); return result;
    }
}
