"""Fresh full-history clock replays, including bridge-floor and five-second depth goals."""
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import time
import chess
import chess.engine
from clock_audit import exact
from match import TelemetryProtocol
from bridge_clock import adjusted_seconds


def system_ticks():
    if os.name != 'nt':
        return None
    values = [ctypes.c_ulonglong() for _ in range(3)]
    if not ctypes.windll.kernel32.GetSystemTimes(*(ctypes.byref(v) for v in values)):
        raise ctypes.WinError()
    idle, kernel, user = [v.value for v in values]
    return idle, kernel + user


def cpu_percent(before, after):
    if before is None or after is None or after[1] <= before[1]:
        return None
    return 100 * (1 - (after[0] - before[0]) / (after[1] - before[1]))


def wait_idle():
    deadline, consecutive = time.monotonic() + 180, 0
    while consecutive < 2:
        before = system_ticks(); time.sleep(1); load = cpu_percent(before, system_ticks())
        consecutive = consecutive + 1 if load is None or load <= 15 else 0
        if time.monotonic() >= deadline:
            raise RuntimeError('No idle window; timing data preserved for a later resume')


def process_ticks(pid):
    if os.name != 'nt': return None
    from ctypes import wintypes
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    kernel.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
    kernel.OpenProcess.restype = wintypes.HANDLE
    kernel.GetProcessTimes.argtypes = [wintypes.HANDLE] + [ctypes.POINTER(ctypes.c_ulonglong)] * 4
    kernel.CloseHandle.argtypes = [wintypes.HANDLE]
    handle = kernel.OpenProcess(0x1000, False, pid)
    if not handle: raise ctypes.WinError(ctypes.get_last_error())
    try:
        values = [ctypes.c_ulonglong() for _ in range(4)]
        if not kernel.GetProcessTimes(handle, *(ctypes.byref(v) for v in values)):
            raise ctypes.WinError(ctypes.get_last_error())
        return values[2].value + values[3].value
    finally: kernel.CloseHandle(handle)


def board_for(case):
    board = chess.Board(case['root_fen'])
    for move in case['history']:
        board.push_uci(move)
    if board.fen() != case['fen']:
        raise ValueError('Full-history fixture mismatch')
    return board


def fields(line):
    return dict(token.split('=', 1) for token in line.split() if '=' in token)


