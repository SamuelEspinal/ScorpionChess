package engine.ai.evaluation;

import engine.player.Player;
import engine.pieces.Piece;
import static engine.config.EvaluationConfig.MatingConversion.*;

/** KQK/KRK only: material and mating geometry replace ordinary positional preferences. */
public final class MatingConversionAnalyzer {
    private MatingConversionAnalyzer() {}

    static boolean applies(Player player) {
        if (EDGE_WEIGHT == 0 && APPROACH_WEIGHT == 0 && MANHATTAN_WEIGHT == 0 && ROOK_KING_EDGE_PENALTY == 0) return false;
        if (player.getActivePieces().size() != 2 || player.getOpponent().getActivePieces().size() != 1) return false;
        Piece.PieceType type = major(player).getPieceType();
        return type == Piece.PieceType.QUEEN || type == Piece.PieceType.ROOK;
    }

    private static Piece major(Player player) {
        return player.getActivePieces().stream().filter(piece -> piece.getPieceType() != Piece.PieceType.KING).findFirst().orElseThrow();
    }

    static int materialAndGuidance(Player player) { return major(player).getPieceValue() + score(player); }

    public static int score(Player player) {
        if (!applies(player)) return 0;
        Piece major = major(player);
        Piece own = player.getPlayerKing(), enemy = player.getOpponent().getPlayerKing();
        int square = enemy.getPiecePosition(), row = square / 8, file = square % 8;
        int edge = Math.max(3 - row, row - 4) + Math.max(3 - file, file - 4);
        int distance = Math.abs(own.getPiecePosition() / 8 - row) + Math.abs(own.getPiecePosition() % 8 - file);
        int kingMoves = KingPawnDistanceAnalyzer.distance(own.getPiecePosition(), square);
        int ownRow = own.getPiecePosition() / 8, ownFile = own.getPiecePosition() % 8;
        boolean sameEdge = major.getPieceType() == Piece.PieceType.ROOK && ((row == 0 || row == 7) && ownRow == row
                || (file == 0 || file == 7) && ownFile == file);
        return edge * EDGE_WEIGHT + (7 - kingMoves) * APPROACH_WEIGHT + (14 - distance) * MANHATTAN_WEIGHT
                - (sameEdge ? ROOK_KING_EDGE_PENALTY : 0);
    }
}
