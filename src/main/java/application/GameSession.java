package application;

import engine.Player.MoveTransition;
import engine.board.Board;
import engine.board.Move;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Owns one game's state. Mutations belong to one controller thread (the Swing
 * event thread in the desktop app). Background jobs receive immutable snapshots.
 */
public final class GameSession {
    private Board startingBoard;
    private Board board;
    private final List<Move> moves = new ArrayList<>();
    private long revision;

    public GameSession(Board startingBoard) {
        this.startingBoard = Objects.requireNonNull(startingBoard, "startingBoard");
        this.board = startingBoard;
    }

    public Board getBoard() {
        return board;
    }

    public List<Move> getMoves() {
        return List.copyOf(moves);
    }

    public long getRevision() {
        return revision;
    }

    public Snapshot snapshot() {
        return new Snapshot(this, board, revision);
    }

    public boolean isCurrent(Snapshot snapshot) {
        return snapshot != null && snapshot.owner == this
                && snapshot.board == board && snapshot.revision == revision;
    }

    public MoveTransition applyMove(Move move) {
        MoveTransition transition = board.currentPlayer().makeMove(move);
        if (transition.getMoveStatus().isDone()) {
            moves.add(move);
            board = transition.getToBoard();
            revision++;
        }
        return transition;
    }

    /** Used for AI results and choices made against a captured position. */
    public MoveTransition applyMove(Move move, Snapshot expected) {
        if (!isCurrent(expected)) {
            return new MoveTransition(board, board, move, Move.MoveStatus.ILLEGAL_MOVE);
        }
        return applyMove(move);
    }

    public boolean undoLastMove() {
        if (moves.isEmpty()) return false;
        Move lastMove = moves.remove(moves.size() - 1);
        board = lastMove.getBoard();
        revision++;
        return true;
    }

    public void reset() {
        reset(startingBoard);
    }

    public void reset(Board startingBoard) {
        Board replacement = Objects.requireNonNull(startingBoard, "startingBoard");
        this.startingBoard = replacement;
        this.board = replacement;
        moves.clear();
        revision++;
    }

    /** Invalidates pending work when settings change even if the board does not. */
    public void invalidatePendingWork() {
        revision++;
    }

    public static final class Snapshot {
        private final GameSession owner;
        private final Board board;
        private final long revision;

        private Snapshot(GameSession owner, Board board, long revision) {
            this.owner = owner;
            this.board = board;
            this.revision = revision;
        }

        public Board board() {
            return board;
        }

        public long revision() {
            return revision;
        }
    }
}
