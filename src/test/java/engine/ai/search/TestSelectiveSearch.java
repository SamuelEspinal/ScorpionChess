package engine.ai.search;

import engine.board.*;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestSelectiveSearch {
    private static IterativeSearch engine(boolean nullMove, boolean lmr) {
        return new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true, new SearchOptions(nullMove, lmr));
    }
    @Test void nullSnapshotPreservesPiecesRightsAndOriginalWhileClearingEpAndSyntheticHistory() {
        Board root = Board.createStandardBoard();
        root = root.currentPlayer().makeMove(CoordinateMoveCodec.decode(root, "e2e4")).getToBoard();
        String before = FenUtilities.createFENFromGame(root);
        Board synthetic = SelectiveSearchPolicy.nullSnapshot(root);
        assertEquals(root.currentPlayer().getOpponent().getAlliance(), synthetic.currentPlayer().getAlliance());
        assertEquals(root.getCastlingRights(), synthetic.getCastlingRights());
        assertNull(synthetic.getEnPassantPawn());
        assertEquals(0, synthetic.getHalfMoveClock());
        assertEquals(Move.MoveFactory.getNullMove(), synthetic.getTransitionMove());
        assertEquals(1, PositionKey.occurrences(synthetic));
        for (int square = 0; square < 64; square++) assertSame(root.getPiece(square), synthetic.getPiece(square));
        assertEquals(before, FenUtilities.createFENFromGame(root));
        assertNotNull(root.getEnPassantPawn());
    }

    @Test void nullGuardsRejectRootCheckSparseEpRepetitionAndDrawOrMateHorizons() {
        Board start = Board.createStandardBoard();
        assertTrue(SelectiveSearchPolicy.nullEligible(start, 4, 1, 0, 1));
        assertFalse(SelectiveSearchPolicy.nullEligible(start, 4, 0, 0, 1));
        assertFalse(SelectiveSearchPolicy.nullEligible(start, 3, 1, 0, 1));
        assertFalse(SelectiveSearchPolicy.nullEligible(start, 4, 1, -10, 10));
        assertFalse(SelectiveSearchPolicy.nullEligible(start, 4, 1, 1_000_000, 1_000_001));
        for (String fen : List.of("8/5k2/8/3P4/8/3K4/8/8 w - - 0 1",
                "4k3/8/8/8/8/8/4r3/4K3 w - - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 87 1")) {
            assertFalse(SelectiveSearchPolicy.nullEligible(FenUtilities.createGameFromFEN(fen), 4, 1, 0, 1), fen);
        }
        Board ep = start.currentPlayer().makeMove(CoordinateMoveCodec.decode(start, "e2e4")).getToBoard();
        assertFalse(SelectiveSearchPolicy.nullEligible(ep, 4, 1, 0, 1));
        Board repeated = start;
        for (String move : List.of("g1f3", "g8f6", "f3g1", "f6g8")) {
            repeated = repeated.currentPlayer().makeMove(CoordinateMoveCodec.decode(repeated, move)).getToBoard();
        }
        assertFalse(SelectiveSearchPolicy.nullEligible(repeated, 4, 1, 0, 1));
    }

    @Test void hypotheticalDrawHistoryNeverOverridesRealTerminalRules() {
        Board repeated = Board.createStandardBoard();
        for (int cycle = 0; cycle < 4; cycle++) for (String move : List.of("g1f3", "g8f6", "f3g1", "f6g8")) {
            repeated = repeated.currentPlayer().makeMove(CoordinateMoveCodec.decode(repeated, move)).getToBoard();
        }
        assertEquals(GameResult.Reason.FIVEFOLD_REPETITION, GameResult.forBoard(repeated).reason());
        assertFalse(GameResult.forSearchWithoutHistory(repeated).isTerminal());
        Board clock = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/P7/6K1 w - - 150 76");
        assertEquals(GameResult.Reason.SEVENTY_FIVE_MOVE, GameResult.forBoard(clock).reason());
        assertFalse(GameResult.forSearchWithoutHistory(clock).isTerminal());
        Board mate = FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/8/8 b - - 150 76");
        assertEquals(GameResult.Reason.CHECKMATE, GameResult.forSearchWithoutHistory(mate).reason());
        Board bare = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/7K w - - 150 76");
        assertEquals(GameResult.Reason.INSUFFICIENT_MATERIAL, GameResult.forSearchWithoutHistory(bare).reason());
    }

    @Test void reductionProtectsEarlyPawnKingCapturePromotionCastleAndCheckMoves() {
        Board board = Board.createStandardBoard();
        Move knight = CoordinateMoveCodec.decode(board, "g1f3"), pawn = CoordinateMoveCodec.decode(board, "e2e4");
        Board knightChild = board.currentPlayer().makeMove(knight).getToBoard();
        assertTrue(SelectiveSearchPolicy.reduce(board, knight, knightChild, 3, 1, 5, 0, 1));
        assertFalse(SelectiveSearchPolicy.reduce(board, knight, knightChild, 3, 0, 5, 0, 1));
        assertFalse(SelectiveSearchPolicy.reduce(board, knight, knightChild, 3, 1, 4, 0, 1));
        assertFalse(SelectiveSearchPolicy.reduce(board, pawn, board.currentPlayer().makeMove(pawn).getToBoard(), 3, 1, 5, 0, 1));
        Board checking = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/R6K w - - 0 1");
        Move check = CoordinateMoveCodec.decode(checking, "a1a8");
        assertFalse(SelectiveSearchPolicy.reduce(checking, check, checking.currentPlayer().makeMove(check).getToBoard(), 4, 1, 8, 0, 1));
        for (String[] fixture : List.of(
                new String[]{"7k/8/8/8/8/8/n7/R6K w - - 0 1", "a1a2"},
                new String[]{"7k/P7/8/8/8/8/8/7K w - - 0 1", "a7a8n"},
                new String[]{"4k3/8/8/8/8/8/8/4K2R w K - 0 1", "e1g1"},
                new String[]{"4r2k/8/8/8/8/8/3R4/4K3 w - - 0 1", "d2e2"},
                new String[]{"7k/8/8/8/8/8/8/7K w - - 0 1", "h1g1"})) {
            Board root = FenUtilities.createGameFromFEN(fixture[0]);
            Move move = CoordinateMoveCodec.decode(root, fixture[1]);
            var transition = root.currentPlayer().makeMove(move);
            assertTrue(transition.getMoveStatus().isDone());
            assertFalse(SelectiveSearchPolicy.reduce(root, move, transition.getToBoard(), 4, 1, 8, 0, 1));
        }
    }

    @Test void optionsPreserveTacticalCorpusObjectivesAndLegalPrincipalVariations() throws Exception {
        List<String> report = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) {
            for (boolean lmr : List.of(false, true)) {
                var sample = PositionBenchmark.run(fixture, engine(false, lmr));
                assertTrue(sample.passed(), fixture.id() + " LMR=" + lmr + " " + sample);
            }
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            var limits = new SearchLimits(Math.max(3, fixture.depth()), 2000000, 1);
            var reference = engine(false, false).search(board, limits);
            for (var options : List.of(new SearchOptions(true, false), new SearchOptions(false, true), new SearchOptions(true, true))) {
                var result = engine(options.nullMove(), options.lateReductions()).search(board, limits);
                assertEquals(reference.completedDepth(), result.completedDepth(), fixture.id());
                assertEquals(reference.score(), result.score(), fixture.id());
                Board cursor = board;
                for (Move descriptor : result.principalVariation()) {
                    Move move = pgn.PgnCodec.rebind(cursor, descriptor);
                    var transition = cursor.currentPlayer().makeMove(move);
                    assertTrue(transition.getMoveStatus().isDone());
                    cursor = transition.getToBoard();
                }
                report.add(fixture.id() + " " + options + " score=" + result.score() + " nodes=" + result.nodes());
            }
        }
        Files.write(Path.of("target/selective-corpus.txt"), report);
    }

    @Test void realSearchExercisesScoutsAndPreservesLastIterationOnBudgetStop() throws Exception {
        List<String> report = new ArrayList<>();
        long nullProbes = 0, reductions = 0, researches = 0;
        for (String fen : List.of("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1",
                "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R w KQkq - 4 4",
                "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 6")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var result = engine(true, true).search(board, new SearchLimits(5, 2000000, 1));
            assertEquals(5, result.completedDepth());
            nullProbes += result.nullProbes(); reductions += result.lmrProbes(); researches += result.lmrResearches();
            report.add(fen + " score=" + result.score() + " nodes=" + result.nodes() + " null=" + result.nullProbes() + "/"
                    + result.nullCutoffs() + " LMR=" + result.lmrProbes() + "/" + result.lmrResearches());
            if (report.size() == 1) {
                var fourth = engine(true, true).search(board, new SearchLimits(4, 2000000, 1));
                var interrupted = engine(true, true).search(board, new SearchLimits(6, result.nodes() - 1, 1));
                assertEquals(4, interrupted.completedDepth());
                assertEquals(fourth.score(), interrupted.score());
                assertEquals(fourth.principalVariation(), interrupted.principalVariation());
                assertTrue(interrupted.nullProbes() > 0);
                assertTrue(interrupted.lmrProbes() > 0);
            }
            var first = engine(true, true).search(board, new SearchLimits(1, 2000000, 1));
            var limited = engine(true, true).search(board, new SearchLimits(6, first.nodes() + 1, 1));
            assertEquals(first.score(), limited.score());
            assertEquals(first.move(), limited.move());
            assertEquals(first.principalVariation(), limited.principalVariation());
        }
        Files.write(Path.of("target/selective-probes.txt"), report);
        assertTrue(nullProbes > 0); assertTrue(reductions > 0); assertTrue(researches > 0);
    }
}
