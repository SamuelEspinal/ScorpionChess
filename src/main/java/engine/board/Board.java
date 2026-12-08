package engine.board;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import engine.Alliance;
import engine.player.BlackPlayer;
import engine.player.Player;
import engine.player.WhitePlayer;
import engine.board.Move.MoveFactory;
import engine.pieces.*;
import java.util.Collection;



public final class Board {

    private final Piece[] boardConfig;
    private final Collection<Piece> whitePieces;
    private final Collection<Piece> blackPieces;
    private final WhitePlayer whitePlayer;
    private final BlackPlayer blackPlayer;
    private final Player currentPlayer;
    private final Pawn enPassantPawn;
    private final Move transitionMove;
    private final int halfMoveClock;
    private final int fullMoveNumber;

    private static final Board STANDARD_BOARD = createStandardBoardImpl();

    private Board(final Builder builder) {
        this.boardConfig = new Piece[BoardUtils.NUM_TILES];
        for (Piece piece : builder.boardConfig.values()) this.boardConfig[piece.getPiecePosition()] = piece;
        this.whitePieces = Collections.unmodifiableCollection(calculateActivePieces(builder, Alliance.WHITE));
        this.blackPieces = Collections.unmodifiableCollection(calculateActivePieces(builder, Alliance.BLACK));
        this.enPassantPawn = builder.enPassantPawn;
        final Collection<Move> whiteStandardMoves = calculateLegalMoves(this.whitePieces);
        final Collection<Move> blackStandardMoves = calculateLegalMoves(this.blackPieces);
        this.whitePlayer = new WhitePlayer(this, whiteStandardMoves, blackStandardMoves);
        this.blackPlayer = new BlackPlayer(this, whiteStandardMoves, blackStandardMoves);
        this.currentPlayer = builder.nextMoveMaker.choosePlayerByAlliance(this.whitePlayer, this.blackPlayer);
        this.transitionMove = builder.transitionMove != null ? builder.transitionMove : MoveFactory.getNullMove();
        Board previous = this.transitionMove == MoveFactory.getNullMove() ? null : this.transitionMove.getBoard();
        this.halfMoveClock = builder.halfMoveClock != null ? builder.halfMoveClock
                : previous == null ? 0 : this.transitionMove.isAttack()
                || this.transitionMove.getMovedPiece().getPieceType() == Piece.PieceType.PAWN
                ? 0 : Math.addExact(previous.halfMoveClock, 1);
        this.fullMoveNumber = builder.fullMoveNumber != null ? builder.fullMoveNumber
                : previous == null ? 1 : Math.addExact(previous.fullMoveNumber,
                previous.currentPlayer().getAlliance().isBlack() ? 1 : 0);
    }

