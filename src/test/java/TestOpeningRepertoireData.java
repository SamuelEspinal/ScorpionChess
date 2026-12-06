import engine.config.OpeningBookConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.PgnCodec;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class TestOpeningRepertoireData {
    private record Line(String id, String family, String eco, String name, String profile,
                        int maxPlies, String pgn, String sourceFile) {}

    private static List<Line> lines() throws Exception {
        var resource = TestOpeningRepertoireData.class.getResourceAsStream(OpeningBookConfig.REPERTOIRE_RESOURCE);
        assertNotNull(resource, "Bundled opening repertoire is missing");
        try (var reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            List<String> rows = reader.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
            assertEquals("id\tfamily\teco\tname\tprofile\tmax_plies\tpgn\tsource_file", rows.get(0));
            return rows.stream().skip(1).map(row -> {
                String[] fields = row.split("\t", -1);
                assertEquals(8, fields.length, row);
                return new Line(fields[0], fields[1], fields[2], fields[3], fields[4],
                        Integer.parseInt(fields[5]), fields[6], fields[7]);
            }).toList();
        }
    }

    @TestFactory Stream<DynamicTest> everySourceLineReplaysLegallyAndRespectsItsDepthCap() throws Exception {
        return lines().stream().map(line -> DynamicTest.dynamicTest(line.id() + " " + line.name(), () -> {
            assertTrue(line.eco().matches("[A-E][0-9]{2}"));
            assertEquals(line.eco().substring(0, 1).toLowerCase() + ".tsv", line.sourceFile());
            assertTrue(line.maxPlies() > 0);
            assertTrue(line.maxPlies() <= OpeningBookConfig.maxPlies(line.profile()));
            // The production PGN/SAN codec validates all moves, captures, checks and castling.
            var game = PgnCodec.read(line.pgn() + " *");
            assertFalse(game.moves().isEmpty());
            assertTrue(line.maxPlies() <= game.moves().size(), "Cap must not promise moves absent from the source");
            assertEquals("*", game.result());
        }));
    }

    @Test void catalogHasBroadCoverageUniquePathsAndStableIdentifiers() throws Exception {
        List<Line> lines = lines();
        assertEquals(104, lines.size());
        assertEquals(36, lines.stream().map(Line::family).distinct().count());
        Set<String> ids = new HashSet<>(), paths = new HashSet<>(), roots = new HashSet<>();
        for (Line line : lines) {
            assertTrue(ids.add(line.id()), "Duplicate identifier " + line.id());
            assertTrue(paths.add(line.pgn()), "Duplicate source sequence " + line.id());
            assertFalse(line.family().isBlank());
            assertFalse(line.name().isBlank());
            roots.add(line.pgn().split(" ")[1]);
        }
        assertEquals(Set.of("e4", "d4", "c4", "Nf3"), roots);
        assertTrue(lines.stream().anyMatch(line -> line.maxPlies() >= 24));
        assertTrue(lines.stream().anyMatch(line -> line.profile().equals("forcing") && line.maxPlies() > 24));
    }
}
