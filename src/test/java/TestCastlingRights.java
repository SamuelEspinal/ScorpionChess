import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestCastlingRights {
    @TestFactory
    Stream<DynamicTest> eachColourRespectsEachCombinationOfRights() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (boolean kingside : List.of(false, true)) {
                for (boolean queenside : List.of(false, true)) {
                    tests.add(DynamicTest.dynamicTest(side + " K=" + kingside + " Q=" + queenside, () -> {
                        Board board = castlePosition(side, kingside, queenside, true, home(side, "e"));
                        assertEquals(kingside, legal(board, home(side, "e") + home(side, "g")));
                        assertEquals(queenside, legal(board, home(side, "e") + home(side, "c")));
                    }));
                }
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> castlingNeedsOriginalUnmovedKingAndRook() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            tests.add(DynamicTest.dynamicTest(side + " missing rooks", () -> {
                Board board = position(side,
                        new King(side, square(home(side, "e")), true, true),
                        new King(opponent(side), square(home(opponent(side), "e")), false, false));
                assertFalse(legal(board, home(side, "e") + home(side, "g")));
                assertFalse(legal(board, home(side, "e") + home(side, "c")));
            }));
            tests.add(DynamicTest.dynamicTest(side + " king has moved", () -> {
                Board board = castlePosition(side, true, true, false, home(side, "e"));
                assertFalse(legal(board, home(side, "e") + home(side, "g")));
                assertFalse(legal(board, home(side, "e") + home(side, "c")));
            }));
            tests.add(DynamicTest.dynamicTest(side + " king off original square", () -> {
                Board board = castlePosition(side, true, true, true, home(side, "d"));
                // d1-c1 (or d8-c8) may be an ordinary legal king move.
                assertFalse(move(board, home(side, "d") + home(side, "g")).isCastlingMove());
                assertFalse(move(board, home(side, "d") + home(side, "c")).isCastlingMove());
            }));
            for (boolean kingside : List.of(false, true)) {
                String rookSquare = home(side, kingside ? "h" : "a");
                String target = home(side, kingside ? "g" : "c");
                tests.add(DynamicTest.dynamicTest(side + " moved rook " + rookSquare, () -> {
                    Board board = castlePosition(side, true, true, true, home(side, "e"),
                            new Rook(side, square(rookSquare), false));
                    assertFalse(legal(board, home(side, "e") + target));
                }));
                tests.add(DynamicTest.dynamicTest(side + " wrong rook piece " + rookSquare, () -> {
                    Board board = castlePosition(side, true, true, true, home(side, "e"),
                            new Bishop(side, square(rookSquare)));
                    assertFalse(legal(board, home(side, "e") + target));
                }));
                tests.add(DynamicTest.dynamicTest(side + " opposing rook " + rookSquare, () -> {
                    Board board = castlePosition(side, true, true, true, home(side, "e"),
                            new Rook(opponent(side), square(rookSquare)));
                    assertFalse(legal(board, home(side, "e") + target));
                }));
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> returningKingOrRookDoesNotRestoreCastling() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            String enemyFrom = home(opponent(side), "e");
            String enemyTo = side.isWhite() ? "e7" : "e2";
            String kingFrom = home(side, "e");
            String kingTo = side.isWhite() ? "e2" : "e7";
            String rookFrom = home(side, "h");
            String rookTo = side.isWhite() ? "h2" : "h7";
            tests.add(DynamicTest.dynamicTest(side + " king returns home", () -> {
                Board board = castlePosition(side, true, true, true, kingFrom);
                Board after = play(board, kingFrom + kingTo, enemyFrom + enemyTo,
                        kingTo + kingFrom, enemyTo + enemyFrom);
                assertFalse(legal(after, kingFrom + home(side, "g")));
                assertFalse(legal(after, kingFrom + home(side, "c")));
            }));
            tests.add(DynamicTest.dynamicTest(side + " rook returns home", () -> {
                Board board = castlePosition(side, true, true, true, kingFrom);
                Board after = play(board, rookFrom + rookTo, enemyFrom + enemyTo,
                        rookTo + rookFrom, enemyTo + enemyFrom);
                assertFalse(legal(after, kingFrom + home(side, "g")));
                assertTrue(legal(after, kingFrom + home(side, "c")),
                        "Moving kingside rook must not remove queenside rights");
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> blockedAndAttackedPathsPreventCastling() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (String file : List.of("f", "g", "d", "c", "b")) {
                String destination = home(side, List.of("f", "g").contains(file) ? "g" : "c");
                tests.add(DynamicTest.dynamicTest(side + " blocker on " + home(side, file), () -> {
                    Board board = castlePosition(side, true, true, true, home(side, "e"),
                            new Knight(side, square(home(side, file))));
                    assertFalse(legal(board, home(side, "e") + destination));
                }));
            }
            for (String file : List.of("f", "g", "d", "c")) {
                String destination = home(side, List.of("f", "g").contains(file) ? "g" : "c");
                tests.add(DynamicTest.dynamicTest(side + " attacked castle square " + file, () -> {
                    Board board = castlePosition(side, true, true, true, home(side, "e"),
                            new Rook(opponent(side), square(home(opponent(side), file))));
                    assertFalse(legal(board, home(side, "e") + destination));
                }));
            }
            tests.add(DynamicTest.dynamicTest(side + " currently in check", () -> {
                Board board = castlePosition(side, true, true, true, home(side, "e"),
                        new Rook(opponent(side), square(side.isWhite() ? "e7" : "e2")));
                assertTrue(board.currentPlayer().isInCheck());
                assertFalse(legal(board, home(side, "e") + home(side, "g")));
                assertFalse(legal(board, home(side, "e") + home(side, "c")));
            }));
            tests.add(DynamicTest.dynamicTest(side + " pawn attacks transit squares", () -> {
                Board board = castlePosition(side, true, true, true, home(side, "e"),
                        new Pawn(opponent(side), square(side.isWhite() ? "e2" : "e7"), false));
                assertFalse(legal(board, home(side, "e") + home(side, "g")));
                assertFalse(legal(board, home(side, "e") + home(side, "c")));
            }));
            tests.add(DynamicTest.dynamicTest(side + " pawn attacks destination", () -> {
                Board board = castlePosition(side, true, true, true, home(side, "e"),
                        new Pawn(opponent(side), square(side.isWhite() ? "h2" : "h7"), false));
                assertFalse(legal(board, home(side, "e") + home(side, "g")));
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> successfulCastleMovesBothPiecesAndRemovesRights() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Alliance side : Alliance.values()) {
            for (boolean kingside : List.of(false, true)) {
                tests.add(DynamicTest.dynamicTest(side + " castle " + (kingside ? "K" : "Q"), () -> {
                    Board before = castlePosition(side, true, true, true, home(side, "e"));
                    Move move = move(before, home(side, "e") + home(side, kingside ? "g" : "c"));
                    assertTrue(move.isCastlingMove());
                    Board after = play(before, home(side, "e") + home(side, kingside ? "g" : "c"));
                    assertNull(after.getPiece(square(home(side, "e"))));
                    assertNull(after.getPiece(square(home(side, kingside ? "h" : "a"))));
                    Piece king = after.getPiece(square(home(side, kingside ? "g" : "c")));
                    Piece rook = after.getPiece(square(home(side, kingside ? "f" : "d")));
                    assertEquals(Piece.PieceType.KING, king.getPieceType());
                    assertEquals(Piece.PieceType.ROOK, rook.getPieceType());
                    assertEquals(side, rook.getPieceAlliance());
                    assertFalse(king.isFirstMove());
                    assertFalse(rook.isFirstMove());
                    assertTrue(after.currentPlayer().getOpponent().isCastled());
                    assertFalse(after.currentPlayer().getOpponent().isKingSideCastleCapable());
                    assertFalse(after.currentPlayer().getOpponent().isQueenSideCastleCapable());
                    assertSame(before, after.currentPlayer().unMakeMove(move).getToBoard());
                }));
            }
        }
        return tests.stream();
    }

    private static Board castlePosition(Alliance side, boolean kingside, boolean queenside,
                                        boolean kingFirst, String kingSquare, Piece... overrides) {
        Board.Builder builder = new Board.Builder()
                .setPiece(new King(opponent(side), square(home(opponent(side), "e")), false, false))
                .setPiece(new King(side, square(kingSquare), kingFirst, false, kingside, queenside))
                .setPiece(new Rook(side, square(home(side, "a"))))
                .setPiece(new Rook(side, square(home(side, "h"))))
                .setMoveMaker(side);
        for (Piece piece : overrides) builder.setPiece(piece);
        return builder.build();
    }

    private static Alliance opponent(Alliance side) {
        return side.isWhite() ? Alliance.BLACK : Alliance.WHITE;
    }

    private static String home(Alliance side, String file) {
        return file + (side.isWhite() ? "1" : "8");
    }
}
