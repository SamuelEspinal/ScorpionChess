package engine.ai.search;

import engine.Alliance;
import engine.bitBoard.bitBoard;
import engine.bitBoard.bitMove;
import engine.bitBoard.moveGeneration.MoveGenerator;
import engine.board.Board;
import engine.board.GameResult;
import engine.board.Move;
import engine.pieces.King;
import engine.pieces.Piece;
import engine.position.PositionView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import static engine.pieces.Piece.PieceType.*;

/** One search owns this workspace. Nodes retain descriptors, never mutable application boards. */
final class MutablePosition {
    record Identity(long a, long b, long c, long d, int rules) {}
    record UnitData(Piece.PieceType getPieceType, Alliance getPieceAlliance, int getPiecePosition, int flags) implements PositionView.Unit {
        public int getPieceValue() { return getPieceType.getPieceValue(); }
        public boolean isFirstMove() { return (flags & 1) != 0; }
        boolean castled() { return (flags & 2) != 0; }
        boolean kingside() { return (flags & 4) != 0; }
        boolean queenside() { return (flags & 8) != 0; }
        public int locationBonus() {
            return switch (getPieceType) {
                case PAWN -> getPieceAlliance.pawnBonus(getPiecePosition);
                case KNIGHT -> getPieceAlliance.knightBonus(getPiecePosition);
                case BISHOP -> getPieceAlliance.bishopBonus(getPiecePosition);
                case ROOK -> getPieceAlliance.rookBonus(getPiecePosition);
                case QUEEN -> getPieceAlliance.queenBonus(getPiecePosition);
                case KING -> getPieceAlliance.kingBonus(getPiecePosition);
            };
        }
    }
    private static final UnitData[][][][] UNITS = new UnitData[2][6][64][16];
    private static final int[] PAWN_OFFSETS = {8,16,7,9}, PAWN_FILES = {-1,1},
            KNIGHT_OFFSETS = {-17,-15,-10,-6,6,10,15,17}, BISHOP_OFFSETS = {-9,-7,7,9},
            ROOK_OFFSETS = {-8,-1,1,8}, QUEEN_OFFSETS = {-9,-8,-7,-1,1,7,8,9};
    private static final Piece.PieceType[] PROMOTIONS = {QUEEN,ROOK,BISHOP,KNIGHT};
    static {
        for (Alliance side : Alliance.values()) for (Piece.PieceType type : Piece.PieceType.values())
            for (int square = 0; square < 64; square++) for (int flags = 0; flags < 16; flags++)
                UNITS[side.isWhite() ? 0 : 1][type.ordinal()][square][flags] = new UnitData(type, side, square, flags);
    }
    static UnitData unit(Piece.PieceType type, Alliance side, int square, int flags) {
        return UNITS[side.isWhite() ? 0 : 1][type.ordinal()][square][flags];
    }
    private static UnitData unit(Piece piece) {
        int flags = piece.isFirstMove() ? 1 : 0;
        if (piece instanceof King king) flags |= (king.isCastled() ? 2 : 0) | (king.isKingSideCastleCapable() ? 4 : 0) | (king.isQueenSideCastleCapable() ? 8 : 0);
        return unit(piece.getPieceType(), piece.getPieceAlliance(), piece.getPiecePosition(), flags);
    }
    final bitBoard bits;
    final Board original;
    private final UnitData[] squares = new UnitData[64];
    // HashMap(32, 1f) visits bucket s & 31, then its insertion-ordered collision.
    // At most two board squares share a bucket. Scratch is private to this workspace.
    private final UnitData[] orderScratch = new UnitData[64];
    private final long[] packed = new long[4];
    private long firstFlags, flagsHash;
    final boolean trackHistory;
    private final List<Identity> prior = new ArrayList<>();
    final Node root;
    Node active;

