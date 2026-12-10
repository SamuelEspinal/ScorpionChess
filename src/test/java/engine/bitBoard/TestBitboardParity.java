package engine.bitBoard;

import engine.bitBoard.helpers.FenUtility;
import engine.bitBoard.moveGeneration.MoveGenerator;
import engine.bitBoard.moveGeneration.bitBoardsUtil.BitBoardUtility;
import engine.bitBoard.moveGeneration.magics.Magic;
import engine.bitBoard.moveGeneration.magics.MagicHelper;
import engine.board.Board;
import engine.board.CoordinateMoveCodec;
import engine.board.Move;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TestBitboardParity {
    private static final MoveGenerator GENERATOR = new MoveGenerator();
    private static String uci(bitMove move) {
        return name(move.getStartSquare()) + name(move.getTargetSquare())
                + (move.isPromotion() ? String.valueOf(bitPiece.getSymbol(move.getPromotionPieceType())).toLowerCase(Locale.ROOT) : "");
    }
    private static String name(int square) { return "abcdefgh".charAt(square % 8) + Integer.toString(square / 8 + 1); }
    private static List<String> list(bitPieceList[] lists) {
        List<String> result = new ArrayList<>();
        for (var list : lists) for (int i = 0; i < list.getCount(); i++) result.add(Integer.toString(list.get(i)));
        result.add("counts=" + lists[0].getCount() + "," + lists[1].getCount());
        return result;
    }
    private static String state(bitBoard b) {
        return FenUtility.currentFen(b, true) + Arrays.toString(b.square) + Arrays.toString(b.pieceBitboards)
                + Arrays.toString(b.colourBitboards) + Arrays.toString(b.kingSquare) + b.allPiecesBitboard
                + ":" + b.friendlyOrthogonalSliders + ":" + b.friendlyDiagonalSliders + ":" + b.enemyOrthogonalSliders + ":" + b.enemyDiagonalSliders
                + ":" + b.moveColour + ":" + b.opponentColour + ":" + b.moveColourIndex + ":" + b.opponentColourIndex
                + ":" + b.fiftyMoveCounter + ":" + b.zobristKey + ":" + b.currentGameState.getCapturedPieceType()
                + ":" + b.totalPieceCountWithoutPawnsAndKings + ":" + b.currentFen() + ":" + b.gameStartFEN
                + b.repetitionPositionHistory + b.allGameMoves.stream().map(bitMove::getValue).toList()
                + list(b.pawns) + list(b.knights) + list(b.bishops) + list(b.rooks) + list(b.queens);
    }
    private static void invariant(bitBoard b) {
        long[] pieces = new long[15], colours = new long[2];
        int nonPawn = 0;
        for (int square = 0; square < 64; square++) {
            int piece = b.square[square];
            if (piece == 0) continue;
            pieces[piece] |= 1L << square;
            int side = bitPiece.isWhite(piece) ? 0 : 1;
            colours[side] |= 1L << square;
            if (bitPiece.pieceType(piece) == bitPiece.KING) assertEquals(square, b.kingSquare[side]);
            else if (bitPiece.pieceType(piece) != bitPiece.PAWN) nonPawn++;
        }
        assertArrayEquals(pieces, b.pieceBitboards);
        assertArrayEquals(colours, b.colourBitboards);
        assertEquals(colours[0] | colours[1], b.allPiecesBitboard);
        assertEquals(nonPawn, b.totalPieceCountWithoutPawnsAndKings);
        assertEquals(b.isWhiteToMove ? 0 : 1, b.moveColourIndex);
        assertEquals(b.isWhiteToMove ? bitPiece.WHITE : bitPiece.BLACK, b.moveColour);
        assertEquals(Zobrist.calculateZobristKey(b), b.zobristKey);
        assertEquals(b.zobristKey, b.currentGameState.getZobristKey());
        assertEquals(b.fiftyMoveCounter, b.currentGameState.getFiftyMoveCounter());
        assertEquals(FenUtility.currentFen(b, true), b.currentFen());
        for (var row : List.of(b.pawns, b.knights, b.bishops, b.rooks, b.queens)) {
            for (int side = 0; side < 2; side++) {
                int previous = -1;
                for (int i = 0; i < row[side].getCount(); i++) {
                    int square = row[side].get(i);
                    assertTrue(square > previous);
                    assertEquals(side == 0, bitPiece.isWhite(b.square[square]));
                    previous = square;
                }
            }
        }
    }

    @Test void primitiveOperationsAndUnsignedShiftsKeepHighBits() {
        assertEquals(Long.MIN_VALUE, BitBoardUtility.setSquare(0, 63));
        assertEquals(0, BitBoardUtility.clearSquare(Long.MIN_VALUE, 63));
        assertEquals(1L, BitBoardUtility.toggleSquare(0, 0));
        assertEquals(Long.MIN_VALUE | 1, BitBoardUtility.toggleSquares(0, 0, 63));
        assertEquals(1L << 55, BitBoardUtility.shift(Long.MIN_VALUE, -8));
        assertEquals(1L << 54, BitBoardUtility.pawnAttacks(Long.MIN_VALUE, false));
    }

    @Test void copiedSearchPositionsAndInvalidFenLoadsPreserveState() {
        bitBoard board = new bitBoard();
        bitMove move = GENERATOR.legalMoves(board, false).get(0);
        String before = state(board);
        board.makeMove(move, true);
        bitBoard copy = bitBoard.createBoard(board);
        assertEquals(state(board), state(copy));
        copy.unmakeMove(move, true);
        assertEquals(before, state(copy));
        assertNotEquals(state(copy), state(board));
        String searching = state(board);
        assertThrows(IllegalArgumentException.class, () -> board.loadPosition("invalid"));
        assertEquals(searching, state(board));
        board.unmakeMove(move, true);
        assertEquals(before, state(board));
    }

    @Test void maximumFenCountersRoundTripAndOverflowFailsBeforeMutation() {
        for (String side : List.of("w", "b")) {
            String fen = "7k/8/8/8/8/8/8/7K " + side + " - - 0 2147483646";
            bitBoard board = bitBoard.createBoard(fen);
            assertEquals(fen, board.currentFen());
            String before = state(board);
            bitMove move = GENERATOR.legalMoves(board, false).get(0);
            board.makeMove(move, true);
            assertEquals(side.equals("b") ? 2147483647L : 2147483646L, board.plyCount / 2 + 1);
            board.unmakeMove(move, true);
            assertEquals(before, state(board));
        }
        bitBoard board = bitBoard.createBoard("7k/8/8/8/8/8/8/7K b - - 0 2147483646");
        for (int i = 0; i < 2; i++) board.makeMove(GENERATOR.legalMoves(board, false).get(0), true);
        String before = state(board);
        assertEquals(before, state(bitBoard.createBoard(board)));
        bitMove move = GENERATOR.legalMoves(board, false).get(0);
        assertThrows(ArithmeticException.class, () -> board.makeMove(move, true));
        assertThrows(ArithmeticException.class, board::makeNullMove);
        assertEquals(before, state(board));
        bitBoard half = bitBoard.createBoard("7k/8/8/8/8/8/8/7K w - - 2147483646 1");
        half.makeMove(GENERATOR.legalMoves(half, false).get(0), true);
        String halfBefore = state(half);
        bitMove halfMove = GENERATOR.legalMoves(half, false).get(0);
        assertThrows(ArithmeticException.class, () -> half.makeMove(halfMove, true));
        assertThrows(ArithmeticException.class, half::makeNullMove);
        assertEquals(halfBefore, state(half));
    }

    private static long rays(int square, long blockers, boolean rook) {
        long result = 0;
        for (int dr = -1; dr <= 1; dr++) for (int df = -1; df <= 1; df++) {
            if (dr == 0 && df == 0 || rook != (dr == 0 || df == 0)) continue;
            int rank = square / 8 + dr, file = square % 8 + df;
            while (rank >= 0 && rank < 8 && file >= 0 && file < 8) {
                long target = 1L << (rank * 8 + file);
                result |= target;
                if ((blockers & target) != 0) break;
                rank += dr; file += df;
            }
        }
        return result;
    }
    @Test void everySlidingOccupancyTableEntryMatchesIndependentRays() {
        assertEquals(64, Magic.rookAttacks.length);
        assertEquals(64, Magic.bishopAttacks.length);
        for (int square = 0; square < 64; square++) for (boolean rook : List.of(false, true)) {
            long mask = rook ? Magic.rookMasks[square] : Magic.bishopMasks[square];
            assertNotEquals(0, mask);
            for (long blockers : MagicHelper.createAllBlockerBitboards(mask)) {
                long allBlockers = blockers | (1L << square);
                assertEquals(rays(square, allBlockers, rook), Magic.GetSliderAttacks(square, allBlockers, rook));
                long edges = 0xff818181818181ffL;
                assertEquals(rays(square, allBlockers | edges, rook), Magic.GetSliderAttacks(square, allBlockers | edges, rook));
            }
        }
    }

    private static boolean attackOracle(bitBoard b, int target, boolean white) {
        for (int from = 0; from < 64; from++) {
            int piece = b.square[from];
            if (piece == 0 || bitPiece.isWhite(piece) != white) continue;
            int dr = target / 8 - from / 8, df = target % 8 - from % 8, type = bitPiece.pieceType(piece);
            if (type == bitPiece.PAWN && dr == (white ? 1 : -1) && Math.abs(df) == 1) return true;
            if (type == bitPiece.KING && Math.max(Math.abs(dr), Math.abs(df)) == 1) return true;
            if (type == bitPiece.KNIGHT && Math.abs(dr) * Math.abs(df) == 2) return true;
            if (dr == 0 && df == 0) continue;
            boolean diagonal = Math.abs(dr) == Math.abs(df), straight = dr == 0 || df == 0;
            if (!(type == bitPiece.QUEEN && (diagonal || straight) || type == bitPiece.BISHOP && diagonal || type == bitPiece.ROOK && straight)) continue;
            int r = from / 8 + Integer.signum(dr), f = from % 8 + Integer.signum(df);
            while (r != target / 8 || f != target % 8) {
                if (b.square[r * 8 + f] != 0) break;
                r += Integer.signum(dr); f += Integer.signum(df);
            }
            if (r == target / 8 && f == target % 8) return true;
        }
        return false;
    }

    @Test void seededLegalMovesTransitionsAttacksAndExactUndoMatchObjectEngine() {
        Random random = new Random(20261209);
        for (String fen : List.of(FenUtility.START_POSITION_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8")) {
            Board object = FenUtilities.createGameFromFEN(fen);
            bitBoard bits = bitBoard.createBoard(fen);
            List<bitMove> played = new ArrayList<>();
            String initial = state(bits);
            for (int ply = 0; ply < 64; ply++) {
                invariant(bits);
                String before = state(bits), objectBefore = FenUtilities.createFENFromGame(object);
                List<bitMove> moves = GENERATOR.legalMoves(bits, false);
                Map<String, Move> expected = new TreeMap<>();
                for (Move m : object.currentPlayer().getLegalMoves()) if (object.currentPlayer().makeMove(m).getMoveStatus().isDone()) expected.put(CoordinateMoveCodec.encode(m), m);
                assertEquals(expected.keySet(), new TreeSet<>(moves.stream().map(TestBitboardParity::uci).toList()), objectBefore);
                assertEquals(moves.size(), expected.size());
                assertEquals(before, state(bits), "Generation restores every state field");
                for (int square = 0; square < 64; square++) for (boolean white : List.of(false, true)) assertEquals(attackOracle(bits, square, white), MoveGenerator.isSquareAttacked(bits, square, white));
                assertEquals(object.currentPlayer().isInCheck(), bits.isInCheck());
                for (bitMove move : moves) {
                    bits.makeMove(move, true);
                    invariant(bits);
                    Board child = object.currentPlayer().makeMove(expected.get(uci(move))).getToBoard();
                    assertEquals(FenUtilities.createFENFromGame(child), FenUtility.currentFen(bits, true));
                    bits.unmakeMove(move, true);
                    invariant(bits);
                    assertEquals(before, state(bits), uci(move));
                    assertEquals(objectBefore, FenUtilities.createFENFromGame(object));
                }
                bits.makeNullMove(); invariant(bits); bits.unmakeNullMove();
                assertEquals(before, state(bits));
                if (moves.isEmpty()) break;
                bitMove move = moves.get(random.nextInt(moves.size()));
                object = object.currentPlayer().makeMove(expected.get(uci(move))).getToBoard();
                bits.makeMove(move, false); played.add(move);
            }
            Collections.reverse(played);
            for (bitMove move : played) { bits.unmakeMove(move, false); invariant(bits); }
            assertEquals(initial, state(bits), "Complete played history restores exactly");
        }
    }

    private static long perft(bitBoard board, int depth) {
        if (depth == 0) return 1;
        long nodes = 0;
        for (bitMove move : GENERATOR.legalMoves(board, false)) {
            board.makeMove(move, true);
            assertEquals(Zobrist.calculateZobristKey(board), board.zobristKey);
            try { nodes += perft(board, depth - 1); }
            finally { board.unmakeMove(move, true); }
        }
        return nodes;
    }
    @Test void canonicalPerftAndSpecialMovesPass() {
        String[] fens = {FenUtility.START_POSITION_FEN,
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
                "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
                "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
                "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8",
                "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10"};
        long[][] counts = {{1,20,400,8902,197281},{1,48,2039,97862},{1,14,191,2812,43238},
                {1,6,264,9467},{1,44,1486,62379},{1,46,2079,89890}};
        for (int i = 0; i < fens.length; i++) {
            bitBoard board = bitBoard.createBoard(fens[i]);
            String before = state(board);
            for (int depth = 0; depth < counts[i].length; depth++) assertEquals(counts[i][depth], perft(board, depth), fens[i] + " depth=" + depth);
            assertEquals(before, state(board));
        }
    }
}
