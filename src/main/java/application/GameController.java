package application;

import engine.Alliance;
import engine.Player.MoveTransition;
import engine.board.Board;
import engine.board.BoardUtils;
import engine.board.Move;
import engine.board.GameResult;
import engine.pieces.Piece;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

/**
 * Coordinates a game on a single owner thread. Search adapters must deliver
 * completions on that thread; the desktop adapter uses SwingWorker.done().
 */
public final class GameController {
    public record Settings(boolean whiteComputer, boolean blackComputer, int searchDepth) {
        public Settings {
            if (searchDepth < 1 || searchDepth > 64) throw new IllegalArgumentException("Search depth must be 1–64");
        }

        public boolean isComputer(Alliance side) {
            return side.isWhite() ? whiteComputer : blackComputer;
        }
    }

    public enum Outcome { CHECKMATE, STALEMATE, DRAW, RECORDED_WIN }

    @FunctionalInterface
    public interface SearchJob {
        void cancel();
    }

    @FunctionalInterface
    public interface SearchRunner {
        SearchJob start(Board board, int depth, Consumer<Move> success, Consumer<Throwable> failure);
    }

    @FunctionalInterface
    public interface PromotionChooser {
        /** Null means the user cancelled. */
        Piece.PieceType choose(Alliance side);
    }

    public interface Listener {
        default void onStateChanged(Move computerMove) {}
        default void onGameOver(Outcome outcome, Alliance sideToMove) {}
        default void onSearchFailed(Throwable error) {}
    }

    private final GameSession session;
    private final SearchRunner searches;
    private final PromotionChooser promotions;
    private final Listener listener;
    private Settings settings = new Settings(false, false, 4);
    private ActiveSearch active;
    private Board announcedTerminalBoard;

    public GameController(GameSession session, SearchRunner searches,
                          PromotionChooser promotions, Listener listener) {
        this.session = Objects.requireNonNull(session);
        this.searches = Objects.requireNonNull(searches);
        this.promotions = Objects.requireNonNull(promotions);
        this.listener = Objects.requireNonNull(listener);
    }

    public boolean isThinking() {
        return active != null;
    }

    public Settings getSettings() {
        return settings;
    }

    public boolean isHumanTurn() {
        return !settings.isComputer(session.getBoard().currentPlayer().getAlliance())
                && !session.getResult().isTerminal();
    }

    /** Destinations for interaction, filtered through the same legality check as a move. */
    public Set<Integer> legalDestinations(int from) {
        Board board = session.getBoard();
        if (from < 0 || from >= BoardUtils.NUM_TILES || !isHumanTurn()) return Set.of();
        return board.currentPlayer().getLegalMoves().stream()
                .filter(move -> move.getCurrentCoordinate() == from)
                .filter(move -> board.currentPlayer().makeMove(move).getMoveStatus().isDone())
                .map(Move::getDestinationCoordinate).collect(Collectors.toUnmodifiableSet());
    }

    public boolean canClaimDraw() {
        return isHumanTurn() && session.canClaimDraw();
    }

    public void loadFen(String text) {
        reset(pgn.FenUtilities.createGameFromFEN(text));
    }

    public String exportFen() {
        return pgn.FenUtilities.createFENFromGame(session.getBoard());
    }

    public void loadPgn(String text) {
        pgn.PgnGame game = pgn.PgnCodec.read(text);
        session.loadGame(game); // Validation precedes cancellation or view changes.
        suspend();
        announcedTerminalBoard = null;
        listener.onStateChanged(null);
        advanceTurn();
    }

    public String exportPgn() {
        return pgn.PgnCodec.write(session.exportGame());
    }

    public void start() {
        advanceTurn();
    }

    public void configure(Settings settings) {
        Settings replacement = Objects.requireNonNull(settings);
        suspend();
        this.settings = replacement;
        advanceTurn();
    }

