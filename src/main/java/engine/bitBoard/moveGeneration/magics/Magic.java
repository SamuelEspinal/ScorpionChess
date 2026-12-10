package engine.bitBoard.moveGeneration.magics;

/** Collision-free occupancy tables. Legacy unverified magic multipliers are deliberately unused. */
public final class Magic {
    private Magic() {}
    public static final long[] rookMasks = new long[64], bishopMasks = new long[64];
    public static final long[][] rookAttacks = new long[64][], bishopAttacks = new long[64][];

    static {
        for (int square = 0; square < 64; square++) {
            rookMasks[square] = MagicHelper.createMovementMask(square, true);
            bishopMasks[square] = MagicHelper.createMovementMask(square, false);
            rookAttacks[square] = createTable(square, true, rookMasks[square]);
            bishopAttacks[square] = createTable(square, false, bishopMasks[square]);
        }
    }

    public static long GetSliderAttacks(int square, long blockers, boolean ortho) {
        return ortho ? getRookAttacks(square, blockers) : getBishopAttacks(square, blockers);
    }
    public static long getRookAttacks(int square, long blockers) {
        return rookAttacks[square][index(blockers, rookMasks[square])];
    }
    public static long getBishopAttacks(int square, long blockers) {
        return bishopAttacks[square][index(blockers, bishopMasks[square])];
    }
    private static int index(long blockers, long mask) {
        int index = 0, bit = 1;
        while (mask != 0) {
            long square = Long.lowestOneBit(mask);
            if ((blockers & square) != 0) index |= bit;
            mask &= mask - 1;
            bit <<= 1;
        }
        return index;
    }
    private static long[] createTable(int square, boolean rook, long mask) {
        long[] table = new long[1 << Long.bitCount(mask)];
        for (long blockers : MagicHelper.createAllBlockerBitboards(mask)) {
            table[index(blockers, mask)] = MagicHelper.legalMoveBitboardFromBlockers(square, blockers, rook);
        }
        return table;
    }
}
