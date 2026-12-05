import engine.board.Board;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static testsupport.ChessFixtures.*;

/** Reference positions/counts: https://chessprogramming.org/Perft_Results */
public class TestPerftRegression {
    @TestFactory
    Stream<DynamicTest> canonicalLegalMoveCounts() {
        record Position(String name, String fen, long[] counts) {}
        List<Position> fixtures = List.of(
                new Position("initial", "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                        new long[]{1, 20, 400, 8902, 197281}),
                new Position("Kiwipete", "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                        new long[]{1, 48, 2039, 97862}),
                new Position("endgame and en passant", "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                        new long[]{1, 14, 191, 2812, 43238}),
                new Position("promotions and castling", "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                        new long[]{1, 6, 264, 9467}),
                new Position("promotion tactics", "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
                        new long[]{1, 44, 1486, 62379}),
                new Position("middlegame pins", "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10",
                        new long[]{1, 46, 2079, 89890})
        );
        List<DynamicTest> tests = new ArrayList<>();
        for (Position fixture : fixtures) {
            for (int depth = 0; depth < fixture.counts().length; depth++) {
                final int searchDepth = depth;
                tests.add(DynamicTest.dynamicTest(fixture.name() + " depth " + depth, () -> {
                    Board board = fen(fixture.fen());
                    String original = board.toString();
                    assertEquals(fixture.counts()[searchDepth], perft(board, searchDepth));
                    assertEquals(original, board.toString(), "Traversal must not mutate the root");
                }));
            }
        }
        return tests.stream();
    }
}
