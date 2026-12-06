import json
from pathlib import Path
import tempfile
import unittest
import sys
from unittest.mock import patch
from ratings import snapshot, save_snapshot, collect, main


class RatingTests(unittest.TestCase):
    def test_provisional_zero_game_baseline_and_build_are_preserved(self):
        user = dict(username='ScorpionChessBOT', count={'all': 0, 'rated': 0},
                    perfs={'blitz': dict(rating=1500, games=0, prov=True, rd=500)})
        row = snapshot(user, {'sha256': 'a' * 64, 'source_commit': 'abc', 'token': 'never-save'})
        self.assertNotIn('token', json.dumps(row))
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            save_snapshot(row, root)
            self.assertIn('1500?', (root / 'ratings.md').read_text(encoding='utf-8'))
            self.assertIn('abc', (root / 'ratings.csv').read_text())
            self.assertEqual(0, json.loads((root / 'ratings.jsonl').read_text())['counts']['rated'])

    def test_changed_manifest_is_rejected_before_network_access(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'manifest.json'
            path.write_text(json.dumps({'sha256': 'new'}))
            with patch('ratings.fetch_user') as fetch:
                with self.assertRaises(ValueError):
                    collect('ScorpionChessBOT', path, Path(directory), 'old')
                fetch.assert_not_called()

    def test_wrapper_collects_at_start_and_exit_without_changing_child_command(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            manifest = root / 'manifest.json'
            manifest.write_text(json.dumps({'sha256': 'abc', 'config_sha256': 'cfg'}))
            user = dict(username='ScorpionChessBOT', count={'rated': 0}, perfs={})
            arguments = ['ratings.py', '--username', 'ScorpionChessBOT', '--manifest', str(manifest),
                         '--output', str(root), '--run', sys.executable, '-c', 'pass']
            with patch('ratings.fetch_user', return_value=user), patch.object(sys, 'argv', arguments):
                with self.assertRaises(SystemExit) as result:
                    main()
                self.assertEqual(0, result.exception.code)
            self.assertEqual(2, len((root / 'ratings.jsonl').read_text().splitlines()))


if __name__ == '__main__':
    unittest.main()
