import unittest
import chess
import chess.engine
from clock_audit import exact, positions


class ClockAuditTests(unittest.TestCase):
    def test_partial_bounds_cannot_replace_a_completed_exact_reference(self):
        class Analysis:
            def __enter__(self):
                return iter([
                    {'depth': 3, 'score': chess.engine.PovScore(chess.engine.Cp(40), chess.WHITE)},
                    {'depth': 4, 'score': chess.engine.PovScore(chess.engine.Cp(400), chess.WHITE), 'lowerbound': True},
                    {'depth': 5}])
            def __exit__(self, *args): pass
        class Engine:
            def analysis(self, *args, **kwargs): return Analysis()
        self.assertEqual(40, exact(Engine(), chess.Board(), 1000)['cp'])
        self.assertEqual(3, exact(Engine(), chess.Board(), 1000)['depth'])

    def test_incoming_clock_uses_previous_own_move_not_opponents_or_post_move_clock(self):
        game = dict(id='fresh', players={'white': {'user': {'id': 'bot'}}, 'black': {}},
                    pgn='[Result "*"]\n\n1. e4 e5 2. Nf3 Nc6 *', clock={'initial': 300, 'increment': 3},
                    clocks=[25000, 29000, 22000, 28000, 999])
        rows = list(positions([game], 'bot'))
        self.assertEqual(300000, rows[0][0]['incoming_ms'])
        self.assertEqual(250000, rows[1][0]['incoming_ms'])
        self.assertEqual(['e2e4', 'e7e5'], rows[1][0]['history'])
        self.assertEqual(2, len(rows), 'Extra clock records are not played moves')
