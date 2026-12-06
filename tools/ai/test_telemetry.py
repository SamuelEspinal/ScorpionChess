import tempfile
from pathlib import Path
import unittest
import chess
import chess.engine
import chess.pgn
from telemetry import record_move, summarize
from prepare_bridge import configure


class TelemetryTests(unittest.TestCase):
    def test_roundtrip_scores_clocks_and_bot_results(self):
        game = chess.pgn.Game()
        game.headers.update(White='Scorpion', Black='Other', Result='0-1', Termination='time forfeit')
        record_move(game, chess.Move.from_uci('e2e4'),
                    {'score': chess.engine.PovScore(chess.engine.Cp(12), chess.WHITE), 'depth': 3, 'nodes': 120}, .2, 299.8)
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / 'game.pgn'
            path.write_text(str(game), encoding='utf-8')
            report = summarize([path], 'Scorpion')
            self.assertEqual({'loss': 1}, report['results'])
            self.assertEqual(1, report['evaluated_plies'])
            self.assertEqual({'time forfeit': 1}, report['terminations'])
            self.assertEqual(0, report['score_fraction'])
            self.assertEqual(0, summarize([path], 'Absent')['games'])

    def test_live_configuration_does_not_copy_token_or_external_analysis(self):
        source = dict(token='must-not-survive', engine={'online_moves': {'cloud': {'enabled': True}}}, challenge={})
        config = configure(source, Path('/engine/test.jar'), Path('/java'), Path('/records'), True)
        self.assertEqual('', config['token'])
        self.assertFalse(config['engine']['online_moves']['cloud']['enabled'])
        self.assertFalse(config['engine']['ponder'])
        self.assertEqual(['casual', 'rated'], config['challenge']['modes'])
        self.assertFalse(config['challenge']['only_bot'])
        self.assertEqual('human', config['challenge']['preference'])
        self.assertTrue(config['matchmaking']['allow_matchmaking'])
        self.assertEqual([300], config['matchmaking']['challenge_initial_time'])
        self.assertFalse(config['engine']['uci_options']['UseNullMove'])
        self.assertFalse(config['engine']['uci_options']['UseLMR'])

    def test_explicit_search_experiments_can_be_configured_without_editing_secrets(self):
        config = configure(dict(engine={}, challenge={}), Path('/e/test.jar'), Path('/java'), Path('/records'),
                           rated=True, null_move=True, lmr=True)
        self.assertTrue(config['engine']['uci_options']['UseNullMove'])
        self.assertTrue(config['engine']['uci_options']['UseLMR'])


if __name__ == '__main__':
    unittest.main()
