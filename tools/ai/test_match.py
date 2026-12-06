import unittest
from unittest.mock import patch
import chess
import chess.engine
import chess.pgn
import io
from match import play_game, score_result, statistics


class MatchTests(unittest.TestCase):
    specs = [{'name': 'Candidate'}, {'name': 'Reference'}]
    settings = dict(initial_seconds=30, increment_seconds=.1, max_plies=2)

    def test_score_perspective_and_unfinished_exclusion(self):
        self.assertEqual(1, score_result('0-1', False))
        self.assertEqual(0, score_result('0-1', True))
        rows = [dict(pair=0, score=1), dict(pair=0, score=0), dict(pair=1, score=None)]
        report = statistics(rows)
        self.assertEqual(.5, report['score_fraction'])
        self.assertEqual(1, report['complete_pairs'])
        self.assertEqual(1, report['unfinished_games'])
        self.assertIsNone(report['relative_elo'], 'One pair is insufficient for a rating estimate')
        self.assertIsNone(report['paired_bootstrap_95_score_interval'])

    def test_clock_forfeit_and_maximum_plies_are_distinct(self):
        class Legal:
            def play(self, board, limit, **kwargs):
                return chess.engine.PlayResult(next(iter(board.legal_moves)), None)
        opening = dict(name='start')
        with patch('match.time.monotonic', side_effect=[0, 31]):
            game, row = play_game([Legal(), Legal()], self.specs, opening, True, self.settings, 0, 1)
        self.assertEqual('0-1', row['result'])
        self.assertEqual('time forfeit', game.headers['Termination'])
        game, row = play_game([Legal(), Legal()], self.specs, opening, True, self.settings, 0, 2)
        self.assertEqual('*', row['result'])
        self.assertIsNone(row['score'])
        self.assertEqual(2, len(row['moves']))

    def test_engine_failure_and_terminal_fixture(self):
        class Failed:
            def play(self, *args, **kwargs):
                raise chess.engine.EngineTerminatedError('fixture')
        _, row = play_game([Failed(), Failed()], self.specs, dict(name='start'), False, self.settings, 0, 1)
        self.assertEqual(1, row['score'], 'Reference is White and forfeits')
        _, row = play_game([Failed(), Failed()], self.specs,
            dict(name='mate', fen='k7/1Q6/2K5/8/8/8/8/8 b - - 0 1'), False, self.settings, 0, 2)
        self.assertEqual('1-0', row['result'])
        self.assertEqual('checkmate', row['termination'])

    def test_paired_interval_and_unbounded_elo_are_explicit(self):
        report = statistics([dict(pair=pair, score=1) for pair in range(3) for _ in range(2)])
        self.assertEqual([1, 1], report['paired_bootstrap_95_score_interval'])
        self.assertIsNone(report['relative_elo'])
        self.assertEqual([None, None], report['paired_bootstrap_95_elo_interval'])

    def test_opening_prefix_is_preserved_before_generated_moves(self):
        class Legal:
            def play(self, board, limit, **kwargs):
                return chess.engine.PlayResult(next(iter(board.legal_moves)), None)
        opening = dict(name='open', moves=['e2e4', 'e7e5', 'g1f3', 'b8c6'])
        game, row = play_game([Legal(), Legal()], self.specs, opening, True, self.settings, 0, 1)
        parsed = chess.pgn.read_game(io.StringIO(str(game)))
        self.assertFalse(parsed.errors)
        self.assertEqual(opening['moves'], [move.uci() for move in list(parsed.mainline_moves())[:4]])
        self.assertEqual(6, len(list(parsed.mainline_moves())))

    def test_unmatched_completed_game_does_not_bias_the_paired_estimate(self):
        rows = [dict(pair=0, score=1), dict(pair=0, score=None), dict(pair=1, score=.5), dict(pair=1, score=.5)]
        report = statistics(rows)
        self.assertEqual(.5, report['score_fraction'])
        self.assertEqual(2 / 3, report['raw_completed_score_fraction'])
        self.assertEqual(1, report['unpaired_completed_games'])
        self.assertIsNone(report['relative_elo'])


if __name__ == '__main__':
    unittest.main()