    public void suspend() {
        ActiveSearch previous = active;
        active = null; // Revoke ownership before cancellation can deliver a callback.
        session.invalidatePendingWork();
        if (previous != null && previous.job != null) previous.job.cancel();
    }

    public void reset(Board board) {
        Objects.requireNonNull(board);
        suspend();
        session.reset(board);
        announcedTerminalBoard = null;
        listener.onStateChanged(null);
        advanceTurn();
    }

    public boolean undo() {
        suspend();
        boolean changed = session.undoLastMove();
        if (changed) {
            announcedTerminalBoard = null;
            listener.onStateChanged(null);
        }
        advanceTurn();
        return changed;
    }

    public boolean claimDraw() {
        if (!canClaimDraw() || !session.claimDraw()) return false;
        suspend();
        listener.onStateChanged(null);
        advanceTurn();
        return true;
    }

    public MoveTransition playHumanMove(int from, int to) {
        Board board = session.getBoard();
        if (settings.isComputer(board.currentPlayer().getAlliance()) || session.getResult().isTerminal()) {
            return rejected(null);
        }
        GameSession.Snapshot origin = session.snapshot();
        Move move = Move.MoveFactory.createMove(board, from, to);
        if (move instanceof Move.PawnPromotion) {
            if (!board.currentPlayer().makeMove(move).getMoveStatus().isDone()) return rejected(move);
            Piece.PieceType choice = promotions.choose(board.currentPlayer().getAlliance());
            if (choice == null || !session.isCurrent(origin)) return rejected(move);
            move = Move.MoveFactory.createMove(board, from, to, choice);
        }
        MoveTransition transition = session.applyMove(move, origin);
        if (transition.getMoveStatus().isDone()) {
            listener.onStateChanged(null);
            advanceTurn();
        }
        return transition;
    }

    private MoveTransition rejected(Move move) {
        Board board = session.getBoard();
        return new MoveTransition(board, board, move, Move.MoveStatus.ILLEGAL_MOVE);
    }

    private void advanceTurn() {
        Board board = session.getBoard();
        GameResult result = session.getResult();
        Outcome outcome = !result.isTerminal() ? null : result.reason() == GameResult.Reason.CHECKMATE
                ? Outcome.CHECKMATE : result.reason() == GameResult.Reason.STALEMATE ? Outcome.STALEMATE
                : result.isDraw() ? Outcome.DRAW : Outcome.RECORDED_WIN;
        if (outcome != null) {
            if (announcedTerminalBoard != board) {
                announcedTerminalBoard = board;
                listener.onGameOver(outcome, board.currentPlayer().getAlliance());
            }
            return;
        }
        if (active != null || !settings.isComputer(board.currentPlayer().getAlliance())) return;
        ActiveSearch request = new ActiveSearch(session.snapshot());
        active = request;
        try {
            request.job = Objects.requireNonNull(searches.start(board, settings.searchDepth(),
                    move -> complete(request, move), error -> fail(request, error)));
            // Handles adapters that complete synchronously before start() returns.
            if (active != request) request.job.cancel();
        } catch (RuntimeException error) {
            fail(request, error);
        }
    }

    private void complete(ActiveSearch request, Move move) {
        if (active != request) return;
        active = null;
        if (!session.isCurrent(request.origin)) return;
        MoveTransition transition = session.applyMove(move, request.origin);
        if (!transition.getMoveStatus().isDone()) {
            listener.onSearchFailed(new IllegalStateException("Engine returned an illegal move"));
            return;
        }
        listener.onStateChanged(move);
        advanceTurn();
    }

    private void fail(ActiveSearch request, Throwable error) {
        if (active != request) return;
        active = null;
        if (session.isCurrent(request.origin) && !(error instanceof CancellationException)) {
            listener.onSearchFailed(error);
        }
    }

    private static final class ActiveSearch {
        final GameSession.Snapshot origin;
        SearchJob job;

        ActiveSearch(GameSession.Snapshot origin) {
            this.origin = origin;
        }
    }
}
