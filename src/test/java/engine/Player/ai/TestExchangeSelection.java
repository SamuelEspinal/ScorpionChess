package engine.Player.ai;

import engine.board.*;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestExchangeSelection {
    @Test void allocationFreeSelectionMatchesSortedReferenceAcrossCorpusAndLegalWalks() throws Exception {
        List<Board> boards = new ArrayList<>();
        for (String row : Files.readAllLines(Path.of("src/test/resources/benchmarks/positions.tsv"))) {
            if (row.startsWith("#") || row.startsWith("id\t") || row.isBlank()) continue;
            boards.add(FenUtilities.createGameFromFEN(row.split("\t")[2]));
        }
        Board board = Board.createStandardBoard();
        Random random = new Random(1618);
        for (int ply = 0; ply < 100 && !GameResult.forBoard(board).isTerminal(); ply++) {
            boards.add(board);
            List<Move> legal = board.currentPlayer().getLegalMoves().stream()
                    .filter(move -> move.getBoard().currentPlayer().makeMove(move).getMoveStatus().isDone()).toList();
            board = board.currentPlayer().makeMove(legal.get(random.nextInt(legal.size()))).getToBoard();
        }
        int captures = 0;
        for (Board root : boards) for (Move move : root.currentPlayer().getLegalMoves()) {
            if (!move.isAttack() && !(move instanceof Move.PawnPromotion)) continue;
            captures++;
            var transition = root.currentPlayer().makeMove(move);
            Integer expected = transition.getMoveStatus().isDone()
                    ? gain(move) - sortedReply(transition.getToBoard(), move.getDestinationCoordinate()) : null;
            assertEquals(expected, StaticExchangeEvaluator.estimate(move), move.toString());
        }
        assertTrue(captures > 100);
    }

    private static int sortedReply(Board board, int target) {
        var moves = board.currentPlayer().getLegalMoves().stream()
                .filter(move -> move.isAttack() && move.getDestinationCoordinate() == target)
                .sorted(Comparator.comparingInt((Move move) -> move.getMovedPiece().getPieceValue())
                        .thenComparingInt(move -> -promotion(move)).thenComparingInt(Move::getCurrentCoordinate)).toList();
        for (Move move : moves) {
            var transition = board.currentPlayer().makeMove(move);
            if (transition.getMoveStatus().isDone()) return Math.max(0, gain(move) - sortedReply(transition.getToBoard(), target));
        }
        return 0;
    }
    private static int promotion(Move move) {
        return move instanceof Move.PawnPromotion promotion ? promotion.getPromotionPieceType().getPieceValue()
                - Piece.PieceType.PAWN.getPieceValue() : 0;
    }
    private static int gain(Move move) { return (move.isAttack() ? move.getAttackedPiece().getPieceValue() : 0) + promotion(move); }
}
