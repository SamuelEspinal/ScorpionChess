import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileSystems;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

public class PackagedApplicationIT {
    @TempDir Path workingDirectory;

    @Test
    void packagedUciHandlesHandshakeConcurrentReadinessStopAndExplicitUnderpromotion() throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        if (!Files.exists(java)) java = java.resolveSibling("java.exe");
        Process process = new ProcessBuilder(java.toString(), "-Djava.awt.headless=true", "-jar",
                Path.of(System.getProperty("packagedJar")).toAbsolutePath().toString(), "--uci")
                .directory(workingDirectory.toFile()).redirectError(workingDirectory.resolve("uci-errors.log").toFile()).start();
        ExecutorService readerWorker = Executors.newSingleThreadExecutor();
        PrintWriter input = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
        BufferedReader output = process.inputReader(StandardCharsets.UTF_8);
        try {
            input.println("uci");
            readUntil(output, readerWorker, "uciok");
            input.println("position startpos moves e2e4 e7e5");
            input.println("go infinite");
            input.println("isready");
            readUntil(output, readerWorker, "readyok");
            input.println("stop");
            String best = readUntil(output, readerWorker, "bestmove ").substring(9);
            assertTrue(best.matches("[a-h][1-8][a-h][1-8][qrbn]?"), best);
            var root = engine.board.Board.createStandardBoard();
            for (String move : new String[]{"e2e4", "e7e5"}) root = root.currentPlayer().makeMove(engine.board.CoordinateMoveCodec.decode(root, move)).getToBoard();
            assertTrue(root.currentPlayer().makeMove(engine.board.CoordinateMoveCodec.decode(root, best)).getMoveStatus().isDone());
            for (boolean bits : new boolean[]{false, true}) {
                input.println("setoption name UseBitboards value " + bits);
                input.println("position fen 6k1/8/8/3pP3/8/8/8/6K1 w - d6 0 1");
                input.println("go depth 2 searchmoves e5d6");
                assertEquals("bestmove e5d6", readUntil(output, readerWorker, "bestmove "));
            }
            input.println("position startpos");
            input.println("go depth 1 searchmoves g1f3");
            assertEquals("bestmove g1f3", readUntil(output, readerWorker, "bestmove "));
            input.println("position fen 7k/P7/8/8/8/8/8/7K w - - 0 1");
            input.println("go depth 1 searchmoves a7a8n");
            assertEquals("bestmove a7a8n", readUntil(output, readerWorker, "bestmove "));
            input.println("quit");
            assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, process.exitValue());
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            readerWorker.shutdownNow();
            input.close();
            output.close();
        }
    }

    private static String readUntil(BufferedReader output, ExecutorService worker, String prefix) throws Exception {
        return worker.submit(() -> {
            for (String line; (line = output.readLine()) != null;) {
                assertTrue(line.startsWith("id ") || line.startsWith("option ") || line.startsWith("info ") || line.equals("uciok")
                        || line.equals("readyok") || line.startsWith("bestmove "), "Unexpected protocol output: " + line);
                if (prefix.equals("readyok")) assertFalse(line.startsWith("bestmove "), "Infinite search must wait for stop");
                if (line.startsWith(prefix)) return line;
            }
            throw new EOFException("UCI exited before " + prefix);
        }).get(30, TimeUnit.SECONDS);
    }

    @Test
    void runnableJarStartsOutsideTheSourceTreeWithJava17ClassesAndBundledAssets() throws Exception {
        Path artifact = Path.of(System.getProperty("packagedJar")).toAbsolutePath();
        try (JarFile jar = new JarFile(artifact.toFile())) {
            assertEquals("ScorpionChess", jar.getManifest().getMainAttributes().getValue("Main-Class"));
            assertNull(jar.getJarEntry("org/junit/jupiter/api/Test.class"), "Test libraries must not ship");
            try (DataInputStream mainClass = new DataInputStream(jar.getInputStream(jar.getJarEntry("ScorpionChess.class")))) {
                assertEquals(0xCAFEBABE, mainClass.readInt());
                mainClass.readUnsignedShort();
                assertEquals(61, mainClass.readUnsignedShort(), "The artifact must target Java 17");
            }
        }

        String log = runJar(artifact, 0);
        assertTrue(log.contains("startup check passed: engine and 13 bundled images"), log);
        assertTrue(log.contains("Opening book startup check passed"), log);
    }

    @Test
    void packagedStartupRejectsMissingArtwork() throws Exception {
        Path brokenJar = workingDirectory.resolve("missing-artwork.jar");
        Files.copy(Path.of(System.getProperty("packagedJar")), brokenJar);
        try (var contents = FileSystems.newFileSystem(brokenJar, Map.of())) {
            Files.delete(contents.getPath("/art/pieces/simple/WP.gif"));
        }
        String log = runJar(brokenJar, 1);
        assertTrue(log.contains("Missing or unreadable image: art/pieces/simple/WP.gif"), log);
    }

    @Test
    void packagedDiagnosticRejectsAMissingOpeningRepertoire() throws Exception {
        Path brokenJar = workingDirectory.resolve("missing-book.jar");
        Files.copy(Path.of(System.getProperty("packagedJar")), brokenJar);
        try (var contents = FileSystems.newFileSystem(brokenJar, Map.of())) {
            Files.delete(contents.getPath("/book/classical-repertoire.tsv"));
        }
        String log = runJar(brokenJar, 1);
        assertTrue(log.contains("Opening repertoire resource is missing"), log);
    }

    private String runJar(Path artifact, int expectedExit) throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        if (!Files.exists(java)) java = java.resolveSibling("java.exe");
        Path output = workingDirectory.resolve("startup.log");
        Process process = new ProcessBuilder(java.toString(), "-Djava.awt.headless=true", "-jar",
                artifact.toString(), "--smoke-test")
                .directory(workingDirectory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Packaged startup timed out");
            String log = Files.readString(output, StandardCharsets.UTF_8);
            assertEquals(expectedExit, process.exitValue(), log);
            return log;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
