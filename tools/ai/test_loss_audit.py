import tempfile
from pathlib import Path
import unittest
import chess
import chess.engine
from loss_audit import completed_losses, analyse_move, candidates


class LossAuditTests(unittest.TestCase):
    def test_every_completed_loss_is_selected_once_including_casual(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            text = '[White "ScorpionChessBOT"]\n[Black "Other"]\n[GameId "one"]\n[Result "0-1"]\n\n1. e4 e5 0-1\n'
            (root / 'a.pgn').write_text(text)
            (root / 'b.pgn').write_text(text + '\n' + text.replace('one', 'two').replace('0-1', '*'))
            games = completed_losses([root], 'ScorpionChessBOT')
            self.assertEqual(['one'], [identity for identity, _, _ in games])

    def test_same_history_root_is_used_and_mate_never_becomes_cp(self):
        class Reference:
            def configure(self, options):
                self.options = options

            def analyse(self, board, limit, root_moves=None):
                self.history = len(board.move_stack)
                value = chess.engine.Mate(-2) if root_moves else chess.engine.Cp(0)
                return dict(score=chess.engine.PovScore(value, board.turn), pv=[], nodes=limit.nodes)
        engine = Reference()
        board = chess.Board(); board.push_uci('e2e4')
        row = analyse_move(engine, board, chess.Move.from_uci('e7e5'), 1000)
        self.assertEqual(1, engine.history)
        self.assertIsNone(row['cp_loss'])
        self.assertEqual(-2, row['played']['mate'])
        self.assertEqual({'Clear Hash': None}, engine.options)

    def test_earliest_substantial_error_is_retained(self):
        rows = [dict(ply=i, screen=dict(best=dict(cp=0, mate=None), played=dict(cp=-loss, mate=None), cp_loss=loss))
                for i, loss in enumerate([150, 900, 800, 700])]
        chosen = candidates(rows, 3)
        self.assertEqual(3, len(chosen))
        self.assertIn(rows[0], chosen)
        self.assertIn(rows[1], chosen)
