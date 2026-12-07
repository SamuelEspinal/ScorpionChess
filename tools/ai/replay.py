"""Replay fixed positions through our own UCI engine with increasing budgets; never touches the live bot."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import chess
import chess.engine
import chess.pgn


def position(case, pgn_directory=None):
    if pgn_directory is None:
        return chess.Board(case['fen'])
    matches = ([pgn_directory / case['file']] if 'file' in case else list(pgn_directory.glob(f"*{case['game']}*.pgn")))
    if len(matches) != 1:
        raise ValueError(f"Expected one source PGN for {case['game']}")
    with matches[0].open(encoding='utf-8-sig') as stream:
        game = chess.pgn.read_game(stream)
    if game is None or game.errors:
        raise ValueError('Invalid source PGN')
    board = game.board()
    count = case['ply'] - board.ply()
    moves = list(game.mainline_moves())
    if count < 0 or count > len(moves):
        raise ValueError('Requested ply is outside the source game')
    for move in moves[:count]:
        board.push(move)
    if board.fen() != chess.Board(case['fen']).fen():
        raise ValueError('Source history does not match the recorded position')
    return board


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--positions', type=Path, default=Path(__file__).with_name('replay_positions.json'))
    parser.add_argument('--pgn-directory', type=Path)
    parser.add_argument('--nodes', nargs='+', type=int, default=[50000, 250000, 1000000])
    parser.add_argument('--seconds', type=float, default=15)
    parser.add_argument('--quiet-checks', action='store_true', help='Enable the independently tested quiet-check candidate')
    parser.add_argument('--threat-quiescence', action=argparse.BooleanOptionalAction, default=None,
                        help='Override pawn/queen threat continuations; otherwise retain the JAR default')
    parser.add_argument('--null-move', action='store_true')
    parser.add_argument('--lmr', action='store_true')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if args.seconds <= 0 or any(n < 1 for n in args.nodes) or args.output.exists():
        parser.error('Positive budgets and a fresh output file required')
    jar = args.jar.resolve()
    java = Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')
    command = [str(java), '-Xmx384m', '-XX:ActiveProcessorCount=1', '-Djava.awt.headless=true', '-jar', str(jar), '--uci']
    cases = json.loads(args.positions.read_text(encoding='utf-8'))
    report = dict(jar=str(jar), sha256=hashlib.sha256(jar.read_bytes()).hexdigest(), command=command,
                  positions_sha256=hashlib.sha256(args.positions.read_bytes()).hexdigest(), results=[])
    args.output.parent.mkdir(parents=True, exist_ok=True)
    for case in cases:
        board = position(case, args.pgn_directory)
        for budget in args.nodes:
            # New process per sample prevents cross-budget cache state from changing the comparison.
            with chess.engine.SimpleEngine.popen_uci(command, timeout=30) as engine:
                options = {name: False for name in ('OwnBook', 'UseNullMove', 'UseLMR') if name in engine.options}
                for name, enabled in [('UseNullMove', args.null_move), ('UseLMR', args.lmr)]:
                    if name in engine.options:
                        options[name] = enabled
                    elif enabled:
                        raise ValueError(f'This engine does not support {name}')
                if 'UseQuietChecks' in engine.options:
                    options['UseQuietChecks'] = args.quiet_checks
                elif args.quiet_checks:
                    raise ValueError('This engine version does not support quiet-check comparisons')
                if 'UseThreatQuiescence' in engine.options:
                    options['UseThreatQuiescence'] = (engine.options['UseThreatQuiescence'].default
                                                     if args.threat_quiescence is None else args.threat_quiescence)
                elif args.threat_quiescence:
                    raise ValueError('This engine version does not support threat-quiescence comparisons')
                engine.configure(options)
                result = engine.play(board, chess.engine.Limit(depth=64, nodes=budget, time=args.seconds), info=chess.engine.INFO_ALL)
                if result.move not in board.legal_moves:
                    raise ValueError('Engine returned an illegal replay move')
                score = result.info.get('score')
                row = dict(case=case['id'], requested_nodes=budget, time_cap=args.seconds, history_plies=len(board.move_stack),
                           chosen=result.move.uci(), san=board.san(result.move), depth=result.info.get('depth'),
                           nodes=result.info.get('nodes'), seconds=result.info.get('time'),
                           score=score.pov(board.turn).score() if score else None,
                           mate=score.pov(board.turn).mate() if score else None,
                           pv=[m.uci() for m in result.info.get('pv', [])], diagnostics=result.info.get('string'), options=options)
                report['results'].append(row)
                args.output.write_text(json.dumps(report, indent=2), encoding='utf-8')
                print(json.dumps(row), flush=True)


if __name__ == '__main__':
    main()
