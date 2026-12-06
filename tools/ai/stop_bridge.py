"""Send one console Ctrl+C to a bridge PID verified by stop_lichess.ps1."""
import argparse
import ctypes
from datetime import datetime, timezone
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pid', type=int, required=True)
    parser.add_argument('--marker', type=Path, required=True)
    args = parser.parse_args()
    if args.pid <= 0:
        parser.error('Positive verified bridge PID required')
    if args.marker.exists():
        print('Graceful shutdown already requested; waiting for current games to finish.')
        return
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    kernel.FreeConsole()
    if not kernel.AttachConsole(args.pid):
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        if not kernel.SetConsoleCtrlHandler(None, True):
            raise ctypes.WinError(ctypes.get_last_error())
        if not kernel.GenerateConsoleCtrlEvent(0, 0):
            raise ctypes.WinError(ctypes.get_last_error())
        kernel.Sleep(500)
    finally:
        kernel.FreeConsole()
    args.marker.write_text(json.dumps(dict(pid=args.pid, requested=datetime.now(timezone.utc).isoformat())), encoding='utf-8')


if __name__ == '__main__':
    main()
