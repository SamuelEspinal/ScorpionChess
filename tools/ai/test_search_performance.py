import unittest
import chess
import chess.engine
from verify_search_performance import exact_reference_score


class ExactReferenceTests(unittest.TestCase):
    def test_bounds_and_missing_depth_cannot_replace_exact_reference(self):
        score = chess.engine.PovScore(chess.engine.Cp(42), chess.WHITE)
        for update in [dict(score=score), dict(score=score, depth=8, lowerbound=True), dict(score=score, depth=9, upperbound=True)]:
            self.assertIsNone(exact_reference_score(update, chess.WHITE))
        self.assertEqual(dict(depth=7, cp=-42, mate=None), exact_reference_score(dict(score=score, depth=7), chess.BLACK))

    def test_mates_stay_separate_from_centipawn_scores(self):
        score = chess.engine.PovScore(chess.engine.Mate(3), chess.WHITE)
        self.assertEqual(dict(depth=12, cp=None, mate=-3), exact_reference_score(dict(score=score, depth=12), chess.BLACK))
