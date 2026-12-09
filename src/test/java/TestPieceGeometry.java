import engine.Alliance;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TestPieceGeometry {
    @Test void generatedGeometryMatchesIndependentCoordinateOracleOnEverySquare() {
        for (Alliance side : Alliance.values()) for (Piece.PieceType type : new Piece.PieceType[]{
                Piece.PieceType.KING, Piece.PieceType.QUEEN, Piece.PieceType.ROOK, Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT}) {
            for (int square = 0; square < 64; square++) for (int pattern = 0; pattern < 3; pattern++) {
                Piece piece = piece(type, side, square);
                Board.Builder builder = new Board.Builder().setMoveMaker(side).setPiece(piece);
                int ownKing = type == Piece.PieceType.KING ? square : square == 0 ? 7 : 0;
                int enemyKing = farCorner(ownKing, square);
                if (type != Piece.PieceType.KING) builder.setPiece(new King(side, ownKing, false, false, false, false));
                builder.setPiece(new King(side.isWhite() ? Alliance.BLACK : Alliance.WHITE, enemyKing, false, false, false, false));
                if (pattern != 0) for (int blocker = 8; blocker < 56; blocker++) {
                    if (blocker == square || blocker == ownKing || blocker == enemyKing || (blocker * 17 + square * 3 + pattern) % 11 != 0) continue;
                    builder.setPiece(new Pawn((blocker + pattern) % 2 == 0 ? Alliance.WHITE : Alliance.BLACK, blocker, false));
                }
                Board board = builder.build();
                Set<Integer> actual = new HashSet<>();
                for (Move move : piece.calculateLegalMoves(board)) assertTrue(actual.add(move.getDestinationCoordinate()));
                assertEquals(expected(board, piece), actual, side + " " + type + " square=" + square + " pattern=" + pattern);
            }
        }
    }

    private static Piece piece(Piece.PieceType type, Alliance side, int square) {
        return switch (type) {
            case KING -> new King(side, square, false, false, false, false);
            case QUEEN -> new Queen(side, square, false);
            case ROOK -> new Rook(side, square, false);
            case BISHOP -> new Bishop(side, square, false);
            case KNIGHT -> new Knight(side, square, false);
            default -> throw new IllegalArgumentException();
        };
    }

    private static int farCorner(int king, int occupied) {
        int best = -1, distance = -1;
        for (int square : new int[]{0, 7, 56, 63}) {
            int candidate = Math.max(Math.abs(square / 8 - king / 8), Math.abs(square % 8 - king % 8));
            if (square != king && square != occupied && candidate > distance) { best = square; distance = candidate; }
        }
        return best;
    }

    private static Set<Integer> expected(Board board, Piece piece) {
        Set<Integer> result = new HashSet<>();
        int from = piece.getPiecePosition();
        for (int to = 0; to < 64; to++) {
            if (to == from) continue;
            Piece target = board.getPiece(to);
            if (target != null && target.getPieceAlliance() == piece.getPieceAlliance()) continue;
            int dr = to / 8 - from / 8, dc = to % 8 - from % 8;
            boolean candidate = switch (piece.getPieceType()) {
                case KING -> Math.max(Math.abs(dr), Math.abs(dc)) == 1;
                case KNIGHT -> Math.abs(dr) * Math.abs(dc) == 2;
                case BISHOP -> Math.abs(dr) == Math.abs(dc);
                case ROOK -> dr == 0 || dc == 0;
                case QUEEN -> dr == 0 || dc == 0 || Math.abs(dr) == Math.abs(dc);
                default -> false;
            };
            if (!candidate) continue;
            boolean clear = true;
            if (piece.getPieceType() != Piece.PieceType.KING && piece.getPieceType() != Piece.PieceType.KNIGHT) {
                int row = from / 8 + Integer.signum(dr), column = from % 8 + Integer.signum(dc);
                while (row != to / 8 || column != to % 8) {
                    if (board.getPiece(row * 8 + column) != null) { clear = false; break; }
                    row += Integer.signum(dr); column += Integer.signum(dc);
                }
            }
            if (clear) result.add(to);
        }
        return result;
    }
}