    MutablePosition(Board board) { this(board, false); }
    MutablePosition(Board board, boolean trackHistory) {
        this.trackHistory = trackHistory;
        original = board;
        bits = bitBoard.createBoard(board);
        for (Piece piece : board.getAllPieces()) set(piece.getPiecePosition(), unit(piece));
        Board cursor = board;
        for (int i = 0; i < board.getHalfMoveClock(); i++) {
            Move move = cursor.getTransitionMove();
            if (move == Move.MoveFactory.getNullMove()) break;
            cursor = move.getBoard();
            prior.add(identity(cursor));
        }
        root = new Node(this, null, null, board.getHalfMoveClock(), board.getFullMoveNumber(), board.currentPlayer().getAlliance());
        active = root;
        root.white.pieces = board.getWhitePieces().stream().map(MutablePosition::unit).toList();
        root.black.pieces = board.getBlackPieces().stream().map(MutablePosition::unit).toList();
        root.ep = board.getEnPassantPawn() == null ? null : squares[board.getEnPassantPawn().getPiecePosition()];
        root.threatContext = QueenThreats.context(board);
        root.evasionChecks = CheckingMoves.allowsEvasionChecks(board);
        Move previous = board.getTransitionMove();
        if (previous != Move.MoveFactory.getNullMove()) root.previous = new Step(null, unit(previous.getMovedPiece()),
                previous.getAttackedPiece() == null ? null : unit(previous.getAttackedPiece()), previous.getDestinationCoordinate(),
                previous.getPromotionPieceType(), previous.isEnPassant(), previous.isCastlingMove(), previous instanceof Move.PawnJump);
        root.initialize();
    }

