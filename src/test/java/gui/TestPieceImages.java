package gui;

import engine.Alliance;
import engine.board.Board;
import engine.pieces.Pawn;
import engine.pieces.Piece;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import static org.junit.jupiter.api.Assertions.*;

class TestPieceImages {
    @Test void redrawAndCapturedVariantsDecodeOnceAndCloseTheirResource() throws Exception {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB), "png", encoded);
        AtomicInteger opens = new AtomicInteger(), closes = new AtomicInteger();
        PieceImages cache = new PieceImages(path -> {
            opens.incrementAndGet();
            return new FilterInputStream(new ByteArrayInputStream(encoded.toByteArray())) {
                @Override public void close() throws IOException { closes.incrementAndGet(); super.close(); }
            };
        });
        Piece first = new Pawn(Alliance.WHITE, 48), second = new Pawn(Alliance.WHITE, 40);
        ImageIcon normal = cache.piece(first), captured = cache.captured(first);
        for (int i = 0; i < 10; i++) {
            assertSame(normal, cache.piece(second));
            assertSame(captured, cache.captured(second));
        }
        assertEquals(1, opens.get());
        assertEquals(1, closes.get());
        assertEquals(40, normal.getIconWidth());
        assertEquals(20, normal.getIconHeight());
        assertEquals(25, captured.getIconWidth());
        assertEquals(13, captured.getIconHeight());
    }

    @Test void missingImageProducesAClearFailure() {
        PieceImages cache = new PieceImages(path -> null);
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> cache.piece(new Pawn(Alliance.BLACK, 8)));
        assertTrue(error.getMessage().contains("art/pieces/simple/BP.gif"));
    }

    @Test void unreadableImageClosesTheStreamEvenOnFailure() {
        AtomicInteger closes = new AtomicInteger();
        PieceImages cache = new PieceImages(path -> new ByteArrayInputStream(new byte[]{1, 2, 3}) {
            @Override public void close() throws IOException { closes.incrementAndGet(); super.close(); }
        });
        assertThrows(IllegalStateException.class, () -> cache.piece(new Pawn(Alliance.WHITE, 48)));
        assertEquals(1, closes.get());
    }

    @TestFactory Stream<DynamicTest> allBundledPieceTypesLoadAtBothSizes() {
        return Board.createStandardBoard().getAllPieces().stream()
                .collect(java.util.stream.Collectors.toMap(
                        piece -> piece.getPieceAlliance().toString() + piece.getPieceType(),
                        piece -> piece, (first, second) -> first)).values().stream()
                .map(piece -> DynamicTest.dynamicTest(piece.getPieceAlliance() + " " + piece.getPieceType(), () -> {
                    ImageIcon normal = PieceImages.shared().piece(piece);
                    ImageIcon captured = PieceImages.shared().captured(piece);
                    assertTrue(normal.getIconWidth() > 0);
                    assertTrue(normal.getIconHeight() > 0);
                    assertTrue(captured.getIconWidth() > 0);
                    assertTrue(captured.getIconHeight() > 0);
                    assertSame(normal, PieceImages.shared().piece(piece));
                    assertSame(captured, PieceImages.shared().captured(piece));
                }));
    }
}
