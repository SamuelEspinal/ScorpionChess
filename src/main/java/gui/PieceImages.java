package gui;

import engine.pieces.Piece;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

/** Shares decoded artwork and scaled capture icons across all redraws. */
final class PieceImages {
    private static final PieceImages SHARED = new PieceImages(
            path -> PieceImages.class.getClassLoader().getResourceAsStream(path));
    private final Function<String, InputStream> resources;
    private final Map<String, BufferedImage> images = new ConcurrentHashMap<>();
    private final Map<IconKey, ImageIcon> icons = new ConcurrentHashMap<>();

    PieceImages(Function<String, InputStream> resources) { this.resources = resources; }
    static PieceImages shared() { return SHARED; }
    ImageIcon piece(Piece piece) { return icon(piece, false); }
    ImageIcon captured(Piece piece) { return icon(piece, true); }

    private ImageIcon icon(Piece piece, boolean captured) {
        String path = "art/pieces/simple/" + (piece.getPieceAlliance().isWhite() ? "W" : "B")
                + piece.getPieceType() + ".gif";
        return icons.computeIfAbsent(new IconKey(path, captured), key -> {
            BufferedImage image = images.computeIfAbsent(path, this::read);
            if (!captured) return new ImageIcon(image);
            int width = Math.max(1, image.getWidth() - 15);
            int height = Math.max(1, (int) Math.round((double) width * image.getHeight() / image.getWidth()));
            BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = scaled.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(image, 0, 0, width, height, null);
            } finally {
                graphics.dispose();
            }
            return new ImageIcon(scaled);
        });
    }

    private BufferedImage read(String path) {
        try (InputStream stream = resources.apply(path)) {
            BufferedImage image = stream == null ? null : ImageIO.read(stream);
            if (image == null) throw new IOException("Missing or unreadable image: " + path);
            return image;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot load piece image: " + path, error);
        }
    }

    private record IconKey(String path, boolean captured) {}
}
