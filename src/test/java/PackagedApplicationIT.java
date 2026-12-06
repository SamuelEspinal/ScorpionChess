import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileSystems;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

public class PackagedApplicationIT {
    @TempDir Path workingDirectory;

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
