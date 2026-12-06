import engine.Alliance;
import engine.config.EvaluationConfig;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class TestEvaluationConfig {
    @Test void centralizingTablesPreservesEveryLegacyEntryIncludingColourAsymmetries() {
        IntUnaryOperator[] tables = {Alliance.WHITE::pawnBonus, Alliance.BLACK::pawnBonus,
                Alliance.WHITE::knightBonus, Alliance.BLACK::knightBonus,
                Alliance.WHITE::bishopBonus, Alliance.BLACK::bishopBonus,
                Alliance.WHITE::rookBonus, Alliance.BLACK::rookBonus,
                Alliance.WHITE::queenBonus, Alliance.BLACK::queenBonus,
                Alliance.WHITE::kingBonus, Alliance.BLACK::kingBonus,
                square -> EvaluationConfig.kingMiddlegameSquare(true, square)};
        int[] hashes = {1638256769, 2139082881, 782665313, 1447913057, -417065695, 832064577,
                1222105697, 832600673, -183854271, -1024011359, -1374402815, 972244737, -104375999};
        for (int index = 0; index < tables.length; index++) {
            int[] entries = IntStream.range(0, 64).map(tables[index]).toArray();
            assertEquals(hashes[index], Arrays.hashCode(entries), "Table " + index + " changed during relocation");
        }
    }

    @Test void materialAndPhaseDefaultsRemainTheDocumentedBaseline() {
        int[] material = Arrays.stream(Piece.PieceType.values()).mapToInt(Piece.PieceType::getPieceValue).toArray();
        assertArrayEquals(new int[]{100, 300, 300, 500, 900, 10_000}, material);
        assertEquals(12, EvaluationConfig.Phase.SIDE_FULL);
        assertEquals(24, EvaluationConfig.Phase.FULL);
    }
}
