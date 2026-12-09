package engine.ai.search;

import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestTranspositionTable {
    private static SearchLimits depth(int depth) { return new SearchLimits(depth, 2_000_000, 120_000); }

    @Test void boundedBucketsVerifyTheWholeKeyEvenOnCollision() {
        TranspositionTable table = new TranspositionTable(1);
        table.store(new TranspositionTable.Entry("a", 1, 10, TranspositionTable.Bound.EXACT, true, List.of()));
        table.store(new TranspositionTable.Entry("b", 1, 20, TranspositionTable.Bound.LOWER, true, List.of()));
        assertEquals(1, table.size());
        assertNull(table.probe("a"));
        assertEquals(20, table.probe("b").score());
        assertEquals(TranspositionTable.Bound.LOWER, table.probe("b").bound());
    }

    @Test void mateScoresAreNormalizedAcrossRootDistancesForBothColours() {
        assertEquals(1_000_990, TranspositionTable.decodeMate(TranspositionTable.encodeMate(1_000_995, 5), 10));
        assertEquals(-1_000_990, TranspositionTable.decodeMate(TranspositionTable.encodeMate(-1_000_995, 5), 10));
        assertEquals(123, TranspositionTable.decodeMate(TranspositionTable.encodeMate(123, 5), 10));
    }

    @Test void scoreBoundsNeedTheCorrectWindowDepthAndHistoryContext() {
        Board root = Board.createStandardBoard();
        var exact = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.EXACT, true, List.of());
        var lower = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.LOWER, true, List.of());
        var upper = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.UPPER, true, List.of());
        assertEquals(25, exact.cutoffScore(root, 3, 0, -100, 100));
        assertNull(lower.cutoffScore(root, 3, 0, -100, 100));
        assertEquals(25, lower.cutoffScore(root, 3, 0, -100, 25));
        assertNull(upper.cutoffScore(root, 3, 0, -100, 100));
        assertEquals(25, upper.cutoffScore(root, 3, 0, 25, 100));
        assertNull(exact.cutoffScore(root, 2, 0, -100, 100));
        Board reversible = play(root, "g1f3");
        assertNull(exact.cutoffScore(reversible, 3, 0, -100, 100));
        var unsafe = new TranspositionTable.Entry("key", 3, 25, TranspositionTable.Bound.EXACT, false, List.of());
        assertNull(unsafe.cutoffScore(root, 3, 0, -100, 100));
    }

    @Test void descriptorsBindToTheNewSnapshotAndPreserveUnderpromotion() {
        Board first = FenUtilities.createGameFromFEN("7k/P7/8/8/8/8/8/7K w - - 0 1");
        Board second = FenUtilities.createGameFromFEN("7k/P7/8/8/8/8/8/7K w - - 0 1");
        Move promotion = Move.MoveFactory.createMove(first, square("a7"), square("a8"), Piece.PieceType.KNIGHT);
        Move rebound = TranspositionTable.StoredMove.of(promotion).bind(second);
        assertNotNull(rebound);
        assertSame(second, rebound.getBoard());
        assertEquals(Piece.PieceType.KNIGHT, ((Move.PawnPromotion) rebound).getPromotionPieceType());
        assertNull(TranspositionTable.StoredMove.of(promotion).bind(Board.createStandardBoard()));
    }

    @Test void keysPreserveCastlingStateAndPieceMoveFlags() {
        Board first = position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, true, false, false),
                new King(Alliance.BLACK, square("g8"), false, false));
        Board second = position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, false, false, false),
                new King(Alliance.BLACK, square("g8"), false, false));
        assertNotEquals(TranspositionTable.key(first), TranspositionTable.key(second));
        Board pawnFirst = position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, false),
                new King(Alliance.BLACK, square("g8"), false, false), new Pawn(Alliance.WHITE, square("e2"), true));
        Board pawnMoved = position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, false),
                new King(Alliance.BLACK, square("g8"), false, false), new Pawn(Alliance.WHITE, square("e2"), false));
        assertNotEquals(TranspositionTable.key(pawnFirst), TranspositionTable.key(pawnMoved));
    }

    @Test void reboundLinesPreserveSnapshotHistoryAndCancellationLeavesTheRootUntouched() {
        Board root = Board.createStandardBoard(), child = play(root, "e2e4");
        Move first = move(root, "e2e4"), second = move(child, "d7d5");
        var stored = List.of(TranspositionTable.StoredMove.of(first), TranspositionTable.StoredMove.of(second));
        List<Move> rebound = TranspositionTable.bindLine(root, stored, () -> {});
        assertEquals(2, rebound.size());
        assertSame(root, rebound.get(0).getBoard());
        Board next = rebound.get(1).getBoard();
        assertSame(root, next.getTransitionMove().getBoard());
        assertSame(rebound.get(0), next.getTransitionMove());
        assertNotNull(next.getEnPassantPawn());
        assertEquals(square("e4"), next.getEnPassantPawn().getPiecePosition());
        assertEquals(FenUtilities.createFENFromGame(child), FenUtilities.createFENFromGame(next));
        Board end = next.currentPlayer().makeMove(rebound.get(1)).getToBoard();
        assertEquals(FenUtilities.createFENFromGame(play(child, "d7d5")), FenUtilities.createFENFromGame(end));
        assertSame(next, end.getTransitionMove().getBoard());
        var checkpoints = new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(java.util.concurrent.CancellationException.class, () -> TranspositionTable.bindLine(root, stored, () -> {
            if (checkpoints.incrementAndGet() == 2) throw new java.util.concurrent.CancellationException("stopped");
        }));
        assertEquals(2, checkpoints.get());
        assertEquals(FenUtilities.START_FEN, FenUtilities.createFENFromGame(root));
        assertNull(TranspositionTable.bindLine(root, List.of(stored.get(1)), () -> {}));
    }

    @TestFactory Stream<DynamicTest> cachedAndUncachedSearchesAgree() {
        return Stream.of(
                new String[]{FenUtilities.START_FEN, "3"},
                new String[]{"3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1", "2"},
                new String[]{"3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1", "2"},
                new String[]{"k7/8/1QK5/8/8/8/8/8 w - - 0 1", "3"},
                new String[]{"7k/P7/8/8/8/8/8/7K w - - 0 1", "2"})
                .map(row -> DynamicTest.dynamicTest(row[0], () -> {
                    Board root = FenUtilities.createGameFromFEN(row[0]);
                    int depth = Integer.parseInt(row[1]);
                    SearchResult plain = new IterativeSearch(false).search(root, depth(depth));
                    SearchResult cached = new IterativeSearch(true).search(root, depth(depth));
                    assertEquals(depth, cached.completedDepth());
                    assertEquals(depth, plain.completedDepth());
                    assertEquals(plain.score(), cached.score());
                    Board cursor = root;
                    for (Move move : cached.principalVariation()) {
                        cursor = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move)).getToBoard();
                    }
                    assertTrue(root.currentPlayer().makeMove(cached.move()).getMoveStatus().isDone());
                }));
    }

    @Test void reversiblePositionsDoNotUseScoreCutoffsNearTheAutomaticDrawThreshold() {
        Board root = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/KR6 w - - 148 75");
        SearchResult cached = new IterativeSearch().search(root, depth(3));
        SearchResult plain = new IterativeSearch(false).search(root, depth(3));
        assertEquals(0, cached.score());
        assertEquals(plain.score(), cached.score());
        assertEquals(0, cached.cacheCutoffs());
    }

    @Test void repetitiveHistoryDoesNotContaminateAnotherSearch() {
        Board repeated = play(Board.createStandardBoard(), "g1f3", "g8f6", "f3g1", "f6g8",
                "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8");
        IterativeSearch engine = new IterativeSearch();
        assertEquals(new IterativeSearch(false).search(repeated, depth(2)).score(), engine.search(repeated, depth(2)).score());
        assertEquals(new IterativeSearch(false).search(Board.createStandardBoard(), depth(2)).score(),
                engine.search(Board.createStandardBoard(), depth(2)).score());
    }

    @Test void realTranspositionsReuseScoresAndStorageRemainsBounded() throws Exception {
        Board root = FenUtilities.createGameFromFEN("6k1/pp6/8/8/8/8/PP6/6K1 w - - 0 1");
        SearchResult plain = new IterativeSearch(false).search(root, depth(5));
        SearchResult cached = new IterativeSearch().search(root, depth(5));
        assertEquals(5, plain.completedDepth());
        assertEquals(5, cached.completedDepth());
        assertEquals(plain.score(), cached.score());
        assertTrue(cached.cacheCutoffs() > 0);
        assertTrue(cached.cacheEntries() <= 16_384);
        Files.writeString(Path.of("target/cache-comparison.txt"), "Uncached: " + plain + "\nCached: " + cached + "\n");
        SearchResult tiny = new IterativeSearch(System::nanoTime, 1).search(root, depth(3));
        assertEquals(1, tiny.cacheEntries());
        assertEquals(new IterativeSearch(false).search(root, depth(3)).score(), tiny.score());
    }
}
