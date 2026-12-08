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


def positions(path):
    rows = json.loads(Path(path).read_text())
    for row in rows:
        board = chess.Board(row['root_fen'])
        for move in row['history']:
            board.push_uci(move)
        assert board.fen() == row['fen'], row['label']
        yield row['label'], board
    # Seeded positions are additional coverage, not an Elo holdout.
    rng = random.Random(12072026)
    board = chess.Board()
    for ply in range(48):
        if board.is_game_over():
            break
        board.push(rng.choice(list(board.legal_moves)))
        if ply in (15, 23, 31, 47):
            yield 'seeded-' + str(ply + 1), board.copy()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--candidate', required=True)
    parser.add_argument('--baseline')
    parser.add_argument('--fixtures', default='src/test/resources/benchmarks/timing-history.json')
    parser.add_argument('--output', required=True)
    parser.add_argument('--nodes', type=int, default=10000)
    parser.add_argument('--seconds', type=float, help='Equal-time processing comparison instead of fixed nodes')
    parser.add_argument('--reference', help='Optional local Stockfish binary for completed exact forced-move scores')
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
    cases = list(positions(args.fixtures))
    for mode, jar, guarded in modes:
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
    if args.reference:
        with chess.engine.SimpleEngine.popen_uci(args.reference, timeout=60) as reference:
            reference.configure({"Threads": 1, "Hash": 32})
            for row in rows:
                board = dict(cases)[row["label"]]
                exact = None
                with reference.analysis(board, chess.engine.Limit(nodes=50000), root_moves=[chess.Move.from_uci(row["move"])], game=object()) as analysis:
                    for update in analysis:
                        if "score" in update and "depth" in update and not update.get("lowerbound") and not update.get("upperbound"):
                            score = update["score"].pov(board.turn)
                            exact = dict(depth=update["depth"], cp=score.score(), mate=score.mate())
                row["reference_forced_exact"] = exact
                Path(args.output).write_text(json.dumps(rows, indent=2))
    if args.baseline and not args.seconds:
        for left, right in zip(rows[:len(cases)], rows[len(cases):]):
            for key in ('move', 'depth', 'nodes', 'cp', 'mate', 'pv'):
                assert left[key] == right[key], (left['label'], key, left[key], right[key])
        print('Exact fixed-node output parity:', len(cases), 'positions')


if __name__ == '__main__':
    main()
