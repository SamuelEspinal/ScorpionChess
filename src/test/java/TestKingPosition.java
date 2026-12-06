import engine.Alliance;
import engine.ai.evaluation.KingPositionEvaluator;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestKingPosition {
    private static Board material(Piece... extras) {
        Board.Builder builder = new Board.Builder();
        builder.setPiece(new King(Alliance.WHITE, square("a1"), false, false));
        builder.setPiece(new King(Alliance.BLACK, square("h8"), false, false));
        for (Piece piece : extras) builder.setPiece(piece);
        return builder.setMoveMaker(Alliance.WHITE).build();
    }

    private static int bonus(Board material, Alliance side, String square) {
        return KingPositionEvaluator.bonus(material, new King(side, square(square), false, false));
    }

    @Test void initialAndBareKingPositionsUseOppositePhaseEndpoints() {
        assertEquals(24, KingPositionEvaluator.phase(Board.createStandardBoard()));
        assertEquals(0, KingPositionEvaluator.phase(material()));
    }

    @Test void pawnCountDoesNotPretendThatMajorPiecesRemain() {
        assertEquals(0, KingPositionEvaluator.phase(material(new Pawn(Alliance.WHITE, square("a2")))));
        assertEquals(4, KingPositionEvaluator.phase(material(new Queen(Alliance.BLACK, square("b6")))));
        assertEquals(3, KingPositionEvaluator.phase(material(new Rook(Alliance.BLACK, square("b6")),
                new Knight(Alliance.WHITE, square("c3")))));
    }

    @Test void openingKingPrefersShelterToCentralization() {
        Board opening = Board.createStandardBoard();
        assertTrue(bonus(opening, Alliance.WHITE, "g1") > bonus(opening, Alliance.WHITE, "e4"));
        assertTrue(bonus(opening, Alliance.BLACK, "g8") > bonus(opening, Alliance.BLACK, "e5"));
    }

    @Test void endgameKingPrefersActivity() {
        assertTrue(bonus(material(), Alliance.WHITE, "e4") > bonus(material(), Alliance.WHITE, "g1"));
        assertTrue(bonus(material(), Alliance.BLACK, "e5") > bonus(material(), Alliance.BLACK, "g8"));
    }

    @Test void intermediateMaterialBlendsInsteadOfSwitchingAbruptly() {
        Board board = material(new Queen(Alliance.BLACK, square("b6")));
        // e4: middlegame -40, existing endgame table +40; phase 4/24.
        assertEquals(26, bonus(board, Alliance.WHITE, "e4"));
    }

    @Test void allSquaresHaveColourMirroredScoresAtEveryRepresentativePhase() {
        for (Board board : new Board[]{material(), material(new Queen(Alliance.BLACK, square("b6"))), Board.createStandardBoard()}) {
            for (int square = 0; square < 64; square++) {
                assertEquals(KingPositionEvaluator.bonus(board, new King(Alliance.WHITE, square, false, false)),
                        KingPositionEvaluator.bonus(board, new King(Alliance.BLACK, square ^ 56, false, false)));
            }
        }
    }

    @Test void promotionsCannotPushTheBlendPastItsOpeningEndpoint() {
        Piece[] queens = java.util.stream.IntStream.range(8, 16)
                .mapToObj(s -> new Queen(Alliance.BLACK, s)).toArray(Piece[]::new);
        assertEquals(24, KingPositionEvaluator.phase(material(queens)));
    }

    @Test void displayedComponentsStillMatchTheActualNonterminalScore() {
        Board board = material(new Rook(Alliance.WHITE, square("b1")));
        var details = StandardBoardEvaluator.get().breakdown(board, 0);
        assertFalse(details.result().isTerminal());
        assertEquals(details.heuristicScore(), details.score());
    }
}
