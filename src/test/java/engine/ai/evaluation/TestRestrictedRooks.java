package engine.ai.evaluation;

import engine.board.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.List;
import static engine.config.EvaluationConfig.Mobility.*;
import static org.junit.jupiter.api.Assertions.*;

class TestRestrictedRooks {
    @Test void theFirstThreeSafeDestinationsRemoveThePenaltyOneStepAtATime() {
        List<String> placements = List.of("7k/8/8/8/8/8/P7/RB5K", "7k/8/8/8/8/P7/8/RB5K",
                "7k/8/8/8/P7/8/8/RB5K", "7k/8/8/P7/8/8/8/RB5K", "7k/8/P7/8/8/8/8/RB5K");
        for (int destinations = 0; destinations < placements.size(); destinations++) {
            var player = FenUtilities.createGameFromFEN(placements.get(destinations) + " w - - 0 1").whitePlayer();
            assertEquals(Math.max(0, ROOK_RESTRICTED_TARGET - destinations) * ROOK_RESTRICTED_PENALTY,
                    MobilityAnalyzer.scoreWithRestriction(player, 0) - MobilityAnalyzer.score(player));
        }
    }

    @Test void everyRookCountsIncludingPromotedRooksAndBothColours() {
        Board white = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/PP4P1/RRB2BRK w - - 0 1");
        Board black = FenUtilities.createGameFromFEN("rrb2brk/pp4p1/8/8/8/8/8/7K b - - 0 1");
        for (var player : List.of(white.whitePlayer(), black.blackPlayer())) {
            assertEquals(3 * ROOK_RESTRICTED_TARGET * ROOK_RESTRICTED_PENALTY,
                    MobilityAnalyzer.scoreWithRestriction(player, 0) - MobilityAnalyzer.score(player));
        }
        assertEquals(MobilityAnalyzer.score(white.whitePlayer()), MobilityAnalyzer.score(black.blackPlayer()));
    }

    @Test void openingMaterialSuppressesThePenaltyAndExchangesGraduallyRestoreIt() {
        var player = FenUtilities.createGameFromFEN("7k/8/8/8/8/8/P7/RB5K w - - 0 1").whitePlayer();
        int linear = MobilityAnalyzer.scoreWithRestriction(player, 0);
        int[] phases = {24, 22, 20, 18, 16, 0}, penalties = {0, 18, 37, 56, 75, 75};
        for (int index = 0; index < phases.length; index++) {
            assertEquals(linear - penalties[index], MobilityAnalyzer.score(player, phases[index]));
        }
        var initial = Board.createStandardBoard().whitePlayer();
        assertEquals(MobilityAnalyzer.scoreWithRestriction(initial, 0), MobilityAnalyzer.score(initial));
    }

    @Test void kingPinsAndEnemyPawnControlRestrictDestinationsButDoNotChangeLegalMoves() {
        Board pinned = FenUtilities.createGameFromFEN("7k/8/8/8/8/b7/1R6/2K5 w - - 0 1");
        assertFalse(pinned.whitePlayer().isInCheck());
        assertEquals(ROOK_RESTRICTED_TARGET * ROOK_RESTRICTED_PENALTY,
                MobilityAnalyzer.scoreWithRestriction(pinned.whitePlayer(), 0) - MobilityAnalyzer.score(pinned.whitePlayer()));
        Board pawns = FenUtilities.createGameFromFEN("7k/8/8/8/5pP1/8/8/5BRK w - - 0 1");
        String before = FenUtilities.createFENFromGame(pawns);
        int moves = pawns.whitePlayer().getLegalMoves().size();
        assertEquals(2 * ROOK_RESTRICTED_PENALTY,
                MobilityAnalyzer.scoreWithRestriction(pawns.whitePlayer(), 0) - MobilityAnalyzer.score(pawns.whitePlayer()));
        assertEquals(moves, pawns.whitePlayer().getLegalMoves().size());
        assertEquals(before, FenUtilities.createFENFromGame(pawns));
    }

    @Test void temporaryCheckEvasionsDoNotCreateATrappedRookPenalty() {
        Board board = FenUtilities.createGameFromFEN("4r2k/8/8/8/1b6/8/R7/4K3 w - - 0 1");
        assertTrue(board.whitePlayer().isInCheck());
        assertEquals(MobilityAnalyzer.scoreWithRestriction(board.whitePlayer(), 0), MobilityAnalyzer.score(board.whitePlayer()));
        assertThrows(IllegalArgumentException.class, () -> MobilityAnalyzer.scoreWithRestriction(board.whitePlayer(), -1));
    }

    @Test void theRecordedForkLeafRecognizesTheRemainingRookIsImmobile() {
        Board board = FenUtilities.createGameFromFEN("4kbnr/p2qpppp/Q7/1p6/5P2/2N1B3/PP2KP1P/R7 b k - 0 19");
        assertEquals(ROOK_RESTRICTED_TARGET * ROOK_RESTRICTED_PENALTY,
                MobilityAnalyzer.scoreWithRestriction(board.blackPlayer(), 0) - MobilityAnalyzer.score(board.blackPlayer()));
        var details = StandardBoardEvaluator.get().breakdown(board, 0);
        assertTrue(details.score() > 0, "The recorded greedy line must no longer look materially favorable to Black");
        assertEquals(details.heuristicScore(), details.score());
    }
}
