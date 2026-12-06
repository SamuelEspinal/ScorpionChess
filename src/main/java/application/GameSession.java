package application;

import engine.player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import engine.board.GameResult;
import engine.board.PositionKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import pgn.PgnGame;
import pgn.PgnCodec;

/**
 * Owns one game's state. Mutations belong to one controller thread (the Swing
 * event thread in the desktop app). Background jobs receive immutable snapshots.
 */
public final class GameSession {
    private Board startingBoard;
    private Board board;
    private final List<Move> moves = new ArrayList<>();
    private long revision;
    private GameResult claimedResult;
    private Map<String, String> tags = Map.of();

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

    public PgnGame exportGame() {
        return new PgnGame(startingBoard, getMoves(), tags, getResult().pgnToken());
    }

    /** Fully validate a replacement off to the side, then commit it once. */
    public void loadGame(PgnGame game) {
        Objects.requireNonNull(game);
        GameSession replacement = new GameSession(game.startingBoard());
        for (Move recorded : game.moves()) {
            Move rebound = PgnCodec.rebind(replacement.board, recorded);
            if (!replacement.applyMove(rebound).getMoveStatus().isDone()) {
                throw new IllegalArgumentException("PGN contains a move after game end");
            }
        }
        GameResult intrinsic = replacement.getResult();
        if (intrinsic.isTerminal() && !intrinsic.pgnToken().equals(game.result())) {
            throw new IllegalArgumentException("PGN result contradicts position");
        }
        GameResult recordedResult = GameResult.recorded(game.result());
        startingBoard = replacement.startingBoard;
        board = replacement.board;
        moves.clear();
        moves.addAll(replacement.moves);
        tags = game.tags();
        claimedResult = !intrinsic.isTerminal() && recordedResult.isTerminal() ? recordedResult : null;
        revision++;
    }

    public long getRevision() {
        return revision;
    }

    public GameResult getResult() {
        return claimedResult != null ? claimedResult : GameResult.forBoard(board);
    }

    private GameResult.Reason claimableDrawReason() {
        if (getResult().isTerminal()) return null;
        return board.getHalfMoveClock() >= 100 ? GameResult.Reason.FIFTY_MOVE_CLAIM
                : PositionKey.occurrences(board) >= 3 ? GameResult.Reason.THREEFOLD_CLAIM : null;
    }

    public boolean canClaimDraw() {
        return claimableDrawReason() != null;
    }

    public boolean claimDraw() {
        GameResult.Reason reason = claimableDrawReason();
        if (reason == null) return false;
        claimedResult = new GameResult(reason, null);
        revision++;
        return true;
    }

    public Snapshot snapshot() {
        return new Snapshot(this, board, revision);
    }

    public boolean isCurrent(Snapshot snapshot) {
        return snapshot != null && snapshot.owner == this
                && snapshot.board == board && snapshot.revision == revision;
    }

    public MoveTransition applyMove(Move move) {
        if (getResult().isTerminal()) {
            return new MoveTransition(board, board, move, Move.MoveStatus.ILLEGAL_MOVE);
        }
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
        claimedResult = null;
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
        claimedResult = null;
        tags = Map.of();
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
