package engine.Player.ai;

import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestPawnStructureCache {
    private static Board board(Piece... pieces) {
        Board.Builder builder = new Board.Builder().setPiece(new King(Alliance.WHITE, square("h1"), false, false))
                .setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        for (Piece piece : pieces) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static void verify(Board board, PawnStructureCache cache) {
        var facts = cache.get(board);
        for (var player : List.of(board.whitePlayer(), board.blackPlayer())) {
            assertEquals(PawnStructureAnalyzer.get().pawnStructureScore(player), PawnStructureAnalyzer.get().pawnStructureScore(player, facts));
            assertEquals(PassedPawnAnalyzer.score(player), PassedPawnAnalyzer.score(player, facts));
            for (var piece : player.getActivePieces()) {
                assertEquals(PassedPawnAnalyzer.isEligible(player, piece), PassedPawnAnalyzer.isEligible(player, piece, facts));
            }
        }
        assertTrue(cache.size() <= cache.capacity());
    }

    @Test void enemyPawnPairsAndColourReflectionsMatchTheLegacyScans() {
        PawnStructureCache cache = new PawnStructureCache(17);
        for (int own = 8; own < 56; own++) {
            for (int enemy = 8; enemy < 56; enemy++) {
                if (own == enemy) continue;
                verify(board(new Pawn(Alliance.WHITE, own), new Pawn(Alliance.BLACK, enemy)), cache);
                verify(board(new Pawn(Alliance.BLACK, own ^ 56), new Pawn(Alliance.WHITE, enemy ^ 56)), cache);
            }
        }
    }

    @Test void friendlyPawnPairsAndInvalidRanksPreserveSupportAndFrontmostRules() {
        PawnStructureCache cache = new PawnStructureCache(17);
        for (int first = 8; first < 56; first++) {
            for (int second = first + 1; second < 56; second++) {
                verify(board(new Pawn(Alliance.WHITE, first), new Pawn(Alliance.WHITE, second)), cache);
                verify(board(new Pawn(Alliance.BLACK, first ^ 56), new Pawn(Alliance.BLACK, second ^ 56)), cache);
            }
        }
        verify(board(new Pawn(Alliance.WHITE, square("a8")), new Pawn(Alliance.WHITE, square("a6")),
                new Pawn(Alliance.BLACK, square("b8")), new Pawn(Alliance.WHITE, square("c1"))), cache);
        verify(board(new Pawn(Alliance.BLACK, square("a1")), new Pawn(Alliance.BLACK, square("a3")),
                new Pawn(Alliance.WHITE, square("b1")), new Pawn(Alliance.BLACK, square("c8"))), cache);
        verify(position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, false),
                new King(Alliance.BLACK, square("g8"), false, false), new Pawn(Alliance.WHITE, square("h1")),
                new Pawn(Alliance.BLACK, square("h8"))), cache); // Signed high-bit key remains exact, even for invalid pawn ranks.
    }

    @Test void hashCollisionsCompareFullKeysAndReplacementStaysBounded() {
        assertThrows(IllegalArgumentException.class, () -> new PawnStructureCache(0));
        assertThrows(IllegalArgumentException.class, () -> new PawnStructureCache(-1));
        PawnStructureCache cache = new PawnStructureCache(1);
        Board first = board(new Pawn(Alliance.WHITE, 0)), second = board(new Pawn(Alliance.WHITE, 32));
        assertEquals(PawnStructureCache.Key.of(first).hashCode(), PawnStructureCache.Key.of(second).hashCode());
        assertNotEquals(PawnStructureCache.Key.of(first), PawnStructureCache.Key.of(second));
        var original = cache.get(first);
        assertEquals(0, original.white().passers());
        assertNotEquals(original, cache.get(second));
        assertEquals(original, cache.get(first));
        assertEquals(1, cache.size());
        assertEquals(3, cache.misses());
        assertEquals(0, cache.hits());
    }

    @Test void identicalPawnsReuseFactsButLiveKingMaterialBlockerAndPathTermsStillChange() {
        PawnStructureCache cache = new PawnStructureCache(16);
        var evaluator = StandardBoardEvaluator.get();
        var root = FenUtilities.createGameFromFEN("7k/8/3P4/2P5/8/8/8/7K w - - 13 22");
        var facts = cache.get(root);
        var initial = evaluator.breakdown(root, 0, facts);
        for (String fen : List.of("7k/8/3P4/2P1K3/8/8/8/8 w - - 13 22",
                "7k/3n4/3P4/2P5/8/8/8/7K w - - 13 22", "q6k/8/3P4/2P5/8/8/8/7K w - - 13 22",
                "7k/R7/3P4/2P5/8/8/8/7K w - - 13 22", "7k/8/3P4/2P5/8/8/8/7K b - - 13 22",
                "7k/8/3P4/2P5/8/8/8/7K w - - 150 76")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            String before = FenUtilities.createFENFromGame(board);
            assertSame(facts, cache.get(board));
            assertEquals(evaluator.breakdown(board, 0), evaluator.breakdown(board, 0, facts));
            assertEquals(before, FenUtilities.createFENFromGame(board));
        }
        var kingMoved = FenUtilities.createGameFromFEN("7k/8/3P4/2P1K3/8/8/8/8 w - - 13 22");
        var blocked = FenUtilities.createGameFromFEN("7k/3n4/3P4/2P5/8/8/8/7K w - - 13 22");
        assertNotEquals(initial.white().pawnKingDistance(), evaluator.breakdown(kingMoved, 0, facts).white().pawnKingDistance());
        assertNotEquals(initial.white().passedPawns(), evaluator.breakdown(blocked, 0, facts).white().passedPawns());
    }

    @Test void enPassantAndCastlingRightsStayOutsidePawnFacts() {
        PawnStructureCache cache = new PawnStructureCache(16);
        var evaluator = StandardBoardEvaluator.get();
        for (String[] pair : List.of(
                new String[]{"6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1", "6k1/8/8/3pP3/8/8/8/6K1 w - - 0 1"},
                new String[]{"k7/8/3P4/2P5/8/8/8/4K2R w K - 0 1", "k7/8/3P4/2P5/8/8/8/4K2R w - - 0 1"})) {
            Board first = FenUtilities.createGameFromFEN(pair[0]), second = FenUtilities.createGameFromFEN(pair[1]);
            var facts = cache.get(first);
            assertSame(facts, cache.get(second));
            assertEquals(evaluator.breakdown(first, 0), evaluator.breakdown(first, 0, facts));
            assertEquals(evaluator.breakdown(second, 0), evaluator.breakdown(second, 0, facts));
        }
    }

    @Test void pawnMovesCapturesPromotionsAndUndoSelectTheCorrectKey() {
        PawnStructureCache cache = new PawnStructureCache(32);
        for (String[] pair : List.of(new String[]{FenUtilities.START_FEN, "e2e4"},
                new String[]{"6k1/8/8/3p4/8/8/8/3R2K1 w - - 0 1", "d1d5"},
                new String[]{"6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1", "e5d6"},
                new String[]{"7k/P7/8/8/8/8/8/7K w - - 0 1", "a7a8"})) {
            Board root = FenUtilities.createGameFromFEN(pair[0]);
            var facts = cache.get(root);
            Move move = move(root, pair[1]);
            var transition = root.currentPlayer().makeMove(move);
            assertTrue(transition.getMoveStatus().isDone());
            Board child = transition.getToBoard();
            assertNotEquals(PawnStructureCache.Key.of(root), PawnStructureCache.Key.of(child));
            verify(child, cache);
            assertSame(root, child.currentPlayer().unMakeMove(move).getToBoard());
            assertEquals(facts, cache.get(root), "Undo must match even when a colliding child evicted the root entry");
        }
    }

    @Test void independentCachesDoNotShareStatsAndCancellationDoesNotPublishEntries() {
        PawnStructureCache first = new PawnStructureCache(1), second = new PawnStructureCache(1);
        first.get(Board.createStandardBoard());
        first.get(Board.createStandardBoard());
        assertEquals(1, first.hits());
        assertEquals(0, second.hits());
        assertEquals(0, second.size());
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> second.get(Board.createStandardBoard()));
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(0, second.misses());
        } finally { Thread.interrupted(); }
    }

    @Test void seededPlayoutsKeepEveryEvaluationComponentEqual() {
        var evaluator = StandardBoardEvaluator.get();
        PawnStructureCache cache = new PawnStructureCache(31);
        Board board = Board.createStandardBoard();
        Random random = new Random(1206);
        for (int ply = 0; ply < 100; ply++) {
            var facts = cache.get(board);
            assertEquals(evaluator.breakdown(board, 0), evaluator.breakdown(board, 0, facts));
            Board current = board;
            var legal = current.currentPlayer().getLegalMoves().stream()
                    .filter(move -> current.currentPlayer().makeMove(move).getMoveStatus().isDone()).toList();
            if (legal.isEmpty()) break;
            board = current.currentPlayer().makeMove(legal.get(random.nextInt(legal.size()))).getToBoard();
        }
    }

    @Test void searchScoresNodesAndLinesMatchWithPawnCacheDisabledTinyOrEnabled() throws Exception {
        List<String> report = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            SearchLimits limits = new SearchLimits(fixture.depth(), 200000, 1);
            var before = new IterativeSearch(() -> 0L, 16384, true, true, true, 0).search(board, limits);
            for (int capacity : new int[]{1, 4096}) {
                var engine = new IterativeSearch(() -> 0L, 16384, true, true, true, capacity);
                SearchResult after = engine.search(board, limits), repeated = engine.search(board, limits);
                assertEquals(before.score(), after.score(), fixture.id());
                assertEquals(before.nodes(), after.nodes(), fixture.id());
                assertEquals(before.principalVariation(), after.principalVariation(), fixture.id());
                assertEquals(before.completedDepth(), after.completedDepth());
                assertEquals(before.stopReason(), after.stopReason());
                assertEquals(after.nodes(), repeated.nodes());
                assertEquals(after.principalVariation(), repeated.principalVariation());
                report.add(fixture.id() + " | pawn capacity=" + capacity + " | nodes=" + after.nodes() + " | score=" + after.score());
            }
        }
        Files.write(Path.of("target/pawn-cache-comparison.txt"), report);
    }
}
