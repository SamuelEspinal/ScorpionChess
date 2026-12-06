package engine.Player.ai;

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
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestQuietMoveOrdering {
    @Test void retainsTwoDistinctKillersAndPromotesRepeatedSecondChoices() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board board = Board.createStandardBoard();
        Move a = move(board, "g1f3"), b = move(board, "b1c3"), c = move(board, "e2e4");
        order.recordCutoff(a, 3, 2);
        order.recordCutoff(b, 3, 2);
        assertEquals(2, order.killerPriority(b, 2));
        assertEquals(1, order.killerPriority(a, 2));
        order.recordCutoff(a, 3, 2);
        order.recordCutoff(a, 3, 2);
        assertEquals(2, order.killerPriority(a, 2));
        assertEquals(1, order.killerPriority(b, 2));
        order.recordCutoff(c, 3, 2);
        assertEquals(2, order.killerPriority(c, 2));
        assertEquals(1, order.killerPriority(a, 2));
        assertEquals(0, order.killerPriority(b, 2));
        assertEquals(0, order.killerPriority(c, 3));
    }

    @Test void deeperCutoffsEarnMoreHistoryWithoutChangingTheBoard() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board board = Board.createStandardBoard();
        Move shallow = move(board, "g1f3"), deep = move(board, "b1c3");
        String fen = FenUtilities.createFENFromGame(board);
        order.recordCutoff(shallow, 2, 0);
        order.recordCutoff(deep, 4, 0);
        assertEquals(4, order.historyPriority(shallow));
        assertEquals(16, order.historyPriority(deep));
        assertEquals(fen, FenUtilities.createFENFromGame(board));
    }

    @Test void historySaturatesAndCannotOutrankAKiller() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board board = Board.createStandardBoard();
        Move frequent = move(board, "g1f3"), killer = move(board, "b1c3");
        for (int i = 0; i < 10_000; i++) order.recordCutoff(frequent, 64, 4);
        assertEquals(QuietMoveOrdering.MAX_HISTORY, order.historyPriority(frequent));
        order.recordCutoff(killer, 1, 2);
        assertTrue(order.priority(killer, 2) > order.priority(frequent, 2));
        assertTrue(order.historyPriority(frequent) >= 0);
    }

    @TestFactory Stream<DynamicTest> capturesAndBothPromotionFormsAreNeverLearned() {
        Board captureBoard = position(Alliance.WHITE,
                new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false),
                new Rook(Alliance.WHITE, square("a1")), new Pawn(Alliance.BLACK, square("a3")));
        Board promotionBoard = FenUtilities.createGameFromFEN("1r5k/P7/8/8/8/8/8/7K w - - 0 1");
        return Stream.of(move(captureBoard, "a1a3"), move(promotionBoard, "a7a8"), move(promotionBoard, "a7b8"))
                .map(move -> DynamicTest.dynamicTest(move.toString(), () -> {
                    QuietMoveOrdering order = new QuietMoveOrdering(true);
                    assertTrue(move.getBoard().currentPlayer().makeMove(move).getMoveStatus().isDone());
                    order.recordCutoff(move, 5, 0);
                    assertEquals(0, order.killerPriority(move, 0));
                    assertEquals(0, order.historyPriority(move));
                }));
    }

    @Test void hintsMatchFreshSnapshotsButRemainSeparatedByColour() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board first = Board.createStandardBoard(), second = FenUtilities.createGameFromFEN(FenUtilities.START_FEN);
        Move original = move(first, "g1f3"), rebound = move(second, "g1f3");
        assertNotSame(first, second);
        order.recordCutoff(original, 4, 0);
        assertEquals(2, order.killerPriority(rebound, 0));
        assertEquals(16, order.historyPriority(rebound));
        Board black = position(Alliance.BLACK, new King(Alliance.WHITE, square("h8"), false, false),
                new King(Alliance.BLACK, square("a8"), false, false), new Knight(Alliance.BLACK, square("g1")));
        Move blackMove = move(black, "g1f3");
        assertEquals(0, order.killerPriority(blackMove, 0));
        assertEquals(0, order.historyPriority(blackMove));
    }

    @Test void eachSearchStartsFreshAndHistoryCanBeDisabledForComparison() {
        Move move = move(Board.createStandardBoard(), "g1f3");
        QuietMoveOrdering first = new QuietMoveOrdering(true), fresh = new QuietMoveOrdering(true);
        first.recordCutoff(move, 4, 0);
        assertEquals(0, fresh.priority(move, 0));
        QuietMoveOrdering disabled = new QuietMoveOrdering(false);
        disabled.recordCutoff(move, 4, 0);
        assertEquals(2, disabled.killerPriority(move, 0));
        assertEquals(0, disabled.historyPriority(move));
    }

    @Test void invalidDepthOrPlyCannotCorruptTheTables() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Move move = move(Board.createStandardBoard(), "g1f3");
        for (int[] input : new int[][]{{0, 0}, {65, 0}, {1, -1}, {1, 64}}) {
            assertThrows(IllegalArgumentException.class, () -> order.recordCutoff(move, input[0], input[1]));
        }
        assertEquals(0, order.historyPriority(move));
        assertEquals(0, order.killerPriority(move, 0));
    }

    @Test void preferredAndTacticalMovesStayAheadOfKillersAndSaturatedHistory() {
        Board board = position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Rook(Alliance.WHITE, square("a1")),
                new Knight(Alliance.WHITE, square("b1")), new Knight(Alliance.WHITE, square("g1")),
                new Pawn(Alliance.WHITE, square("e2")), new Queen(Alliance.BLACK, square("a3")));
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Move preferred = move(board, "a1a2"), capture = move(board, "a1a3");
        Move first = move(board, "g1f3"), second = move(board, "b1c3"), frequent = move(board, "e2e4");
        for (int i = 0; i < 10_000; i++) order.recordCutoff(frequent, 64, 4);
        order.recordCutoff(second, 1, 0);
        order.recordCutoff(first, 1, 0);
        List<Move> sorted = order.ordered(board, preferred, 0,
                move -> move.isAttack() ? 10 * move.getAttackedPiece().getPieceValue() - move.getMovedPiece().getPieceValue() : 0);
        assertEquals(preferred, sorted.get(0));
        assertTrue(sorted.indexOf(capture) < sorted.indexOf(first));
        assertTrue(sorted.indexOf(first) < sorted.indexOf(second));
        assertTrue(sorted.indexOf(second) < sorted.indexOf(frequent));
        for (Move move : List.of(preferred, capture, first, second, frequent)) assertTrue(sorted.contains(move));
    }

    @Test void historyChangesWorkOrderButPreservesCompletedScoresAndLegalLines() throws Exception {
        String[] fixtures = {FenUtilities.START_FEN,
                "3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1",
                "3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1",
                "k7/8/1QK5/8/8/8/8/8 w - - 0 1",
                "6k1/pp6/8/8/8/8/PP6/6K1 w - - 0 1"};
        List<String> report = new ArrayList<>();
        for (int i = 0; i < fixtures.length; i++) {
            Board board = FenUtilities.createGameFromFEN(fixtures[i]);
            SearchLimits limits = new SearchLimits(i == 4 ? 5 : 3, 2_000_000, 120_000);
            SearchResult before = new IterativeSearch(System::nanoTime, 16_384, false).search(board, limits);
            IterativeSearch engine = new IterativeSearch();
            SearchResult after = engine.search(board, limits), repeated = engine.search(board, limits);
            assertEquals(limits.maxDepth(), before.completedDepth());
            assertEquals(limits.maxDepth(), after.completedDepth());
            assertEquals(before.score(), after.score());
            assertEquals(after.score(), repeated.score());
            assertEquals(after.nodes(), repeated.nodes(), "Hints must reset between search calls");
            Board cursor = board;
            for (Move move : after.principalVariation()) {
                cursor = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move)).getToBoard();
            }
            assertTrue(board.currentPlayer().makeMove(after.move()).getMoveStatus().isDone());
            report.add(fixtures[i] + "\nHistory off nodes: " + before.nodes() + "; on: " + after.nodes()
                    + "; score: " + after.score());
        }
        Files.write(Path.of("target/history-comparison.txt"), report);
    }
}
