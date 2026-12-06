package engine.Player.ai;

import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestCountermoveOrdering {
    private static Move counter(QuietMoveOrdering order, Board board) {
        return order.counterMove(board, board.currentPlayer()::makeMove);
    }
    private static Board afterE4() { return play(Board.createStandardBoard(), "e2e4"); }

    @Test void hintsRebindToFreshSnapshotsAndUsePreviousPieceDestinationAndColour() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board first = afterE4(), second = afterE4();
        order.recordCutoff(move(first, "g8f6"), 3, 2);
        Move rebound = counter(order, second);
        assertNotNull(rebound);
        assertSame(second, rebound.getBoard());
        assertEquals(move(second, "g8f6"), rebound);
        assertNull(counter(order, play(Board.createStandardBoard(), "d2d4")));
        assertNull(counter(order, FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(first))));
        Board sameDestination = play(Board.createStandardBoard(), "e2e3", "a7a6", "e3e4");
        assertEquals(move(sameDestination, "g8f6"), counter(order, sameDestination));
        Board knightContext = play(position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Knight(Alliance.WHITE, square("f2")),
                new Knight(Alliance.BLACK, square("g8"))), "f2e4");
        assertNull(counter(order, knightContext));
        Board blackContext = play(position(Alliance.BLACK, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Pawn(Alliance.BLACK, square("e5"))), "e5e4");
        assertNull(counter(order, blackContext));
    }

    @Test void staleBlockedAndPinnedRepliesCannotBePromoted() {
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        Board original = afterE4();
        order.recordCutoff(move(original, "g8f6"), 3, 2);
        Board pinned = play(position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Rook(Alliance.WHITE, square("a8")),
                new Knight(Alliance.BLACK, square("g8")), new Pawn(Alliance.WHITE, square("e2"))), "e2e4");
        assertFalse(legal(pinned, "g8f6"));
        String before = FenUtilities.createFENFromGame(pinned);
        assertNull(counter(order, pinned));
        assertEquals(before, FenUtilities.createFENFromGame(pinned));
        Board blocked = play(position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Knight(Alliance.BLACK, square("g8")),
                new Pawn(Alliance.BLACK, square("f6")), new Pawn(Alliance.WHITE, square("e2"))), "e2e4");
        assertNull(counter(order, blocked));
    }

    @Test void capturesPromotionsAndCheckedNodesDoNotTeachCountermoves() {
        Board root = position(Alliance.WHITE, new King(Alliance.WHITE, square("g1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Rook(Alliance.WHITE, square("a1")));
        Board checked = play(root, "a1a8");
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        assertTrue(checked.currentPlayer().isInCheck());
        order.recordCutoff(move(checked, "h8h7"), 3, 2);
        assertNull(counter(order, checked));
        Board promotions = play(position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Pawn(Alliance.WHITE, square("e2")),
                new Pawn(Alliance.BLACK, square("a2")), new Rook(Alliance.WHITE, square("b1"))), "e2e4");
        for (String coordinate : List.of("a2a1", "a2b1")) {
            var move = move(promotions, coordinate);
            assertTrue(promotions.currentPlayer().makeMove(move).getMoveStatus().isDone());
            order.recordCutoff(move, 3, 2);
            assertNull(counter(order, promotions));
        }
    }

    @Test void preferredTacticsAndKillersPrecedeCountersWhichPrecedeHistory() {
        Board live = play(position(Alliance.WHITE, new King(Alliance.WHITE, square("h1"), false, false),
                new King(Alliance.BLACK, square("h8"), false, false), new Pawn(Alliance.WHITE, square("e2")),
                new Queen(Alliance.WHITE, square("a6")), new Rook(Alliance.BLACK, square("a8")),
                new Knight(Alliance.BLACK, square("b8")), new Knight(Alliance.BLACK, square("g8")),
                new Pawn(Alliance.BLACK, square("e7")), new Pawn(Alliance.BLACK, square("h7"))), "e2e4");
        Board noContext = FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(live));
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        for (int i = 0; i < 10000; i++) order.recordCutoff(move(noContext, "h7h6"), 64, 4);
        order.recordCutoff(move(noContext, "e7e6"), 1, 0);
        order.recordCutoff(move(noContext, "g8f6"), 1, 0);
        order.recordCutoff(move(live, "b8c6"), 3, 5);
        Move counter = counter(order, live), preferred = move(live, "a8a7"), capture = move(live, "a8a6");
        var sorted = order.ordered(live, preferred, 0, move -> 0, move -> move.isAttack() ? 100 : 0, counter);
        assertEquals(preferred, sorted.get(0));
        List<Move> sequence = List.of(preferred, capture, move(live, "g8f6"), move(live, "e7e6"), counter, move(live, "h7h6"));
        for (int i = 1; i < sequence.size(); i++) assertTrue(sorted.indexOf(sequence.get(i - 1)) < sorted.indexOf(sequence.get(i)));
    }

    @Test void disabledAndNewTablesStartWithoutReplies() {
        Board board = afterE4();
        QuietMoveOrdering learned = new QuietMoveOrdering(false, true), disabled = new QuietMoveOrdering(true, false);
        learned.recordCutoff(move(board, "g8f6"), 3, 0);
        disabled.recordCutoff(move(board, "g8f6"), 3, 0);
        assertNotNull(counter(learned, board));
        assertNull(counter(disabled, board));
        assertNull(counter(new QuietMoveOrdering(true), board));
    }

    @Test void previousPromotionsUseTheResultingPieceTypeAsContext() {
        Board root = FenUtilities.createGameFromFEN("8/P7/7k/8/8/8/8/7K w - - 0 1");
        var queen = Move.MoveFactory.createMove(root, square("a7"), square("a8"), Piece.PieceType.QUEEN);
        var rook = Move.MoveFactory.createMove(root, square("a7"), square("a8"), Piece.PieceType.ROOK);
        Board queenChild = root.currentPlayer().makeMove(queen).getToBoard(), rookChild = root.currentPlayer().makeMove(rook).getToBoard();
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        order.recordCutoff(move(queenChild, "h6h5"), 3, 2);
        assertNotNull(counter(order, queenChild));
        assertNull(counter(order, rookChild));
    }

    @Test void aQuietCastlingReplyMustRespectTheFreshBoardsRights() {
        Board original = play(FenUtilities.createGameFromFEN("4k2r/8/8/8/8/8/4P3/K7 w k - 0 1"), "e2e4");
        QuietMoveOrdering order = new QuietMoveOrdering(true);
        order.recordCutoff(move(original, "e8g8"), 3, 2);
        assertNotNull(counter(order, original));
        Board noRights = play(FenUtilities.createGameFromFEN("4k2r/8/8/8/8/8/4P3/K7 w - - 0 1"), "e2e4");
        assertNull(counter(order, noRights));
    }

    @Test void fixedHorizonScoresAndLegalLinesAgreeWithCountersOnOrOff() throws Exception {
        List<String> report = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            SearchLimits limits = new SearchLimits(fixture.depth(), 200000, 1);
            compare(fixture.id(), board, limits, 16384, report);
            compare(fixture.id(), board, limits, 0, report);
        }
        compare("opening-deeper", Board.createStandardBoard(), new SearchLimits(5, 2000000, 1), 16384, report);
        compare("developed-middlegame", FenUtilities.createGameFromFEN("r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 4 6"),
                new SearchLimits(4, 2000000, 1), 16384, report);
        compare("pawn-ending-deeper", FenUtilities.createGameFromFEN("6k1/pp6/8/8/8/8/PP6/6K1 w - - 0 1"),
                new SearchLimits(6, 2000000, 1), 16384, report);
        Files.write(Path.of("target/countermove-comparison.txt"), report);
    }

    private static void compare(String id, Board board, SearchLimits limits, int capacity, List<String> report) {
        SearchResult before = new IterativeSearch(() -> 0L, capacity, true, true, false).search(board, limits);
        var engine = new IterativeSearch(() -> 0L, capacity, true, true, true);
        SearchResult after = engine.search(board, limits), repeated = engine.search(board, limits);
        assertEquals(before.completedDepth(), after.completedDepth(), id);
        assertEquals(before.score(), after.score(), id);
        assertEquals(before.stopReason(), after.stopReason(), id);
        assertTrue(before.stopReason() == SearchResult.StopReason.TERMINAL || before.completedDepth() == limits.maxDepth(), id);
        assertEquals(after.score(), repeated.score());
        assertEquals(after.nodes(), repeated.nodes(), "Reply hints must reset per search");
        assertEquals(after.principalVariation(), repeated.principalVariation());
        Board cursor = board;
        for (Move move : after.principalVariation()) {
            var transition = cursor.currentPlayer().makeMove(PgnCodec.rebind(cursor, move));
            assertTrue(transition.getMoveStatus().isDone());
            cursor = transition.getToBoard();
        }
        report.add(id + " | cache=" + capacity + " | off/on nodes=" + before.nodes() + "/" + after.nodes() + " | score=" + after.score());
    }
}
