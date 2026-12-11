package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.position.PositionView.Candidate;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.config.EvaluationConfig.Mobility.*;

/** Safe N/B/R/Q destinations, with capped penalties for restricted rooks. */
public final class MobilityAnalyzer {
    private static final int[][] KNIGHT_STEPS = {{-2,-1}, {-2,1}, {-1,-2}, {-1,2}, {1,-2}, {1,2}, {2,-1}, {2,1}};

    private MobilityAnalyzer() {}

    public static int score(Side player) {
        return score(player, KingPositionEvaluator.phase(player.getCurrentBoard()));
    }

    static int score(Side player, int phase) {
        return score(player, phase, ROOK_RESTRICTED_PENALTY);
    }

    static int scoreWithRestriction(Side player, int restrictedWeight) {
        return score(player, KingPositionEvaluator.phase(player.getCurrentBoard()), restrictedWeight);
    }

    private static int score(Side player, int phase, int restrictedWeight) {
        if (restrictedWeight < 0) throw new IllegalArgumentException("Negative rook restriction weight");
        int score = 0, scale = Math.min(ROOK_RESTRICTION_PHASE_SPAN, Math.max(0, engine.config.EvaluationConfig.Phase.FULL - phase));
        // Check evasions temporarily suppress mobility; they do not establish that a rook is trapped.
        byte[] rookMobility = restrictedWeight == 0 || scale == 0 || player.isInCheck() ? null : new byte[64];
        for (Candidate move : player.getLegalMoves()) {
            int weight = weight(move.getMovedPiece());
            if (weight != 0 && (!EXCLUDE_ENEMY_PAWN_ATTACKS || isPawnSafeDestination(player, move))
                    && isLegalPieceMove(player, move)) {
                score += weight;
                if (rookMobility != null && move.getMovedPiece().getPieceType() == Piece.PieceType.ROOK
                        && rookMobility[move.getCurrentCoordinate()] < ROOK_RESTRICTED_TARGET) rookMobility[move.getCurrentCoordinate()]++;
            }
        }
        if (rookMobility != null) for (Unit piece : player.getActivePieces()) {
            if (piece.getPieceType() == Piece.PieceType.ROOK) {
                score -= (ROOK_RESTRICTED_TARGET - rookMobility[piece.getPiecePosition()]) * restrictedWeight * scale / ROOK_RESTRICTION_PHASE_SPAN;
            }
        }
        return score;
    }

    // Pawn control is geometric, including pinned pawns and empty diagonals. Pawn pushes do not control squares.
    // A captured pawn cannot control its own square; another pawn protecting it still excludes that capture.
    static boolean isPawnSafeDestination(Side player, Candidate move) {
        int destination = move.getDestinationCoordinate(), column = destination % 8;
        int row = destination / 8 - player.getOpponent().getAlliance().getDirection();
        return !enemyPawnAt(player, row, column - 1) && !enemyPawnAt(player, row, column + 1);
    }

    private static boolean enemyPawnAt(Side player, int row, int column) {
        if (row < 0 || row > 7 || column < 0 || column > 7) return false;
        Unit piece = player.getCurrentBoard().getPiece(row * 8 + column);
        return piece != null && piece.getPieceAlliance() != player.getAlliance() && piece.getPieceType() == Piece.PieceType.PAWN;
    }

    private static int weight(Unit piece) {
        return switch (piece.getPieceType()) {
            case KNIGHT -> KNIGHT;
            case BISHOP -> BISHOP;
            case ROOK -> ROOK;
            case QUEEN -> QUEEN;
            default -> 0;
        };
    }

    // Caller supplies generated candidates. Pawns, promotions and castling are deliberately excluded.
    static boolean isLegalPieceMove(Side player, Candidate move) {
        if (move.getBoard() != player.getCurrentBoard() || move.getMovedPiece().getPieceAlliance() != player.getAlliance()) return false;
        if (move.getMovedPiece().getPieceType() == Piece.PieceType.PAWN
                || move.getMovedPiece().getPieceType() == Piece.PieceType.KING) return false;
        if (move.isAttack() && move.getAttackedPiece().getPieceType() == Piece.PieceType.KING) return false;
        int king = player.getPlayerKing().getPiecePosition(), row = king / 8, column = king % 8;
        int pawnRow = row - player.getOpponent().getAlliance().getDirection();
        if (enemyAt(player, move, pawnRow, column - 1, Piece.PieceType.PAWN)
                || enemyAt(player, move, pawnRow, column + 1, Piece.PieceType.PAWN)) return false;
        for (int[] step : KNIGHT_STEPS) {
            if (enemyAt(player, move, row + step[0], column + step[1], Piece.PieceType.KNIGHT)) return false;
        }
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                for (int distance = 1; distance < 8; distance++) {
                    int targetRow = row + dr * distance, targetColumn = column + dc * distance;
                    if (targetRow < 0 || targetRow > 7 || targetColumn < 0 || targetColumn > 7) break;
                    Unit piece = at(player, move, targetRow, targetColumn);
                    if (piece == null) continue;
                    if (piece.getPieceAlliance() == player.getAlliance()) break;
                    Piece.PieceType type = piece.getPieceType();
                    if (type == Piece.PieceType.QUEEN || (type == Piece.PieceType.KING && distance == 1)
                            || (dr == 0 || dc == 0 ? type == Piece.PieceType.ROOK : type == Piece.PieceType.BISHOP)) return false;
                    break;
                }
            }
        }
        return true;
    }

    private static boolean enemyAt(Side player, Candidate move, int row, int column, Piece.PieceType type) {
        Unit piece = at(player, move, row, column);
        return piece != null && piece.getPieceAlliance() != player.getAlliance() && piece.getPieceType() == type;
    }

    private static Unit at(Side player, Candidate move, int row, int column) {
        if (row < 0 || row > 7 || column < 0 || column > 7) return null;
        int square = row * 8 + column;
        if (square == move.getCurrentCoordinate()) return null;
        if (square == move.getDestinationCoordinate()) return move.getMovedPiece();
        return player.getCurrentBoard().getPiece(square);
    }
}
