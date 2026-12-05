import application.*;
import engine.board.*;
import engine.pieces.Piece;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import pgn.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

public class TestPgnCodec {
    @TestFactory
    Stream<DynamicTest> standardGameMainlinesRoundTrip() {
        return Stream.of("1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 *",
                "1.f3 e5 2.g4 Qh4# 0-1",
                "1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0",
                "1. e4 a6 2. e5 d5 3. exd6 *",
                "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. O-O Nf6 5. d3 O-O *",
                "1. e4 e5 1/2-1/2", "*")
                .map(text -> DynamicTest.dynamicTest(text, () -> assertRoundTrip(PgnCodec.read(text))));
    }

    @Test
    void commentsNagsAndNestedVariationsDoNotBecomeMainlineMoves() {
        PgnGame game = PgnCodec.read("1.e4! {pawn (not a variation)} $1 e5 ; reply\n"
                + "2.Nf3 (2.Bc4 Nc6 (2...Nf6)) Nc6!? *");
        assertEquals(4, game.moves().size());
        assertTrue(PgnCodec.write(game).contains("1. e4 e5 2. Nf3 Nc6 *"));
        assertRoundTrip(game);
    }

    @Test
    void customBlackRootPreservesMoveNumberCountersAndSetupTags() {
        String fen = "7k/8/8/8/8/8/8/R6K b - - 7 42";
        PgnGame game = PgnCodec.read(header(fen) + "42...Kh7 43.Ra2 *");
        String output = PgnCodec.write(game);
        assertTrue(output.contains("42... Kh7 43. Ra2 *"));
        assertTrue(output.contains("[SetUp \"1\"]"));
        assertTrue(output.contains("[FEN \"" + fen + "\"]"));
        assertEquals(43, game.finalBoard().getFullMoveNumber());
        assertEquals(9, game.finalBoard().getHalfMoveClock());
        assertRoundTrip(game);
    }

    @TestFactory
    Stream<DynamicTest> allPromotionChoicesAndColoursRoundTrip() {
        List<DynamicTest> cases = new ArrayList<>();
        for (boolean white : List.of(true, false)) for (boolean capture : List.of(false, true)) {
            for (Piece.PieceType type : List.of(Piece.PieceType.QUEEN, Piece.PieceType.ROOK,
                    Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT)) {
                cases.add(DynamicTest.dynamicTest(white + " " + capture + " " + type, () -> {
                    String fen = white
                            ? capture ? "r6k/1P6/8/8/8/8/8/7K w - - 0 8" : "7k/P7/8/8/8/8/8/7K w - - 0 8"
                            : capture ? "7k/8/8/8/8/8/1p6/R6K b - - 0 8" : "7k/8/8/8/8/8/p7/7K b - - 0 8";
                    String san = (capture ? "bx" : "") + (white ? "a8" : "a1") + "=" + type;
                    String result = type == Piece.PieceType.BISHOP || type == Piece.PieceType.KNIGHT ? "1/2-1/2" : "*";
                    PgnGame game = PgnCodec.read(header(fen) + (white ? "8." : "8...") + san + " " + result);
                    assertEquals(type, assertInstanceOf(Move.PawnPromotion.class, game.moves().get(0)).getPromotionPieceType());
                    assertRoundTrip(game);
                }));
            }
        }
        return cases.stream();
    }

    @TestFactory
    Stream<DynamicTest> sanUsesFileRankAndFullSquareDisambiguation() {
        record Case(String fen, String move, String san) {}
        return Stream.of(
                new Case("7k/8/8/8/8/8/8/1N3N1K w - - 0 1", "b1d2", "Nbd2"),
                new Case("7k/8/8/8/8/N7/8/N6K w - - 0 1", "a1c2", "N1c2"),
                new Case("7k/8/8/1N6/8/1N3N2/8/7K w - - 0 1", "b3d4", "Nb3d4"),
                new Case("4r2k/8/8/8/8/8/R3R3/4K3 w - - 0 1", "a2c2", "Rc2"),
                new Case("5k2/8/8/8/8/8/8/4K2R w K - 0 1", "e1g1", "O-O+"),
                new Case("3k4/8/8/8/8/8/8/R3K3 w Q - 0 1", "e1c1", "O-O-O+")
        ).map(c -> DynamicTest.dynamicTest(c.san(), () -> {
            Board board = FenUtilities.createGameFromFEN(c.fen());
            Move move = move(board, c.move());
            assertEquals(c.san(), San.format(board, move));
            assertEquals(move, San.parse(board, c.san()));
            PgnGame game = PgnCodec.read(header(c.fen()) + "1. " + c.san() + " *");
            assertRoundTrip(game);
        }));
    }

