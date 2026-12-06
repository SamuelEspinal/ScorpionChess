package engine.Player.ai;

import engine.Player.Player;
import engine.board.Board;
import engine.pieces.Piece;

public final class KingSafetyAnalyzer {
    private static final KingSafetyAnalyzer INSTANCE = new KingSafetyAnalyzer();
    // Conservative initial weights; match testing is still required.
    private static final int PRESSURE_MULTIPLIER = 2;
    private static final int MAX_KING_DANGER = 75;

    private KingSafetyAnalyzer() {}

    public static KingSafetyAnalyzer get() { return INSTANCE; }

    public int kingSafetyScore(final Player player) {
        final Board board = player.getCurrentBoard();
        final int kingSquare = player.getPlayerKing().getPiecePosition();
        final int kingRow = kingSquare / 8;
        final int kingColumn = kingSquare % 8;
        int pressure = 0;
        for (final Piece enemy : player.getOpponent().getActivePieces()) {
            final int weight = attackWeight(enemy);
            if (weight == 0) continue;
            for (int row = Math.max(0, kingRow - 1); row <= Math.min(7, kingRow + 1); row++) {
                for (int column = Math.max(0, kingColumn - 1); column <= Math.min(7, kingColumn + 1); column++) {
                    if (attacksSquare(board, enemy, row, column)) pressure += weight;
                }
            }
        }
        return -Math.min(MAX_KING_DANGER, pressure * PRESSURE_MULTIPLIER);
    }

    private static int attackWeight(final Piece piece) {
        return switch (piece.getPieceType()) {
            case PAWN -> 1;
            case KNIGHT, BISHOP -> 2;
            case ROOK -> 3;
            case QUEEN -> 4;
            case KING -> 0;
        };
    }

    private static boolean attacksSquare(final Board board, final Piece piece,
                                         final int targetRow, final int targetColumn) {
        final int sourceRow = piece.getPiecePosition() / 8;
        final int sourceColumn = piece.getPiecePosition() % 8;
        final int rowDifference = targetRow - sourceRow;
        final int columnDifference = targetColumn - sourceColumn;
        if (rowDifference == 0 && columnDifference == 0) return false;
        return switch (piece.getPieceType()) {
            case PAWN -> rowDifference == piece.getPieceAlliance().getDirection()
                    && Math.abs(columnDifference) == 1;
            case KNIGHT -> Math.abs(rowDifference) * Math.abs(columnDifference) == 2;
            case BISHOP -> Math.abs(rowDifference) == Math.abs(columnDifference)
                    && clearPath(board, sourceRow, sourceColumn, targetRow, targetColumn);
            case ROOK -> (rowDifference == 0 || columnDifference == 0)
                    && clearPath(board, sourceRow, sourceColumn, targetRow, targetColumn);
            case QUEEN -> (rowDifference == 0 || columnDifference == 0
                    || Math.abs(rowDifference) == Math.abs(columnDifference))
                    && clearPath(board, sourceRow, sourceColumn, targetRow, targetColumn);
            case KING -> false;
        };
    }

    private static boolean clearPath(final Board board, final int sourceRow, final int sourceColumn,
                                      final int targetRow, final int targetColumn) {
        final int rowStep = Integer.signum(targetRow - sourceRow);
        final int columnStep = Integer.signum(targetColumn - sourceColumn);
        int row = sourceRow + rowStep;
        int column = sourceColumn + columnStep;
        while (row != targetRow || column != targetColumn) {
            if (board.getPiece(row * 8 + column) != null) return false;
            row += rowStep;
            column += columnStep;
        }
        return true;
    }
}
