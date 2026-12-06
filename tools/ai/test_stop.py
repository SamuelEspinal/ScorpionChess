from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import Mock, patch
from stop_bridge import main


class StopTests(unittest.TestCase):
    def test_repeated_request_never_sends_a_second_interrupt(self):
        kernel = Mock()
        with tempfile.TemporaryDirectory() as directory:
            marker = Path(directory) / 'stop.json'
            arguments = ['stop_bridge.py', '--pid', '123', '--marker', str(marker)]
            with patch.object(sys, 'argv', arguments), patch('ctypes.WinDLL', return_value=kernel, create=True):
                main()
                main()
            kernel.GenerateConsoleCtrlEvent.assert_called_once_with(0, 0)
            kernel.SetConsoleCtrlHandler.assert_called_once_with(None, True)
            self.assertTrue(marker.exists())

    def test_failed_console_attach_does_not_signal_or_mark_success(self):
        kernel = Mock()
        kernel.AttachConsole.return_value = 0
        with tempfile.TemporaryDirectory() as directory:
            marker = Path(directory) / 'stop.json'
            with patch.object(sys, 'argv', ['stop_bridge.py', '--pid', '123', '--marker', str(marker)]), \
                    patch('ctypes.WinDLL', return_value=kernel, create=True), \
                    patch('ctypes.get_last_error', return_value=5, create=True), \
                    patch('ctypes.WinError', return_value=OSError('attach failed'), create=True):
                with self.assertRaises(OSError):
                    main()
            kernel.GenerateConsoleCtrlEvent.assert_not_called()
            self.assertFalse(marker.exists())


if __name__ == '__main__':
    unittest.main()
