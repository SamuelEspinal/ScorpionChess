package pgn;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Replace a saved game only after the complete UTF-8 file has been written. */
final class GameFiles {
    private GameFiles() {}

    static void writeText(Path destination, String text) throws IOException {
        Path absolute = destination.toAbsolutePath();
        Path temporary = Files.createTempFile(absolute.getParent(), ".scorpion-", ".tmp");
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException error) {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
