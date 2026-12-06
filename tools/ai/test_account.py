import io
import json
import unittest
from unittest.mock import patch
from verify_account import verify


class AccountTests(unittest.TestCase):
    def test_wrong_token_account_cannot_reach_the_upgrade_launcher(self):
        with patch.dict('os.environ', {'LICHESS_BOT_TOKEN': 'test-only'}), patch('urllib.request.urlopen',
                return_value=io.BytesIO(json.dumps({'username': 'PersonalAccount'}).encode())):
            with self.assertRaisesRegex(ValueError, 'different account'):
                verify('ScorpionChessBOT', True)

    def test_nonbot_requires_explicit_upgrade_intent_and_username_is_case_insensitive(self):
        def response(*args, **kwargs):
            return io.BytesIO(json.dumps({'username': 'ScorpionChessBOT'}).encode())
        with patch.dict('os.environ', {'LICHESS_BOT_TOKEN': 'test-only'}), patch('urllib.request.urlopen', side_effect=response):
            with self.assertRaisesRegex(ValueError, 'not BOT yet'):
                verify('ScorpionChessBOT')
            self.assertEqual(('ScorpionChessBOT', None), verify('scorpionchessbot', True))


if __name__ == '__main__':
    unittest.main()
