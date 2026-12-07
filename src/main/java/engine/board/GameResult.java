package engine.board;

import engine.Alliance;
import engine.pieces.Piece;
import java.util.List;

public record GameResult(Reason reason, Alliance winner) {
    public enum Reason {
        ONGOING, CHECKMATE, STALEMATE, INSUFFICIENT_MATERIAL,
        SEVENTY_FIVE_MOVE, FIVEFOLD_REPETITION, FIFTY_MOVE_CLAIM, THREEFOLD_CLAIM, RECORDED_RESULT
    }

    public static GameResult ongoing() { return new GameResult(Reason.ONGOING, null); }
    public static GameResult recorded(String token) {
        return switch (token) {
            case "*" -> ongoing();
            case "1-0" -> new GameResult(Reason.RECORDED_RESULT, Alliance.WHITE);
            case "0-1" -> new GameResult(Reason.RECORDED_RESULT, Alliance.BLACK);
            case "1/2-1/2" -> new GameResult(Reason.RECORDED_RESULT, null);
            default -> throw new IllegalArgumentException("Invalid result token");
        };
    }
    public boolean isTerminal() { return reason != Reason.ONGOING; }
    public boolean isDraw() { return isTerminal() && winner == null; }
    public String pgnToken() { return !isTerminal() ? "*" : winner == null ? "1/2-1/2" : winner.isWhite() ? "1-0" : "0-1"; }

    public static GameResult forBoard(Board board) {
        return adjudicate(board, true);
    }

    /** Future search transitions permit a draw claim by the intended mover or the opponent after the move. */
    public static GameResult forSearchContinuation(Board board) { return adjudicate(board, true, true); }

    /** Hypothetical null-search domain only: retain mate/stalemate/material, exclude synthetic draw history. */
    public static GameResult forSearchWithoutHistory(Board board) { return adjudicate(board, false); }

    private static GameResult adjudicate(Board board, boolean historyDraws) {
        return adjudicate(board, historyDraws, false);
    }

    private static GameResult adjudicate(Board board, boolean historyDraws, boolean claimable) {
        boolean hasMove = board.currentPlayer().getLegalMoves().stream()
                .anyMatch(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone());
        if (!hasMove) {
            return board.currentPlayer().isInCheck()
                    ? new GameResult(Reason.CHECKMATE, board.currentPlayer().getOpponent().getAlliance())
                    : new GameResult(Reason.STALEMATE, null);
        }
        if (insufficientMaterial(board)) return new GameResult(Reason.INSUFFICIENT_MATERIAL, null);
        if (!historyDraws) return ongoing();
        if (board.getHalfMoveClock() >= 150) return new GameResult(Reason.SEVENTY_FIVE_MOVE, null);
        int repetitions = board.getHalfMoveClock() >= (claimable ? 8 : 16) ? PositionKey.occurrences(board) : 1;
        if (repetitions >= 5) {
            return new GameResult(Reason.FIVEFOLD_REPETITION, null);
        }
        if (claimable && board.getHalfMoveClock() >= 100) return new GameResult(Reason.FIFTY_MOVE_CLAIM, null);
        if (claimable && repetitions >= 3) return new GameResult(Reason.THREEFOLD_CLAIM, null);
        return ongoing();
    }

    /** Conservative standard cases, not a solver for every possible locked dead position. */
    public static boolean insufficientMaterial(Board board) {
        List<Piece> others = board.getAllPieces().stream()
                .filter(p -> p.getPieceType() != Piece.PieceType.KING).toList();
        if (others.isEmpty()) return true;
        if (others.size() == 1) {
            var type = others.get(0).getPieceType();
            return type == Piece.PieceType.BISHOP || type == Piece.PieceType.KNIGHT;
        }
        if (others.stream().anyMatch(p -> p.getPieceType() != Piece.PieceType.BISHOP)) return false;
        long colours = others.stream().map(p -> (p.getPiecePosition() / 8 + p.getPiecePosition() % 8) % 2)
                .distinct().count();
        return colours == 1;
    }
}