    private static Identity identity(Board board) {
        long[] values = new long[4];
        for (Piece piece : board.getAllPieces()) {
            int square = piece.getPiecePosition(), code = 1 + piece.getPieceType().ordinal() + (piece.getPieceAlliance().isWhite() ? 0 : 6);
            values[square / 16] |= (long) code << ((square % 16) * 4);
        }
        String rights = board.getCastlingRights();
        int rules = (board.currentPlayer().getAlliance().isWhite() ? 0 : 1) | (rights.contains("K") ? 2 : 0)
                | (rights.contains("Q") ? 4 : 0) | (rights.contains("k") ? 8 : 0) | (rights.contains("q") ? 16 : 0);
        if (board.getEnPassantPawn() != null && board.currentPlayer().getLegalMoves().stream().filter(Move::isEnPassant)
                .anyMatch(m -> board.currentPlayer().makeMove(m).getMoveStatus().isDone())) rules |= (board.getEnPassantPawn().getPiecePosition() % 8 + 1) << 5;
        return new Identity(values[0], values[1], values[2], values[3], rules);
    }
    static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
    private static long flagKey(UnitData unit) {
        return unit == null || unit.flags == 0 ? 0 : mix(0x9e3779b97f4a7c15L
                + unit.getPiecePosition() * 32L + unit.flags + (unit.getPieceAlliance().isWhite() ? 0 : 2048));
    }
    private void set(int square, UnitData unit) {
        flagsHash ^= flagKey(squares[square]) ^ flagKey(unit);
        firstFlags = (firstFlags & ~(1L << square)) | (unit != null && unit.isFirstMove() ? 1L << square : 0);
        squares[square] = unit;
        int shift = (square % 16) * 4;
        long code = unit == null ? 0 : 1 + unit.getPieceType().ordinal() + (unit.getPieceAlliance().isWhite() ? 0 : 6);
        packed[square / 16] = (packed[square / 16] & ~(15L << shift)) | (code << shift);
    }
    private void orderPut(UnitData unit) {
        int bucket = unit.getPiecePosition() & 31;
        UnitData first = orderScratch[bucket];
        orderScratch[first == null || first.getPiecePosition() == unit.getPiecePosition() ? bucket : bucket + 32] = unit;
    }
    boolean enter(Node node) {
        if (active == node) return false;
        if (node.parent != active) throw new IllegalStateException("Search node is not a direct child");
        Step move = node.previous;
        if (move == null) {
            bits.makeSearchNullMove(); active = node;
            if (node.white.pieces == null) node.initialize();
            return true;
        }
        bits.makeMove(move.encoded(), true);
        set(move.getCurrentCoordinate(), null);
        if (move.isEnPassant()) set(move.victim.getPiecePosition(), null);
        set(move.to, unit(move.promotion == null ? move.moved.getPieceType() : move.promotion, move.moved.getPieceAlliance(), move.to,
                move.moved.getPieceType() == KING && move.castle ? 2 : 0));
        if (move.castle) {
            int rookFrom = move.to > move.getCurrentCoordinate() ? move.to + 1 : move.to - 2;
            int rookTo = move.to > move.getCurrentCoordinate() ? move.to - 1 : move.to + 1;
            node.rookBefore = squares[rookFrom];
            set(rookFrom, null); set(rookTo, unit(ROOK, move.moved.getPieceAlliance(), rookTo, 0));
        }
        active = node;
        if (node.white.pieces == null) node.initialize();
        return true;
    }
    void leave(Node node) {
        if (active != node || node.parent == null) throw new IllegalStateException("Unbalanced search undo");
        Step move = node.previous;
        if (move == null) { bits.unmakeSearchNullMove(); active = node.parent; return; }
        bits.unmakeMove(move.encoded(), true);
        set(move.getCurrentCoordinate(), move.moved);
        set(move.to, move.ep ? null : move.victim);
        if (move.ep) set(move.victim.getPiecePosition(), move.victim);
        if (move.castle) {
            int rookTo = move.to > move.getCurrentCoordinate() ? move.to - 1 : move.to + 1;
            set(rookTo, null); set(node.rookBefore.getPiecePosition(), node.rookBefore);
        }
        active = node.parent;
    }
    /** Compact immutable search-history chain; never retains a node, workspace or Board. */
    static final class HistoryState {
        final Identity position;
        final HistoryState previous;
        final long fingerprint;
        final int length;
        HistoryState(Identity position, HistoryState previous) {
            this.position = position; this.previous = previous;
            length = previous == null ? 1 : previous.length + 1;
            fingerprint = mix(position.hashCode() ^ (previous == null ? 0 : previous.fingerprint));
        }
        static boolean same(HistoryState left, HistoryState right) {
            if (left == right) return true;
            if (left == null || right == null || left.length != right.length || left.fingerprint != right.fingerprint) return false;
            while (left != right) {
                if (left == null || right == null || !left.position.equals(right.position)) return false;
                left = left.previous; right = right.previous;
            }
            return true;
        }
    }
    static final class Step implements PositionView.Candidate {
        final Node board;
        final UnitData moved, victim;
        final int to;
        final Piece.PieceType promotion;
        final boolean ep, castle, jump;
        final boolean pawnThreat;
        Step(Node board, UnitData moved, UnitData victim, int to, Piece.PieceType promotion, boolean ep, boolean castle, boolean jump) {
            this.board = board; this.moved = moved; this.victim = victim; this.to = to;
            this.promotion = promotion; this.ep = ep; this.castle = castle; this.jump = jump;
            boolean threat = false;
            if (board != null && moved.getPieceType() == PAWN && victim == null && promotion == null) {
                int row = to / 8 + moved.getPieceAlliance().getDirection();
                for (int df : PAWN_FILES) {
                    int file = to % 8 + df;
                    UnitData target = row < 0 || row > 7 || file < 0 || file > 7 ? null : board.getPiece(row * 8 + file);
                    if (target != null && target.getPieceAlliance() != moved.getPieceAlliance() && target.getPieceType() == QUEEN) threat = true;
                }
            }
            pawnThreat = threat;
        }
        public Node getBoard() { return board; }
        public UnitData getMovedPiece() { return moved; }
        public UnitData getAttackedPiece() { return victim; }
        public int getCurrentCoordinate() { return moved.getPiecePosition(); }
        public int getDestinationCoordinate() { return to; }
        public boolean isAttack() { return victim != null; }
        public boolean isCastlingMove() { return castle; }
        public boolean isEnPassant() { return ep; }
        public Piece.PieceType getPromotionPieceType() { return promotion; }
        bitMove encoded() {
            int flag = promotion == null ? ep ? bitMove.EnPassantCaptureFlag : castle ? bitMove.CastleFlag : jump ? bitMove.PawnTwoUpFlag : 0
                    : switch (promotion) {
                        case QUEEN -> bitMove.PromoteToQueenFlag;
                        case ROOK -> bitMove.PromoteToRookFlag;
                        case BISHOP -> bitMove.PromoteToBishopFlag;
                        case KNIGHT -> bitMove.PromoteToKnightFlag;
                        default -> throw new IllegalArgumentException("Invalid promotion");
                    };
            return new bitMove(getCurrentCoordinate() ^ 56, to ^ 56, flag);
        }
        String coordinate() {
            return engine.board.BoardUtils.INSTANCE.getPositionAtCoordinate(getCurrentCoordinate())
                    + engine.board.BoardUtils.INSTANCE.getPositionAtCoordinate(to)
                    + (promotion == null ? "" : promotion.toString().toLowerCase(java.util.Locale.ROOT));
        }
        @Override public boolean equals(Object value) {
            return value instanceof Step other && same(other) && java.util.Objects.equals(victim, other.victim)
                    && ep == other.ep && castle == other.castle && jump == other.jump;
        }
        @Override public int hashCode() { return java.util.Objects.hash(moved, to, promotion, victim, ep, castle, jump); }
        boolean same(Step other) { return other != null && getCurrentCoordinate() == other.getCurrentCoordinate() && to == other.to
                && promotion == other.promotion && moved.equals(other.moved); }
    }
    static final class MutableSide implements PositionView.Side {
        final Node board;
        final Alliance side;
        List<UnitData> pieces;
        List<Step> moves;
        UnitData king;
        boolean checked;
        MutableSide(Node board, Alliance side) { this.board = board; this.side = side; }
        public Node getCurrentBoard() { return board; }
        public Alliance getAlliance() { return side; }
        public List<UnitData> getActivePieces() { return pieces; }
        public List<Step> getLegalMoves() { board.generate(); return moves; }
        public UnitData getPlayerKing() { return king; }
        public MutableSide getOpponent() { return side.isWhite() ? board.black : board.white; }
        public boolean isInCheck() { board.ensureChecks(); return checked; }
        public boolean isCastled() { return king.castled(); }
        public boolean isKingSideCastleCapable() { return king.kingside(); }
        public boolean isQueenSideCastleCapable() { return king.queenside(); }
    }
    static final class Node implements PositionView {
        final MutablePosition owner;
        final Node parent;
        Step previous;
        final int halfmove, fullmove;
        final Alliance turn;
        final MutableSide white = new MutableSide(this, Alliance.WHITE), black = new MutableSide(this, Alliance.BLACK);
        UnitData ep, rookBefore;
        Identity repetition;
        HistoryState history;
        int threatContext;
        boolean evasionChecks;
        boolean checksKnown;
        Node(MutablePosition owner, Node parent, Step previous, int halfmove, int fullmove, Alliance turn) {
            this.owner = owner; this.parent = parent; this.previous = previous;
            this.halfmove = halfmove; this.fullmove = fullmove; this.turn = turn;
        }
        void requireActive() { if (owner.active != this) throw new IllegalStateException("Inactive mutable view"); }
        public UnitData getPiece(int square) { requireActive(); return square < 0 || square >= 64 ? null : owner.squares[square]; }
        public List<UnitData> getWhitePieces() { return white.pieces; }
        public List<UnitData> getBlackPieces() { return black.pieces; }
        public MutableSide whitePlayer() { return white; }
        public MutableSide blackPlayer() { return black; }
        public MutableSide currentPlayer() { return turn.isWhite() ? white : black; }
        public UnitData getEnPassantPawn() { return ep; }
        int getHalfMoveClock() { return halfmove; }
        int getFullMoveNumber() { return fullmove; }
        Step getTransitionMove() { return previous; }
        void initialize() {
            if (parent != null) {
                Step move = previous;
                List<UnitData> first = move == null || move.castle ? parent.white.pieces : parent.currentPlayer().pieces;
                List<UnitData> second = move == null || move.castle ? parent.black.pieces : parent.currentPlayer().getOpponent().pieces;
                List<UnitData> whites = new ArrayList<>(), blacks = new ArrayList<>();
                if (first.size() + second.size() > 32) {
                    // Preserve resizing/iteration behavior for overpopulated imported positions too.
                    HashMap<Integer, UnitData> order = new HashMap<>(32, 1f);
                    for (List<UnitData> list : List.of(first, second)) for (UnitData piece : list)
                        if (move == null || piece != move.moved && (!move.ep || piece != move.victim) && (!move.castle || piece != rookBefore)) order.put(piece.getPiecePosition(), piece);
                    if (move != null) order.put(move.to, getPiece(move.to));
                    if (move != null && move.castle) { int rookTo = move.to > move.getCurrentCoordinate() ? move.to - 1 : move.to + 1; order.put(rookTo, getPiece(rookTo)); }
                    for (UnitData piece : order.values()) (piece.getPieceAlliance().isWhite() ? whites : blacks).add(piece);
                } else {
                    for (List<UnitData> list : List.of(first, second)) for (UnitData piece : list)
                        if (move == null || piece != move.moved && (!move.ep || piece != move.victim) && (!move.castle || piece != rookBefore)) owner.orderPut(piece);
                    if (move != null) owner.orderPut(getPiece(move.to));
                    if (move != null && move.castle) { int rookTo = move.to > move.getCurrentCoordinate() ? move.to - 1 : move.to + 1; owner.orderPut(getPiece(rookTo)); }
                    for (int bucket = 0; bucket < 32; bucket++) for (int slot = bucket; slot < 64; slot += 32) {
                        UnitData piece = owner.orderScratch[slot];
                        if (piece != null) (piece.getPieceAlliance().isWhite() ? whites : blacks).add(piece);
                        owner.orderScratch[slot] = null;
                    }
                }
                white.pieces = List.copyOf(whites); black.pieces = List.copyOf(blacks);
                ep = move != null && move.jump ? getPiece(move.to) : null;
                threatContext = move == null ? 0 : ((parent.threatContext << 1) | (move.pawnThreat ? 1 : 0)) & ((1 << engine.config.SearchPolicyConfig.THREAT_CONTEXT_PLIES) - 1);
            }
            white.king = white.pieces.stream().filter(p -> p.getPieceType() == KING).findFirst().orElseThrow();
            black.king = black.pieces.stream().filter(p -> p.getPieceType() == KING).findFirst().orElseThrow();
            white.checked = MoveGenerator.isSquareAttacked(owner.bits, white.king.getPiecePosition() ^ 56, false);
            black.checked = MoveGenerator.isSquareAttacked(owner.bits, black.king.getPiecePosition() ^ 56, true);
            checksKnown = true;
            if (parent != null) evasionChecks = previous != null && previous.moved.getPieceType() == KING && parent.currentPlayer().checked
                    && currentPlayer().getOpponent().pieces.size() > 1 && currentPlayer().pieces.stream().anyMatch(p -> p.getPieceType() == QUEEN)
                    && currentPlayer().pieces.stream().filter(p -> p.getPieceType() != KING && p.getPieceType() != PAWN).count() >= 2;
            int rules = (turn.isWhite() ? 0 : 1) | (owner.bits.currentGameState.castlingRights << 1);
            if (ep != null && currentPlayer().getLegalMoves().stream().anyMatch(m -> m.ep && kingSafe(m))) rules |= (ep.getPiecePosition() % 8 + 1) << 5;
            repetition = new Identity(owner.packed[0], owner.packed[1], owner.packed[2], owner.packed[3], rules);
            if (owner.trackHistory) {
                HistoryState previousHistory = parent == null || halfmove == 0 ? null : parent.history;
                if (parent == null && halfmove != 0) for (int i = owner.prior.size() - 1; i >= 0; i--)
                    previousHistory = new HistoryState(owner.prior.get(i), previousHistory);
                history = new HistoryState(repetition, previousHistory);
            }
        }
        MutableTable.NumericKey numericKey(boolean threats) {
            requireActive();
            int rules = (turn.isWhite() ? 0 : 1) | (owner.bits.currentGameState.castlingRights << 1)
                    | ((ep == null ? 0 : ep.getPiecePosition() % 8 + 1) << 5);
            int kingFlags = white.king.flags | (black.king.flags << 4);
            int context = threats ? threatContext : 0;
            boolean evasions = threats && evasionChecks;
            long hash = owner.bits.zobristKey ^ owner.flagsHash ^ mix(context + (evasions ? 256 : 0));
            return new MutableTable.NumericKey(hash, new Identity(owner.packed[0], owner.packed[1], owner.packed[2], owner.packed[3], rules),
                    owner.firstFlags, kingFlags, context, evasions, fullmove > Integer.MAX_VALUE - 64 ? fullmove : 0);
        }
        long recomputedFlagHash() {
            requireActive(); long value = 0;
            for (UnitData unit : owner.squares) value ^= flagKey(unit);
            return value;
        }
        long incrementalFlagHash() { return owner.flagsHash; }
        boolean kingSafe(Step move) {
            requireActive();
            return move.board == this && move.moved.getPieceAlliance() == turn && (move.victim == null || move.victim.getPieceType() != KING)
                    && MoveGenerator.leavesKingSafe(owner.bits, move.encoded());
        }
        void ensureChecks() {
            if (checksKnown) return;
            if (parent != owner.active || previous == null) throw new IllegalStateException("Inactive search check view");
            // Some selective-search guards inspect check before recursion. Do only that work here.
            var encoded = previous.encoded();
            owner.bits.makeMove(encoded, true);
            try {
                white.checked = MoveGenerator.isSquareAttacked(owner.bits, owner.bits.kingSquare[0], false);
                black.checked = MoveGenerator.isSquareAttacked(owner.bits, owner.bits.kingSquare[1], true);
                checksKnown = true;
            } finally { owner.bits.unmakeMove(encoded, true); }
        }
        Node child(Step move) { return child(move, true); }
        Node searchChild(Step move) { return child(move, false); }
        private Node child(Step move, boolean initialize) {
            if (!kingSafe(move)) return null;
            int clock = move.isAttack() || move.moved.getPieceType() == PAWN ? 0 : Math.addExact(halfmove, 1);
            Node child = new Node(owner, this, move, clock, Math.addExact(fullmove, turn.isBlack() ? 1 : 0), turn.isWhite() ? Alliance.BLACK : Alliance.WHITE);
            if (initialize) { owner.enter(child); owner.leave(child); }
            return child;
        }
        Node nullChild() {
            Node child = new Node(owner, this, null, 0, fullmove, turn.isWhite() ? Alliance.BLACK : Alliance.WHITE);
            owner.enter(child); owner.leave(child); return child;
        }
        int occurrences() {
            int count = 1, remaining = halfmove;
            Node cursor = parent;
            while (cursor != null && remaining-- > 0) { if (repetition.equals(cursor.repetition)) count++; cursor = cursor.parent; }
            if (cursor == null) for (Identity old : owner.prior) { if (remaining-- <= 0) break; if (repetition.equals(old)) count++; }
            return count;
        }
        GameResult result(boolean continuation, boolean synthetic) {
            requireActive();
            boolean hasMove = currentPlayer().getLegalMoves().stream().anyMatch(this::kingSafe);
            if (!hasMove) return new GameResult(currentPlayer().checked ? GameResult.Reason.CHECKMATE : GameResult.Reason.STALEMATE,
                    currentPlayer().checked ? currentPlayer().getOpponent().side : null);
            if (GameResult.insufficientMaterial(this)) return new GameResult(GameResult.Reason.INSUFFICIENT_MATERIAL, null);
            if (synthetic) return GameResult.ongoing();
            if (halfmove >= 150) return new GameResult(GameResult.Reason.SEVENTY_FIVE_MOVE, null);
            int repetitions = halfmove >= (continuation ? 8 : 16) ? occurrences() : 1;
            if (repetitions >= 5) return new GameResult(GameResult.Reason.FIVEFOLD_REPETITION, null);
            if (continuation && halfmove >= 100) return new GameResult(GameResult.Reason.FIFTY_MOVE_CLAIM, null);
            if (continuation && repetitions >= 3) return new GameResult(GameResult.Reason.THREEFOLD_CLAIM, null);
            return GameResult.ongoing();
        }
        void generate() {
            requireActive();
            if (white.moves != null) return;
            white.moves = new ArrayList<>(); black.moves = new ArrayList<>();
            for (MutableSide side : List.of(white, black)) for (UnitData piece : side.pieces) candidates(side.moves, piece);
            castles(white); castles(black);
            white.moves = List.copyOf(white.moves); black.moves = List.copyOf(black.moves);
        }
        private void add(List<Step> moves, UnitData unit, int to, boolean jump, boolean ep, boolean castle) {
            UnitData victim = ep ? this.ep : getPiece(to);
            if (unit.getPieceType() == PAWN && (to / 8 == 0 || to / 8 == 7))
                for (Piece.PieceType type : PROMOTIONS) moves.add(new Step(this, unit, victim, to, type, ep, castle, jump));
            else moves.add(new Step(this, unit, victim, to, null, ep, castle, jump));
        }
        private void candidates(List<Step> moves, UnitData piece) {
            int from = piece.getPiecePosition(), row = from / 8, file = from % 8;
            if (piece.getPieceType() == PAWN) {
                int direction = piece.getPieceAlliance().getDirection();
                for (int offset : PAWN_OFFSETS) {
                    int to = from + direction * offset;
                    if (to < 0 || to >= 64) continue;
                    UnitData target = getPiece(to);
                    if (offset == 8 && target == null) add(moves, piece, to, false, false, false);
                    else if (offset == 16 && piece.isFirstMove() && row == (direction < 0 ? 6 : 1) && target == null && getPiece(from + direction * 8) == null) add(moves, piece, to, true, false, false);
                    else if ((offset == 7 || offset == 9) && Math.abs(to % 8 - file) == 1) {
                        if (target != null && target.getPieceAlliance() != piece.getPieceAlliance()) add(moves, piece, to, false, false, false);
                        else if (target == null && ep != null && ep.getPieceAlliance() != piece.getPieceAlliance()
                                && ep.getPiecePosition() == to - direction * 8) add(moves, piece, to, false, true, false);
                    }
                }
                return;
            }
            int[] offsets = switch (piece.getPieceType()) {
                case KNIGHT -> KNIGHT_OFFSETS;
                case BISHOP -> BISHOP_OFFSETS;
                case ROOK -> ROOK_OFFSETS;
                default -> QUEEN_OFFSETS;
            };
            for (int offset : offsets) {
                int last = from;
                for (int to = from + offset; to >= 0 && to < 64; to += offset) {
                    int dr = Math.abs(to / 8 - last / 8), df = Math.abs(to % 8 - last % 8);
                    if (piece.getPieceType() == KNIGHT ? dr * df != 2 : Math.max(dr, df) != 1) break;
                    UnitData target = getPiece(to);
                    if (target == null || target.getPieceAlliance() != piece.getPieceAlliance()) add(moves, piece, to, false, false, false);
                    if (target != null || piece.getPieceType() == KNIGHT || piece.getPieceType() == KING) break;
                    last = to;
                }
            }
        }
        private void castles(MutableSide side) {
            UnitData king = side.king;
            int home = side.side.isWhite() ? 60 : 4;
            if (side.checked || !king.isFirstMove() || king.getPiecePosition() != home || king.castled()) return;
            UnitData front = getPiece(home + (side.side.isWhite() ? -8 : 8));
            if (front != null && front.getPieceType() == PAWN && front.getPieceAlliance() != side.side) return;
            for (boolean kingside : new boolean[]{true,false}) {
                if (!(kingside ? king.kingside() : king.queenside())) continue;
                int direction = kingside ? 1 : -1, rookSquare = home + (kingside ? 3 : -4);
                UnitData rook = getPiece(rookSquare);
                if (rook == null || rook.getPieceType() != ROOK || rook.getPieceAlliance() != side.side || !rook.isFirstMove()) continue;
                if (getPiece(home + direction) != null || getPiece(home + 2 * direction) != null || (!kingside && getPiece(home - 3) != null)) continue;
                if (side.getOpponent().moves.stream().anyMatch(m -> m.to == home + direction || m.to == home + 2 * direction)) continue;
                add(side.moves, king, home + 2 * direction, false, false, true);
            }
        }
    }
}
