package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.play;

class TestSafeTranspositions {
    private static SearchOptions options(boolean retained) { return new SearchOptions(false, false, false, true, true, true, retained); }
    private static IterativeSearch engine(boolean retained, int capacity) {
        return new IterativeSearch(() -> 0L, capacity, true, true, true, 4096, true, true, options(retained));
    }
    private static MutablePosition.Node node(Board board) { return new MutablePosition(board, true).root; }
    private static MutableTable.Entry entry(MutablePosition.Node node, int depth, int score, MutableTable.Bound bound) {
        return new MutableTable.Entry(node.numericKey(true), depth, score, bound, node.halfmove == 0, List.of(), node.history, node.halfmove);
    }
    private static Board clocks(Board source, int halfmove) {
        Board.Builder builder = new Board.Builder().setMoveMaker(source.currentPlayer().getAlliance()).setClocks(halfmove, source.getFullMoveNumber());
        source.getAllPieces().forEach(builder::setPiece); return builder.build();
    }
    @Test void matchingFullReversibleHistoryAllowsScoresAndDifferentHistoryOrClockRejectsThem() {
        Board board = play(Board.createStandardBoard(), "g1f3", "g8f6", "f3g1", "f6g8");
        var original = node(board); var identical = node(board); var detached = node(clocks(board, board.getHalfMoveClock()));
        assertEquals(original.numericKey(true), detached.numericKey(true));
        var stored = entry(original, 3, 123, MutableTable.Bound.EXACT);
        assertEquals(123, stored.cutoffScore(identical, 3, 0, -1000, 1000));
        assertEquals(MutableTable.Rejection.HISTORY, stored.rejection(detached, 3, 0, -1000, 1000));
        var clockChanged = node(clocks(board, 99));
        assertEquals(original.numericKey(true), clockChanged.numericKey(true));
        assertEquals(MutableTable.Rejection.CLOCK, stored.rejection(clockChanged, 3, 0, -1000, 1000));
        var legacy = new MutableTable.Entry(MutableTable.key(original), 3, 123, MutableTable.Bound.EXACT, false, List.of());
        assertEquals(MutableTable.Rejection.HISTORY, legacy.rejection(original, 3, 0, -1000, 1000));
    }
    @Test void exactStateVerificationSurvivesBucketAndNumericHashCollisions() {
        var first = node(Board.createStandardBoard()); var other = node(play(Board.createStandardBoard(), "e2e4"));
        var a = first.numericKey(true); var b = other.numericKey(true);
        var collision = new MutableTable.NumericKey(a.hash(), b.position(), b.firstFlags(), b.kingFlags(), b.threatContext(), b.evasionChecks(), b.counterGuard());
        assertEquals(a.hashCode(), collision.hashCode()); assertNotEquals(a, collision);
        var table = new MutableTable(1); table.store(entry(first, 3, 123, MutableTable.Bound.EXACT));
        assertNotNull(table.probe(a)); assertNull(table.probe(collision)); assertNull(table.probe(b));
        table.store(entry(other, 3, -456, MutableTable.Bound.EXACT));
        assertEquals(1, table.size()); assertNull(table.probe(a)); assertNotNull(table.probe(b));
    }
    @Test void retainedMovesNearCounterOverflowCannotUseOrdinaryCounterEntries() {
        Board original = Board.createStandardBoard();
        Board.Builder builder = new Board.Builder().setMoveMaker(original.currentPlayer().getAlliance()).setClocks(0,Integer.MAX_VALUE);
        original.getAllPieces().forEach(builder::setPiece);
        var ordinary = node(original); var maximum = node(builder.build());
        var table = new MutableTable(1); table.store(entry(ordinary,3,123,MutableTable.Bound.EXACT));
        assertEquals(0,ordinary.numericKey(true).counterGuard());
        assertEquals(Integer.MAX_VALUE,maximum.numericKey(true).counterGuard());
        assertNull(table.probe(maximum.numericKey(true)));
    }
    @Test void depthBoundsAndBothMateDistancesRemainEligibleOnlyUnderTheirOriginalContracts() {
        var root = node(Board.createStandardBoard());
        assertEquals(MutableTable.Rejection.DEPTH, entry(root, 4, 30, MutableTable.Bound.EXACT).rejection(root, 3, 0, -100, 100));
        assertEquals(MutableTable.Rejection.WINDOW, entry(root, 3, 30, MutableTable.Bound.LOWER).rejection(root, 3, 0, -100, 100));
        assertEquals(30, entry(root, 3, 30, MutableTable.Bound.LOWER).cutoffScore(root, 3, 0, -100, 20));
        assertEquals(MutableTable.Rejection.WINDOW, entry(root, 3, -30, MutableTable.Bound.UPPER).rejection(root, 3, 0, -100, 100));
        assertEquals(-30, entry(root, 3, -30, MutableTable.Bound.UPPER).cutoffScore(root, 3, 0, -20, 100));
        for (int sign : new int[]{-1,1}) {
            int score = sign * 1_000_998;
            var stored = entry(root, 3, MutableTable.encodeMate(score, 2), MutableTable.Bound.EXACT);
            assertEquals(sign * 1_000_995, stored.cutoffScore(root, 3, 5, -2_000_000, 2_000_000));
        }
    }
    @Test void rebindingAndCheckpointFailuresUnwindTheWorkspaceExactly() {
        var root = node(Board.createStandardBoard()); var hash = root.numericKey(true);
        var line = List.of(new MutableTable.StoredMove(52,36,engine.pieces.Piece.PieceType.QUEEN),
                new MutableTable.StoredMove(12,28,engine.pieces.Piece.PieceType.QUEEN),
                new MutableTable.StoredMove(60,4,engine.pieces.Piece.PieceType.QUEEN));
        assertNull(MutableTable.bindLine(root, line, () -> {}));
        assertSame(root,root.owner.active); assertEquals(hash,root.numericKey(true));
        int[] calls = {0};
        assertThrows(CancellationException.class, () -> MutableTable.bindLine(root,line,() -> { if (++calls[0] == 2) throw new CancellationException(); }));
        assertSame(root,root.owner.active); assertEquals(hash,root.numericKey(true));
    }
    @Test void numericKeysMatchIndependentLoadsAndRestoreAllFlagsThroughSpecialMoves() {
        for (String fen : List.of(FenUtilities.START_FEN, "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
                "6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1", "8/k1P5/2K5/8/8/8/8/8 w - - 0 1",
                "8/8/8/8/8/2k5/K1p5/8 b - - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen); var root = node(board); var key = root.numericKey(true);
            for (var move : root.currentPlayer().getLegalMoves()) {
                var child = root.child(move); if (child == null) continue;
                Board expected = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board,move.coordinate())).getToBoard();
                root.owner.enter(child);
                try {
                    assertEquals(child.recomputedFlagHash(),child.incrementalFlagHash());
                    assertEquals(node(expected).numericKey(true),child.numericKey(true),fen+" "+move.coordinate());
                } finally { root.owner.leave(child); }
                assertEquals(key,root.numericKey(true)); assertEquals(root.recomputedFlagHash(),root.incrementalFlagHash());
            }
        }
    }
    @Test void fixedDepthScoresAndTacticalObjectivesAgreeWithNoTableSearch() throws Exception {
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen()); var limits = new SearchLimits(fixture.depth(), 2_000_000, Long.MAX_VALUE);
            SearchResult expected = engine(false,0).search(board,limits), actual = engine(false,16384).search(board,limits);
            assertEquals(expected.completedDepth(),actual.completedDepth(),fixture.id()); assertEquals(expected.score(),actual.score(),fixture.id());
            assertTrue(PositionBenchmark.run(fixture,engine(false,16384)).passed(),fixture.id());
        }
    }
    @Test void retainedScoresRebindAcrossSearchesAndMovesWithoutRestrictedRootPoisoning() {
        Board root = Board.createStandardBoard(); var limits = new SearchLimits(3, 200000, Long.MAX_VALUE); var engine = engine(true,16384);
        var first = engine.search(root,limits); var repeated = engine.search(root,limits);
        assertEquals(first.score(),repeated.score()); assertEquals(first.move(),repeated.move()); assertTrue(repeated.nodes() < first.nodes());
        Board child = root;
        for (Move move : first.principalVariation().subList(0,2)) child = child.currentPlayer().makeMove(pgn.PgnCodec.rebind(child,move)).getToBoard();
        var fresh = engine(false,16384).search(child,new SearchLimits(2,100000,Long.MAX_VALUE));
        var retained = engine.search(child,new SearchLimits(2,100000,Long.MAX_VALUE));
        assertEquals(fresh.score(),retained.score()); assertEquals(2,retained.completedDepth()); assertSame(child,retained.move().getBoard());
        var restricted = engine(true,16384);
        restricted.search(root,limits,new SearchControl(null,Set.of("a2a3"),options(true)));
        var after = restricted.search(root,limits);
        assertEquals(first.score(),after.score()); assertEquals(first.move(),after.move());
    }
    @Test void retainedCompletedScoresCannotBypassExpiredRequestsOrStop() {
        Board root = Board.createStandardBoard(); var search = engine(true,16384);
        search.search(root,new SearchLimits(3,200000,Long.MAX_VALUE));
        var expired = search.search(root,new SearchLimits(3,Long.MAX_VALUE,1).afterElapsedNanos(1_000_000));
        assertEquals(SearchResult.StopReason.TIME_LIMIT,expired.stopReason());
        assertEquals(0,expired.completedDepth()); assertNull(expired.score()); assertTrue(expired.principalVariation().isEmpty());
        assertEquals(0,expired.cacheHits()); assertEquals(0,expired.cacheCutoffs()); assertTrue(expired.cacheEntries()>0);
        assertSame(root,expired.move().getBoard()); assertTrue(root.currentPlayer().makeMove(expired.move()).getMoveStatus().isDone());
        var control = new SearchControl(null,null,options(true)); control.requestStop();
        var stopped = search.search(root,new SearchLimits(3,200000,Long.MAX_VALUE),control);
        assertEquals(SearchResult.StopReason.STOP_REQUEST,stopped.stopReason()); assertEquals(0,stopped.completedDepth()); assertNull(stopped.score());
    }
    @Test void retainedBucketsStayLegalAndIsolatedUnderConcurrentRequests() throws Exception {
        var shared = engine(true,16384); Board first = Board.createStandardBoard(), second = play(first,"e2e4");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> shared.search(first,new SearchLimits(3,200000,Long.MAX_VALUE)));
            var b = pool.submit(() -> shared.search(second,new SearchLimits(3,200000,Long.MAX_VALUE)));
            for (var pair : List.of(Map.entry(first,a.get(30,TimeUnit.SECONDS)),Map.entry(second,b.get(30,TimeUnit.SECONDS)))) {
                assertSame(pair.getKey(),pair.getValue().move().getBoard());
                assertTrue(pair.getKey().currentPlayer().makeMove(pair.getValue().move()).getMoveStatus().isDone());
                assertEquals(engine(false,0).search(pair.getKey(),new SearchLimits(3,200000,Long.MAX_VALUE)).score(),pair.getValue().score());
            }
        } finally { pool.shutdownNow(); }
    }
    @Test void sessionResetAndCapturedOptionChangesDropRetainedState() {
        var session = new SearchSession(); Board board = Board.createStandardBoard(); var limits = new SearchLimits(3,200000,Long.MAX_VALUE);
        var control = new SearchControl(null,null,options(true));
        var first = session.search(board,limits,control); var warm = session.search(board,limits,control);
        assertTrue(warm.nodes()<first.nodes()); session.reset();
        assertEquals(first.nodes(),session.search(board,limits,control).nodes());
        var changed = new SearchOptions(false,false,false,false,true,true,true);
        session.search(board,limits,new SearchControl(null,null,changed));
        assertEquals(first.nodes(),session.search(board,limits,control).nodes());
    }
}