    @Test
    void ambiguousSanAndFalseCheckMarkersAreRejected() {
        Board ambiguous = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/8/1N3N1K w - - 0 1");
        assertThrows(IllegalArgumentException.class, () -> San.parse(ambiguous, "Nd2"));
        assertThrows(IllegalArgumentException.class, () -> San.parse(Board.createStandardBoard(), "e4+"));
        assertThrows(IllegalArgumentException.class, () -> San.parse(Board.createStandardBoard(), "e4#"));
        Board castle = FenUtilities.createGameFromFEN("5k2/8/8/8/8/8/8/4K2R w K - 0 1");
        assertEquals(San.parse(castle, "O-O+"), San.parse(castle, "0-0+"));
    }

    @TestFactory
    Stream<DynamicTest> malformedGamesFailInsteadOfReturningEmptyValidGames() {
        return Stream.of("", "garbage", "{only a comment}", "1. e4+ *",
                "1. e4 e5 1. Nf3 *", "1...e4 *", "1..e4 *",
                "1. e4 {unclosed", "1. e4 (unclosed", "1. e4 ) *", "1. e4 } *",
                "1. e4 * e5", "1. e4 * 1.", "1. e4 * *",
                "[Result \"1-0\"]\n1. e4 0-1",
                "[Result \"wrong\"]\n*",
                "[Event \"A\"]\n[Event \"B\"]\n*",
                "[Event no-quotes]\n*",
                "[Event \"bad\nline\"] *",
                "[Event \"bad\\q\"] *",
                "[SetUp \"1\"]\n*",
                "[FEN \"" + FenUtilities.START_FEN + "\"]\n*",
                "[SetUp \"0\"]\n[FEN \"" + FenUtilities.START_FEN + "\"]\n*",
                "[PlyCount \"7\"]\n1. e4 *",
                "1. f3 e5 2. g4 Qh4# 1-0",
                "1. f3 e5 2. g4 Qh4# 3. a3 0-1",
                "1. e4 * [Event \"another game\"] *")
                .map(text -> DynamicTest.dynamicTest(text.isEmpty() ? "empty" : text,
                        () -> assertThrows(IllegalArgumentException.class, () -> PgnCodec.read(text))));
    }

    @Test
    void escapedUnicodeTagsArePreservedAndCollectionsAreImmutable() {
        Map<String, String> tags = new LinkedHashMap<>();
        tags.put("Event", "Caf\u00e9 \"Open\" \\ Final");
        tags.put("White", "M\u00fcller");
        tags.put("Annotator", "Scorpion");
        PgnGame game = PgnCodec.read(tags, "1. e4 *");
        PgnGame loaded = PgnCodec.read(PgnCodec.write(game));
        assertEquals(tags.get("Event"), loaded.tags().get("Event"));
        assertEquals(tags.get("White"), loaded.tags().get("White"));
        assertEquals("Scorpion", loaded.tags().get("Annotator"));
        assertThrows(UnsupportedOperationException.class, () -> loaded.tags().clear());
        assertThrows(UnsupportedOperationException.class, () -> loaded.moves().clear());
    }

    @Test
    void savingTwiceReplacesFileAndFailedValidationPreservesOldFile(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("game.pgn");
        PgnCodec.save(file.toFile(), PgnCodec.read("1. e4 *"));
        PgnGame replacement = PgnCodec.read("1. d4 d5 *");
        PgnCodec.save(file.toFile(), replacement);
        String saved = Files.readString(file);
        assertFalse(saved.contains("1. e4"));
        assertRoundTrip(PgnCodec.read(file.toFile()));
        Board differentRoot = play(Board.createStandardBoard(), "g1f3", "g8f6");
        PgnGame invalid = new PgnGame(differentRoot,
                List.of(move(Board.createStandardBoard(), "e2e4")), Map.of(), "*");
        assertThrows(IllegalArgumentException.class, () -> PgnCodec.save(file.toFile(), invalid));
        assertEquals(saved, Files.readString(file));
    }

    @Test
    void sessionImportRestoresHistoryUndoMetadataAndRecordedResult() {
        PgnGame game = PgnCodec.read(Map.of("Event", "Imported", "White", "Player"),
                "1. e4 e5 2. Nf3 1-0");
        GameSession session = new GameSession(Board.createStandardBoard());
        var before = session.snapshot();
        session.loadGame(game);
        assertFalse(session.isCurrent(before));
        assertEquals(3, session.getMoves().size());
        assertEquals("1-0", session.getResult().pgnToken());
        assertTrue(session.getResult().isTerminal());
        assertFalse(session.applyMove(move(session.getBoard(), "b8c6")).getMoveStatus().isDone());
        assertEquals("Imported", session.exportGame().tags().get("Event"));
        session.undoLastMove();
        assertEquals("*", session.getResult().pgnToken());
        assertEquals(2, session.getMoves().size());
        assertEquals("*", PgnCodec.read(PgnCodec.write(session.exportGame())).result());
    }

