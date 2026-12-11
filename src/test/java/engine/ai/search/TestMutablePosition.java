package engine.ai.search;

import engine.ai.evaluation.StandardBoardEvaluator;
import engine.bitBoard.Zobrist;
import engine.board.*;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestMutablePosition {
    @Test void deferredSearchChildrenKeepExactCheckGuardsAndRestoreTheParent() {
        for (String fen : List.of(FenUtilities.START_FEN,
                "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
                "5k2/8/8/8/8/8/8/4K2R w K - 0 1",
                "4k2r/8/8/8/8/8/8/5K2 b k - 0 1",
                "6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1",
                "8/8/8/R2pP2k/8/8/8/6K1 w - d6 0 1",
                "7k/P7/8/8/8/8/8/7K w - - 0 1",
                "k7/8/8/8/8/8/7p/K7 b - - 0 1",
                "4r1k1/pp3ppp/8/8/8/8/PP3PPP/4K2R w K - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var position = new MutablePosition(board, true); var root = position.root;
            long hash = position.bits.zobristKey, flags = root.incrementalFlagHash();
            for (var move : root.currentPlayer().getLegalMoves()) {
                var expected = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, code(move)));
                var child = root.searchChild(move);
                assertEquals(expected.getMoveStatus().isDone(), child != null);
                if (child == null) continue;
                assertNull(child.white.pieces); // Legality did not build evaluation/history/candidate metadata.
                for (int repeat = 0; repeat < 2; repeat++) {
                    assertEquals(expected.getToBoard().whitePlayer().isInCheck(), child.white.isInCheck());
                    assertEquals(expected.getToBoard().blackPlayer().isInCheck(), child.black.isInCheck());
                    assertSame(root, position.active);
                    assertEquals(hash, position.bits.zobristKey);
                    assertEquals(flags, root.incrementalFlagHash());
                    assertEquals(fen, position.bits.currentFen());
                }
                position.enter(child);
                try { parity(expected.getToBoard(), child); }
                finally { position.leave(child); }
                assertEquals(hash, position.bits.zobristKey);
                assertEquals(flags, root.incrementalFlagHash());
                assertSame(root, position.active);
            }
        }
    }

    private static String code(MutablePosition.Step move) {
        return BoardUtils.INSTANCE.getPositionAtCoordinate(move.getCurrentCoordinate()) + BoardUtils.INSTANCE.getPositionAtCoordinate(move.to)
                + (move.promotion == null ? "" : move.promotion.toString().toLowerCase(Locale.ROOT));
    }
    private static void parity(Board board, MutablePosition.Node node) {
        String fen = FenUtilities.createFENFromGame(board);
        assertEquals(fen, node.owner.bits.currentFen());
        assertEquals(Zobrist.calculateZobristKey(node.owner.bits), node.owner.bits.zobristKey);
        assertEquals(board.getHalfMoveClock(), node.halfmove);
        assertEquals(board.getFullMoveNumber(), node.fullmove);
        assertEquals(PositionKey.occurrences(board), node.occurrences(), fen);
        for (int square = 0; square < 64; square++) {
            Piece expected = board.getPiece(square); var actual = node.getPiece(square);
            assertEquals(expected == null, actual == null, fen);
            if (expected != null) { assertEquals(expected.getPieceType(), actual.getPieceType()); assertEquals(expected.isFirstMove(), actual.isFirstMove()); }
        }
        for (boolean white : List.of(true,false)) {
            var side = white ? board.whitePlayer() : board.blackPlayer(); var actual = white ? node.white : node.black;
            assertEquals(side.isInCheck(), actual.checked, fen);
            assertEquals(side.isCastled(), actual.isCastled(), fen);
            assertEquals(side.getActivePieces().stream().map(Piece::getPiecePosition).toList(), actual.pieces.stream().map(MutablePosition.UnitData::getPiecePosition).toList(), fen);
            assertEquals(side.getLegalMoves().stream().map(CoordinateMoveCodec::encode).toList(), actual.getLegalMoves().stream().map(TestMutablePosition::code).toList(), fen);
        }
        for (var move : node.currentPlayer().getLegalMoves()) {
            Move expected = CoordinateMoveCodec.decode(board, code(move));
            assertEquals(board.currentPlayer().makeMove(expected).getMoveStatus().isDone(), node.kingSafe(move), fen + " " + code(move));
        }
        for (boolean continuation : List.of(false,true)) for (boolean synthetic : List.of(false,true)) {
            GameResult result = synthetic ? GameResult.forSearchWithoutHistory(board) : continuation ? GameResult.forSearchContinuation(board) : GameResult.forBoard(board);
            assertEquals(result, node.result(continuation, synthetic), fen);
            assertEquals(StandardBoardEvaluator.get().breakdown(board, 0, result, null),
                    StandardBoardEvaluator.get().breakdown(node, 0, result, null), fen);
        }
        assertEquals(QueenThreats.context(board), node.threatContext, fen);
        assertEquals(CheckingMoves.allowsEvasionChecks(board), node.evasionChecks, fen);
    }
    @Test void completeStateCandidatesEvaluationAndUndoMatchSeededObjectPlay() {
        Random random = new Random(20261211);
        for (String fen : List.of(FenUtilities.START_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            MutablePosition position = new MutablePosition(board); var node = position.root;
            long hash = position.bits.zobristKey; var identity = node.repetition;
            List<Board> boards = new ArrayList<>();
            for (int ply = 0; ply < 70; ply++) {
                parity(board, node);
                var legal = node.currentPlayer().getLegalMoves().stream().filter(node::kingSafe).toList();
                if (legal.isEmpty()) break;
                var step = legal.get(random.nextInt(legal.size()));
                var child = node.child(step); boards.add(board);
                board = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board, code(step))).getToBoard();
                position.enter(child); node = child;
            }
            while (node.parent != null) {
                position.leave(node); node = node.parent; board = boards.remove(boards.size()-1); parity(board, node);
            }
            assertEquals(hash, position.bits.zobristKey); assertEquals(identity, node.repetition);
        }
    }
    @Test void fullSearchRetainsExactFixedWorkSignatures() throws Exception {
        for (var fixture : PositionBenchmark.fixtures()) for (boolean lmr : List.of(false, true)) {
            Board board = FenUtilities.createGameFromFEN(fixture.fen());
            var options = new SearchOptions(false, lmr, false, true, false);
            var limits = new SearchLimits(fixture.depth(), 50000, Long.MAX_VALUE);
            var expected = new IterativeSearch(() -> 0L, 16384, true, true, true, 4096, true, true, options).search(board, limits);
            var actual = new MutableSearch(() -> 0L, 16384, true, true, true, 4096, true, true, options).search(board, limits, new SearchControl(), true, true, null);
            assertEquals(Arrays.asList(expected.move(), expected.score(), expected.completedDepth(), expected.nodes(), expected.principalVariation(),
                    expected.cacheHits(), expected.cacheCutoffs(), expected.pvsProbes(), expected.pvsResearches(), expected.lmrProbes(), expected.lmrResearches()),
                    Arrays.asList(actual.move(), actual.score(), actual.completedDepth(), actual.nodes(), actual.principalVariation(),
                    actual.cacheHits(), actual.cacheCutoffs(), actual.pvsProbes(), actual.pvsResearches(), actual.lmrProbes(), actual.lmrResearches()), fixture.id()+" lmr="+lmr);
        }
    }
    @Test void detachedNullDomainMaintainsBothClocksAndRestoresAllState() {
        List<Board> roots = new ArrayList<>();
        for (engine.Alliance side : engine.Alliance.values()) {
            Board.Builder builder = new Board.Builder().setMoveMaker(side).setClocks(17,42);
            Board.createStandardBoard().getAllPieces().forEach(builder::setPiece); roots.add(builder.build());
        }
        roots.add(FenUtilities.createGameFromFEN("6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 19"));
        for (Board board : roots) {
            var position = new MutablePosition(board,true); var root = position.root; var key = root.numericKey(true);
            String before = position.bits.currentFen(); var child = root.nullChild();
            position.enter(child);
            try {
                Board expected = SelectiveSearchPolicy.nullSnapshot(board); parity(expected,child);
                assertEquals(0,position.bits.fiftyMoveCounter); assertEquals(board.getFullMoveNumber(),position.bits.plyCount/2+1);
                var step = child.currentPlayer().getLegalMoves().stream().filter(child::kingSafe).findFirst().orElseThrow();
                var real = child.child(step); position.enter(real);
                try { parity(expected.currentPlayer().makeMove(CoordinateMoveCodec.decode(expected,step.coordinate())).getToBoard(),real); }
                finally { position.leave(real); }
            } finally { position.leave(child); }
            assertEquals(before,position.bits.currentFen()); assertEquals(key,root.numericKey(true)); parity(board,root);
        }
        for (engine.Alliance side : engine.Alliance.values()) {
            Board.Builder builder = new Board.Builder().setMoveMaker(side).setClocks(0,Integer.MAX_VALUE);
            Board.createStandardBoard().getAllPieces().forEach(builder::setPiece);
            Board board = builder.build(); var position = new MutablePosition(board,true); String before = position.bits.currentFen();
            var child = position.root.nullChild(); position.enter(child);
            try { assertEquals(FenUtilities.createFENFromGame(SelectiveSearchPolicy.nullSnapshot(board)),position.bits.currentFen()); }
            finally { position.leave(child); }
            assertEquals(before,position.bits.currentFen());
        }
    }
    @Test void recordedQualityGapsRetainObjectAndMutableSemanticsWithFullHistories() throws Exception {
        try (var stream = getClass().getResourceAsStream("/benchmarks/throughput-quality-20261211.tsv")) {
            assertNotNull(stream);
            for (String row : new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList()) {
                if (row.startsWith("#") || row.startsWith("id\t") || row.isBlank()) continue;
                String[] fields = row.split("\t",-1); Board board = FenUtilities.createGameFromFEN(fields[1]);
                for (String uci : fields[2].split(" ")) {
                    var transition = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board,uci));
                    assertTrue(transition.getMoveStatus().isDone()); board = transition.getToBoard();
                }
                assertEquals(fields[3],FenUtilities.createFENFromGame(board));
                var limits = new SearchLimits(Integer.parseInt(fields[4]),2000000,Long.MAX_VALUE);
                var object = new IterativeSearch(() -> 0L,16384,true,true,true,4096,true,true,new SearchOptions(false,true,false,true,false,false,false)).search(board,limits);
                var mutable = new IterativeSearch(() -> 0L,16384,true,true,true,4096,true,true,new SearchOptions(false,true,false,true,true,false,false)).search(board,limits);
                var numeric = new IterativeSearch(() -> 0L,16384,true,true,true,4096,true,true,new SearchOptions(false,true,false,true,true,true,false)).search(board,limits);
                assertEquals(limits.maxDepth(),object.completedDepth());
                assertEquals(Arrays.asList(object.move(),object.score(),object.nodes(),object.principalVariation()),
                        Arrays.asList(mutable.move(),mutable.score(),mutable.nodes(),mutable.principalVariation()),fields[0]);
                assertEquals(object.score(),numeric.score(),fields[0]); assertEquals(object.move(),numeric.move(),fields[0]);
                assertEquals(object.completedDepth(),numeric.completedDepth());
            }
        }
    }
    private static long perft(MutablePosition.Node node, int depth) {
        if (depth == 0) return 1;
        long total = 0, hash = node.owner.bits.zobristKey;
        for (var move : node.currentPlayer().getLegalMoves()) {
            var child = node.child(move); if (child == null) continue;
            node.owner.enter(child);
            try { total += perft(child, depth-1); } finally { node.owner.leave(child); }
            assertEquals(hash, node.owner.bits.zobristKey);
        }
        return total;
    }
    @Test void specialMovesAndPerftHaveExactRestoration() {
        assertEquals(8902, perft(new MutablePosition(Board.createStandardBoard()).root, 3));
        assertEquals(97862, perft(new MutablePosition(FenUtilities.createGameFromFEN("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1")).root, 3));
        for (String fen : List.of("4k2r/8/8/8/8/8/8/R3K3 w Qk - 0 1", "6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1", "8/k1P5/2K5/8/8/8/8/8 w - - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen); var position = new MutablePosition(board);
            for (var step : position.root.currentPlayer().getLegalMoves()) {
                var child = position.root.child(step); if (child == null) continue;
                Board expected = board.currentPlayer().makeMove(CoordinateMoveCodec.decode(board,code(step))).getToBoard();
                position.enter(child);
                try { parity(expected,child); } finally { position.leave(child); }
                parity(board,position.root);
            }
        }
    }
}
