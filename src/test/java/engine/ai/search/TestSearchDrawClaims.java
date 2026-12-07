package engine.ai.search;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.play;

class TestSearchDrawClaims {
    private static Board recordedRepetition() {
        Board root = FenUtilities.createGameFromFEN("7k/8/8/8/P7/8/7K/8 w - - 0 1");
        return play(root, ("a4a5 h8g7 a5a6 g7f6 a6a7 f6e5 a7a8q e5d4 a8c6 d4e5 h2g3 e5f5 "
                + "g3f3 f5e5 f3e3 e5f5 c6d6 f5g5 d6e6 g5h4 e3f4 h4h5 e6e4 h5h6 e4f5 h6g7 "
                + "f5e6 g7f8 f4e4 f8g7 e4d4 g7f8 e6e5 f8f7 e5d6 f7g7 d6e6 g7f8 e6e5 f8f7 e5d6 f7g7").split(" "));
    }

    @Test void recordedWinningSideAvoidsTheFutureThreefoldInsteadOfScoringItAsAQueenAdvantage() {
        Board root = recordedRepetition();
        assertEquals(2, PositionKey.occurrences(root));
        Board repeated = play(root, "d6e6");
        assertEquals(3, PositionKey.occurrences(repeated));
        assertFalse(GameResult.forBoard(repeated).isTerminal());
        assertEquals(GameResult.Reason.THREEFOLD_CLAIM, GameResult.forSearchContinuation(repeated).reason());
        for (int capacity : new int[]{0, 16384}) {
            var search = new IterativeSearch(() -> 0L, capacity);
            var limits = new SearchLimits(2, 50000, 1);
            var forced = search.search(root, limits, new SearchControl(null, Set.of("d6e6")));
            assertEquals(0, forced.score());
            var best = search.search(root, limits);
            assertNotEquals("d6e6", CoordinateMoveCodec.encode(best.move()));
            assertTrue(best.score() > 0);
        }
    }

    @Test void bothColoursPreferAClockResetToGivingTheOpponentAFiftyMoveClaim() {
        for (String fen : new String[]{"6k1/8/8/8/8/8/P7/6KR w - - 99 51",
                "6kr/p7/8/8/8/8/8/6K1 b - - 99 51"}) {
            Board root = FenUtilities.createGameFromFEN(fen);
            var result = new IterativeSearch(() -> 0L).search(root, new SearchLimits(1, 50000, 1));
            Board child = root.currentPlayer().makeMove(result.move()).getToBoard();
            assertEquals(0, child.getHalfMoveClock());
            assertTrue(root.currentPlayer().getAlliance().isWhite() ? result.score() > 0 : result.score() < 0);
        }
    }

    @Test void currentRootClaimStaysVoluntaryAndMateStillTakesPriority() {
        Board root = FenUtilities.createGameFromFEN("k7/8/1QK5/8/8/8/8/8 w - - 100 51");
        assertFalse(GameResult.forBoard(root).isTerminal());
        var result = new IterativeSearch(() -> 0L).search(root, new SearchLimits(1, 50000, 1));
        assertTrue(result.score() >= 1000000);
        Board mate = root.currentPlayer().makeMove(result.move()).getToBoard();
        assertEquals(GameResult.Reason.CHECKMATE, GameResult.forSearchContinuation(mate).reason());
    }

    @Test void twofoldIsNotAClaimAndSyntheticDomainsNeverInheritClaims() {
        Board once = play(Board.createStandardBoard(), "g1f3", "g8f6", "f3g1", "f6g8");
        assertEquals(2, PositionKey.occurrences(once));
        assertFalse(GameResult.forSearchContinuation(once).isTerminal());
        Board twice = play(once, "g1f3", "g8f6", "f3g1", "f6g8");
        assertTrue(GameResult.forSearchContinuation(twice).isDraw());
        assertFalse(GameResult.forSearchWithoutHistory(twice).isTerminal());
        Board fifty = FenUtilities.createGameFromFEN("6k1/8/8/8/8/8/P7/6KR w - - 100 51");
        assertEquals(GameResult.Reason.FIFTY_MOVE_CLAIM, GameResult.forSearchContinuation(fifty).reason());
        assertFalse(GameResult.forSearchWithoutHistory(fifty).isTerminal());
    }
}
