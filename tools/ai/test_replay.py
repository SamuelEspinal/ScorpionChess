import tempfile
from pathlib import Path
import unittest
import chess
import chess.pgn
from replay import position


class ReplayTests(unittest.TestCase):
    def test_reconstructs_history_and_rejects_a_different_recorded_position(self):
        board = chess.Board()
        for move in ['g1f3', 'g8f6', 'f3g1', 'f6g8']:
            board.push_uci(move)
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'fixture.pgn').write_text(str(chess.pgn.Game.from_board(board)))
            case = dict(game='fixture', ply=4, fen=board.fen())
            restored = position(case, root)
            self.assertEqual(4, len(restored.move_stack))
            self.assertTrue(restored.is_repetition(2))
            case['fen'] = chess.STARTING_FEN
            with self.assertRaises(ValueError):
                position(case, root)

    def test_missing_or_ambiguous_source_cannot_silently_drop_history(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(ValueError):
                position(dict(game='missing', ply=0, fen=chess.STARTING_FEN), Path(directory))


if __name__ == '__main__':
    unittest.main()
