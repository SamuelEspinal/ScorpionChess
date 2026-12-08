"""Offline full-history timing/processing comparisons; never contacts or configures a live bot."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import random
import time
import chess
import chess.engine


def positions(path, seed=12072026):
    rows = json.loads(Path(path).read_text())
    for row in rows:
        board = chess.Board(row['root_fen'])
        for move in row['history']:
            board.push_uci(move)
        assert board.fen() == row['fen'], row['label']
        yield row['label'], board
    # Seeded positions are additional coverage, not an Elo holdout.
    rng = random.Random(seed)
    board = chess.Board()
    for ply in range(48):
        if board.is_game_over():
            break
        board.push(rng.choice(list(board.legal_moves)))
        if ply in (15, 23, 31, 47):
            yield 'seeded-' + str(ply + 1), board.copy()


def exact_reference_score(update, turn):
    if 'score' not in update or 'depth' not in update or update.get('lowerbound') or update.get('upperbound'):
        return None
    score = update['score'].pov(turn)
    return dict(depth=update['depth'], cp=score.score(), mate=score.mate())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--candidate', required=True)
    parser.add_argument('--baseline')
    parser.add_argument('--reuse-baseline', help='Reuse fixed-work baseline rows after verifying JAR, limits, fixture path and seed')
    parser.add_argument('--fixtures', default='src/test/resources/benchmarks/timing-history.json')
    parser.add_argument('--output', required=True)
    parser.add_argument('--nodes', type=int, default=10000)
    parser.add_argument('--seconds', type=float, help='Equal-time processing comparison instead of fixed nodes')
    parser.add_argument('--reference', help='Optional local Stockfish binary for completed exact forced-move scores')
    parser.add_argument('--reference-nodes', type=int, default=50000)
    parser.add_argument('--allow-changes', action='store_true', help='Behavioral candidate: report changes instead of requiring exact parity')
    parser.add_argument('--reference-changed-only', action='store_true')
    parser.add_argument('--seed', type=int, default=12072026)
    parser.add_argument('--clock', type=float, default=30)
    args = parser.parse_args()
    java = str(Path(os.environ['JAVA_HOME']) / 'bin/java.exe')
    rows = []
    manifest = dict(arguments=vars(args), java=java, jars={str(jar): hashlib.sha256(Path(jar).read_bytes()).hexdigest()
                    for jar in (args.candidate, args.baseline) if jar})
    Path(args.output).parent.mkdir(parents=True, exist_ok=True)
    Path(args.output).with_suffix(".manifest.json").write_text(json.dumps(manifest, indent=2))
    modes = [('baseline', args.baseline, False), ('candidate', args.candidate, False)] if args.baseline else [
        ('current-clock', args.candidate, False), ('guarded-clock', args.candidate, True)]
    cases = list(positions(args.fixtures, args.seed))
    if args.reuse_baseline:
        cached_path = Path(args.reuse_baseline)
        cached_manifest = json.loads(cached_path.with_suffix('.manifest.json').read_text())
        for key in ('nodes', 'seconds', 'seed', 'fixtures'):
            assert cached_manifest['arguments'].get(key) == vars(args).get(key), ('Baseline mismatch', key)
        assert cached_manifest['jars'][args.baseline] == manifest['jars'][args.baseline], 'Baseline JAR changed'
        rows = [dict(row) for row in json.loads(cached_path.read_text()) if row['mode'] == 'baseline']
        assert [row['label'] for row in rows] == [label for label, board in cases], 'Baseline position order differs'
        for row in rows:
            row.pop('reference_forced_exact', None)
    for mode, jar, guarded in modes:
        if mode == 'baseline' and args.reuse_baseline:
            continue
        with chess.engine.SimpleEngine.popen_uci([java, '-Xmx512m', '-Djava.awt.headless=true', '-jar', str(Path(jar).resolve()), '--uci'], timeout=120) as engine:
            engine.configure({'OwnBook': False, 'UseGuardedClock': guarded})
            engine.play(chess.Board(), chess.engine.Limit(nodes=1000), game=object())
            for label, board in cases:
                limit = (chess.engine.Limit(time=args.seconds) if args.seconds else chess.engine.Limit(nodes=args.nodes)) if args.baseline else chess.engine.Limit(
                    white_clock=args.clock, black_clock=args.clock, white_inc=3, black_inc=3)
                started = time.perf_counter()
                result = engine.play(board, limit, game=object(), info=chess.engine.INFO_ALL)
                wall = time.perf_counter() - started
                assert result.move in board.legal_moves
                pv = result.info.get('pv', [])
                cursor = board.copy()
                for move in pv:
                    assert move in cursor.legal_moves
                    cursor.push(move)
                score = result.info.get('score')
                relative = score.pov(board.turn) if score else None
                rows.append(dict(mode=mode, label=label, move=result.move.uci(), depth=result.info.get('depth'),
                                 nodes=result.info.get('nodes'), cp=relative.score() if relative else None,
                                 mate=relative.mate() if relative else None, pv=[m.uci() for m in pv],
                                 wall=wall, time=result.info.get('time'), diagnostic=result.info.get('string')))
                Path(args.output).parent.mkdir(parents=True, exist_ok=True)
                Path(args.output).write_text(json.dumps(rows, indent=2))
                print(mode, label, rows[-1]['move'], rows[-1]['depth'], round(wall, 3), flush=True)
    changed = {left['label'] for left, right in zip(rows[:len(cases)], rows[len(cases):]) if left['move'] != right['move']}
    if args.reference:
        with chess.engine.SimpleEngine.popen_uci(args.reference, timeout=60) as reference:
            reference.configure({"Threads": 1, "Hash": 32})
            scored = {}
            for row in rows:
                if args.reference_changed_only and row['label'] not in changed:
                    continue
                key = (row['label'], row['move'])
                if key in scored:
                    row['reference_forced_exact'] = scored[key]
                    continue
                board = dict(cases)[row["label"]]
                exact = None
                with reference.analysis(board, chess.engine.Limit(nodes=args.reference_nodes), root_moves=[chess.Move.from_uci(row["move"])], game=object()) as analysis:
                    for update in analysis:
                        value = exact_reference_score(update, board.turn)
                        if value is not None:
                            exact = value
                scored[key] = exact
                row["reference_forced_exact"] = exact
                Path(args.output).write_text(json.dumps(rows, indent=2))
    Path(args.output).write_text(json.dumps(rows, indent=2))
    if args.allow_changes:
        print("Root moves changed:", len(changed), "of", len(cases))
    if args.baseline and not args.seconds and not args.allow_changes:
        for left, right in zip(rows[:len(cases)], rows[len(cases):]):
            for key in ('move', 'depth', 'nodes', 'cp', 'mate', 'pv'):
                assert left[key] == right[key], (left['label'], key, left[key], right[key])
        print('Exact fixed-node output parity:', len(cases), 'positions')


if __name__ == '__main__':
    main()
