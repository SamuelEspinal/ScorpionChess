import tempfile
from pathlib import Path
import unittest
import chess
import chess.pgn
from replay import position


class ReplayTests(unittest.TestCase):
    def test_custom_root_ply_is_absolute_and_explicit_source_retains_history(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            game = chess.pgn.Game()
            board = chess.Board('7k/8/8/8/P7/8/7K/8 b - - 5 30')
            game.setup(board)
            move = chess.Move.from_uci('h8g8')
            game.add_variation(move)
            board.push(move)
            (root / 'numbered.pgn').write_text(str(game))
            case = dict(game='source', file='numbered.pgn', ply=board.ply(), fen=board.fen())
            restored = position(case, root)
            self.assertEqual(1, len(restored.move_stack))
            self.assertEqual(board.fen(), restored.fen())
            with self.assertRaises(ValueError):
                position(dict(case, ply=200), root)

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
