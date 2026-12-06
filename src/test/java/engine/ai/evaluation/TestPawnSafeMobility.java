package engine.ai.evaluation;

import engine.Alliance;
import engine.player.Player;
import engine.board.Board;
import engine.board.Move;
import engine.config.EvaluationConfig.Mobility;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestPawnSafeMobility {
    @Test void pawnGeometryCoversBothColoursEveryFileAndAllDestinations() {
        for (Alliance enemy : Alliance.values()) {
            for (int row = 1; row <= 6; row++) {
                for (int file = 0; file < 8; file++) {
                    Board board = new Board.Builder().setPiece(new King(Alliance.WHITE, square("a1"), false, false))
                            .setPiece(new King(Alliance.BLACK, square("h8"), false, false))
                            .setPiece(new Pawn(enemy, row * 8 + file)).setMoveMaker(Alliance.WHITE).build();
                    Player player = enemy == Alliance.BLACK ? board.whitePlayer() : board.blackPlayer();
                    for (int target = 0; target < 64; target++) {
                        // Geometry helper only: these synthetic destinations are not claimed to be king moves.
                        Move candidate = new Move.MajorMove(board, player.getPlayerKing(), target);
                        boolean controlled = target / 8 == row + enemy.getDirection() && Math.abs(target % 8 - file) == 1;
                        assertEquals(!controlled, MobilityAnalyzer.isPawnSafeDestination(player, candidate), enemy + " " + row + ":" + file + " -> " + target);
                    }
                }
            }
        }
    }

    @TestFactory Stream<DynamicTest> allFourPieceWeightsExcludePawnControlledDestinations() {
        return Stream.of("N", "B", "R", "Q").map(piece -> DynamicTest.dynamicTest(piece, () -> {
            Board board = FenUtilities.createGameFromFEN("8/7k/2ppp3/8/3" + piece + "4/8/8/K7 w - - 0 1");
            int old = 0, removed = 0;
            for (Move candidate : board.whitePlayer().getLegalMoves()) {
                if (!MobilityAnalyzer.isLegalPieceMove(board.whitePlayer(), candidate)) continue;
                int weight = weight(candidate.getMovedPiece());
                old += weight;
                int target = candidate.getDestinationCoordinate();
                if (target / 8 == 3 && target % 8 >= 1 && target % 8 <= 5) removed += weight;
            }
            assertTrue(removed > 0, "Each piece must exercise a pawn-controlled square");
            assertEquals(old - removed, MobilityAnalyzer.score(board.whitePlayer()));
        }));
    }

    @Test void defendedCapturesAreExcludedButAnUndefendedPawnCaptureStillCounts() {
        Board undefended = FenUtilities.createGameFromFEN("7k/8/8/3p4/5N2/8/8/K7 w - - 0 1");
        Board defended = FenUtilities.createGameFromFEN("7k/8/4p3/3p4/5N2/8/8/K7 w - - 0 1");
        assertTrue(MobilityAnalyzer.isPawnSafeDestination(undefended.whitePlayer(), move(undefended, "f4d5")));
        assertFalse(MobilityAnalyzer.isPawnSafeDestination(defended.whitePlayer(), move(defended, "f4d5")));
        assertTrue(legal(defended, "f4d5"), "The evaluation filter must not prune a legal capture");
    }

    @Test void pinnedPawnStillControlsItsDiagonalsConservatively() {
        Board board = FenUtilities.createGameFromFEN("4k3/8/4p3/8/5N2/8/8/4R1K1 w - - 0 1");
        Move candidate = move(board, "f4d5");
        assertTrue(MobilityAnalyzer.isLegalPieceMove(board.whitePlayer(), candidate));
        assertFalse(MobilityAnalyzer.isPawnSafeDestination(board.whitePlayer(), candidate));
        Board child = board.whitePlayer().makeMove(candidate).getToBoard();
        assertFalse(legal(child, "e6d5"), "Pawn control deliberately includes this pinned pawn");
    }

    @Test void pawnPushesFriendlyPawnsAndOtherAttackersDoNotTriggerTheFilter() {
        for (String fen : new String[]{"7k/8/3p4/8/5N2/8/8/K7 w - - 0 1",
                "7k/8/4P3/8/5N2/8/8/K7 w - - 0 1",
                "3r3k/8/8/8/5N2/8/8/K7 w - - 0 1"}) {
            Board board = FenUtilities.createGameFromFEN(fen);
            assertTrue(MobilityAnalyzer.isPawnSafeDestination(board.whitePlayer(), move(board, "f4d5")));
        }
    }

    @Test void colourReflectionAndTurnDoNotChangeThePolicyOrSnapshots() {
        Board white = FenUtilities.createGameFromFEN("7k/8/4p3/3p4/5N2/8/8/K7 w - - 12 22");
        Board otherTurn = FenUtilities.createGameFromFEN("7k/8/4p3/3p4/5N2/8/8/K7 b - - 12 22");
        Board reflected = FenUtilities.createGameFromFEN("k7/8/8/5n2/3P4/4P3/8/7K b - - 12 22");
        String before = FenUtilities.createFENFromGame(otherTurn);
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), MobilityAnalyzer.score(otherTurn.whitePlayer()));
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), MobilityAnalyzer.score(reflected.blackPlayer()));
        assertEquals(before, FenUtilities.createFENFromGame(otherTurn));
        var details = StandardBoardEvaluator.get().breakdown(white, 0);
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), details.white().mobility());
    }

    static int weight(Piece piece) {
        return switch (piece.getPieceType()) {
            case KNIGHT -> Mobility.KNIGHT;
            case BISHOP -> Mobility.BISHOP;
            case ROOK -> Mobility.ROOK;
            case QUEEN -> Mobility.QUEEN;
            default -> 0;
        };
    }
}
