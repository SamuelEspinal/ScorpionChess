import engine.Alliance;
import engine.ai.evaluation.KingSafetyAnalyzer;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestKingSafety {
    private static Board board(Piece... extras) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("e4"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("a8"), false, false));
        for (Piece piece : extras) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static int score(Board board) {
        return KingSafetyAnalyzer.get().kingSafetyScore(board.whitePlayer());
    }

    @Test void enemyKingNeverCreatesAMaterialWeightedBonus() {
        assertEquals(0, score(board()));
        var details = StandardBoardEvaluator.get().breakdown(
                pgn.FenUtilities.createGameFromFEN("6k1/8/8/8/3Q4/8/8/6K1 w - - 0 1"), 0);
        assertEquals(0, details.white().kingSafety());
        // d4-g7-h8 diagonal reaches two squares in Black's king zone.
        assertEquals(-5, details.black().kingSafety()); // Lone queen: 4/12 material scale, with integer rounding.
    }

    @TestFactory Stream<DynamicTest> directPressureHasDefinedWeights() {
        record Case(Piece enemy, int expected) {}
        return Stream.of(
                new Case(new Pawn(Alliance.BLACK, square("e6")), -1),
                new Case(new Knight(Alliance.BLACK, square("f6")), -8),
                new Case(new Bishop(Alliance.BLACK, square("b7")), -8),
                new Case(new Rook(Alliance.BLACK, square("e8")), -12),
                new Case(new Queen(Alliance.BLACK, square("e8")), -16)
        ).map(c -> DynamicTest.dynamicTest(c.enemy().toString(), () -> assertEquals(c.expected(), score(board(c.enemy())))));
    }

    @Test void friendlyAndEnemyBlockersStopSlidingPressureBeyondThem() {
        Piece rook = new Rook(Alliance.BLACK, square("e8"));
        assertEquals(0, score(board(rook, new Pawn(Alliance.WHITE, square("e6")))));
        Piece enemyBlocker = new Pawn(Alliance.BLACK, square("e6"));
        assertEquals(score(board(enemyBlocker)), score(board(rook, enemyBlocker)));
    }

    @Test void knightsJumpOverBlockers() {
        assertEquals(-8, score(board(new Knight(Alliance.BLACK, square("f6")),
                new Pawn(Alliance.WHITE, square("e5")), new Pawn(Alliance.WHITE, square("f5")))));
    }

    @Test void edgePawnDiagonalsAreClippedAndColourSymmetric() {
        Board white = position(Alliance.WHITE,
                new King(Alliance.WHITE, square("h2"), false, false),
                new King(Alliance.BLACK, square("a8"), false, false),
                new Pawn(Alliance.BLACK, square("h4")));
        Board black = position(Alliance.BLACK,
                new King(Alliance.BLACK, square("h7"), false, false),
                new King(Alliance.WHITE, square("a1"), false, false),
                new Pawn(Alliance.WHITE, square("h5")));
        assertEquals(-1, score(white));
        assertEquals(-1, KingSafetyAnalyzer.get().kingSafetyScore(black.blackPlayer()));
    }

    @Test void geometricPressureIncludesPinnedAttackers() {
        Board pinned = position(Alliance.WHITE,
                new King(Alliance.WHITE, square("e4"), false, false),
                new King(Alliance.BLACK, square("f8"), false, false),
                new Knight(Alliance.BLACK, square("f6")),
                new Rook(Alliance.WHITE, square("f1")));
        assertEquals(-8, score(pinned));
    }

    @Test void promotedHeavyPieceStressPositionIsCapped() {
        Piece[] queens = Stream.of("d6", "e6", "f6", "c5", "g5", "c4", "g4", "d2", "e2")
                .map(s -> new Queen(Alliance.BLACK, square(s))).toArray(Piece[]::new);
        assertEquals(-75, score(board(queens)));
    }
}
