package engine.ai.evaluation;

import engine.Alliance;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.ArrayDeque;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestKingPawnDistance {
    private static Board fen(String text) { return FenUtilities.createGameFromFEN(text); }

    @Test void distancesMatchAnIndependentEmptyBoardKingWalk() {
        for (int from = 0; from < 64; from++) {
            int[] distances = new int[64];
            Arrays.fill(distances, -1);
            var queue = new ArrayDeque<Integer>();
            queue.add(from);
            distances[from] = 0;
            while (!queue.isEmpty()) {
                int square = queue.remove();
                for (int to = 0; to < 64; to++) {
                    if (distances[to] >= 0 || Math.abs(square / 8 - to / 8) > 1 || Math.abs(square % 8 - to % 8) > 1) continue;
                    distances[to] = distances[square] + 1;
                    queue.add(to);
                }
            }
            for (int to = 0; to < 64; to++) assertEquals(distances[to], KingPawnDistanceAnalyzer.distance(from, to));
        }
    }

    @Test void friendlyAccessAndEnemyAccessHaveOppositeEffectsWithColourSymmetry() {
        Board white = fen("7k/8/3P4/4K3/8/8/8/8 w - - 0 1");
        Board black = fen("8/8/8/8/4k3/3p4/8/7K b - - 0 1");
        assertEquals(8, KingPawnDistanceAnalyzer.score(white.whitePlayer()));
        assertEquals(8, KingPawnDistanceAnalyzer.score(black.blackPlayer()));
        assertEquals(-16, KingPawnDistanceAnalyzer.score(fen("8/5k2/3P4/8/8/8/8/7K w - - 0 1").whitePlayer()));
    }

    @Test void onlyEligibleAdvancedFrontmostPassersScore() {
        assertEquals(0, KingPawnDistanceAnalyzer.score(Board.createStandardBoard().whitePlayer()));
        assertEquals(0, KingPawnDistanceAnalyzer.score(fen("7k/8/8/8/8/3P4/8/7K w - - 0 1").whitePlayer()));
        assertEquals(0, KingPawnDistanceAnalyzer.score(fen("7k/2p5/3P4/8/8/8/8/7K w - - 0 1").whitePlayer()));
        Board single = fen("7k/8/3P4/8/8/8/8/7K w - - 0 1");
        Board doubled = fen("7k/8/3P4/8/3P4/8/8/7K w - - 0 1");
        assertEquals(KingPawnDistanceAnalyzer.score(single.whitePlayer()), KingPawnDistanceAnalyzer.score(doubled.whitePlayer()));
    }

    @Test void blockersAndMaterialScaleTheSignedContribution() {
        Board clear = fen("7k/8/3P4/4K3/8/5n2/8/8 w - - 0 1");
        Board blocked = fen("7k/3n4/3P4/4K3/8/8/8/8 w - - 0 1");
        assertEquals(7, KingPawnDistanceAnalyzer.score(clear.whitePlayer()));
        assertEquals(1, KingPawnDistanceAnalyzer.score(blocked.whitePlayer()));
        Board.Builder builder = new Board.Builder().setPiece(new King(Alliance.WHITE, square("e5"), false, false))
                .setPiece(new King(Alliance.BLACK, square("h8"), false, false)).setPiece(new Pawn(Alliance.WHITE, square("d6")));
        for (int i = 0; i < 6; i++) builder.setPiece(new Queen(Alliance.BLACK, i));
        assertEquals(0, KingPawnDistanceAnalyzer.score(builder.setMoveMaker(Alliance.WHITE).build().whitePlayer()));
    }

    @Test void turnSnapshotsDiagnosticsAndTerminalOverridesRemainIntact() {
        Board white = fen("7k/8/3P4/4K3/8/8/8/8 w - - 13 22");
        Board black = fen("7k/8/3P4/4K3/8/8/8/8 b - - 13 22");
        String before = FenUtilities.createFENFromGame(black);
        assertEquals(KingPawnDistanceAnalyzer.score(white.whitePlayer()), KingPawnDistanceAnalyzer.score(black.whitePlayer()));
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(white, 0);
        assertEquals(8, details.white().pawnKingDistance());
        assertEquals(details.heuristicScore(), details.score());
        assertTrue(evaluator.evaluationDetails(white, 0).contains("Passer king distance (endgame): 8"));
        assertEquals(before, FenUtilities.createFENFromGame(black));
        assertEquals(0, evaluator.evaluate(fen("7k/8/3P4/4K3/8/8/8/8 w - - 150 76"), 0));
    }
}
