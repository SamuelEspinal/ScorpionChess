package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.play;

class TestBitboardSearch {
    private static IterativeSearch engine(boolean bits, boolean nullMove, boolean lmr, boolean checks) {
        return new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true,
                new SearchOptions(nullMove, lmr, checks, true, bits));
    }
    private static List<Object> signature(SearchResult r) {
        return Arrays.asList(r.move(), r.score(), r.completedDepth(), r.nodes(), r.principalVariation(), r.stopReason(),
                r.cacheHits(), r.cacheCutoffs(), r.cacheEntries(), r.pvsProbes(), r.pvsResearches(), r.aspirationFailLow(),
                r.aspirationFailHigh(), r.nullProbes(), r.nullCutoffs(), r.lmrProbes(), r.lmrResearches());
    }
    private static void same(Board root, SearchLimits limits, boolean nullMove, boolean lmr, boolean checks) {
        String before = FenUtilities.createFENFromGame(root), key = PositionKey.of(root);
        var expected = engine(false, nullMove, lmr, checks).search(root, limits);
        var actual = engine(true, nullMove, lmr, checks).search(root, limits);
        assertEquals(signature(expected), signature(actual), before);
        assertEquals(before, FenUtilities.createFENFromGame(root));
        assertEquals(key, PositionKey.of(root));
        Board cursor = root;
        for (Move descriptor : actual.principalVariation()) {
            Move move = pgn.PgnCodec.rebind(cursor, descriptor);
            var transition = cursor.currentPlayer().makeMove(move);
            assertTrue(transition.getMoveStatus().isDone());
            cursor = transition.getToBoard();
        }
    }

    @Test void allTacticalAndEndgameObjectivesAndExactWorkMatch() throws Exception {
        for (var fixture : PositionBenchmark.fixtures()) {
            for (boolean lmr : List.of(false, true)) {
                assertTrue(PositionBenchmark.run(fixture, engine(true, false, lmr, false)).passed(), fixture.id());
                same(FenUtilities.createGameFromFEN(fixture.fen()), new SearchLimits(fixture.depth(), 2_000_000, 1), false, lmr, false);
            }
        }
    }

    @Test void nativeWorkspaceHandlesNullSearchLmrQuietChecksAndAbandonedIterations() {
        Board root = FenUtilities.createGameFromFEN("r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R w KQkq - 4 4");
        for (boolean nullMove : List.of(false, true)) for (boolean lmr : List.of(false, true)) {
            var limits = new SearchLimits(5, 250_000, 1);
            same(root, limits, nullMove, lmr, false);
            var result = engine(true, nullMove, lmr, false).search(root, limits);
            if (nullMove) assertTrue(result.nullProbes() > 0);
            if (lmr) assertTrue(result.lmrProbes() > 0);
            same(root, new SearchLimits(7, 3001, 1), nullMove, lmr, false);
        }
        same(root, new SearchLimits(4, 5000, 1), false, true, true);
    }

    @Test void fullHistoryDrawDomainsAndMatePrecedenceMatch() {
        Board repeated = play(Board.createStandardBoard(), "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        same(repeated, new SearchLimits(3, 10000, 1), false, true, false);
        for (String fen : List.of("6k1/8/8/8/8/8/P7/6KR w - - 99 51", "6kr/p7/8/8/8/8/8/6K1 b - - 99 51",
                "k7/8/1QK5/8/8/8/8/8 w - - 100 51", "k7/1Q6/2K5/8/8/8/8/8 b - - 150 76",
                "6k1/8/8/8/8/8/P7/6KR w - - 150 76")) {
            same(FenUtilities.createGameFromFEN(fen), new SearchLimits(3, 10000, 1), false, true, false);
        }
    }

    @Test void stopRestrictionsExceptionsAndSubsequentSearchRetainSnapshotOwnership() {
        Board root = Board.createStandardBoard();
        IterativeSearch search = engine(true, false, true, false);
        var limits = new SearchLimits(5, 100000, 1);
        var stopped = new SearchControl();
        stopped.requestStop();
        assertEquals(SearchResult.StopReason.STOP_REQUEST, search.search(root, limits, stopped).stopReason());
        var restricted = search.search(root, new SearchLimits(2, 10000, 1), new SearchControl(null, Set.of("g1f3")));
        assertEquals("g1f3", CoordinateMoveCodec.encode(restricted.move()));
        assertSame(root, restricted.move().getBoard());
        assertThrows(CancellationException.class, () -> search.search(root, limits,
                new SearchControl(r -> { throw new CancellationException(); }, null)));
        same(root, new SearchLimits(3, 10000, 1), false, true, false);
        Thread.currentThread().interrupt();
        try { assertThrows(CancellationException.class, () -> search.search(root, limits)); }
        finally { Thread.interrupted(); }
        assertEquals(FenUtilities.START_FEN, FenUtilities.createFENFromGame(root));
    }

    @Test void trustedSnapshotsDoNotRoundTripThroughTheNarrowerFenInputValidator() {
        Board.Builder builder = new Board.Builder().setMoveMaker(engine.Alliance.WHITE).setClocks(0, Integer.MAX_VALUE);
        FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/R6K w - - 0 1").getAllPieces().forEach(builder::setPiece);
        Board root = builder.build();
        var position = new BitboardPosition(root);
        assertSame(root, position.snapshot());
        assertTrue(position.hasLegalMove());
        same(root, new SearchLimits(1, 1, 1), false, true, false);
    }

    @Test void snapshotOnlyPieceFlagsRemainAuthoritative() {
        var white = engine.Alliance.WHITE;
        Board.Builder builder = new Board.Builder().setMoveMaker(white).setClocks(0, 1);
        builder.setPiece(new engine.pieces.King(white, 62, false, true, false, false));
        builder.setPiece(new engine.pieces.Rook(white, 61, false));
        builder.setPiece(new engine.pieces.Pawn(white, 52, false));
        builder.setPiece(new engine.pieces.King(engine.Alliance.BLACK, 6, false, false, false, false));
        Board root = builder.build();
        var position = new BitboardPosition(root);
        assertSame(root, position.snapshot());
        assertTrue(position.snapshot().whitePlayer().isCastled());
        assertFalse(position.legalMoves().stream().anyMatch(m -> CoordinateMoveCodec.encode(m).equals("e2e4")));
        same(root, new SearchLimits(3, 20000, 1), false, true, false);
    }

    @Test void acceptedSetupPositionsCanExceedReachablePromotionInventories() {
        Board root = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/QQQQQQQQ/QQQQQQQK b - - 0 1");
        var position = new BitboardPosition(root);
        assertEquals(root.currentPlayer().getLegalMoves().stream().anyMatch(m -> root.currentPlayer().makeMove(m).getMoveStatus().isDone()), position.hasLegalMove());
        same(root, new SearchLimits(2, 1000, 1), false, true, false);
    }
}