    @Test
    void controllerInvalidImportPreservesActiveJobAndValidImportCancelsIt() {
        GameSession session = new GameSession(Board.createStandardBoard());
        boolean[] cancelled = {false};
        List<GameController.Outcome> outcomes = new ArrayList<>();
        GameController controller = new GameController(session,
                (board, depth, success, failure) -> () -> cancelled[0] = true,
                side -> null, new GameController.Listener() {
                    @Override public void onGameOver(GameController.Outcome outcome, engine.Alliance side) {
                        outcomes.add(outcome);
                    }
                });
        controller.configure(new GameController.Settings(true, false, 2));
        var before = session.snapshot();
        assertThrows(IllegalArgumentException.class, () -> controller.loadPgn("not a game"));
        assertTrue(session.isCurrent(before));
        assertFalse(cancelled[0]);
        controller.loadPgn("1. e4 e5 1-0");
        assertTrue(cancelled[0]);
        assertEquals(List.of(GameController.Outcome.RECORDED_WIN), outcomes);
        assertFalse(controller.isThinking());
        assertEquals("1-0", PgnCodec.read(controller.exportPgn()).result());
    }

    @Test
    void invalidPreparedGameCannotPartiallyReplaceSession() {
        GameSession session = new GameSession(Board.createStandardBoard());
        session.applyMove(move(session.getBoard(), "d2d4"));
        var before = session.snapshot();
        List<Move> history = session.getMoves();
        PgnGame invalid = new PgnGame(Board.createStandardBoard(),
                List.of(move(Board.createStandardBoard(), "e2e6")), Map.of(), "*");
        assertThrows(IllegalArgumentException.class, () -> session.loadGame(invalid));
        assertTrue(session.isCurrent(before));
        assertEquals(history, session.getMoves());
    }

    @Test
    void headerCommentsAndEscapeLinesAreAcceptedWithoutChangingTags() {
        PgnGame game = PgnCodec.read("% export note\n{header note}\n[Event \"Game\"]\n"
                + "; between tags\n{another note}\n[Site \"Local\"]\n1. e4 *");
        assertEquals("Game", game.tags().get("Event"));
        assertEquals("Local", game.tags().get("Site"));
        assertEquals(1, game.moves().size());
        assertRoundTrip(game);
    }

    @Test
    void resultOnlyEmptyGameAndBomInputRemainReadable() {
        assertEquals("*", PgnCodec.read("\uFEFF*").result());
        assertTrue(PgnCodec.read("*").moves().isEmpty());
        assertRoundTrip(PgnCodec.read("*"));
    }

    @TestFactory
    Stream<DynamicTest> deterministicLegalGamesRoundTripBeyondHandPickedOpenings() {
        return java.util.stream.IntStream.range(0, 6).mapToObj(seed ->
                DynamicTest.dynamicTest("seed " + seed, () -> {
                    Random random = new Random(seed);
                    GameSession session = new GameSession(Board.createStandardBoard());
                    for (int ply = 0; ply < 24 && !session.getResult().isTerminal(); ply++) {
                        Board board = session.getBoard();
                        List<Move> legal = board.currentPlayer().getLegalMoves().stream()
                                .filter(move -> board.currentPlayer().makeMove(move).getMoveStatus().isDone()).toList();
                        assertTrue(session.applyMove(legal.get(random.nextInt(legal.size())))
                                .getMoveStatus().isDone());
                    }
                    assertRoundTrip(session.exportGame());
                    PgnGame parsed = PgnCodec.read(PgnCodec.write(session.exportGame()));
                    assertEquals(FenUtilities.createFENFromGame(session.getBoard()),
                            FenUtilities.createFENFromGame(parsed.finalBoard()));
                }));
    }

    @Test
    void legacyFactoryValidatesRatherThanSilentlyAcceptingMalformedText() throws Exception {
        PGNGameTags tags = new PGNGameTags.TagsBuilder().build();
        assertFalse(GameFactory.createGame(tags, "not chess", "*").isValid());
        assertTrue(GameFactory.createGame(tags, "1. e4 e5", "*").isValid());
        assertEquals(List.of("e4", "e5"), PGNUtilities.processMoveText("1. e4 e5 *"));
        assertThrows(ParsePGNException.class, () -> PGNUtilities.processMoveText("not chess"));
    }

    private static String header(String fen) {
        return "[SetUp \"1\"]\n[FEN \"" + fen + "\"]\n\n";
    }

    private static void assertRoundTrip(PgnGame game) {
        String text = PgnCodec.write(game);
        for (String line : text.split("\n")) {
            if (!line.startsWith("[")) assertTrue(line.length() <= 79, "Movetext must be wrapped");
        }
        PgnGame loaded = PgnCodec.read(text);
        assertEquals(game.result(), loaded.result());
        assertEquals(game.moves().size(), loaded.moves().size());
        assertEquals(FenUtilities.createFENFromGame(game.startingBoard()),
                FenUtilities.createFENFromGame(loaded.startingBoard()));
        assertEquals(FenUtilities.createFENFromGame(game.finalBoard()),
                FenUtilities.createFENFromGame(loaded.finalBoard()));
        assertEquals(text, PgnCodec.write(loaded));
    }
}
