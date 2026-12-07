package engine.ai.search;

import engine.player.MoveTransition;
import engine.board.Board;
import engine.board.Move;
import engine.pieces.Piece;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import pgn.FenUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static testsupport.ChessFixtures.*;

class TestNodeTransitions {
    private static final String TACTICAL = "3r2k1/8/8/3p4/8/8/8/3Q2K1 w - - 0 1";

    private static MoveTransition validate(Move move) { return move.getBoard().currentPlayer().makeMove(move); }

    @Test void seeAndSearchShareTheExactInitialChildButNotRecaptureTransitions() {
        Board board = FenUtilities.createGameFromFEN(TACTICAL);
        Move capture = move(board, "d1d5");
        List<MoveTransition> validated = new ArrayList<>();
        NodeTransitions transitions = new NodeTransitions(board, candidate -> {
            MoveTransition transition = validate(candidate);
            validated.add(transition);
            return transition;
        }, true);
        assertEquals(-800, StaticExchangeEvaluator.estimate(capture, () -> {}, transitions));
        assertEquals(1, validated.size());
        assertSame(validated.get(0), transitions.apply(capture));
        assertSame(validated.get(0).getToBoard(), transitions.apply(capture).getToBoard());
        assertEquals(1, validated.size());
        Move recapture = move(validated.get(0).getToBoard(), "d8d5");
        MoveTransition firstReply = transitions.apply(recapture);
        assertNotSame(firstReply, transitions.apply(recapture));
        assertEquals(3, validated.size());
    }

    @Test void equalMoveObjectsAndEquivalentBoardsCannotHitAnotherEntry() {
        Board board = FenUtilities.createGameFromFEN(TACTICAL), other = FenUtilities.createGameFromFEN(TACTICAL);
        Move capture = move(board, "d1d5");
        Move duplicate = new Move.MajorAttackMove(board, capture.getMovedPiece(),
                capture.getDestinationCoordinate(), capture.getAttackedPiece());
        assertEquals(capture, duplicate);
        NodeTransitions transitions = new NodeTransitions(board, TestNodeTransitions::validate, true);
        MoveTransition first = transitions.apply(capture);
        assertNotSame(first, transitions.apply(duplicate));
        MoveTransition foreign = transitions.apply(move(other, "d1d5"));
        assertSame(other, foreign.getFromBoard());
        assertNotSame(first.getToBoard(), foreign.getToBoard());
        assertSame(first, transitions.apply(capture));
    }

    @Test void rejectedEnPassantRemainsRejectedWithoutRebuilding() {
        Board board = FenUtilities.createGameFromFEN("k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 2");
        Move capture = move(board, "e5d6");
        AtomicInteger calls = new AtomicInteger();
        NodeTransitions transitions = new NodeTransitions(board, candidate -> {
            calls.incrementAndGet();
            return validate(candidate);
        }, true);
        assertNull(StaticExchangeEvaluator.estimate(capture, () -> {}, transitions));
        assertFalse(transitions.apply(capture).getMoveStatus().isDone());
        assertEquals(1, calls.get());
    }

    @Test void legalEnPassantRetainsTheCorrectChildSnapshot() {
        Board board = FenUtilities.createGameFromFEN("3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2");
        Move capture = move(board, "e5d6");
        NodeTransitions transitions = new NodeTransitions(board, TestNodeTransitions::validate, true);
        assertEquals(0, StaticExchangeEvaluator.estimate(capture, () -> {}, transitions));
        MoveTransition first = transitions.apply(capture);
        assertTrue(first.getMoveStatus().isDone());
        assertNull(first.getToBoard().getPiece(square("d5")));
        assertEquals(Piece.PieceType.PAWN, first.getToBoard().getPiece(square("d6")).getPieceType());
        assertSame(first, transitions.apply(capture));
    }

    @TestFactory Stream<DynamicTest> promotionsKeepSeparateIdentityAndPieceType() {
        return Stream.of(false, true).map(capture -> DynamicTest.dynamicTest("capture=" + capture, () -> {
            Board board = FenUtilities.createGameFromFEN(capture ? "1r5k/P7/8/8/8/8/8/7K w - - 0 1"
                    : "7k/P7/8/8/8/8/8/7K w - - 0 1");
            NodeTransitions transitions = new NodeTransitions(board, TestNodeTransitions::validate, true);
            List<Board> children = new ArrayList<>();
            for (Piece.PieceType type : new Piece.PieceType[]{Piece.PieceType.QUEEN, Piece.PieceType.ROOK,
                    Piece.PieceType.BISHOP, Piece.PieceType.KNIGHT}) {
                Move promotion = Move.MoveFactory.createMove(board, square("a7"), square(capture ? "b8" : "a8"), type);
                assertNotNull(StaticExchangeEvaluator.estimate(promotion, () -> {}, transitions));
                MoveTransition transition = transitions.apply(promotion);
                assertTrue(transition.getMoveStatus().isDone());
                assertEquals(type, transition.getToBoard().getPiece(promotion.getDestinationCoordinate()).getPieceType());
                assertTrue(children.stream().noneMatch(child -> child == transition.getToBoard()));
                children.add(transition.getToBoard());
                assertSame(transition, transitions.apply(promotion));
            }
        }));
    }

