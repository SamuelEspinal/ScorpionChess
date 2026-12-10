import unittest
import asyncio
from unittest.mock import patch
import chess
import chess.engine
import chess.pgn
import io
from match import TelemetryProtocol, clock_limit, play_game, played_outcome, score_result, statistics


class MatchTests(unittest.TestCase):
    specs = [{'name': 'Candidate'}, {'name': 'Reference'}]
    settings = dict(initial_seconds=30, increment_seconds=.1, max_plies=2)

    def test_bridge_reserve_only_reduces_active_clock_and_preserves_raw_default(self):
        for side in [0, 1]:
            limit = clock_limit([30, 20], side, dict(self.settings, move_overhead_seconds=2), .25)
            self.assertEqual([27.75, 20] if side == 0 else [30, 17.75], [limit.white_clock, limit.black_clock])
            self.assertEqual(.1, limit.white_inc)
            self.assertIsNone(limit.time)
            self.assertIsNone(limit.nodes)
        raw = clock_limit([30, 20], 0, self.settings, .25)
        self.assertEqual([30, 20], [raw.white_clock, raw.black_clock])
        low = clock_limit([.2, 20], 0, dict(self.settings, move_overhead_seconds=2))
        self.assertEqual(.001, low.white_clock)
        for overhead in [-1, float('nan'), float('inf')]:
            with self.assertRaises(ValueError):
                clock_limit([30, 20], 0, dict(self.settings, move_overhead_seconds=overhead))

    def test_reserved_clock_reports_setup_but_full_wall_time_is_still_charged(self):
        seen = []
        class Legal:
            def play(self, board, limit, **kwargs):
                seen.append(limit)
                return chess.engine.PlayResult(next(iter(board.legal_moves)), None)
        with patch('match.time.monotonic', side_effect=[0, .25, 3]):
            _, row = play_game([Legal(), Legal()], self.specs, dict(name='start'), True,
                              dict(self.settings, max_plies=1, move_overhead_seconds=2), 0, 1)
        self.assertEqual(27.75, seen[0].white_clock)
        self.assertEqual(30, seen[0].black_clock)
        self.assertEqual(27.1, row['moves'][0]['clock_seconds'])
        self.assertEqual(30, row['moves'][0]['clock_seconds_before'])
        self.assertEqual(.25, row['moves'][0]['setup_seconds'])

    def test_all_iteration_strings_are_kept_instead_of_only_the_last(self):
        async def create():
            return TelemetryProtocol()
        protocol = asyncio.run(create())
        with patch.object(chess.engine.UciProtocol, 'line_received'):
            for line in ['info depth 2 nodes 50', 'info string timing abandoned_ns=12',
                         'info string iteration depth=2 completed=true', 'info string search stop=TIME_LIMIT']:
                protocol.line_received(line)
        self.assertEqual(['root_info depth 2 nodes 50', 'timing abandoned_ns=12', 'iteration depth=2 completed=true',
                          'search stop=TIME_LIMIT'], protocol.search_strings)
        class Legal:
            def play(self, board, limit, **kwargs):
                protocol.line_received('info string iteration depth=1 completed=false')
                return chess.engine.PlayResult(next(iter(board.legal_moves)), None)
        engine = Legal()
        engine.protocol = protocol
        _, row = play_game([engine, engine], self.specs, dict(name='start'), True, self.settings, 0, 1)
        self.assertEqual([['iteration depth=1 completed=false']] * 2, [move['strings'] for move in row['moves']])

    def test_optional_intended_move_repetition_does_not_end_a_game_early(self):
        moves = ['g1f3', 'g8f6', 'f3g1', 'f6g8', 'g1f3', 'g8f6', 'f3g1']
        board = chess.Board()
        for move in moves:
            board.push_uci(move)
        self.assertTrue(board.can_claim_threefold_repetition())
        self.assertFalse(board.is_repetition(3))
        self.assertIsNone(played_outcome(board))
        board.push_uci('f6g8')
        self.assertEqual(chess.Termination.THREEFOLD_REPETITION, played_outcome(board).termination)
        class Declines:
            def play(self, *args, **kwargs):
                return chess.engine.PlayResult(chess.Move.from_uci('e7e5'), None)
        game, row = play_game([Declines(), Declines()], self.specs, dict(name='decline', moves=moves),
                             True, dict(self.settings, max_plies=1), 0, 1)
        self.assertEqual('*', row['result'])
        self.assertEqual(1, len(row['moves']))

    def test_fifty_move_claim_must_have_occurred_and_mate_takes_priority(self):
        board = chess.Board('6k1/8/8/8/8/8/P7/6KR w - - 99 51')
        self.assertTrue(board.can_claim_fifty_moves())
        self.assertIsNone(played_outcome(board))
        board.push_uci('a2a3')
        self.assertIsNone(played_outcome(board))
        board = chess.Board('6k1/8/8/8/8/8/P7/6KR w - - 100 51')
        self.assertEqual(chess.Termination.FIFTY_MOVES, played_outcome(board).termination)
        mate = chess.Board('k7/1Q6/2K5/8/8/8/8/8 b - - 100 51')
        self.assertEqual(chess.Termination.CHECKMATE, played_outcome(mate).termination)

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
        self.assertEqual('Candidate', row['failed_attempt']['engine'])
        self.assertEqual(-1, row['failed_attempt']['clock_seconds'])
        self.assertEqual([], row['moves'])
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
