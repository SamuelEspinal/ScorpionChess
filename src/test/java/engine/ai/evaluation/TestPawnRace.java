package engine.ai.evaluation;

import engine.Alliance;
import engine.board.Board;
import engine.pieces.*;
import org.junit.jupiter.api.Test;
import pgn.FenUtilities;
import java.util.HashSet;
import java.util.Set;
import java.util.Random;
import static engine.config.EvaluationConfig.PassedPawns.PROMOTION_RACE_BONUS;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestPawnRace {
    @Test void positiveSinglePawnClaimsSurviveAnIndependentKingReachabilityWalk() {
        Random random = new Random(120613);
        int positives = 0;
        for (int sample = 0; sample < 400; sample++) {
            int pawn = 8 + random.nextInt(48), ownKing = random.nextInt(64), enemyKing = random.nextInt(64);
            if (pawn == ownKing || pawn == enemyKing || ownKing == enemyKing
                    || Math.max(Math.abs(ownKing / 8 - enemyKing / 8), Math.abs(ownKing % 8 - enemyKing % 8)) <= 1) continue;
            boolean first = random.nextBoolean(), ownTurn = random.nextBoolean();
            Board board = position(ownTurn ? Alliance.WHITE : Alliance.BLACK,
                    new King(Alliance.WHITE, ownKing, false, false), new King(Alliance.BLACK, enemyKing, false, false),
                    new Pawn(Alliance.WHITE, pawn, first));
            if (ownTurn && board.blackPlayer().isInCheck()) continue;
            int score = PawnRaceAnalyzer.score(board.whitePlayer());
            Board reflected = position(ownTurn ? Alliance.BLACK : Alliance.WHITE,
                    new King(Alliance.BLACK, ownKing ^ 56, false, false), new King(Alliance.WHITE, enemyKing ^ 56, false, false),
                    new Pawn(Alliance.BLACK, pawn ^ 56, first));
            assertEquals(score, PawnRaceAnalyzer.score(reflected.blackPlayer()));
            if (score == 0) continue;
            positives++;
            Set<Integer> kingSquares = Set.of(enemyKing);
            if (!ownTurn) kingSquares = kingStep(kingSquares);
            assertFalse(kingSquares.contains(pawn));
            boolean doublePush = first && pawn / 8 == 6;
            while (pawn / 8 > 0) {
                pawn -= doublePush ? 16 : 8;
                doublePush = false;
                kingSquares = kingStep(kingSquares);
                assertFalse(kingSquares.contains(pawn), "Even a defender ignoring every obstruction must be too late");
            }
        }
        assertTrue(positives > 20);
    }

    private static Set<Integer> kingStep(Set<Integer> squares) {
        Set<Integer> result = new HashSet<>();
        for (int square : squares) for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
            int r = square / 8 + row, c = square % 8 + column;
            if (r >= 0 && r < 8 && c >= 0 && c < 8) result.add(8 * r + c);
        }
        return result;
    }

    @Test void turnChangesWhetherTheDefenderCanEnterTheSquare() {
        String placement = "8/8/8/5k2/P7/8/7K/8 ";
        assertEquals(PROMOTION_RACE_BONUS, PawnRaceAnalyzer.score(FenUtilities.createGameFromFEN(placement + "w - - 0 1").whitePlayer()));
        assertEquals(0, PawnRaceAnalyzer.score(FenUtilities.createGameFromFEN(placement + "b - - 0 1").whitePlayer()));
        String reflected = "8/7k/8/p7/5K2/8/8/8 ";
        assertEquals(PROMOTION_RACE_BONUS, PawnRaceAnalyzer.score(FenUtilities.createGameFromFEN(reflected + "b - - 0 1").blackPlayer()));
        assertEquals(0, PawnRaceAnalyzer.score(FenUtilities.createGameFromFEN(reflected + "w - - 0 1").blackPlayer()));
    }

    @Test void initialDoublePushIsCountedOnlyWhenAvailable() {
        var white = new King(Alliance.WHITE, square("h2"), false, false);
        var black = new King(Alliance.BLACK, square("g5"), false, false);
        assertEquals(PROMOTION_RACE_BONUS, PawnRaceAnalyzer.score(position(Alliance.WHITE, white, black,
                new Pawn(Alliance.WHITE, square("a2"), true)).whitePlayer()));
        assertEquals(0, PawnRaceAnalyzer.score(position(Alliance.WHITE, white, black,
                new Pawn(Alliance.WHITE, square("a2"), false)).whitePlayer()));
    }

    @Test void blockersPiecesAndAQueenThatCanBeCapturedImmediatelySuppressTheBonus() {
        for (String fen : new String[]{"7k/8/K7/8/P7/8/8/8 w - - 0 1",
                "5n1k/8/8/8/P7/8/7K/8 w - - 0 1",
                "8/8/8/4k3/P7/8/7K/8 w - - 0 1",
                "8/Pk6/8/8/8/8/7K/8 w - - 0 1", "7K/8/8/8/8/8/P7/1k6 b - - 0 1"}) {
            assertEquals(0, PawnRaceAnalyzer.score(FenUtilities.createGameFromFEN(fen).whitePlayer()), fen);
        }
    }

    @Test void fasterRivalPromotionsAndTiesAreNotCalledUnopposed() {
        var fastRival = FenUtilities.createGameFromFEN("7k/8/8/8/P7/7p/8/1K6 w - - 0 1");
        assertEquals(0, PawnRaceAnalyzer.score(fastRival.whitePlayer()));
        String placement = "7k/8/8/7p/P7/8/8/K7 ";
        for (String turn : new String[]{"w", "b"}) {
            Board board = FenUtilities.createGameFromFEN(placement + turn + " - - 0 1");
            assertEquals(PROMOTION_RACE_BONUS, PawnRaceAnalyzer.score(board.currentPlayer()));
            assertEquals(0, PawnRaceAnalyzer.score(board.currentPlayer().getOpponent()));
        }
    }

    @Test void rewardIsCappedOnceAndTerminalResultsStillOverrideIt() {
        var board = FenUtilities.createGameFromFEN("7k/8/8/8/PP6/8/7K/8 w - - 0 1");
        assertEquals(PROMOTION_RACE_BONUS, PawnRaceAnalyzer.score(board.whitePlayer()));
        var details = StandardBoardEvaluator.get().breakdown(board, 0);
        assertEquals(PROMOTION_RACE_BONUS, details.white().pawnRace());
        assertEquals(details.heuristicScore(), details.score());
        var draw = FenUtilities.createGameFromFEN("7k/8/8/8/P7/8/7K/8 w - - 150 80");
        assertEquals(0, StandardBoardEvaluator.get().evaluate(draw, 0));
    }
}
