import math
import unittest
import chess
import chess.engine
from unittest.mock import patch
from bridge_clock import adjusted_seconds
from match import clock_limit, play_game, reserve_settings


class BridgeClockTests(unittest.TestCase):
    def test_paired_game_reserve_follows_engine_after_colours_swap(self):
        seen = []
        class Legal:
            def play(self, board, limit, **kwargs):
                seen.append(limit.white_clock)
                return chess.engine.PlayResult(next(iter(board.legal_moves)), None)
        settings = dict(initial_seconds=1, increment_seconds=3, max_plies=1, move_overhead_seconds=2)
        specs = [dict(name='tapered', clock_reserve=dict(overhead_clock_fraction=.2)), dict(name='current')]
        for candidate_white in (True, False):
            with patch('match.time.monotonic', side_effect=[0, .05, .1]):
                play_game([Legal(), Legal()], specs, dict(name='fresh'), candidate_white, settings, 0, 1)
        self.assertAlmostEqual(.75, seen[0])
        self.assertEqual(.001, seen[1])
        with self.assertRaises(ValueError): reserve_settings(settings, dict(clock_reserve=dict(increment_seconds=10)))

    def test_taper_preserves_search_time_without_borrowing_future_increment(self):
        self.assertAlmostEqual(.8, adjusted_seconds(1, 2, reserve_fraction=.2))
        self.assertAlmostEqual(1.6, adjusted_seconds(2, 2, reserve_fraction=.2))
        self.assertEqual(4, adjusted_seconds(5, 2, reserve_fraction=.2))
        self.assertEqual(28, adjusted_seconds(30, 2, reserve_fraction=.2))
        self.assertEqual(.001, adjusted_seconds(1, 2))
        self.assertEqual(.001, adjusted_seconds(.05, 2, reserve_fraction=.2))
        self.assertEqual(.001, adjusted_seconds(.1, 2, reserve_fraction=.2))
        self.assertAlmostEqual(.1, adjusted_seconds(.2, 2, reserve_fraction=.2))

    def test_setup_is_always_charged_in_full_and_exhaustion_keeps_protocol_floor(self):
        self.assertAlmostEqual(.3, adjusted_seconds(1, 2, .5, .2))
        self.assertEqual(.001, adjusted_seconds(1, 2, 1, .2))
        for bad in (-1, math.inf, math.nan):
            with self.assertRaises(ValueError): adjusted_seconds(bad, 2)
        for bad in (0, -1, 1.1, math.nan):
            with self.assertRaises(ValueError): adjusted_seconds(1, 2, reserve_fraction=bad)

    def test_match_uses_the_same_reserve_for_both_colours_and_only_active_clock(self):
        settings = dict(increment_seconds=3, move_overhead_seconds=2, overhead_clock_fraction=.2)
        white = clock_limit([1, 2], 0, settings, .1)
        black = clock_limit([1, 2], 1, settings, .1)
        self.assertAlmostEqual(.7, white.white_clock)
        self.assertEqual(2, white.black_clock)
        self.assertEqual(1, black.white_clock)
        self.assertAlmostEqual(1.5, black.black_clock)
