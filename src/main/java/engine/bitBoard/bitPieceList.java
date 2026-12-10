package engine.bitBoard;

import java.util.Arrays;

/** Canonical square order makes capture/unmake restore the list exactly. */
public final class bitPieceList {
    private int[] occupiedSquares;
    private int numPieces;
    public bitPieceList(int maxPieceCount) { occupiedSquares = new int[maxPieceCount]; }
    public bitPieceList() { this(16); }
    public int getCount() { return numPieces; }
    public int get(int index) {
        if (index < 0 || index >= numPieces) throw new IndexOutOfBoundsException(index);
        return occupiedSquares[index];
    }
    public void addPieceAtSquare(int square) {
        int index = Arrays.binarySearch(occupiedSquares, 0, numPieces, square);
        if (square < 0 || square > 63 || index >= 0 || numPieces == 64) throw new IllegalArgumentException("Invalid piece insertion");
        if (numPieces == occupiedSquares.length) occupiedSquares = Arrays.copyOf(occupiedSquares, Math.min(64, Math.max(1, numPieces * 2)));
        index = -index - 1;
        System.arraycopy(occupiedSquares, index, occupiedSquares, index + 1, numPieces - index);
        occupiedSquares[index] = square;
        numPieces++;
    }
    public void removePieceAtSquare(int square) {
        int index = Arrays.binarySearch(occupiedSquares, 0, numPieces, square);
        if (index < 0) throw new IllegalArgumentException("Missing piece");
        System.arraycopy(occupiedSquares, index + 1, occupiedSquares, index, numPieces - index - 1);
        occupiedSquares[--numPieces] = 0;
    }
    public void movePiece(int from, int to) {
        if (to < 0 || to > 63 || Arrays.binarySearch(occupiedSquares, 0, numPieces, to) >= 0) throw new IllegalArgumentException("Occupied destination");
        removePieceAtSquare(from);
        addPieceAtSquare(to);
    }
}
