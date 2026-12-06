
import gui.Table;
import application.StartupCheck;
import java.io.IOException;

public class ScorpionChess {
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && "--uci".equals(args[0])) {
            try (var engine = new protocol.UciEngine(new java.io.PrintWriter(System.out, true))) {
                engine.run(new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));
            }
            return;
        }
        if (args.length == 1 && "--smoke-test".equals(args[0])) {
            StartupCheck.verify();
            System.out.println("ScorpionChess startup check passed: engine and 13 bundled images.");
            System.out.println("Opening book startup check passed.");
            return;
        }
        javax.swing.SwingUtilities.invokeLater(() -> Table.get().show());
    }
}
