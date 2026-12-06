import engine.Alliance;
import engine.Player.ai.OpeningBook;
import engine.board.Board;
import engine.board.Move;
import engine.board.PositionKey;
import engine.config.OpeningBookConfig;
import engine.pieces.Pawn;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import pgn.PgnCodec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestOpeningBook {
    private static final String HEADER = "id\tfamily\teco\tname\tprofile\tmax_plies\tpgn\tsource_file\n";
    private static final OpeningBook.Options ALL = new OpeningBook.Options(true, 64, true, false);
    private static OpeningBook bundled, unweighted;

    @BeforeAll static void load() throws Exception {
        bundled = OpeningBook.bundled();
        try (var reader = new InputStreamReader(TestOpeningBook.class.getResourceAsStream(OpeningBookConfig.REPERTOIRE_RESOURCE), StandardCharsets.UTF_8)) {
            unweighted = OpeningBook.read(reader, Map.of());
        }
    }

    private static OpeningBook small(String pgn, int cap) throws IOException {
        return OpeningBook.read(new StringReader(HEADER + "a\tDemo\tC20\tDemo\tmainline\t" + cap + "\t" + pgn + "\tc.tsv\n"), Map.of());
    }

    private static Board after(String pgn) {
        var game = PgnCodec.read(pgn + " *");
        if (game.moves().isEmpty()) return game.startingBoard();
        Move last = game.moves().get(game.moves().size() - 1);
        return last.getBoard().currentPlayer().makeMove(last).getToBoard();
    }

    @Test void defaultPolicyHasExplicitRootWeightsAndStableBestMove() throws Exception {
        Board board = Board.createStandardBoard();
        var choices = bundled.candidates(board, OpeningBook.Options.configured(true));
        assertEquals(104, bundled.lineCount());
        assertTrue(bundled.positionCount() > 100);
        assertEquals(4, choices.size());
        assertEquals(60, choices.stream().filter(c -> c.move().equals(move(board, "e2e4"))).findFirst().orElseThrow().weight());
        assertEquals(move(board, "e2e4"), bundled.choose(board, ALL, new Random(1)).orElseThrow().move());
        assertThrows(UnsupportedOperationException.class, choices::clear);
        assertThrows(UnsupportedOperationException.class, choices.get(0).families()::clear);
        assertSame(bundled, OpeningBook.bundled());
    }

    @Test void repliesFollowTheActualPlayerMoveAndDefaultPolicy() {
        for (String[] fixture : new String[][]{{"1. e4", "e7e5"}, {"1. d4", "d7d5"},
                {"1. e4 e5 2. Nf3 Nc6", "f1c4"}}) {
            Board board = after(fixture[0]);
            var choice = bundled.choose(board, ALL, new Random(1)).orElseThrow();
            assertEquals(move(board, fixture[1]), choice.move());
            assertTrue(board.currentPlayer().makeMove(choice.move()).getMoveStatus().isDone());
        }
    }

    @Test void duplicateSourceEdgesDoNotMultiplyWeights() throws Exception {
        String source = HEADER + "a\tOne\tC20\tOne\tmainline\t2\t1. e4 e5\tc.tsv\n"
                + "b\tTwo\tC20\tTwo\tmainline\t2\t1. e4 e5\tc.tsv\n";
        var book = OpeningBook.read(new StringReader(source), Map.of());
        var choices = book.candidates(Board.createStandardBoard(), ALL);
        assertEquals(1, choices.size());
        assertEquals(OpeningBookConfig.DEFAULT_MOVE_WEIGHT, choices.get(0).weight());
        assertEquals(List.of("One", "Two"), choices.get(0).families());
    }

    @Test void seededWeightedVarietyIsRepeatableAndExploresMultipleMoves() {
        Random first = new Random(27), second = new Random(27);
        var options = new OpeningBook.Options(true, 32, false, true);
        Set<String> seen = new HashSet<>();
        Board board = Board.createStandardBoard();
        for (int i = 0; i < 100; i++) {
            Move a = bundled.choose(board, options, first).orElseThrow().move();
            Move b = bundled.choose(board, options, second).orElseThrow().move();
            assertEquals(a, b);
            seen.add(a.toString());
        }
        assertEquals(4, seen.size());
    }

    @Test void zeroAndUnlistedPreferencesExcludeMovesAndMayProduceAMiss() throws Exception {
        String source = HEADER + "a\tDemo\tC20\tDemo\tmainline\t1\t1. e4\tc.tsv\n";
        var book = OpeningBook.read(new StringReader(source), Map.of("", Map.of("e2e4", 0)));
        assertTrue(book.candidates(Board.createStandardBoard(), ALL).isEmpty());
        book = OpeningBook.read(new StringReader(source), Map.of("", Map.of("d2d4", 50)));
        assertTrue(book.candidates(Board.createStandardBoard(), ALL).isEmpty());
    }

    @Test void transpositionsMatchPositionsAndRebindMovesToTheLiveBoard() throws Exception {
        var book = small("1. Nf3 d5 2. g3 Nf6 3. Bg2", 5);
        Board original = after("1. Nf3 d5 2. g3 Nf6"), alternate = after("1. g3 Nf6 2. Nf3 d5");
        assertEquals(PositionKey.of(original), PositionKey.of(alternate));
        Move chosen = book.choose(alternate, ALL, new Random(1)).orElseThrow().move();
        assertEquals(move(alternate, "f1g2"), chosen);
        assertSame(alternate, chosen.getBoard());
        assertNotSame(original, chosen.getBoard());
    }

    @Test void sideCastlingRightsAndEffectiveEnPassantRemainPartOfIdentity() throws Exception {
        String initial = FenUtilities.START_FEN;
        assertTrue(bundled.candidates(FenUtilities.createGameFromFEN(initial.replace(" w ", " b ")), ALL).isEmpty());
        assertTrue(bundled.candidates(FenUtilities.createGameFromFEN(initial.replace(" KQkq ", " - ")), ALL).isEmpty());
        var book = small("1. e4 a6 2. e5 d5 3. exd6", 5);
        Board ep = after("1. e4 a6 2. e5 d5");
        assertEquals(move(ep, "e5d6"), book.choose(ep, ALL, new Random(1)).orElseThrow().move());
        Board absent = FenUtilities.createGameFromFEN(FenUtilities.createFENFromGame(ep).replace(" d6 ", " - "));
        assertTrue(book.candidates(absent, ALL).isEmpty());
    }

    @Test void clocksDoNotChangeTheKeyButGlobalAndPerLineCapsStopBookPlay() throws Exception {
        Board counters = FenUtilities.createGameFromFEN(FenUtilities.START_FEN.replace("0 1", "13 5"));
        assertEquals(PositionKey.of(Board.createStandardBoard()), PositionKey.of(counters));
        assertFalse(bundled.candidates(counters, ALL).isEmpty());
        Board late = FenUtilities.createGameFromFEN(FenUtilities.START_FEN.replace("0 1", "0 17"));
        assertTrue(bundled.candidates(late, new OpeningBook.Options(true, 32, true, false)).isEmpty());
        var book = small("1. e4 e5 2. Nf3 Nc6", 2);
        assertFalse(book.candidates(after("1. e4"), ALL).isEmpty());
        assertTrue(book.candidates(after("1. e4 e5"), ALL).isEmpty());
        assertTrue(book.candidates(after("1. e4"), new OpeningBook.Options(true, 1, true, false)).isEmpty());
    }

    @Test void disabledBookDeviationsAndAutomaticDrawsHaveNoCandidates() {
        assertTrue(bundled.candidates(Board.createStandardBoard(), new OpeningBook.Options(false, 32, true, true)).isEmpty());
        assertTrue(bundled.candidates(after("1. a3"), ALL).isEmpty());
        Board draw = FenUtilities.createGameFromFEN(FenUtilities.START_FEN.replace("0 1", "150 1"));
        assertTrue(bundled.candidates(draw, ALL).isEmpty());
    }

    @Test void sharpLinesAreOptionalAndOrdinaryBranchesRemainAvailable() throws Exception {
        String source = HEADER + "a\tSharp\tC20\tSharp\tforcing\t2\t1. e4 e5\tc.tsv\n"
                + "b\tQuiet\tD00\tQuiet\tquiet\t2\t1. d4 d5\td.tsv\n";
        var book = OpeningBook.read(new StringReader(source), Map.of());
        assertEquals(1, book.candidates(Board.createStandardBoard(), new OpeningBook.Options(true, 32, false, true)).size());
        assertEquals(2, book.candidates(Board.createStandardBoard(), ALL).size());
        Board gambit = after("1. e4 e5 2. f4");
        assertTrue(bundled.candidates(gambit, new OpeningBook.Options(true, 32, false, false)).isEmpty());
        assertFalse(bundled.candidates(gambit, ALL).isEmpty());
    }

    @Test void candidatesAreRevalidatedWhenIgnoredHistoryFlagsMakeAMoveIllegal() throws Exception {
        var book = small("1. e4", 1);
        Board.Builder builder = new Board.Builder();
        Board.createStandardBoard().getAllPieces().forEach(builder::setPiece);
        Board board = builder.setPiece(new Pawn(Alliance.WHITE, square("e2"), false)).setMoveMaker(Alliance.WHITE).build();
        assertEquals(PositionKey.of(Board.createStandardBoard()), PositionKey.of(board));
        assertTrue(book.candidates(board, ALL).isEmpty());
    }

    @Test void malformedIllegalDuplicateAndInvalidDepthDataFailClosed() {
        for (String source : List.of("", "wrong header", HEADER + "broken row", HEADER
                + "a\tDemo\tC20\tDemo\tmainline\t1\t1. e5\tc.tsv\n", HEADER
                + "a\tDemo\tC20\tDemo\tmainline\t3\t1. e4\tc.tsv\n", HEADER
                + "a\tDemo\tC20\tDemo\tunknown\t1\t1. e4\tc.tsv\n", HEADER
                + "a\tDemo\tC20\tDemo\tmainline\t1\t1. e4\tc.tsv\n"
                + "a\tDemo\tC20\tDemo\tmainline\t1\t1. e4\tc.tsv\n")) {
            assertThrows(IOException.class, () -> OpeningBook.read(new StringReader(source), Map.of()));
        }
        assertThrows(IllegalArgumentException.class, () -> new OpeningBook.Options(true, 0, true, true));
    }

    @Test void cancellationPropagatesWithoutClearingTheInterrupt() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> bundled.candidates(Board.createStandardBoard(), ALL));
            assertThrows(CancellationException.class, () -> OpeningBook.read(new StringReader(HEADER), Map.of()));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    @Test void malformedWeightsAndConflictingTransposedPreferencesAreRejected() {
        assertThrows(IOException.class, () -> OpeningBook.read(new StringReader(HEADER), Map.of("", Map.of("e2e4", -1))));
        assertThrows(IOException.class, () -> OpeningBook.read(new StringReader(HEADER), Map.of("", Map.of("bad", 10))));
        assertThrows(IOException.class, () -> OpeningBook.read(new StringReader(HEADER), Map.of(
                "1. Nf3 d5 2. g3 Nf6", Map.of("f1g2", 10),
                "1. g3 Nf6 2. Nf3 d5", Map.of("f1g2", 20))));
    }

    @TestFactory Stream<DynamicTest> promotionTypesAndCoordinateWeightsSurviveBookStorage() {
        return Stream.of("Q", "R", "B", "N").map(type -> DynamicTest.dynamicTest("promotion=" + type, () -> {
            String prefix = "1. a4 h5 2. a5 h4 3. a6 h3 4. axb7 hxg2";
            String source = HEADER + "p\tDemo\tA00\tDemo\tmainline\t10\t" + prefix + " 5. bxa8=" + type + " gxh1=Q\ta.tsv\n";
            var book = OpeningBook.read(new StringReader(source), Map.of(
                    prefix, Map.of("b7a8" + type.toLowerCase(), 40),
                    prefix + " 5. bxa8=" + type, Map.of("g2h1q", 20)));
            Board white = after(prefix);
            Move move = book.choose(white, ALL, new Random(1)).orElseThrow().move();
            assertEquals(type, ((Move.PawnPromotion) move).getPromotionPieceType().toString());
            Board black = white.currentPlayer().makeMove(move).getToBoard();
            Move reply = book.choose(black, ALL, new Random(1)).orElseThrow().move();
            assertEquals("Q", ((Move.PawnPromotion) reply).getPromotionPieceType().toString());
            assertTrue(black.currentPlayer().makeMove(reply).getMoveStatus().isDone());
        }));
    }

    @TestFactory Stream<DynamicTest> everyEligibleSourceEdgeCanBeSelectedAndIsBoardBound() throws Exception {
        try (var reader = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream(OpeningBookConfig.REPERTOIRE_RESOURCE), StandardCharsets.UTF_8))) {
            return reader.lines().filter(row -> !row.startsWith("#") && !row.startsWith("id\t") && !row.isBlank())
                    .map(row -> row.split("\t", -1)).map(fields -> DynamicTest.dynamicTest(fields[0], () -> {
                        var game = PgnCodec.read(fields[6] + " *");
                        int cap = Math.min(Integer.parseInt(fields[5]), OpeningBookConfig.maxPlies(fields[4]));
                        for (int i = 0; i < cap; i++) {
                            Move expected = game.moves().get(i);
                            Board board = expected.getBoard();
                            String before = FenUtilities.createFENFromGame(board);
                            var choices = unweighted.candidates(board, ALL);
                            assertTrue(choices.stream().anyMatch(choice -> choice.move().equals(expected)), expected.toString());
                            for (var choice : choices) {
                                assertSame(board, choice.move().getBoard());
                                assertTrue(board.currentPlayer().makeMove(choice.move()).getMoveStatus().isDone());
                            }
                            assertEquals(before, FenUtilities.createFENFromGame(board));
                        }
                    })).toList().stream();
        }
    }

    @Test void profileCeilingsShortenLongerSourceRowsWithoutDisablingTheBook() throws Exception {
        try (var reader = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream(OpeningBookConfig.REPERTOIRE_RESOURCE), StandardCharsets.UTF_8))) {
            String[] row = reader.lines().filter(line -> !line.startsWith("#") && !line.startsWith("id\t") && !line.isBlank())
                    .map(line -> line.split("\t", -1)).filter(fields -> Integer.parseInt(fields[5]) > OpeningBookConfig.MAINLINE_MAX_PLIES)
                    .findFirst().orElseThrow();
            var book = small(row[6], Integer.parseInt(row[5])); // Reclassify a longer forcing path as mainline.
            var game = PgnCodec.read(row[6] + " *");
            assertFalse(book.candidates(Board.createStandardBoard(), ALL).isEmpty());
            Board beyondCap = game.moves().get(OpeningBookConfig.MAINLINE_MAX_PLIES).getBoard();
            assertTrue(book.candidates(beyondCap, ALL).isEmpty());
        }
    }
}
