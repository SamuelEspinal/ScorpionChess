package engine.ai.evaluation;

import engine.Alliance;
import engine.player.Player;
import engine.board.Board;
import engine.board.Move;
import engine.config.EvaluationConfig.Mobility;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.List;
import java.util.Random;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestMobilityAnalyzer {
    private static Board fen(String fen) { return FenUtilities.createGameFromFEN(fen); }
    private static int score(String fen) { return MobilityAnalyzer.score(fen(fen).whitePlayer()); }

    @TestFactory Stream<DynamicTest> isolatedPiecesUseTheirDocumentedLinearWeights() {
        record Case(String piece, int destinations, int weight) {}
        return Stream.of(new Case("N", 8, 4), new Case("B", 13, 4),
                new Case("R", 14, 2), new Case("Q", 27, 1)).map(c -> DynamicTest.dynamicTest(c.piece(), () -> {
                    assertEquals(c.destinations() * c.weight(), score("8/7k/8/8/3" + c.piece() + "4/8/K7/8 w - - 0 1"));
                }));
    }

    @Test void pinnedKnightCannotEarnMobilityForExposingItsKing() {
        Board board = fen("k3r3/8/8/8/8/8/4N3/4K3 w - - 0 1");
        assertTrue(board.whitePlayer().getLegalMoves().stream().anyMatch(m -> m.getMovedPiece().getPieceType() == Piece.PieceType.KNIGHT));
        assertEquals(0, MobilityAnalyzer.score(board.whitePlayer()));
    }

    @Test void pinnedSlidersCanStillMoveAlongTheirPinOrCaptureThePinner() {
        assertEquals(12, score("k3r3/8/8/8/8/8/4R3/4K3 w - - 0 1"));
        assertEquals(16, score("k7/8/7b/8/8/8/3B4/2K5 w - - 0 1"));
    }

    @Test void checkRequiresInterpositionOrRemovalOfTheCheckingPiece() {
        Board rookCheck = fen("4r2k/8/8/8/8/8/R7/4K3 w - - 0 1");
        assertTrue(rookCheck.whitePlayer().isInCheck());
        assertTrue(MobilityAnalyzer.isLegalPieceMove(rookCheck.whitePlayer(), move(rookCheck, "a2e2")));
        assertFalse(MobilityAnalyzer.isLegalPieceMove(rookCheck.whitePlayer(), move(rookCheck, "a2a3")));
        Board knightCheck = fen("k7/8/8/8/8/5n2/8/4KR2 w - - 0 1");
        assertTrue(MobilityAnalyzer.isLegalPieceMove(knightCheck.whitePlayer(), move(knightCheck, "f1f3")));
        assertFalse(MobilityAnalyzer.isLegalPieceMove(knightCheck.whitePlayer(), move(knightCheck, "f1g1")));
        Board pawnCheck = fen("k7/8/8/8/8/8/3p4/3RK3 w - - 0 1");
        assertTrue(MobilityAnalyzer.isLegalPieceMove(pawnCheck.whitePlayer(), move(pawnCheck, "d1d2")));
        assertFalse(MobilityAnalyzer.isLegalPieceMove(pawnCheck.whitePlayer(), move(pawnCheck, "d1c1")));
    }

    @Test void doubleCheckDoesNotRewardNonKingEscapes() {
        assertEquals(0, score("4r2k/8/8/8/1b6/8/R7/4K3 w - - 0 1"));
    }

    @Test void pawnsPromotionsAndCastlingDoNotInflatePieceActivity() {
        assertEquals(0, score("7k/P7/8/8/8/8/8/7K w - - 0 1"));
        Board board = fen("k7/8/8/8/8/8/8/4K2R w K - 0 1");
        Move castle = move(board, "e1g1");
        assertTrue(castle.isCastlingMove());
        assertFalse(MobilityAnalyzer.isLegalPieceMove(board.whitePlayer(), castle));
        assertEquals(16, MobilityAnalyzer.scoreWithRestriction(Board.createStandardBoard().whitePlayer(), 0));
        assertEquals(16, MobilityAnalyzer.score(Board.createStandardBoard().whitePlayer()));
    }

    @Test void kingCapturesAndForeignSnapshotsAreExcludedFromHypotheticalActivity() {
        Board board = fen("7k/8/8/8/8/8/8/K6R b - - 0 1");
        Move kingCapture = board.whitePlayer().getLegalMoves().stream()
                .filter(m -> m.isAttack() && m.getAttackedPiece().getPieceType() == Piece.PieceType.KING).findFirst().orElseThrow();
        assertFalse(MobilityAnalyzer.isLegalPieceMove(board.whitePlayer(), kingCapture));
        Board other = fen("7k/8/8/8/8/8/8/K6R b - - 0 1");
        assertFalse(MobilityAnalyzer.isLegalPieceMove(other.whitePlayer(), kingCapture));
    }

    @Test void bothColoursHaveEqualActivityUnderVerticalReflection() {
        Board white = fen("k3r3/8/8/8/8/8/4R3/4K3 w - - 0 1");
        Board black = fen("4k3/4r3/8/8/8/8/8/K3R3 b - - 0 1");
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), MobilityAnalyzer.score(black.blackPlayer()));
        assertEquals(MobilityAnalyzer.score(white.blackPlayer()), MobilityAnalyzer.score(black.whitePlayer()));
    }

    @Test void opponentTurnDoesNotChangeActivityOrMutateTheOriginalPosition() {
        Board white = fen("7k/8/8/8/3N4/8/8/K7 w - - 13 22");
        Board black = fen("7k/8/8/8/3N4/8/8/K7 b - - 13 22");
        String before = FenUtilities.createFENFromGame(black);
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), MobilityAnalyzer.score(black.whitePlayer()));
        assertEquals(before, FenUtilities.createFENFromGame(black));
        assertEquals(32, MobilityAnalyzer.score(black.whitePlayer()));
        assertEquals(0, MobilityAnalyzer.score(black.blackPlayer()));
    }

    @Test void optimizedKingSafetyMatchesActualTransitionsAcrossFixturesAndLegalPlayouts() {
        for (String text : List.of(FenUtilities.START_FEN,
                "k3r3/8/8/8/8/8/4N3/4K3 w - - 0 1",
                "4r2k/8/8/8/1b6/8/R7/4K3 w - - 0 1",
                "r3k2r/8/8/3pP3/8/8/8/R3K2R w KQkq d6 0 2",
                "8/7k/8/8/3Q4/8/K7/8 w - - 0 1")) verifyBothSides(fen(text));
        Board board = Board.createStandardBoard();
        Random random = new Random(4701);
        for (int ply = 0; ply < 50; ply++) {
            verifyBothSides(board);
            Board current = board;
            List<Move> legal = current.currentPlayer().getLegalMoves().stream()
                    .filter(m -> current.currentPlayer().makeMove(m).getMoveStatus().isDone()).toList();
            if (legal.isEmpty()) break;
            board = current.currentPlayer().makeMove(legal.get(random.nextInt(legal.size()))).getToBoard();
        }
    }

    @Test void evaluationAndDetailsUseTheSameMobilityTerm() {
        Board board = fen("7k/8/8/8/3N4/8/8/K7 w - - 0 1");
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertEquals(32, details.white().mobility());
        assertEquals(0, details.black().mobility());
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Mobility (king-safe N/B/R/Q; pawn filter on): 32"));
        // This fixture is an automatic material draw; raw components remain visible.
        assertEquals(0, details.score());
    }

    private static void verifyBothSides(Board board) {
        for (Alliance side : Alliance.values()) {
            Board.Builder builder = new Board.Builder();
            board.getAllPieces().forEach(builder::setPiece);
            Board reference = side == board.currentPlayer().getAlliance() ? board : builder.setMoveMaker(side).build();
            Player player = side.choosePlayerByAlliance(board.whitePlayer(), board.blackPlayer());
            int expected = 0;
            Map<Integer, Integer> rookDestinations = new HashMap<>();
            for (Move move : reference.currentPlayer().getLegalMoves()) {
                Piece.PieceType type = move.getMovedPiece().getPieceType();
                if (type == Piece.PieceType.PAWN || type == Piece.PieceType.KING) continue;
                if (move.isAttack() && move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) continue;
                boolean legal = reference.currentPlayer().makeMove(move).getMoveStatus().isDone();
                assertEquals(legal, MobilityAnalyzer.isLegalPieceMove(reference.currentPlayer(), move), move.toString());
                boolean pawnControlled = reference.getAllPieces().stream()
                        .filter(p -> p.getPieceAlliance() != side && p.getPieceType() == Piece.PieceType.PAWN)
                        .anyMatch(p -> move.getDestinationCoordinate() / 8 == p.getPiecePosition() / 8 + p.getPieceAlliance().getDirection()
                                && Math.abs(move.getDestinationCoordinate() % 8 - p.getPiecePosition() % 8) == 1);
                if (legal && (!Mobility.EXCLUDE_ENEMY_PAWN_ATTACKS || !pawnControlled)) {
                    if (type == Piece.PieceType.ROOK) rookDestinations.merge(move.getCurrentCoordinate(), 1, Integer::sum);
                    expected += switch (type) {
                        case KNIGHT -> Mobility.KNIGHT;
                        case BISHOP -> Mobility.BISHOP;
                        case ROOK -> Mobility.ROOK;
                        case QUEEN -> Mobility.QUEEN;
                        default -> 0;
                    };
                }
            }
            if (!reference.currentPlayer().isInCheck()) for (Piece piece : reference.currentPlayer().getActivePieces()) {
                if (piece.getPieceType() == Piece.PieceType.ROOK) expected -= Math.max(0,
                        Mobility.ROOK_RESTRICTED_TARGET - rookDestinations.getOrDefault(piece.getPiecePosition(), 0)) * Mobility.ROOK_RESTRICTED_PENALTY
                        * Math.min(Mobility.ROOK_RESTRICTION_PHASE_SPAN, engine.config.EvaluationConfig.Phase.FULL - KingPositionEvaluator.phase(reference))
                        / Mobility.ROOK_RESTRICTION_PHASE_SPAN;
            }
            assertEquals(expected, MobilityAnalyzer.score(player), side.toString());
        }
    }
}
