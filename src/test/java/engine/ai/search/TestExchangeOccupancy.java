package engine.ai.search;

import engine.board.*;
import engine.pieces.Piece;
import engine.ai.evaluation.CaptureThreatAnalyzer;
import engine.player.Player;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static engine.config.EvaluationConfig.CaptureThreats.*;

class TestExchangeOccupancy {
    static List<Board> positions() throws Exception {
        List<Board> positions = new ArrayList<>();
        for (var fixture : PositionBenchmark.fixtures()) positions.add(FenUtilities.createGameFromFEN(fixture.fen()));
        for (String fen : List.of("3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2", "k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 2",
                "1rr4k/P7/8/8/8/8/8/7K w - - 0 1", "7k/8/8/8/8/8/p7/1RR4K b - - 0 1")) positions.add(FenUtilities.createGameFromFEN(fen));
        for (int seed : new int[]{1207, 3911, 859, 2026}) {
            Random random = new Random(seed);
            Board board = Board.createStandardBoard();
            for (int ply = 0; ply < 100 && !GameResult.forBoard(board).isTerminal(); ply++) {
                positions.add(board);
                Board root = board;
                List<Move> legal = root.currentPlayer().getLegalMoves().stream().filter(m -> root.currentPlayer().makeMove(m).getMoveStatus().isDone()).toList();
                board = board.currentPlayer().makeMove(legal.get(random.nextInt(legal.size()))).getToBoard();
            }
        }
        return positions;
    }
    @Test void matchesBoardOracleAcrossSeededCapturesQuietLegalityAndBothSideEvaluation() throws Exception {
        int moves = 0;
        for (Board board : positions()) {
            String before = FenUtilities.createFENFromGame(board);
            int repetitions = PositionKey.occurrences(board);
            ExchangePosition workspace = new ExchangePosition(board, () -> {});
            for (Move move : board.currentPlayer().getLegalMoves()) {
                if (move.isAttack() && move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) continue;
                if (!move.isCastlingMove()) assertEquals(board.currentPlayer().makeMove(move).getMoveStatus().isDone(), workspace.isLegal(move), before + " " + move);
                assertEquals(BoardExchangeOracle.estimate(move), StaticExchangeEvaluator.estimate(move), before + " " + move);
                if (!move.isCastlingMove()) assertEquals(BoardExchangeOracle.estimate(move), workspace.estimate(move), before + " reused " + move);
                moves++;
            }
            if (board.currentPlayer().isInCheck()) {
                long replies = board.currentPlayer().getLegalMoves().stream().filter(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone()).count();
                assertEquals(replies <= engine.config.SearchPolicyConfig.KING_EVASION_MAX_REPLIES, CheckingMoves.hasFewEvasions(board, () -> {}), before);
            }
            for (Player player : List.of(board.whitePlayer(), board.blackPlayer())) {
                assertEquals(threatOracle(player), CaptureThreatAnalyzer.score(player), before + " " + player.getAlliance());
            }
            assertEquals(before, FenUtilities.createFENFromGame(board));
            assertEquals(repetitions, PositionKey.occurrences(board));
        }
        assertTrue(moves > 5000);
    }
    @Test void reusableKingSafetyWorkspaceRestoresEnPassantAndPromotionAfterCancellation() {
        for (String fen : List.of("3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2", "1rr4k/P7/8/8/8/8/8/7K w - - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            ExchangePosition workspace = new ExchangePosition(board, () -> {
                if (calls.incrementAndGet() == 2) throw new java.util.concurrent.CancellationException();
            });
            Move special = board.currentPlayer().getLegalMoves().stream().filter(m -> m instanceof Move.PawnEnPassantAttack || m instanceof Move.PawnPromotion).findFirst().orElseThrow();
            assertThrows(java.util.concurrent.CancellationException.class, () -> workspace.isLegal(special));
            for (Move move : board.currentPlayer().getLegalMoves()) {
                assertEquals(board.currentPlayer().makeMove(move).getMoveStatus().isDone(), workspace.isLegal(move));
            }
        }
    }

    @Test void reusableExchangeEstimatesRestoreSpecialMovesAndRecaptureStacksAfterCancellation() {
        for (String fen : List.of("3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2",
                "1rr4k/P7/8/8/8/8/8/7K w - - 0 1", "7k/8/8/8/8/8/p7/1RR4K b - - 0 1")) {
            Board board = FenUtilities.createGameFromFEN(fen);
            Move special = board.currentPlayer().getLegalMoves().stream().filter(m -> m.isEnPassant() || m.getPromotionPieceType() != null).findFirst().orElseThrow();
            for (int stop = 1; stop < 30; stop++) {
                final int threshold = stop; var calls = new java.util.concurrent.atomic.AtomicInteger();
                ExchangePosition workspace = new ExchangePosition(board, () -> {
                    if (calls.incrementAndGet() == threshold) throw new java.util.concurrent.CancellationException();
                });
                try { workspace.estimate(special); } catch (java.util.concurrent.CancellationException expected) { }
                calls.set(1_000_000);
                for (Move move : board.currentPlayer().getLegalMoves()) if (!move.isCastlingMove())
                    assertEquals(BoardExchangeOracle.estimate(move), workspace.estimate(move), fen + " after stop " + threshold);
                workspace.reset(Board.createStandardBoard()); workspace.reset(board);
                assertEquals(BoardExchangeOracle.estimate(special), workspace.estimate(special));
            }
        }
    }

    static int threatOracle(Player player) {
        Board board = player.getCurrentBoard();
        if (board.currentPlayer() != player) {
            Board.Builder builder = new Board.Builder().setMoveMaker(player.getAlliance()).setClocks(board.getHalfMoveClock(), board.getFullMoveNumber());
            board.getAllPieces().forEach(builder::setPiece);
            board = builder.build();
        }
        int[] gains = new int[64];
        for (Move move : board.currentPlayer().getLegalMoves()) {
            if (!move.isAttack() || move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) continue;
            Integer gain = BoardExchangeOracle.estimate(move);
            if (gain != null && gain >= MIN_GAIN) {
                int victim = move.getAttackedPiece().getPiecePosition();
                gains[victim] = Math.max(gains[victim], gain);
            }
        }
        int score = 0;
        for (int gain : gains) score += Math.min(MAX_GAIN_PER_TARGET, gain) * GAIN_PERCENT / 100;
        return score;
    }
}