    @Test void quietDisabledAndFreshNodePathsDoNotReuseEarlierEntries() {
        Board board = FenUtilities.createGameFromFEN(TACTICAL);
        Move capture = move(board, "d1d5"), quiet = move(board, "g1h1");
        NodeTransitions transitions = new NodeTransitions(board, TestNodeTransitions::validate, true);
        assertNotSame(transitions.apply(quiet), transitions.apply(quiet));
        NodeTransitions disabled = new NodeTransitions(board, TestNodeTransitions::validate, false);
        assertNotSame(disabled.apply(capture), disabled.apply(capture));
        NodeTransitions fresh = new NodeTransitions(board, TestNodeTransitions::validate, true);
        assertNotSame(transitions.apply(capture), fresh.apply(capture));
    }

    @Test void cachedTransitionCannotBypassSeeCancellationCheckpoint() {
        Board board = FenUtilities.createGameFromFEN(TACTICAL);
        Move capture = move(board, "d1d5");
        NodeTransitions transitions = new NodeTransitions(board, TestNodeTransitions::validate, true);
        transitions.apply(capture);
        assertThrows(CancellationException.class, () -> StaticExchangeEvaluator.estimate(capture,
                () -> { throw new CancellationException(); }, transitions));
    }

    @Test void reusePreservesCompletedSearchAndReducesValidationCalls() {
        IterativeSearch engine = new IterativeSearch();
        SearchLimits limits = new SearchLimits(2, 100_000, 60_000);
        for (String fen : new String[]{FenUtilities.START_FEN, TACTICAL,
                "3q2k1/8/8/8/3P4/8/8/3R2K1 b - - 0 1",
                "3r3k/8/8/3pP3/8/8/8/7K w - d6 0 2",
                "1r5k/P7/8/8/8/8/8/7K w - - 0 1"}) {
            Board board = FenUtilities.createGameFromFEN(fen);
            var before = engine.profile(board, limits, true, false);
            var after = engine.profile(board, limits, true, true);
            assertEquals(2, after.result().completedDepth());
            assertEquals(before.result().completedDepth(), after.result().completedDepth());
            assertEquals(before.result().score(), after.result().score());
            assertEquals(before.result().move(), after.result().move());
            assertEquals(before.result().principalVariation(), after.result().principalVariation());
            assertEquals(before.result().nodes(), after.result().nodes());
            long beforeCalls = before.costs().get(SearchProfiler.Metric.MOVE_VALIDATION).calls();
            long afterCalls = after.costs().get(SearchProfiler.Metric.MOVE_VALIDATION).calls();
            // The opening's shallow horizon may contain no tactics after evaluation changes.
            assertTrue(beforeCalls >= afterCalls, fen);
            if (!fen.equals(FenUtilities.START_FEN)) assertTrue(beforeCalls > afterCalls, fen);
            var fresh = engine.profile(board, limits);
            assertEquals(after.costs().get(SearchProfiler.Metric.MOVE_VALIDATION).calls(),
                    fresh.costs().get(SearchProfiler.Metric.MOVE_VALIDATION).calls());
        }
    }

    @Test void nodeLimitsStillReturnOnlyCompletedIterations() {
        Board board = FenUtilities.createGameFromFEN(TACTICAL);
        IterativeSearch engine = new IterativeSearch(() -> 0);
        for (long budget : new long[]{1, 50, 500}) {
            SearchLimits limits = new SearchLimits(4, budget, 60_000);
            SearchResult before = engine.search(board, limits, true, false);
            SearchResult after = engine.search(board, limits, true, true);
            assertEquals(SearchResult.StopReason.NODE_LIMIT, after.stopReason());
            assertEquals(before.completedDepth(), after.completedDepth());
            assertEquals(before.score(), after.score());
            assertEquals(before.move(), after.move());
            assertEquals(before.principalVariation(), after.principalVariation());
            assertEquals(budget, after.nodes());
        }
    }
}
