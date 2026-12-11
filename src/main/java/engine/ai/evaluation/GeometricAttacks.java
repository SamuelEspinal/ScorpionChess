package engine.ai.evaluation;

import engine.position.PositionView;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;

/** Current-placement control, including pinned pieces; no legal-capture or future-route claim. */
final class GeometricAttacks {
    private GeometricAttacks() {}

    static boolean attacksSquare(final PositionView board, final Unit piece,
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
            case KING -> Math.max(Math.abs(rowDifference), Math.abs(columnDifference)) == 1;
        };
    }

    private static boolean clearPath(final PositionView board, final int sourceRow, final int sourceColumn,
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
