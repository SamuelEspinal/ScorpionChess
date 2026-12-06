import engine.Alliance;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.board.Move;
import engine.config.EvaluationConfig.General;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestBishopPair {
    private static final StandardBoardEvaluator EVALUATOR = StandardBoardEvaluator.get();

    private static int oriented(Alliance side, String name) { return side.isWhite() ? square(name) : square(name) ^ 56; }

    private static Board.Builder builder(Alliance side, String... bishops) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("h1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        builder.setPiece(new Pawn(Alliance.WHITE, square("h2")));
        builder.setPiece(new Pawn(Alliance.BLACK, square("h7")));
        for (String name : bishops) builder.setPiece(new Bishop(side, oriented(side, name)));
        return builder.setMoveMaker(side);
    }

    private static void assertPair(Board board, Alliance side, int expected) {
        var details = EVALUATOR.breakdown(board, 0);
        var own = side.isWhite() ? details.white() : details.black();
        var enemy = side.isWhite() ? details.black() : details.white();
        assertEquals(expected, own.bishopPair());
        assertEquals(0, enemy.bishopPair());
        assertFalse(details.result().isTerminal());
        assertEquals(details.heuristicScore(), EVALUATOR.evaluate(board, 0), "Actual scoring and breakdown must agree");
        assertTrue(EVALUATOR.evaluationDetails(board, 0).contains("Bishop pair: " + expected));
    }

    @TestFactory Stream<DynamicTest> bothSquareColoursQualifyOnceRegardlessOfBishopCount() {
        record Case(String name, int expected, String... squares) {}
        List<Case> cases = List.of(new Case("none", 0), new Case("one", 0, "a3"),
                new Case("two same colour", 0, "a3", "c3"), new Case("two different colours", 25, "a3", "b3"),
                new Case("three same colour", 0, "a3", "c3", "e3"), new Case("three mixed", 25, "a3", "c3", "b3"),
                new Case("four same colour", 0, "a3", "c3", "e3", "g3"), new Case("four mixed", 25, "a3", "c3", "b3", "d3"));
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (Case fixture : cases) {
                tests.add(DynamicTest.dynamicTest(side + " " + fixture.name(), () ->
                        assertPair(builder(side, fixture.squares()).build(), side, fixture.expected())));
            }
        }
        return tests.stream();
    }

    @TestFactory Stream<DynamicTest> actualBishopUnderpromotionsCreateOrPreserveThePairCorrectly() {
        record Case(String name, int before, int after, String... bishops) {}
        List<Case> cases = List.of(new Case("new opposite-colour pair", 0, 25, "c1"),
                new Case("same-colour promotion", 0, 0, "c2"),
                new Case("third bishop supplies missing colour", 0, 25, "a3", "c3"),
                new Case("third bishop preserves existing pair", 25, 25, "a3", "b3"));
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (Case fixture : cases) {
                tests.add(DynamicTest.dynamicTest(side + " " + fixture.name(), () -> {
                    Board before = builder(side, fixture.bishops()).setPiece(new Pawn(side, oriented(side, "a7"))).build();
                    assertPair(before, side, fixture.before());
                    Move move = Move.MoveFactory.createMove(before, oriented(side, "a7"), oriented(side, "a8"), Piece.PieceType.BISHOP);
                    var transition = before.currentPlayer().makeMove(move);
                    assertTrue(transition.getMoveStatus().isDone());
                    assertEquals(Piece.PieceType.BISHOP, transition.getToBoard().getPiece(oriented(side, "a8")).getPieceType());
                    assertPair(transition.getToBoard(), side, fixture.after());
                    assertSame(before, move.undo());
                    assertPair(before, side, fixture.before());
                }));
            }
        }
        return tests.stream();
    }

    @Test void squareColourUsesBothRankAndFileParity() {
        for (Alliance side : Alliance.values()) {
            assertPair(builder(side, "c1", "c2").build(), side, 25);
            assertPair(builder(side, "c1", "c3").build(), side, 0);
            assertPair(builder(side, "c1", "d1").build(), side, 25);
        }
    }

    @Test void initialPairsKeepTheConfiguredWeightAndNonBishopsCannotSupplyMissingColour() {
        var initial = EVALUATOR.breakdown(Board.createStandardBoard(), 0);
        assertEquals(25, General.BISHOP_PAIR_BONUS);
        assertEquals(General.BISHOP_PAIR_BONUS, initial.white().bishopPair());
        assertEquals(General.BISHOP_PAIR_BONUS, initial.black().bishopPair());
        Board board = builder(Alliance.WHITE, "a3", "c3").setPiece(new Queen(Alliance.WHITE, square("b3")))
                .setPiece(new Knight(Alliance.WHITE, square("d3"))).build();
        assertPair(board, Alliance.WHITE, 0);
    }

    @Test void terminalScoresOverrideRawPairBonuses() {
        Board mate = FenUtilities.createGameFromFEN("k7/1Q6/2K5/8/8/8/2B2B2/8 b - - 0 1");
        assertEquals(25, EVALUATOR.breakdown(mate, 0).white().bishopPair());
        assertEquals(1_000_003, EVALUATOR.evaluate(mate, 3));
        Board draw = FenUtilities.createGameFromFEN("7k/8/8/8/8/BB6/7P/7K w - - 150 76");
        assertEquals(25, EVALUATOR.breakdown(draw, 0).white().bishopPair());
        assertEquals(0, EVALUATOR.evaluate(draw, 0));
    }
}
