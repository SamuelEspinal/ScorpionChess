"""Sequential, frozen-JAR bitboard comparisons against the LMR-enabled immutable engine."""
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import statistics
import subprocess
import time


def cpu_sample(seconds=1):
    if os.name != 'nt':
        raise RuntimeError('This idle gate currently requires Windows GetSystemTimes')
    def counters():
        values = [ctypes.c_ulonglong() for _ in range(3)]
        if not ctypes.windll.kernel32.GetSystemTimes(*(ctypes.byref(v) for v in values)):
            raise ctypes.WinError()
        return [v.value for v in values]
    before = counters()
    time.sleep(seconds)
    after = counters()
    idle, kernel, user = [b - a for a, b in zip(before, after)]
    return 100 * (1 - idle / max(1, kernel + user))


def quiet_window(max_cpu, seconds):
    samples = []
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        samples.append(cpu_sample())
        if len(samples) >= 2 and max(samples[-2:]) <= max_cpu:
            return samples
    raise RuntimeError(f'No idle window: CPU samples {samples}')


def signature(row):
    return tuple(row[key] for key in ('move', 'score', 'depth', 'nodes', 'pv', 'stop', 'lmr_probes', 'lmr_researches'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', required=True)
    parser.add_argument('--candidate', required=True)
    parser.add_argument('--fixtures', action='append', required=True, help='JSON full-history positions; repeat to combine files')
    parser.add_argument('--output', required=True)
    parser.add_argument('--kind', choices=['nodes', 'depth', 'time'], default='nodes')
    parser.add_argument('--budget', type=int, default=25000, help='Nodes, completed depth, or milliseconds')
    parser.add_argument('--warmups', type=int, default=2)
    parser.add_argument('--repeats', type=int, default=3)
    parser.add_argument('--rounds', type=int, default=2)
    parser.add_argument('--max-cpu', type=float, default=15)
    parser.add_argument('--idle-wait', type=int, default=60)
    parser.add_argument('--affinity', type=lambda x: int(x, 0), default=1280)
    args = parser.parse_args()
    if min(args.budget, args.repeats, args.rounds, args.idle_wait) < 1 or args.warmups < 0:
        parser.error('Positive budgets/repeats/rounds/wait and nonnegative warmups required')
    output = Path(args.output).resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    if output.exists():
        raise FileExistsError('Keep previous evidence; choose another output')
    java = Path(os.environ['JAVA_HOME']) / 'bin/java.exe'
    probe = Path(__file__).with_name('BitboardBenchmark.java').resolve()
    classes = output.parent / ('probe-' + output.stem)
    classes.mkdir(exist_ok=False)
    jars = {key: Path(value).resolve() for key, value in [('baseline', args.baseline), ('candidate', args.candidate)]}
    subprocess.run([str(java.with_name('javac.exe')), '-cp', str(jars['baseline']), '-d', str(classes), str(probe)], check=True)
    cases = [case for path in args.fixtures for case in json.loads(Path(path).read_text())]
    if len({case['label'] for case in cases}) != len(cases):
        raise ValueError('Duplicate case labels')
    data = ''.join(case['label'] + '\t' + case['root_fen'] + '\t' + ' '.join(case['history']) + '\n' for case in cases)
    digest = lambda path: hashlib.sha256(Path(path).read_bytes()).hexdigest()
    report = dict(arguments=vars(args), hashes={key: digest(path) for key, path in jars.items()},
                  harness={str(path): digest(path) for path in [Path(__file__), probe]},
                  fixtures={str(path): digest(path) for path in args.fixtures}, cases=cases,
                  java=subprocess.check_output([str(java), '-version'], stderr=subprocess.STDOUT, text=True),
                  source_commit=subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(),
                  samples=[], batches=[], complete=False, deployed=False)
    def save():
        output.write_text(json.dumps(report, indent=2), encoding='utf-8')
    arms = [('archive', 'baseline', False), ('candidate-object', 'candidate', False), ('candidate-bitboard', 'candidate', True)]
    save()
    for round_ in range(args.rounds):
        # Reverse the complete arm order on alternate rounds.
        for arm, jar_key, native in (arms if round_ % 2 == 0 else arms[::-1]):
            quiet = quiet_window(args.max_cpu, args.idle_wait)
            command = [str(java), '-Xms512m', '-Xmx512m', '-XX:ActiveProcessorCount=2', '-Djava.awt.headless=true',
                       '-cp', str(classes) + os.pathsep + str(jars[jar_key]), 'BitboardBenchmark', str(native).lower(),
                       str(args.budget), str(args.warmups), str(args.repeats), args.kind]
            process = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, encoding='utf-8')
            # Driver waits for stdin before warmup, so affinity is set before measured work.
            kernel = ctypes.WinDLL('kernel32', use_last_error=True)
            kernel.SetProcessAffinityMask.argtypes = [ctypes.c_void_p, ctypes.c_size_t]
            if not kernel.SetProcessAffinityMask(int(process._handle), args.affinity):
                process.terminate()
                raise ctypes.WinError(ctypes.get_last_error())
            stdout, stderr = process.communicate(data, timeout=max(300, len(cases) * (args.repeats + args.warmups) * 60))
            batch = dict(round=round_, arm=arm, command=command, idle_before=quiet, idle_after=cpu_sample(),
                         exit_code=process.returncode, stderr=stderr)
            report['batches'].append(batch)
            raw = output.with_name(output.stem + '-' + str(round_) + '-' + arm + '.tsv')
            raw.write_text(stdout, encoding='utf-8')
            if process.returncode:
                save()
                raise RuntimeError(stderr)
            rows = []
            for line in stdout.splitlines():
                f = line.split('\t')
                if len(f) != 14:
                    raise ValueError(line)
                row = dict(label=f[0], repeat=int(f[1]), move=f[2], score=None if f[3] == 'null' else int(f[3]),
                           depth=int(f[4]), nodes=int(f[5]), pv=f[6], stop=f[7], nanos=int(f[8]), allocated=int(f[9]),
                           cpu_nanos=int(f[10]), lmr_probes=int(f[11]), lmr_researches=int(f[12]), abandoned_nanos=int(f[13]),
                           round=round_, arm=arm)
                rows.append(row)
            assert len(rows) == len(cases) * args.repeats
            report['samples'].extend(rows)
            batch['clean_idle_edges'] = batch['idle_after'] <= args.max_cpu
            save()
            print(round_, arm, len(rows), 'samples; idle edges', round(quiet[-1], 1), round(batch['idle_after'], 1), flush=True)
    summary = []
    for case in cases:
        groups = {arm: [r for r in report['samples'] if r['label'] == case['label'] and r['arm'] == arm] for arm, _, _ in arms}
        if args.kind != 'time':
            assert len({signature(r) for rows in groups.values() for r in rows}) == 1, ('Changed search', case['label'])
            if args.kind == 'depth':
                assert all(r['depth'] == args.budget and r['stop'] in ('DEPTH_LIMIT', 'TERMINAL') for rows in groups.values() for r in rows)
        medians = {arm: {key: statistics.median(r[key] for r in rows) for key in ('nanos', 'allocated', 'depth', 'nodes', 'cpu_nanos')}
                   for arm, rows in groups.items()}
        summary.append(dict(label=case['label'], medians=medians,
                            native_time_ratio=medians['candidate-bitboard']['nanos'] / medians['archive']['nanos'],
                            native_allocation_ratio=medians['candidate-bitboard']['allocated'] / medians['archive']['allocated'],
                            object_time_ratio=medians['candidate-object']['nanos'] / medians['archive']['nanos']))
    report.update(complete=True, summary=summary, exact_work_parity=args.kind != 'time',
                  clean_idle_edges=all(b['clean_idle_edges'] for b in report['batches']))
    assert report['hashes'] == {key: digest(path) for key, path in jars.items()}, 'Engine JAR changed during comparison'
    assert report['fixtures'] == {str(path): digest(path) for path in args.fixtures}, 'Fixtures changed during comparison'
    assert report['harness'] == {str(path): digest(path) for path in [Path(__file__), probe]}, 'Harness changed during comparison'
    save()
    print(json.dumps({key: statistics.median(row[key] for row in summary)
                      for key in ('native_time_ratio', 'native_allocation_ratio', 'object_time_ratio')}, indent=2))


if __name__ == '__main__':
    main()