    @Override
    public String toString() {
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < BoardUtils.NUM_TILES; i++) {
            final String tileText = prettyPrint(this.boardConfig[i]);
            builder.append(String.format("%3s", tileText));
            if ((i + 1) % 8 == 0) {
                builder.append("\n");
            }
        }
        return builder.toString();
    }

    private static String prettyPrint(final Piece piece) {
        if(piece != null) {
            return piece.getPieceAlliance().isBlack() ?
                   piece.toString().toLowerCase() : piece.toString();
        }
        return "-";
    }

    public Collection<Piece> getBlackPieces() {
        return this.blackPieces;
    }

    public Collection<Piece> getWhitePieces() {
        return this.whitePieces;
    }

    public Collection<Piece> getAllPieces() {
        return Stream.concat(this.whitePieces.stream(),
                             this.blackPieces.stream()).collect(Collectors.toList());
    }

    public Collection<Move> getAllLegalMoves() {
        return Stream.concat(this.whitePlayer.getLegalMoves().stream(),
                             this.blackPlayer.getLegalMoves().stream()).collect(Collectors.toList());
    }

    public WhitePlayer whitePlayer() {
        return this.whitePlayer;
    }

    public BlackPlayer blackPlayer() {
        return this.blackPlayer;
    }

    public Player currentPlayer() {
        return this.currentPlayer;
    }

    public Piece getPiece(final int coordinate) {
        return coordinate >= 0 && coordinate < this.boardConfig.length ? this.boardConfig[coordinate] : null;
    }

    public Pawn getEnPassantPawn() {
        return this.enPassantPawn;
    }

    public Move getTransitionMove() {
        return this.transitionMove;
    }

    public int getHalfMoveClock() { return halfMoveClock; }
    public int getFullMoveNumber() { return fullMoveNumber; }

    public String getCastlingRights() {
        StringBuilder rights = new StringBuilder();
        if (castleRight(Alliance.WHITE, true)) rights.append('K');
        if (castleRight(Alliance.WHITE, false)) rights.append('Q');
        if (castleRight(Alliance.BLACK, true)) rights.append('k');
        if (castleRight(Alliance.BLACK, false)) rights.append('q');
        return rights.isEmpty() ? "-" : rights.toString();
    }

    private boolean castleRight(Alliance side, boolean kingside) {
        int home = side.isWhite() ? 60 : 4;
        Piece king = getPiece(home);
        Piece rook = getPiece(home + (kingside ? 3 : -4));
        return king instanceof King k && k.getPieceAlliance() == side && k.isFirstMove()
                && (kingside ? k.isKingSideCastleCapable() : k.isQueenSideCastleCapable())
                && rook instanceof Rook && rook.getPieceAlliance() == side && rook.isFirstMove();
    }

    public static Board createStandardBoard() {
        return STANDARD_BOARD;
    }

    private static Board createStandardBoardImpl() {
        final Builder builder = new Builder();
        // Black Layout
        builder.setPiece(new Rook(Alliance.BLACK, 0));
        builder.setPiece(new Knight(Alliance.BLACK, 1));
        builder.setPiece(new Bishop(Alliance.BLACK, 2));
        builder.setPiece(new Queen(Alliance.BLACK, 3));
        builder.setPiece(new King(Alliance.BLACK, 4, true, true));
        builder.setPiece(new Bishop(Alliance.BLACK, 5));
        builder.setPiece(new Knight(Alliance.BLACK, 6));
        builder.setPiece(new Rook(Alliance.BLACK, 7));
        builder.setPiece(new Pawn(Alliance.BLACK, 8));
        builder.setPiece(new Pawn(Alliance.BLACK, 9));
        builder.setPiece(new Pawn(Alliance.BLACK, 10));
        builder.setPiece(new Pawn(Alliance.BLACK, 11));
        builder.setPiece(new Pawn(Alliance.BLACK, 12));
        builder.setPiece(new Pawn(Alliance.BLACK, 13));
        builder.setPiece(new Pawn(Alliance.BLACK, 14));
        builder.setPiece(new Pawn(Alliance.BLACK, 15));
        // White Layout
        builder.setPiece(new Pawn(Alliance.WHITE, 48));
        builder.setPiece(new Pawn(Alliance.WHITE, 49));
        builder.setPiece(new Pawn(Alliance.WHITE, 50));
        builder.setPiece(new Pawn(Alliance.WHITE, 51));
        builder.setPiece(new Pawn(Alliance.WHITE, 52));
        builder.setPiece(new Pawn(Alliance.WHITE, 53));
        builder.setPiece(new Pawn(Alliance.WHITE, 54));
        builder.setPiece(new Pawn(Alliance.WHITE, 55));
        builder.setPiece(new Rook(Alliance.WHITE, 56));
        builder.setPiece(new Knight(Alliance.WHITE, 57));
        builder.setPiece(new Bishop(Alliance.WHITE, 58));
        builder.setPiece(new Queen(Alliance.WHITE, 59));
        builder.setPiece(new King(Alliance.WHITE, 60, true, true));
        builder.setPiece(new Bishop(Alliance.WHITE, 61));
        builder.setPiece(new Knight(Alliance.WHITE, 62));
        builder.setPiece(new Rook(Alliance.WHITE, 63));
        //white to move
        builder.setMoveMaker(Alliance.WHITE);
        //build the board
        return builder.build();
    }

    private Collection<Move> calculateLegalMoves(final Collection<Piece> pieces) {
        final Collection<Move> moves = new ArrayList<>();
        for (Piece piece : pieces) for (Move move : piece.calculateLegalMoves(this)) moves.add(move);
        return moves;
    }

    private static Collection<Piece> calculateActivePieces(final Builder builder,
                                                           final Alliance alliance) {
        return builder.boardConfig.values().stream()
               .filter(piece -> piece.getPieceAlliance() == alliance)
               .collect(Collectors.toList());
    }

    public static class Builder {

        Map<Integer, Piece> boardConfig;
        Alliance nextMoveMaker;
        Pawn enPassantPawn;
        Move transitionMove;
        Integer halfMoveClock;
        Integer fullMoveNumber;

        public Builder() {
            this.boardConfig = new HashMap<>(32, 1.0f);
        }

        public Builder setPiece(final Piece piece) {
            this.boardConfig.put(piece.getPiecePosition(), piece);
            return this;
        }

        public Builder setMoveMaker(final Alliance nextMoveMaker) {
            this.nextMoveMaker = nextMoveMaker;
            return this;
        }

        public Builder setEnPassantPawn(final Pawn enPassantPawn) {
            this.enPassantPawn = enPassantPawn;
            return this;
        }

        public Builder setMoveTransition(final Move transitionMove) {
            this.transitionMove = transitionMove;
            return this;
        }

        public Board build() {
            return new Board(this);
        }

        public Builder setClocks(int halfMoveClock, int fullMoveNumber) {
            if (halfMoveClock < 0 || fullMoveNumber < 1) {
                throw new IllegalArgumentException("Invalid move counters");
            }
            this.halfMoveClock = halfMoveClock;
            this.fullMoveNumber = fullMoveNumber;
            return this;
        }

    }

}
