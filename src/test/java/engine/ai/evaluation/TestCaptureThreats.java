package engine.ai.evaluation;

import engine.board.Board;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;

class TestCaptureThreats {
    private static Board fen(String text) { return FenUtilities.createGameFromFEN(text); }
    private static int score(String text) { return CaptureThreatAnalyzer.score(fen(text).whitePlayer()); }

    @Test void winningAndLosingCapturesAreDistinguishedByRecaptures() {
        assertEquals(5, score("7k/8/8/3p4/8/8/8/3Q3K w - - 0 1"));
        assertEquals(0, score("3r3k/8/8/3p4/8/8/8/3Q3K w - - 0 1"));
        assertEquals(0, score("7k/8/4p3/3r4/8/8/8/3R3K w - - 0 1"));
    }

    @Test void pinnedCapturesAndKingTargetsDoNotReceiveThreatBonuses() {
        assertEquals(0, score("4k3/4r3/8/8/8/8/2p1R3/4K3 w - - 0 1"));
        Board kingTarget = fen("7k/8/8/8/8/8/8/K6R b - - 0 1");
        assertEquals(0, CaptureThreatAnalyzer.score(kingTarget.whitePlayer()));
    }

    @Test void multipleAttackersCountEachVictimOnlyOnceWithACappedGain() {
        assertEquals(15, score("7k/8/8/8/R2q4/8/8/3R3K w - - 0 1"));
        assertEquals(20, score("7k/8/p7/8/R2q4/8/8/3R3K w - - 0 1"));
    }

    @Test void bothSidesUseCorrectTurnViewsWithoutMutatingTheOriginalBoard() {
        Board whiteTurn = fen("7k/8/8/3p4/8/8/8/3Q3K w - - 13 22");
        Board blackTurn = fen("7k/8/8/3p4/8/8/8/3Q3K b - - 13 22");
        String before = FenUtilities.createFENFromGame(blackTurn);
        assertEquals(5, CaptureThreatAnalyzer.score(whiteTurn.whitePlayer()));
        assertEquals(5, CaptureThreatAnalyzer.score(blackTurn.whitePlayer()));
        Board reflected = fen("3q3k/8/8/8/3P4/8/8/7K b - - 13 22");
        assertEquals(5, CaptureThreatAnalyzer.score(reflected.blackPlayer()));
        assertEquals(before, FenUtilities.createFENFromGame(blackTurn));
    }

    @Test void enPassantAndPromotionVariantsDeduplicateTheirActualVictim() {
        assertEquals(5, score("6k1/8/8/3pP3/8/8/8/3R2K1 w - d6 0 1"));
        assertEquals(15, score("1r5k/P7/8/8/8/8/8/7K w - - 0 1"));
    }

    @Test void cancellationPropagatesWithoutClearingTheInterrupt() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> CaptureThreatAnalyzer.score(Board.createStandardBoard().whitePlayer()));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    @Test void diagnosticTotalsAndTerminalOverrideAgree() {
        Board board = fen("7k/8/8/3p4/8/8/8/3Q3K w - - 0 1");
        var evaluator = StandardBoardEvaluator.get();
        var details = evaluator.breakdown(board, 0);
        assertEquals(5, details.white().attacks());
        assertEquals(details.heuristicScore(), details.score());
        assertTrue(evaluator.evaluationDetails(board, 0).contains("Capture threats (legal positive SEE, per victim): 5"));
        assertEquals(0, evaluator.evaluate(fen("7k/8/8/3p4/8/8/8/3Q3K w - - 150 76"), 0));
    }
}
