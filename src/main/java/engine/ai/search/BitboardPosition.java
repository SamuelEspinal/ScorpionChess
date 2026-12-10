package engine.ai.search;

import engine.bitBoard.bitBoard;
import engine.bitBoard.bitMove;
import engine.bitBoard.bitPiece;
import engine.bitBoard.moveGeneration.MoveGenerator;
import engine.board.Board;
import engine.board.CoordinateMoveCodec;
import engine.board.Move;
import pgn.FenUtilities;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Experimental search-local adapter. Immutable snapshots retain evaluation flags and complete draw history. */
final class BitboardPosition {
    private record Frame(Board snapshot, bitMove move) {}
    private final bitBoard position;
    private final MoveGenerator generator = new MoveGenerator();
    private final ArrayDeque<Frame> history = new ArrayDeque<>();
    private Board snapshot;

    BitboardPosition(Board root) {
        snapshot = java.util.Objects.requireNonNull(root);
        position = bitBoard.createBoard(FenUtilities.createFENFromGame(root));
    }
    Board snapshot() { return snapshot; }
    long hash() { return position.zobristKey; }
    int ply() { return history.size(); }

    List<Move> legalMoves() {
        Set<String> generated = new HashSet<>();
        for (bitMove move : generator.legalMoves(position, false)) generated.add(coordinate(move));
        // Retain object encounter order and originating Move ownership at this boundary.
        return snapshot.currentPlayer().getLegalMoves().stream()
                .filter(move -> generated.contains(CoordinateMoveCodec.encode(move)))
                .filter(move -> snapshot.currentPlayer().makeMove(move).getMoveStatus().isDone()).toList();
    }

    void push(Move move) {
        if (move.getBoard() != snapshot) throw new IllegalArgumentException("Move belongs to another snapshot");
        var transition = snapshot.currentPlayer().makeMove(move);
        if (!transition.getMoveStatus().isDone()) throw new IllegalArgumentException("Illegal search transition");
        int flag = bitMove.NoFlag;
        if (move instanceof Move.PawnPromotion promotion) {
            flag = switch (promotion.getPromotionPieceType()) {
                case QUEEN -> bitMove.PromoteToQueenFlag;
                case ROOK -> bitMove.PromoteToRookFlag;
                case BISHOP -> bitMove.PromoteToBishopFlag;
                case KNIGHT -> bitMove.PromoteToKnightFlag;
                default -> throw new IllegalArgumentException("Invalid promotion");
            };
        } else if (move instanceof Move.PawnEnPassantAttack) flag = bitMove.EnPassantCaptureFlag;
        else if (move.isCastlingMove()) flag = bitMove.CastleFlag;
        else if (move.getMovedPiece().getPieceType() == engine.pieces.Piece.PieceType.PAWN
                && Math.abs(move.getDestinationCoordinate() - move.getCurrentCoordinate()) == 16) flag = bitMove.PawnTwoUpFlag;
        bitMove encoded = new bitMove(move.getCurrentCoordinate() ^ 56, move.getDestinationCoordinate() ^ 56, flag);
        position.makeMove(encoded, true);
        history.push(new Frame(snapshot, encoded));
        snapshot = transition.getToBoard();
    }

    void pop() {
        if (history.isEmpty()) throw new IllegalStateException("At search root");
        Frame frame = history.peek();
        position.unmakeMove(frame.move(), true);
        history.pop();
        snapshot = frame.snapshot();
    }

    private static String coordinate(bitMove move) {
        int from = move.getStartSquare(), to = move.getTargetSquare();
        return "abcdefgh".charAt(from % 8) + Integer.toString(from / 8 + 1)
                + "abcdefgh".charAt(to % 8) + Integer.toString(to / 8 + 1)
                + (move.isPromotion() ? String.valueOf(bitPiece.getSymbol(move.getPromotionPieceType())).toLowerCase(java.util.Locale.ROOT) : "");
    }
}
