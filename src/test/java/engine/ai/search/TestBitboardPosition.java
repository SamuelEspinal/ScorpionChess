package engine.ai.search;

import engine.board.*;
import engine.ai.evaluation.StandardBoardEvaluator;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestBitboardPosition {
    private static List<Move> legal(Board board) {
        return board.currentPlayer().getLegalMoves().stream().filter(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone()).toList();
    }
    private static int oracle(Board board, int depth) {
        GameResult result = GameResult.forSearchContinuation(board);
        if (depth == 0 || result.isTerminal()) return StandardBoardEvaluator.get().evaluate(board, 0, result);
        boolean white = board.currentPlayer().getAlliance().isWhite();
        int best = white ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (Move move : legal(board)) {
            int value = oracle(board.currentPlayer().makeMove(move).getToBoard(), depth - 1);
            best = white ? Math.max(best, value) : Math.min(best, value);
        }
        return best;
    }
    private static int adapted(BitboardPosition position, int depth) {
        Board board = position.snapshot();
        GameResult result = GameResult.forSearchContinuation(board);
        if (depth == 0 || result.isTerminal()) return StandardBoardEvaluator.get().evaluate(board, 0, result);
        boolean white = board.currentPlayer().getAlliance().isWhite();
        int best = white ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        long hash = position.hash();
        for (Move move : position.legalMoves()) {
            position.push(move);
            int value;
            try { value = adapted(position, depth - 1); }
            finally { position.pop(); }
            assertSame(board, position.snapshot());
            assertEquals(hash, position.hash());
            best = white ? Math.max(best, value) : Math.min(best, value);
        }
        return best;
    }
    @Test void searchPrivateAdapterMatchesIndependentMinimaxAtSmallDepths() {
        for (String fen : List.of(FenUtilities.START_FEN,
                "4k2r/8/8/8/8/8/8/R3K3 w Qk - 0 1", "6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1",
                "8/k1P5/2K5/8/8/8/8/8 w - - 0 1", "6k1/8/8/8/8/8/P7/6KR w - - 99 51")) {
            Board root = FenUtilities.createGameFromFEN(fen);
            var position = new BitboardPosition(root);
            assertEquals(legal(root), position.legalMoves());
            assertEquals(oracle(root, 2), adapted(position, 2));
            assertSame(root, position.snapshot());
            assertEquals(0, position.ply());
        }
    }

    @Test void completeHistorySnapshotOwnershipAndExceptionalUnwindArePreserved() {
        Board root = Board.createStandardBoard();
        for (String uci : List.of("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1")) {
            root = root.currentPlayer().makeMove(CoordinateMoveCodec.decode(root, uci)).getToBoard();
        }
        var position = new BitboardPosition(root);
        long hash = position.hash();
        Board sameRoot = root;
        assertThrows(IllegalArgumentException.class, () -> position.push(CoordinateMoveCodec.decode(Board.createStandardBoard(), "e2e4")));
        assertSame(root, position.snapshot());
        Move repetition = CoordinateMoveCodec.decode(root, "f6g8");
        position.push(repetition);
        try { assertEquals(GameResult.Reason.THREEFOLD_CLAIM, GameResult.forSearchContinuation(position.snapshot()).reason()); }
        finally { position.pop(); }
        assertSame(root, position.snapshot());
        assertThrows(java.util.concurrent.CancellationException.class, () -> {
            position.push(repetition);
            try { throw new java.util.concurrent.CancellationException(); }
            finally { position.pop(); }
        });
        assertSame(sameRoot, position.snapshot());
        assertEquals(hash, position.hash());
        assertThrows(IllegalStateException.class, position::pop);
    }

    @Test void candidateSafetyAndAvailabilityMatchObjectTransitionsAcrossSeededPlay() {
        Random random = new Random(20261210);
        for (String fen : List.of(FenUtilities.START_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8")) {
            var position = new BitboardPosition(FenUtilities.createGameFromFEN(fen));
            long hash = position.hash();
            Board root = position.snapshot();
            for (int ply = 0; ply < 80; ply++) {
                Board board = position.snapshot();
                List<engine.player.MoveTransition> legal = new ArrayList<>();
                for (Move move : board.currentPlayer().getLegalMoves()) {
                    var transition = board.currentPlayer().makeMove(move);
                    assertEquals(transition.getMoveStatus().isDone(), position.kingSafe(move), FenUtilities.createFENFromGame(board) + " " + move);
                    if (transition.getMoveStatus().isDone()) legal.add(transition);
                }
                assertEquals(!legal.isEmpty(), position.hasLegalMove());
                for (boolean synthetic : List.of(false, true)) for (boolean continuation : List.of(false, true)) {
                    GameResult expected = synthetic ? GameResult.forSearchWithoutHistory(board)
                            : continuation ? GameResult.forSearchContinuation(board) : GameResult.forBoard(board);
                    assertEquals(expected, GameResult.forSearch(board, continuation, synthetic, position.hasLegalMove()));
                }
                if (legal.isEmpty()) break;
                position.pushValidated(legal.get(random.nextInt(legal.size())));
            }
            while (position.ply() != 0) position.pop();
            assertSame(root, position.snapshot());
            assertEquals(hash, position.hash());
        }
    }
}
