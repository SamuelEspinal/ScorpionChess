package protocol;

import engine.ai.search.*;
import engine.ai.evaluation.*;
import engine.ai.book.*;
import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestUciEngine {
    @Test void reportsCompletedDepthAndSelectivePlySeparatelyWithNodeAccounting() {
        try (Rig rig = new Rig()) {
            rig.command("setoption name OwnBook value false");
            rig.command("go depth 2"); rig.run();
            String info = rig.lines.stream().filter(line -> line.startsWith("info depth 2 ")).reduce((a,b) -> b).orElseThrow();
            assertTrue(info.contains(" seldepth "));
            String work = rig.lines.stream().filter(line -> line.startsWith("info string work ")).reduce((a,b) -> b).orElseThrow();
            Map<String,Long> counters = new HashMap<>();
            for (String token : work.substring("info string work ".length()).split(" ")) {
                String[] pair = token.split("="); counters.put(pair[0], Long.parseLong(pair[1]));
            }
            String[] fields = info.split(" ");
            assertEquals(counters.get("main") + counters.get("quiet"), Long.parseLong(fields[Arrays.asList(fields).indexOf("nodes") + 1]));
            assertEquals(counters.get("max_ply").longValue(), Long.parseLong(fields[Arrays.asList(fields).indexOf("seldepth") + 1]));
            assertTrue(counters.get("main") > 0 && counters.get("quiet") > 0);
        }
    }

    @Test void exceptionFallbackIsExplicitAndDoesNotInventACompletedDepthOrScore() {
        try (Rig rig = new Rig((board, limits, control) -> { throw new IllegalStateException("fixture"); })) {
            rig.command("go wtime 1 btime 1");
            rig.run();
            assertTrue(rig.lines.contains("info string search stop=ERROR fallback=true error=IllegalStateException"));
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("info depth ")));
        }
    }
    @Test void adaptiveClockCapturesTheMovingSidesClockAndLeavesMovetimeIndependent() {
        List<SearchLimits> seen = new ArrayList<>();
        try (Rig rig = new Rig((board, limits, control) -> {
            seen.add(limits);
            control.requestStop();
            return new IterativeSearch().search(board, limits, control);
        })) {
            rig.command("setoption name UseAdaptiveClock value true");
            rig.command("position startpos moves e2e4");
            rig.command("go wtime 100000 btime 3000 winc 500 binc 3000 movestogo 12");
            rig.run();
            assertEquals(new SearchLimits.ClockContext(3000, 3000, 12, true), seen.get(0).clockContext());
            assertTrue(rig.lines.stream().anyMatch(line -> line.contains("clock remaining_ms=3000 increment_ms=3000")));
            assertTrue(rig.lines.stream().anyMatch(line -> line.contains("stop=STOP_REQUEST fallback=true")));
            rig.command("go movetime 50");
            rig.run();
            assertNull(seen.get(1).clockContext());
            assertEquals(50, seen.get(1).maxMillis());
        }
    }

    @Test void numericAndRetainedTableOptionsAreCapturedPerJob() {
        List<SearchOptions> seen = new ArrayList<>();
        try (Rig rig = new Rig((board, limits, control) -> {
            seen.add(control.options()); control.requestStop();
            return new IterativeSearch(control.options()).search(board,limits,control);
        })) {
            rig.command("uci");
            assertTrue(rig.lines.contains("option name UseSafeTT type check default false"));
            assertTrue(rig.lines.contains("option name RetainTT type check default false"));
            rig.command("setoption name UseSafeTT value true"); rig.command("setoption name RetainTT value true");
            rig.command("go depth 1"); rig.run();
            assertTrue(seen.get(0).safeTranspositions()); assertTrue(seen.get(0).retainTranspositions());
            rig.command("setoption name RetainTT value false"); rig.command("go depth 1"); rig.run();
            assertTrue(seen.get(1).safeTranspositions()); assertFalse(seen.get(1).retainTranspositions());
        }
    }

    private static final class Rig implements AutoCloseable {
        final List<String> lines = new ArrayList<>();
        final ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        final UciEngine engine;
        Rig() { this((board, limits, control) -> new IterativeSearch().search(board, limits, control)); }
        Rig(UciEngine.Searcher search) { engine = new UciEngine(lines::add, jobs::add, search, null, () -> 0L); }
        void command(String command) { engine.accept(command); }
        void run() { jobs.remove().run(); }
        @Override public void close() { engine.close(); }
    }

    @Test void handshakeReadinessAndStopAreAvailableBeforeTheSearchWorkerRuns() {
        try (Rig rig = new Rig()) {
            rig.command("  uci \t");
            assertTrue(rig.lines.contains("uciok"));
            rig.command("go depth 4");
            rig.command("isready");
            assertEquals("readyok", rig.lines.get(rig.lines.size() - 1));
            rig.command("stop");
            rig.command("stop");
            rig.run();
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
            String best = rig.lines.stream().filter(line -> line.startsWith("bestmove ")).findFirst().orElseThrow().substring(9);
            Board root = rig.engine.currentBoard();
            assertTrue(root.currentPlayer().makeMove(CoordinateMoveCodec.decode(root, best)).getMoveStatus().isDone());
            assertFalse(rig.lines.stream().anyMatch(line -> line.contains("score cp 0")), "Unscored fallback must not invent a score");
        }
    }

    @Test void guardedClockIsCapturedPerRequestAndDoesNotAlterMovetime() {
        List<SearchLimits> seen = new ArrayList<>();
        try (Rig rig = new Rig((board, limits, control) -> {
            seen.add(limits);
            control.requestStop();
            return new IterativeSearch().search(board, limits, control);
        })) {
            rig.command("setoption name UseGuardedClock value true");
            rig.command("go wtime 300000 btime 300000 winc 3000 binc 3000");
            rig.run();
            assertEquals(TimeManagement.allocate(64, Long.MAX_VALUE, 300000, 3000, 0, true), seen.get(0));
            rig.command("go movetime 20");
            rig.run();
            assertFalse(seen.get(1).guardedClock());
            assertTrue(rig.lines.stream().anyMatch(line -> line.startsWith("info string timing ")));
        }
    }

    @Test void bitboardSelectionIsCapturedAndChangingItRevokesOldJobOutput() {
        List<Boolean> seen = new ArrayList<>();
        UciEngine[] active = new UciEngine[1];
        try (Rig rig = new Rig((board, limits, control) -> {
            seen.add(control.options().bitboards());
            if (seen.size() == 1) {
                active[0].accept("setoption name UseBitboards value false");
                assertTrue(control.options().bitboards());
            }
            return new IterativeSearch(control.options()).search(board, limits, control);
        })) {
            active[0] = rig.engine;
            rig.command("uci");
            assertTrue(rig.lines.contains("option name UseBitboards type check default " + engine.config.SearchPolicyConfig.BITBOARDS_ENABLED));
            rig.command("setoption name UseBitboards value true");
            rig.command("go depth 2 nodes 5000");
            rig.run();
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("bestmove ")));
            rig.command("go depth 2 nodes 5000");
            rig.run();
            assertEquals(List.of(true, false), seen);
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
        }
    }

    @Test void positionIsTransactionalIncludingUnderpromotionCastlingAndEnPassant() {
        try (Rig rig = new Rig()) {
            rig.command("position startpos moves e2e4 e7e5 g1f3");
            Board original = rig.engine.currentBoard();
            rig.command("position startpos moves e2e4 e7e4");
            assertSame(original, rig.engine.currentBoard());
            rig.command("position fen nonsense");
            assertSame(original, rig.engine.currentBoard());
            rig.command("position fen 7k/8/8/8/8/8/8/7K b - - 0 2147483647 moves h8g8");
            assertSame(original, rig.engine.currentBoard());
            for (String move : List.of("a7a8n", "a7a8r", "a7a8b", "a7a8q")) {
                rig.command("position fen 7k/P7/8/8/8/8/8/7K w - - 0 1 moves " + move);
                assertEquals(move.substring(4).toUpperCase(Locale.ROOT), rig.engine.currentBoard().getPiece(0).getPieceType().toString());
            }
            Board promoted = rig.engine.currentBoard();
            rig.command("position fen 7k/P7/8/8/8/8/8/7K w - - 0 1 moves a7a8");
            assertSame(promoted, rig.engine.currentBoard());
            rig.command("position fen k7/8/8/8/8/8/8/4K2R w K - 0 1 moves e1g1");
            assertEquals("K", rig.engine.currentBoard().getPiece(BoardUtils.INSTANCE.getCoordinateAtPosition("g1")).getPieceType().toString());
            rig.command("position fen 6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1 moves e5d6");
            assertNull(rig.engine.currentBoard().getPiece(BoardUtils.INSTANCE.getCoordinateAtPosition("d5")));
        }
    }

    @Test void clocksUseTheMovingSideAndMovetimeTakesPrecedence() {
        List<SearchLimits> seen = new ArrayList<>();
        try (Rig rig = new Rig((board, limits, control) -> {
            seen.add(limits);
            control.requestStop();
            return new IterativeSearch().search(board, limits, control);
        })) {
            rig.command("position startpos moves e2e4");
            rig.command("go wtime 300000 btime 30000 winc 5000 binc 1000 movestogo 10 depth 5 nodes 500");
            rig.run();
            assertEquals(TimeManagement.allocate(5, 500, 30000, 1000, 10), seen.get(0));
            rig.command("go movetime 20 wtime 300000 btime 30000 depth 1");
            rig.run();
            assertEquals(20, seen.get(1).maxMillis());
            assertEquals(20, seen.get(1).softMillis());
        }
    }

    @Test void replacementNewgameAndQuitRevokeLateOutputEvenForTheSameBoard() {
        UciEngine[] engine = new UciEngine[1];
        int[] calls = {0};
        try (Rig rig = new Rig((board, limits, control) -> {
            if (calls[0]++ == 0) engine[0].accept("ucinewgame");
            return new IterativeSearch().search(board, new SearchLimits(1, 10000, 1000), control);
        })) {
            engine[0] = rig.engine;
            rig.command("go depth 1");
            rig.run();
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("bestmove")));
            rig.command("go depth 1");
            rig.command("position startpos moves d2d4");
            rig.run();
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("bestmove")));
            rig.command("go depth 1");
            rig.command("quit");
            rig.run();
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("bestmove")));
        }
    }

    @Test void searchmovesRestrictTheRootAndBadCommandsDoNotReplaceThePosition() {
        try (Rig rig = new Rig()) {
            Board root = rig.engine.currentBoard();
            rig.command("go searchmoves g1f3 depth 2 nodes 10000");
            rig.run();
            assertTrue(rig.lines.contains("bestmove g1f3"));
            rig.command("go searchmoves a1a8 depth 1");
            rig.command("go depth -1");
            rig.command("go movetime");
            rig.command("setoption name Unsupported value 123");
            assertTrue(rig.jobs.isEmpty());
            assertSame(root, rig.engine.currentBoard());
        }
    }

    @Test void terminalNullMovesAndMateInfoUseProtocolCoordinatesAndScorePerspective() {
        try (Rig rig = new Rig()) {
            rig.command("position fen k7/1Q6/2K5/8/8/8/8/8 b - - 0 1");
            rig.command("go depth 1");
            rig.run();
            assertTrue(rig.lines.contains("bestmove 0000"));
            assertTrue(rig.lines.stream().anyMatch(line -> line.contains("score mate 0")));
        }
    }

    @Test void blackInfoScoresAreConvertedFromWhitePositiveToSideToMove() {
        try (Rig rig = new Rig((board, limits, control) -> {
            var move = board.currentPlayer().getLegalMoves().stream()
                    .filter(candidate -> board.currentPlayer().makeMove(candidate).getMoveStatus().isDone()).findFirst().orElseThrow();
            return new SearchResult(move, 123, 1, 1, 0, List.of(move), SearchResult.StopReason.DEPTH_LIMIT, 0, 0, 0);
        })) {
            rig.command("position startpos moves e2e4");
            rig.command("go depth 1");
            rig.run();
            assertTrue(rig.lines.stream().anyMatch(line -> line.contains("score cp -123")));
        }
    }

    @Test void failedPositionDoesNotRevokeAnOtherwiseValidSearch() {
        try (Rig rig = new Rig()) {
            rig.command("go depth 1");
            rig.command("position startpos moves e2e5");
            rig.run();
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
        }
    }

    @Test void infiniteSearchWaitsForStopAndReadinessStillResponds() throws Exception {
        var lines = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var computed = new java.util.concurrent.CountDownLatch(1);
        var best = new java.util.concurrent.CountDownLatch(1);
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (UciEngine engine = new UciEngine(line -> {
            lines.add(line);
            if (line.startsWith("bestmove ")) best.countDown();
        }, worker, (board, limits, control) -> {
            var result = new IterativeSearch().search(board, limits, control);
            computed.countDown();
            return result;
        })) {
            engine.accept("go infinite depth 1");
            assertTrue(computed.await(10, java.util.concurrent.TimeUnit.SECONDS));
            engine.accept("isready");
            assertTrue(lines.contains("readyok"));
            assertEquals(1, best.getCount());
            engine.accept("stop");
            assertTrue(best.await(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1, lines.stream().filter(line -> line.startsWith("bestmove ")).count());
        } finally { worker.shutdownNow(); }
    }

    @Test void queuedReplacementAndEofCannotPublishObsoleteMoves() throws Exception {
        try (Rig rig = new Rig()) {
            Board root = rig.engine.currentBoard();
            rig.command("go depth 1");
            rig.command("go depth 1");
            rig.run();
            assertFalse(rig.lines.stream().anyMatch(line -> line.startsWith("bestmove ")));
            rig.run();
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
            assertSame(root, rig.engine.currentBoard(), "Protocol results do not automatically commit a game move");
            rig.command("go depth 1");
            rig.engine.run(new java.io.StringReader(""));
            rig.run();
            assertEquals(1, rig.lines.stream().filter(line -> line.startsWith("bestmove ")).count());
            assertFalse(rig.engine.accept("isready"));
        }
    }

    @Test void aWorkerFailureReturnsALegalFallbackAndKeepsTheReaderUsable() {
        try (Rig rig = new Rig((board, limits, control) -> { throw new IllegalStateException("simulated"); })) {
            rig.command("go depth 1 searchmoves g1f3");
            rig.run();
            assertTrue(rig.lines.contains("bestmove g1f3"));
            assertTrue(rig.lines.stream().anyMatch(line -> line.startsWith("info string search failed:")));
            rig.command("isready");
            assertEquals("readyok", rig.lines.get(rig.lines.size() - 1));
        }
    }
}
