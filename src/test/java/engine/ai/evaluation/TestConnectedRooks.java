package engine.ai.evaluation;

import engine.Alliance;
import engine.board.Board;
import engine.config.EvaluationConfig.Rooks;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestConnectedRooks {
    private static Rook rook(Alliance side, String square) { return new Rook(side, square(square)); }

    private static Board board(Alliance turn, Piece... pieces) {
        Board.Builder builder = new Board.Builder();
        for (Alliance side : Alliance.values()) {
            if (Arrays.stream(pieces).noneMatch(p -> p.getPieceAlliance() == side && p.getPieceType() == Piece.PieceType.KING)) {
                builder.setPiece(new King(side, square(side.isWhite() ? "g1" : "g8"), false, false));
            }
        }
        Arrays.stream(pieces).forEach(builder::setPiece);
        return builder.setMoveMaker(turn).build();
    }

    @Test void noRookSingleRookAndOpposingRooksHaveNoPair() {
        assertEquals(0, RookStructureAnalyzer.connectedPairs(Board.createStandardBoard().whitePlayer()));
        assertEquals(0, RookStructureAnalyzer.connectedPairs(board(Alliance.WHITE).whitePlayer()));
        assertEquals(0, RookStructureAnalyzer.connectedPairs(board(Alliance.WHITE, rook(Alliance.WHITE, "a4")).whitePlayer()));
        Board opposed = board(Alliance.WHITE, rook(Alliance.WHITE, "a4"), rook(Alliance.BLACK, "h4"));
        assertEquals(0, RookStructureAnalyzer.connectedPairs(opposed.whitePlayer()));
        assertEquals(0, RookStructureAnalyzer.connectedPairs(opposed.blackPlayer()));
    }

    @TestFactory Stream<DynamicTest> rankFileAndBoardEdgesWorkForBothColours() {
        return Stream.of(Alliance.values()).flatMap(side -> Stream.of(
                new String[]{"a4", "h4"}, new String[]{"a1", "a8"}, new String[]{"h1", "h8"}, new String[]{"b8", "f8"})
                .map(squares -> DynamicTest.dynamicTest(side + " " + Arrays.toString(squares), () -> {
                    Board board = board(side, rook(side, squares[0]), rook(side, squares[1]));
                    assertEquals(1, RookStructureAnalyzer.connectedPairs(side.choosePlayerByAlliance(board.whitePlayer(), board.blackPlayer())));
                })));
    }

    @Test void everyTwoRookPlacementMatchesAnIndependentOccupancyOracle() {
        for (int first = 0; first < 64; first++) {
            if (first == square("g1") || first == square("g8")) continue;
            for (int second = first + 1; second < 64; second++) {
                if (second == square("g1") || second == square("g8")) continue;
                // Geometry fixture: king attacks are irrelevant to this structural term.
                Board board = board(Alliance.WHITE, new Rook(Alliance.WHITE, first), new Rook(Alliance.WHITE, second));
                boolean aligned = first / 8 == second / 8 || first % 8 == second % 8;
                int start = first, end = second;
                boolean blocked = board.getAllPieces().stream().anyMatch(p -> {
                    int square = p.getPiecePosition();
                    return square > start && square < end && (start / 8 == end / 8
                            ? square / 8 == start / 8 : square % 8 == start % 8);
                });
                assertEquals(aligned && !blocked ? 1 : 0, RookStructureAnalyzer.connectedPairs(board.whitePlayer()), first + " -> " + second);
            }
        }
    }

    @Test void friendlyAndEnemyBlockersOfEveryTypeStopTheOuterPair() {
        for (Alliance side : Alliance.values()) {
            for (Piece.PieceType type : Piece.PieceType.values()) {
                for (String square : List.of("b4", "e4", "g4")) {
                    int position = square(square);
                    Piece blocker = switch (type) {
                        case PAWN -> new Pawn(side, position);
                        case KNIGHT -> new Knight(side, position);
                        case BISHOP -> new Bishop(side, position);
                        case ROOK -> new Rook(side, position);
                        case QUEEN -> new Queen(side, position);
                        case KING -> new King(side, position, false, false);
                    };
                    Board board = board(Alliance.WHITE, rook(Alliance.WHITE, "a4"), rook(Alliance.WHITE, "h4"), blocker);
                    // A friendly third rook forms two adjacent pairs; it still blocks the outer pair.
                    assertEquals(side.isWhite() && type == Piece.PieceType.ROOK ? 2 : 0,
                            RookStructureAnalyzer.connectedPairs(board.whitePlayer()), side + " " + type + " " + square);
                }
            }
        }
    }

    @Test void triplesCornersAndFourRooksCountOnlyVisibleUnorderedPairs() {
        assertEquals(2, RookStructureAnalyzer.connectedPairs(board(Alliance.WHITE, rook(Alliance.WHITE, "a4"),
                rook(Alliance.WHITE, "d4"), rook(Alliance.WHITE, "h4")).whitePlayer()));
        assertEquals(2, RookStructureAnalyzer.connectedPairs(board(Alliance.WHITE, rook(Alliance.WHITE, "a1"),
                rook(Alliance.WHITE, "a4"), rook(Alliance.WHITE, "d4")).whitePlayer()));
        assertEquals(4, RookStructureAnalyzer.connectedPairs(board(Alliance.WHITE, rook(Alliance.WHITE, "a3"),
                rook(Alliance.WHITE, "a6"), rook(Alliance.WHITE, "h3"), rook(Alliance.WHITE, "h6")).whitePlayer()));
    }

    @Test void pinnedRooksRemainGeometricallyConnected() {
        Board board = FenUtilities.createGameFromFEN("4r2k/8/8/8/8/8/R3R3/4K3 w - - 0 1");
        assertEquals(1, RookStructureAnalyzer.connectedPairs(board.whitePlayer()));
        assertFalse(legal(board, "e2d2"), "Connection is a structural bonus, not a guarantee of a legal defence");
    }

    @Test void connectionStacksWithFileAndSeventhRankBonuses() {
        Board open = board(Alliance.WHITE, rook(Alliance.WHITE, "a7"), rook(Alliance.WHITE, "h7"));
        assertEquals(2 * (Rooks.OPEN_FILE_BONUS + Rooks.SEVENTH_RANK_BONUS) + Rooks.CONNECTED_PAIR_BONUS,
                RookStructureAnalyzer.score(open.whitePlayer()));
        Board closed = board(Alliance.WHITE, rook(Alliance.WHITE, "a4"), rook(Alliance.WHITE, "h4"),
                new Pawn(Alliance.WHITE, square("a2")), new Pawn(Alliance.WHITE, square("h2")));
        assertEquals(Rooks.CONNECTED_PAIR_BONUS, RookStructureAnalyzer.score(closed.whitePlayer()));
    }

    @Test void promotionCreatesARealRookConnectionAndUndoRestoresItExactly() {
        Board root = FenUtilities.createGameFromFEN("7k/P7/8/8/8/8/8/R5K1 w - - 0 1");
        var promotion = engine.board.Move.MoveFactory.createMove(root, square("a7"), square("a8"), Piece.PieceType.ROOK);
        var child = root.currentPlayer().makeMove(promotion).getToBoard();
        assertEquals(0, RookStructureAnalyzer.connectedPairs(root.whitePlayer()));
        assertEquals(1, RookStructureAnalyzer.connectedPairs(child.whitePlayer()));
        assertSame(root, child.currentPlayer().unMakeMove(promotion).getToBoard());
        assertEquals(0, RookStructureAnalyzer.connectedPairs(root.whitePlayer()));
    }

    @Test void movingARookBreaksTheConnectionAndUndoRestoresTheOriginalSnapshot() {
        Board root = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/R2R2K1 w - - 0 1");
        var move = move(root, "d1d2");
        var transition = root.currentPlayer().makeMove(move);
        assertTrue(transition.getMoveStatus().isDone());
        Board child = transition.getToBoard();
        assertEquals(1, RookStructureAnalyzer.connectedPairs(root.whitePlayer()));
        assertEquals(0, RookStructureAnalyzer.connectedPairs(child.whitePlayer()));
        assertSame(root, child.currentPlayer().unMakeMove(move).getToBoard());
        assertEquals(1, RookStructureAnalyzer.connectedPairs(root.whitePlayer()));
    }

    @Test void colourTurnDiagnosticsAndTerminalOverridesAreConsistent() throws Exception {
        var evaluator = StandardBoardEvaluator.get();
        StringBuilder report = new StringBuilder("Connected-rook weight=" + Rooks.CONNECTED_PAIR_BONUS + "; placement-based, per unordered visible pair.\n");
        for (String fen : List.of("7k/8/8/8/8/8/8/R2R2K1 w - - 12 22",
                "7k/8/8/8/8/8/8/R2R2K1 b - - 12 22",
                "r2r2k1/8/8/8/8/8/8/7K b - - 12 22")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            String before = FenUtilities.createFENFromGame(board);
            var details = evaluator.breakdown(board, 0);
            var side = fen.startsWith("r") ? details.black() : details.white();
            assertEquals(2 * Rooks.OPEN_FILE_BONUS + Rooks.CONNECTED_PAIR_BONUS, side.rookActivity());
            assertEquals(details.heuristicScore(), details.score());
            assertTrue(evaluator.evaluationDetails(board, 0).contains("Rook activity (files/seventh rank/connections): " + side.rookActivity()));
            assertEquals(before, FenUtilities.createFENFromGame(board));
            report.append(fen).append(" | rook activity before/after=").append(side.rookActivity() - Rooks.CONNECTED_PAIR_BONUS)
                    .append('/').append(side.rookActivity()).append('\n');
        }
        Board draw = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/R2R2K1 w - - 150 76");
        assertEquals(1, RookStructureAnalyzer.connectedPairs(draw.whitePlayer()));
        assertEquals(0, evaluator.evaluate(draw, 0));
        Files.writeString(Path.of("target/connected-rooks-evaluation.txt"), report);
    }
}
