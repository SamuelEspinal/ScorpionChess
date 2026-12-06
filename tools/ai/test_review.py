import unittest
import chess
import chess.engine
from review import review_move


class ReviewTests(unittest.TestCase):
    def test_reference_scores_are_compared_from_the_moving_bots_perspective(self):
        class Reference:
            def analyse(self, board, limit):
                cp = 100 if board.turn else 20
                return {'score': chess.engine.PovScore(chess.engine.Cp(cp), chess.WHITE), 'depth': 4}
        row = review_move(Reference(), chess.Board(), chess.Move.from_uci('e2e4'), chess.engine.Limit(depth=1))
        self.assertEqual(80, row['estimated_cp_loss'])
        board = chess.Board(); board.push_uci('e2e4')
        row = review_move(Reference(), board, chess.Move.from_uci('e7e5'), chess.engine.Limit(depth=1))
        self.assertEqual(80, row['estimated_cp_loss'])

    def test_mate_scores_never_become_centipawn_losses(self):
        class Mate:
            def analyse(self, board, limit):
                return {'score': chess.engine.PovScore(chess.engine.Mate(2), chess.WHITE)}
        row = review_move(Mate(), chess.Board(), chess.Move.from_uci('e2e4'), chess.engine.Limit(depth=1))
        self.assertIsNone(row['estimated_cp_loss'])
        self.assertEqual(2, row['before_mate'])

    def test_unfinished_reference_iteration_stays_unscored(self):
        class Unscored:
            def analyse(self, board, limit):
                return {'depth': 0}
        row = review_move(Unscored(), chess.Board(), chess.Move.from_uci('e2e4'), chess.engine.Limit(time=.001))
        self.assertTrue(row['unscored'])
        self.assertIsNone(row['before_cp'])
        self.assertIsNone(row['estimated_cp_loss'])


if __name__ == '__main__':
    unittest.main()