def metrics(strings):
    timing, stop, iterations = {}, {}, {}
    for line in strings:
        if line.startswith('timing '): timing = fields(line)
        elif line.startswith('search '): stop = fields(line)
        elif line.startswith('iteration '):
            row = fields(line); iterations[(row['depth'], row['completed'])] = row
    return dict(timing=timing, stop=stop, iterations=list(iterations.values()))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fixtures', type=Path, required=True)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--baseline', type=Path, required=True)
    parser.add_argument('--reference', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--stage', choices=['clock', 'normal', 'goal', 'fixed', 'book', 'boundary'], required=True)
    parser.add_argument('--live-jvm', action='store_true', help='Use the deployed JVM options instead of the fixed-heap comparison profile')
    parser.add_argument('--safe-tt', action=argparse.BooleanOptionalAction, default=None)
    parser.add_argument('--retain-tt', action=argparse.BooleanOptionalAction, default=None)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    cases = json.loads(args.fixtures.read_text())
    java = str(Path(os.environ['JAVA_HOME']) / 'bin/java.exe')
    identity = dict(stage=args.stage, files={str(p): hashlib.sha256(p.read_bytes()).hexdigest()
                    for p in (args.fixtures, args.jar, args.baseline, args.reference)},
                    java=java, jvm=['-Xmx512m', '-XX:ActiveProcessorCount=2', '-Djava.awt.headless=true'],
                    book=args.stage == 'book', lmr=True, null=False, quiet_checks=False, threat=True, guarded=False,
                    bridge_reserve_ms=2000, goal_depth=10, goal_seconds=5, reference_nodes=1000000)
    if args.safe_tt is not None: identity['requested_safe_tt'] = args.safe_tt
    if args.retain_tt is not None: identity['requested_retain_tt'] = args.retain_tt
    if args.stage == 'boundary': identity['reserve_fraction'] = .2
    if args.stage == 'book': identity['book_variety'] = False
    if args.live_jvm: identity['jvm'] = ['-Djava.awt.headless=true']
    manifest = args.output / 'manifest.json'
    if manifest.exists() and json.loads(manifest.read_text()) != identity:
        raise ValueError('Benchmark resume identity mismatch')
    manifest.write_text(json.dumps(identity, indent=2))
    path = args.output / 'searches.jsonl'
    rows = [json.loads(s) for s in path.read_text().splitlines()] if path.exists() else []
    seen = {(r['label'], r['mode'], r['raw_ms'], r['increment_ms']) for r in rows}
    modes = [('object-current', args.jar, False, False), ('object-adaptive', args.jar, False, True)] if args.stage in ('clock', 'normal') else [
        ('archive-1.16', args.baseline, False, False), ('candidate-object', args.jar, False, False), ('candidate-bitboard', args.jar, True, False)]
    if args.stage == 'book':
        modes = [('candidate-book', args.jar, False, False)]
        for case in cases:
            case['history'] = case['history'][:4]
            cursor = chess.Board(case['root_fen'])
            for move in case['history']: cursor.push_uci(move)
            case['fen'] = cursor.fen()
    if args.stage == 'boundary': modes = [('reserve-current', args.jar, False, False), ('reserve-tapered', args.jar, False, False)]
    with path.open('a', encoding='utf-8') as output:
        for index, case in enumerate(cases):
            board = board_for(case)
            # Reverse arm order on alternate positions; fresh engines and identical warmup per case.
            for mode, jar, bitboard, adaptive in (modes if index % 2 == 0 else list(reversed(modes))):
                command = [java] + identity['jvm'] + ['-jar', str(jar.resolve()), '--uci']
                with chess.engine.SimpleEngine.popen(TelemetryProtocol, command, timeout=120) as engine:
                    options = {'OwnBook': args.stage == 'book', 'UseLMR': True, 'UseNullMove': False, 'UseQuietChecks': False,
                               'UseThreatQuiescence': True, 'UseGuardedClock': False}
                    if args.stage == 'book': options['BookVariety'] = False
                    if 'UseBitboards' in engine.options: options['UseBitboards'] = bitboard
                    if 'UseAdaptiveClock' in engine.options: options['UseAdaptiveClock'] = adaptive
                    if args.safe_tt is not None and 'UseSafeTT' in engine.options: options['UseSafeTT'] = args.safe_tt
                    if args.retain_tt is not None and 'RetainTT' in engine.options: options['RetainTT'] = args.retain_tt
                    engine.configure(options)
                    warm_started = time.perf_counter()
                    engine.play(chess.Board(), chess.engine.Limit(nodes=2000), game=object())
                    warm_seconds = time.perf_counter() - warm_started
                    clocked = args.stage in ('clock', 'normal', 'boundary')
                    requests = [(raw, inc) for raw in (5000, 3000, 2000, 1000) for inc in (3000, 0)] if clocked else [(None, None)]
                    if args.stage == 'normal': requests = [(300000, 3000), (30000, 3000)]
                    for raw, increment in requests:
                        key = case['label'], mode, raw, increment
                        if key in seen: continue
                        if (args.stage in ('clock', 'boundary') and raw == 5000 and increment == 3000) or args.stage in ('goal', 'normal'): wait_idle()
                        adjusted = adjusted_seconds(raw / 1000, 2, reserve_fraction=.2 if mode == 'reserve-tapered' else None) * 1000 if clocked else None
                        limit = chess.engine.Limit(white_clock=adjusted / 1000, black_clock=adjusted / 1000,
                                                  white_inc=increment / 1000, black_inc=increment / 1000) if clocked else None
                        if args.stage == 'goal': limit = chess.engine.Limit(time=5)
                        if args.stage == 'fixed': limit = chess.engine.Limit(nodes=25000)
                        if args.stage == 'book': limit = chess.engine.Limit(time=.05)
                        engine.protocol.search_strings.clear()
                        before = system_ticks(); cpu_before = process_ticks(engine.transport.get_pid()); started = time.perf_counter()
                        result = engine.play(board, limit, game=object(), info=chess.engine.INFO_ALL)
                        elapsed = time.perf_counter() - started; cpu_after = process_ticks(engine.transport.get_pid()); after = system_ticks()
                        assert result.move in board.legal_moves
                        cursor = board.copy(stack=True)
                        for move in result.info.get('pv', []):
                            assert move in cursor.legal_moves
                            cursor.push(move)
                        details = metrics(engine.protocol.search_strings)
                        if details['iterations']:
                            assert sum(int(i['nodes']) for i in details['iterations']) == result.info['nodes']
                        score = result.info.get('score'); score = score.pov(board.turn) if score else None
                        row = dict(label=case['label'], split=case['split'], phase=case['phase'], mode=mode,
                                   raw_ms=raw, adjusted_ms=adjusted, increment_ms=increment, move=result.move.uci(),
                                   depth=result.info.get('depth'), nodes=result.info.get('nodes'), cp=score.score() if score else None,
                                   mate=score.mate() if score else None, pv=[m.uci() for m in result.info.get('pv', [])],
                                   wall_seconds=elapsed, reported_seconds=result.info.get('time'),
                                   warmup_wall_seconds=warm_seconds,
                                   strings=list(engine.protocol.search_strings),
                                   system_cpu_percent=cpu_percent(before, after) if elapsed >= .5 else None, **details)
                        row['external_cpu_percent'] = max(0, cpu_percent(before, after) - 100 * (cpu_after - cpu_before) / (after[1] - before[1])) if before and elapsed >= .5 and after[1] > before[1] else None
                        if args.safe_tt is not None: row['safe_tt'] = options.get('UseSafeTT', False)
                        if args.retain_tt is not None: row['retain_tt'] = options.get('RetainTT', False)
                        output.write(json.dumps(row) + '\n'); output.flush(); rows.append(row); seen.add(key)
            print('Finished', args.stage, case['label'], flush=True)
    scored_path = args.output / 'changed-reference.json'
    scored = json.loads(scored_path.read_text()) if scored_path.exists() else []
    scored_keys = {(r['label'], r['move']) for r in scored}
    with chess.engine.SimpleEngine.popen_uci(str(args.reference.resolve()), timeout=120) as reference:
        reference.configure({'Threads': 1, 'Hash': 32})
        for case in cases:
            selected = [r for r in rows if r['label'] == case['label']]
            for raw, inc in {(r['raw_ms'], r['increment_ms']) for r in selected}:
                group = [r for r in selected if r['raw_ms'] == raw and r['increment_ms'] == inc]
                if len({r['move'] for r in group}) < 2: continue
                for row in group:
                    key = row['label'], row['move']
                    if key in scored_keys: continue
                    scored.append(dict(label=row['label'], move=row['move'], score=exact(reference, board_for(case), 1000000, chess.Move.from_uci(row['move']))))
                    scored_keys.add(key); scored_path.write_text(json.dumps(scored, indent=2))
    print('Complete', args.stage, len(rows), 'searches', flush=True)


if __name__ == '__main__':
    main()
